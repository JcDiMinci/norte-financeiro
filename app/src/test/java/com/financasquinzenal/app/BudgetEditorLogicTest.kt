package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.rules.BudgetDraft
import com.financasquinzenal.app.domain.rules.BudgetEditorLogic
import com.financasquinzenal.app.domain.rules.DistributionPreset
import com.financasquinzenal.app.domain.rules.SpendHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetEditorLogicTest {

    @Test
    fun `1 mockup deve ter restante zero e percentuais exatos somando 100`() {
        val draft = BudgetDraft(
            goalCents = 30_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 45_000L, floorCents = 30_000L),
                "Transporte" to BudgetItemPlan(plannedCents = 15_000L),
                "Saúde" to BudgetItemPlan(plannedCents = 9_000L, floorCents = 9_000L),
                "Lazer e Assinaturas" to BudgetItemPlan(plannedCents = 18_000L),
                "Compras e Pessoal" to BudgetItemPlan(plannedCents = 20_000L),
                "Outros" to BudgetItemPlan(plannedCents = 16_000L)
            ),
            notice = null
        )

        val available = 153_000L
        assertEquals(153_000L, BudgetEditorLogic.distributed(draft))
        assertEquals(0L, BudgetEditorLogic.remaining(available, draft))

        val pcts = BudgetEditorLogic.percents(available, draft)
        assertEquals(20, pcts.goal)
        assertEquals(29, pcts.byCategory["Alimentação"])
        assertEquals(10, pcts.byCategory["Transporte"])
        assertEquals(6, pcts.byCategory["Saúde"])
        assertEquals(12, pcts.byCategory["Lazer e Assinaturas"])
        assertEquals(13, pcts.byCategory["Compras e Pessoal"])
        assertEquals(10, pcts.byCategory["Outros"])
        assertEquals(0, pcts.remaining)

        val totalPercent = pcts.goal + pcts.byCategory.values.sum() + pcts.remaining
        assertEquals(100, totalPercent)
    }

    @Test
    fun `2 canSave deve validar renda positiva, disponivel positivo e restante nao negativo`() {
        val draft = BudgetDraft(
            goalCents = 30_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 70_000L)
            ),
            notice = null
        ) // distributed = 100_000L

        assertTrue(BudgetEditorLogic.canSave(incomeCents = 200_000L, availableCents = 100_000L, d = draft))
        assertTrue(BudgetEditorLogic.canSave(incomeCents = 200_000L, availableCents = 100_001L, d = draft))
        assertFalse(BudgetEditorLogic.canSave(incomeCents = 200_000L, availableCents = 99_999L, d = draft))
        assertFalse(BudgetEditorLogic.canSave(incomeCents = 0L, availableCents = 100_000L, d = draft))

        val emptyDraft = BudgetDraft(goalCents = 0L, items = emptyMap(), notice = null)
        assertFalse(BudgetEditorLogic.canSave(incomeCents = 100_000L, availableCents = 0L, d = emptyDraft))
        assertFalse(BudgetEditorLogic.canSave(incomeCents = 100_000L, availableCents = -10_000L, d = emptyDraft))
    }

    @Test
    fun `3 setPlanned deve interceptar cruzamento de piso sem alterar draft e forcePlanned deve aplicar`() {
        val initial = BudgetDraft(
            goalCents = 20_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 30_000L, floorCents = 30_000L)
            ),
            notice = null
        )

        // Cruzar de 30_000 para 29_000 -> dispara floorCross e mantem draft intacto
        val blocked = BudgetEditorLogic.setPlanned(initial, "Alimentação", 29_000L)
        assertEquals(initial, blocked.draft)
        val cross = blocked.floorCross
        assertNotNull(cross)
        assertEquals("Alimentação", cross?.category)
        assertEquals(30_000L, cross?.oldCents)
        assertEquals(29_000L, cross?.targetCents)
        assertEquals(30_000L, cross?.floorCents)

        // forcePlanned aplica o novo valor e preserva o piso registrado
        val forced = BudgetEditorLogic.forcePlanned(initial, "Alimentação", 29_000L)
        assertEquals(29_000L, forced.items["Alimentação"]?.plannedCents)
        assertEquals(30_000L, forced.items["Alimentação"]?.floorCents)

        // Ja abaixo do piso (29_000 < 30_000), descer mais nao dispara novamente
        val furtherDown = BudgetEditorLogic.setPlanned(forced, "Alimentação", 25_000L)
        assertNull(furtherDown.floorCross)
        assertEquals(25_000L, furtherDown.draft.items["Alimentação"]?.plannedCents)
        assertEquals(30_000L, furtherDown.draft.items["Alimentação"]?.floorCents)
    }

    @Test
    fun `4 zero deve zerar metas, limpar itens e pisos, mas manter o aviso`() {
        val notice = BudgetNotice(
            kindCode = "goal_reduced",
            previousCents = 40_000L,
            newCents = 30_000L,
            deltaCents = 10_000L,
            reasonCode = "fixed_up",
            acknowledged = false
        )
        val draft = BudgetDraft(
            goalCents = 30_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 45_000L, floorCents = 30_000L),
                "Saúde" to BudgetItemPlan(plannedCents = 9_000L, floorCents = 9_000L)
            ),
            notice = notice
        )

        val cleared = BudgetEditorLogic.zero(draft)
        assertEquals(0L, cleared.goalCents)
        assertTrue(cleared.items.isEmpty())
        assertEquals(notice, cleared.notice)
    }

    @Test
    fun `5 visibleCategories e hiddenCategories devem respeitar valor, piso, pinned e displayOrder`() {
        val draft = BudgetDraft(
            goalCents = 10_000L,
            items = mapOf(
                "Saúde" to BudgetItemPlan(plannedCents = 0L, floorCents = 8_000L),
                "Outros" to BudgetItemPlan(plannedCents = 5_000L, floorCents = null)
            ),
            notice = null
        )

        // Essenciais: Alimentacao (pinned -> aparece), Transporte (0 e fora -> some), Saude (com piso -> aparece)
        val visibleEssential = BudgetEditorLogic.visibleCategories(
            d = draft,
            layer = CategoryLayer.ESSENTIAL,
            pinned = setOf("Alimentação")
        )
        assertEquals(listOf("Alimentação", "Saúde"), visibleEssential)

        val hiddenEssential = BudgetEditorLogic.hiddenCategories(
            d = draft,
            layer = CategoryLayer.ESSENTIAL,
            pinned = setOf("Alimentação")
        )
        assertEquals(listOf("Transporte", "Academia", "Trabalho"), hiddenEssential)

        // Flexiveis: Lazer (pinned -> aparece), Compras (0 e fora -> some), Outros (valor > 0 -> aparece)
        val visibleFlexible = BudgetEditorLogic.visibleCategories(
            d = draft,
            layer = CategoryLayer.FLEXIBLE,
            pinned = setOf("Lazer e Assinaturas")
        )
        assertEquals(listOf("Lazer e Assinaturas", "Outros"), visibleFlexible)
        assertEquals(
            CategoryCatalog.displayOrder.filter { it in visibleFlexible },
            visibleFlexible
        )
    }

    @Test
    fun `6 subtitle deve formatar alimentacao diaria, piso, alerta e metas sem mencionar fixas`() {
        val foodNormal = BudgetEditorLogic.subtitle(
            key = CategoryKey.ALIMENTACAO,
            plannedCents = 45_000L,
            percent = 29,
            floorCents = 30_000L,
            daysInMonth = 31
        )
        assertTrue(foodNormal.text.contains("29%"))
        assertTrue(foodNormal.text.contains("14,52"))
        assertFalse(foodNormal.isAlert)
        assertFalse(foodNormal.text.contains("fixas R$"))

        val healthAtFloor = BudgetEditorLogic.subtitle(
            key = CategoryKey.SAUDE,
            plannedCents = 9_000L,
            percent = 6,
            floorCents = 9_000L,
            daysInMonth = 31
        )
        assertEquals("6% · reserva mínima", healthAtFloor.text)
        assertFalse(healthAtFloor.isAlert)

        val foodBelowFloor = BudgetEditorLogic.subtitle(
            key = CategoryKey.ALIMENTACAO,
            plannedCents = 25_000L,
            percent = 16,
            floorCents = 30_000L,
            daysInMonth = 31
        )
        assertTrue(foodBelowFloor.isAlert)
        assertTrue(foodBelowFloor.text.contains("abaixo do piso"))
        assertFalse(foodBelowFloor.text.contains("fixas R$"))

        val goalSub = BudgetEditorLogic.subtitle(
            key = CategoryKey.META,
            plannedCents = 30_000L,
            percent = 20,
            floorCents = null,
            daysInMonth = 31
        )
        assertEquals("20% · poupança", goalSub.text)
        assertFalse(goalSub.isAlert)

        val transportSub = BudgetEditorLogic.subtitle(
            key = CategoryKey.TRANSPORTE,
            plannedCents = 15_000L,
            percent = 10,
            floorCents = null,
            daysInMonth = 31
        )
        assertEquals("10% do disponível", transportSub.text)
        assertFalse(transportSub.isAlert)
    }

    @Test
    fun `7 toAllocation deve descartar zero sem piso e roundtrip deve preservar rascunho sem zeros`() {
        val notice = BudgetNotice(
            kindCode = "goal_reduced",
            previousCents = 35_000L,
            newCents = 30_000L,
            deltaCents = 5_000L,
            reasonCode = "income_down"
        )
        val draftWithZero = BudgetDraft(
            goalCents = 30_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 45_000L, floorCents = 30_000L),
                "Transporte" to BudgetItemPlan(plannedCents = 0L, floorCents = null),
                "Saúde" to BudgetItemPlan(plannedCents = 0L, floorCents = 8_000L)
            ),
            notice = notice
        )

        val allocation = BudgetEditorLogic.toAllocation(draftWithZero)
        assertFalse("Transporte" in allocation.items)
        assertTrue("Alimentação" in allocation.items)
        assertTrue("Saúde" in allocation.items)

        val draftWithoutZeros = BudgetDraft(
            goalCents = 30_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 45_000L, floorCents = 30_000L),
                "Transporte" to BudgetItemPlan(plannedCents = 15_000L),
                "Saúde" to BudgetItemPlan(plannedCents = 9_000L, floorCents = 9_000L),
                "Lazer e Assinaturas" to BudgetItemPlan(plannedCents = 18_000L),
                "Compras e Pessoal" to BudgetItemPlan(plannedCents = 20_000L),
                "Outros" to BudgetItemPlan(plannedCents = 16_000L)
            ),
            notice = notice
        )

        val roundTrip = BudgetEditorLogic.fromAllocation(BudgetEditorLogic.toAllocation(draftWithoutZeros))
        assertEquals(draftWithoutZeros, roundTrip)
    }

    @Test
    fun `8 applyPreset ESSENTIAL_HEAVY deve somar o disponivel exato e manter o notice anterior`() {
        val existingNotice = BudgetNotice(
            kindCode = "goal_reduced",
            previousCents = 50_000L,
            newCents = 35_000L,
            deltaCents = 15_000L,
            reasonCode = "fixed_up",
            acknowledged = false
        )
        val previous = BudgetDraft(
            goalCents = 10_000L,
            items = emptyMap(),
            notice = existingNotice
        )

        val updated = BudgetEditorLogic.applyPreset(
            preset = DistributionPreset.ESSENTIAL_HEAVY,
            incomeCents = 325_055L,
            fixedCents = 94_488L,
            history = SpendHistory(emptyMap(), monthsWithData = 0),
            previous = previous
        )

        assertEquals(230_567L, BudgetEditorLogic.distributed(updated))
        assertEquals(0L, BudgetEditorLogic.remaining(230_567L, updated))
        assertEquals(existingNotice, updated.notice)
    }

    @Test
    fun `9 unbudgetedSpend deve listar apenas categorias variaveis zeradas com gasto e ignorar fixas`() {
        val draft = BudgetDraft(
            goalCents = 20_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 40_000L),
                "Compras e Pessoal" to BudgetItemPlan(plannedCents = 0L)
            ),
            notice = null
        )

        val spent = mapOf(
            "Moradia" to 90_000L,
            "Educação" to 45_000L,
            "Alimentação" to 12_000L,
            "Compras e Pessoal" to 4_000L,
            "Outros" to 1_500L,
            "Transporte" to 0L
        )

        val unbudgeted = BudgetEditorLogic.unbudgetedSpend(draft, spent)
        assertEquals(
            mapOf(
                "Compras e Pessoal" to 4_000L,
                "Outros" to 1_500L
            ),
            unbudgeted
        )
        assertEquals(listOf("Compras e Pessoal", "Outros"), unbudgeted.keys.toList())
        assertFalse("Moradia" in unbudgeted)
        assertFalse("Educação" in unbudgeted)
        assertFalse("Alimentação" in unbudgeted)
    }

    @Test
    fun `10 reduceGoalsBy deve descontar excesso das metas com piso zero`() {
        val draft30k = BudgetDraft(goalCents = 30_000L, items = emptyMap(), notice = null)
        assertEquals(18_000L, BudgetEditorLogic.reduceGoalsBy(draft30k, 12_000L).goalCents)

        val draft5k = BudgetDraft(goalCents = 5_000L, items = emptyMap(), notice = null)
        assertEquals(0L, BudgetEditorLogic.reduceGoalsBy(draft5k, 12_000L).goalCents)
    }
}