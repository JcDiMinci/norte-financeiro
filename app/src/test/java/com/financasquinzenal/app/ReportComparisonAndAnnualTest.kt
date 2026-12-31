package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.GoalLedgerItem
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.calcularComparativoMesAnterior
import com.financasquinzenal.app.domain.rules.calcularResumoAnual
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportComparisonAndAnnualTest {

    private fun tx(
        id: String,
        tipo: TransactionType,
        nome: String,
        valor: String,
        categoria: String,
        dataIso: String
    ) = TransactionItem(
        id = id,
        tipo = tipo,
        nome = nome,
        valor = BigDecimal(valor),
        categoria = categoria,
        dataIso = dataIso,
        formaPagamento = "Pix",
        status = PaymentStatus.PAID_OR_RECEIVED
    )

    @Test
    fun `comparativo calcula variacoes de entradas, despesas e categorias ordenadas por impacto`() {
        val nov = YearMonth.of(2026, 11)
        val dez = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 27)
        val txs = listOf(
            tx("r1", TransactionType.INCOME, "Salário", "2000.00", "Salário", "2026-11-01"),
            tx("d1", TransactionType.EXPENSE, "Mercado", "500.00", "Alimentação", "2026-11-10"),
            tx("d2", TransactionType.EXPENSE, "Uber", "200.00", "Transporte", "2026-11-12"),
            tx("r2", TransactionType.INCOME, "Salário", "2500.00", "Salário", "2026-12-01"),
            tx("d3", TransactionType.EXPENSE, "Mercado", "800.00", "Alimentação", "2026-12-10"),
            tx("d4", TransactionType.EXPENSE, "Uber", "100.00", "Transporte", "2026-12-12")
        )
        val state = FinanceUiState(transactions = txs, isLoading = false)

        val report = calcularComparativoMesAnterior(dez, state, hoje = hoje)
        assertTrue(report.hasPreviousData)
        assertEquals(nov, report.previousMonth)
        assertEquals(BigDecimal("500.00"), report.incomeDelta)
        assertEquals(25, report.incomeDeltaPercent)
        assertEquals(BigDecimal("200.00"), report.expensesDelta)
        assertEquals(29, report.expensesDeltaPercent)

        assertEquals(listOf("Alimentação", "Transporte"), report.categoryDeltas.map { it.category })
        assertEquals(BigDecimal("300.00"), report.categoryDeltas[0].deltaAmount)
        assertEquals(60, report.categoryDeltas[0].deltaPercent)
        assertEquals(BigDecimal("-100.00"), report.categoryDeltas[1].deltaAmount)
        assertEquals(-50, report.categoryDeltas[1].deltaPercent)
    }

    @Test
    fun `comparativo trata categoria nova com deltaPercent null e categoria zerada com -100`() {
        val dez = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 27)
        val txs = listOf(
            tx("d1", TransactionType.EXPENSE, "Cinema", "150.00", "Lazer e Assinaturas", "2026-11-15"),
            tx("d2", TransactionType.EXPENSE, "Farmácia", "80.00", "Saúde", "2026-12-10")
        )
        val state = FinanceUiState(transactions = txs, isLoading = false)

        val report = calcularComparativoMesAnterior(dez, state, hoje = hoje)
        val byCat = report.categoryDeltas.associateBy { it.category }

        assertNull(byCat.getValue("Saúde").deltaPercent)
        assertEquals(-100, byCat.getValue("Lazer e Assinaturas").deltaPercent)
    }

    @Test
    fun `comparativo sinaliza hasPreviousData false quando mes anterior esta vazio`() {
        val dez = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 27)
        val state = FinanceUiState(
            transactions = listOf(tx("r1", TransactionType.INCOME, "Salário", "3000.00", "Salário", "2026-12-01")),
            isLoading = false
        )

        val report = calcularComparativoMesAnterior(dez, state, hoje = hoje)
        assertFalse(report.hasPreviousData)
        assertNull(report.incomeDeltaPercent)
    }

    @Test
    fun `resumo anual soma apenas meses ativos sem projetar meses futuros vazios`() {
        val hoje = LocalDate.of(2026, 11, 15)
        val state = FinanceUiState(
            fixedBills = listOf(
                FixedBill("f1", "Aluguel", "Moradia", BigDecimal("1000.00"), 5, "Pix", "2026-10")
            ),
            transactions = listOf(
                tx("r1", TransactionType.INCOME, "Salário", "3000.00", "Salário", "2026-10-01"),
                tx("r2", TransactionType.INCOME, "Salário", "3000.00", "Salário", "2026-11-01"),
                tx("d1", TransactionType.EXPENSE, "Mercado", "400.00", "Alimentação", "2026-11-05")
            ),
            isLoading = false
        )

        val report = calcularResumoAnual(2026, state, hoje = hoje)
        assertEquals(2026, report.year)
        assertEquals(2, report.activeMonthsCount)
        assertEquals(BigDecimal("6000.00"), report.totalIncome)
        assertEquals(BigDecimal("2000.00"), report.totalFixedExpenses)
        assertEquals(BigDecimal("400.00"), report.totalVariableExpenses)
        assertEquals(BigDecimal("2400.00"), report.totalExpenses)
        assertEquals(BigDecimal("3600.00"), report.netBalance)
        assertEquals(BigDecimal("1200.00"), report.averageMonthlyExpense)
    }

    @Test
    fun `resumo anual contabiliza aportes liquidos em metas ignorando saldo inicial e outros anos`() {
        val state = FinanceUiState(
            goalLedger = listOf(
                GoalLedgerItem("m0", "g1", BigDecimal("500.00"), "2026-01-01", "Saldo inicial"),
                GoalLedgerItem("m1", "g1", BigDecimal("300.00"), "2026-06-10", "Aporte"),
                GoalLedgerItem("m2", "g1", BigDecimal("-100.00"), "2026-09-10", "Resgate"),
                GoalLedgerItem("m3", "g1", BigDecimal("700.00"), "2025-12-20", "Ano anterior")
            ),
            isLoading = false
        )

        val report = calcularResumoAnual(2026, state, hoje = LocalDate.of(2026, 12, 27))
        assertEquals(BigDecimal("200.00"), report.totalGoalSaved)
    }
}
