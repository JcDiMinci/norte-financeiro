package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.calcularDistribuicaoMensal
import com.financasquinzenal.app.domain.rules.calcularOrcamentoMensal
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.domain.rules.effectiveFixedBillCashDay
import com.financasquinzenal.app.domain.rules.splitGoalAporteByQuinzena
import com.financasquinzenal.app.ui.home.buildLiveHomeState
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuinzenaBudgetRulesTest {

    private val dez2026 = YearMonth.of(2026, 12)
    private val hoje27Dez = LocalDate.of(2026, 12, 27)

    @Test
    fun `cenario real do emulador move conta fixa no cartao para vencimento da fatura e desconta mercado no aporte`() {
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2500.00"),
            salarioDia15 = BigDecimal("2000.00"),
            diaPagamentoQ1 = 1,
            diaPagamentoQ2 = 15,
            diaFechamentoCartao = 8,
            diaVencimentoCartao = 15,
            mensalUnico = false
        )
        val aluguel = FixedBill(
            id = "f-aluguel",
            nome = "Aluguel",
            categoria = "Moradia",
            valor = BigDecimal("1200.00"),
            diaVencimento = 5,
            formaPagamento = "Pix",
            inicioYm = "2026-12"
        )
        val netflix = FixedBill(
            id = "f-netflix",
            nome = "Netflix",
            categoria = "Assinaturas",
            valor = BigDecimal("55.90"),
            diaVencimento = 10,
            formaPagamento = "Crédito",
            inicioYm = "2026-12"
        )
        val txs = listOf(
            TransactionItem(
                id = "sal-2026-12-01",
                tipo = TransactionType.INCOME,
                nome = "Salário 1ª Quinzena",
                valor = BigDecimal("2500.00"),
                categoria = "Salário",
                dataIso = "2026-12-01",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            ),
            TransactionItem(
                id = "tx-mercado",
                tipo = TransactionType.EXPENSE,
                nome = "Mercado",
                valor = BigDecimal("300.00"),
                categoria = "Alimentação",
                dataIso = "2026-12-07",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = "2026-12",
                faturaDia = 15
            )
        )
        val state = FinanceUiState(
            fixedBills = listOf(aluguel, netflix),
            transactions = txs,
            settings = settings,
            isLoading = false
        )

        assertEquals(15, effectiveFixedBillCashDay(netflix, settings))
        assertEquals(5, effectiveFixedBillCashDay(aluguel, settings))

        val summary = calcularResumoMensal(dez2026, state, txsPreFiltradas = txs, hojeYm = dez2026)
        assertEquals(BigDecimal("2944.10"), summary.dist.aportePrincipal)

        val plan = calcularPlanoOrcamentoQuinzenal(
            mesAtual = dez2026,
            state = state,
            txsPreFiltradas = txs,
            hoje = hoje27Dez
        )
        assertEquals(BigDecimal("1200.00"), plan.q1.fixedPlanned)
        assertEquals(BigDecimal("55.90"), plan.q2.fixedPlanned)
        assertEquals(BigDecimal("1300.00"), plan.q1.goalAndColchaoSuggested)
        assertEquals(BigDecimal("1644.10"), plan.q2.goalAndColchaoSuggested)

        val (sugQ1, sugQ2) = splitGoalAporteByQuinzena(summary.dist.aportePrincipal, plan)
        assertEquals(BigDecimal("1300.00"), sugQ1)
        assertEquals(BigDecimal("1644.10"), sugQ2)

        val homeState = buildLiveHomeState(dez2026, state, txs, hoje = hoje27Dez)
        val q1Ui = homeState.quinzenas[0]
        val q2Ui = homeState.quinzenas[1]
        assertFalse(q1Ui.hasVariableBudget)
        assertFalse(q2Ui.hasVariableBudget)
        assertEquals(BigDecimal("1200.00"), q1Ui.fixedPlanned)
        assertEquals(BigDecimal("55.90"), q2Ui.fixedPlanned)
        assertEquals(BigDecimal("300.00"), q2Ui.variableSpent)
    }

    @Test
    fun `conta fixa no cartao com vencimento da fatura na 1a quinzena entra em Q1`() {
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2500.00"),
            salarioDia15 = BigDecimal("2000.00"),
            diaPagamentoQ1 = 1,
            diaPagamentoQ2 = 15,
            diaFechamentoCartao = 3,
            diaVencimentoCartao = 10,
            mensalUnico = false
        )
        val assinatura = FixedBill(
            id = "f-sub",
            nome = "Streaming",
            categoria = "Assinaturas",
            valor = BigDecimal("49.90"),
            diaVencimento = 20,
            formaPagamento = "Crédito",
            inicioYm = "2026-12"
        )
        val state = FinanceUiState(
            fixedBills = listOf(assinatura),
            transactions = emptyList(),
            settings = settings,
            isLoading = false
        )

        assertEquals(10, effectiveFixedBillCashDay(assinatura, settings))
        val plan = calcularPlanoOrcamentoQuinzenal(
            mesAtual = dez2026,
            state = state,
            hoje = LocalDate.of(2026, 12, 5)
        )
        assertEquals(BigDecimal("49.90"), plan.q1.fixedPlanned)
        assertEquals(BigDecimal("0.00"), plan.q2.fixedPlanned)
    }

    @Test
    fun `nao ha dupla contagem quando existe teto variavel e gasto esta dentro do teto`() {
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2000.00"),
            salarioDia15 = BigDecimal("2000.00"),
            tetoVariavel = BigDecimal("1000.00"),
            mensalUnico = false
        )
        val dist = calcularDistribuicaoMensal(
            anoMes = dez2026,
            rendaTotal = BigDecimal("4000.00"),
            contasFixas = BigDecimal("1000.00"),
            settings = settings,
            despesasVariaveisRealizadas = BigDecimal("350.00")
        )
        // Disponível 3000 - max(teto 1000, gasto 350) = 2000 (não 1650)
        assertEquals(BigDecimal("1000.00"), dist.orcamentoVariavel)
        assertEquals(BigDecimal("2000.00"), dist.aportePrincipal)
    }

    @Test
    fun `estouro de teto variavel reduz sugestao de aporte para a sobra real`() {
        val alloc = CategoryBudgetAllocation(
            goalCents = 150_000L, // R$ 1.500,00
            items = mapOf("Alimentação" to BudgetItemPlan(100_000L)) // R$ 1.000,00
        )
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2000.00"),
            salarioDia15 = BigDecimal("2000.00"),
            mensalUnico = false,
            budgetAllocation = alloc
        )
        val dist = calcularDistribuicaoMensal(
            anoMes = dez2026,
            rendaTotal = BigDecimal("4000.00"),
            contasFixas = BigDecimal("1000.00"),
            settings = settings,
            budgetAllocation = alloc,
            despesasVariaveisRealizadas = BigDecimal("1800.00")
        )
        // Disponível 3000 - max(teto 1000, gasto 1800) = 1200 < meta 1500
        assertEquals(BigDecimal("1000.00"), dist.orcamentoVariavel)
        assertEquals(BigDecimal("1200.00"), dist.aportePrincipal)
    }

    @Test
    fun `gasto sem teto na Q1 e deficit na Q2 sao absorvidos preservando soma exata das sugestoes`() {
        val settings = AppSettings(
            salarioDia01 = BigDecimal("3000.00"),
            salarioDia15 = BigDecimal("500.00"),
            diaPagamentoQ1 = 1,
            diaPagamentoQ2 = 15,
            mensalUnico = false
        )
        val contas = listOf(
            FixedBill("f1", "Internet", "Moradia", BigDecimal("200.00"), 5, "Pix", "2026-12"),
            FixedBill("f2", "Aluguel", "Moradia", BigDecimal("1200.00"), 20, "Pix", "2026-12")
        )
        val txs = listOf(
            TransactionItem(
                id = "g1",
                tipo = TransactionType.EXPENSE,
                nome = "Compra",
                valor = BigDecimal("600.00"),
                categoria = "Compras e Pessoal",
                dataIso = "2026-12-06",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        val state = FinanceUiState(
            fixedBills = contas,
            transactions = txs,
            settings = settings,
            isLoading = false
        )

        val plan = calcularPlanoOrcamentoQuinzenal(
            mesAtual = dez2026,
            state = state,
            txsPreFiltradas = txs,
            hoje = LocalDate.of(2026, 12, 10)
        )
        // Q1: 3000 - 200 - 600 = 2200; Q2: 500 - 1200 = -700 (déficit absorvido por Q1 -> 1500)
        assertEquals(BigDecimal("1500.00"), plan.q1.goalAndColchaoSuggested)
        assertEquals(BigDecimal("0.00"), plan.q2.goalAndColchaoSuggested)
        assertEquals(
            plan.monthlyGoalAndColchao,
            plan.q1.goalAndColchaoSuggested + plan.q2.goalAndColchaoSuggested
        )
    }

    @Test
    fun `alerta de teto legitimo permanece ativo quando Q1 esgota teto mensal e Q2 tem gasto`() {
        val alloc = CategoryBudgetAllocation(
            goalCents = 0L,
            items = mapOf("Alimentação" to BudgetItemPlan(50_000L)) // R$ 500,00
        )
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2000.00"),
            salarioDia15 = BigDecimal("2000.00"),
            diaPagamentoQ1 = 1,
            diaPagamentoQ2 = 15,
            mensalUnico = false,
            budgetAllocation = alloc
        )
        val txs = listOf(
            TransactionItem(
                id = "g-q1",
                tipo = TransactionType.EXPENSE,
                nome = "Mercado Q1",
                valor = BigDecimal("600.00"),
                categoria = "Alimentação",
                dataIso = "2026-12-05",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            ),
            TransactionItem(
                id = "g-q2",
                tipo = TransactionType.EXPENSE,
                nome = "Mercado Q2",
                valor = BigDecimal("100.00"),
                categoria = "Alimentação",
                dataIso = "2026-12-18",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        val state = FinanceUiState(
            fixedBills = emptyList(),
            transactions = txs,
            settings = settings,
            isLoading = false
        )

        val homeState = buildLiveHomeState(dez2026, state, txs, hoje = hoje27Dez)
        val q2Ui = homeState.quinzenas[1]
        assertTrue(q2Ui.hasVariableBudget)
        assertEquals(BigDecimal("0.00"), q2Ui.variableLimit)
        assertEquals(BigDecimal("100.00"), q2Ui.variableSpent)
        assertEquals(1f, q2Ui.progress, 0.001f)
    }

    @Test
    fun `assinatura no cartao nao e marcada como atrasada e acompanha o status da fatura`() {
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2500.00"),
            salarioDia15 = BigDecimal("2000.00"),
            diaPagamentoQ1 = 1,
            diaPagamentoQ2 = 15,
            diaFechamentoCartao = 8,
            diaVencimentoCartao = 15,
            mensalUnico = false
        )
        val aluguel = FixedBill("f-aluguel", "Aluguel", "Moradia", BigDecimal("1200.00"), 5, "Pix", "2026-12")
        val netflix = FixedBill("f-netflix", "Netflix", "Assinaturas", BigDecimal("55.90"), 10, "Crédito", "2026-12")

        val statePendente = FinanceUiState(
            fixedBills = listOf(aluguel, netflix),
            paidFixedKeys = emptySet(),
            settings = settings,
            isLoading = false
        )

        val bm27 = calcularOrcamentoMensal(dez2026, statePendente, emptyList(), hoje = hoje27Dez)
        val moradia27 = bm27.fixedLines.first { it.label == "Moradia" }
        val assinaturas27 = bm27.fixedLines.first { it.label == "Assinaturas" }
        assertTrue(moradia27.hasOverdueBill)
        assertFalse(assinaturas27.hasOverdueBill)
        assertEquals(1, assinaturas27.creditBills)
        assertEquals(0, assinaturas27.creditBillsPaid)

        val bm12 = calcularOrcamentoMensal(dez2026, statePendente, emptyList(), hoje = LocalDate.of(2026, 12, 12))
        val assinaturas12 = bm12.fixedLines.first { it.label == "Assinaturas" }
        assertFalse(assinaturas12.hasOverdueBill)

        val statePago = statePendente.copy(paidFixedKeys = setOf("2026-12|f-netflix"))
        val bmPago = calcularOrcamentoMensal(dez2026, statePago, emptyList(), hoje = hoje27Dez)
        val assinaturasPago = bmPago.fixedLines.first { it.label == "Assinaturas" }
        assertFalse(assinaturasPago.hasOverdueBill)
        assertEquals(1, assinaturasPago.billsPaid)
        assertEquals(1, assinaturasPago.creditBillsPaid)

        val homeState = buildLiveHomeState(dez2026, statePendente, emptyList(), hoje = hoje27Dez)
        val aluguelUi = homeState.upcomingBills.first { it.id == "f-aluguel" }
        val netflixUi = homeState.upcomingBills.first { it.id == "f-netflix" }
        assertFalse(aluguelUi.isOnCreditInvoice)
        assertEquals(5, aluguelUi.dueDay)
        assertTrue(netflixUi.isOnCreditInvoice)
        assertEquals(15, netflixUi.dueDay)
    }

    @Test
    fun `categoria mista de contas fixas so sinaliza atraso se houver conta fora do cartao vencida`() {
        val settings = AppSettings(
            salarioDia01 = BigDecimal("3000.00"),
            diaFechamentoCartao = 8,
            diaVencimentoCartao = 15,
            mensalUnico = true
        )
        val aluguel = FixedBill("f-aluguel", "Aluguel", "Moradia", BigDecimal("1200.00"), 5, "Pix", "2026-12")
        val seguro = FixedBill("f-seguro", "Seguro", "Moradia", BigDecimal("90.00"), 10, "Crédito", "2026-12")

        val stateComAluguelPendente = FinanceUiState(
            fixedBills = listOf(aluguel, seguro),
            paidFixedKeys = emptySet(),
            settings = settings,
            isLoading = false
        )
        val bmAtrasado = calcularOrcamentoMensal(dez2026, stateComAluguelPendente, emptyList(), hoje = hoje27Dez)
        val moradiaAtrasado = bmAtrasado.fixedLines.first { it.label == "Moradia" }
        assertTrue(moradiaAtrasado.hasOverdueBill)

        val stateSoSeguroPendente = stateComAluguelPendente.copy(paidFixedKeys = setOf("2026-12|f-aluguel"))
        val bmFatura = calcularOrcamentoMensal(dez2026, stateSoSeguroPendente, emptyList(), hoje = hoje27Dez)
        val moradiaFatura = bmFatura.fixedLines.first { it.label == "Moradia" }
        assertFalse(moradiaFatura.hasOverdueBill)
        assertEquals(2, moradiaFatura.bills)
        assertEquals(1, moradiaFatura.billsPaid)
        assertEquals(1, moradiaFatura.creditBills)
        assertEquals(0, moradiaFatura.creditBillsPaid)
    }
}
