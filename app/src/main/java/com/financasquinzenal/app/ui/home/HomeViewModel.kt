package com.financasquinzenal.app.ui.home

import androidx.compose.ui.graphics.vector.ImageVector
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryBudgetProgress
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.categoryIcon
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class GoalBarRole { PRIMARY, INFO, ALERTA }

data class UpcomingBillUi(
    val id: String,
    val name: String,
    val dueDay: Int,
    val paymentMethod: String,
    val amount: BigDecimal,
    val daysUntilDue: Int,
    val categoryKey: CategoryKey,
    val isPaid: Boolean = false,
    val isOnCreditInvoice: Boolean = false,
    val cardName: String? = null
) {
    constructor(
        id: String,
        name: String,
        dueDay: Int,
        paymentMethod: String,
        amount: BigDecimal,
        daysUntilDue: Int,
        categoria: String,
        isPaid: Boolean = false,
        isOnCreditInvoice: Boolean = false,
        cardName: String? = null
    ) : this(
        id = id,
        name = name,
        dueDay = dueDay,
        paymentMethod = paymentMethod,
        amount = amount,
        daysUntilDue = daysUntilDue,
        categoryKey = CategoryCatalog.categoryKeyOf(categoria, comoContaFixa = true),
        isPaid = isPaid,
        isOnCreditInvoice = isOnCreditInvoice,
        cardName = cardName
    )

    val icon: ImageVector
        get() = categoryIcon(categoryKey)
}

