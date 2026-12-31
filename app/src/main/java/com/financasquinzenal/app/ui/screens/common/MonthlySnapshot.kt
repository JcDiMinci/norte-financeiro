package com.financasquinzenal.app.ui.screens.common

import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.DistribuicaoMes
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.FixedIncome
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.domain.rules.calcularTetoDiarioUnificadoDomain
import java.math.BigDecimal
import java.time.YearMonth

internal fun calcularTetoDiarioUnificado(
    baseRenda: BigDecimal,
    fixTotal: BigDecimal,
    allocation: CategoryBudgetAllocation
): BigDecimal = calcularTetoDiarioUnificadoDomain(
    baseRenda = baseRenda,
    fixTotal = fixTotal,
    allocation = allocation
)

internal data class MonthlySummarySnapshot<D>(
    val activeFixedBills: List<FixedBill>,
    val despesasVar: List<TransactionItem>,
    val creditoDoMes: List<TransactionItem>,
    val receitas: List<TransactionItem>,
    val recTotal: BigDecimal,
    val fixTotal: BigDecimal,
    val varTotal: BigDecimal,
    val creditoTotalMes: BigDecimal,
    val baseRenda: BigDecimal,
    val dist: D,
    val tetoDiarioAtivo: BigDecimal,
    val activeFixedIncomes: List<FixedIncome> = emptyList(),
    val fixedIncomeTotal: BigDecimal = java.math.BigDecimal.ZERO
)

internal fun calculateMonthlySnapshot(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsPreFiltradas: List<TransactionItem>? = null,
    hojeYm: YearMonth = YearMonth.now()
): MonthlySummarySnapshot<DistribuicaoMes> {
    val summary = calcularResumoMensal(
        mesAtual = mesAtual,
        state = state,
        txsPreFiltradas = txsPreFiltradas,
        hojeYm = hojeYm
    )
    return MonthlySummarySnapshot(
        activeFixedBills = summary.activeFixedBills,
        despesasVar = summary.despesasVar,
        creditoDoMes = summary.creditoDoMes,
        receitas = summary.receitas,
        recTotal = summary.recTotal,
        fixTotal = summary.fixTotal,
        varTotal = summary.varTotal,
        creditoTotalMes = summary.creditoTotalMes,
        baseRenda = summary.baseRenda,
        dist = summary.dist,
        tetoDiarioAtivo = summary.tetoDiarioAtivo,
        activeFixedIncomes = summary.activeFixedIncomes,
        fixedIncomeTotal = summary.fixedIncomeTotal
    )
}
