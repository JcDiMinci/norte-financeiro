package com.financasquinzenal.app.domain.model

import com.financasquinzenal.app.domain.rules.budgetStatusOf
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.math.BigInteger
import org.json.JSONObject

data class BudgetItemPlan(
    val plannedCents: Long,
    val floorCents: Long? = null
)

data class BudgetNotice(
    val kindCode: String,
    val previousCents: Long,
    val newCents: Long,
    val deltaCents: Long,
    val reasonCode: String,
    val acknowledged: Boolean = false
)

data class CategoryBudgetAllocation(
    val goalCents: Long = 0L,
    val items: Map<String, BudgetItemPlan> = emptyMap(),
    val notice: BudgetNotice? = null,
    val legacyPercentages: Map<String, Int>? = null,
    val legacyGoalsPercentage: Int = 0
) {
    val isLegacy: Boolean
        get() = legacyPercentages != null

    val isEmpty: Boolean
        get() = !isLegacy && goalCents <= 0L && items.values.none { it.plannedCents > 0L }

    val plannedTotalCents: Long
        get() = goalCents.coerceAtLeast(0L) + items.values.sumOf { it.plannedCents.coerceAtLeast(0L) }

    fun plannedCentsFor(category: String): Long {
        val norm = CategoryCatalog.normalizeCategory(category)
        return items[norm]?.plannedCents?.coerceAtLeast(0L) ?: 0L
    }

    fun floorCentsFor(category: String): Long? {
        val norm = CategoryCatalog.normalizeCategory(category)
        return items[norm]?.floorCents?.takeIf { it > 0L }
    }

    fun toJsonString(): String {
        val obj = JSONObject()
        obj.put("v", 2)
        obj.put("goalCents", goalCents.coerceAtLeast(0L))

        val itemsObj = JSONObject()
        val written = LinkedHashSet<String>()
        CategoryCatalog.displayOrder.forEach { cat ->
            val plan = items[cat]
            if (plan != null && (plan.plannedCents > 0L || (plan.floorCents ?: 0L) > 0L)) {
                val itemJson = JSONObject()
                itemJson.put("cents", plan.plannedCents.coerceAtLeast(0L))
                plan.floorCents?.takeIf { it > 0L }?.let { floor ->
                    itemJson.put("floorCents", floor)
                }
                itemsObj.put(cat, itemJson)
                written.add(cat)
            }
        }
        items.forEach { (cat, plan) ->
            if (cat !in written && (plan.plannedCents > 0L || (plan.floorCents ?: 0L) > 0L)) {
                val itemJson = JSONObject()
                itemJson.put("cents", plan.plannedCents.coerceAtLeast(0L))
                plan.floorCents?.takeIf { it > 0L }?.let { floor ->
                    itemJson.put("floorCents", floor)
                }
                itemsObj.put(cat, itemJson)
            }
        }
        obj.put("items", itemsObj)

        notice?.let { n ->
            val noticeObj = JSONObject()
            noticeObj.put("kind", n.kindCode)
            noticeObj.put("previousCents", n.previousCents.coerceAtLeast(0L))
            noticeObj.put("newCents", n.newCents.coerceAtLeast(0L))
            noticeObj.put("deltaCents", n.deltaCents.coerceAtLeast(0L))
            noticeObj.put("reason", n.reasonCode)
            noticeObj.put("acknowledged", n.acknowledged)
            obj.put("notice", noticeObj)
        }

        return obj.toString()
    }

    companion object {
        fun defaultCategoryPercentages(): Map<String, Int> = mapOf(
            "Moradia" to 15,
            "Alimentação" to 21,
            "Transporte" to 5,
            "Saúde" to 3,
            "Educação" to 25,
            "Lazer e Assinaturas" to 5,
            "Compras e Pessoal" to 5,
            "Outros" to 1
        )

        fun fromJsonStringOrNull(raw: String?): CategoryBudgetAllocation? {
            if (raw.isNullOrBlank()) {
                return CategoryBudgetAllocation(
                    legacyPercentages = defaultCategoryPercentages(),
                    legacyGoalsPercentage = 20
                )
            }
            return runCatching {
                val obj = JSONObject(raw)
                val version = obj.optInt("v", 1)
                if (version >= 2) {
                    val goalCents = obj.optLong("goalCents", 0L).coerceAtLeast(0L)
                    val itemsObj = obj.optJSONObject("items") ?: JSONObject()
                    val parsedItems = linkedMapOf<String, BudgetItemPlan>()

                    val keys = itemsObj.keys()
                    while (keys.hasNext()) {
                        val rawKey = keys.next()
                        val norm = CategoryCatalog.normalizeCategory(rawKey)
                        val entry = itemsObj.optJSONObject(rawKey)
                        if (entry != null) {
                            val cents = entry.optLong("cents", 0L).coerceAtLeast(0L)
                            val floor = if (entry.has("floorCents")) {
                                entry.optLong("floorCents", 0L).takeIf { it > 0L }
                            } else null
                            if (cents > 0L || floor != null) {
                                val existing = parsedItems[norm]
                                val mergedFloor = when {
                                    floor != null && existing?.floorCents != null -> existing.floorCents + floor
                                    else -> floor ?: existing?.floorCents
                                }
                                parsedItems[norm] = BudgetItemPlan(
                                    plannedCents = (existing?.plannedCents ?: 0L) + cents,
                                    floorCents = mergedFloor
                                )
                            }
                        } else {
                            val cents = itemsObj.optLong(rawKey, 0L).coerceAtLeast(0L)
                            if (cents > 0L) {
                                val existing = parsedItems[norm]
                                parsedItems[norm] = BudgetItemPlan(
                                    plannedCents = (existing?.plannedCents ?: 0L) + cents,
                                    floorCents = existing?.floorCents
                                )
                            }
                        }
                    }

                    val noticeObj = obj.optJSONObject("notice")
                    val notice = if (noticeObj != null) {
                        BudgetNotice(
                            kindCode = noticeObj.optString("kind", "goal_reduced"),
                            previousCents = noticeObj.optLong("previousCents", 0L).coerceAtLeast(0L),
                            newCents = noticeObj.optLong("newCents", 0L).coerceAtLeast(0L),
                            deltaCents = noticeObj.optLong("deltaCents", 0L).coerceAtLeast(0L),
                            reasonCode = noticeObj.optString("reason", "fixed_up"),
                            acknowledged = noticeObj.optBoolean("acknowledged", false)
                        )
                    } else null

                    CategoryBudgetAllocation(
                        goalCents = goalCents,
                        items = parsedItems,
                        notice = notice
                    )
                } else {
                    if (obj.length() > 0 && !obj.has("categories") && !obj.has("goalsPct")) {
                        return null
                    }
                    val catsObj = obj.optJSONObject("categories") ?: JSONObject()
                    val defaults = defaultCategoryPercentages()
                    val hasExplicitKeys = catsObj.length() > 0
                    val map = if (!hasExplicitKeys) {
                        defaults.toMutableMap()
                    } else {
                        linkedMapOf<String, Int>().apply {
                            CategoryCatalog.expenseCategories.forEach { cat ->
                                put(cat, 0)
                            }
                            val keys = catsObj.keys()
                            while (keys.hasNext()) {
                                val rawKey = keys.next()
                                val v = catsObj.optInt(rawKey, 0).coerceIn(0, 100)
                                if (v > 0) {
                                    if (rawKey.equals("Compras & Lazer", ignoreCase = true)) {
                                        val metade = v / 2
                                        put("Compras e Pessoal", (get("Compras e Pessoal") ?: 0) + metade)
                                        put("Lazer e Assinaturas", (get("Lazer e Assinaturas") ?: 0) + (v - metade))
                                    } else {
                                        val norm = CategoryCatalog.normalizeCategory(rawKey)
                                        put(norm, (get(norm) ?: 0) + v)
                                    }
                                }
                            }
                            CategoryCatalog.expenseCategories.forEach { cat ->
                                put(cat, (get(cat) ?: 0).coerceIn(0, 100))
                            }
                        }
                    }
                    val goalsPct = obj.optInt("goalsPct", 20).coerceIn(0, 100)
                    CategoryBudgetAllocation(
                        legacyPercentages = map,
                        legacyGoalsPercentage = goalsPct
                    )
                }
            }.getOrNull()
        }

        fun fromJsonString(raw: String?): CategoryBudgetAllocation =
            fromJsonStringOrNull(raw) ?: CategoryBudgetAllocation()
    }
}

