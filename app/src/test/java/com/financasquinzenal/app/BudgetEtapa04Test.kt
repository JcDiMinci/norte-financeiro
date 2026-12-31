package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.BudgetDraft
import com.financasquinzenal.app.domain.rules.BudgetEditorLogic
import com.financasquinzenal.app.domain.rules.buildSpendHistory
import com.financasquinzenal.app.domain.rules.calcularDistribuicaoMensal
import com.financasquinzenal.app.domain.rules.calcularOrcamentoMensal
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.domain.rules.moveCents
import com.financasquinzenal.app.domain.rules.percentsOfAvailable
import com.financasquinzenal.app.ui.home.HomeUiState
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BudgetEtapa04Test {

    @Test
    fun `FIN-03 DEC-03 Opcao A distribuicao com alocacao configurada respeita goalCents e nao absorve restante sem destino`() {
        val ym = YearMonth.of(2026, 12)
        val allocation = CategoryBudgetAllocation(
            goalCents = 30_000L, // R$ 300,00 para metas
            items = mapOf(
                "Alimentação" to BudgetItemPlan(80_000L), // R$ 800,00
                "Transporte" to BudgetItemPlan(20_000L)   // R$ 200,00
            )
        )
        val settings = AppSettings(
            salarioDia01 = BigDecimal("1500.00"),
            salarioDia15 = BigDecimal("1500.00"),
            mensalUnico = false,
            budgetAllocation = allocation
        )

        // Renda 3.000 - Fixas 1.000 = 2.000 disponível
        // Variável planejada = 1.000, Metas planejadas = 300, Sem destino = 700
        val dist = calcularDistribuicaoMensal(
            anoMes = ym,
            rendaTotal = BigDecimal("3000.00"),
            contasFixas = BigDecimal("1000.00"),
            settings = settings,
            budgetAllocation = allocation
        )

        assertEquals(BigDecimal("1000.00"), dist.orcamentoVariavel)
        assertEquals(BigDecimal("0.00"), dist.colchaoPosFerias)
        assertEquals(BigDecimal("300.00"), dist.aportePrincipal)
        assertEquals(BigDecimal("150.00"), dist.sugestaoDia01)
        assertEquals(BigDecimal("150.00"), dist.sugestaoDia15)
    }

    @Test
    fun `FIN-03 DEC-03 Opcao A respeita teto restante apos colchao e aceita goalCents zero explicito`() {
        val ym = YearMonth.of(2026, 12)
        val allocationComMetaAlta = CategoryBudgetAllocation(
            goalCents = 60_000L, // R$ 600,00
            items = mapOf("Alimentação" to BudgetItemPlan(100_000L)) // R$ 1.000,00
        )
        val settingsComColchao = AppSettings(
            salarioDia01 = BigDecimal("2500.00"),
            mensalUnico = true,
            colchaoValor = BigDecimal("200.00"),
            colchaoMeses = "2026-12",
            budgetAllocation = allocationComMetaAlta
        )

        // Renda 2.500 - Fixas 1.000 = 1.500 disponível; variável 1.000; colchão 200 -> sobra 300 para aporte
        val distCapada = calcularDistribuicaoMensal(
            anoMes = ym,
            rendaTotal = BigDecimal("2500.00"),
            contasFixas = BigDecimal("1000.00"),
            settings = settingsComColchao
        )
        assertEquals(BigDecimal("1000.00"), distCapada.orcamentoVariavel)
        assertEquals(BigDecimal("200.00"), distCapada.colchaoPosFerias)
        assertEquals(BigDecimal("300.00"), distCapada.aportePrincipal)

        // Alocação com categorias configuradas e goalCents = 0 explícito -> aportePrincipal = 0.00
        val allocationSemMeta = CategoryBudgetAllocation(
            goalCents = 0L,
            items = mapOf("Alimentação" to BudgetItemPlan(80_000L))
        )
        val distSemMeta = calcularDistribuicaoMensal(
            anoMes = ym,
            rendaTotal = BigDecimal("2500.00"),
            contasFixas = BigDecimal("1000.00"),
            settings = settingsComColchao.copy(colchaoMeses = "", budgetAllocation = allocationSemMeta)
        )
        assertEquals(BigDecimal("800.00"), distSemMeta.orcamentoVariavel)
        assertEquals(BigDecimal("0.00"), distSemMeta.aportePrincipal)
    }

    @Test
    fun `FIN-03 calcularResumoMensal preserva tetoVariavel legado quando budgetAllocation esta vazia`() {
        val ym = YearMonth.of(2026, 12)
        val state = FinanceUiState(
            fixedBills = listOf(
                FixedBill("f1", "Aluguel", "Moradia", BigDecimal("1000.00"), 5, "Pix", "2026-01")
            ),
            settings = AppSettings(
                salarioDia01 = BigDecimal("3000.00"),
                mensalUnico = true,
                tetoVariavel = BigDecimal("900.00"),
                budgetAllocation = CategoryBudgetAllocation()
            ),
            isLoading = false
        )

        val resumo = calcularResumoMensal(mesAtual = ym, state = state, hojeYm = ym)
        assertEquals(BigDecimal("900.00"), resumo.tetoDiarioAtivo)
        assertEquals(BigDecimal("900.00"), resumo.dist.orcamentoVariavel)
        assertEquals(BigDecimal("1100.00"), resumo.dist.aportePrincipal)
    }

    @Test
    fun `FIN-04 buildSpendHistory agrupa parcelas de cartao pelo mes da fatura e nao pela data da compra`() {
        // Compra em 3x feita em agosto/2026 com faturas em setembro, outubro e novembro/2026
        val parcelas = listOf(
            TransactionItem(
                id = "p1",
                tipo = TransactionType.EXPENSE,
                nome = "Notebook (1/3)",
                valor = BigDecimal("300.00"),
                categoria = "Compras e Pessoal",
                dataIso = "2026-08-15",
                formaPagamento = "Crédito",
                status = PaymentStatus.PAID_OR_RECEIVED,
                faturaYm = "2026-09",
                faturaDia = 10,
                installmentGroupId = "grp-nb"
            ),
            TransactionItem(
                id = "p2",
                tipo = TransactionType.EXPENSE,
                nome = "Notebook (2/3)",
                valor = BigDecimal("300.00"),
                categoria = "Compras e Pessoal",
                dataIso = "2026-08-15",
                formaPagamento = "Crédito",
                status = PaymentStatus.PAID_OR_RECEIVED,
                faturaYm = "2026-10",
                faturaDia = 10,
                installmentGroupId = "grp-nb"
            ),
            TransactionItem(
                id = "p3",
                tipo = TransactionType.EXPENSE,
                nome = "Notebook (3/3)",
                valor = BigDecimal("300.00"),
                categoria = "Compras e Pessoal",
                dataIso = "2026-08-15",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = "2026-11",
                faturaDia = 10,
                installmentGroupId = "grp-nb"
            )
        )

        // Referência dez/2026 -> janela set..nov/2026: todas as 3 faturas entram em 3 meses distintos
        val histDez = buildSpendHistory(parcelas, YearMonth.of(2026, 12))
        assertEquals(3, histDez.monthsWithData)
        assertEquals(90_000L, histDez.byCategory["Compras e Pessoal"])

        // Referência out/2026 -> janela jul..set/2026: apenas a fatura de set/2026 entra (não as 3!)
        val histOut = buildSpendHistory(parcelas, YearMonth.of(2026, 10))
        assertEquals(1, histOut.monthsWithData)
        assertEquals(30_000L, histOut.byCategory["Compras e Pessoal"])
    }

    @Test
    fun `FIN-09 moveCents preserva floorCents ao zerar origem e bloqueia destino FIXED ou igual a origem`() {
        val initial = CategoryBudgetAllocation(
            goalCents = 20_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 30_000L, floorCents = 25_000L),
                "Transporte" to BudgetItemPlan(plannedCents = 15_000L, floorCents = null)
            )
        )

        // Zerar categoria COM piso deve manter o item com plannedCents = 0 e floorCents intacto
        val afterZeroWithFloor = moveCents(
            allocation = initial,
            fromCategory = "Alimentação",
            toGoal = true,
            cents = 30_000L
        )
        assertEquals(50_000L, afterZeroWithFloor.goalCents)
        assertTrue("Alimentação" in afterZeroWithFloor.items)
        assertEquals(0L, afterZeroWithFloor.plannedCentsFor("Alimentação"))
        assertEquals(25_000L, afterZeroWithFloor.floorCentsFor("Alimentação"))

        // Mover para categoria FIXED (Moradia / Educação) não deve mutar nada
        val blockedFixed = moveCents(
            allocation = initial,
            fromCategory = "Transporte",
            toGoal = false,
            cents = 5_000L,
            toCategory = "Moradia"
        )
        assertEquals(initial, blockedFixed)
        assertFalse("Moradia" in blockedFixed.items)

        // Mover de uma categoria para ela mesma deve ser no-op e manter pisos
        val blockedSelf = moveCents(
            allocation = initial,
            fromCategory = "Alimentação",
            toGoal = false,
            cents = 10_000L,
            toCategory = "Supermercado" // normaliza para Alimentação
        )
        assertEquals(initial, blockedSelf)

        // Mover entre duas categorias variáveis válidas conserva soma total
        val validTransfer = moveCents(
            allocation = initial,
            fromCategory = "Transporte",
            toGoal = false,
            cents = 5_000L,
            toCategory = "Lazer e Assinaturas"
        )
        assertEquals(initial.plannedTotalCents, validTransfer.plannedTotalCents)
        assertEquals(10_000L, validTransfer.plannedCentsFor("Transporte"))
        assertEquals(5_000L, validTransfer.plannedCentsFor("Lazer e Assinaturas"))
    }

    @Test
    fun `FIN-08 percentsOfAvailable, BudgetEditorLogic e calcularOrcamentoMensal expoem excesso real e deficit`() {
        // Excesso: disponível R$ 1.000, distribuído R$ 1.300 (metas 600 + alimentação 700)
        val overShares = percentsOfAvailable(listOf(60_000L, 70_000L), availableCents = 100_000L)
        assertEquals(listOf(60, 70, 0), overShares)

        val draftOver = BudgetDraft(
            goalCents = 60_000L,
            items = mapOf("Alimentação" to BudgetItemPlan(70_000L)),
            notice = null
        )
        val editorPcts = BudgetEditorLogic.percents(availableCents = 100_000L, d = draftOver)
        assertEquals(60, editorPcts.goal)
        assertEquals(70, editorPcts.byCategory["Alimentação"])
        assertEquals(0, editorPcts.remaining)

        // Overflow safety com valores extremos
        val huge = Long.MAX_VALUE / 4L
        val hugeShares = percentsOfAvailable(listOf(huge, huge), availableCents = huge)
        assertEquals(listOf(100, 100, 0), hugeShares)

        // calcularOrcamentoMensal em cenário de déficit (fixas > renda)
        val ym = YearMonth.of(2026, 12)
        val stateDeficit = FinanceUiState(
            fixedBills = listOf(
                FixedBill("f1", "Aluguel", "Moradia", BigDecimal("2500.00"), 5, "Pix", "2026-01")
            ),
            settings = AppSettings(
                salarioDia01 = BigDecimal("2000.00"),
                mensalUnico = true,
                budgetAllocation = CategoryBudgetAllocation(
                    goalCents = 20_000L,
                    items = mapOf("Alimentação" to BudgetItemPlan(30_000L))
                )
            ),
            isLoading = false
        )
        val bmDeficit = calcularOrcamentoMensal(
            mesAtual = ym,
            state = stateDeficit,
            txsDoMes = emptyList(),
            hoje = LocalDate.of(2026, 12, 10)
        )
        assertEquals(-50_000L, bmDeficit.availableCents)
        assertEquals(50_000L, bmDeficit.distributedCents)
        assertEquals(-100_000L, bmDeficit.remainingCents)
        assertEquals(0, bmDeficit.goal.percentOfAvailable)
        assertEquals(0, bmDeficit.essentialLines.first().percentOfAvailable)
    }

    @Test
    fun `FIN-13 HomeUiState expoe activeBudgetNotice apenas enquanto nao reconhecido`() {
        val pendingNotice = BudgetNotice(
            kindCode = "goal_reduced",
            previousCents = 50_000L,
            newCents = 35_000L,
            deltaCents = 15_000L,
            reasonCode = "fixed_up",
            acknowledged = false
        )
        val homeWithNotice = HomeUiState(
            budgetAllocation = CategoryBudgetAllocation(
                goalCents = 35_000L,
                notice = pendingNotice
            )
        )
        assertNotNull(homeWithNotice.activeBudgetNotice)
        assertEquals(pendingNotice, homeWithNotice.activeBudgetNotice)

        val homeAcknowledged = HomeUiState(
            budgetAllocation = CategoryBudgetAllocation(
                goalCents = 35_000L,
                notice = pendingNotice.copy(acknowledged = true)
            )
        )
        assertNull(homeAcknowledged.activeBudgetNotice)
    }
}
