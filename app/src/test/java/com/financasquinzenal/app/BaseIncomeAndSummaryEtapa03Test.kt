package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.baseIncomeCentsOf
import com.financasquinzenal.app.domain.rules.baseIncomeOf
import com.financasquinzenal.app.domain.rules.calcularDistribuicaoMensal
import com.financasquinzenal.app.domain.rules.calcularOrcamentoMensal
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.ui.home.computeCommittedProgress
import com.financasquinzenal.app.ui.home.formatHeroCurrencyParts
import com.financasquinzenal.app.ui.screens.common.calculateMonthlySnapshot
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BaseIncomeAndSummaryEtapa03Test {

    private val dez2026 = YearMonth.of(2026, 12)
    private val out2026 = YearMonth.of(2026, 10)
    private val jan2027 = YearMonth.of(2027, 1)

    // =========================================================================
    // DEC-01 Opção A — Regra Única de Renda-Base
    // =========================================================================

    @Test
    fun `DEC-01 Opcao A soma receita extra sobre salario padrao mesmo antes do salario ser lancado`() {
        val state = FinanceUiState(
            settings = AppSettings(
                salarioDia01 = BigDecimal("1500.00"),
                salarioDia15 = BigDecimal("1500.00"),
                mensalUnico = false
            )
        )
        val txs = listOf(
            TransactionItem(
                id = "ex-1",
                tipo = TransactionType.INCOME,
                nome = "Projeto Freelance",
                valor = BigDecimal("500.00"),
                categoria = "Freelance",
                dataIso = "2026-12-03",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )

        assertEquals(BigDecimal("3500.00"), baseIncomeOf(state, txs, mesAtual = dez2026, hojeYm = dez2026))
        assertEquals(350_000L, baseIncomeCentsOf(state, txs, mesAtual = dez2026, hojeYm = dez2026))
    }

    @Test
    fun `DEC-01 Opcao A mantem salario padrao integral com 1a quinzena lancada e soma extra`() {
        val state = FinanceUiState(
            settings = AppSettings(
                salarioDia01 = BigDecimal("1500.00"),
                salarioDia15 = BigDecimal("1500.00"),
                mensalUnico = false
            )
        )
        val txs = listOf(
            TransactionItem("sal-2026-12-01", TransactionType.INCOME, "Salário 1ª Quinzena", BigDecimal("1500.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("ex-2", TransactionType.INCOME, "Venda equipamento", BigDecimal("500.00"), "Renda Extra", "2026-12-05", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )

        assertEquals(BigDecimal("3500.00"), baseIncomeOf(state, txs, mesAtual = dez2026, hojeYm = dez2026))
    }

    @Test
    fun `DEC-01 Opcao A usa salario lancado maior que padrao e soma bonus extra no modo mensal unico`() {
        val state = FinanceUiState(
            settings = AppSettings(
                salarioDia01 = BigDecimal("3000.00"),
                salarioDia15 = BigDecimal("1500.00"), // deve ser ignorado com mensalUnico = true
                mensalUnico = true
            )
        )
        val txs = listOf(
            TransactionItem("sal-2026-12-01", TransactionType.INCOME, "Salário Mensal", BigDecimal("3400.00"), "Salário", "2026-12-05", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("bonus-1", TransactionType.INCOME, "Bônus anual", BigDecimal("600.00"), "Bônus", "2026-12-10", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )

        assertEquals(BigDecimal("4000.00"), baseIncomeOf(state, txs, mesAtual = dez2026, hojeYm = dez2026))
    }

    @Test
    fun `DEC-01 Opcao A nao projeta salario atual em mes passado vazio e preserva historico real`() {
        val state = FinanceUiState(
            settings = AppSettings(
                salarioDia01 = BigDecimal("4000.00"),
                mensalUnico = true
            )
        )

        // Mês passado vazio -> R$ 0,00 (sem renda fantasma)
        assertEquals(BigDecimal("0.00"), baseIncomeOf(state, emptyList(), mesAtual = out2026, hojeYm = dez2026))

        // Mês passado com histórico real (antes de um aumento salarial) -> mantém R$ 2.800,00
        val txsPassado = listOf(
            TransactionItem("sal-2026-10-01", TransactionType.INCOME, "Salário", BigDecimal("2500.00"), "Salário", "2026-10-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("ex-passado", TransactionType.INCOME, "Extra", BigDecimal("300.00"), "Renda Extra", "2026-10-12", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )
        assertEquals(BigDecimal("2800.00"), baseIncomeOf(state, txsPassado, mesAtual = out2026, hojeYm = dez2026))

        // Mês futuro vazio -> projeta salário padrão para planejamento
        assertEquals(BigDecimal("4000.00"), baseIncomeOf(state, emptyList(), mesAtual = jan2027, hojeYm = dez2026))
    }

    // =========================================================================
    // FIN-01 / ARQ-01 — Paridade entre Motor Central, Snapshot, Orçamento e Distribuição
    // =========================================================================

    @Test
    fun `FIN-01 paridade total entre calcularResumoMensal, calculateMonthlySnapshot, calcularOrcamentoMensal e distribuicao`() {
        val alloc = CategoryBudgetAllocation(
            goalCents = 50_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 80_000L),
                "Transporte" to BudgetItemPlan(plannedCents = 40_000L)
            )
        )
        val settings = AppSettings(
            salarioDia01 = BigDecimal("2000.00"),
            salarioDia15 = BigDecimal("2000.00"),
            mensalUnico = false,
            budgetAllocation = alloc
        )
        val bills = listOf(
            FixedBill("f1", "Aluguel", "Moradia", BigDecimal("1200.00"), 5, "Pix", "2026-01")
        )
        val txs = listOf(
            TransactionItem("sal-2026-12-01", TransactionType.INCOME, "Salário 1ª Quinzena", BigDecimal("2000.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("ex-1", TransactionType.INCOME, "Consultoria", BigDecimal("500.00"), "Freelance", "2026-12-04", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("d-1", TransactionType.EXPENSE, "Mercado", BigDecimal("350.00"), "Alimentação", "2026-12-05", "Débito", PaymentStatus.PAID_OR_RECEIVED)
        )
        val state = FinanceUiState(
            fixedBills = bills,
            transactions = txs,
            settings = settings,
            isLoading = false
        )

        val summary = calcularResumoMensal(dez2026, state, txsPreFiltradas = txs, hojeYm = dez2026)
        val snapshot = calculateMonthlySnapshot(dez2026, state, txsPreFiltradas = txs, hojeYm = dez2026)
        val budget = calcularOrcamentoMensal(dez2026, state, txs, hoje = LocalDate.of(2026, 12, 10))
        val dist = calcularDistribuicaoMensal(dez2026, state, txs, hojeYm = dez2026)

        // Renda-base unificada = max(2000, 4000) + 500 = 4500
        assertEquals(BigDecimal("4500.00"), summary.baseRenda)
        assertEquals(summary.baseRenda, snapshot.baseRenda)
        assertEquals(450_000L, budget.incomeCents)

        // Fixas, teto variável e livre diárias idênticos em todas as camadas
        assertEquals(BigDecimal("1200.00"), summary.fixTotal)
        assertEquals(summary.fixTotal, snapshot.fixTotal)
        assertEquals(120_000L, budget.fixedCents)
        assertEquals(BigDecimal("1200.00"), summary.tetoDiarioAtivo)
        assertEquals(summary.tetoDiarioAtivo, snapshot.tetoDiarioAtivo)
        assertEquals(summary.tetoDiarioAtivo, dist.orcamentoVariavel)
        assertEquals(BigDecimal("850.00"), summary.livreDiarias)
    }

    @Test
    fun `FIN-01 cenario de deficit mantem teto e livre zerados sem valores negativos quebrados`() {
        val state = FinanceUiState(
            fixedBills = listOf(
                FixedBill("f1", "Aluguel Alto", "Moradia", BigDecimal("3500.00"), 5, "Pix", "2026-01")
            ),
            settings = AppSettings(
                salarioDia01 = BigDecimal("2500.00"),
                mensalUnico = true,
                budgetAllocation = CategoryBudgetAllocation(
                    items = mapOf("Alimentação" to BudgetItemPlan(50_000L))
                )
            )
        )
        val summary = calcularResumoMensal(dez2026, state, hojeYm = dez2026)
        val budget = calcularOrcamentoMensal(dez2026, state, emptyList(), hoje = LocalDate.of(2026, 12, 10))

        assertEquals(BigDecimal("2500.00"), summary.baseRenda)
        assertEquals(-100_000L, budget.availableCents)
        assertEquals(BigDecimal("0.00"), summary.tetoDiarioAtivo)
        assertEquals(BigDecimal("0.00"), summary.livreDiarias)
    }

    // =========================================================================
    // FIN-12 — HeroBalanceCard (formatação negativa e percentual em déficit)
    // =========================================================================

    @Test
    fun `FIN-12 formatHeroCurrencyParts nunca gera R$ -R$ em saldo negativo`() {
        assertEquals("R$ " to "1.250,50", formatHeroCurrencyParts(BigDecimal("1250.50")))
        assertEquals("-R$ " to "500,00", formatHeroCurrencyParts(BigDecimal("-500.00")))
        assertEquals("R$ " to "0,00", formatHeroCurrencyParts(BigDecimal.ZERO))

        val (prefix, numeric) = formatHeroCurrencyParts(BigDecimal("-1420.75"))
        val combined = "$prefix$numeric"
        assertEquals("-R$ 1.420,75", combined)
        assertFalse("Nunca pode duplicar R$", combined.contains("R$ -R$"))
    }

    @Test
    fun `FIN-12 computeCommittedProgress exibe percentual real acima de 100 em deficit e trava barra em 1f`() {
        val (ratioNormal, pctNormal) = computeCommittedProgress(BigDecimal("4000.00"), BigDecimal("2000.00"))
        assertEquals(0.5f, ratioNormal, 0.001f)
        assertEquals(50, pctNormal)

        val (ratioDeficit, pctDeficit) = computeCommittedProgress(BigDecimal("3000.00"), BigDecimal("3750.00"))
        assertEquals(1.0f, ratioDeficit, 0.001f)
        assertEquals(125, pctDeficit)

        val (ratioSemRenda, pctSemRenda) = computeCommittedProgress(BigDecimal.ZERO, BigDecimal("900.00"))
        assertEquals(1.0f, ratioSemRenda, 0.001f)
        assertNull("Sem receita e com gasto deve sinalizar déficit (null)", pctSemRenda)

        val (ratioZero, pctZero) = computeCommittedProgress(BigDecimal.ZERO, BigDecimal.ZERO)
        assertEquals(0.0f, ratioZero, 0.001f)
        assertEquals(0, pctZero)
    }

    // =========================================================================
    // FIN-11 — Categorias de Receita
    // =========================================================================

    @Test
    fun `FIN-11 CategoryCatalog preserva categorias de receita e distingue salario de extras`() {
        assertEquals("Freelance", CategoryCatalog.normalizeIncomeCategory("freelance"))
        assertEquals("Renda Extra", CategoryCatalog.normalizeIncomeCategory("extra"))
        assertEquals("Bônus", CategoryCatalog.normalizeIncomeCategory("13º"))
        assertEquals("Dividendos", CategoryCatalog.normalizeIncomeCategory("Dividendos"))

        val txSalario = TransactionItem("sal-2026-12-01", TransactionType.INCOME, "Salário", BigDecimal("3000.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        val txExtra = TransactionItem("tx-2", TransactionType.INCOME, "Freela", BigDecimal("500.00"), "Freelance", "2026-12-04", "Pix", PaymentStatus.PAID_OR_RECEIVED)

        assertTrue(CategoryCatalog.isSalaryIncome(txSalario))
        assertFalse(CategoryCatalog.isSalaryIncome(txExtra))
    }
}
