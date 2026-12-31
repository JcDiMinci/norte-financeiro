package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.BudgetStatusLevel
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.GoalLedgerItem
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.calcularProgressoOrcamentoMensal
import com.financasquinzenal.app.domain.rules.calcularProjecaoMeta
import com.financasquinzenal.app.domain.rules.calcularResumoMeta
import com.financasquinzenal.app.domain.rules.migrateAllocationFromPercentages
import com.financasquinzenal.app.domain.rules.saldoLiquidoMeta
import com.financasquinzenal.app.domain.rules.validarResgateMeta
import com.financasquinzenal.app.ui.home.GoalBarRole
import com.financasquinzenal.app.ui.home.GoalUi
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BudgetAndGoalsTest {

    @Test
    fun `alocacao de orcamento em centavos deve calcular total planejado e sobreviver a serializacao JSON`() {
        val vazia = CategoryBudgetAllocation()
        assertTrue(vazia.isEmpty)
        assertEquals(0L, vazia.plannedTotalCents)

        val alocacao = CategoryBudgetAllocation(
            goalCents = 50_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 80_000L, floorCents = 53_333L),
                "Transporte" to BudgetItemPlan(plannedCents = 30_000L)
            )
        )
        assertEquals(160_000L, alocacao.plannedTotalCents)
        assertEquals(80_000L, alocacao.plannedCentsFor("Alimentação"))
        assertEquals(53_333L, alocacao.floorCentsFor("Alimentação"))
        assertNull(alocacao.floorCentsFor("Transporte"))

        val restaurado = CategoryBudgetAllocation.fromJsonString(alocacao.toJsonString())
        assertEquals(alocacao, restaurado)

        // MLH-03: JSON desconhecido sem chaves de orcamento deve retornar null
        assertNull(CategoryBudgetAllocation.fromJsonStringOrNull("""{"lixo": 123}"""))
    }

    @Test
    fun `deve migrar categoria legada Compras & Lazer dividindo igualmente entre duas categorias`() {
        val legado = """{"categories":{"Moradia":20,"Compras & Lazer":11},"goalsPct":20}"""
        val alloc = CategoryBudgetAllocation.fromJsonString(legado)

        assertTrue(alloc.isLegacy)
        assertEquals(20, alloc.legacyPercentages?.get("Moradia"))
        assertEquals(5, alloc.legacyPercentages?.get("Compras e Pessoal"))
        assertEquals(6, alloc.legacyPercentages?.get("Lazer e Assinaturas"))

        val migrado = migrateAllocationFromPercentages(
            legacyPercentages = alloc.legacyPercentages!!,
            legacyGoalsPercentage = alloc.legacyGoalsPercentage,
            incomeCents = 100_000L
        )
        assertFalse(migrado.items.containsKey("Moradia"))
        assertEquals(5_000L, migrado.plannedCentsFor("Compras e Pessoal"))
        assertEquals(6_000L, migrado.plannedCentsFor("Lazer e Assinaturas"))
        assertEquals(20_000L, migrado.goalCents)
    }

    @Test
    fun `calcularProgressoOrcamentoMensal deve consolidar variaveis, aportes em metas e niveis de alerta`() {
        val mes = YearMonth.of(2026, 12)
        val alloc = CategoryBudgetAllocation(
            goalCents = 100_000L, // teto R$ 1.000,00
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 100_000L),        // teto R$ 1.000,00
                "Lazer e Assinaturas" to BudgetItemPlan(plannedCents = 20_000L), // teto R$ 200,00
                "Transporte" to BudgetItemPlan(plannedCents = 50_000L)           // teto R$ 500,00
            )
        )
        val settings = AppSettings(
            salarioDia01 = BigDecimal("5000.00"),
            mensalUnico = true,
            budgetAllocation = alloc
        )
        val state = FinanceUiState(
            fixedBills = listOf(
                FixedBill("f1", "Aluguel", "Moradia", BigDecimal("850.00"), 5, "Pix", "2026-01")
            ),
            goals = listOf(GoalItem("g1", "Reserva", BigDecimal("10000.00"), isDivida = false)),
            goalLedger = listOf(
                GoalLedgerItem("m1", "g1", BigDecimal("1000.00"), "2026-12-03", "Aporte")
            ),
            settings = settings,
            isLoading = false
        )
        val txsMes = listOf(
            TransactionItem("t1", TransactionType.EXPENSE, "Mercado", BigDecimal("1150.00"), "Alimentação", "2026-12-02", "Débito", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t2", TransactionType.EXPENSE, "Cinema e Streaming", BigDecimal("185.00"), "Lazer e Assinaturas", "2026-12-03", "Crédito", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t3", TransactionType.EXPENSE, "Uber", BigDecimal("200.00"), "Transporte", "2026-12-04", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )

        val (disponivelLiquido, progresso) = calcularProgressoOrcamentoMensal(mes, state, txsMes)
        val porLabel = progresso.associateBy { it.label }

        assertEquals(BigDecimal("4150.00"), disponivelLiquido)
        assertEquals(BudgetStatusLevel.EXCEEDED, porLabel.getValue("Alimentação").statusLevel)
        assertEquals(BigDecimal("150.00"), porLabel.getValue("Alimentação").exceededAmount)
        assertEquals(BudgetStatusLevel.WARNING, porLabel.getValue("Lazer e Assinaturas").statusLevel)
        assertEquals(BudgetStatusLevel.NORMAL, porLabel.getValue("Transporte").statusLevel)
        assertEquals(BudgetStatusLevel.GOAL_ACHIEVED, porLabel.getValue("Metas e Acordos").statusLevel)
    }

    @Test
    fun `calcularProjecaoMeta deve calcular prazo pelo historico de 90 dias e usar fallback sem historico`() {
        val hoje = LocalDate.of(2026, 12, 4)
        val goal = GoalItem("g1", "Viagem", BigDecimal("6000.00"), isDivida = false)

        // Sem aportes nos últimos 90 dias -> usa fallback de R$ 500/mês para R$ 4.000 faltantes = 8 meses
        val ledgerAntigo = listOf(
            GoalLedgerItem("l1", "g1", BigDecimal("2000.00"), "2026-05-01", "Antigo")
        )
        val projFallback = calcularProjecaoMeta(
            goal = goal,
            goalLedger = ledgerAntigo,
            aporteMensalPlanejadoFallback = BigDecimal("500.00"),
            hoje = hoje
        )
        assertFalse(projFallback.baseadoEmHistorico)
        assertEquals(BigDecimal("4000.00"), projFallback.faltante)
        assertEquals(8, projFallback.mesesRestantes)
        assertEquals(YearMonth.of(2027, 8), projFallback.dataEstimadaYm)

        // Com aporte recente de R$ 1.500 há 30 dias -> ritmo R$ 1.500/mês para R$ 4.500 faltantes = 3 meses
        val ledgerRecente = listOf(
            GoalLedgerItem("l2", "g1", BigDecimal("1500.00"), "2026-11-04", "Recente")
        )
        val projHistorico = calcularProjecaoMeta(
            goal = goal,
            goalLedger = ledgerRecente,
            aporteMensalPlanejadoFallback = BigDecimal("200.00"),
            hoje = hoje
        )
        assertTrue(projHistorico.baseadoEmHistorico)
        assertEquals(3, projHistorico.mesesRestantes)
        assertEquals(YearMonth.of(2027, 3), projHistorico.dataEstimadaYm)

        // Ritmo zero -> sem previsão
        val projSemRitmo = calcularProjecaoMeta(goal, emptyList(), BigDecimal.ZERO, hoje = hoje)
        assertNull(projSemRitmo.mesesRestantes)
        assertEquals("Sem ritmo de aporte definido", projSemRitmo.formatResumo(hoje))
    }

    @Test
    fun `FIN-07 calcularResumoMeta separa total aportado, total retirado e saldo liquido sem misturar conceitos`() {
        val goal = GoalItem("g1", "Reserva", BigDecimal("2000.00"), isDivida = false)
        val ledger = listOf(
            GoalLedgerItem("m1", "g1", BigDecimal("800.00"), "2026-10-01", "Aporte 1"),
            GoalLedgerItem("m2", "g1", BigDecimal("400.00"), "2026-11-01", "Aporte 2"),
            GoalLedgerItem("m3", "g1", BigDecimal("-300.00"), "2026-11-15", "Emergência"),
            GoalLedgerItem("m4", "outra", BigDecimal("999.00"), "2026-11-20", "Outra meta")
        )

        val resumo = calcularResumoMeta(goal, ledger)
        assertEquals(BigDecimal("1200.00"), resumo.totalAportado)
        assertEquals(BigDecimal("300.00"), resumo.totalRetirado)
        assertEquals(BigDecimal("900.00"), resumo.saldoLiquido)
        assertEquals(BigDecimal("900.00"), resumo.saldoDisponivelResgate)
        assertEquals(BigDecimal("1100.00"), resumo.faltante)
        assertEquals(45, resumo.percentualConcluido)
        assertFalse(resumo.isConcluida)
        assertEquals(BigDecimal("900.00"), saldoLiquidoMeta("g1", ledger))
    }

    @Test
    fun `DEC-04 Opcao A validarResgateMeta bloqueia retirada acima do saldo e informa maximo disponivel`() {
        val saldo = BigDecimal("500.00")

        assertNotNull(validarResgateMeta(BigDecimal.ZERO, saldo))
        assertNotNull(validarResgateMeta(BigDecimal("-10.00"), saldo))
        assertNotNull(validarResgateMeta(BigDecimal("50.00"), BigDecimal.ZERO))

        val erroExcesso = validarResgateMeta(BigDecimal("800.00"), saldo)
        assertNotNull(erroExcesso)
        assertTrue(erroExcesso!!.contains("500,00"))

        assertNull(validarResgateMeta(BigDecimal("500.00"), saldo))
        assertNull(validarResgateMeta(BigDecimal("250.50"), saldo))
    }

    @Test
    fun `FIN-07 calcularProjecaoMeta trata metaValor zero, ignora datas futuras e evita overflow em grandes valores`() {
        val hoje = LocalDate.of(2026, 12, 4)

        // 1. metaValor == 0 -> nao retorna 1 mes ficticio
        val metaZero = GoalItem("g0", "Sem alvo", BigDecimal.ZERO, isDivida = false)
        val projZero = calcularProjecaoMeta(
            goal = metaZero,
            goalLedger = emptyList(),
            aporteMensalPlanejadoFallback = BigDecimal("500.00"),
            hoje = hoje
        )
        assertFalse(projZero.isConcluida)
        assertNull(projZero.mesesRestantes)
        assertNull(projZero.dataEstimadaYm)
        assertEquals("Defina um valor-alvo para a meta", projZero.formatResumo(hoje))

        // 2. Datas futuras (> hoje) nao entram no calculo do ritmo dos ultimos 90 dias
        val metaViagem = GoalItem("gv", "Viagem", BigDecimal("6000.00"), isDivida = false)
        val ledgerFuturo = listOf(
            GoalLedgerItem("mf", "gv", BigDecimal("3000.00"), "2027-02-01", "Futuro")
        )
        val projComFuturo = calcularProjecaoMeta(
            goal = metaViagem,
            goalLedger = ledgerFuturo,
            aporteMensalPlanejadoFallback = BigDecimal("500.00"),
            hoje = hoje
        )
        assertFalse(projComFuturo.baseadoEmHistorico)
        assertEquals(BigDecimal("500.00"), projComFuturo.ritmoMensalEstimado)

        // 3. Grandes valores com ritmo minimo de R$ 0,01 nao causam overflow de Int nem DateTimeException
        val metaGigante = GoalItem("gg", "Patrimônio", BigDecimal("100000000.00"), isDivida = false)
        val projGigante = calcularProjecaoMeta(
            goal = metaGigante,
            goalLedger = emptyList(),
            aporteMensalPlanejadoFallback = BigDecimal("0.01"),
            hoje = hoje
        )
        assertEquals(1200, projGigante.mesesRestantes)
        assertTrue(projGigante.isPrazoTruncado)
        assertEquals(YearMonth.of(2026, 12).plusMonths(1200), projGigante.dataEstimadaYm)

        // 4. MLH-28: aporte minimo que arredonda ritmo historico para 0 faz fallback para planejado
        val metaMicro = GoalItem("gm", "Viagem", BigDecimal("1000.00"), isDivida = false)
        val projMicro = calcularProjecaoMeta(
            goal = metaMicro,
            goalLedger = listOf(GoalLedgerItem("lm1", "gm", BigDecimal("0.01"), "2026-09-20", "Troco")),
            aporteMensalPlanejadoFallback = BigDecimal("200.00"),
            hoje = hoje
        )
        assertFalse(projMicro.baseadoEmHistorico)
        assertEquals(BigDecimal("200.00"), projMicro.ritmoMensalEstimado)
    }

    @Test
    fun `GoalUi deve calcular percentual e valor restante corretamente`() {
        val ui = GoalUi(
            id = "g1",
            name = "Reserva",
            savedAmount = BigDecimal("750.00"),
            targetAmount = BigDecimal("3000.00"),
            barRole = GoalBarRole.PRIMARY
        )
        assertEquals(BigDecimal("2250.00"), ui.remainingAmount)
        assertEquals(25, ui.percentageInt)
    }

    @Test
    fun `CategoryCatalog deve normalizar categorias legadas e sugerir categoria por palavra-chave`() {
        assertEquals("Alimentação", CategoryCatalog.normalizeCategory("Supermercado"))
        assertEquals("Compras e Pessoal", CategoryCatalog.normalizeCategory("Presentes & Doações"))
        assertEquals("Transporte", CategoryCatalog.suggestCategory("Corrida Uber trabalho"))
        assertEquals("Educação", CategoryCatalog.suggestCategory("Mensalidade Faculdade ADS"))
    }

    @Test
    fun `Lote 2 Saldo inicial nao infla ritmo de 90 dias nem marca meta mensal como batida e Moradia permite teto avulso`() {
        val hoje = LocalDate.of(2026, 12, 24)
        val mes = YearMonth.of(2026, 12)
        val goal = GoalItem("g-res", "Reserva", BigDecimal("10000.00"), isDivida = false)
        val ledger = listOf(
            GoalLedgerItem("m-init", "g-res", BigDecimal("2000.00"), "2026-12-24", "Saldo inicial")
        )

        val proj = calcularProjecaoMeta(
            goal = goal,
            goalLedger = ledger,
            aporteMensalPlanejadoFallback = BigDecimal("762.00"),
            hoje = hoje
        )
        assertFalse("Saldo inicial não deve ser tratado como ritmo recorrente mensal", proj.baseadoEmHistorico)
        assertEquals(BigDecimal("8000.00"), proj.faltante)
        assertEquals(BigDecimal("762.00"), proj.ritmoMensalEstimado)
        assertEquals(11, proj.mesesRestantes)

        // Alocação explícita de teto variável em Moradia (ex.: gás/manutenção) + Colchão ativo
        val alloc = CategoryBudgetAllocation(
            goalCents = 76_200L,
            items = mapOf(
                "Moradia" to BudgetItemPlan(plannedCents = 20_000L),
                "Alimentação" to BudgetItemPlan(plannedCents = 150_000L)
            )
        )
        val state = FinanceUiState(
            fixedBills = listOf(FixedBill("f1", "Aluguel", "Moradia", BigDecimal("1800.00"), 10, "Pix", "2026-01")),
            goals = listOf(goal),
            goalLedger = ledger,
            settings = AppSettings(
                salarioDia01 = BigDecimal("3500.00"),
                salarioDia15 = BigDecimal("3500.00"),
                colchaoValor = BigDecimal("300.00"),
                colchaoMeses = "2026-12",
                budgetAllocation = alloc
            ),
            isLoading = false
        )
        val txs = listOf(
            TransactionItem("t-gas", TransactionType.EXPENSE, "Botijão de gás", BigDecimal("135.00"), "Moradia", "2026-12-24", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )

        val bm = com.financasquinzenal.app.domain.rules.calcularOrcamentoMensal(mes, state, txs, hoje)
        assertEquals("Saldo inicial não deve contar como aporte mensal da meta", 0L, bm.goal.spentCents)
        assertEquals(30_000L, bm.colchaoCents)
        assertTrue("Moradia com teto avulso não deve cair em unbudgeted", bm.unbudgeted.none { it.key == "Moradia" })
        val moradiaVar = bm.essentialLines.first { it.key == "Moradia" }
        assertEquals(20_000L, moradiaVar.plannedCents)
        assertEquals(13_500L, moradiaVar.spentCents)
        assertEquals("Moradia (avulsos)", moradiaVar.label)
    }
}
