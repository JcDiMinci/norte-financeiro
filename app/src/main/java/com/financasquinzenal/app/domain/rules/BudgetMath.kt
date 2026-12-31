package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.BudgetStatus
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigInteger
import java.time.YearMonth
import kotlin.math.roundToLong

const val NEAR_LIMIT_PERCENT = 90
const val STEP_CENTS = 1_000L

const val SUGGESTED_HISTORY_MONTHS = 3   // meses completos olhados para trás
const val SUGGESTED_MIN_MONTHS = 2       // mínimo de meses com dados para usar o histórico

data class SpendHistory(
    val byCategory: Map<String, Long>,   // as 6 categorias variáveis, sempre presentes (0 se não houve gasto)
    val monthsWithData: Int
)

data class SuggestedBudgetProfile(
    val hasActiveGoals: Boolean = false,
    val currentMonthSpendByCategory: Map<String, Long> = emptyMap()
)

fun fixedSharePercent(incomeCents: Long, fixedCents: Long): Int {
    if (incomeCents <= 0L) return 0
    val safeFixed = BigInteger.valueOf(fixedCents.coerceAtLeast(0L))
    val safeIncome = BigInteger.valueOf(incomeCents)
    val halfIncome = safeIncome.shiftRight(1)
    return safeFixed
        .multiply(BigInteger.valueOf(100L))
        .add(halfIncome)
        .divide(safeIncome)
        .min(BigInteger.valueOf(100L))
        .toInt()
        .coerceIn(0, 100)
}

fun resolveSuggestedGroupWeights(
    incomeCents: Long,
    fixedCents: Long,
    hasActiveGoals: Boolean
): List<Long> {
    val fixedPct = fixedSharePercent(incomeCents, fixedCents)
    return when {
        fixedPct < 35 -> if (hasActiveGoals) listOf(25L, 45L, 30L) else listOf(20L, 45L, 35L)
        fixedPct < 55 -> if (hasActiveGoals) listOf(20L, 50L, 30L) else listOf(15L, 50L, 35L)
        else -> if (hasActiveGoals) listOf(15L, 60L, 25L) else listOf(10L, 60L, 30L)
    }
}

private fun effectiveSuggestedCategories(
    history: SpendHistory,
    profile: SuggestedBudgetProfile
): List<String> {
    val result = ArrayList<String>(VARIABLE_CATEGORIES.size + 4)
    val seen = LinkedHashSet<String>()
    VARIABLE_CATEGORIES.forEach {
        result.add(it)
        seen.add(it)
    }

    fun tryAdd(raw: String) {
        val norm = CategoryCatalog.normalizeCategory(raw)
        if (norm in seen) return
        if (CategoryCatalog.layerOf(norm) == CategoryLayer.FIXED) return
        result.add(norm)
        seen.add(norm)
    }

    CategoryCatalog.customCategories().forEach { tryAdd(it.nome) }
    history.byCategory.forEach { (cat, cents) ->
        if (cents > 0L) tryAdd(cat)
    }
    profile.currentMonthSpendByCategory.forEach { (cat, cents) ->
        if (cents > 0L) tryAdd(cat)
    }
    return result
}

fun describeSuggestedPresetReason(
    incomeCents: Long,
    fixedCents: Long,
    history: SpendHistory,
    profile: SuggestedBudgetProfile
): String {
    val fixedPct = fixedSharePercent(incomeCents, fixedCents)
    val effectiveCats = effectiveSuggestedCategories(history, profile)
    val hasHistory = history.monthsWithData >= SUGGESTED_MIN_MONTHS &&
        effectiveCats.any { (history.byCategory[it] ?: 0L) > 0L }
    val hasCurrentMonthSpend = effectiveCats.any {
        (profile.currentMonthSpendByCategory[it] ?: 0L) > 0L
    }
    return when {
        hasHistory -> {
            val metasSuffix = if (profile.hasActiveGoals) " e metas ativas" else ""
            "Baseado nos últimos ${history.monthsWithData} meses, contas fixas ($fixedPct%)$metasSuffix."
        }
        hasCurrentMonthSpend -> {
            val metasPart = if (profile.hasActiveGoals) "metas ativas e " else ""
            "Adaptado às suas contas fixas ($fixedPct%), ${metasPart}gastos deste mês."
        }
        else -> {
            val metasSuffix = if (profile.hasActiveGoals) " e metas ativas" else ""
            "Adaptado às suas contas fixas ($fixedPct%)$metasSuffix."
        }
    }
}