enum class BudgetStatus(val code: String) {
    OK("ok"),
    NEAR_LIMIT("near_limit"),
    OVER("over");

    companion object {
        fun fromCode(code: String?): BudgetStatus =
            entries.firstOrNull { it.code == code } ?: OK
    }
}

enum class BudgetStatusLevel {
    NORMAL,
    WARNING,
    EXCEEDED,
    GOAL_ACHIEVED
}

data class CategoryBudgetProgress(
    val label: String,
    val isGoal: Boolean,
    val percentageAllocated: Int,
    val plannedAmount: BigDecimal,
    val spentOrSavedAmount: BigDecimal,
    val layer: CategoryLayer = if (isGoal) CategoryLayer.FLEXIBLE else CategoryCatalog.layerOf(label),
    val categoryKey: CategoryKey = if (isGoal) CategoryKey.META else CategoryCatalog.categoryKeyOf(
        label,
        comoContaFixa = layer == CategoryLayer.FIXED
    ),
    val billsCount: Int = 0,
    val billsPaidCount: Int = 0
) {
    private val plannedCents: Long
        get() = MoneyUtil.toCents(plannedAmount).coerceAtLeast(0L)

    private val spentCents: Long
        get() = MoneyUtil.toCents(spentOrSavedAmount).coerceAtLeast(0L)

    val ratio: Float
        get() = when {
            plannedCents > 0L -> (spentCents.toDouble() / plannedCents.toDouble()).toFloat().coerceIn(0f, 1f)
            !isGoal && spentCents > 0L -> 1f
            else -> 0f
        }

    val usagePercentInt: Int
        get() = when {
            plannedCents > 0L -> {
                val raw = BigInteger.valueOf(spentCents)
                    .multiply(BigInteger.valueOf(100L))
                    .divide(BigInteger.valueOf(plannedCents))
                    .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
                    .toInt()
                if (spentCents > plannedCents) raw.coerceAtLeast(101) else raw
            }
            !isGoal && spentCents > 0L -> 100
            else -> 0
        }

    val remainingAmount: BigDecimal
        get() = (plannedAmount - spentOrSavedAmount).max(MoneyUtil.ZERO)

    val exceededAmount: BigDecimal
        get() = (spentOrSavedAmount - plannedAmount).max(MoneyUtil.ZERO)

    val exactStatus: BudgetStatus
        get() = budgetStatusOf(spentCents = spentCents, plannedCents = plannedCents)

    val statusLevel: BudgetStatusLevel
        get() = if (isGoal) {
            if (plannedCents > 0L && spentCents >= plannedCents) {
                BudgetStatusLevel.GOAL_ACHIEVED
            } else {
                BudgetStatusLevel.NORMAL
            }
        } else {
            when (exactStatus) {
                BudgetStatus.OVER -> BudgetStatusLevel.EXCEEDED
                BudgetStatus.NEAR_LIMIT -> BudgetStatusLevel.WARNING
                BudgetStatus.OK -> BudgetStatusLevel.NORMAL
            }
        }
}

data class DistribuicaoMes(
    val contasFixas: BigDecimal,
    val orcamentoVariavel: BigDecimal,
    val colchaoPosFerias: BigDecimal,
    val aportePrincipal: BigDecimal,
    val sugestaoDia01: BigDecimal,
    val sugestaoDia15: BigDecimal
)
