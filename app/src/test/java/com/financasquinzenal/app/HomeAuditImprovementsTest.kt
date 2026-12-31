package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.FixedIncome
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.calculateMonthRolloverOffer
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.home.buildLiveBudgetUi
import com.financasquinzenal.app.ui.home.buildLiveHomeState
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeAuditImprovementsTest {

    private val hoje27Dez = LocalDate.of(2026, 12, 27)
    private val nov2026 = YearMonth.of(2026, 11)
    private val dez2026 = YearMonth.of(2026, 12)
    private val jan2027 = YearMonth.of(2027, 1)
    private val fev2027 = YearMonth.of(2027, 2)

    @Test
    fun `calculateMonthRolloverOffer bloqueia 2 meses a frente e sinaliza mes fonte em andamento`() {
        val state = FinanceUiState(
            transactions = listOf(
                TransactionItem(
                    id = "sal-nov",
                    tipo = TransactionType.INCOME,
                    nome = "Salário Nov",
                    valor = BigDecimal("3000.00"),
                    categoria = "Salário",
                    dataIso = "2026-11-05",
                    formaPagamento = "Pix",
                    status = PaymentStatus.PAID_OR_RECEIVED
                ),
                TransactionItem(
                    id = "sal-dez",
                    tipo = TransactionType.INCOME,
                    nome = "Salário Dez",
                    valor = BigDecimal("3200.00"),
                    categoria = "Salário",
                    dataIso = "2026-12-05",
                    formaPagamento = "Pix",
                    status = PaymentStatus.PAID_OR_RECEIVED
                ),
                TransactionItem(
                    id = "sal-jan",
                    tipo = TransactionType.INCOME,
                    nome = "Salário Jan",
                    valor = BigDecimal("3500.00"),
                    categoria = "Salário",
                    dataIso = "2027-01-05",
                    formaPagamento = "Pix",
                    status = PaymentStatus.PAID_OR_RECEIVED
                )
            ),
            isLoading = false
        )

        // Mês atual (fonte Nov/26 já encerrado)
        val offerCurrent = calculateMonthRolloverOffer(dez2026, state, hoje = hoje27Dez)
        assertNotNull(offerCurrent)
        assertFalse(offerCurrent!!.isSourceMonthInProgress)

        // Próximo mês (fonte Dez/26 ainda em andamento)
        val offerNext = calculateMonthRolloverOffer(jan2027, state, hoje = hoje27Dez)
        assertNotNull(offerNext)
        assertTrue(offerNext!!.isSourceMonthInProgress)

        // Dois meses à frente (fonte Jan/27 futuro) — nunca exibe oferta
        assertNull(calculateMonthRolloverOffer(fev2027, state, hoje = hoje27Dez))
    }

    @Test
    fun `buildLiveBudgetUi zera media diaria em mes passado encerrado e calcula media no mes atual`() {
        val allocation = CategoryBudgetAllocation(
            goalCents = 0L,
            items = mapOf("Alimentação" to BudgetItemPlan(plannedCents = 100_000L))
        )
        val settings = AppSettings(
            mensalUnico = true,
            salarioDia01 = BigDecimal("3000.00"),
            budgetAllocation = allocation
        )
        val txsNov = listOf(
            TransactionItem(
                id = "sal-nov",
                tipo = TransactionType.INCOME,
                nome = "Salário",
                valor = BigDecimal("3000.00"),
                categoria = "Salário",
                dataIso = "2026-11-05",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            ),
            TransactionItem(
                id = "exp-nov",
                tipo = TransactionType.EXPENSE,
                nome = "Mercado",
                valor = BigDecimal("200.00"),
                categoria = "Alimentação",
                dataIso = "2026-11-10",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        val txsDez = listOf(
            TransactionItem(
                id = "sal-dez",
                tipo = TransactionType.INCOME,
                nome = "Salário",
                valor = BigDecimal("3000.00"),
                categoria = "Salário",
                dataIso = "2026-12-05",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            ),
            TransactionItem(
                id = "exp-dez",
                tipo = TransactionType.EXPENSE,
                nome = "Mercado",
                valor = BigDecimal("200.00"),
                categoria = "Alimentação",
                dataIso = "2026-12-10",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        val state = FinanceUiState(
            settings = settings,
            transactions = txsNov + txsDez,
            isLoading = false
        )

        val novBudget = buildLiveBudgetUi(nov2026, state, txsNov, hoje = hoje27Dez)
        assertEquals(MoneyUtil.ZERO, novBudget.dailyAllowanceRemaining)

        val dezBudget = buildLiveBudgetUi(dez2026, state, txsDez, hoje = hoje27Dez)
        // Livre = 800,00; dias restantes de 27 a 31 Dez = 5 -> 160,00/dia
        assertEquals(BigDecimal("160.00"), dezBudget.dailyAllowanceRemaining)
    }

    @Test
    fun `buildLiveHomeState preenche pendencias, cardName multi-cartao, isDebt e statusBadge`() {
        val card1 = CreditCard(id = "card-1", nome = "Nubank", diaFechamento = 20, diaVencimento = 27, isDefault = true)
        val card2 = CreditCard(id = "card-2", nome = "Inter", diaFechamento = 10, diaVencimento = 18, isDefault = false)

        val billPaid = FixedBill("b1", "Aluguel", "Moradia", BigDecimal("1200.00"), 5, "Pix", "2026-12")
        val billPendingPix = FixedBill("b2", "Internet", "Moradia", BigDecimal("100.00"), 15, "Pix", "2026-12")
        val billPendingCard = FixedBill("b3", "Streaming", "Lazer e Assinaturas", BigDecimal("50.00"), 10, "Crédito", "2026-12", cardId = "card-2")

        val fixedIncomePending = FixedIncome(
            id = "fi1",
            nome = "Freela Fixo",
            categoria = "Freelance",
            valor = BigDecimal("400.00"),
            diaRecebimento = 28,
            formaRecebimento = "Pix",
            inicioYm = "2026-12"
        )

        val txsDez = listOf(
            TransactionItem("t1", TransactionType.INCOME, "Salário", BigDecimal("2000.00"), "Salário", "2026-12-05", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t2", TransactionType.INCOME, "Bônus", BigDecimal("300.00"), "Bônus", "2026-12-28", "Pix", PaymentStatus.PENDING),
            TransactionItem("t3", TransactionType.EXPENSE, "Padaria", BigDecimal("25.00"), "Alimentação", "2026-12-27", "Pix", PaymentStatus.PENDING),
            TransactionItem("t4", TransactionType.EXPENSE, "Tênis", BigDecimal("250.00"), "Compras e Pessoal", "2026-12-12", "Crédito", PaymentStatus.PENDING, faturaYm = "2026-12", faturaDia = 27, cardId = "card-1")
        )

        val stateMultiCard = FinanceUiState(
            creditCards = listOf(card1, card2),
            fixedBills = listOf(billPaid, billPendingPix, billPendingCard),
            paidFixedKeys = setOf("2026-12|b1"),
            fixedIncomes = listOf(fixedIncomePending),
            goals = listOf(
                GoalItem("g1", "Reserva", BigDecimal("5000.00"), isDivida = false),
                GoalItem("g2", "Acordo Banco", BigDecimal("2000.00"), isDivida = true)
            ),
            transactions = txsDez,
            isLoading = false
        )

        val homeMulti = buildLiveHomeState(dez2026, stateMultiCard, txsDez, hoje = hoje27Dez)
        assertEquals(1, homeMulti.fixedBillsPaidCount)
        assertEquals(BigDecimal("150.00"), homeMulti.fixedBillsPendingTotal)
        assertEquals(BigDecimal("700.00"), homeMulti.pendingIncomeTotal) // 300 + 400
        assertEquals(BigDecimal("425.00"), homeMulti.pendingExpensesTotal) // 150 + 25 + 250

        val creditBillUi = homeMulti.upcomingBills.first { it.id == "b3" }
        assertEquals("Inter", creditBillUi.cardName)
        assertNull(homeMulti.upcomingBills.first { it.id == "b1" }.cardName)

        assertFalse(homeMulti.goals.first { it.id == "g1" }.isDebt)
        assertTrue(homeMulti.goals.first { it.id == "g2" }.isDebt)

        val entriesById = homeMulti.recentEntries.associateBy { it.id }
        assertNull(entriesById["t1"]?.statusBadge)
        assertEquals("A receber", entriesById["t2"]?.statusBadge)
        assertEquals("Pendente", entriesById["t3"]?.statusBadge)
        assertEquals("Na fatura", entriesById["t4"]?.statusBadge)

        // Com apenas 1 cartão, cardName permanece null
        val stateSingleCard = stateMultiCard.copy(creditCards = listOf(card1))
        val homeSingle = buildLiveHomeState(dez2026, stateSingleCard, txsDez, hoje = hoje27Dez)
        assertNull(homeSingle.upcomingBills.first { it.id == "b3" }.cardName)
    }
}