data class QuinzenaUi(
    val title: String,
    val statusTag: String,
    val isCurrent: Boolean,
    val subtitle: String,
    val balance: BigDecimal,
    val spent: BigDecimal,
    val totalIncome: BigDecimal,
    val fixedPlanned: BigDecimal = MoneyUtil.ZERO,
    val variableLimit: BigDecimal = MoneyUtil.ZERO,
    val variableSpent: BigDecimal = MoneyUtil.ZERO,
    val variableRemaining: BigDecimal = MoneyUtil.ZERO,
    val dailyRecommended: BigDecimal = MoneyUtil.ZERO,
    val endDay: Int = 14,
    val isClosed: Boolean = false,
    val hasBudgetPlan: Boolean = false,
    val hasVariableBudget: Boolean = false,
    val nonCreditFixedPlanned: BigDecimal = fixedPlanned,
    val cashOutflowPlanned: BigDecimal = fixedPlanned + variableSpent,
    val projectedCashBalance: BigDecimal = totalIncome - cashOutflowPlanned,
    val incomeRealized: BigDecimal = MoneyUtil.ZERO
) {
    val progress: Float
        get() = when {
            hasBudgetPlan && hasVariableBudget && variableLimit > MoneyUtil.ZERO ->
                (variableSpent.toFloat() / variableLimit.toFloat()).coerceIn(0f, 1f)
            hasBudgetPlan && hasVariableBudget && variableSpent > MoneyUtil.ZERO ->
                1f
            totalIncome > MoneyUtil.ZERO ->
                (spent.toFloat() / totalIncome.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

data class GoalUi(
    val id: String,
    val name: String,
    val savedAmount: BigDecimal,
    val targetAmount: BigDecimal,
    val barRole: GoalBarRole,
    val isDebt: Boolean = false
) {
    val remainingAmount: BigDecimal
        get() = (targetAmount - savedAmount).max(MoneyUtil.ZERO)

    val progress: Float
        get() = if (targetAmount > MoneyUtil.ZERO) {
            (savedAmount.toFloat() / targetAmount.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val percentageInt: Int
        get() = (progress * 100f).roundToIntSafe()
}

private fun Float.roundToIntSafe(): Int =
    BigDecimal.valueOf(this.toDouble()).setScale(0, RoundingMode.HALF_UP).toInt()

data class RecentEntryUi(
    val id: String,
    val title: String,
    val meta: String,
    val amount: BigDecimal,
    val isIncome: Boolean,
    val categoryKey: CategoryKey,
    val statusBadge: String? = null
) {
    constructor(
        id: String,
        title: String,
        meta: String,
        amount: BigDecimal,
        isIncome: Boolean,
        categoria: String,
        statusBadge: String? = null
    ) : this(
        id = id,
        title = title,
        meta = meta,
        amount = amount,
        isIncome = isIncome,
        categoryKey = if (isIncome) CategoryKey.RECEITA else CategoryCatalog.categoryKeyOf(categoria, comoContaFixa = false),
        statusBadge = statusBadge
    )

    val icon: ImageVector
        get() = categoryIcon(categoryKey)
}

data class HomeUiState(
    val yearMonth: YearMonth = YearMonth.now(),
    val referenceDate: LocalDate = LocalDate.now(),
    val hideValues: Boolean = false,
    val isMensalUnico: Boolean = false,
    val totalIncome: BigDecimal = MoneyUtil.ZERO,
    val totalExpenses: BigDecimal = MoneyUtil.ZERO,
    val fixedBillsCount: Int = 0,
    val fixedBillsPaidCount: Int = 0,
    val fixedBillsTotal: BigDecimal = MoneyUtil.ZERO,
    val fixedBillsPendingTotal: BigDecimal = MoneyUtil.ZERO,
    val pendingIncomeTotal: BigDecimal = MoneyUtil.ZERO,
    val pendingExpensesTotal: BigDecimal = MoneyUtil.ZERO,
    val upcomingBills: List<UpcomingBillUi> = emptyList(),
    val quinzenas: List<QuinzenaUi> = emptyList(),
    val goals: List<GoalUi> = emptyList(),
    val recentEntries: List<RecentEntryUi> = emptyList(),
    val budgetAllocation: CategoryBudgetAllocation = CategoryBudgetAllocation(),
    val categoryProgress: List<CategoryBudgetProgress> = emptyList(),
    val unbudgetedProgress: List<CategoryBudgetProgress> = emptyList()
) {
    val hasIncome: Boolean
        get() = totalIncome > MoneyUtil.ZERO

    val projectedBalance: BigDecimal
        get() = totalIncome - totalExpenses

    val availableBudget: BigDecimal
        get() = totalIncome - fixedBillsTotal

    val hasBudgetConfigured: Boolean
        get() = !budgetAllocation.isEmpty

    val activeBudgetNotice: BudgetNotice?
        get() = budgetAllocation.notice?.takeIf { !it.acknowledged }

    val fixedBudgetProgress: List<CategoryBudgetProgress>
        get() = categoryProgress.filter { !it.isGoal && it.layer == CategoryLayer.FIXED }

    val goalBudgetProgress: CategoryBudgetProgress?
        get() = categoryProgress.firstOrNull { it.isGoal }

    val essentialBudgetProgress: List<CategoryBudgetProgress>
        get() = categoryProgress.filter { !it.isGoal && it.layer == CategoryLayer.ESSENTIAL }

    val flexibleBudgetProgress: List<CategoryBudgetProgress>
        get() = categoryProgress.filter { !it.isGoal && it.layer == CategoryLayer.FLEXIBLE }

    val committedRatio: Float
        get() = if (totalIncome > MoneyUtil.ZERO) {
            (totalExpenses.toFloat() / totalIncome.toFloat()).coerceIn(0f, 1f)
        } else 0f

    val committedPercentInt: Int
        get() = if (totalIncome > MoneyUtil.ZERO) {
            ((totalExpenses.divide(totalIncome, 4, RoundingMode.HALF_UP)) * BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .toInt()
        } else 0

    val monthYearTitle: String
        get() {
            val ptBr = Locale.forLanguageTag("pt-BR")
            val monthName = yearMonth.month.getDisplayName(TextStyle.FULL, ptBr)
                .replaceFirstChar { it.titlecase(ptBr) }
            return "$monthName ${yearMonth.year}"
        }

    val monthLowercaseName: String
        get() = yearMonth.month.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("pt-BR")).lowercase()
}

fun formatNumberOnly(valor: BigDecimal): String = MoneyUtil.formatNumericOnly(valor)

fun calcularDiasAteVencimento(hoje: LocalDate, yearMonth: YearMonth, diaVencimento: Int): Int {
    val diaValido = diaVencimento.coerceIn(1, yearMonth.lengthOfMonth())
    val dataVenc = yearMonth.atDay(diaValido)
    return ChronoUnit.DAYS.between(hoje, dataVenc).toInt()
}
