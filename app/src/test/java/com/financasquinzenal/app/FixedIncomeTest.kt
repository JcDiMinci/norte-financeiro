package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.export.buildMonthCsv
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.FixedIncome
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.activeFixedIncomesOf
import com.financasquinzenal.app.domain.rules.baseIncomeOf
import com.financasquinzenal.app.domain.rules.calcularComparativoMesAnterior
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.calcularResumoAnual
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.domain.rules.calculateMonthRolloverOffer
import com.financasquinzenal.app.ui.home.calculateRealizedBalance
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FixedIncomeTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun resetStoreSingleton() {
        FinanceStore.resetForTests()
    }

    private fun waitUntilLoaded(target: FinanceStore) {
        runBlocking { target.awaitLoaded(timeoutMs = 30_000L) }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetStoreSingleton()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)
    }

    @After
    fun tearDown() {
        resetStoreSingleton()
    }

    @Test
    fun `vigencia respeita inicioYm fimYm e recebimento marcado`() {
        val hojeYm = YearMonth.of(2026, 12)
        val va = FixedIncome(
            id = "fi-va",
            nome = "Vale-alimentação",
            categoria = "Benefício",
            valor = BigDecimal("600.00"),
            diaRecebimento = 5,
            formaRecebimento = "Cartão Benefício",
            inicioYm = "2026-10",
            fimYm = "2026-12"
        )
        val semInicio = FixedIncome(
            id = "fi-alug",
            nome = "Aluguel sala",
            categoria = "Renda Extra",
            valor = BigDecimal("800.00"),
            diaRecebimento = 20,
            formaRecebimento = "Pix"
        )
        val baseState = FinanceUiState(fixedIncomes = listOf(va, semInicio))

        // Antes de inicioYm e mês passado sem atividade
        assertTrue(activeFixedIncomesOf(YearMonth.of(2026, 9), baseState, emptyList(), hojeYm).isEmpty())

        // Dentro da vigência (dez/2026)
        val dec = activeFixedIncomesOf(hojeYm, baseState, emptyList(), hojeYm).map { it.id }
        assertEquals(listOf("fi-va", "fi-alug"), dec)

        // Após fimYm: VA encerrado, aluguel permanece
        val jan = activeFixedIncomesOf(YearMonth.of(2027, 1), baseState, emptyList(), hojeYm).map { it.id }
        assertEquals(listOf("fi-alug"), jan)

        // Se marcada como recebida em mês passado, torna hasActivity=true e ambos (va + semInicio) ficam ativos
        val receivedState = baseState.copy(receivedFixedIncomeKeys = setOf("2026-09|fi-va"))
        val sep = activeFixedIncomesOf(YearMonth.of(2026, 9), receivedState, emptyList(), hojeYm).map { it.id }
        assertEquals(listOf("fi-va", "fi-alug"), sep)
    }

    @Test
    fun `integra baseIncome resumoMensal quinzenas e saldo realizado`() {
        val mes = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 10)
        val va = FixedIncome(
            id = "fi-va",
            nome = "Vale-alimentação",
            categoria = "Benefício",
            valor = BigDecimal("500.00"),
            diaRecebimento = 5,
            inicioYm = "2026-12"
        )
        val freela = FixedIncome(
            id = "fi-freela",
            nome = "Freela mensal",
            categoria = "Freelance",
            valor = BigDecimal("700.00"),
            diaRecebimento = 20,
            inicioYm = "2026-12"
        )
        val state = FinanceUiState(
            settings = AppSettings(
                salarioDia01 = BigDecimal("2000.00"),
                salarioDia15 = BigDecimal("1000.00")
            ),
            fixedIncomes = listOf(va, freela),
            receivedFixedIncomeKeys = setOf("2026-12|fi-va")
        )

        // baseIncome = 3000 (salário padrão) + 500 (VA) + 700 (freela) = 4200
        assertEquals(BigDecimal("4200.00"), baseIncomeOf(state, emptyList(), mes, mes))

        // resumo mensal recTotal soma receitas recorrentes ativas
        val resumo = calcularResumoMensal(mes, state, emptyList(), mes)
        assertEquals(BigDecimal("1200.00"), resumo.fixedIncomeTotal)
        assertEquals(BigDecimal("1200.00"), resumo.recTotal)
        assertEquals(2, resumo.activeFixedIncomes.size)

        // quinzenas: VA entra em Q1 (prevista e realizada), freela em Q2 (apenas prevista)
        val plan = calcularPlanoOrcamentoQuinzenal(mes, state, emptyList(), hoje)
        assertEquals(BigDecimal("2500.00"), plan.q1.incomePlanned)
        assertEquals(BigDecimal("500.00"), plan.q1.incomeRealized)
        assertEquals(BigDecimal("1700.00"), plan.q2.incomePlanned)
        assertEquals(BigDecimal("0.00"), plan.q2.incomeRealized)

        // saldo realizado só considera o que foi marcado como recebido (VA R$ 500)
        assertEquals(BigDecimal("500.00"), calculateRealizedBalance(mes, state, emptyList(), hoje))
    }

    @Test
    fun `integra rollover comparativo resumo anual e CSV`() {
        val nov = YearMonth.of(2026, 11)
        val dec = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 10)
        val fi = FixedIncome(
            id = "fi-alug",
            nome = "Aluguel imóvel",
            categoria = "Renda Extra",
            valor = BigDecimal("1000.00"),
            diaRecebimento = 10,
            inicioYm = "2026-11"
        )
        val state = FinanceUiState(
            fixedBills = listOf(
                FixedBill("fb-1", "Internet", "Moradia", BigDecimal("100.00"), 10, "Pix", "2026-11")
            ),
            paidFixedKeys = setOf("2026-11|fb-1"),
            fixedIncomes = listOf(fi),
            receivedFixedIncomeKeys = setOf("2026-11|fi-alug")
        )

        val offer = calculateMonthRolloverOffer(dec, state, hoje = hoje)
        assertNotNull(offer)
        assertEquals(BigDecimal("900.00"), offer!!.realizedSurplus)

        val comparativo = calcularComparativoMesAnterior(dec, state, hoje = hoje)
        assertTrue(comparativo.hasPreviousData)
        assertEquals(BigDecimal("1000.00"), comparativo.currentIncome)
        assertEquals(BigDecimal("1000.00"), comparativo.previousIncome)

        val anual = calcularResumoAnual(2026, state, hoje = hoje)
        assertEquals(BigDecimal("2000.00"), anual.totalIncome)
        assertEquals(2, anual.activeMonthsCount)

        val csv = buildMonthCsv(nov, state, hojeYm = dec)
        assertTrue(csv.contains("Receita Fixa;Aluguel imóvel;Renda Extra;Dia 10;Pix;Recebida;1.000,00;1.000,00"))

        val csvDec = buildMonthCsv(dec, state, hojeYm = dec)
        assertTrue(csvDec.contains("Receita Fixa;Aluguel imóvel;Renda Extra;Dia 10;Pix;A receber;1.000,00;1.000,00"))
    }

    @Test
    fun `store persiste upsert toggle split end delete com CASCADE apos reinicio`() {
        val inc = FixedIncome(
            id = "fi-1",
            nome = "Bolsa estágio",
            categoria = "Renda Extra",
            valor = BigDecimal("1200.00"),
            diaRecebimento = 10,
            formaRecebimento = "Pix",
            inicioYm = "2026-10"
        )
        store.upsertFixedIncome(inc)
        store.toggleFixedIncomeReceived(YearMonth.of(2026, 11), "fi-1")
        store.toggleFixedIncomeReceived(YearMonth.of(2026, 12), "fi-1")
        runBlocking { store.awaitIdle() }

        // Reajuste de dez/2026 em diante preserva nov/2026 e migra chave de dez/2026
        val split = store.splitFixedIncomeFromMonth(
            existingId = "fi-1",
            updatedTemplate = inc.copy(valor = BigDecimal("1500.00")),
            fromYm = YearMonth.of(2026, 12)
        )
        assertNotNull(split)
        val (oldClosed, newFuture) = split!!
        assertEquals("2026-11", oldClosed.fimYm)
        assertEquals("2026-12", newFuture.inicioYm)
        runBlocking { store.awaitIdle() }

        resetStoreSingleton()
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)

        val loaded = store.state.value
        assertEquals(2, loaded.fixedIncomes.size)
        assertTrue(loaded.receivedFixedIncomeKeys.contains("2026-11|fi-1"))
        assertFalse(loaded.receivedFixedIncomeKeys.contains("2026-12|fi-1"))
        assertTrue(loaded.receivedFixedIncomeKeys.contains("2026-12|${newFuture.id}"))

        // Encerrar a partir de jan/2027 define fimYm = 2026-12
        store.endFixedIncomeFromMonth(newFuture.id, YearMonth.of(2027, 1))
        runBlocking { store.awaitIdle() }
        assertEquals("2026-12", store.state.value.fixedIncomes.first { it.id == newFuture.id }.fimYm)

        // Delete remove receita e receipts via CASCADE
        store.deleteFixedIncome(newFuture.id)
        runBlocking { store.awaitIdle() }
        resetStoreSingleton()
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)
        assertFalse(store.state.value.fixedIncomes.any { it.id == newFuture.id })
        assertFalse(store.state.value.receivedFixedIncomeKeys.any { it.endsWith("|${newFuture.id}") })
    }

    @Test
    fun `backup JSON preserva fixedIncomes e retrocompativel com backup sem o campo`() {
        val inc = FixedIncome(
            id = "fi-bkp",
            nome = "Vale-refeição",
            categoria = "Benefício",
            valor = BigDecimal("450.00"),
            diaRecebimento = 1,
            formaRecebimento = "Cartão Benefício",
            inicioYm = "2026-12"
        )
        store.upsertFixedIncome(inc)
        store.toggleFixedIncomeReceived(YearMonth.of(2026, 12), "fi-bkp")
        runBlocking { store.awaitIdle() }

        val exported = store.exportBackupJson()

        // Backup antigo sem fixedIncomes/receivedFixedIncomeKeys restaura com listas vazias
        val legacyBackup = """{"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[],"goalLedger":[],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}}"""
        assertTrue(store.restoreBackupJson(legacyBackup))
        assertTrue(store.state.value.fixedIncomes.isEmpty())
        assertTrue(store.state.value.receivedFixedIncomeKeys.isEmpty())

        // Restaura backup completo com receitas recorrentes
        assertTrue(store.restoreBackupJson(exported))
        assertEquals(1, store.state.value.fixedIncomes.size)
        assertEquals("Vale-refeição", store.state.value.fixedIncomes.first().nome)
        assertEquals("Benefício", store.state.value.fixedIncomes.first().categoria)
        assertTrue(store.state.value.receivedFixedIncomeKeys.contains("2026-12|fi-bkp"))
        assertNull(store.state.value.fixedIncomes.firstOrNull { it.id == "inexistente" })
    }
}