enum class DistributionPreset(val code: String) {
    SUGGESTED("suggested"),
    RULE_50_30_20("50_30_20"),
    ESSENTIAL_HEAVY("essential_heavy")
}

data class FloorTransferSuggestion(
    val targetCategory: String,
    val sourceCategory: String,
    val transferredCents: Long,
    val previousSourceCents: Long
)

data class DistributionPresetResult(
    val allocation: CategoryBudgetAllocation,
    val floorTransfer: FloorTransferSuggestion? = null
)

fun availableCents(incomeCents: Long, fixedCents: Long): Long =
    incomeCents - fixedCents

fun remainingCents(availableCents: Long, distributedCents: Long): Long =
    availableCents - distributedCents

/** Percentuais inteiros que somam exatamente 100 (ou só zeros se o total for <= 0). */
fun percentsLargestRemainder(amountsCents: List<Long>): List<Int> {
    val sanitized = amountsCents.map { it.coerceAtLeast(0L) }
    val total = sanitized.fold(BigInteger.ZERO) { acc, v -> acc.add(BigInteger.valueOf(v)) }
    if (total <= BigInteger.ZERO) return List(sanitized.size) { 0 }

    val hundred = BigInteger.valueOf(100L)
    val floors = IntArray(sanitized.size)
    val remainders = Array<BigInteger>(sanitized.size) { BigInteger.ZERO }
    var floorSum = 0

    for (i in sanitized.indices) {
        val qr = BigInteger.valueOf(sanitized[i]).multiply(hundred).divideAndRemainder(total)
        floors[i] = qr[0].toInt()
        remainders[i] = qr[1]
        floorSum += floors[i]
    }

    val missing = 100 - floorSum
    sanitized.indices
        .sortedWith(compareByDescending<Int> { remainders[it] }.thenBy { it })
        .take(missing)
        .forEach { floors[it] += 1 }

    return floors.toList()
}

/**
 * Percentuais de [allocatedAmountsCents] em relação a [availableCents], com o segmento "restante"
 * no último elemento da lista retornada (tamanho = allocatedAmountsCents.size + 1).
 * - Se [availableCents] <= 0: retorna zeros.
 * - Se a soma alocada <= [availableCents]: usa [percentsLargestRemainder], garantindo soma exata == 100.
 * - Se a soma alocada > [availableCents] (excesso): calcula cada percentual real sobre [availableCents]
 *   com arredondamento HALF_UP seguro contra overflow (BigInteger) e restante = 0.
 */
fun percentsOfAvailable(allocatedAmountsCents: List<Long>, availableCents: Long): List<Int> {
    if (availableCents <= 0L) return List(allocatedAmountsCents.size + 1) { 0 }
    val sanitized = allocatedAmountsCents.map { it.coerceAtLeast(0L) }
    val availBi = BigInteger.valueOf(availableCents)
    val distributedBi = sanitized.fold(BigInteger.ZERO) { acc, v -> acc.add(BigInteger.valueOf(v)) }

    if (distributedBi <= availBi) {
        val rem = availBi.subtract(distributedBi).longValueExact()
        return percentsLargestRemainder(sanitized + rem)
    }

    val hundred = BigInteger.valueOf(100L)
    val halfAvail = availBi.shiftRight(1)
    val result = ArrayList<Int>(sanitized.size + 1)
    for (v in sanitized) {
        val pct = BigInteger.valueOf(v)
            .multiply(hundred)
            .add(halfAvail)
            .divide(availBi)
            .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
            .toInt()
        result.add(pct)
    }
    result.add(0)
    return result
}

/** Reparte um total em centavos por pesos inteiros sem perder nem criar centavos. */
fun distributeCents(totalCents: Long, weights: List<Long>): List<Long> {
    val sanitizedWeights = weights.map { it.coerceAtLeast(0L) }
    val weightSum = sanitizedWeights.fold(BigInteger.ZERO) { acc, w -> acc.add(BigInteger.valueOf(w)) }
    if (totalCents <= 0L || weightSum <= BigInteger.ZERO) return List(sanitizedWeights.size) { 0L }

    val totalBi = BigInteger.valueOf(totalCents)
    val base = LongArray(sanitizedWeights.size)
    val remainders = Array<BigInteger>(sanitizedWeights.size) { BigInteger.ZERO }
    var baseSum = 0L

    for (i in sanitizedWeights.indices) {
        val qr = totalBi.multiply(BigInteger.valueOf(sanitizedWeights[i])).divideAndRemainder(weightSum)
        base[i] = qr[0].longValueExact()
        remainders[i] = qr[1]
        baseSum += base[i]
    }

    val missing = (totalCents - baseSum).toInt()
    sanitizedWeights.indices
        .sortedWith(compareByDescending<Int> { remainders[it] }.thenBy { it })
        .take(missing)
        .forEach { base[it] += 1L }

    return base.toList()
}

