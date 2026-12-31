package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.util.MoneyUtil

data class BudgetDraft(
    val goalCents: Long,
    val items: Map<String, BudgetItemPlan>,   // só categorias variáveis (não FIXED)
    val notice: BudgetNotice?
)

data class FloorCross(
    val category: String,
    val oldCents: Long,
    val targetCents: Long,
    val floorCents: Long
)

data class EditResult(
    val draft: BudgetDraft,
    val floorCross: FloorCross?
)

data class BudgetPercents(
    val goal: Int,
    val byCategory: Map<String, Int>,
    val remaining: Int
)

data class RowSubtitle(
    val text: String,
    val isAlert: Boolean
)

object BudgetEditorLogic {

    private val variableCategoriesInOrder: List<String>
        get() = CategoryCatalog.displayOrder.filter { CategoryCatalog.layerOf(it) != CategoryLayer.FIXED }

    fun fromAllocation(a: CategoryBudgetAllocation): BudgetDraft {
        val normalized = linkedMapOf<String, BudgetItemPlan>()
        for ((rawCategory, plan) in a.items) {
            val norm = CategoryCatalog.normalizeCategory(rawCategory)
            val planned = plan.plannedCents.coerceAtLeast(0L)
            val floor = plan.floorCents?.takeIf { it > 0L }
            if (planned > 0L || floor != null) {
                val existing = normalized[norm]
                normalized[norm] = BudgetItemPlan(
                    plannedCents = (existing?.plannedCents ?: 0L) + planned,
                    floorCents = floor ?: existing?.floorCents
                )
            }
        }

        val orderedItems = linkedMapOf<String, BudgetItemPlan>()
        for (cat in CategoryCatalog.displayOrder) {
            normalized[cat]?.let { orderedItems[cat] = it }
        }

        return BudgetDraft(
            goalCents = a.goalCents.coerceAtLeast(0L),
            items = orderedItems,
            notice = a.notice
        )
    }

    fun toAllocation(d: BudgetDraft): CategoryBudgetAllocation {
        val cleanedItems = linkedMapOf<String, BudgetItemPlan>()
        for (cat in CategoryCatalog.displayOrder) {
            val plan = d.items[cat] ?: continue
            val planned = plan.plannedCents.coerceAtLeast(0L)
            val floor = plan.floorCents?.takeIf { it > 0L }
            if (planned > 0L || floor != null) {
                cleanedItems[cat] = BudgetItemPlan(
                    plannedCents = planned,
                    floorCents = floor
                )
            }
        }

        return CategoryBudgetAllocation(
            goalCents = d.goalCents.coerceAtLeast(0L),
            items = cleanedItems,
            notice = d.notice
        )
    }

    fun distributed(d: BudgetDraft): Long {
        val itemsSum = d.items.values.sumOf { it.plannedCents.coerceAtLeast(0L) }
        return d.goalCents.coerceAtLeast(0L) + itemsSum
    }

    fun remaining(availableCents: Long, d: BudgetDraft): Long =
        remainingCents(availableCents = availableCents, distributedCents = distributed(d))

    fun canSave(incomeCents: Long, availableCents: Long, d: BudgetDraft): Boolean =
        incomeCents > 0L && availableCents > 0L && remaining(availableCents, d) >= 0L

    fun setPlanned(d: BudgetDraft, category: String, cents: Long): EditResult {
        val norm = CategoryCatalog.normalizeCategory(category)
        if (norm !in CategoryCatalog.expenseCategories) {
            return EditResult(draft = d, floorCross = null)
        }

        val safeTarget = cents.coerceAtLeast(0L)
        val currentPlan = d.items[norm]
        val oldCents = currentPlan?.plannedCents?.coerceAtLeast(0L) ?: 0L
        val floorCents = currentPlan?.floorCents?.takeIf { it > 0L }

        if (crossesFloor(oldCents = oldCents, newCents = safeTarget, floorCents = floorCents)) {
            return EditResult(
                draft = d,
                floorCross = FloorCross(
                    category = norm,
                    oldCents = oldCents,
                    targetCents = safeTarget,
                    floorCents = floorCents!!
                )
            )
        }

        return EditResult(
            draft = forcePlanned(d, norm, safeTarget),
            floorCross = null
        )
    }

