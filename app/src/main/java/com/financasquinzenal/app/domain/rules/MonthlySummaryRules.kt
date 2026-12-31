package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.DistribuicaoMes
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.FixedIncome
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/**
 * Resumo financeiro mensal único compartilhado por Home, Orçamento, Lançamentos,
 * Metas, Ajustes, Widget e Lembretes (FIN-01 / ARQ-01).
 */
data class MonthlyFinancialSummary(
    val mesAtual: YearMonth,
    val activeFixedBills: List<FixedBill>,
    val despesasVar: List<TransactionItem>,
    val creditoDoMes: List<TransactionItem>,
    val receitas: List<TransactionItem>,
    val recTotal: BigDecimal,
    val fixTotal: BigDecimal,
    val varTotal: BigDecimal,
    val creditoTotalMes: BigDecimal,
    val baseRenda: BigDecimal,
    val saldoPrevisto: BigDecimal,
    val dist: DistribuicaoMes,
    val tetoDiarioAtivo: BigDecimal,
    val livreDiarias: BigDecimal,
    val activeFixedIncomes: List<FixedIncome> = emptyList(),
    val fixedIncomeTotal: BigDecimal = MoneyUtil.ZERO,
    val cashOutflowTotal: BigDecimal = fixTotal + varTotal
)

fun calcularTetoDiarioUnificadoDomain(
    baseRenda: BigDecimal,
    fixTotal: BigDecimal,
    allocation: CategoryBudgetAllocation,
    fallbackTetoVariavel: BigDecimal = MoneyUtil.ZERO
): BigDecimal {
    if (baseRenda <= MoneyUtil.ZERO) return MoneyUtil.ZERO
    val incomeCents = MoneyUtil.toCents(baseRenda).coerceAtLeast(0L)
    val effectiveAllocation = if (allocation.isLegacy) {
        migrateAllocationFromPercentages(
            legacyPercentages = allocation.legacyPercentages ?: emptyMap(),
            legacyGoalsPercentage = allocation.legacyGoalsPercentage,
            incomeCents = incomeCents
        )
    } else {
        allocation
    }
    if (effectiveAllocation.isEmpty) {
        return fallbackTetoVariavel
            .max(MoneyUtil.ZERO)
            .min((baseRenda - fixTotal).max(MoneyUtil.ZERO))
            .setScale(2, RoundingMode.HALF_UP)
    }

    val totalVariavelCents = CategoryCatalog.displayOrder
        .sumOf { effectiveAllocation.plannedCentsFor(it) }

    return MoneyUtil.fromCents(totalVariavelCents)
        .max(MoneyUtil.ZERO)
        .min((baseRenda - fixTotal).max(MoneyUtil.ZERO))
        .setScale(2, RoundingMode.HALF_UP)
}

fun calcularResumoMensal(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsPreFiltradas: List<TransactionItem>? = null,
    hojeYm: YearMonth = YearMonth.now(),
    hoje: LocalDate = if (hojeYm == YearMonth.now()) LocalDate.now() else hojeYm.atDay(1)
): MonthlyFinancialSummary {
    val txsDoMes = txsPreFiltradas ?: state.transactions.filter { it.effectiveYearMonth() == mesAtual }
    val activeFixedBills = activeFixedBillsOf(mesAtual, state, txsDoMes, hojeYm)
    val activeFixedIncomes = activeFixedIncomesOf(mesAtual, state, txsDoMes, hojeYm)

    val despesasVar = txsDoMes.filter { it.tipo == TransactionType.EXPENSE }
    val creditoDoMes = despesasVar.filter { it.isCredit() }
    val receitas = txsDoMes.filter { it.tipo == TransactionType.INCOME }

    val fixedIncomeTotal = activeFixedIncomes.fold(MoneyUtil.ZERO) { acc, f -> acc + f.valor }
    val recTotal = receitas.fold(MoneyUtil.ZERO) { acc, r -> acc + r.valor } + fixedIncomeTotal
    val fixTotal = activeFixedBills.fold(MoneyUtil.ZERO) { acc, f -> acc + f.valor }
    val varTotalCents = despesasVar.sumOf { signedCategoryExpenseCents(it) }.coerceAtLeast(0L)
    val creditoTotalCents = creditoDoMes.sumOf { signedCategoryExpenseCents(it) }.coerceAtLeast(0L)
    val varTotal = MoneyUtil.fromCents(varTotalCents)
    val creditoTotalMes = MoneyUtil.fromCents(creditoTotalCents)
    val cashOutflowCents = calculateProjectedCashExpensesCents(
        mesAtual = mesAtual,
        state = state,
        txsDoMes = txsDoMes,
        activeFixedBills = activeFixedBills,
        today = hoje
    )
    val cashOutflowTotal = MoneyUtil.fromCents(cashOutflowCents)
    val saldoPrevisto = recTotal - cashOutflowTotal

    val baseRenda = baseIncomeOf(state, txsDoMes, mesAtual = mesAtual, hojeYm = hojeYm)
    val effectiveSettings = if (state.settings.budgetAllocation.isEmpty) {
        val tetoDiarioUnificado = calcularTetoDiarioUnificadoDomain(
            baseRenda = baseRenda,
            fixTotal = fixTotal,
            allocation = state.settings.budgetAllocation,
            fallbackTetoVariavel = state.settings.tetoVariavel
        )
        state.settings.copy(tetoVariavel = tetoDiarioUnificado)
    } else {
        state.settings
    }
    val dist = calcularDistribuicaoMensal(
        anoMes = mesAtual,
        rendaTotal = baseRenda,
        contasFixas = fixTotal,
        settings = effectiveSettings,
        despesasVariaveisRealizadas = varTotal
    )
    val tetoDiarioAtivo = dist.orcamentoVariavel
    val livreDiarias = (tetoDiarioAtivo - varTotal).max(MoneyUtil.ZERO)

    return MonthlyFinancialSummary(
        mesAtual = mesAtual,
        activeFixedBills = activeFixedBills,
        despesasVar = despesasVar,
        creditoDoMes = creditoDoMes,
        receitas = receitas,
        recTotal = recTotal,
        fixTotal = fixTotal,
        varTotal = varTotal,
        creditoTotalMes = creditoTotalMes,
        baseRenda = baseRenda,
        saldoPrevisto = saldoPrevisto,
        dist = dist,
        tetoDiarioAtivo = tetoDiarioAtivo,
        livreDiarias = livreDiarias,
        activeFixedIncomes = activeFixedIncomes,
        fixedIncomeTotal = fixedIncomeTotal,
        cashOutflowTotal = cashOutflowTotal
    )
}