fun budgetStatusOf(spentCents: Long, plannedCents: Long): BudgetStatus = when {
    spentCents > plannedCents -> BudgetStatus.OVER
    plannedCents > 0L &&
            BigInteger.valueOf(spentCents).multiply(BigInteger.valueOf(100L)) >=
            BigInteger.valueOf(plannedCents).multiply(BigInteger.valueOf(NEAR_LIMIT_PERCENT.toLong())) ->
        BudgetStatus.NEAR_LIMIT
    else -> BudgetStatus.OK
}

fun belowFloor(plannedCents: Long, floorCents: Long?): Boolean =
    floorCents != null && plannedCents < floorCents

fun snapToStep(cents: Long, step: Long = STEP_CENTS): Long {
    if (step <= 0L) return cents.coerceAtLeast(0L)
    val safe = BigInteger.valueOf(cents.coerceAtLeast(0L))
    val stepBi = BigInteger.valueOf(step)
    val halfStep = BigInteger.valueOf(step / 2L)
    val snapped = safe.add(halfStep).divide(stepBi).multiply(stepBi)
    return snapped.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact()
}

fun stepUp(currentCents: Long, remainingCents: Long, step: Long = STEP_CENTS): Long {
    val current = currentCents.coerceAtLeast(0L)
    val headroom = remainingCents.coerceAtLeast(0L)
    return current + minOf(step.coerceAtLeast(0L), headroom)
}

fun stepDown(currentCents: Long, step: Long = STEP_CENTS): Long =
    (currentCents - step.coerceAtLeast(0L)).coerceAtLeast(0L)

fun valueFromSlider(
    fraction: Float,
    availableCents: Long,
    currentCents: Long,
    remainingCents: Long,
    step: Long = STEP_CENTS
): Long {
    if (availableCents <= 0L) return 0L
    val clamped = fraction.coerceIn(0f, 1f)
    val raw = (clamped.toDouble() * availableCents).roundToLong()
    val cap = currentCents.coerceAtLeast(0L) + remainingCents.coerceAtLeast(0L)
    return snapToStep(raw, step).coerceIn(0L, cap)
}

fun sliderFraction(plannedCents: Long, availableCents: Long): Float =
    if (availableCents <= 0L) 0f
    else (plannedCents.coerceAtLeast(0L).toDouble() / availableCents.toDouble())
        .toFloat()
        .coerceIn(0f, 1f)

fun crossesFloor(oldCents: Long, newCents: Long, floorCents: Long?): Boolean =
    floorCents != null && oldCents >= floorCents && newCents < floorCents

/** Converte o JSON legado (% sobre receita) para centavos, descartando categorias fixas e sem criar pisos. */
fun migrateAllocationFromPercentages(
    legacyPercentages: Map<String, Int>,
    legacyGoalsPercentage: Int,
    incomeCents: Long
): CategoryBudgetAllocation {
    if (incomeCents <= 0L) return CategoryBudgetAllocation()

    fun centsOf(pct: Int): Long {
        val numerator = BigInteger.valueOf(incomeCents)
            .multiply(BigInteger.valueOf(pct.coerceIn(0, 100).toLong()))
            .add(BigInteger.valueOf(50L))
        return numerator.divide(BigInteger.valueOf(100L))
            .min(BigInteger.valueOf(Long.MAX_VALUE))
            .longValueExact()
    }

    val items = CategoryCatalog.expenseCategories
        .filter { CategoryCatalog.layerOf(it) != CategoryLayer.FIXED }
        .mapNotNull { category ->
            val pct = legacyPercentages[category] ?: return@mapNotNull null
            if (pct <= 0) null else category to BudgetItemPlan(plannedCents = centsOf(pct), floorCents = null)
        }
        .toMap()

    return CategoryBudgetAllocation(
        goalCents = centsOf(legacyGoalsPercentage),
        items = items
    )
}

