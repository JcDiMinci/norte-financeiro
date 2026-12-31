package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.BudgetStatus
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

enum class ReportCategoryStatus {
    FIXED_PLANNED,
    OK,
    NEAR_LIMIT,
    OVER,
    UNBUDGETED
}

data class ReportCategoryRow(
    val category: String,
    val categoryKey: CategoryKey,
    val fixedAmount: BigDecimal,
    val variableSpentAmount: BigDecimal,
    val totalAmount: BigDecimal,
    val sharePercent: Int,
    val variablePlannedAmount: BigDecimal,
    val variableUsagePercent: Int?,
    val status: ReportCategoryStatus
)

data class MonthlyEvolutionPoint(
    val ym: YearMonth,
    val receitas: BigDecimal,
    val despesas: BigDecimal
)

data class CategoryDeltaRow(
    val category: String,
    val categoryKey: CategoryKey,
    val currentAmount: BigDecimal,
    val previousAmount: BigDecimal,
    val deltaAmount: BigDecimal,
    val deltaPercent: Int?
)

data class MonthComparisonReport(
    val currentMonth: YearMonth,
    val previousMonth: YearMonth,
    val currentIncome: BigDecimal,
    val previousIncome: BigDecimal,
    val incomeDelta: BigDecimal,
    val incomeDeltaPercent: Int?,
    val currentExpenses: BigDecimal,
    val previousExpenses: BigDecimal,
    val expensesDelta: BigDecimal,
    val expensesDeltaPercent: Int?,
    val hasPreviousData: Boolean,
    val categoryDeltas: List<CategoryDeltaRow>
)

data class AnnualSummaryReport(
    val year: Int,
    val totalIncome: BigDecimal,
    val totalFixedExpenses: BigDecimal,
    val totalVariableExpenses: BigDecimal,
    val totalExpenses: BigDecimal,
    val netBalance: BigDecimal,
    val totalGoalSaved: BigDecimal,
    val activeMonthsCount: Int,
    val averageMonthlyExpense: BigDecimal
)

/**
 * Formata o nome abreviado do mês em português (pt-BR), ex.: "Jan", "Fev", "Abr", "Mai", "Ago", "Set", "Out", "Dez".
 */
fun formatMesAbrevPtBr(ym: YearMonth): String {
    val ptBr = Locale.forLanguageTag("pt-BR")
    return ym.month.getDisplayName(TextStyle.SHORT, ptBr)
        .replace(".", "")
        .replaceFirstChar { it.uppercase(ptBr) }
}

/**
 * Consolida os gastos por categoria para a tela de Relatórios usando [BudgetMonth] como fonte única (FIN-02):
 * - Separa compromissos fixos ([BudgetMonth.fixedLines]) de despesas variáveis
 *   ([BudgetMonth.essentialLines] + [BudgetMonth.flexibleLines] + [BudgetMonth.unbudgeted]),
 *   eliminando colisões de chaves e falsos "Estourado" quando uma categoria possui gastos fixos e variáveis.
 * - Unifica o limiar de alerta em [NEAR_LIMIT_PERCENT] (90%) via [budgetStatusOf].
 * - Calcula a participação percentual de cada categoria via [percentsLargestRemainder] (soma exata == 100%).
 */
