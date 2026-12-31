package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.CustomCategory
import com.financasquinzenal.app.domain.rules.BudgetDraft
import com.financasquinzenal.app.domain.rules.BudgetEditorLogic
import com.financasquinzenal.app.domain.rules.DistributionPreset
import com.financasquinzenal.app.domain.rules.SpendHistory
import com.financasquinzenal.app.domain.rules.SuggestedBudgetProfile
import com.financasquinzenal.app.domain.rules.applyDistributionPreset
import com.financasquinzenal.app.domain.rules.describeSuggestedPresetReason
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class BudgetAuditImprovementsTest {

    @Before
    fun setUp() {
        CategoryCatalog.setCustomCategories(emptyList())
    }

    @After
    fun tearDown() {
        CategoryCatalog.setCustomCategories(emptyList())
    }

    @Test
    fun `SUGGESTED inclui categoria personalizada com historico e gasto no mes atual preservando soma exata`() {
        CategoryCatalog.setCustomCategories(
            listOf(
                CustomCategory(
                    id = "custom-pets",
                    nome = "Pets",
                    layer = CategoryLayer.ESSENTIAL,
                    iconKey = CategoryKey.OUTROS
                )
            )
        )

        val history = SpendHistory(
            byCategory = mapOf(
                "Alimentação" to 60_000L,
                "Pets" to 30_000L
            ),
            monthsWithData = 3
        )
        val resHistory = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 300_000L,
            fixedCents = 100_000L,
            history = history,
            profile = SuggestedBudgetProfile(hasActiveGoals = false)
        )
        assertEquals(200_000L, resHistory.allocation.plannedTotalCents)
        assertTrue("Pets deve receber parte proporcional do histórico", resHistory.allocation.plannedCentsFor("Pets") > 0L)

        // Apenas com gasto no mês atual (sem histórico suficiente)
        val profileCurrent = SuggestedBudgetProfile(
            hasActiveGoals = false,
            currentMonthSpendByCategory = mapOf("Pets" to 25_000L)
        )
        val emptyHistory = SpendHistory(byCategory = emptyMap(), monthsWithData = 0)
        val resCurrent = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 300_000L,
            fixedCents = 100_000L,
            history = emptyHistory,
            profile = profileCurrent
        )
        assertEquals(200_000L, resCurrent.allocation.plannedTotalCents)
        assertTrue("Pets deve receber parte proporcional ao gasto do mês atual", resCurrent.allocation.plannedCentsFor("Pets") > 0L)

        val reason = describeSuggestedPresetReason(
            incomeCents = 300_000L,
            fixedCents = 100_000L,
            history = emptyHistory,
            profile = profileCurrent
        )
        assertTrue(reason.contains("gastos deste mês"))
    }

    @Test
    fun `subtitle respeita camada real para categoria personalizada e exibe gasto com alerta quando ultrapassa teto`() {
        val essentialCustomAtFloor = BudgetEditorLogic.subtitle(
            key = CategoryKey.OUTROS,
            plannedCents = 20_000L,
            percent = 10,
            floorCents = 20_000L,
            daysInMonth = 30,
            categoryName = "Pets",
            layer = CategoryLayer.ESSENTIAL
        )
        assertEquals("10% · reserva mínima", essentialCustomAtFloor.text)
        assertFalse(essentialCustomAtFloor.isAlert)

        val flexWithFoodIcon = BudgetEditorLogic.subtitle(
            key = CategoryKey.ALIMENTACAO,
            plannedCents = 30_000L,
            percent = 15,
            floorCents = null,
            daysInMonth = 30,
            categoryName = "Cafés",
            layer = CategoryLayer.FLEXIBLE
        )
        assertFalse(flexWithFoodIcon.text.contains("/dia"))
        assertTrue(flexWithFoodIcon.text.startsWith("15% do disponível"))

        val overSpent = BudgetEditorLogic.subtitle(
            key = CategoryKey.TRANSPORTE,
            plannedCents = 20_000L,
            percent = 10,
            floorCents = null,
            daysInMonth = 30,
            categoryName = "Transporte",
            layer = CategoryLayer.ESSENTIAL,
            spentCents = 25_000L
        )
        assertTrue(overSpent.isAlert)
        assertTrue(overSpent.text.contains("gasto"))
    }

    @Test
    fun `unbudgetedSpend com includeFixedLayerVariable inclui Moradia e Educacao sem teto`() {
        val draft = BudgetDraft(
            goalCents = 10_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 40_000L)
            ),
            notice = null
        )
        val spent = mapOf(
            "Moradia" to 15_000L,
            "Educação" to 8_000L,
            "Alimentação" to 10_000L,
            "Outros" to 3_000L
        )

        val defaultRes = BudgetEditorLogic.unbudgetedSpend(draft, spent)
        assertFalse("Moradia" in defaultRes)
        assertFalse("Educação" in defaultRes)
        assertTrue("Outros" in defaultRes)

        val withFixedRes = BudgetEditorLogic.unbudgetedSpend(
            d = draft,
            spentByCategory = spent,
            includeFixedLayerVariable = true
        )
        assertEquals(15_000L, withFixedRes["Moradia"])
        assertEquals(8_000L, withFixedRes["Educação"])
        assertEquals(3_000L, withFixedRes["Outros"])
        assertFalse("Alimentação" in withFixedRes)
    }
}
