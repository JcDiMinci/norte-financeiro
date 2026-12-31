package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.rules.DistributionPreset
import com.financasquinzenal.app.domain.rules.applyDistributionPreset
import com.financasquinzenal.app.domain.rules.compensateGoalIfOver
import com.financasquinzenal.app.domain.rules.migrateAllocationFromPercentages
import com.financasquinzenal.app.domain.rules.moveCents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BudgetMigrationTest {

    @Test
    fun `migrateAllocationFromPercentages deve converter para centavos e descartar categorias fixas`() {
        val migrado = migrateAllocationFromPercentages(
            legacyPercentages = mapOf(
                "Moradia" to 20,
                "Alimentação" to 20,
                "Transporte" to 10
            ),
            legacyGoalsPercentage = 20,
            incomeCents = 500_000L
        )

        assertEquals(100_000L, migrado.goalCents)
        assertEquals(100_000L, migrado.plannedCentsFor("Alimentação"))
        assertEquals(50_000L, migrado.plannedCentsFor("Transporte"))
        assertFalse(migrado.items.containsKey("Moradia"))

        val semReceita = migrateAllocationFromPercentages(
            legacyPercentages = mapOf("Alimentação" to 20),
            legacyGoalsPercentage = 20,
            incomeCents = 0L
        )
        assertTrue(semReceita.items.isEmpty())
        assertEquals(0L, semReceita.goalCents)
    }

    @Test
    fun `compensateGoalIfOver deve reduzir metas e preservar previousCents enquanto aviso nao for reconhecido`() {
        val plano = CategoryBudgetAllocation(
            goalCents = 36_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 45_000L),
                "Transporte" to BudgetItemPlan(plannedCents = 15_000L),
                "Saúde" to BudgetItemPlan(plannedCents = 9_000L),
                "Lazer e Assinaturas" to BudgetItemPlan(plannedCents = 18_000L),
                "Compras e Pessoal" to BudgetItemPlan(plannedCents = 20_000L),
                "Outros" to BudgetItemPlan(plannedCents = 16_000L)
            )
        )
        assertEquals(159_000L, plano.plannedTotalCents)

        val primeiraCompensacao = compensateGoalIfOver(
            allocation = plano,
            availableCents = 153_000L,
            reasonCode = "fixed_up",
            deltaCents = 6_000L
        )
        assertEquals(30_000L, primeiraCompensacao.goalCents)
        val aviso1 = primeiraCompensacao.notice!!
        assertEquals("goal_reduced", aviso1.kindCode)
        assertEquals(36_000L, aviso1.previousCents)
        assertEquals(30_000L, aviso1.newCents)
        assertEquals(6_000L, aviso1.deltaCents)
        assertEquals("fixed_up", aviso1.reasonCode)
        assertFalse(aviso1.acknowledged)

        val segundaCompensacao = compensateGoalIfOver(
            allocation = primeiraCompensacao,
            availableCents = 148_000L,
            reasonCode = "fixed_up",
            deltaCents = 5_000L
        )
        assertEquals(25_000L, segundaCompensacao.goalCents)
        val aviso2 = segundaCompensacao.notice!!
        assertEquals(36_000L, aviso2.previousCents)
        assertEquals(25_000L, aviso2.newCents)
        assertEquals(11_000L, aviso2.deltaCents)
        assertFalse(aviso2.acknowledged)

        assertEquals(
            plano,
            compensateGoalIfOver(
                allocation = plano,
                availableCents = 159_000L,
                reasonCode = "fixed_up",
                deltaCents = 0L
            )
        )

        val semMetas = plano.copy(goalCents = 0L)
        assertEquals(
            semMetas,
            compensateGoalIfOver(
                allocation = semMetas,
                availableCents = 100_000L,
                reasonCode = "fixed_up",
                deltaCents = 23_000L
            )
        )
    }

    @Test
    fun `moveCents deve transferir entre categoria e metas mantendo soma total e removendo item zerado`() {
        val plano = CategoryBudgetAllocation(
            goalCents = 30_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 45_000L),
                "Lazer e Assinaturas" to BudgetItemPlan(plannedCents = 18_000L)
            )
        )
        val totalOriginal = plano.plannedTotalCents

        val parcial = moveCents(
            allocation = plano,
            fromCategory = "Lazer e Assinaturas",
            toGoal = true,
            cents = 5_000L
        )
        assertEquals(35_000L, parcial.goalCents)
        assertEquals(13_000L, parcial.plannedCentsFor("Lazer e Assinaturas"))
        assertEquals(totalOriginal, parcial.plannedTotalCents)

        val totalItem = moveCents(
            allocation = plano,
            fromCategory = "Lazer e Assinaturas",
            toGoal = true,
            cents = 50_000L
        )
        assertEquals(48_000L, totalItem.goalCents)
        assertFalse(totalItem.items.containsKey("Lazer e Assinaturas"))
        assertEquals(totalOriginal, totalItem.plannedTotalCents)

        assertEquals(plano, moveCents(plano, "Lazer e Assinaturas", toGoal = true, cents = 0L))
        assertEquals(plano, moveCents(plano, "Lazer e Assinaturas", toGoal = true, cents = -100L))
        assertEquals(plano, moveCents(plano, "Categoria Inexistente", toGoal = true, cents = 5_000L))
    }

    @Test
    fun `applyDistributionPreset deve calcular valores exatos e pisos sem perder centavos`() {
        val income = 325_055L
        val fixed = 94_488L
        val available = 230_567L

        val essentialHeavy = applyDistributionPreset(
            preset = DistributionPreset.ESSENTIAL_HEAVY,
            incomeCents = income,
            fixedCents = fixed
        ).allocation

        val suggestedSemHistorico = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = income,
            fixedCents = fixed,
            recentExpensesByCategory = emptyMap()
        ).allocation

        assertTrue(suggestedSemHistorico != essentialHeavy)
        assertEquals(available, suggestedSemHistorico.plannedTotalCents)
        assertEquals(34_585L, essentialHeavy.goalCents)
        assertEquals(82_703L, essentialHeavy.plannedCentsFor("Alimentação"))
        assertEquals(27_568L, essentialHeavy.plannedCentsFor("Transporte"))
        assertEquals(16_541L, essentialHeavy.plannedCentsFor("Saúde"))
        assertEquals(23_057L, essentialHeavy.plannedCentsFor("Lazer e Assinaturas"))
        assertEquals(25_618L, essentialHeavy.plannedCentsFor("Compras e Pessoal"))
        assertEquals(20_495L, essentialHeavy.plannedCentsFor("Outros"))
        assertEquals(available, essentialHeavy.plannedTotalCents)

        assertEquals(55_135L, essentialHeavy.floorCentsFor("Alimentação"))
        assertEquals(16_541L, essentialHeavy.floorCentsFor("Saúde"))
        assertNull(essentialHeavy.floorCentsFor("Transporte"))
        assertNull(essentialHeavy.floorCentsFor("Lazer e Assinaturas"))
        assertNull(essentialHeavy.floorCentsFor("Compras e Pessoal"))
        assertNull(essentialHeavy.floorCentsFor("Outros"))

        val regra503020 = applyDistributionPreset(
            preset = DistributionPreset.RULE_50_30_20,
            incomeCents = income,
            fixedCents = fixed
        ).allocation

        assertEquals(65_011L, regra503020.goalCents)
        assertEquals(44_374L, regra503020.plannedCentsFor("Alimentação"))
        assertEquals(14_791L, regra503020.plannedCentsFor("Transporte"))
        assertEquals(8_875L, regra503020.plannedCentsFor("Saúde"))
        assertEquals(32_505L, regra503020.plannedCentsFor("Lazer e Assinaturas"))
        assertEquals(36_117L, regra503020.plannedCentsFor("Compras e Pessoal"))
        assertEquals(28_894L, regra503020.plannedCentsFor("Outros"))
        assertEquals(available, regra503020.plannedTotalCents)

        val vazioZero = applyDistributionPreset(
            preset = DistributionPreset.ESSENTIAL_HEAVY,
            incomeCents = fixed,
            fixedCents = fixed
        ).allocation
        assertTrue(vazioZero.isEmpty)

        val vazioNegativo = applyDistributionPreset(
            preset = DistributionPreset.RULE_50_30_20,
            incomeCents = 80_000L,
            fixedCents = fixed
        ).allocation
        assertTrue(vazioNegativo.isEmpty)
    }

    @Test
    fun `serializacao JSON v2 deve preservar dados, ignorar item zerado sem piso e ler legados`() {
        val original = CategoryBudgetAllocation(
            goalCents = 30_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 45_000L, floorCents = 30_000L),
                "Saúde" to BudgetItemPlan(plannedCents = 9_000L, floorCents = 9_000L),
                "Transporte" to BudgetItemPlan(plannedCents = 0L, floorCents = null)
            ),
            notice = BudgetNotice(
                kindCode = "goal_reduced",
                previousCents = 36_000L,
                newCents = 30_000L,
                deltaCents = 6_000L,
                reasonCode = "fixed_up",
                acknowledged = false
            )
        )

        val json = original.toJsonString()
        assertFalse(json.contains("Transporte"))

        val restaurado = CategoryBudgetAllocation.fromJsonString(json)
        assertEquals(30_000L, restaurado.goalCents)
        assertEquals(BudgetItemPlan(plannedCents = 45_000L, floorCents = 30_000L), restaurado.items["Alimentação"])
        assertEquals(BudgetItemPlan(plannedCents = 9_000L, floorCents = 9_000L), restaurado.items["Saúde"])
        assertFalse(restaurado.items.containsKey("Transporte"))
        assertEquals(original.notice, restaurado.notice)

        val legadoExplicito = CategoryBudgetAllocation.fromJsonString(
            """{"categories":{"Alimentação":20},"goalsPct":20}"""
        )
        assertTrue(legadoExplicito.isLegacy)
        assertEquals(20, legadoExplicito.legacyPercentages?.get("Alimentação"))
        assertEquals(20, legadoExplicito.legacyGoalsPercentage)

        val legadoVazio = CategoryBudgetAllocation.fromJsonString("")
        assertTrue(legadoVazio.isLegacy)
        assertEquals(CategoryBudgetAllocation.defaultCategoryPercentages(), legadoVazio.legacyPercentages)
        assertEquals(20, legadoVazio.legacyGoalsPercentage)

        val legadoChavesVazias = CategoryBudgetAllocation.fromJsonString("{}")
        assertTrue(legadoChavesVazias.isLegacy)
        assertEquals(CategoryBudgetAllocation.defaultCategoryPercentages(), legadoChavesVazias.legacyPercentages)
        assertEquals(20, legadoChavesVazias.legacyGoalsPercentage)

        val corrompido = CategoryBudgetAllocation.fromJsonString("{json-invalido")
        assertTrue(corrompido.isEmpty)
    }
}