fun calcularCategoriasRelatorio(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hoje: LocalDate = LocalDate.now()
): List<ReportCategoryRow> {
    val budgetMonth = calcularOrcamentoMensal(mesAtual, state, txsDoMes, hoje)

    val fixedByCat = budgetMonth.fixedLines.associate { it.key to it.plannedCents.coerceAtLeast(0L) }
    val varByCat = (budgetMonth.essentialLines + budgetMonth.flexibleLines + budgetMonth.unbudgeted)
        .associateBy { it.key }

    val allCategories = linkedSetOf<String>().apply {
        addAll(fixedByCat.keys)
        addAll(varByCat.keys)
    }

    data class RawRow(
        val category: String,
        val fixedCents: Long,
        val variableSpentCents: Long,
        val variablePlannedCents: Long
    ) {
        val totalCents: Long get() = fixedCents + variableSpentCents
    }

    val rawRows = allCategories
        .map { cat ->
            val fixedCents = fixedByCat[cat] ?: 0L
            val varLine = varByCat[cat]
            val varSpentCents = varLine?.spentCents?.coerceAtLeast(0L) ?: 0L
            val varPlannedCents = varLine?.plannedCents?.coerceAtLeast(0L) ?: 0L
            RawRow(
                category = cat,
                fixedCents = fixedCents,
                variableSpentCents = varSpentCents,
                variablePlannedCents = varPlannedCents
            )
        }
        .filter { it.totalCents > 0L }
        .sortedWith(
            compareByDescending<RawRow> { it.totalCents }
                .thenBy {
                    val idx = CategoryCatalog.displayOrder.indexOf(it.category)
                    if (idx >= 0) idx else Int.MAX_VALUE
                }
                .thenBy { it.category }
        )

    if (rawRows.isEmpty()) return emptyList()

    val sharePercents = percentsLargestRemainder(rawRows.map { it.totalCents })

    return rawRows.mapIndexed { idx, row ->
        val hasVariableSpend = row.variableSpentCents > 0L
        val hasVariableBudget = row.variablePlannedCents > 0L
        val isOnlyFixed = !hasVariableSpend && row.fixedCents > 0L

        val status = when {
            isOnlyFixed -> ReportCategoryStatus.FIXED_PLANNED
            hasVariableBudget -> when (budgetStatusOf(row.variableSpentCents, row.variablePlannedCents)) {
                BudgetStatus.OVER -> ReportCategoryStatus.OVER
                BudgetStatus.NEAR_LIMIT -> ReportCategoryStatus.NEAR_LIMIT
                BudgetStatus.OK -> ReportCategoryStatus.OK
            }
            else -> ReportCategoryStatus.UNBUDGETED
        }

        val variableUsagePercent = if (hasVariableBudget && hasVariableSpend) {
            val rawPct = BigInteger.valueOf(row.variableSpentCents)
                .multiply(BigInteger.valueOf(100L))
                .divide(BigInteger.valueOf(row.variablePlannedCents))
                .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
                .toInt()
            if (row.variableSpentCents > row.variablePlannedCents) {
                rawPct.coerceAtLeast(101)
            } else {
                rawPct
            }
        } else if (hasVariableBudget) {
            0
        } else {
            null
        }

        val catKey = CategoryCatalog.categoryKeyOf(
            categoria = row.category,
            comoContaFixa = isOnlyFixed
        )

        ReportCategoryRow(
            category = row.category,
            categoryKey = catKey,
            fixedAmount = MoneyUtil.fromCents(row.fixedCents),
            variableSpentAmount = MoneyUtil.fromCents(row.variableSpentCents),
            totalAmount = MoneyUtil.fromCents(row.totalCents),
            sharePercent = sharePercents.getOrElse(idx) { 0 },
            variablePlannedAmount = MoneyUtil.fromCents(row.variablePlannedCents),
            variableUsagePercent = variableUsagePercent,
            status = status
        )
    }
}

/**
 * Monta a série de 6 meses (5 meses anteriores até [mesAtual]) usando o motor único [calcularResumoMensal].
 */
fun calcularEvolucao6Meses(
    mesAtual: YearMonth,
    state: FinanceUiState,
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null,
    hojeYm: YearMonth = YearMonth.now()
): List<MonthlyEvolutionPoint> = (-5..0).map { offset ->
    val ym = mesAtual.plusMonths(offset.toLong())
    val txsY = if (transactionsByMonth != null) {
        transactionsByMonth[ym].orEmpty()
    } else {
        state.transactions.filter { it.effectiveYearMonth() == ym }
    }
    val resumo = calcularResumoMensal(
        mesAtual = ym,
        state = state,
        txsPreFiltradas = txsY,
        hojeYm = hojeYm
    )
    MonthlyEvolutionPoint(
        ym = ym,
        receitas = resumo.recTotal,
        despesas = resumo.fixTotal + resumo.varTotal
    )
}

internal fun computeDeltaPercent(current: BigDecimal, previous: BigDecimal): Int? {
    val prevCents = MoneyUtil.toCents(previous)
    if (prevCents <= 0L) return null
    val deltaCents = MoneyUtil.toCents(current) - prevCents
    if (deltaCents == 0L) return 0
    val absDelta = BigInteger.valueOf(kotlin.math.abs(deltaCents))
    val prevBi = BigInteger.valueOf(prevCents)
    val mag = absDelta
        .multiply(BigInteger.valueOf(100L))
        .add(prevBi.shiftRight(1))
        .divide(prevBi)
        .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
        .toInt()
    return if (deltaCents < 0L) -mag else mag
}