/** Reduz metas automaticamente quando fixos sobem ou renda cai e o planejado ultrapassa o Disponível. */
fun compensateGoalIfOver(
    allocation: CategoryBudgetAllocation,
    availableCents: Long,
    reasonCode: String,
    deltaCents: Long
): CategoryBudgetAllocation {
    val over = allocation.plannedTotalCents - availableCents
    if (over <= 0L || allocation.goalCents <= 0L) return allocation

    val cut = minOf(over, allocation.goalCents)
    val activeNotice = allocation.notice?.takeIf { !it.acknowledged }
    val previous = activeNotice?.previousCents ?: allocation.goalCents
    val accumulatedDelta = (activeNotice?.deltaCents ?: 0L) + deltaCents.coerceAtLeast(0L)
    val updatedGoal = allocation.goalCents - cut

    return allocation.copy(
        goalCents = updatedGoal,
        notice = BudgetNotice(
            kindCode = "goal_reduced",
            previousCents = previous,
            newCents = updatedGoal,
            deltaCents = accumulatedDelta,
            reasonCode = reasonCode,
            acknowledged = false
        )
    )
}

/** Sugestão de quanto devolver: o que as metas perderam, limitado ao que a categoria tem. */
fun suggestMoveToGoalCents(notice: BudgetNotice, sourcePlannedCents: Long): Long =
    minOf(sourcePlannedCents.coerceAtLeast(0L), (notice.previousCents - notice.newCents).coerceAtLeast(0L))

/** Transfere valor de uma categoria para metas (ou outra categoria) sem ultrapassar o saldo da origem. */
fun moveCents(
    allocation: CategoryBudgetAllocation,
    fromCategory: String,
    toGoal: Boolean,
    cents: Long,
    toCategory: String? = null
): CategoryBudgetAllocation {
    if (cents <= 0L) return allocation
    val normalizedFrom = CategoryCatalog.normalizeCategory(fromCategory)
    val sourcePlan = allocation.items[normalizedFrom] ?: return allocation
    val moved = minOf(cents, sourcePlan.plannedCents)
    if (moved <= 0L) return allocation

    val normalizedTarget = if (toGoal) {
        null
    } else {
        val target = toCategory?.let { CategoryCatalog.normalizeCategory(it) } ?: return allocation
        if (target == normalizedFrom || CategoryCatalog.layerOf(target) == CategoryLayer.FIXED) {
            return allocation
        }
        target
    }

    val updatedItems = allocation.items.toMutableMap()
    val remainingSource = (sourcePlan.plannedCents - moved).coerceAtLeast(0L)
    val preservedFloor = sourcePlan.floorCents?.takeIf { it > 0L }
    if (remainingSource <= 0L && preservedFloor == null) {
        updatedItems.remove(normalizedFrom)
    } else {
        updatedItems[normalizedFrom] = sourcePlan.copy(
            plannedCents = remainingSource,
            floorCents = preservedFloor
        )
    }

    return if (toGoal) {
        allocation.copy(
            goalCents = allocation.goalCents + moved,
            items = updatedItems
        )
    } else {
        val target = normalizedTarget!!
        val existingTarget = updatedItems[target]
        updatedItems[target] = BudgetItemPlan(
            plannedCents = (existingTarget?.plannedCents ?: 0L) + moved,
            floorCents = existingTarget?.floorCents
        )
        allocation.copy(items = updatedItems)
    }
}

private val ESSENTIAL_CATEGORIES = listOf("Alimentação", "Transporte", "Saúde")
private val ESSENTIAL_WEIGHTS = listOf(15L, 5L, 3L)

private val FLEXIBLE_CATEGORIES = listOf("Lazer e Assinaturas", "Compras e Pessoal", "Outros")
private val FLEXIBLE_WEIGHTS = listOf(9L, 10L, 8L)

private val VARIABLE_CATEGORIES = ESSENTIAL_CATEGORIES + FLEXIBLE_CATEGORIES

/**
 * Monta o histórico de despesas variáveis nos [monthsBack] meses completos anteriores a [referenceMonth].
 * Respeita o mês efetivo de competência/fatura ([TransactionItem.effectiveYearMonthOrNull]) para que
 * parcelas de cartão de crédito entrem no mês da fatura e não todas no mês da compra.
 */
