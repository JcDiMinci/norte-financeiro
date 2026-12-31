package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.BudgetStatus
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.DistributionPreset
import com.financasquinzenal.app.domain.rules.NEAR_LIMIT_PERCENT
import com.financasquinzenal.app.domain.rules.SUGGESTED_HISTORY_MONTHS
import com.financasquinzenal.app.domain.rules.SUGGESTED_MIN_MONTHS
import com.financasquinzenal.app.domain.rules.SpendHistory
import com.financasquinzenal.app.domain.rules.SuggestedBudgetProfile
import com.financasquinzenal.app.domain.rules.applyDistributionPreset
import com.financasquinzenal.app.domain.rules.availableCents
import com.financasquinzenal.app.domain.rules.belowFloor
import com.financasquinzenal.app.domain.rules.budgetStatusOf
import com.financasquinzenal.app.domain.rules.buildSpendHistory
import com.financasquinzenal.app.domain.rules.describeSuggestedPresetReason
import com.financasquinzenal.app.domain.rules.distributeCents
import com.financasquinzenal.app.domain.rules.fixedSharePercent
import com.financasquinzenal.app.domain.rules.moveCents
import com.financasquinzenal.app.domain.rules.percentsLargestRemainder
import com.financasquinzenal.app.domain.rules.remainingCents
import com.financasquinzenal.app.domain.rules.resolveSuggestedGroupWeights
import com.financasquinzenal.app.domain.rules.suggestMoveToGoalCents
import java.math.BigDecimal
import java.time.YearMonth
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetMathTest {

    @Test
    fun `percentsLargestRemainder deve somar 100 em 10000 listas aleatorias e 0 quando tudo for zero`() {
        val rng = Random(42)

        repeat(10_000) {
            val size = rng.nextInt(1, 15)
            val amounts = List(size) {
                if (rng.nextInt(4) == 0) 0L else rng.nextLong(1L, 1_000_000L)
            }
            val result = percentsLargestRemainder(amounts)

            assertEquals(size, result.size)
            assertTrue(result.all { it >= 0 })

            val expectedSum = if (amounts.sum() > 0L) 100 else 0
            assertEquals(expectedSum, result.sum())
        }
    }

    @Test
    fun `percentsLargestRemainder deve tratar lista vazia, zeros e valores negativos`() {
        assertEquals(emptyList<Int>(), percentsLargestRemainder(emptyList()))
        assertEquals(listOf(0, 0, 0), percentsLargestRemainder(listOf(0L, 0L, 0L)))
        assertEquals(listOf(0, 0), percentsLargestRemainder(listOf(-100L, -500L)))
        assertEquals(listOf(0, 50, 50), percentsLargestRemainder(listOf(-5_000L, 50_000L, 50_000L)))
    }

    @Test
    fun `percentsLargestRemainder deve repartir vetor conhecido pelo maior resto`() {
        val amounts = listOf(30_000L, 45_000L, 15_000L, 9_000L, 18_000L, 20_000L, 16_000L)
        val expected = listOf(20, 29, 10, 6, 12, 13, 10)

        assertEquals(expected, percentsLargestRemainder(amounts))
    }

    @Test
    fun `distributeCents deve repartir sem perder nem criar centavos e tratar entradas invalidas`() {
        assertEquals(
            listOf(3_334L, 3_333L, 3_333L),
            distributeCents(10_000L, listOf(1L, 1L, 1L))
        )

        val rng = Random(42)
        repeat(1_000) {
            val total = rng.nextLong(1L, 5_000_000L)
            val weights = List(rng.nextInt(1, 10)) { rng.nextLong(0L, 100L) }
            val distributed = distributeCents(total, weights)

            assertEquals(weights.size, distributed.size)
            assertTrue(distributed.all { it >= 0L })
            val expectedSum = if (weights.sum() > 0L) total else 0L
            assertEquals(expectedSum, distributed.sum())
        }

        assertEquals(listOf(0L, 0L, 0L), distributeCents(0L, listOf(1L, 2L, 3L)))
        assertEquals(listOf(0L, 0L, 0L), distributeCents(-5_000L, listOf(1L, 2L, 3L)))
        assertEquals(listOf(0L, 0L), distributeCents(10_000L, listOf(0L, 0L)))
    }

    @Test
    fun `availableCents e remainingCents devem calcular saldos positivos e negativos`() {
        assertEquals(159_000L, availableCents(incomeCents = 300_000L, fixedCents = 141_000L))
        assertEquals(-50_000L, availableCents(incomeCents = 100_000L, fixedCents = 150_000L))
        assertEquals(-7_000L, remainingCents(availableCents = 153_000L, distributedCents = 160_000L))
    }

    @Test
    fun `budgetStatusOf deve respeitar limiar de 90 por cento e estouro`() {
        assertEquals(90, NEAR_LIMIT_PERCENT)
        assertEquals(BudgetStatus.OK, budgetStatusOf(spentCents = 89L, plannedCents = 100L))
        assertEquals(BudgetStatus.NEAR_LIMIT, budgetStatusOf(spentCents = 90L, plannedCents = 100L))
        assertEquals(BudgetStatus.NEAR_LIMIT, budgetStatusOf(spentCents = 100L, plannedCents = 100L))
        assertEquals(BudgetStatus.OVER, budgetStatusOf(spentCents = 101L, plannedCents = 100L))
        assertEquals(BudgetStatus.OVER, budgetStatusOf(spentCents = 1L, plannedCents = 0L))
        assertEquals(BudgetStatus.OK, budgetStatusOf(spentCents = 0L, plannedCents = 0L))
        assertEquals(BudgetStatus.NEAR_LIMIT, budgetStatusOf(spentCents = 18_600L, plannedCents = 20_000L))
        assertEquals(BudgetStatus.OVER, budgetStatusOf(spentCents = 18_350L, plannedCents = 16_000L))
    }

    @Test
    fun `distributeCents, percentsLargestRemainder e budgetStatusOf nao devem sofrer overflow de Long`() {
        val totalAlto = 1_000_000_000_000L // R$ 10 bilhões
        val pesosAltos = listOf(500_000_000_000L, 500_000_000_000L)
        assertEquals(listOf(500_000_000_000L, 500_000_000_000L), distributeCents(totalAlto, pesosAltos))

        val halfMax = Long.MAX_VALUE / 2L
        assertEquals(listOf(50, 50), percentsLargestRemainder(listOf(halfMax, halfMax)))

        assertEquals(BudgetStatus.NEAR_LIMIT, budgetStatusOf(spentCents = halfMax, plannedCents = halfMax))
        assertEquals(BudgetStatus.OK, budgetStatusOf(spentCents = halfMax / 2L, plannedCents = halfMax))
    }

    @Test
    fun `belowFloor deve indicar apenas valores estritamente abaixo do piso`() {
        assertTrue(belowFloor(plannedCents = 100L, floorCents = 200L))
        assertFalse(belowFloor(plannedCents = 200L, floorCents = 200L))
        assertFalse(belowFloor(plannedCents = 100L, floorCents = null))
    }

    @Test
    fun `suggestMoveToGoalCents deve calcular devolucao limitada pela origem e perda das metas`() {
        val noticeWithLoss = BudgetNotice(
            kindCode = "goal_reduced",
            previousCents = 36_000L,
            newCents = 30_000L,
            deltaCents = 6_000L,
            reasonCode = "fixed_up"
        )
        val noticeWithoutLoss = BudgetNotice(
            kindCode = "goal_reduced",
            previousCents = 30_000L,
            newCents = 30_000L,
            deltaCents = 0L,
            reasonCode = "fixed_up"
        )

        assertEquals(6_000L, suggestMoveToGoalCents(noticeWithLoss, sourcePlannedCents = 28_000L))
        assertEquals(4_000L, suggestMoveToGoalCents(noticeWithLoss, sourcePlannedCents = 4_000L))
        assertEquals(0L, suggestMoveToGoalCents(noticeWithoutLoss, sourcePlannedCents = 28_000L))
        assertEquals(0L, suggestMoveToGoalCents(noticeWithLoss, sourcePlannedCents = 0L))
    }

    @Test
    fun `moveCents para metas deve manter soma total, remover item zerado e preservar piso quando sobra valor`() {
        val initial = CategoryBudgetAllocation(
            goalCents = 30_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 60_000L, floorCents = 40_000L),
                "Lazer e Assinaturas" to BudgetItemPlan(plannedCents = 28_000L, floorCents = null),
                "Outros" to BudgetItemPlan(plannedCents = 12_000L, floorCents = 5_000L)
            )
        )
        val initialSum = initial.plannedTotalCents
        assertEquals(130_000L, initialSum)

        // Sobra valor na origem -> mantem o piso e conserva a soma (metas + itens)
        val afterPartialMove = moveCents(
            allocation = initial,
            fromCategory = "Alimentação",
            toGoal = true,
            cents = 6_000L
        )
        assertEquals(initialSum, afterPartialMove.plannedTotalCents)
        assertEquals(36_000L, afterPartialMove.goalCents)
        assertEquals(54_000L, afterPartialMove.plannedCentsFor("Alimentação"))
        assertEquals(40_000L, afterPartialMove.floorCentsFor("Alimentação"))

        // Mesmo quando o saldo restante fica abaixo do piso, o piso continua registrado enquanto houver saldo
        val afterBelowFloorMove = moveCents(
            allocation = afterPartialMove,
            fromCategory = "Alimentação",
            toGoal = true,
            cents = 20_000L
        )
        assertEquals(initialSum, afterBelowFloorMove.plannedTotalCents)
        assertEquals(56_000L, afterBelowFloorMove.goalCents)
        assertEquals(34_000L, afterBelowFloorMove.plannedCentsFor("Alimentação"))
        assertEquals(40_000L, afterBelowFloorMove.floorCentsFor("Alimentação"))

        // Item some do mapa quando fica com 0 centavos (incluindo pedido maior que o saldo da origem)
        val afterZeroingItem = moveCents(
            allocation = afterBelowFloorMove,
            fromCategory = "Lazer e Assinaturas",
            toGoal = true,
            cents = 50_000L
        )
        assertEquals(initialSum, afterZeroingItem.plannedTotalCents)
        assertEquals(84_000L, afterZeroingItem.goalCents)
        assertFalse("Lazer e Assinaturas" in afterZeroingItem.items)
        assertEquals(0L, afterZeroingItem.plannedCentsFor("Lazer e Assinaturas"))
    }

    @Test
    fun `applyDistributionPreset SUGGESTED deve adaptar perfil desde o primeiro mes e diferenciar de ESSENTIAL_HEAVY`() {
        assertEquals(3, SUGGESTED_HISTORY_MONTHS)
        assertEquals(2, SUGGESTED_MIN_MONTHS)

        val essentialHeavyWeights = listOf(15L, 55L, 30L)
        assertEquals(0, fixedSharePercent(incomeCents = 0L, fixedCents = 100L))
        assertEquals(28, fixedSharePercent(incomeCents = 450_000L, fixedCents = 125_590L))

        // Todas as 6 combinações de peso devem diferir de ESSENTIAL_HEAVY (15/55/30)
        val combos = listOf(
            resolveSuggestedGroupWeights(100_000L, 10_000L, false) to listOf(20L, 45L, 35L),
            resolveSuggestedGroupWeights(100_000L, 10_000L, true) to listOf(25L, 45L, 30L),
            resolveSuggestedGroupWeights(100_000L, 40_000L, false) to listOf(15L, 50L, 35L),
            resolveSuggestedGroupWeights(100_000L, 40_000L, true) to listOf(20L, 50L, 30L),
            resolveSuggestedGroupWeights(100_000L, 60_000L, false) to listOf(10L, 60L, 30L),
            resolveSuggestedGroupWeights(100_000L, 60_000L, true) to listOf(15L, 60L, 25L)
        )
        for ((actual, expected) in combos) {
            assertEquals(expected, actual)
            assertTrue("Nenhuma combinação deve ser igual a ESSENTIAL_HEAVY", actual != essentialHeavyWeights)
        }

        val spendHistoryMap = mapOf(
            "Alimentação" to 120_000L,
            "Transporte" to 150_000L,
            "Saúde" to 10_000L,
            "Lazer e Assinaturas" to 40_000L,
            "Compras e Pessoal" to 30_000L,
            "Outros" to 50_000L
        )

        val essentialHeavy = applyDistributionPreset(
            preset = DistributionPreset.ESSENTIAL_HEAVY,
            incomeCents = 230_567L,
            fixedCents = 0L
        )

        // Cenario 1: sem historico, fixas 0% (<35%), sem metas -> 20/45/35 (diferente de ESSENTIAL_HEAVY)
        val res1 = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 230_567L,
            fixedCents = 0L,
            history = SpendHistory(emptyMap(), monthsWithData = 0),
            profile = SuggestedBudgetProfile(hasActiveGoals = false)
        )
        assertTrue(res1.allocation != essentialHeavy.allocation)
        assertEquals(230_567L, res1.allocation.plannedTotalCents)
        assertEquals(46_113L, res1.allocation.goalCents)
        assertEquals(
            (res1.allocation.plannedCentsFor("Alimentação") * 2L) / 3L,
            res1.allocation.floorCentsFor("Alimentação")
        )
        assertEquals(
            res1.allocation.plannedCentsFor("Saúde"),
            res1.allocation.floorCentsFor("Saúde")
        )
        assertNull(res1.floorTransfer)

        // Cenario 2: sem historico, fixas leves (<35%), com metas ativas -> 25/45/30
        val resGoals = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 230_567L,
            fixedCents = 0L,
            history = SpendHistory(emptyMap(), monthsWithData = 0),
            profile = SuggestedBudgetProfile(hasActiveGoals = true)
        )
        assertEquals(230_567L, resGoals.allocation.plannedTotalCents)
        assertTrue(resGoals.allocation.goalCents > res1.allocation.goalCents)
        assertTrue(resGoals.allocation.goalCents > essentialHeavy.allocation.goalCents)

        // Cenario 3: sem historico anterior, com gastos no mes atual -> mistura 25/75 reforcando Alimentacao
        val currentMonthOnly = SuggestedBudgetProfile(
            hasActiveGoals = true,
            currentMonthSpendByCategory = mapOf("Alimentação" to 30_000L)
        )
        val resCurrent = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 450_000L,
            fixedCents = 125_590L,
            history = SpendHistory(emptyMap(), monthsWithData = 0),
            profile = currentMonthOnly
        )
        val resNoCurrent = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 450_000L,
            fixedCents = 125_590L,
            history = SpendHistory(emptyMap(), monthsWithData = 0),
            profile = SuggestedBudgetProfile(hasActiveGoals = true)
        )
        assertEquals(324_410L, resCurrent.allocation.plannedTotalCents)
        assertEquals(resNoCurrent.allocation.goalCents, resCurrent.allocation.goalCents)
        assertTrue(
            "Gasto atual em Alimentação deve reforçar o teto de Alimentação",
            resCurrent.allocation.plannedCentsFor("Alimentação") >
                resNoCurrent.allocation.plannedCentsFor("Alimentação")
        )
        assertTrue(resCurrent.allocation.plannedCentsFor("Saúde") > 0L)

        // Cenario 4: 3 meses com historico -> mistura 50/50 sobre os pesos adaptados do perfil
        val resHistory = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 230_567L,
            fixedCents = 0L,
            history = SpendHistory(spendHistoryMap, monthsWithData = 3)
        )
        assertEquals(230_567L, resHistory.allocation.plannedTotalCents)
        assertEquals(46_113L, resHistory.allocation.goalCents)
        assertTrue(
            resHistory.allocation.plannedCentsFor("Transporte") >
                res1.allocation.plannedCentsFor("Transporte")
        )
        assertNull(resHistory.floorTransfer)

        // Cenario 5: apenas 1 mes com dados -> ignora historico anterior e cai no perfil atual
        val resOneMonth = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 230_567L,
            fixedCents = 0L,
            history = SpendHistory(spendHistoryMap, monthsWithData = 1)
        )
        assertEquals(res1.allocation, resOneMonth.allocation)

        // Cenario 6: 2 meses com Saude = 0 -> Saude ainda recebe parte da base equilibrada
        val resZeroHealth = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 230_567L,
            fixedCents = 0L,
            history = SpendHistory(spendHistoryMap + ("Saúde" to 0L), monthsWithData = 2)
        )
        assertEquals(230_567L, resZeroHealth.allocation.plannedTotalCents)
        assertTrue(resZeroHealth.allocation.plannedCentsFor("Saúde") > 0L)

        // Mensagens de feedback dos 3 modos
        assertEquals(
            "Baseado nos últimos 3 meses, contas fixas (28%) e metas ativas.",
            describeSuggestedPresetReason(
                incomeCents = 450_000L,
                fixedCents = 125_590L,
                history = SpendHistory(spendHistoryMap, monthsWithData = 3),
                profile = currentMonthOnly
            )
        )
        assertEquals(
            "Adaptado às suas contas fixas (28%), metas ativas e gastos deste mês.",
            describeSuggestedPresetReason(
                incomeCents = 450_000L,
                fixedCents = 125_590L,
                history = SpendHistory(emptyMap(), monthsWithData = 0),
                profile = currentMonthOnly
            )
        )
        assertEquals(
            "Adaptado às suas contas fixas (28%).",
            describeSuggestedPresetReason(
                incomeCents = 450_000L,
                fixedCents = 125_590L,
                history = SpendHistory(emptyMap(), monthsWithData = 0),
                profile = SuggestedBudgetProfile(hasActiveGoals = false)
            )
        )
    }

    @Test
    fun `applyDistributionPreset SUGGESTED deve somar exatamente o Disponivel em 1000 casos aleatorios`() {
        val rng = Random(42)
        val categories = listOf(
            "Alimentação",
            "Transporte",
            "Saúde",
            "Lazer e Assinaturas",
            "Compras e Pessoal",
            "Outros"
        )

        repeat(1_000) {
            val income = rng.nextLong(10_000L, 2_000_000L)
            val fixed = rng.nextLong(0L, income)
            val available = availableCents(income, fixed)
            val months = rng.nextInt(0, 5)
            val byCategory = categories.associateWith {
                if (rng.nextInt(3) == 0) 0L else rng.nextLong(1L, 500_000L)
            }
            val currentByCategory = categories.associateWith {
                if (rng.nextInt(2) == 0) 0L else rng.nextLong(1L, 100_000L)
            }
            val hasGoals = rng.nextBoolean()

            val result = applyDistributionPreset(
                preset = DistributionPreset.SUGGESTED,
                incomeCents = income,
                fixedCents = fixed,
                history = SpendHistory(byCategory, months),
                profile = SuggestedBudgetProfile(
                    hasActiveGoals = hasGoals,
                    currentMonthSpendByCategory = currentByCategory
                )
            )

            assertEquals(available, result.allocation.plannedTotalCents)
            assertNull(result.floorTransfer)
        }
    }

    @Test
    fun `applyDistributionPreset deve ignorar minimumFloorsCents e chamada legada deve compilar`() {
        val highFloors = mapOf(
            "Alimentação" to 190_000L,
            "Saúde" to 180_000L
        )
        val history = SpendHistory(
            byCategory = mapOf(
                "Alimentação" to 80_000L,
                "Transporte" to 40_000L,
                "Saúde" to 20_000L,
                "Lazer e Assinaturas" to 30_000L,
                "Compras e Pessoal" to 25_000L,
                "Outros" to 15_000L
            ),
            monthsWithData = 3
        )

        for (preset in DistributionPreset.entries) {
            val withFloors = applyDistributionPreset(
                preset = preset,
                incomeCents = 230_567L,
                fixedCents = 0L,
                recentExpensesByCategory = mapOf("Transporte" to 999_999L),
                minimumFloorsCents = highFloors,
                history = history
            )
            val withoutFloors = applyDistributionPreset(
                preset = preset,
                incomeCents = 230_567L,
                fixedCents = 0L,
                history = history
            )

            assertEquals(withoutFloors.allocation, withFloors.allocation)
            assertNull(withFloors.floorTransfer)
        }

        // Chamada antiga de 5 argumentos sem history e sem profile
        val legacyCallResult = applyDistributionPreset(
            DistributionPreset.SUGGESTED,
            230_567L,
            0L,
            mapOf("Transporte" to 500_000L),
            highFloors
        )
        val expectedSuggested = applyDistributionPreset(
            preset = DistributionPreset.SUGGESTED,
            incomeCents = 230_567L,
            fixedCents = 0L
        )
        assertEquals(expectedSuggested.allocation, legacyCallResult.allocation)
        assertNull(legacyCallResult.floorTransfer)
    }

    @Test
    fun `buildSpendHistory deve filtrar janela de 3 meses anteriores, tipo, camada fixa e normalizar categorias`() {
        val referenceMonth = YearMonth.of(2026, 12)
        val transactions = listOf(
            // Entram na janela (2026-09 a 2026-11)
            tx(id = "1", date = "2026-09-01", category = "Supermercado", amount = "120.50", status = PaymentStatus.PENDING),
            tx(id = "2", date = "2026-09-15", category = "Alimentação", amount = "79.50"),
            tx(id = "3", date = "2026-09-20", category = "Transporte", amount = "50.00"),
            tx(id = "4", date = "2026-09-25", category = "Saúde", amount = "30.00"),
            tx(id = "5", date = "2026-09-28", category = "Lazer e Assinaturas", amount = "40.00"),
            tx(id = "6", date = "2026-11-30", category = "Compras e Pessoal", amount = "90.00"),
            tx(id = "7", date = "2026-11-10T18:45:00", category = "Outros", amount = "25.00"),

            // Fora da janela (mes corrente, futuro, quarto mes para tras)
            tx(id = "8", date = "2026-12-05", category = "Alimentação", amount = "500.00"),
            tx(id = "9", date = "2027-01-10", category = "Transporte", amount = "400.00"),
            tx(id = "10", date = "2026-08-31", category = "Saúde", amount = "300.00"),

            // Ignorados por tipo, camada fixa, valor <= 0 ou data invalida
            tx(id = "11", date = "2026-10-05", category = "Receita", amount = "3000.00", type = TransactionType.INCOME),
            tx(id = "12", date = "2026-10-10", category = "Moradia", amount = "900.00"),
            tx(id = "13", date = "2026-10-12", category = "Educação", amount = "450.00"),
            tx(id = "14", date = "2026-10-15", category = "Transporte", amount = "0.00"),
            tx(id = "15", date = "data-invalida", category = "Outros", amount = "100.00")
        )

        val history = buildSpendHistory(transactions, referenceMonth)

        // Apenas setembro e novembro tem despesas variaveis validas (outubro so teve receita e fixas)
        assertEquals(2, history.monthsWithData)
        assertEquals(6, history.byCategory.size)
        assertEquals(20_000L, history.byCategory["Alimentação"])
        assertEquals(5_000L, history.byCategory["Transporte"])
        assertEquals(3_000L, history.byCategory["Saúde"])
        assertEquals(4_000L, history.byCategory["Lazer e Assinaturas"])
        assertEquals(9_000L, history.byCategory["Compras e Pessoal"])
        assertEquals(2_500L, history.byCategory["Outros"])
    }

    private fun tx(
        id: String,
        date: String,
        category: String,
        amount: String,
        type: TransactionType = TransactionType.EXPENSE,
        status: PaymentStatus = PaymentStatus.PAID_OR_RECEIVED
    ): TransactionItem = TransactionItem(
        id = id,
        tipo = type,
        nome = "Item $id",
        valor = BigDecimal(amount),
        categoria = category,
        dataIso = date,
        formaPagamento = "Pix",
        status = status
    )
}