    fun forcePlanned(d: BudgetDraft, category: String, cents: Long): BudgetDraft {
        val norm = CategoryCatalog.normalizeCategory(category)
        if (norm !in CategoryCatalog.expenseCategories) return d

        val safeCents = cents.coerceAtLeast(0L)
        val floorCents = d.items[norm]?.floorCents?.takeIf { it > 0L }
        val updatedItems = d.items.toMutableMap()

        if (safeCents == 0L && floorCents == null) {
            updatedItems.remove(norm)
        } else {
            updatedItems[norm] = BudgetItemPlan(
                plannedCents = safeCents,
                floorCents = floorCents
            )
        }

        return d.copy(items = updatedItems)
    }

    fun setGoal(d: BudgetDraft, cents: Long): BudgetDraft =
        d.copy(goalCents = cents.coerceAtLeast(0L))

    fun setFloor(d: BudgetDraft, category: String, floorCents: Long?): BudgetDraft {
        val norm = CategoryCatalog.normalizeCategory(category)
        if (norm !in CategoryCatalog.expenseCategories) return d

        val cleanFloor = floorCents?.takeIf { it > 0L }
        val currentPlanned = d.items[norm]?.plannedCents?.coerceAtLeast(0L) ?: 0L
        val updatedItems = d.items.toMutableMap()

        if (currentPlanned == 0L && cleanFloor == null) {
            updatedItems.remove(norm)
        } else {
            updatedItems[norm] = BudgetItemPlan(
                plannedCents = currentPlanned,
                floorCents = cleanFloor
            )
        }

        return d.copy(items = updatedItems)
    }

    fun reduceGoalsBy(d: BudgetDraft, overflowCents: Long): BudgetDraft {
        if (overflowCents <= 0L) return d
        val updatedGoal = (d.goalCents.coerceAtLeast(0L) - overflowCents).coerceAtLeast(0L)
        return d.copy(goalCents = updatedGoal)
    }

    fun applyPreset(
        preset: DistributionPreset,
        incomeCents: Long,
        fixedCents: Long,
        history: SpendHistory,
        previous: BudgetDraft,
        profile: SuggestedBudgetProfile = SuggestedBudgetProfile()
    ): BudgetDraft {
        val presetResult = applyDistributionPreset(
            preset = preset,
            incomeCents = incomeCents,
            fixedCents = fixedCents,
            history = history,
            profile = profile
        )
        return fromAllocation(presetResult.allocation).copy(notice = previous.notice)
    }

    fun zero(d: BudgetDraft): BudgetDraft = BudgetDraft(
        goalCents = 0L,
        items = emptyMap(),
        notice = d.notice
    )

    /** Aparece se valor > 0, se tem piso, ou se está em `pinned` (aberta nesta sessão). */
    fun visibleCategories(d: BudgetDraft, layer: CategoryLayer, pinned: Set<String>): List<String> {
        val normalizedPinned = pinned.map { CategoryCatalog.normalizeCategory(it) }.toSet()
        return CategoryCatalog.displayOrder.filter { category ->
            CategoryCatalog.layerOf(category) == layer && isCategoryVisible(d, category, normalizedPinned)
        }
    }

    fun hiddenCategories(d: BudgetDraft, layer: CategoryLayer, pinned: Set<String>): List<String> {
        val normalizedPinned = pinned.map { CategoryCatalog.normalizeCategory(it) }.toSet()
        return CategoryCatalog.displayOrder.filter { category ->
            CategoryCatalog.layerOf(category) == layer && !isCategoryVisible(d, category, normalizedPinned)
        }
    }

    /** % por categoria sobre o Disponível, incluindo o restante como último segmento. */
    fun percents(availableCents: Long, d: BudgetDraft): BudgetPercents {
        val activeCategories = buildList {
            for (cat in CategoryCatalog.displayOrder) {
                val isVar = CategoryCatalog.layerOf(cat) != CategoryLayer.FIXED
                val hasValue = (d.items[cat]?.plannedCents ?: 0L) > 0L
                if (isVar || hasValue) add(cat)
            }
        }
        if (availableCents <= 0L) {
            return BudgetPercents(
                goal = 0,
                byCategory = activeCategories.associateWith { 0 },
                remaining = 0
            )
        }

        val allocated = ArrayList<Long>(activeCategories.size + 1)
        allocated.add(d.goalCents.coerceAtLeast(0L))
        for (cat in activeCategories) {
            allocated.add(d.items[cat]?.plannedCents?.coerceAtLeast(0L) ?: 0L)
        }

        val shares = percentsOfAvailable(allocated, availableCents)
        val byCategory = linkedMapOf<String, Int>()
        activeCategories.forEachIndexed { idx, cat ->
            byCategory[cat] = shares[idx + 1]
        }

        return BudgetPercents(
            goal = shares.first(),
            byCategory = byCategory,
            remaining = shares.last()
        )
    }

