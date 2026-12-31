package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.ReportCategoryStatus
import com.financasquinzenal.app.domain.rules.calcularCategoriasRelatorio
import com.financasquinzenal.app.domain.rules.calcularEvolucao6Meses
import com.financasquinzenal.app.domain.rules.formatMesAbrevPtBr
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReportRulesEtapa07Test {

    @Test
    fun `FIN-02 categoria com conta fixa e gasto variavel nao sofre colisao nem falso Estourado`() {
        val mes = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 10)
        // Conta fixa de R$ 300 em Alimentacao + teto variavel de R$ 600 + gasto variavel de R$ 400
        // Antes: somava 300+400=700 contra teto 600 -> falso "Estourado (116%)"!
        val state = FinanceUiState(
            fixedBills = listOf(
                FixedBill("f1", "Cesta Básica", "Alimentação", BigDecimal("300.00"), 5, "Pix", "2026-01")
            ),
            settings = AppSettings(
                salarioDia01 = BigDecimal("4000.00"),
                mensalUnico = true,
                budgetAllocation = CategoryBudgetAllocation(
                    goalCents = 50_000L,
                    items = mapOf("Alimentação" to BudgetItemPlan(plannedCents = 60_000L))
                )
            ),
            isLoading = false
        )
        val txs = listOf(
            TransactionItem("t1", TransactionType.EXPENSE, "Mercado", BigDecimal("400.00"), "Alimentação", "2026-12-03", "Débito", PaymentStatus.PAID_OR_RECEIVED)
        )

        val rows = calcularCategoriasRelatorio(mes, state, txs, hoje)
        assertEquals(1, rows.size)
        val alim = rows.first()
        assertEquals("Alimentação", alim.category)
        assertEquals(BigDecimal("300.00"), alim.fixedAmount)
        assertEquals(BigDecimal("400.00"), alim.variableSpentAmount)
        assertEquals(BigDecimal("700.00"), alim.totalAmount)
        assertEquals(BigDecimal("600.00"), alim.variablePlannedAmount)
        assertEquals(66, alim.variableUsagePercent)
        assertEquals(ReportCategoryStatus.OK, alim.status)
        assertEquals(100, alim.sharePercent)
    }

    @Test
    fun `FIN-02 categoria fixa com despesa avulsa sem teto separa fixo de unbudgeted sem colisao`() {
        val mes = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 10)
        val state = FinanceUiState(
            fixedBills = listOf(
                FixedBill("f1", "Aluguel", "Moradia", BigDecimal("1200.00"), 5, "Pix", "2026-01"),
                FixedBill("f2", "Faculdade", "Educação", BigDecimal("600.00"), 10, "Boleto", "2026-01")
            ),
            settings = AppSettings(salarioDia01 = BigDecimal("4000.00"), mensalUnico = true),
            isLoading = false
        )
        val txs = listOf(
            TransactionItem("t1", TransactionType.EXPENSE, "Lâmpada", BigDecimal("50.00"), "Moradia", "2026-12-04", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )

        val rows = calcularCategoriasRelatorio(mes, state, txs, hoje).associateBy { it.category }

        val moradia = rows.getValue("Moradia")
        assertEquals(BigDecimal("1200.00"), moradia.fixedAmount)
        assertEquals(BigDecimal("50.00"), moradia.variableSpentAmount)
        assertEquals(BigDecimal("1250.00"), moradia.totalAmount)
        assertEquals(BigDecimal("0.00"), moradia.variablePlannedAmount)
        assertNull(moradia.variableUsagePercent)
        assertEquals(ReportCategoryStatus.UNBUDGETED, moradia.status)

        val educacao = rows.getValue("Educação")
        assertEquals(BigDecimal("600.00"), educacao.fixedAmount)
        assertEquals(BigDecimal("0.00"), educacao.variableSpentAmount)
        assertEquals(ReportCategoryStatus.FIXED_PLANNED, educacao.status)
    }

    @Test
    fun `FIN-02 limiar de alerta unificado em 90 por cento e participacao soma exatamente 100`() {
        val mes = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 10)
        val state = FinanceUiState(
            settings = AppSettings(
                salarioDia01 = BigDecimal("5000.00"),
                mensalUnico = true,
                budgetAllocation = CategoryBudgetAllocation(
                    goalCents = 0L,
                    items = mapOf(
                        "Alimentação" to BudgetItemPlan(plannedCents = 100_000L), // 85% -> OK (nao alerta!)
                        "Transporte" to BudgetItemPlan(plannedCents = 100_000L),  // 90% -> NEAR_LIMIT
                        "Saúde" to BudgetItemPlan(plannedCents = 100_000L)        // >100% -> OVER (>= 101%)
                    )
                )
            ),
            isLoading = false
        )
        val txs = listOf(
            TransactionItem("t1", TransactionType.EXPENSE, "Mercado", BigDecimal("850.00"), "Alimentação", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t2", TransactionType.EXPENSE, "Combustível", BigDecimal("900.00"), "Transporte", "2026-12-02", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t3", TransactionType.EXPENSE, "Farmácia", BigDecimal("1000.01"), "Saúde", "2026-12-03", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )

        val rows = calcularCategoriasRelatorio(mes, state, txs, hoje)
        assertEquals(100, rows.sumOf { it.sharePercent })

        val byCat = rows.associateBy { it.category }
        assertEquals(ReportCategoryStatus.OK, byCat.getValue("Alimentação").status)
        assertEquals(85, byCat.getValue("Alimentação").variableUsagePercent)

        assertEquals(ReportCategoryStatus.NEAR_LIMIT, byCat.getValue("Transporte").status)
        assertEquals(90, byCat.getValue("Transporte").variableUsagePercent)

        assertEquals(ReportCategoryStatus.OVER, byCat.getValue("Saúde").status)
        assertEquals(101, byCat.getValue("Saúde").variableUsagePercent)
    }

    @Test
    fun `FIN-02 tres categorias iguais somam exatamente 100 por cento via percentsLargestRemainder`() {
        val mes = YearMonth.of(2026, 12)
        val state = FinanceUiState(isLoading = false)
        val txs = listOf(
            TransactionItem("t1", TransactionType.EXPENSE, "A", BigDecimal("100.00"), "Alimentação", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t2", TransactionType.EXPENSE, "B", BigDecimal("100.00"), "Transporte", "2026-12-02", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t3", TransactionType.EXPENSE, "C", BigDecimal("100.00"), "Outros", "2026-12-03", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )

        val rows = calcularCategoriasRelatorio(mes, state, txs, LocalDate.of(2026, 12, 10))
        assertEquals(listOf(34, 33, 33), rows.map { it.sharePercent })
        assertEquals(100, rows.sumOf { it.sharePercent })
    }

    @Test
    fun `UI-01 formatMesAbrevPtBr retorna meses abreviados em portugues e evolucao cobre 6 meses`() {
        assertEquals("Fev", formatMesAbrevPtBr(YearMonth.of(2026, 2)))
        assertEquals("Abr", formatMesAbrevPtBr(YearMonth.of(2026, 4)))
        assertEquals("Mai", formatMesAbrevPtBr(YearMonth.of(2026, 5)))
        assertEquals("Ago", formatMesAbrevPtBr(YearMonth.of(2026, 8)))
        assertEquals("Set", formatMesAbrevPtBr(YearMonth.of(2026, 9)))
        assertEquals("Out", formatMesAbrevPtBr(YearMonth.of(2026, 10)))
        assertEquals("Dez", formatMesAbrevPtBr(YearMonth.of(2026, 12)))

        val mes = YearMonth.of(2026, 12)
        val state = FinanceUiState(
            transactions = listOf(
                TransactionItem("r1", TransactionType.INCOME, "Salário", BigDecimal("3000.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
                TransactionItem("d1", TransactionType.EXPENSE, "Almoço", BigDecimal("500.00"), "Alimentação", "2026-12-05", "Pix", PaymentStatus.PAID_OR_RECEIVED)
            ),
            isLoading = false
        )
        val pontos = calcularEvolucao6Meses(mes, state, hojeYm = mes)
        assertEquals(6, pontos.size)
        assertEquals(YearMonth.of(2026, 7), pontos.first().ym)
        assertEquals(YearMonth.of(2026, 12), pontos.last().ym)
        assertEquals(BigDecimal("3000.00"), pontos.last().receitas)
        assertEquals(BigDecimal("500.00"), pontos.last().despesas)
    }
}
