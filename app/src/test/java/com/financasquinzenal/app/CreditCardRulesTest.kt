package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.export.buildMonthCsv
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.CreditEntryType
import com.financasquinzenal.app.domain.model.CreditInvoicePayment
import com.financasquinzenal.app.domain.model.CreditPaymentKind
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.IncomeCommitmentLevel
import com.financasquinzenal.app.domain.rules.InvoiceCoverageMode
import com.financasquinzenal.app.domain.rules.InvoiceFilter
import com.financasquinzenal.app.domain.rules.InvoiceStatus
import com.financasquinzenal.app.domain.rules.QuinzenaReserveStatus
import com.financasquinzenal.app.domain.rules.TargetInvoiceCycleWarning
import com.financasquinzenal.app.domain.rules.calculateActiveInstallmentGroups
import com.financasquinzenal.app.domain.rules.calculateCreditIncomeCommitment
import com.financasquinzenal.app.domain.rules.calculateCreditInvoiceQuinzenaCoverage
import com.financasquinzenal.app.domain.rules.calculateCreditLimitSummary
import com.financasquinzenal.app.domain.rules.calculateCreditProjection
import com.financasquinzenal.app.domain.rules.calculateInvoiceCategoryBreakdown
import com.financasquinzenal.app.domain.rules.calculateInvoiceSummary
import com.financasquinzenal.app.domain.rules.calculateMonthRolloverOffer
import com.financasquinzenal.app.domain.rules.calculateRealizedExpensesCents
import com.financasquinzenal.app.domain.rules.canReopenInvoiceScope
import com.financasquinzenal.app.domain.rules.evaluateTargetInvoiceCycleWarning
import com.financasquinzenal.app.domain.rules.openTargetInvoicesForAnticipation
import com.financasquinzenal.app.domain.rules.previewAnticipateInstallments
import com.financasquinzenal.app.domain.rules.previewCreditPurchaseImpact
import com.financasquinzenal.app.domain.rules.reopenRefundBalanceCents
import com.financasquinzenal.app.domain.rules.resolveInvoiceItems
import com.financasquinzenal.app.domain.rules.simulateInstallmentPurchase
import com.financasquinzenal.app.domain.rules.calcularCategoriasRelatorio
import com.financasquinzenal.app.domain.rules.calcularFaturaSugerida
import com.financasquinzenal.app.domain.rules.calcularOrcamentoMensal
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.calcularPlanoParcelamento
import com.financasquinzenal.app.ui.home.buildLiveHomeState
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.ui.home.buildLiveHomeState
import com.financasquinzenal.app.ui.home.calculateRealizedBalance
import com.financasquinzenal.app.domain.rules.effectiveOverdueCutoffDate
import com.financasquinzenal.app.domain.rules.gerarParcelasCredito
import com.financasquinzenal.app.domain.rules.invoiceCloseDate
import com.financasquinzenal.app.domain.rules.invoiceDueDate
import com.financasquinzenal.app.domain.rules.isBestPurchaseDay
import com.financasquinzenal.app.domain.rules.signedCategoryExpenseCents
import com.financasquinzenal.app.notifications.ReminderScheduler
import com.financasquinzenal.app.ui.home.calculateRealizedBalance
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreditCardRulesTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private val nubank = CreditCard(
        id = "card-nu",
        nome = "Nubank",
        diaFechamento = 25,
        diaVencimento = 5,
        isDefault = true,
        limite = BigDecimal("2000.00"),
        bankPresetId = "NUBANK"
    )

    private fun purchaseTx(
        id: String,
        nome: String,
        valor: String,
        faturaYm: String,
        cardId: String = nubank.id,
        categoria: String = "Alimentação",
        status: PaymentStatus = PaymentStatus.PENDING,
        dataIso: String = "2026-12-10",
        groupId: String = "",
        dia: Int = 5
    ) = TransactionItem(
        id = id,
        tipo = TransactionType.EXPENSE,
        nome = nome,
        valor = BigDecimal(valor),
        categoria = categoria,
        dataIso = dataIso,
        formaPagamento = "Crédito",
        status = status,
        faturaYm = faturaYm,
        faturaDia = dia,
        installmentGroupId = groupId,
        cardId = cardId,
        creditEntryType = CreditEntryType.PURCHASE
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FinanceStore.resetForTests()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }
    }

    @After
    fun tearDown() {
        FinanceStore.resetForTests()
    }

    // 1. Limite: parcelas futuras, estorno e adiantamento antes e depois do fechamento, contas fixas SÓ até fatura aberta
    @Test
    fun `limite inclui parcelas futuras abate estorno e adiantamento mesmo apos fechamento e ignora fixas futuras`() {
        val card = CreditCard(
            id = "c-lim",
            nome = "Inter",
            diaFechamento = 10,
            diaVencimento = 20,
            isDefault = true,
            limite = BigDecimal("1000.00")
        )
        val txs = listOf(
            // Fatura 2026-12 (fechada em 10/12, hoje = 15/12)
            purchaseTx("p1", "Compra Dez", "300.00", "2026-12", cardId = card.id, dataIso = "2026-12-02"),
            // Parcela futura em 2027-01 e 2027-02
            purchaseTx("p2", "TV (1/2)", "150.00", "2027-01", cardId = card.id, groupId = "g1"),
            purchaseTx("p3", "TV (2/2)", "150.00", "2027-02", cardId = card.id, groupId = "g1"),
            // Estorno na fatura JÁ fechada 2026-12 (continua abatendo até pagamento!)
            TransactionItem(
                id = "r1", tipo = TransactionType.EXPENSE, nome = "Estorno", valor = BigDecimal("100.00"),
                categoria = "Alimentação", dataIso = "2026-12-05", formaPagamento = "Crédito",
                status = PaymentStatus.PENDING, faturaYm = "2026-12", faturaDia = 20, cardId = card.id,
                creditEntryType = CreditEntryType.REFUND
            ),
            // Adiantamento na fatura 2026-12
            TransactionItem(
                id = "a1", tipo = TransactionType.EXPENSE, nome = "Adiantamento", valor = BigDecimal("50.00"),
                categoria = "Outros", dataIso = "2026-12-06", formaPagamento = "Crédito",
                status = PaymentStatus.PENDING, faturaYm = "2026-12", faturaDia = 20, cardId = card.id,
                creditEntryType = CreditEntryType.ADVANCE
            )
        )
        // Conta fixa mensal sem fimYm (começa em 2026-12): hoje 15/12 -> fatura aberta é 2027-01!
        // Logo deve contar APENAS 2026-12 e 2027-01 (2 x 40 = 80), NUNCA meses futuros (2027-02, 2027-03...)
        val netflix = FixedBill(
            id = "fb-net",
            nome = "Netflix",
            categoria = "Lazer e Assinaturas",
            valor = BigDecimal("40.00"),
            diaVencimento = 20,
            formaPagamento = "Crédito",
            inicioYm = "2026-12",
            cardId = card.id
        )
        val state = FinanceUiState(
            creditCards = listOf(card),
            transactions = txs,
            fixedBills = listOf(netflix)
        )
        val limit = calculateCreditLimitSummary(state, card.id, today = LocalDate.of(2026, 12, 15))!!
        // 300 + 150 + 150 - 100 - 50 + (40 * 2) = 530.00
        assertEquals(100_000L, limit.limitCents)
        assertEquals(53_000L, limit.usedLimitCents)
        assertEquals(47_000L, limit.availableLimitCents)
        assertEquals(0L, limit.overLimitCents)
        assertFalse(limit.isExceeded)

        // Na projeção de 6 meses, a Netflix aparece em TODOS os 6 meses futuros!
        val proj = calculateCreditProjection(YearMonth.of(2026, 12), 6, state, card.id, today = LocalDate.of(2026, 12, 15))
        assertEquals(6, proj.months.size)
        // Mês 2027-05 (offset 5) não tem compras, apenas Netflix (40,00)
        assertEquals(4_000L, proj.months[5].totalCents)
    }

    // 2. InvoiceStatus, fevereiro, bissexto, dez->jan, fecha 25/vence 05, fim de semana
    @Test
    fun `InvoiceStatus datas bissexto virada de ano e vencimento em fim de semana`() {
        val card31 = CreditCard(id = "c31", nome = "Dia 31", diaFechamento = 31, diaVencimento = 31, isDefault = true)
        // Fevereiro não bissexto (2027) vs bissexto (2028)
        assertEquals(LocalDate.of(2027, 2, 28), invoiceCloseDate(card31, YearMonth.of(2027, 2)))
        assertEquals(LocalDate.of(2028, 2, 29), invoiceCloseDate(card31, YearMonth.of(2028, 2)))
        assertEquals(LocalDate.of(2027, 2, 28), invoiceDueDate(card31, YearMonth.of(2027, 2)))
        assertEquals(LocalDate.of(2028, 2, 29), invoiceDueDate(card31, YearMonth.of(2028, 2)))

        // calcularFaturaSugerida em fevereiro não bissexto vs bissexto (dia 31 ajustado ao último dia do mês)
        assertEquals(YearMonth.of(2027, 2), calcularFaturaSugerida(LocalDate.of(2027, 2, 27), 31, 31))
        assertEquals(YearMonth.of(2027, 3), calcularFaturaSugerida(LocalDate.of(2027, 2, 28), 31, 31))
        assertEquals(YearMonth.of(2028, 2), calcularFaturaSugerida(LocalDate.of(2028, 2, 28), 31, 31))
        assertEquals(YearMonth.of(2028, 3), calcularFaturaSugerida(LocalDate.of(2028, 2, 29), 31, 31))

        // Virada de ano Dez -> Jan em calcularFaturaSugerida
        assertEquals(YearMonth.of(2027, 1), calcularFaturaSugerida(LocalDate.of(2026, 12, 24), 25, 5))
        assertEquals(YearMonth.of(2027, 2), calcularFaturaSugerida(LocalDate.of(2026, 12, 25), 25, 5))
        assertEquals(YearMonth.of(2027, 1), calcularFaturaSugerida(LocalDate.of(2026, 12, 25), 25, 28))

        // Fecha 25 / vence 05 na virada Dez -> Jan
        assertEquals(LocalDate.of(2026, 12, 25), invoiceCloseDate(nubank, YearMonth.of(2027, 1)))
        assertEquals(LocalDate.of(2027, 1, 5), invoiceDueDate(nubank, YearMonth.of(2027, 1)))

        // Melhor dia compara LocalDate completa
        assertTrue(isBestPurchaseDay(nubank, LocalDate.of(2026, 12, 25)))
        assertFalse(isBestPurchaseDay(nubank, LocalDate.of(2026, 12, 24)))
        assertTrue(isBestPurchaseDay(card31, LocalDate.of(2028, 2, 29)))

        // Sábado (2026-12-05 é sábado!) -> só vence/atrasa após segunda 2026-12-07
        val satDue = LocalDate.of(2026, 12, 5)
        assertEquals(LocalDate.of(2026, 12, 7), effectiveOverdueCutoffDate(satDue))

        // Ordem de InvoiceStatus: EMPTY -> PAID -> OVERDUE -> CLOSED -> OPEN
        val emptyState = FinanceUiState(creditCards = listOf(nubank))
        assertEquals(InvoiceStatus.EMPTY, calculateInvoiceSummary(YearMonth.of(2026, 12), emptyState, nubank.id, LocalDate.of(2026, 12, 1)).status)

        val stateOpen = emptyState.copy(transactions = listOf(purchaseTx("t1", "Item", "100.00", "2026-12")))
        assertEquals(InvoiceStatus.OPEN, calculateInvoiceSummary(YearMonth.of(2026, 12), stateOpen, nubank.id, LocalDate.of(2026, 11, 20)).status)
        assertEquals(InvoiceStatus.CLOSED, calculateInvoiceSummary(YearMonth.of(2026, 12), stateOpen, nubank.id, LocalDate.of(2026, 11, 25)).status)
        // Domingo 06/12 e Segunda 07/12 ainda não estão atrasados (vencimento 05/12 foi sábado!)
        assertEquals(InvoiceStatus.CLOSED, calculateInvoiceSummary(YearMonth.of(2026, 12), stateOpen, nubank.id, LocalDate.of(2026, 12, 6)).status)
        assertEquals(InvoiceStatus.CLOSED, calculateInvoiceSummary(YearMonth.of(2026, 12), stateOpen, nubank.id, LocalDate.of(2026, 12, 7)).status)
        // Terça 08/12 -> OVERDUE
        assertEquals(InvoiceStatus.OVERDUE, calculateInvoiceSummary(YearMonth.of(2026, 12), stateOpen, nubank.id, LocalDate.of(2026, 12, 8)).status)

        // Domingo (2026-12-06 é domingo!) -> só vence/atrasa após segunda 2026-12-07
        val cardDom = CreditCard(id = "c-dom", nome = "Domingo", diaFechamento = 25, diaVencimento = 6, isDefault = false)
        val sunDue = LocalDate.of(2026, 12, 6)
        assertEquals(LocalDate.of(2026, 12, 7), effectiveOverdueCutoffDate(sunDue))
        val stateDom = FinanceUiState(
            creditCards = listOf(cardDom),
            transactions = listOf(purchaseTx("td1", "Item Dom", "100.00", "2026-12", cardId = cardDom.id))
        )
        assertEquals(InvoiceStatus.CLOSED, calculateInvoiceSummary(YearMonth.of(2026, 12), stateDom, cardDom.id, LocalDate.of(2026, 12, 6)).status)
        assertEquals(InvoiceStatus.CLOSED, calculateInvoiceSummary(YearMonth.of(2026, 12), stateDom, cardDom.id, LocalDate.of(2026, 12, 7)).status)
        assertEquals(InvoiceStatus.OVERDUE, calculateInvoiceSummary(YearMonth.of(2026, 12), stateDom, cardDom.id, LocalDate.of(2026, 12, 8)).status)

        val statePaid = emptyState.copy(transactions = listOf(purchaseTx("t1", "Item", "100.00", "2026-12", status = PaymentStatus.PAID_OR_RECEIVED)))
        assertEquals(InvoiceStatus.PAID, calculateInvoiceSummary(YearMonth.of(2026, 12), statePaid, nubank.id, LocalDate.of(2026, 12, 20)).status)
    }

    // 3. Comprometimento da renda nos limites exatos (30% e 50%) e renda zero
    @Test
    fun `comprometimento da renda compara em inteiros nos limites exatos de 30 e 50 por cento`() {
        val ym = YearMonth.of(2026, 12)
        val baseSettings = AppSettings(salarioDia01 = BigDecimal("1000.00"), mensalUnico = true)

        fun stateFor(valor: String) = FinanceUiState(
            settings = baseSettings,
            creditCards = listOf(nubank),
            transactions = listOf(purchaseTx("t", "Compra", valor, "2026-12"))
        )

        assertEquals(IncomeCommitmentLevel.SAFE, calculateCreditIncomeCommitment(ym, FinanceUiState(settings = baseSettings, creditCards = listOf(nubank)), nubank.id, LocalDate.of(2026, 12, 1)).level)
        assertEquals(IncomeCommitmentLevel.SAFE, calculateCreditIncomeCommitment(ym, stateFor("299.99"), nubank.id, LocalDate.of(2026, 12, 1)).level)
        assertEquals(IncomeCommitmentLevel.WARNING, calculateCreditIncomeCommitment(ym, stateFor("300.00"), nubank.id, LocalDate.of(2026, 12, 1)).level)
        assertEquals(IncomeCommitmentLevel.WARNING, calculateCreditIncomeCommitment(ym, stateFor("499.99"), nubank.id, LocalDate.of(2026, 12, 1)).level)
        assertEquals(IncomeCommitmentLevel.CRITICAL, calculateCreditIncomeCommitment(ym, stateFor("500.00"), nubank.id, LocalDate.of(2026, 12, 1)).level)

        // Renda zero com fatura > 0 -> CRITICAL
        val zeroIncome = FinanceUiState(
            settings = AppSettings(salarioDia01 = BigDecimal.ZERO, mensalUnico = true),
            creditCards = listOf(nubank),
            transactions = listOf(purchaseTx("t", "Compra", "10.00", "2026-12"))
        )
        assertEquals(IncomeCommitmentLevel.CRITICAL, calculateCreditIncomeCommitment(ym, zeroIncome, nubank.id, LocalDate.of(2026, 12, 1)).level)

        // Renda não-redonda (R$ 333,33 = 33.333 centavos): 30% = 99,999 -> 99,99 SAFE / 100,00 WARNING; 50% = 166,665 -> 166,66 WARNING / 166,67 CRITICAL
        val oddSettings = AppSettings(salarioDia01 = BigDecimal("333.33"), mensalUnico = true)
        fun oddStateFor(valor: String) = FinanceUiState(
            settings = oddSettings,
            creditCards = listOf(nubank),
            transactions = listOf(purchaseTx("t", "Compra", valor, "2026-12"))
        )
        assertEquals(IncomeCommitmentLevel.SAFE, calculateCreditIncomeCommitment(ym, oddStateFor("99.99"), nubank.id, LocalDate.of(2026, 12, 1)).level)
        assertEquals(IncomeCommitmentLevel.WARNING, calculateCreditIncomeCommitment(ym, oddStateFor("100.00"), nubank.id, LocalDate.of(2026, 12, 1)).level)
        assertEquals(IncomeCommitmentLevel.WARNING, calculateCreditIncomeCommitment(ym, oddStateFor("166.66"), nubank.id, LocalDate.of(2026, 12, 1)).level)
        assertEquals(IncomeCommitmentLevel.CRITICAL, calculateCreditIncomeCommitment(ym, oddStateFor("166.67"), nubank.id, LocalDate.of(2026, 12, 1)).level)
    }

    // 4. Projeção 6m e 12m + destaque de vencidas + agrupamento ActiveInstallmentGroup
    @Test
    fun `projecao 6m e 12m destaca vencidas no mes atual e agrupa parcelamentos ativos`() {
        val txs = listOf(
            // Fatura vencida em Nov/2026
            purchaseTx("old", "Atrasada", "80.00", "2026-11", dataIso = "2026-10-10"),
            // Parcelamento 3x
            purchaseTx("g1-1", "Notebook (1/3)", "100.00", "2026-12", groupId = "grp-nb"),
            purchaseTx("g1-2", "Notebook (2/3)", "100.00", "2027-01", groupId = "grp-nb"),
            purchaseTx("g1-3", "Notebook (3/3)", "100.00", "2027-02", groupId = "grp-nb")
        )
        val state = FinanceUiState(creditCards = listOf(nubank), transactions = txs)
        val proj6 = calculateCreditProjection(YearMonth.of(2026, 12), 6, state, nubank.id, today = LocalDate.of(2026, 12, 10))
        val proj12 = calculateCreditProjection(YearMonth.of(2026, 12), 12, state, nubank.id, today = LocalDate.of(2026, 12, 10))

        assertEquals(6, proj6.months.size)
        assertEquals(12, proj12.months.size)
        // Nov/2026 e Dez/2026 ambas vencidas em 10/12 (vencimento dia 05!)
        assertEquals(8_000L, proj6.months.first().overduePriorUnpaidCents)
        assertEquals(18_000L, proj6.overdueUnpaidTotalCents)

        val groups = calculateActiveInstallmentGroups(state, nubank.id)
        assertEquals(1, groups.size)
        val g = groups.first()
        assertEquals("Notebook", g.title)
        assertEquals(1, g.currentInstallment)
        assertEquals(3, g.totalInstallments)
        assertEquals(3, g.remainingCount)
        assertEquals(30_000L, g.remainingTotalCents)
        assertEquals(YearMonth.of(2027, 2), g.lastYearMonth)
    }

    // 5. Estorno maior que fatura vira crédito na fatura seguinte (Invariante 3)
    @Test
    fun `estorno maior que fatura zera atual como PAID e carrega credito para a fatura seguinte`() {
        val state = FinanceUiState(
            creditCards = listOf(nubank),
            transactions = listOf(
                purchaseTx("p1", "Compra Dez", "100.00", "2026-12"),
                TransactionItem(
                    id = "ref1", tipo = TransactionType.EXPENSE, nome = "Estorno alto",
                    valor = BigDecimal("180.00"), categoria = "Alimentação", dataIso = "2026-12-01",
                    formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2026-12",
                    faturaDia = 5, cardId = nubank.id, creditEntryType = CreditEntryType.REFUND
                ),
                purchaseTx("p2", "Compra Jan", "200.00", "2027-01")
            )
        )
        val dec = calculateInvoiceSummary(YearMonth.of(2026, 12), state, nubank.id, LocalDate.of(2026, 11, 20))
        assertEquals(0L, dec.totalCents)
        assertEquals(8_000L, dec.excessCreditCents)
        assertEquals(InvoiceStatus.PAID, dec.status)

        val jan = calculateInvoiceSummary(YearMonth.of(2027, 1), state, nubank.id, LocalDate.of(2026, 12, 10))
        assertEquals(8_000L, jan.previousCreditCents)
        assertEquals(12_000L, jan.totalCents)
        assertEquals(12_000L, jan.pendingTotalCents)

        // Crédito excedente atravessando um mês vazio intermediário (Dez -> Jan vazio -> Fev)
        val stateSkipMonth = FinanceUiState(
            creditCards = listOf(nubank),
            transactions = listOf(
                purchaseTx("sp1", "Compra Dez", "100.00", "2026-12"),
                TransactionItem(
                    id = "sref1", tipo = TransactionType.EXPENSE, nome = "Estorno grande",
                    valor = BigDecimal("250.00"), categoria = "Alimentação", dataIso = "2026-12-01",
                    formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2026-12",
                    faturaDia = 5, cardId = nubank.id, creditEntryType = CreditEntryType.REFUND
                ),
                purchaseTx("sp2", "Compra Fev", "200.00", "2027-02")
            )
        )
        val decSkip = calculateInvoiceSummary(YearMonth.of(2026, 12), stateSkipMonth, nubank.id, LocalDate.of(2026, 11, 20))
        assertEquals(15_000L, decSkip.excessCreditCents)
        val janEmpty = calculateInvoiceSummary(YearMonth.of(2027, 1), stateSkipMonth, nubank.id, LocalDate.of(2026, 12, 10))
        assertEquals(15_000L, janEmpty.previousCreditCents)
        assertEquals(15_000L, janEmpty.excessCreditCents)
        assertEquals(0L, janEmpty.totalCents)
        assertEquals(InvoiceStatus.PAID, janEmpty.status)
        val fevSkip = calculateInvoiceSummary(YearMonth.of(2027, 2), stateSkipMonth, nubank.id, LocalDate.of(2027, 1, 10))
        assertEquals(15_000L, fevSkip.previousCreditCents)
        assertEquals(5_000L, fevSkip.totalCents)
        assertEquals(5_000L, fevSkip.pendingTotalCents)
    }

    // 6. Adiantamento + Pagamento Total + Desfazer (Invariantes 1, 2, 3, 5)
    @Test
    fun `adiantamento em fatura aberta abate pagamento total sem virar gasto nem receita e desfaz exato`() {
        store.upsertCreditCard(nubank)
        store.upsertTransaction(purchaseTx("p1", "Mercado", "400.00", "2027-01", dataIso = "2026-12-10"))
        runBlocking { store.awaitIdle() }

        // Em 15/12, fatura 2027-01 está aberta (fecha 25/12)
        // Bloqueia adiantamento maior que a fatura
        assertFalse(store.advanceOpenCreditInvoice(YearMonth.of(2027, 1), nubank.id, 45_000L, LocalDate.of(2026, 12, 15)).success)
        // Bloqueia adiantamento em fatura fechada (2026-12 fechou em 25/11)
        assertFalse(store.advanceOpenCreditInvoice(YearMonth.of(2026, 12), nubank.id, 1_000L, LocalDate.of(2026, 12, 15)).success)

        // Adianta R$ 150,00 em 15/12
        val adv = store.advanceOpenCreditInvoice(YearMonth.of(2027, 1), nubank.id, 15_000L, LocalDate.of(2026, 12, 15))
        assertTrue(adv.success)
        assertNotNull(adv.payment)

        // Não virou receita nem gasto novo na categoria
        val janSummary = calcularResumoMensal(YearMonth.of(2027, 1), store.state.value, hojeYm = YearMonth.of(2026, 12))
        assertEquals(BigDecimal("400.00"), janSummary.varTotal)
        assertEquals(BigDecimal("0.00"), janSummary.recTotal)

        // Desfazer adiantamento volta ao estado exato
        assertTrue(store.undoAdvanceOpenInvoice(adv.payment!!.id))
        assertEquals(1, store.state.value.transactions.size)
        assertTrue(store.state.value.creditInvoicePayments.isEmpty())

        // Refaz adiantamento e paga o restante (R$ 250,00) em 20/12
        val adv2 = store.advanceOpenCreditInvoice(YearMonth.of(2027, 1), nubank.id, 15_000L, LocalDate.of(2026, 12, 15))
        assertTrue(adv2.success)
        val payRes = store.payCreditInvoiceFull(YearMonth.of(2027, 1), nubank.id, paymentDate = LocalDate.of(2026, 12, 20))
        val fullPayment = store.state.value.creditInvoicePayments.first { it.id == payRes.createdPaymentId }
        assertEquals(25_000L, fullPayment.amountCents)

        // Desfazer pagamento total volta para pendente (preservando adiantamento!)
        store.restoreCreditInvoiceAction(
            previousTransactions = payRes.previousTransactions,
            fixedBillKeys = payRes.affectedFixedBillKeys,
            markFixedPaid = false,
            paymentIdToRemove = payRes.createdPaymentId
        )
        assertEquals(PaymentStatus.PENDING, store.state.value.transactions.first { it.id == "p1" }.status)
        assertEquals(1, store.state.value.creditInvoicePayments.size)
    }

    // 7. Pagamento parcial + encargos + bloqueio de reabertura se fatura seguinte paga + desfazer (Invariantes 2, 3, 5)
    @Test
    fun `pagamento parcial gera saldo restante sem duplicar gasto e reabertura bloqueia se proxima fatura paga`() {
        store.upsertCreditCard(nubank)
        store.upsertTransaction(purchaseTx("p1", "Compra", "500.00", "2026-12", dataIso = "2026-11-10"))
        runBlocking { store.awaitIdle() }

        // Em 01/12, fatura 2026-12 está CLOSED (fechou 25/11, vence 05/12)
        val partial = store.payCreditInvoicePartial(
            anoMes = YearMonth.of(2026, 12),
            cardId = nubank.id,
            paidAmountCents = 20_000L,
            chargesCents = 1_500L,
            paymentDate = LocalDate.of(2026, 12, 1),
            today = LocalDate.of(2026, 12, 1)
        )
        assertTrue(partial.success)
        assertEquals("Saldo restante fatura 12/26", partial.carryoverTransaction!!.nome)
        assertEquals(BigDecimal("300.00"), partial.carryoverTransaction!!.valor)
        assertEquals(CreditEntryType.CARRYOVER, partial.carryoverTransaction!!.creditEntryType)
        assertEquals(BigDecimal("15.00"), partial.chargeTransaction!!.valor)
        assertEquals(CreditEntryType.CHARGE, partial.chargeTransaction!!.creditEntryType)

        // Invariante 2: CARRYOVER (300) NÃO conta como novo gasto de categoria em Jan/27; apenas CHARGE (15) conta!
        val janBudget = calcularOrcamentoMensal(
            YearMonth.of(2027, 1),
            store.state.value,
            store.state.value.transactions.filter { it.effectiveYearMonth() == YearMonth.of(2027, 1) },
            LocalDate.of(2026, 12, 10)
        )
        val outrosSpent = janBudget.unbudgeted.firstOrNull { it.key == "Outros" }?.spentCents ?: 0L
        assertEquals(1_500L, outrosSpent)

        // Pagar Jan/27 -> tentar reabrir Dez/26 deve BLOQUEAR!
        val payJan = store.payCreditInvoiceFull(YearMonth.of(2027, 1), nubank.id, paymentDate = LocalDate.of(2027, 1, 5))
        val blocked = store.reopenCreditInvoice(YearMonth.of(2026, 12), nubank.id, LocalDate.of(2027, 1, 6))
        assertFalse(blocked.success)
        assertNotNull(blocked.blockedReason)

        // Desfaz pagamento de Jan/27 -> agora reabrir Dez/26 funciona e remove saldo restante + encargos!
        store.restoreCreditInvoiceAction(
            previousTransactions = payJan.previousTransactions,
            fixedBillKeys = payJan.affectedFixedBillKeys,
            markFixedPaid = false,
            paymentIdToRemove = payJan.createdPaymentId
        )
        val reopened = store.reopenCreditInvoice(YearMonth.of(2026, 12), nubank.id, LocalDate.of(2026, 12, 2))
        assertTrue(reopened.success)
        assertEquals(1, store.state.value.transactions.size)
        assertEquals(PaymentStatus.PENDING, store.state.value.transactions.first().status)
        assertTrue(store.state.value.creditInvoicePayments.isEmpty())

        // Desfazer reabertura restaura estado parcial exato!
        store.undoReopenCreditInvoice(reopened)
        assertEquals(3, store.state.value.transactions.size)
        assertEquals(1, store.state.value.creditInvoicePayments.size)
    }

    // 8. Antecipação de parcelas com e sem desconto + validações + desfazer
    @Test
    fun `antecipacao de parcelas proximas e ultimas com desconto valida fatura aberta e desfaz`() {
        store.upsertCreditCard(nubank)
        val parcelas = gerarParcelasCredito(
            nome = "Celular",
            valorTotal = BigDecimal("100.00"),
            categoria = "Compras e Pessoal",
            dataCompra = LocalDate.of(2026, 12, 1),
            formaPagamento = "Crédito",
            primeiraParcelaStatus = PaymentStatus.PENDING,
            primeiraFatura = YearMonth.of(2027, 1),
            faturaDia = 5,
            totalParcelas = 3,
            groupId = "grp-cel",
            cardId = nubank.id
        )
        // Soma exata em centavos: 33.33 + 33.33 + 33.34 = 100.00
        assertEquals(10_000L, calcularPlanoParcelamento(BigDecimal("100.00"), 3).valores.sumOf { (it * BigDecimal(100)).toLong() })
        store.upsertTransactionsBatch(parcelas)
        runBlocking { store.awaitIdle() }

        // Em 15/12, fatura 2027-01 está aberta (fecha 25/12); 2026-12 já fechou (25/11)
        assertFalse(store.anticipateInstallments("grp-cel", 1, true, YearMonth.of(2026, 12), 0L, LocalDate.of(2026, 12, 15)).success)
        // Desconto maior que valor da última parcela (33.34) deve falhar
        assertFalse(store.anticipateInstallments("grp-cel", 1, true, YearMonth.of(2027, 1), 4_000L, LocalDate.of(2026, 12, 15)).success)

        // Antecipar última parcela (33.34) com desconto de 3.34 -> 30.00 em 2027-01
        val ant = store.anticipateInstallments("grp-cel", 1, true, YearMonth.of(2027, 1), 334L, LocalDate.of(2026, 12, 15))
        assertTrue(ant.success)
        val moved = store.state.value.transactions.first { it.nome.endsWith("(3/3)") }
        assertEquals("2027-01", moved.faturaYm)
        assertEquals(BigDecimal("30.00"), moved.valor)

        // Desfazer volta exato para 2027-03 / 33.34
        store.undoAnticipateInstallments(ant.previousItems)
        val restored = store.state.value.transactions.first { it.nome.endsWith("(3/3)") }
        assertEquals("2027-03", restored.faturaYm)
        assertEquals(BigDecimal("33.34"), restored.valor)

        // Antecipar próxima parcela (fromEnd = false) sem desconto -> traz (2/3) de 2027-02 para 2027-01
        val antNext = store.anticipateInstallments("grp-cel", 1, false, YearMonth.of(2027, 1), 0L, LocalDate.of(2026, 12, 15))
        assertTrue(antNext.success)
        val movedNext = store.state.value.transactions.first { it.nome.endsWith("(2/3)") }
        assertEquals("2027-01", movedNext.faturaYm)
        assertEquals(BigDecimal("33.33"), movedNext.valor)
        store.undoAnticipateInstallments(antNext.previousItems)
        assertEquals("2027-02", store.state.value.transactions.first { it.nome.endsWith("(2/3)") }.faturaYm)

        // Antecipar múltiplas parcelas (count = 2, fromEnd = true) com desconto de R$ 5,00 (33.33 + 33.34 - 5.00 = 61.67)
        val antMulti = store.anticipateInstallments("grp-cel", 2, true, YearMonth.of(2027, 1), 500L, LocalDate.of(2026, 12, 15))
        assertTrue(antMulti.success)
        val moved2 = store.state.value.transactions.first { it.nome.endsWith("(2/3)") }
        val moved3 = store.state.value.transactions.first { it.nome.endsWith("(3/3)") }
        assertEquals("2027-01", moved2.faturaYm)
        assertEquals("2027-01", moved3.faturaYm)
        val sumAntCents = ((moved2.valor + moved3.valor) * BigDecimal(100)).toLong()
        assertEquals(6_167L, sumAntCents)
        store.undoAnticipateInstallments(antMulti.previousItems)
        assertEquals("2027-02", store.state.value.transactions.first { it.nome.endsWith("(2/3)") }.faturaYm)
        assertEquals("2027-03", store.state.value.transactions.first { it.nome.endsWith("(3/3)") }.faturaYm)
        assertEquals(BigDecimal("33.33"), store.state.value.transactions.first { it.nome.endsWith("(2/3)") }.valor)
        assertEquals(BigDecimal("33.34"), store.state.value.transactions.first { it.nome.endsWith("(3/3)") }.valor)
    }

    // 9. Ajuste obrigatório — SALDO: CreditInvoicePayment não desconta em dobro; legado PAID continua funcionando
    @Test
    fun `saldo nao desconta item quitado por CreditInvoicePayment duas vezes e preserva regra legada`() {
        store.upsertCreditCard(nubank)
        // Item quitado via CreditInvoicePayment (v20)
        store.upsertTransaction(purchaseTx("tx-new", "Nova", "200.00", "2026-12", dataIso = "2026-11-10"))
        // Item legado PAID sem CreditInvoicePayment
        store.upsertTransaction(purchaseTx("tx-legacy", "Legado", "80.00", "2026-12", dataIso = "2026-11-05", status = PaymentStatus.PAID_OR_RECEIVED))
        // Receita recebida em Dez/26
        store.upsertTransaction(
            TransactionItem("inc-1", TransactionType.INCOME, "Salário", BigDecimal("1000.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )
        runBlocking { store.awaitIdle() }

        store.payCreditInvoiceFull(YearMonth.of(2026, 12), nubank.id, paymentDate = LocalDate.of(2026, 12, 5))
        runBlocking { store.awaitIdle() }

        val st = store.state.value
        val decTxs = st.transactions.filter { it.effectiveYearMonth() == YearMonth.of(2026, 12) }
        // Saídas em Dez/26 = 200 (via CreditInvoicePayment) + 80 (legado PAID sem payment) = 280.00
        assertEquals(28_000L, calculateRealizedExpensesCents(YearMonth.of(2026, 12), st, decTxs, emptyList()))
        assertEquals(BigDecimal("720.00"), calculateRealizedBalance(YearMonth.of(2026, 12), st, decTxs, LocalDate.of(2026, 12, 10)))
    }

    // 10. Ajuste obrigatório — QUINZENA + ROLLOVER: fatura de Janeiro paga em Dezembro
    @Test
    fun `fatura de janeiro paga em dezembro sai no realizado e rollover de dezembro e mantem categoria em janeiro`() {
        store.upsertCreditCard(nubank)
        store.updateSettings(AppSettings(salarioDia01 = BigDecimal("2000.00"), salarioDia15 = BigDecimal("1000.00"), mensalUnico = false))
        store.upsertTransaction(
            TransactionItem("sal-dec", TransactionType.INCOME, "Salário 1ª Quinzena", BigDecimal("2000.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )
        // Compra em Dez que vence em Jan/2027 (dia 05 -> 1ª quinzena na previsão)
        store.upsertTransaction(purchaseTx("tx-jan", "Compra Jan", "600.00", "2027-01", dataIso = "2026-12-10"))
        runBlocking { store.awaitIdle() }

        // ANTES de pagar: previsão de Jan/27 está na Q1 (vencimento dia 05); Dez/26 tem saldo realizado 2000.00
        val janPlanBefore = calcularPlanoOrcamentoQuinzenal(YearMonth.of(2027, 1), store.state.value, hoje = LocalDate.of(2026, 12, 20))
        assertEquals(BigDecimal("600.00"), janPlanBefore.q1.variableSpent)
        assertEquals(BigDecimal("0.00"), janPlanBefore.q2.variableSpent)

        val decPlanBefore = calcularPlanoOrcamentoQuinzenal(YearMonth.of(2026, 12), store.state.value, hoje = LocalDate.of(2026, 12, 20))
        assertEquals(BigDecimal("2000.00"), decPlanBefore.q1.realizedCashBalance)
        assertEquals(BigDecimal("0.00"), decPlanBefore.q2.realizedCashBalance)

        // PAGA a fatura de Janeiro em 20/12 (2ª quinzena de Dezembro!)
        store.payCreditInvoiceFull(YearMonth.of(2027, 1), nubank.id, paymentDate = LocalDate.of(2026, 12, 20))
        runBlocking { store.awaitIdle() }

        val stAfter = store.state.value
        // Saldo realizado de Dez/26 caiu para 1400.00 (saída na Q2 de Dezembro!)
        val decPlanAfter = calcularPlanoOrcamentoQuinzenal(YearMonth.of(2026, 12), stAfter, hoje = LocalDate.of(2026, 12, 20))
        assertEquals(BigDecimal("2000.00"), decPlanAfter.q1.realizedCashBalance)
        assertEquals(BigDecimal("-600.00"), decPlanAfter.q2.realizedCashBalance)

        // Em Jan/27, a saída NÃO é descontada de novo do saldo realizado de Janeiro, e a categoria continua em Jan/27!
        val janTxs = stAfter.transactions.filter { it.effectiveYearMonth() == YearMonth.of(2027, 1) }
        assertEquals(BigDecimal("0.00"), calculateRealizedBalance(YearMonth.of(2027, 1), stAfter, janTxs, LocalDate.of(2027, 1, 10)))
        val janBudget = calcularOrcamentoMensal(YearMonth.of(2027, 1), stAfter, janTxs, LocalDate.of(2027, 1, 10))
        assertEquals(60_000L, janBudget.unbudgeted.first { it.key == "Alimentação" }.spentCents)

        // MonthRolloverRules para Jan/27 (olhando sobra de Dez/26) já desconta os 600 pagos em Dez/26 -> sobra = 1400.00!
        val rollover = calculateMonthRolloverOffer(YearMonth.of(2027, 1), stAfter, hoje = LocalDate.of(2027, 1, 2))
        assertNotNull(rollover)
        assertEquals(BigDecimal("1400.00"), rollover!!.realizedSurplus)
    }

    // 11. CSV e estorno (signedCategoryExpenseCents)
    @Test
    fun `csv e estorno classificam tipos de credito corretamente`() {
        val refund = store.recordCreditRefund(nubank.id, YearMonth.of(2026, 12), "Devolução", 5_000L, "Compras e Pessoal", "2026-12-03")
        assertNotNull(refund)
        assertEquals(-5_000L, signedCategoryExpenseCents(refund!!))
        val csv = buildMonthCsv(YearMonth.of(2026, 12), store.state.value, YearMonth.of(2026, 12))
        assertTrue(csv.contains("Estorno Crédito"))
    }

    // 12. Cenário completo solicitado: saldo 5000, limite 3000, compra 1000, adianta 300 aberta, parcial 500 fechada, reabre
    @Test
    fun `cenario real completo saldo 5000 limite 3000 compra 1000 adianta 300 parcial 500 e reabre`() {
        val card = CreditCard(
            id = "card-cenario",
            nome = "Cartão Cenário",
            diaFechamento = 10,
            diaVencimento = 20,
            isDefault = true,
            limite = BigDecimal("3000.00")
        )
        val dez = YearMonth.of(2026, 12)
        val jan = YearMonth.of(2027, 1)

        fun snapshot(today: LocalDate) {
            runBlocking { store.awaitIdle() }
        }

        fun balanceOn(today: LocalDate): BigDecimal {
            val st = store.state.value
            val txsDez = st.transactions.filter { it.effectiveYearMonth() == dez }
            return calculateRealizedBalance(dez, st, txsDez, today)
        }

        store.upsertCreditCard(card)
        store.upsertTransaction(
            TransactionItem(
                id = "inc-5000",
                tipo = TransactionType.INCOME,
                nome = "Saldo Inicial",
                valor = BigDecimal("5000.00"),
                categoria = "Salário",
                dataIso = "2026-12-01",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        snapshot(LocalDate.of(2026, 12, 1))

        // Passo 0: Inicial
        val s0Dec = calculateInvoiceSummary(dez, store.state.value, card.id, LocalDate.of(2026, 12, 1))
        val l0 = calculateCreditLimitSummary(store.state.value, card.id, LocalDate.of(2026, 12, 1))!!
        assertEquals(BigDecimal("5000.00"), balanceOn(LocalDate.of(2026, 12, 1)))
        assertEquals(0L, s0Dec.pendingTotalCents)
        assertEquals(InvoiceStatus.EMPTY, s0Dec.status)
        assertEquals(0L, l0.usedLimitCents)
        assertEquals(300_000L, l0.availableLimitCents)

        // Passo 1: Compra de R$ 1.000,00 em 2026-12-02 (fatura aberta)
        store.upsertTransaction(
            TransactionItem(
                id = "compra-1000",
                tipo = TransactionType.EXPENSE,
                nome = "Notebook",
                valor = BigDecimal("1000.00"),
                categoria = "Compras e Pessoal",
                dataIso = "2026-12-02",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = "2026-12",
                faturaDia = 20,
                cardId = card.id,
                creditEntryType = CreditEntryType.PURCHASE
            )
        )
        snapshot(LocalDate.of(2026, 12, 2))

        val s1Dec = calculateInvoiceSummary(dez, store.state.value, card.id, LocalDate.of(2026, 12, 2))
        val l1 = calculateCreditLimitSummary(store.state.value, card.id, LocalDate.of(2026, 12, 2))!!
        assertEquals(BigDecimal("5000.00"), balanceOn(LocalDate.of(2026, 12, 2)))
        assertEquals(100_000L, s1Dec.pendingTotalCents)
        assertEquals(InvoiceStatus.OPEN, s1Dec.status)
        assertEquals(100_000L, l1.usedLimitCents)
        assertEquals(200_000L, l1.availableLimitCents)

        // Passo 2: Adiantar R$ 300,00 em 2026-12-05 com a fatura aberta
        val advRes = store.advanceOpenCreditInvoice(
            anoMes = dez,
            cardId = card.id,
            amountCents = 30_000L,
            paymentDate = LocalDate.of(2026, 12, 5),
            today = LocalDate.of(2026, 12, 5)
        )
        assertTrue(advRes.success)
        snapshot(LocalDate.of(2026, 12, 5))

        val s2Dec = calculateInvoiceSummary(dez, store.state.value, card.id, LocalDate.of(2026, 12, 5))
        val l2 = calculateCreditLimitSummary(store.state.value, card.id, LocalDate.of(2026, 12, 5))!!
        assertEquals(BigDecimal("4700.00"), balanceOn(LocalDate.of(2026, 12, 5)))
        assertEquals(70_000L, s2Dec.pendingTotalCents)
        assertEquals(InvoiceStatus.OPEN, s2Dec.status)
        assertEquals(70_000L, l2.usedLimitCents)
        assertEquals(230_000L, l2.availableLimitCents)

        // Passo 3: Após fechamento (12/12, fechou dia 10)
        val s3Dec = calculateInvoiceSummary(dez, store.state.value, card.id, LocalDate.of(2026, 12, 12))
        val l3 = calculateCreditLimitSummary(store.state.value, card.id, LocalDate.of(2026, 12, 12))!!
        assertEquals(BigDecimal("4700.00"), balanceOn(LocalDate.of(2026, 12, 12)))
        assertEquals(70_000L, s3Dec.pendingTotalCents)
        assertEquals(InvoiceStatus.CLOSED, s3Dec.status)
        assertEquals(70_000L, l3.usedLimitCents)
        assertEquals(230_000L, l3.availableLimitCents)

        // Passo 4: Pagamento parcial de R$ 500,00 sem juros em 15/12
        val partialRes = store.payCreditInvoicePartial(
            anoMes = dez,
            cardId = card.id,
            paidAmountCents = 50_000L,
            chargesCents = 0L,
            paymentDate = LocalDate.of(2026, 12, 15),
            today = LocalDate.of(2026, 12, 15)
        )
        assertTrue(partialRes.success)
        snapshot(LocalDate.of(2026, 12, 15))

        val s4Dec = calculateInvoiceSummary(dez, store.state.value, card.id, LocalDate.of(2026, 12, 15))
        val s4Jan = calculateInvoiceSummary(jan, store.state.value, card.id, LocalDate.of(2026, 12, 15))
        val l4 = calculateCreditLimitSummary(store.state.value, card.id, LocalDate.of(2026, 12, 15))!!
        assertEquals(BigDecimal("4200.00"), balanceOn(LocalDate.of(2026, 12, 15)))
        assertEquals(0L, s4Dec.pendingTotalCents)
        assertEquals(InvoiceStatus.PAID, s4Dec.status)
        assertEquals(20_000L, s4Jan.carryoverCents)
        assertEquals(20_000L, s4Jan.pendingTotalCents)
        assertEquals(InvoiceStatus.OPEN, s4Jan.status)
        assertEquals(20_000L, l4.usedLimitCents)
        assertEquals(280_000L, l4.availableLimitCents)

        // Passo 5: Reabrir fatura de Dezembro em 16/12
        val reopenRes = store.reopenCreditInvoice(dez, card.id, LocalDate.of(2026, 12, 16))
        assertTrue(reopenRes.success)
        snapshot(LocalDate.of(2026, 12, 16))

        val s5Dec = calculateInvoiceSummary(dez, store.state.value, card.id, LocalDate.of(2026, 12, 16))
        val s5Jan = calculateInvoiceSummary(jan, store.state.value, card.id, LocalDate.of(2026, 12, 16))
        val l5 = calculateCreditLimitSummary(store.state.value, card.id, LocalDate.of(2026, 12, 16))!!
        assertEquals(BigDecimal("4700.00"), balanceOn(LocalDate.of(2026, 12, 16)))
        assertEquals(70_000L, s5Dec.pendingTotalCents)
        assertEquals(InvoiceStatus.CLOSED, s5Dec.status)
        assertEquals(0L, s5Jan.pendingTotalCents)
        assertEquals(InvoiceStatus.EMPTY, s5Jan.status)
        assertEquals(70_000L, l5.usedLimitCents)
        assertEquals(230_000L, l5.availableLimitCents)
    }

    // 13. ReminderScheduler usa calculateInvoiceSummary
    @Test
    fun `ReminderScheduler usa calculateInvoiceSummary tratando estorno adiantamento carryover encargos e pagamento`() {
        val cardA = CreditCard(id = "rem-a", nome = "Cartão A", diaFechamento = 8, diaVencimento = 15, isDefault = true)
        val cardB = CreditCard(id = "rem-b", nome = "Cartão B", diaFechamento = 8, diaVencimento = 15, isDefault = false)
        val cardC = CreditCard(id = "rem-c", nome = "Cartão C", diaFechamento = 8, diaVencimento = 15, isDefault = false)
        val cardSat = CreditCard(id = "rem-sat", nome = "Cartão Sábado", diaFechamento = 25, diaVencimento = 5, isDefault = false)

        store.upsertCreditCard(cardA)
        store.upsertCreditCard(cardB)
        store.upsertCreditCard(cardC)
        store.upsertCreditCard(cardSat)

        fun tx(id: String, cardId: String, valor: String, type: CreditEntryType, faturaYm: String = "2026-12", dia: Int = 15) =
            TransactionItem(
                id = id,
                tipo = TransactionType.EXPENSE,
                nome = "$type $id",
                valor = BigDecimal(valor),
                categoria = "Outros",
                dataIso = "2026-12-01",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = faturaYm,
                faturaDia = dia,
                cardId = cardId,
                creditEntryType = type
            )

        // Cartão A: 500 + 200 (carryover) + 25 (charge) - 100 (refund) - 150 (advance) = 475.00
        store.upsertTransactionsBatch(
            listOf(
                tx("a-p", cardA.id, "500.00", CreditEntryType.PURCHASE),
                tx("a-c", cardA.id, "200.00", CreditEntryType.CARRYOVER),
                tx("a-ch", cardA.id, "25.00", CreditEntryType.CHARGE),
                tx("a-r", cardA.id, "100.00", CreditEntryType.REFUND),
                tx("a-a", cardA.id, "150.00", CreditEntryType.ADVANCE),
                // Cartão B: zerado por estorno (100 - 100 = 0)
                tx("b-p", cardB.id, "100.00", CreditEntryType.PURCHASE),
                tx("b-r", cardB.id, "100.00", CreditEntryType.REFUND),
                // Cartão C: será pago
                tx("c-p", cardC.id, "250.00", CreditEntryType.PURCHASE),
                // Cartão Sábado: vence 2026-12-05 (sábado -> segunda 2026-12-07)
                tx("s-p", cardSat.id, "300.00", CreditEntryType.PURCHASE, dia = 5)
            )
        )
        runBlocking { store.awaitIdle() }

        store.payCreditInvoiceFull(YearMonth.of(2026, 12), cardC.id, paymentDate = LocalDate.of(2026, 12, 14))
        runBlocking { store.awaitIdle() }

        val reminders14 = ReminderScheduler.resolveDueCardInvoicesForReminder(
            state = store.state.value,
            hoje = LocalDate.of(2026, 12, 14),
            antecedencia = 2
        )
        assertEquals(1, reminders14.size)
        assertEquals(cardA.id, reminders14.first().cardId)
        assertEquals(BigDecimal("475.00"), reminders14.first().total)
        assertEquals(1L, reminders14.first().diffDays)

        // Vencimento em sábado (2026-12-05) checado no domingo (2026-12-06) -> diffDays = 0 (não atrasado antes de segunda 07)
        val remindersSun = ReminderScheduler.resolveDueCardInvoicesForReminder(
            state = store.state.value,
            hoje = LocalDate.of(2026, 12, 6),
            antecedencia = 2
        )
        val satSun = remindersSun.first { it.cardId == cardSat.id }
        assertEquals(BigDecimal("300.00"), satSun.total)
        assertEquals(0L, satSun.diffDays)

        // Checado na terça (2026-12-08) -> diffDays = -1 (1 dia após cutoff segunda 07)
        val remindersTue = ReminderScheduler.resolveDueCardInvoicesForReminder(
            state = store.state.value,
            hoje = LocalDate.of(2026, 12, 8),
            antecedencia = 2
        )
        val satTue = remindersTue.first { it.cardId == cardSat.id }
        assertEquals(-1L, satTue.diffDays)
    }

    // 14. Reversão em memória e disco quando o SQLite falha
    @Test
    fun `falha no SQLite faz rollback atomico emite persistenceErrors e reverte estado em memoria`() {
        store.upsertCreditCard(nubank)
        store.upsertTransaction(purchaseTx("p-fail", "Compra Falha", "350.00", "2026-12", dataIso = "2026-11-10"))
        runBlocking { store.awaitIdle() }

        val helper = FinanceDbHelper(context)
        val db = helper.writableDatabase
        db.execSQL(
            """
            CREATE TRIGGER test_abort_credit_payment
            BEFORE INSERT ON credit_invoice_payments
            BEGIN
                SELECT RAISE(ABORT, 'simulated_sqlite_failure');
            END;
            """.trimIndent()
        )
        try {
            val emittedError = runBlocking {
                val errorDeferred = CompletableDeferred<String>()
                val collector = launch(Dispatchers.Unconfined) {
                    store.persistenceErrors.collect { msg ->
                        errorDeferred.complete(msg)
                    }
                }
                store.payCreditInvoiceFull(
                    anoMes = YearMonth.of(2026, 12),
                    cardId = nubank.id,
                    paymentDate = LocalDate.of(2026, 12, 5)
                )
                store.awaitIdle()
                val msg = withTimeout(5_000L) { errorDeferred.await() }
                collector.cancel()
                msg
            }

            assertTrue(emittedError.isNotBlank())
            // Estado em memória revertido ao estado exato do disco
            val memTx = store.state.value.transactions.first { it.id == "p-fail" }
            assertEquals(PaymentStatus.PENDING, memTx.status)
            assertTrue(store.state.value.creditInvoicePayments.isEmpty())

            // Disco confirma rollback atômico
            db.rawQuery("SELECT COUNT(*) FROM credit_invoice_payments", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            db.rawQuery("SELECT status FROM transactions WHERE id = 'p-fail'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(PaymentStatus.PENDING.name, c.getString(0))
            }
        } finally {
            db.execSQL("DROP TRIGGER IF EXISTS test_abort_credit_payment")
            helper.close()
        }
    }

    // 15. Filtros da fatura, resumo por categoria e visibilidade de compras no crédito em Lançamentos
    @Test
    fun `resolveInvoiceItems e categoria da fatura filtram corretamente e compras seguem visiveis em Lancamentos`() {
        val netflix = FixedBill(
            id = "fb-n",
            nome = "Netflix",
            categoria = "Lazer e Assinaturas",
            valor = BigDecimal("50.00"),
            diaVencimento = 5,
            formaPagamento = "Crédito",
            inicioYm = "2026-12",
            cardId = nubank.id
        )
        val txs = listOf(
            purchaseTx("av1", "Mercado", "200.00", "2026-12", categoria = "Alimentação"),
            purchaseTx("pa1", "Tênis (1/3)", "100.00", "2026-12", categoria = "Compras e Pessoal", groupId = "grp-t"),
            TransactionItem(
                id = "rf1", tipo = TransactionType.EXPENSE, nome = "Estorno Mercado",
                valor = BigDecimal("50.00"), categoria = "Alimentação", dataIso = "2026-12-11",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2026-12",
                faturaDia = 5, cardId = nubank.id, creditEntryType = CreditEntryType.REFUND
            ),
            TransactionItem(
                id = "ad1", tipo = TransactionType.EXPENSE, nome = "Adiantamento",
                valor = BigDecimal("40.00"), categoria = "Outros", dataIso = "2026-12-12",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2026-12",
                faturaDia = 5, cardId = nubank.id, creditEntryType = CreditEntryType.ADVANCE
            ),
            TransactionItem(
                id = "co1", tipo = TransactionType.EXPENSE, nome = "Saldo restante fatura 11/26",
                valor = BigDecimal("60.00"), categoria = "Outros", dataIso = "2026-12-01",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2026-12",
                faturaDia = 5, cardId = nubank.id, creditEntryType = CreditEntryType.CARRYOVER
            )
        )
        val state = FinanceUiState(creditCards = listOf(nubank), transactions = txs, fixedBills = listOf(netflix))
        val ym = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 10)

        assertEquals(6, resolveInvoiceItems(ym, state, nubank.id, InvoiceFilter.ALL, today).totalCount)
        val oneShot = resolveInvoiceItems(ym, state, nubank.id, InvoiceFilter.ONE_SHOT, today)
        assertEquals(2, oneShot.transactions.size) // av1 + co1
        assertEquals(1, oneShot.fixedBills.size) // netflix
        assertEquals(1, resolveInvoiceItems(ym, state, nubank.id, InvoiceFilter.INSTALLMENTS, today).totalCount)
        assertEquals(2, resolveInvoiceItems(ym, state, nubank.id, InvoiceFilter.REFUNDS, today).totalCount)

        // Categorias: Alimentação 200-50=150, Compras 100, Lazer 50; ADVANCE e CARRYOVER fora (soma 300)
        val breakdown = calculateInvoiceCategoryBreakdown(ym, state, nubank.id, today)
        assertEquals(3, breakdown.size)
        assertEquals("Alimentação", breakdown[0].category)
        assertEquals(15_000L, breakdown[0].amountCents)
        assertEquals("Compras e Pessoal", breakdown[1].category)
        assertEquals(10_000L, breakdown[1].amountCents)
        assertEquals("Lazer e Assinaturas", breakdown[2].category)
        assertEquals(5_000L, breakdown[2].amountCents)
        assertEquals(100, breakdown.sumOf { it.percentInt })

        // Todas as compras no crédito seguem em despesasVar (visíveis e pesquisáveis em Lançamentos)
        val resumo = calcularResumoMensal(ym, state, hojeYm = ym)
        assertTrue(resumo.despesasVar.any { it.id == "av1" })
        assertTrue(resumo.despesasVar.any { it.id == "pa1" })
    }

    // 16. Helpers de reabertura e prévia de antecipação
    @Test
    fun `helpers de reabertura e previa de antecipacao calculam valores exatos`() {
        store.upsertCreditCard(nubank)
        store.upsertTransactionsBatch(
            listOf(
                purchaseTx("p-dec", "Compra Dez", "300.00", "2026-12", dataIso = "2026-11-10"),
                purchaseTx("g1", "TV (1/3)", "100.00", "2027-01", groupId = "grp-tv"),
                purchaseTx("g2", "TV (2/3)", "100.00", "2027-02", groupId = "grp-tv"),
                purchaseTx("g3", "TV (3/3)", "100.00", "2027-03", groupId = "grp-tv")
            )
        )
        runBlocking { store.awaitIdle() }

        val dez = YearMonth.of(2026, 12)
        assertFalse(canReopenInvoiceScope(dez, store.state.value, nubank.id, LocalDate.of(2026, 12, 1)))
        assertEquals(0L, reopenRefundBalanceCents(dez, store.state.value, nubank.id, LocalDate.of(2026, 12, 1)))

        store.payCreditInvoiceFull(dez, nubank.id, paymentDate = LocalDate.of(2026, 12, 5))
        runBlocking { store.awaitIdle() }
        assertTrue(canReopenInvoiceScope(dez, store.state.value, nubank.id, LocalDate.of(2026, 12, 6)))
        assertEquals(30_000L, reopenRefundBalanceCents(dez, store.state.value, nubank.id, LocalDate.of(2026, 12, 6)))

        val group = calculateActiveInstallmentGroups(store.state.value, nubank.id).first()
        val targets = openTargetInvoicesForAnticipation(group, store.state.value, LocalDate.of(2026, 12, 10))
        assertTrue(targets.contains(YearMonth.of(2027, 1)))

        val prevLast = previewAnticipateInstallments(group, 2, true, YearMonth.of(2027, 1), 1_500L)
        assertEquals(2, prevLast.availableCount)
        assertEquals(listOf("g2", "g3"), prevLast.selectedItems.map { it.id })
        assertEquals(20_000L, prevLast.originalSumCents)
        assertEquals(18_500L, prevLast.finalSumCents)

        val prevNext = previewAnticipateInstallments(group, 1, false, YearMonth.of(2027, 1), 0L)
        assertEquals(listOf("g2"), prevNext.selectedItems.map { it.id })
        assertEquals(10_000L, prevNext.finalSumCents)
    }

    // 17. Fase 4 — Ajuste 1: edição remove valor antigo (e parcelas) antes de calcular limite e fatura
    @Test
    fun `fase4 previa e simulador removem valor antigo e parcelas na edicao`() {
        val cardA = CreditCard(
            id = "edit-a", nome = "Cartão A", diaFechamento = 25, diaVencimento = 5,
            isDefault = true, limite = BigDecimal("1000.00")
        )
        val cardB = CreditCard(
            id = "edit-b", nome = "Cartão B", diaFechamento = 25, diaVencimento = 5,
            isDefault = false, limite = BigDecimal("1000.00")
        )
        val existingSingle = TransactionItem(
            id = "tx-single", tipo = TransactionType.EXPENSE, nome = "Compra Antiga",
            valor = BigDecimal("600.00"), categoria = "Compras e Pessoal",
            dataIso = "2027-01-10", formaPagamento = "Crédito",
            status = PaymentStatus.PENDING, faturaYm = "2027-02", faturaDia = 5,
            cardId = cardA.id, creditEntryType = CreditEntryType.PURCHASE
        )
        val stateSingle = FinanceUiState(
            creditCards = listOf(cardA, cardB),
            transactions = listOf(existingSingle)
        )
        // Editar de R$ 600 para R$ 800 no mesmo cartão: deve descontar os R$ 600 antigos -> livre antes 1000, livre depois 200 (NÃO estouro de 400!)
        val prevSingle = previewCreditPurchaseImpact(
            state = stateSingle,
            card = cardA,
            purchaseDate = LocalDate.of(2027, 1, 10),
            targetYm = YearMonth.of(2027, 2),
            totalPurchaseCents = 80_000L,
            installmentsCount = 1,
            editingItem = existingSingle,
            today = LocalDate.of(2027, 1, 10)
        )
        assertEquals(100_000L, prevSingle.availableLimitBeforeCents)
        assertEquals(20_000L, prevSingle.availableLimitAfterCents)
        assertFalse(prevSingle.exceedsLimitAfter)
        assertEquals(0L, prevSingle.targetInvoiceBeforeCents)
        assertEquals(80_000L, prevSingle.targetInvoiceAfterCents)

        // Edição de parcela trocando do Cartão A para o Cartão B com propagação às irmãs
        val p1 = existingSingle.copy(id = "p1", nome = "Celular (1/3)", valor = BigDecimal("200.00"), faturaYm = "2027-02", installmentGroupId = "grp-cel")
        val p2 = existingSingle.copy(id = "p2", nome = "Celular (2/3)", valor = BigDecimal("200.00"), faturaYm = "2027-03", installmentGroupId = "grp-cel")
        val p3 = existingSingle.copy(id = "p3", nome = "Celular (3/3)", valor = BigDecimal("200.00"), faturaYm = "2027-04", installmentGroupId = "grp-cel")
        val stateParcel = FinanceUiState(
            creditCards = listOf(cardA, cardB),
            transactions = listOf(p1, p2, p3)
        )
        val prevMoveCard = previewCreditPurchaseImpact(
            state = stateParcel,
            card = cardB,
            purchaseDate = LocalDate.of(2027, 1, 10),
            targetYm = YearMonth.of(2027, 2),
            totalPurchaseCents = 25_000L,
            installmentsCount = 1,
            editingItem = p1,
            propagateCardChangeToSiblings = true,
            today = LocalDate.of(2027, 1, 10)
        )
        // Irmãs p2 (200) e p3 (200) foram movidas para o Cartão B -> livre antes no B = 1000 - 400 = 600, depois = 600 - 250 = 350
        assertEquals(60_000L, prevMoveCard.availableLimitBeforeCents)
        assertEquals(35_000L, prevMoveCard.availableLimitAfterCents)
        assertEquals(0L, prevMoveCard.targetInvoiceBeforeCents)
        assertEquals(25_000L, prevMoveCard.targetInvoiceAfterCents)

        // Simulador removendo o grupo inteiro antes de recalcular (3x de 200 -> simular 3x de 300 = 900)
        val simEditGroup = simulateInstallmentPurchase(
            state = stateParcel.copy(settings = AppSettings(salarioDia01 = BigDecimal("3000.00"), mensalUnico = true)),
            card = cardA,
            totalPurchaseCents = 90_000L,
            installmentsCount = 3,
            purchaseDate = LocalDate.of(2027, 1, 10),
            editingItem = p1,
            excludeInstallmentGroup = true,
            today = LocalDate.of(2027, 1, 10)
        )
        assertEquals(0L, simEditGroup.usedLimitBeforeCents)
        assertEquals(100_000L, simEditGroup.availableLimitBeforeCents)
        assertEquals(10_000L, simEditGroup.availableLimitAfterCents)
        assertFalse(simEditGroup.exceedsLimitAfter)
        assertEquals(0L, simEditGroup.monthImpacts.first().currentCardInvoiceCents)
        assertEquals(30_000L, simEditGroup.monthImpacts.first().newCardInvoiceCents)
        assertEquals(30_000L, simEditGroup.monthImpacts.last().newCardInvoiceCents)
    }

    // 18. Fase 4 — Ajuste 2: aviso claro quando fatura de destino já está fechada ou paga
    @Test
    fun `fase4 detecta fatura fechada e paga em previa e simulador`() {
        val card = CreditCard(
            id = "warn-card", nome = "Cartão Aviso", diaFechamento = 10, diaVencimento = 20,
            isDefault = true, limite = BigDecimal("2000.00")
        )
        val state = FinanceUiState(
            creditCards = listOf(card),
            transactions = listOf(
                TransactionItem(
                    id = "paid-nov", tipo = TransactionType.EXPENSE, nome = "Compra Nov",
                    valor = BigDecimal("100.00"), categoria = "Outros",
                    dataIso = "2026-11-01", formaPagamento = "Crédito",
                    status = PaymentStatus.PAID_OR_RECEIVED, faturaYm = "2026-11", faturaDia = 20,
                    cardId = card.id, creditEntryType = CreditEntryType.PURCHASE
                )
            ),
            creditInvoicePayments = listOf(
                CreditInvoicePayment(
                    id = "pay-nov", cardId = card.id, invoiceYm = "2026-11",
                    paymentDateIso = "2026-11-18", amountCents = 10_000L,
                    kind = CreditPaymentKind.FULL
                )
            )
        )
        val hoje = LocalDate.of(2026, 12, 15) // Fatura 2026-12 já fechou dia 10; 2026-11 já paga; 2027-01 aberta

        assertEquals(TargetInvoiceCycleWarning.PAID, evaluateTargetInvoiceCycleWarning(card, YearMonth.of(2026, 11), state, hoje))
        assertEquals(TargetInvoiceCycleWarning.CLOSED, evaluateTargetInvoiceCycleWarning(card, YearMonth.of(2026, 12), state, hoje))
        assertEquals(TargetInvoiceCycleWarning.NONE, evaluateTargetInvoiceCycleWarning(card, YearMonth.of(2027, 1), state, hoje))

        val prevClosed = previewCreditPurchaseImpact(
            state = state, card = card, purchaseDate = LocalDate.of(2026, 12, 5),
            targetYm = YearMonth.of(2026, 12), totalPurchaseCents = 20_000L, today = hoje
        )
        assertEquals(TargetInvoiceCycleWarning.CLOSED, prevClosed.cycleWarning)

        val simPaid = simulateInstallmentPurchase(
            state = state, card = card, totalPurchaseCents = 30_000L,
            installmentsCount = 2, purchaseDate = LocalDate.of(2026, 11, 2), today = hoje
        )
        assertEquals(TargetInvoiceCycleWarning.PAID, simPaid.firstInvoiceWarning)
        assertTrue(simPaid.hasAnyClosedOrPaidInvoice)
    }

    // 19. Fase 4 — Ajuste 3 e 4: soma todos os cartões na mesma quinzena sem dupla contagem
    @Test
    fun `fase4 fatura por quinzena soma todos os cartoes na mesma quinzena sem descontar em dobro`() {
        val card1 = CreditCard(id = "q-c1", nome = "Nubank", diaFechamento = 25, diaVencimento = 5, isDefault = true)
        val card2 = CreditCard(id = "q-c2", nome = "Inter", diaFechamento = 28, diaVencimento = 10, isDefault = false)
        val dez = YearMonth.of(2026, 12)
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2000.00"),
            salarioDia15 = BigDecimal("1500.00"),
            mensalUnico = false,
            diaPagamentoQ2 = 15
        )
        val state = FinanceUiState(
            settings = settings,
            creditCards = listOf(card1, card2),
            transactions = listOf(
                purchaseTx("t-c1", "Mercado", "600.00", "2026-12", dia = 5, cardId = card1.id),
                purchaseTx("t-c2", "Farmácia", "400.00", "2026-12", dia = 10, cardId = card2.id),
                TransactionItem(
                    id = "pix-1", tipo = TransactionType.EXPENSE, nome = "Aluguel Pix",
                    valor = BigDecimal("500.00"), categoria = "Moradia",
                    dataIso = "2026-12-03", formaPagamento = "Pix", status = PaymentStatus.PENDING
                )
            ),
            fixedBills = listOf(
                FixedBill(
                    id = "fb-cred", nome = "Streaming", categoria = "Lazer e Assinaturas",
                    valor = BigDecimal("100.00"), diaVencimento = 5, formaPagamento = "Crédito",
                    inicioYm = "2026-12", cardId = card1.id
                )
            ),
            creditInvoicePayments = listOf(
                // Adiantamento de R$ 200 feito em 02/12 na fatura de card1 (dez): pendente cai para 500, saída real = 200 + 500 = 700!
                CreditInvoicePayment(
                    id = "adv-c1", cardId = card1.id, invoiceYm = "2026-12",
                    paymentDateIso = "2026-12-02", amountCents = 20_000L,
                    kind = CreditPaymentKind.ADVANCE
                )
            )
        )
        // Lançamento de abatimento correspondente ao adiantamento na fatura
        val stateWithAdv = state.copy(
            transactions = state.transactions + TransactionItem(
                id = "tx-adv-c1", tipo = TransactionType.EXPENSE, nome = "Adiantamento fatura 12/26",
                valor = BigDecimal("200.00"), categoria = "Outros", dataIso = "2026-12-02",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2026-12",
                faturaDia = 5, cardId = card1.id, creditEntryType = CreditEntryType.ADVANCE
            )
        )

        // Selecionando APENAS card1: deve considerar soma das 2 faturas (card1: 600+100 = 700; card2: 400 -> total 1100!)
        val cov = calculateCreditInvoiceQuinzenaCoverage(
            invoiceYm = dez,
            state = stateWithAdv,
            selectedCardId = card1.id,
            today = LocalDate.of(2026, 12, 1)
        )
        assertEquals(InvoiceCoverageMode.QUINZENAL, cov.mode)
        assertEquals(1, cov.buckets.size)
        val q1 = cov.buckets.first()
        assertEquals(1, q1.quinzenaIndex)
        assertEquals(2, q1.cardsCountInQuinzena)
        assertEquals(50_000L, q1.selectedInvoiceCents) // pendente do card1 após adiantamento de 200
        assertEquals(110_000L, q1.allInvoicesInQuinzenaCents) // card1 (700) + card2 (400), fixa contada 1 vez!
        assertEquals(50_000L, q1.otherExpensesCents) // somente Aluguel Pix (500), fixa no crédito NÃO entrou em dobro!
        assertEquals(200_000L - 50_000L - 110_000L, q1.surplusAfterAllCents) // sobra exata R$ 400,00!
        assertTrue(q1.isCovered)
        assertEquals(QuinzenaReserveStatus.NOT_NEEDED, q1.reserveStatus)
    }

    // 20. Fase 4 — Ajuste 5: reserva limitada à sobra real da quinzena anterior (ou omitida se sem sobra / encerrada)
    @Test
    fun `fase4 reserva na quinzena anterior respeita sobra parcial sem sobra e encerrada`() {
        val cardQ2 = CreditCard(id = "rq2", nome = "Card Q2", diaFechamento = 10, diaVencimento = 20, isDefault = true)
        val dez = YearMonth.of(2026, 12)
        val settings = AppSettings(
            salarioDia01 = BigDecimal("1000.00"),
            salarioDia15 = BigDecimal("1000.00"),
            mensalUnico = false,
            diaPagamentoQ2 = 15
        )
        // Q2: renda 1000, fatura 1600 -> faltam 600
        val baseTx = listOf(purchaseTx("inv-q2", "Compra Grande", "1600.00", "2026-12", dia = 20, cardId = cardQ2.id))

        // Caso A: Q1 ainda aberta com sobra de 1000 (sobra >= 600) -> FULL_RESERVE_POSSIBLE, sugere 600
        val stFull = FinanceUiState(settings = settings, creditCards = listOf(cardQ2), transactions = baseTx)
        val covFull = calculateCreditInvoiceQuinzenaCoverage(dez, stFull, cardQ2.id, today = LocalDate.of(2026, 12, 5))
        val bFull = covFull.buckets.first()
        assertFalse(bFull.isCovered)
        assertEquals(60_000L, bFull.shortfallCents)
        assertEquals(QuinzenaReserveStatus.FULL_RESERVE_POSSIBLE, bFull.reserveStatus)
        assertEquals(60_000L, bFull.suggestedReserveCents)
        assertEquals(0L, bFull.uncoveredShortfallCents)

        // Caso B: Q1 ainda aberta com despesa de 700 -> sobra real 300 (< 600) -> PARTIAL_RESERVE_ONLY, sugere 300 e faltam 300!
        val stPartial = stFull.copy(
            transactions = baseTx + TransactionItem(
                id = "q1-exp", tipo = TransactionType.EXPENSE, nome = "Aluguel",
                valor = BigDecimal("700.00"), categoria = "Moradia",
                dataIso = "2026-12-03", formaPagamento = "Pix", status = PaymentStatus.PENDING
            )
        )
        val covPartial = calculateCreditInvoiceQuinzenaCoverage(dez, stPartial, cardQ2.id, today = LocalDate.of(2026, 12, 5))
        val bPartial = covPartial.buckets.first()
        assertEquals(QuinzenaReserveStatus.PARTIAL_RESERVE_ONLY, bPartial.reserveStatus)
        assertEquals(30_000L, bPartial.previousPeriodSurplusCents)
        assertEquals(30_000L, bPartial.suggestedReserveCents)
        assertEquals(30_000L, bPartial.uncoveredShortfallCents)

        // Caso C: Q1 ainda aberta sem sobra (despesa 1100) -> NO_SURPLUS, sugere 0!
        val stNoSurplus = stFull.copy(
            transactions = baseTx + TransactionItem(
                id = "q1-exp2", tipo = TransactionType.EXPENSE, nome = "Aluguel Alto",
                valor = BigDecimal("1100.00"), categoria = "Moradia",
                dataIso = "2026-12-03", formaPagamento = "Pix", status = PaymentStatus.PENDING
            )
        )
        val covNoSurplus = calculateCreditInvoiceQuinzenaCoverage(dez, stNoSurplus, cardQ2.id, today = LocalDate.of(2026, 12, 5))
        val bNoSurplus = covNoSurplus.buckets.first()
        assertEquals(QuinzenaReserveStatus.NO_SURPLUS, bNoSurplus.reserveStatus)
        assertEquals(0L, bNoSurplus.suggestedReserveCents)
        assertEquals(60_000L, bNoSurplus.uncoveredShortfallCents)

        // Caso D: já estamos em 16/12 (Q1 já passou!) -> PREVIOUS_PASSED, sugere 0!
        val covPassed = calculateCreditInvoiceQuinzenaCoverage(dez, stFull, cardQ2.id, today = LocalDate.of(2026, 12, 16))
        val bPassed = covPassed.buckets.first()
        assertEquals(QuinzenaReserveStatus.PREVIOUS_PASSED, bPassed.reserveStatus)
        assertEquals(0L, bPassed.suggestedReserveCents)
        assertEquals(60_000L, bPassed.uncoveredShortfallCents)

        // Caso E: fatura Q1 em Jan/27 checada em 02/01/27 -> Q2 de Dez/26 já passou -> PREVIOUS_PASSED!
        val cardQ1 = CreditCard(id = "rq1", nome = "Card Q1", diaFechamento = 25, diaVencimento = 5, isDefault = true)
        val stJanQ1 = FinanceUiState(
            settings = settings,
            creditCards = listOf(cardQ1),
            transactions = listOf(purchaseTx("inv-jan-q1", "Viagem", "1400.00", "2027-01", dia = 5, cardId = cardQ1.id))
        )
        val covJanPassed = calculateCreditInvoiceQuinzenaCoverage(YearMonth.of(2027, 1), stJanQ1, cardQ1.id, today = LocalDate.of(2027, 1, 2))
        assertEquals(QuinzenaReserveStatus.PREVIOUS_PASSED, covJanPassed.buckets.first().reserveStatus)
        assertEquals(0L, covJanPassed.buckets.first().suggestedReserveCents)
    }

    // 21. Fase 4 — Casos especiais: PAID, EMPTY, NO_INCOME, mensalUnico
    @Test
    fun `fase4 fatura por quinzena trata estados pagos vazios sem renda e mensal unico`() {
        val card = CreditCard(id = "sp-c", nome = "Card SP", diaFechamento = 25, diaVencimento = 5, isDefault = true)
        val dez = YearMonth.of(2026, 12)

        // EMPTY
        val covEmpty = calculateCreditInvoiceQuinzenaCoverage(
            dez, FinanceUiState(creditCards = listOf(card)), card.id, LocalDate.of(2026, 12, 1)
        )
        assertEquals(InvoiceCoverageMode.EMPTY, covEmpty.mode)

        // NO_INCOME
        val covNoInc = calculateCreditInvoiceQuinzenaCoverage(
            dez,
            FinanceUiState(
                creditCards = listOf(card),
                transactions = listOf(purchaseTx("sp1", "Item", "200.00", "2026-12", dia = 5, cardId = card.id))
            ),
            card.id,
            LocalDate.of(2026, 12, 1)
        )
        assertEquals(InvoiceCoverageMode.NO_INCOME, covNoInc.mode)

        // MONTHLY_SINGLE
        val covMonthly = calculateCreditInvoiceQuinzenaCoverage(
            dez,
            FinanceUiState(
                settings = AppSettings(salarioDia01 = BigDecimal("1000.00"), mensalUnico = true),
                creditCards = listOf(card),
                transactions = listOf(purchaseTx("sp1", "Item", "200.00", "2026-12", dia = 5, cardId = card.id))
            ),
            card.id,
            LocalDate.of(2026, 12, 1)
        )
        assertEquals(InvoiceCoverageMode.MONTHLY_SINGLE, covMonthly.mode)
        assertEquals(80_000L, covMonthly.buckets.first().surplusAfterAllCents)
        assertTrue(covMonthly.buckets.first().isCovered)

        // PAID com data real de pagamento
        val covPaid = calculateCreditInvoiceQuinzenaCoverage(
            dez,
            FinanceUiState(
                settings = AppSettings(salarioDia01 = BigDecimal("1000.00"), diaPagamentoQ2 = 15),
                creditCards = listOf(card),
                transactions = listOf(
                    purchaseTx("sp1", "Item", "200.00", "2026-12", dia = 5, cardId = card.id)
                        .copy(status = PaymentStatus.PAID_OR_RECEIVED)
                ),
                creditInvoicePayments = listOf(
                    CreditInvoicePayment(
                        id = "pay-sp1", cardId = card.id, invoiceYm = "2026-12",
                        paymentDateIso = "2026-12-18", amountCents = 20_000L, kind = CreditPaymentKind.FULL
                    )
                )
            ),
            card.id,
            LocalDate.of(2026, 12, 20)
        )
        assertEquals(InvoiceCoverageMode.PAID, covPaid.mode)
        assertEquals(LocalDate.of(2026, 12, 18), covPaid.paidDate)
        assertEquals(2, covPaid.paidQuinzenaIndex)
    }

    // 22. Bug #7 (ALTO): separa gasto por categoria de saída prevista de caixa no adiantamento
    @Test
    fun `bug7 adiantamento mantem categoria 1000 e projeta caixa 700 em fev e 300 em dez`() {
        val cardA = CreditCard(
            id = "b7-a", nome = "Cartão A", diaFechamento = 28, diaVencimento = 10,
            isDefault = true, limite = BigDecimal("3000.00")
        )
        val dez = YearMonth.of(2026, 12)
        val jan = YearMonth.of(2027, 1)
        val fev = YearMonth.of(2027, 2)
        val hoje = LocalDate.of(2026, 12, 31)

        val compraA = TransactionItem(
            id = "b7-compra-a", tipo = TransactionType.EXPENSE, nome = "Compra A",
            valor = BigDecimal("1000.00"), categoria = "Alimentação",
            dataIso = "2026-12-31", formaPagamento = "Crédito", status = PaymentStatus.PENDING,
            faturaYm = "2027-02", faturaDia = 10, cardId = cardA.id,
            creditEntryType = CreditEntryType.PURCHASE
        )
        val advA = TransactionItem(
            id = "b7-adv-a", tipo = TransactionType.EXPENSE, nome = "Adiantamento fatura 02/27",
            valor = BigDecimal("300.00"), categoria = "Outros",
            dataIso = "2026-12-31", formaPagamento = "Crédito", status = PaymentStatus.PENDING,
            faturaYm = "2027-02", faturaDia = 10, cardId = cardA.id,
            creditEntryType = CreditEntryType.ADVANCE, originInvoiceYm = "2027-02"
        )
        val payAdv = CreditInvoicePayment(
            id = "b7-pay-adv", cardId = cardA.id, invoiceYm = "2027-02",
            paymentDateIso = "2026-12-31", amountCents = 30_000L,
            kind = CreditPaymentKind.ADVANCE, paymentMethod = "Pix",
            generatedTransactionIds = listOf(advA.id)
        )
        val recDez = TransactionItem(
            id = "b7-rec-dez", tipo = TransactionType.INCOME, nome = "Saldo inicial",
            valor = BigDecimal("5000.00"), categoria = "Salário",
            dataIso = "2026-12-31", formaPagamento = "Pix", status = PaymentStatus.PAID_OR_RECEIVED
        )
        val recFev = TransactionItem(
            id = "b7-rec-fev", tipo = TransactionType.INCOME, nome = "Salário Fev",
            valor = BigDecimal("5000.00"), categoria = "Salário",
            dataIso = "2027-02-01", formaPagamento = "Pix", status = PaymentStatus.PENDING
        )
        val state = FinanceUiState(
            settings = AppSettings(
                salarioDia01 = BigDecimal("2500.00"),
                salarioDia15 = BigDecimal("2500.00"),
                mensalUnico = false,
                diaPagamentoQ2 = 15
            ),
            creditCards = listOf(cardA),
            transactions = listOf(recDez, compraA, advA),
            creditInvoicePayments = listOf(payAdv)
        )

        // Fev/27 SEM receita lançada: categoria = 1000, mas caixa previsto = 700, saldo previsto = -700!
        val txsFev = state.transactions.filter { it.effectiveYearMonth() == fev }
        val resFev = calcularResumoMensal(fev, state, txsFev, hojeYm = dez)
        val orcFev = calcularOrcamentoMensal(fev, state, txsFev, hoje)
        val relFev = calcularCategoriasRelatorio(fev, state, txsFev, hoje)
        val homeFev = buildLiveHomeState(fev, state, txsFev, hoje)
        assertEquals(BigDecimal("1000.00"), resFev.varTotal)
        assertEquals(100_000L, orcFev.unbudgeted.first { it.key == "Alimentação" }.spentCents)
        assertEquals(BigDecimal("1000.00"), relFev.first { it.category == "Alimentação" }.totalAmount)
        assertEquals(BigDecimal("-700.00"), resFev.saldoPrevisto)
        assertEquals(BigDecimal("700.00"), homeFev.totalExpenses)
        assertEquals(BigDecimal("-700.00"), homeFev.projectedBalance)

        // Fev/27 COM receita R$ 5.000: saldo previsto = R$ 4.300,00
        val stateComRecFev = state.copy(transactions = state.transactions + recFev)
        val txsFevComRec = stateComRecFev.transactions.filter { it.effectiveYearMonth() == fev }
        val resFevComRec = calcularResumoMensal(fev, stateComRecFev, txsFevComRec, hojeYm = dez)
        assertEquals(BigDecimal("4300.00"), resFevComRec.saldoPrevisto)

        // Dez/26: categoria = 0, saída real/prevista = 300, saldo previsto = 4700, realizado = 4700, rollover = 4700
        val txsDez = state.transactions.filter { it.effectiveYearMonth() == dez }
        val resDez = calcularResumoMensal(dez, state, txsDez, hojeYm = dez)
        val homeDez = buildLiveHomeState(dez, state, txsDez, hoje)
        val realDez = calculateRealizedBalance(dez, state, txsDez, hoje)
        val rolloverJan = calculateMonthRolloverOffer(jan, state, hoje = hoje)
        assertEquals(BigDecimal("0.00"), resDez.varTotal)
        assertEquals(BigDecimal("4700.00"), resDez.saldoPrevisto)
        assertEquals(BigDecimal("300.00"), homeDez.totalExpenses)
        assertEquals(BigDecimal("4700.00"), realDez)
        assertEquals(BigDecimal("4700.00"), rolloverJan?.realizedSurplus)
    }

    // 23. Bug #7 (Pagamento parcial): mês da fatura não prevê parte já paga; seguinte prevê carryover
    @Test
    fun `bug7 pagamento parcial no mes anterior e no proprio mes mantem categoria e caixa exatos`() {
        val cardB = CreditCard(
            id = "b7-b", nome = "Cartão B", diaFechamento = 28, diaVencimento = 10,
            isDefault = true, limite = BigDecimal("3000.00")
        )
        val dez = YearMonth.of(2026, 12)
        val jan = YearMonth.of(2027, 1)
        val fev = YearMonth.of(2027, 2)
        val hoje = LocalDate.of(2026, 12, 31)

        val compraB = TransactionItem(
            id = "b7-cb", tipo = TransactionType.EXPENSE, nome = "Compra B",
            valor = BigDecimal("1000.00"), categoria = "Alimentação",
            dataIso = "2026-12-10", formaPagamento = "Crédito", status = PaymentStatus.PAID_OR_RECEIVED,
            faturaYm = "2027-01", faturaDia = 10, cardId = cardB.id,
            creditEntryType = CreditEntryType.PURCHASE
        )
        val carryoverB = TransactionItem(
            id = "b7-co", tipo = TransactionType.EXPENSE, nome = "Saldo restante fatura 01/27",
            valor = BigDecimal("500.00"), categoria = "Outros",
            dataIso = "2026-12-31", formaPagamento = "Crédito", status = PaymentStatus.PENDING,
            faturaYm = "2027-02", faturaDia = 10, cardId = cardB.id,
            creditEntryType = CreditEntryType.CARRYOVER, originInvoiceYm = "2027-01"
        )
        val recDez = TransactionItem(
            id = "b7-rd", tipo = TransactionType.INCOME, nome = "Saldo inicial",
            valor = BigDecimal("5000.00"), categoria = "Salário",
            dataIso = "2026-12-31", formaPagamento = "Pix", status = PaymentStatus.PAID_OR_RECEIVED
        )
        val partialDez = CreditInvoicePayment(
            id = "b7-pb-dez", cardId = cardB.id, invoiceYm = "2027-01",
            paymentDateIso = "2026-12-31", amountCents = 50_000L,
            kind = CreditPaymentKind.PARTIAL, paymentMethod = "Pix",
            settledTransactionIds = listOf(compraB.id),
            generatedTransactionIds = listOf(carryoverB.id)
        )
        val baseSettings = AppSettings(
            salarioDia01 = BigDecimal("2500.00"),
            salarioDia15 = BigDecimal("2500.00"),
            mensalUnico = false,
            diaPagamentoQ2 = 15
        )
        // B1: parcial feito em 31/12/2026
        val stateB1 = FinanceUiState(
            settings = baseSettings,
            creditCards = listOf(cardB),
            transactions = listOf(recDez, compraB, carryoverB),
            creditInvoicePayments = listOf(partialDez)
        )
        val txsDez1 = stateB1.transactions.filter { it.effectiveYearMonth() == dez }
        val txsJan1 = stateB1.transactions.filter { it.effectiveYearMonth() == jan }
        val txsFev1 = stateB1.transactions.filter { it.effectiveYearMonth() == fev }

        assertEquals(BigDecimal("4500.00"), calcularResumoMensal(dez, stateB1, txsDez1, hojeYm = dez).saldoPrevisto)
        assertEquals(BigDecimal("4500.00"), calculateMonthRolloverOffer(jan, stateB1, hoje = hoje)?.realizedSurplus)
        assertEquals(BigDecimal("1000.00"), calcularResumoMensal(jan, stateB1, txsJan1, hojeYm = dez).varTotal)
        assertEquals(BigDecimal("0.00"), calcularResumoMensal(jan, stateB1, txsJan1, hojeYm = dez).saldoPrevisto)
        assertEquals(BigDecimal("0.00"), buildLiveHomeState(jan, stateB1, txsJan1, hoje).totalExpenses)
        assertEquals(BigDecimal("0.00"), calcularResumoMensal(fev, stateB1, txsFev1, hojeYm = dez).varTotal)
        assertEquals(BigDecimal("-500.00"), calcularResumoMensal(fev, stateB1, txsFev1, hojeYm = dez).saldoPrevisto)
        assertEquals(BigDecimal("500.00"), buildLiveHomeState(fev, stateB1, txsFev1, hoje).totalExpenses)

        // B2: parcial feito em 10/01/2027 (no próprio mês da fatura)
        val recJan = recDez.copy(id = "b7-rj", dataIso = "2027-01-01")
        val partialJan = partialDez.copy(id = "b7-pb-jan", paymentDateIso = "2027-01-10")
        val stateB2 = stateB1.copy(
            transactions = listOf(recDez, recJan, compraB, carryoverB.copy(dataIso = "2027-01-10")),
            creditInvoicePayments = listOf(partialJan)
        )
        val txsJan2 = stateB2.transactions.filter { it.effectiveYearMonth() == jan }
        val txsFev2 = stateB2.transactions.filter { it.effectiveYearMonth() == fev }
        assertEquals(BigDecimal("1000.00"), calcularResumoMensal(jan, stateB2, txsJan2, hojeYm = jan).varTotal)
        assertEquals(BigDecimal("4500.00"), calcularResumoMensal(jan, stateB2, txsJan2, hojeYm = jan).saldoPrevisto)
        assertEquals(BigDecimal("4500.00"), calculateMonthRolloverOffer(fev, stateB2, hoje = LocalDate.of(2027, 1, 15))?.realizedSurplus)
        assertEquals(BigDecimal("-500.00"), calcularResumoMensal(fev, stateB2, txsFev2, hojeYm = jan).saldoPrevisto)
        assertEquals(BigDecimal("0.00"), buildLiveHomeState(jan, stateB2, txsJan2, LocalDate.of(2027, 1, 15)).pendingExpensesTotal)
    }

    // 24. Bugs #1 e #2: editar compra em fatura aberta com adiantamento + reduzir/excluir abaixo do adiantado
    @Test
    fun `bugs1e2 edicao preserva adiantamento sem marcar paga e excesso vira credito ate ser consumido`() {
        val cardA = CreditCard(
            id = "b12-a", nome = "Cartão A", diaFechamento = 28, diaVencimento = 10,
            isDefault = true, limite = BigDecimal("3000.00")
        )
        val hoje = LocalDate.of(2026, 12, 31)
        val fev = YearMonth.of(2027, 2)
        val mar = YearMonth.of(2027, 3)

        val compraA = TransactionItem(
            id = "b12-ca", tipo = TransactionType.EXPENSE, nome = "Compra A",
            valor = BigDecimal("1000.00"), categoria = "Alimentação",
            dataIso = "2026-12-31", formaPagamento = "Crédito", status = PaymentStatus.PENDING,
            faturaYm = "2027-02", faturaDia = 10, cardId = cardA.id,
            creditEntryType = CreditEntryType.PURCHASE
        )
        val advA = TransactionItem(
            id = "b12-adv", tipo = TransactionType.EXPENSE, nome = "Adiantamento fatura 02/27",
            valor = BigDecimal("300.00"), categoria = "Outros",
            dataIso = "2026-12-31", formaPagamento = "Crédito", status = PaymentStatus.PENDING,
            faturaYm = "2027-02", faturaDia = 10, cardId = cardA.id,
            creditEntryType = CreditEntryType.ADVANCE, originInvoiceYm = "2027-02"
        )
        val state = FinanceUiState(
            creditCards = listOf(cardA),
            transactions = listOf(compraA, advA)
        )

        // Bug #1 e #2 na prévia de edição (1000 -> 1200 com adiantamento 300)
        val prev = previewCreditPurchaseImpact(
            state = state, card = cardA, purchaseDate = hoje, targetYm = fev,
            totalPurchaseCents = 120_000L, installmentsCount = 1, editingItem = compraA, today = hoje
        )
        assertEquals(TargetInvoiceCycleWarning.NONE, prev.cycleWarning)
        assertEquals(210_000L, prev.availableLimitAfterCents)
        assertEquals(90_000L, prev.targetInvoiceAfterCents)

        // Bug #1 e #2 no simulador em modo edição
        val sim = simulateInstallmentPurchase(
            state = state, card = cardA, totalPurchaseCents = 120_000L,
            installmentsCount = 1, purchaseDate = hoje, editingItem = compraA, today = hoje
        )
        assertEquals(TargetInvoiceCycleWarning.NONE, sim.firstInvoiceWarning)
        assertEquals(210_000L, sim.availableLimitAfterCents)

        // Reduzir compra para R$ 200 (menor que adiantamento R$ 300): diferença R$ 100 vira crédito em Mar/27
        val compraReduzida = compraA.copy(valor = BigDecimal("200.00"))
        val stReduzida = state.copy(transactions = listOf(compraReduzida, advA))
        val sumFevRed = calculateInvoiceSummary(fev, stReduzida, cardA.id, hoje)
        assertEquals(0L, sumFevRed.totalCents)
        assertEquals(10_000L, sumFevRed.excessCreditCents)

        val compraMar = compraA.copy(id = "b12-cm", valor = BigDecimal("400.00"), faturaYm = "2027-03", dataIso = "2027-02-01")
        val stRedComMar = stReduzida.copy(transactions = stReduzida.transactions + compraMar)
        val sumMarRed = calculateInvoiceSummary(mar, stRedComMar, cardA.id, hoje)
        assertEquals(10_000L, sumMarRed.previousCreditCents)
        assertEquals(30_000L, sumMarRed.totalCents)
        assertEquals(30_000L, sumMarRed.pendingTotalCents)

        // Excluir compra (sobra apenas adiantamento R$ 300): diferença R$ 300 vira crédito em Mar/27
        val stExcluida = state.copy(transactions = listOf(advA))
        val sumFevExc = calculateInvoiceSummary(fev, stExcluida, cardA.id, hoje)
        assertEquals(0L, sumFevExc.totalCents)
        assertEquals(30_000L, sumFevExc.excessCreditCents)

        val stExcComMar = stExcluida.copy(transactions = listOf(advA, compraMar))
        val sumMarExc = calculateInvoiceSummary(mar, stExcComMar, cardA.id, hoje)
        assertEquals(30_000L, sumMarExc.previousCreditCents)
        assertEquals(10_000L, sumMarExc.totalCents)

        val limExcComMar = calculateCreditLimitSummary(stExcComMar, cardA.id, hoje)!!
        assertEquals(10_000L, limExcComMar.usedLimitCents)
        assertEquals(290_000L, limExcComMar.availableLimitCents)

        // Após pagar Mar/27, o crédito consumido NÃO abate nova compra de Abr/27 em dobro
        store.upsertCreditCard(cardA)
        store.upsertTransactionsBatch(listOf(advA, compraMar))
        runBlocking { store.awaitIdle() }
        store.payCreditInvoiceFull(mar, cardA.id, paymentDate = LocalDate.of(2027, 3, 5), today = LocalDate.of(2027, 3, 5))
        runBlocking { store.awaitIdle() }
        val compraAbr = compraA.copy(id = "b12-cabr", valor = BigDecimal("250.00"), faturaYm = "2027-04", dataIso = "2027-03-01")
        store.upsertTransaction(compraAbr)
        runBlocking { store.awaitIdle() }
        val limAbr = calculateCreditLimitSummary(store.state.value, cardA.id, LocalDate.of(2027, 3, 6))!!
        assertEquals(25_000L, limAbr.usedLimitCents)
        assertEquals(275_000L, limAbr.availableLimitCents)
    }

    @Test
    fun `opcao A quinzena sem receita lancada expoe incomeRealized zero e fallback de salario configurado`() {
        val hoje = LocalDate.of(2026, 12, 31)
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2500.00"),
            salarioDia15 = BigDecimal("2500.00"),
            diaFechamentoCartao = 28,
            diaVencimentoCartao = 10
        )
        val cardA = CreditCard("card-a", "Cartao A", 28, 10, true, BigDecimal("3000.00"))
        val cardB = CreditCard("card-b", "Cartao B", 28, 10, false, BigDecimal("3000.00"))
        val salDez = TransactionItem(
            id = "sal-dez",
            tipo = TransactionType.INCOME,
            nome = "Saldo inicial",
            valor = BigDecimal("5000.00"),
            categoria = "Salário",
            dataIso = "2026-12-31",
            formaPagamento = "Pix",
            status = PaymentStatus.PAID_OR_RECEIVED
        )
        val compraFev = TransactionItem(
            id = "c-fev",
            tipo = TransactionType.EXPENSE,
            nome = "Fatura Fev",
            valor = BigDecimal("1200.00"),
            categoria = "Alimentação",
            dataIso = "2026-12-31",
            formaPagamento = "Crédito",
            status = PaymentStatus.PENDING,
            faturaYm = "2027-02",
            faturaDia = 10,
            cardId = cardA.id,
            creditEntryType = CreditEntryType.PURCHASE
        )
        val state = FinanceUiState(
            settings = settings,
            creditCards = listOf(cardA, cardB),
            transactions = listOf(salDez, compraFev)
        )

        val homeFev = buildLiveHomeState(YearMonth.of(2027, 2), state, listOf(compraFev), hoje = hoje)
        val q1Fev = homeFev.quinzenas.first()
        assertEquals(0, q1Fev.incomeRealized.compareTo(BigDecimal.ZERO))
        assertEquals(0, q1Fev.totalIncome.compareTo(BigDecimal("2500.00")))
        assertEquals(0, q1Fev.projectedCashBalance.compareTo(BigDecimal("1300.00")))
        assertEquals(0, (homeFev.totalIncome - homeFev.totalExpenses).compareTo(BigDecimal("-1200.00")))

        val homeDez = buildLiveHomeState(YearMonth.of(2026, 12), state, listOf(salDez), hoje = hoje)
        val q2Dez = homeDez.quinzenas.last()
        assertTrue(q2Dez.incomeRealized > BigDecimal.ZERO)
    }
}