fun buildSpendHistory(
    transactions: List<TransactionItem>,
    referenceMonth: YearMonth,
    monthsBack: Int = SUGGESTED_HISTORY_MONTHS
): SpendHistory {
    val totals = linkedMapOf<String, Long>().apply {
        VARIABLE_CATEGORIES.forEach { put(it, 0L) }
    }
    if (monthsBack <= 0) {
        return SpendHistory(byCategory = totals, monthsWithData = 0)
    }

    val windowMonths = (1..monthsBack)
        .map { referenceMonth.minusMonths(it.toLong()) }
        .toSet()
    val activeMonths = mutableSetOf<YearMonth>()

    for (tx in transactions) {
        if (tx.tipo != TransactionType.EXPENSE) continue
        val txMonth = tx.effectiveYearMonthOrNull() ?: continue
        if (txMonth !in windowMonths) continue

        val normalizedCategory = CategoryCatalog.normalizeCategory(tx.categoria)
        if (CategoryCatalog.layerOf(normalizedCategory) == CategoryLayer.FIXED) continue

        val cents = MoneyUtil.toCents(tx.valor)
        if (cents <= 0L) continue

        totals[normalizedCategory] = (totals[normalizedCategory] ?: 0L) + cents
        activeMonths.add(txMonth)
    }

    return SpendHistory(
        byCategory = totals,
        monthsWithData = activeMonths.size
    )
}

/**
 * Aplica um modelo de distribuição sobre o Disponível.
 * Soma garantida == availableCents (quando availableCents > 0).
 * Pisos gravados apenas em Alimentação (2/3) e Saúde (100%), sem herdar pisos anteriores.
 *
 * @param recentExpensesByCategory @deprecated Ignorado; utilize [history] construído por [buildSpendHistory].
 * @param minimumFloorsCents @deprecated Ignorado; os modelos não herdam mais pisos anteriores.
 */
@Suppress("UNUSED_PARAMETER")
fun applyDistributionPreset(
    preset: DistributionPreset,
    incomeCents: Long,
    fixedCents: Long,
    recentExpensesByCategory: Map<String, Long> = emptyMap(),
    minimumFloorsCents: Map<String, Long> = emptyMap(),
    history: SpendHistory = SpendHistory(emptyMap(), 0),
    profile: SuggestedBudgetProfile = SuggestedBudgetProfile()
): DistributionPresetResult {
    val available = availableCents(incomeCents, fixedCents)
    if (available <= 0L) {
        return DistributionPresetResult(CategoryBudgetAllocation())
    }

    return when (preset) {
        DistributionPreset.ESSENTIAL_HEAVY ->
            buildGroupAllocation(
                availableCents = available,
                groupWeights = listOf(15L, 55L, 30L)
            )

        DistributionPreset.RULE_50_30_20 -> {
            val targetNeeds = BigInteger.valueOf(incomeCents.coerceAtLeast(0L))
                .multiply(BigInteger.valueOf(50L))
                .add(BigInteger.valueOf(50L))
                .divide(BigInteger.valueOf(100L))
                .min(BigInteger.valueOf(Long.MAX_VALUE))
                .longValueExact()
            val essentialBudget = (targetNeeds - fixedCents.coerceAtLeast(0L)).coerceIn(0L, available)
            val rest = available - essentialBudget
            val (flexibleBudget, goalBudget) = distributeCents(rest, listOf(30L, 20L))

            buildFromGroupBudgets(
                goalBudget = goalBudget,
                essentialBudget = essentialBudget,
                flexibleBudget = flexibleBudget
            )
        }

        DistributionPreset.SUGGESTED -> {
            val groupWeights = resolveSuggestedGroupWeights(
                incomeCents = incomeCents,
                fixedCents = fixedCents,
                hasActiveGoals = profile.hasActiveGoals
            )
            val (goalBudget, essentialBudget, flexibleBudget) = distributeCents(available, groupWeights)
            val nativeBaseWeights = distributeCents(essentialBudget, ESSENTIAL_WEIGHTS) +
                distributeCents(flexibleBudget, FLEXIBLE_WEIGHTS)
            val variableBudget = available - goalBudget

            val effectiveCats = effectiveSuggestedCategories(history, profile)
            val baseWeights = effectiveCats.mapIndexed { idx, _ ->
                if (idx < nativeBaseWeights.size) nativeBaseWeights[idx] else 0L
            }

            val historyWeights = effectiveCats.map { cat ->
                (history.byCategory[cat] ?: 0L).coerceAtLeast(0L)
            }
            val currentMonthWeights = effectiveCats.map { cat ->
                (profile.currentMonthSpendByCategory[cat] ?: 0L).coerceAtLeast(0L)
            }

            val finalAmounts = when {
                history.monthsWithData >= SUGGESTED_MIN_MONTHS && historyWeights.sum() > 0L -> {
                    val historyShare = distributeCents(variableBudget, historyWeights)
                    val blendedWeights = List(effectiveCats.size) { idx ->
                        historyShare[idx] + baseWeights[idx]
                    }
                    distributeCents(variableBudget, blendedWeights)
                }
                currentMonthWeights.sum() > 0L -> {
                    val currentShare = distributeCents(variableBudget, currentMonthWeights)
                    val blendedWeights = List(effectiveCats.size) { idx ->
                        currentShare[idx] + (baseWeights[idx].coerceAtLeast(0L) * 3L)
                    }
                    distributeCents(variableBudget, blendedWeights)
                }
                else -> baseWeights
            }

            val rawMap = linkedMapOf<String, Long>()
            effectiveCats.forEachIndexed { idx, cat ->
                if (finalAmounts[idx] > 0L) rawMap[cat] = finalAmounts[idx]
            }
            finalizeWithFloors(goalBudget, rawMap, emptyMap())
        }
    }
}