fun calcularComparativoMesAnterior(
    mesAtual: YearMonth,
    state: FinanceUiState,
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null,
    hoje: LocalDate = LocalDate.now()
): MonthComparisonReport {
    val mesAnterior = mesAtual.minusMonths(1)
    val hojeYm = YearMonth.from(hoje)
    val txsAtual = transactionsByMonth?.get(mesAtual)
        ?: state.transactions.filter { it.effectiveYearMonth() == mesAtual }
    val txsAnterior = transactionsByMonth?.get(mesAnterior)
        ?: state.transactions.filter { it.effectiveYearMonth() == mesAnterior }

    val resumoAtual = calcularResumoMensal(
        mesAtual = mesAtual,
        state = state,
        txsPreFiltradas = txsAtual,
        hojeYm = hojeYm
    )
    val resumoAnterior = calcularResumoMensal(
        mesAtual = mesAnterior,
        state = state,
        txsPreFiltradas = txsAnterior,
        hojeYm = hojeYm
    )

    val curIncome = resumoAtual.recTotal
    val prevIncome = resumoAnterior.recTotal
    val curExp = resumoAtual.fixTotal + resumoAtual.varTotal
    val prevExp = resumoAnterior.fixTotal + resumoAnterior.varTotal
    val hasPrevData = prevIncome > MoneyUtil.ZERO || prevExp > MoneyUtil.ZERO

    val catsAtual = calcularCategoriasRelatorio(mesAtual, state, txsAtual, hoje)
        .associateBy { it.category }
    val catsAnterior = calcularCategoriasRelatorio(mesAnterior, state, txsAnterior, hoje)
        .associateBy { it.category }

    val categoryDeltas = (catsAtual.keys + catsAnterior.keys)
        .mapNotNull { cat ->
            val cur = catsAtual[cat]?.totalAmount ?: MoneyUtil.ZERO
            val prev = catsAnterior[cat]?.totalAmount ?: MoneyUtil.ZERO
            val delta = cur - prev
            if (delta.compareTo(MoneyUtil.ZERO) == 0) {
                null
            } else {
                val key = catsAtual[cat]?.categoryKey
                    ?: catsAnterior[cat]?.categoryKey
                    ?: CategoryCatalog.categoryKeyOf(cat, comoContaFixa = false)
                CategoryDeltaRow(
                    category = cat,
                    categoryKey = key,
                    currentAmount = cur,
                    previousAmount = prev,
                    deltaAmount = delta,
                    deltaPercent = computeDeltaPercent(cur, prev)
                )
            }
        }
        .sortedWith(
            compareByDescending<CategoryDeltaRow> { it.deltaAmount.abs() }
                .thenBy { it.category }
        )

    return MonthComparisonReport(
        currentMonth = mesAtual,
        previousMonth = mesAnterior,
        currentIncome = curIncome,
        previousIncome = prevIncome,
        incomeDelta = curIncome - prevIncome,
        incomeDeltaPercent = computeDeltaPercent(curIncome, prevIncome),
        currentExpenses = curExp,
        previousExpenses = prevExp,
        expensesDelta = curExp - prevExp,
        expensesDeltaPercent = computeDeltaPercent(curExp, prevExp),
        hasPreviousData = hasPrevData,
        categoryDeltas = categoryDeltas
    )
}

fun calcularResumoAnual(
    year: Int,
    state: FinanceUiState,
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null,
    hoje: LocalDate = LocalDate.now()
): AnnualSummaryReport {
    val hojeYm = YearMonth.from(hoje)
    var totalIncome = MoneyUtil.ZERO
    var totalFixed = MoneyUtil.ZERO
    var totalVar = MoneyUtil.ZERO
    var activeMonthsCount = 0

    for (month in 1..12) {
        val ym = YearMonth.of(year, month)
        val txsM = transactionsByMonth?.get(ym)
            ?: state.transactions.filter { it.effectiveYearMonth() == ym }
        val ymPrefix = "$ym|"
        val hasPaidFixed = state.paidFixedKeys.any { it.startsWith(ymPrefix) }
        val hasReceivedFixedIncome = state.receivedFixedIncomeKeys.any { it.startsWith(ymPrefix) }
        if (ym.isAfter(hojeYm) && txsM.isEmpty() && !hasPaidFixed && !hasReceivedFixedIncome) {
            continue
        }
        val resumo = calcularResumoMensal(
            mesAtual = ym,
            state = state,
            txsPreFiltradas = txsM,
            hojeYm = hojeYm
        )
        totalIncome += resumo.recTotal
        totalFixed += resumo.fixTotal
        totalVar += resumo.varTotal
        if (resumo.recTotal > MoneyUtil.ZERO || (resumo.fixTotal + resumo.varTotal) > MoneyUtil.ZERO) {
            activeMonthsCount += 1
        }
    }

    val totalGoalSaved = state.goalLedger
        .filter { item ->
            !item.isInitialBalance() &&
                runCatching { LocalDate.parse(item.dataIso.trim().take(10)).year == year }
                    .getOrDefault(false)
        }
        .fold(MoneyUtil.ZERO) { acc, m -> acc + m.valor }

    val totalExpenses = totalFixed + totalVar
    val netBalance = totalIncome - totalExpenses
    val averageMonthlyExpense = if (activeMonthsCount > 0) {
        totalExpenses.divide(BigDecimal.valueOf(activeMonthsCount.toLong()), 2, RoundingMode.HALF_UP)
    } else {
        MoneyUtil.ZERO
    }

    return AnnualSummaryReport(
        year = year,
        totalIncome = totalIncome,
        totalFixedExpenses = totalFixed,
        totalVariableExpenses = totalVar,
        totalExpenses = totalExpenses,
        netBalance = netBalance,
        totalGoalSaved = totalGoalSaved,
        activeMonthsCount = activeMonthsCount,
        averageMonthlyExpense = averageMonthlyExpense
    )
}