    fun subtitle(
        key: CategoryKey,
        plannedCents: Long,
        percent: Int,
        floorCents: Long?,
        daysInMonth: Int,
        categoryName: String? = null,
        layer: CategoryLayer? = null,
        spentCents: Long = 0L
    ): RowSubtitle {
        val safePlanned = plannedCents.coerceAtLeast(0L)
        val validFloor = floorCents?.takeIf { it > 0L }
        val isEssential = if (layer != null) {
            layer == CategoryLayer.ESSENTIAL
        } else {
            key == CategoryKey.ALIMENTACAO ||
                key == CategoryKey.TRANSPORTE ||
                key == CategoryKey.SAUDE ||
                key == CategoryKey.ACADEMIA ||
                key == CategoryKey.TRABALHO
        }
        val isFood = if (categoryName != null) {
            CategoryCatalog.normalizeCategory(categoryName) == "Alimentação"
        } else {
            key == CategoryKey.ALIMENTACAO
        }
        val isAtFloor = isEssential && validFloor != null && safePlanned == validFloor

        val baseText = when {
            key == CategoryKey.META -> "$percent% · poupança"
            isAtFloor -> "$percent% · reserva mínima"
            isFood -> {
                val safeDays = daysInMonth.coerceAtLeast(1)
                val dailyCents = (safePlanned + safeDays / 2L) / safeDays
                val formattedDaily = MoneyUtil.formatBrl(MoneyUtil.fromCents(dailyCents))
                "$percent% · ≈ $formattedDaily/dia"
            }
            else -> "$percent% do disponível"
        }

        val isBelowFloorAlert = key != CategoryKey.META && belowFloor(safePlanned, validFloor)
        val withFloorText = if (isBelowFloorAlert) {
            val formattedFloor = MoneyUtil.formatBrl(MoneyUtil.fromCents(validFloor!!))
            "$baseText · abaixo do piso de $formattedFloor"
        } else {
            baseText
        }

        val safeSpent = spentCents.coerceAtLeast(0L)
        val spentOverPlanned = key != CategoryKey.META && safePlanned > 0L && safeSpent > safePlanned
        val finalText = if (key != CategoryKey.META && safeSpent > 0L) {
            val formattedSpent = MoneyUtil.formatBrl(MoneyUtil.fromCents(safeSpent))
            "$withFloorText · gasto $formattedSpent"
        } else {
            withFloorText
        }

        return RowSubtitle(text = finalText, isAlert = isBelowFloorAlert || spentOverPlanned)
    }

    fun unbudgetedSpend(
        d: BudgetDraft,
        spentByCategory: Map<String, Long>,
        includeFixedLayerVariable: Boolean = false
    ): Map<String, Long> {
        val aggregatedSpend = mutableMapOf<String, Long>()
        for ((rawCategory, cents) in spentByCategory) {
            if (cents <= 0L) continue
            val norm = CategoryCatalog.normalizeCategory(rawCategory)
            aggregatedSpend[norm] = (aggregatedSpend[norm] ?: 0L) + cents
        }

        val categoriesToCheck = if (includeFixedLayerVariable) {
            CategoryCatalog.displayOrder
        } else {
            variableCategoriesInOrder
        }

        val result = linkedMapOf<String, Long>()
        for (cat in categoriesToCheck) {
            val planned = d.items[cat]?.plannedCents?.coerceAtLeast(0L) ?: 0L
            val spent = aggregatedSpend[cat] ?: 0L
            if (planned == 0L && spent > 0L) {
                result[cat] = spent
            }
        }
        return result
    }

    private fun isCategoryVisible(
        d: BudgetDraft,
        category: String,
        normalizedPinned: Set<String>
    ): Boolean {
        val plan = d.items[category]
        val hasPlanned = (plan?.plannedCents ?: 0L) > 0L
        val hasFloor = (plan?.floorCents ?: 0L) > 0L
        return hasPlanned || hasFloor || category in normalizedPinned
    }
}