private fun buildGroupAllocation(
    availableCents: Long,
    groupWeights: List<Long>
): DistributionPresetResult {
    val (goalBudget, essentialBudget, flexibleBudget) = distributeCents(availableCents, groupWeights)
    return buildFromGroupBudgets(goalBudget, essentialBudget, flexibleBudget)
}

private fun buildFromGroupBudgets(
    goalBudget: Long,
    essentialBudget: Long,
    flexibleBudget: Long
): DistributionPresetResult {
    val essentialAmounts = distributeCents(essentialBudget, ESSENTIAL_WEIGHTS)
    val flexibleAmounts = distributeCents(flexibleBudget, FLEXIBLE_WEIGHTS)

    val rawMap = linkedMapOf<String, Long>()
    ESSENTIAL_CATEGORIES.forEachIndexed { idx, cat ->
        if (essentialAmounts[idx] > 0L) rawMap[cat] = essentialAmounts[idx]
    }
    FLEXIBLE_CATEGORIES.forEachIndexed { idx, cat ->
        if (flexibleAmounts[idx] > 0L) rawMap[cat] = flexibleAmounts[idx]
    }

    return finalizeWithFloors(goalBudget, rawMap, emptyMap())
}

private fun finalizeWithFloors(
    goalBudget: Long,
    rawAmounts: MutableMap<String, Long>,
    minimumFloorsCents: Map<String, Long>
): DistributionPresetResult {
    var transferSuggestion: FloorTransferSuggestion? = null

    for (essential in listOf("Alimentação", "Saúde")) {
        val requiredFloor = minimumFloorsCents[essential]?.coerceAtLeast(0L) ?: continue
        val current = rawAmounts[essential] ?: 0L
        if (requiredFloor > current) {
            val needed = requiredFloor - current
            val donor = FLEXIBLE_CATEGORIES
                .mapNotNull { cat -> rawAmounts[cat]?.takeIf { it > 0L }?.let { cat to it } }
                .maxByOrNull { it.second }

            if (donor != null) {
                val pulled = minOf(needed, donor.second)
                rawAmounts[essential] = current + pulled
                val newDonorVal = donor.second - pulled
                if (newDonorVal <= 0L) rawAmounts.remove(donor.first) else rawAmounts[donor.first] = newDonorVal

                if (pulled > 0L && transferSuggestion == null) {
                    transferSuggestion = FloorTransferSuggestion(
                        targetCategory = essential,
                        sourceCategory = donor.first,
                        transferredCents = pulled,
                        previousSourceCents = donor.second
                    )
                }
            }
        }
    }

    val items = rawAmounts.mapValues { (cat, cents) ->
        val floor = when (cat) {
            "Alimentação" -> BigInteger.valueOf(cents.coerceAtLeast(0L))
                .multiply(BigInteger.valueOf(2L))
                .divide(BigInteger.valueOf(3L))
                .longValueExact()
            "Saúde" -> cents
            else -> null
        }
        BudgetItemPlan(plannedCents = cents, floorCents = floor)
    }

    return DistributionPresetResult(
        allocation = CategoryBudgetAllocation(goalCents = goalBudget, items = items),
        floorTransfer = transferSuggestion
    )
}