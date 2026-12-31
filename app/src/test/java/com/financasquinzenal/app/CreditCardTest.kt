package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.export.buildMonthCsv
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.DEFAULT_CREDIT_CARD_ID
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.calcularFaturaSugerida
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.effectiveCreditCardsOf
import com.financasquinzenal.app.domain.rules.effectiveFixedBillDueDay
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreditCardTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private val cardA = CreditCard(
        id = "card-a",
        nome = "Nubank",
        diaFechamento = 28,
        diaVencimento = 5,
        isDefault = true
    )
    private val cardB = CreditCard(
        id = "card-b",
        nome = "Inter",
        diaFechamento = 13,
        diaVencimento = 20,
        isDefault = false
    )

    private fun resetStoreSingleton() {
        FinanceStore.resetForTests()
    }

    private fun waitUntilLoaded(target: FinanceStore) {
        runBlocking { target.awaitLoaded(timeoutMs = 30_000L) }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetStoreSingleton()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)
    }

    @After
    fun tearDown() {
        resetStoreSingleton()
    }

    @Test
    fun `effectiveCreditCardsOf permite lista vazia e resolveCreditCardFor faz fallback para settings`() {
        val emptyState = FinanceUiState(
            settings = AppSettings(diaFechamentoCartao = 10, diaVencimentoCartao = 17)
        )
        assertTrue(effectiveCreditCardsOf(emptyState).isEmpty())

        val fallbackCard = resolveCreditCardFor("", emptyState)
        assertEquals(DEFAULT_CREDIT_CARD_ID, fallbackCard.id)
        assertEquals(10, fallbackCard.diaFechamento)
        assertEquals(17, fallbackCard.diaVencimento)

        val multiState = FinanceUiState(creditCards = listOf(cardB, cardA))
        assertEquals("card-a", resolveCreditCardFor("", multiState).id)
        assertEquals("card-a", resolveCreditCardFor("inexistente", multiState).id)
        assertEquals("card-b", resolveCreditCardFor("card-b", multiState).id)
    }

    @Test
    fun `dois cartoes respeitam fechamento vencimento e quinzena das contas fixas`() {
        val dataCompra = LocalDate.of(2026, 12, 15)
        // cardA fecha 28 / vence 5 -> compra em 15/12 vai para fatura Jan/2027
        assertEquals(YearMonth.of(2027, 1), calcularFaturaSugerida(dataCompra, cardA.diaFechamento, cardA.diaVencimento))
        // cardB fecha 13 / vence 20 -> compra em 15/12 vai para fatura Jan/2027; em 10/12 vai para Dez/2026
        assertEquals(YearMonth.of(2026, 12), calcularFaturaSugerida(LocalDate.of(2026, 12, 10), cardB.diaFechamento, cardB.diaVencimento))

        val billA = FixedBill("fb-a", "Spotify", "Lazer e Assinaturas", BigDecimal("30.00"), 10, "Crédito", "2026-12", cardId = cardA.id)
        val billB = FixedBill("fb-b", "Netflix", "Lazer e Assinaturas", BigDecimal("50.00"), 10, "Crédito", "2026-12", cardId = cardB.id)
        val state = FinanceUiState(
            settings = AppSettings(salarioDia01 = BigDecimal("2000.00"), salarioDia15 = BigDecimal("2000.00")),
            creditCards = listOf(cardA, cardB),
            fixedBills = listOf(billA, billB)
        )

        assertEquals(5, effectiveFixedBillDueDay(billA, state))
        assertEquals(20, effectiveFixedBillDueDay(billB, state))

        val plan = calcularPlanoOrcamentoQuinzenal(YearMonth.of(2026, 12), state, emptyList(), dataCompra)
        assertEquals(BigDecimal("30.00"), plan.q1.fixedPlanned)
        assertEquals(BigDecimal("50.00"), plan.q2.fixedPlanned)
    }

    @Test
    fun `payCreditInvoiceForMonth e reopenCreditInvoiceForMonth isolam por cartao`() {
        val mes = YearMonth.of(2026, 12)
        store.upsertCreditCard(cardA)
        store.upsertCreditCard(cardB)
        store.upsertFixedBill(FixedBill("fb-a", "iCloud", "Lazer e Assinaturas", BigDecimal("15.00"), 5, "Crédito", "2026-12", cardId = cardA.id))
        store.upsertFixedBill(FixedBill("fb-b", "Prime", "Lazer e Assinaturas", BigDecimal("20.00"), 20, "Crédito", "2026-12", cardId = cardB.id))
        store.upsertTransaction(
            TransactionItem("tx-a", TransactionType.EXPENSE, "Café", BigDecimal("25.00"), "Alimentação", "2026-12-02", "Crédito", PaymentStatus.PENDING, "2026-12", 5, cardId = cardA.id)
        )
        store.upsertTransaction(
            TransactionItem("tx-b", TransactionType.EXPENSE, "Livro", BigDecimal("60.00"), "Educação", "2026-12-03", "Crédito", PaymentStatus.PENDING, "2026-12", 20, cardId = cardB.id)
        )
        runBlocking { store.awaitIdle() }

        // Pagar apenas fatura do cardA
        val paidA = store.payCreditInvoiceForMonth(mes, cardA.id)
        assertEquals(listOf("tx-a"), paidA.map { it.id })
        runBlocking { store.awaitIdle() }

        val stAfterPay = store.state.value
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, stAfterPay.transactions.first { it.id == "tx-a" }.status)
        assertEquals(PaymentStatus.PENDING, stAfterPay.transactions.first { it.id == "tx-b" }.status)
        assertTrue(stAfterPay.paidFixedKeys.contains("2026-12|fb-a"))
        assertFalse(stAfterPay.paidFixedKeys.contains("2026-12|fb-b"))

        // Reabrir apenas fatura do cardA
        store.reopenCreditInvoiceForMonth(mes, cardA.id)
        runBlocking { store.awaitIdle() }
        assertEquals(PaymentStatus.PENDING, store.state.value.transactions.first { it.id == "tx-a" }.status)
        assertFalse(store.state.value.paidFixedKeys.contains("2026-12|fb-a"))
    }

    @Test
    fun `store sincroniza cartao padrao bloqueia exclusao com vinculos e permite voltar a zero cartoes`() {
        store.upsertCreditCard(cardA)
        store.upsertCreditCard(cardB.copy(isDefault = true))
        store.upsertTransaction(
            TransactionItem("tx-a", TransactionType.EXPENSE, "Uber", BigDecimal("30.00"), "Transporte", "2026-12-02", "Crédito", PaymentStatus.PENDING, "2026-12", 5, cardId = cardA.id)
        )
        runBlocking { store.awaitIdle() }

        // cardB virou padrão -> settings sincronizado
        assertEquals(cardB.diaFechamento, store.state.value.settings.diaFechamentoCartao)
        assertEquals(cardB.diaVencimento, store.state.value.settings.diaVencimentoCartao)

        // Excluir cardA é bloqueado enquanto houver transação vinculada
        assertFalse(store.deleteCreditCard(cardA.id))
        // Excluir cardB (sem vínculos) é permitido
        assertTrue(store.deleteCreditCard(cardB.id))
        // Removendo a transação vinculada, cardA também pode ser excluído até chegar a 0 cartões
        store.deleteTransaction("tx-a")
        runBlocking { store.awaitIdle() }
        assertTrue(store.deleteCreditCard(cardA.id))
        runBlocking { store.awaitIdle() }

        resetStoreSingleton()
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)

        assertTrue(store.state.value.creditCards.isEmpty())
    }

    @Test
    fun `backup JSON preserva creditCards e cardId e CSV exibe nome do cartao`() {
        store.upsertCreditCard(cardA)
        store.upsertCreditCard(cardB)
        store.deleteCreditCard(DEFAULT_CREDIT_CARD_ID)
        store.upsertTransaction(
            TransactionItem("tx-b", TransactionType.EXPENSE, "Cinema", BigDecimal("40.00"), "Lazer e Assinaturas", "2026-12-05", "Crédito", PaymentStatus.PENDING, "2026-12", 20, cardId = cardB.id)
        )
        runBlocking { store.awaitIdle() }

        val csv = buildMonthCsv(YearMonth.of(2026, 12), store.state.value, YearMonth.of(2026, 12))
        assertTrue(csv.contains("Crédito (Inter)"))

        val exported = store.exportBackupJson()

        // Backup legado sem creditCards cria cartão padrão automaticamente
        val legacy = """{"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[],"goalLedger":[],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0,"diaFechamentoCartao":9,"diaVencimentoCartao":16}}"""
        assertTrue(store.restoreBackupJson(legacy))
        assertEquals(1, store.state.value.creditCards.size)
        assertEquals(9, store.state.value.creditCards.first().diaFechamento)

        assertTrue(store.restoreBackupJson(exported))
        assertEquals(2, store.state.value.creditCards.size)
        assertEquals(cardB.id, store.state.value.transactions.first { it.id == "tx-b" }.cardId)
    }
}
