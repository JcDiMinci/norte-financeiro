package com.financasquinzenal.app

import android.content.ContentValues
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.BudgetItemPlan
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.FixedBill
import java.math.BigDecimal
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.json.JSONArray
import org.json.JSONObject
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
class FinanceStoreBudgetTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun resetStoreSingleton() {
        FinanceStore.resetForTests()
    }

    private fun waitUntilLoaded(target: FinanceStore) {
        kotlinx.coroutines.runBlocking {
            target.awaitLoaded(timeoutMs = 30_000L)
        }
    }

    private fun flushStoreIo() {
        kotlinx.coroutines.runBlocking {
            store.awaitIdle(timeoutMs = 30_000L)
        }
    }

    private fun closeStoreResources() {
        if (!::store.isInitialized) return
        FinanceStore.resetForTests()
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetStoreSingleton()
        context.deleteDatabase("financas_quinzenal_v2.db")
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)
    }

    @After
    fun tearDown() {
        closeStoreResources()
    }

    @Test
    fun `1 backup v7 escreve version 7 e restaura metas itens com piso e BudgetNotice`() {
        val originalAllocation = CategoryBudgetAllocation(
            goalCents = 42_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(plannedCents = 45_000L, floorCents = 30_000L),
                "Saúde" to BudgetItemPlan(plannedCents = 12_000L, floorCents = 12_000L),
                "Transporte" to BudgetItemPlan(plannedCents = 18_000L, floorCents = null)
            ),
            notice = BudgetNotice(
                kindCode = "goal_reduced",
                previousCents = 50_000L,
                newCents = 42_000L,
                deltaCents = 8_000L,
                reasonCode = "fixed_up",
                acknowledged = false
            )
        )
        store.updateBudgetAllocation(originalAllocation)

        val exportedJson = store.exportBackupJson()
        val root = JSONObject(exportedJson)
        assertEquals(8, root.getInt("version"))

        val emptyBackup = """{"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[],"goalLedger":[],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}}"""
        assertTrue(store.restoreBackupJson(emptyBackup))
        assertTrue(store.state.value.settings.budgetAllocation.isEmpty)

        assertTrue(store.restoreBackupJson(exportedJson))
        val restored = store.state.value.settings.budgetAllocation
        assertFalse(restored.isLegacy)
        assertEquals(42_000L, restored.goalCents)
        assertEquals(45_000L, restored.plannedCentsFor("Alimentação"))
        assertEquals(30_000L, restored.floorCentsFor("Alimentação"))
        assertEquals(12_000L, restored.plannedCentsFor("Saúde"))
        assertEquals(12_000L, restored.floorCentsFor("Saúde"))
        assertEquals(18_000L, restored.plannedCentsFor("Transporte"))
        assertNull(restored.floorCentsFor("Transporte"))
        assertEquals(originalAllocation.notice, restored.notice)
    }

    @Test
    fun `2 backup antigo v6 converte orcamento para v2 usando salarios do backup e ignora dia 15 com mensalUnico`() {
        store.updateSettings(
            AppSettings(
                salarioDia01 = BigDecimal("1000.00"),
                salarioDia15 = BigDecimal.ZERO,
                mensalUnico = true
            )
        )

        val legacyAllocJson = """{"categories":{"Alimentação":20,"Transporte":10},"goalsPct":20}"""
        val backupV6 = JSONObject().apply {
            put("version", 6)
            put("fixedBills", JSONArray())
            put("paidFixedKeys", JSONArray())
            put("transactions", JSONArray())
            put("goals", JSONArray())
            put("goalLedger", JSONArray())
            put("settings", JSONObject().apply {
                put("salarioDia01Cents", 300_000L)
                put("salarioDia15Cents", 0L)
                put("tetoVariavelCents", 0L)
                put("colchaoValorCents", 0L)
                put("mensalUnico", false)
                put("budgetAllocationJson", legacyAllocJson)
            })
        }.toString()

        assertTrue(store.restoreBackupJson(backupV6))
        val converted = store.state.value.settings.budgetAllocation
        assertFalse(converted.isLegacy)
        assertEquals(60_000L, converted.goalCents)
        assertEquals(60_000L, converted.plannedCentsFor("Alimentação"))
        assertEquals(30_000L, converted.plannedCentsFor("Transporte"))

        val backupV6MensalUnicoComDia15 = JSONObject().apply {
            put("version", 6)
            put("fixedBills", JSONArray())
            put("paidFixedKeys", JSONArray())
            put("transactions", JSONArray())
            put("goals", JSONArray())
            put("goalLedger", JSONArray())
            put("settings", JSONObject().apply {
                put("salarioDia01Cents", 300_000L)
                put("salarioDia15Cents", 200_000L)
                put("tetoVariavelCents", 0L)
                put("colchaoValorCents", 0L)
                put("mensalUnico", true)
                put("budgetAllocationJson", legacyAllocJson)
            })
        }.toString()

        assertTrue(store.restoreBackupJson(backupV6MensalUnicoComDia15))
        val settingsMensalUnico = store.state.value.settings
        assertTrue(settingsMensalUnico.mensalUnico)
        assertEquals(BigDecimal("0.00"), settingsMensalUnico.salarioDia15)
        assertEquals(60_000L, settingsMensalUnico.budgetAllocation.goalCents)
        assertEquals(60_000L, settingsMensalUnico.budgetAllocation.plannedCentsFor("Alimentação"))
        assertEquals(30_000L, settingsMensalUnico.budgetAllocation.plannedCentsFor("Transporte"))
    }

    @Test
    fun `3 backup sem orcamento vira orcamento vazio`() {
        store.updateBudgetAllocation(
            CategoryBudgetAllocation(
                goalCents = 25_000L,
                items = mapOf("Alimentação" to BudgetItemPlan(plannedCents = 40_000L))
            )
        )
        assertFalse(store.state.value.settings.budgetAllocation.isEmpty)

        val backupSemOrcamento = JSONObject().apply {
            put("version", 7)
            put("fixedBills", JSONArray())
            put("paidFixedKeys", JSONArray())
            put("transactions", JSONArray())
            put("goals", JSONArray())
            put("goalLedger", JSONArray())
            put("settings", JSONObject().apply {
                put("salarioDia01Cents", 300_000L)
                put("salarioDia15Cents", 0L)
                put("tetoVariavelCents", 0L)
                put("colchaoValorCents", 0L)
                put("mensalUnico", true)
            })
        }.toString()

        assertTrue(store.restoreBackupJson(backupSemOrcamento))
        val allocation = store.state.value.settings.budgetAllocation
        assertFalse(allocation.isLegacy)
        assertTrue(allocation.isEmpty)
    }

    @Test
    fun `4 subir conta fixa reduz metas automaticamente e grava BudgetNotice com motivo fixed_up`() {
        val initialAllocation = CategoryBudgetAllocation(
            goalCents = 36_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(45_000L),
                "Transporte" to BudgetItemPlan(15_000L),
                "Saúde" to BudgetItemPlan(9_000L),
                "Lazer e Assinaturas" to BudgetItemPlan(18_000L),
                "Compras e Pessoal" to BudgetItemPlan(20_000L),
                "Outros" to BudgetItemPlan(16_000L)
            )
        )
        assertEquals(123_000L, initialAllocation.items.values.sumOf { it.plannedCents })
        assertEquals(159_000L, initialAllocation.plannedTotalCents)

        store.updateSettings(
            AppSettings(
                salarioDia01 = BigDecimal("3000.00"),
                salarioDia15 = BigDecimal.ZERO,
                budgetAllocation = initialAllocation,
                mensalUnico = true
            )
        )

        val fixedBill = FixedBill(
            id = "fb-aluguel",
            nome = "Aluguel",
            categoria = "Moradia",
            valor = BigDecimal("1410.00"),
            diaVencimento = 5,
            formaPagamento = "Pix",
            inicioYm = ""
        )
        store.upsertFixedBill(fixedBill)
        assertEquals(36_000L, store.state.value.settings.budgetAllocation.goalCents)
        assertNull(store.state.value.settings.budgetAllocation.notice)

        store.upsertFixedBill(fixedBill.copy(valor = BigDecimal("1470.00")))

        val updatedAllocation = store.state.value.settings.budgetAllocation
        assertEquals(30_000L, updatedAllocation.goalCents)
        val notice = updatedAllocation.notice
        assertNotNull(notice)
        assertEquals(36_000L, notice!!.previousCents)
        assertEquals(30_000L, notice.newCents)
        assertEquals("fixed_up", notice.reasonCode)
        assertFalse(notice.acknowledged)
    }

    @Test
    fun `5 apagar conta fixa nunca reduz meta mesmo ao salvar novamente`() {
        val fixedBill = FixedBill(
            id = "fb-moradia",
            nome = "Condomínio",
            categoria = "Moradia",
            valor = BigDecimal("1410.00"),
            diaVencimento = 10,
            formaPagamento = "Boleto",
            inicioYm = ""
        )
        store.updateSettings(
            AppSettings(
                salarioDia01 = BigDecimal("3000.00"),
                salarioDia15 = BigDecimal.ZERO,
                mensalUnico = true
            )
        )
        store.upsertFixedBill(fixedBill)

        val allocation = CategoryBudgetAllocation(
            goalCents = 50_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(45_000L),
                "Transporte" to BudgetItemPlan(15_000L),
                "Saúde" to BudgetItemPlan(9_000L),
                "Lazer e Assinaturas" to BudgetItemPlan(18_000L),
                "Compras e Pessoal" to BudgetItemPlan(20_000L),
                "Outros" to BudgetItemPlan(16_000L)
            )
        )
        store.updateBudgetAllocation(allocation)

        store.deleteFixedBill("fb-moradia")
        assertEquals(50_000L, store.state.value.settings.budgetAllocation.goalCents)
        assertNull(store.state.value.settings.budgetAllocation.notice)

        store.updateBudgetAllocation(store.state.value.settings.budgetAllocation)
        store.updateSettings(store.state.value.settings)
        assertEquals(50_000L, store.state.value.settings.budgetAllocation.goalCents)
        assertNull(store.state.value.settings.budgetAllocation.notice)
    }

    @Test
    fun `6 queda de salario que causa excesso reduz metas com motivo income_down`() {
        val allocation = CategoryBudgetAllocation(
            goalCents = 50_000L,
            items = mapOf(
                "Alimentação" to BudgetItemPlan(230_000L)
            )
        )
        store.updateSettings(
            AppSettings(
                salarioDia01 = BigDecimal("3000.00"),
                salarioDia15 = BigDecimal.ZERO,
                budgetAllocation = allocation,
                mensalUnico = true
            )
        )

        store.updateSettings(
            store.state.value.settings.copy(salarioDia01 = BigDecimal("2600.00"))
        )

        val updated = store.state.value.settings.budgetAllocation
        assertEquals(30_000L, updated.goalCents)
        val notice = updated.notice
        assertNotNull(notice)
        assertEquals(50_000L, notice!!.previousCents)
        assertEquals(30_000L, notice.newCents)
        assertEquals("income_down", notice.reasonCode)
        assertFalse(notice.acknowledged)
    }

    @Test
    fun `7 acknowledgeBudgetNotice marca acknowledged como true`() {
        val allocation = CategoryBudgetAllocation(
            goalCents = 30_000L,
            notice = BudgetNotice(
                kindCode = "goal_reduced",
                previousCents = 36_000L,
                newCents = 30_000L,
                deltaCents = 6_000L,
                reasonCode = "fixed_up",
                acknowledged = false
            )
        )
        store.updateBudgetAllocation(allocation)
        assertFalse(store.state.value.settings.budgetAllocation.notice!!.acknowledged)

        store.acknowledgeBudgetNotice()

        val notice = store.state.value.settings.budgetAllocation.notice
        assertNotNull(notice)
        assertTrue(notice!!.acknowledged)
        assertEquals(36_000L, notice.previousCents)
        assertEquals(30_000L, notice.newCents)
        assertEquals("fixed_up", notice.reasonCode)
    }

    @Test
    fun `8 primeiro uso grava JSON v2 valido e alocacao vazia no banco`() {
        FinanceDbHelper(context).use { helper ->
            helper.readableDatabase.rawQuery(
                "SELECT budget_allocation_json FROM settings WHERE id = 1",
                null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                val rawJson = cursor.getString(0)
                assertNotNull(rawJson)
                assertTrue(rawJson.isNotBlank())

                val jsonObj = JSONObject(rawJson)
                assertEquals(2, jsonObj.getInt("v"))

                val parsed = CategoryBudgetAllocation.fromJsonString(rawJson)
                assertFalse(parsed.isLegacy)
                assertTrue(parsed.isEmpty)
            }
        }

        val stateAllocation = store.state.value.settings.budgetAllocation
        assertFalse(stateAllocation.isLegacy)
        assertTrue(stateAllocation.isEmpty)
    }

    @Test
    fun `9 loadAll converte JSON antigo uma unica vez e regrava banco em v2`() {
        closeStoreResources()
        resetStoreSingleton()

        val legacyJson = """{"categories":{"Alimentação":20,"Transporte":10},"goalsPct":20}"""
        FinanceDbHelper(context).use { helper ->
            helper.writableDatabase.update(
                "settings",
                ContentValues().apply {
                    put("salario_01_cents", 300_000L)
                    put("salario_15_cents", 0L)
                    put("mensal_unico", 1)
                    put("budget_allocation_json", legacyJson)
                },
                "id = 1",
                null
            )
        }

        // Primeira leitura via loadAll(): converte v1 -> v2 e regrava no SQLite
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)

        val firstAllocation = store.state.value.settings.budgetAllocation
        assertFalse(firstAllocation.isLegacy)
        assertEquals(60_000L, firstAllocation.goalCents)
        assertEquals(60_000L, firstAllocation.plannedCentsFor("Alimentação"))
        assertEquals(30_000L, firstAllocation.plannedCentsFor("Transporte"))

        FinanceDbHelper(context).use { helper ->
            helper.readableDatabase.rawQuery(
                "SELECT budget_allocation_json FROM settings WHERE id = 1",
                null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                val dbJson = JSONObject(cursor.getString(0))
                assertEquals(2, dbJson.getInt("v"))
                assertEquals(60_000L, dbJson.getLong("goalCents"))
            }
        }

        // Altera salário direto no banco sem tocar no JSON (já em v2) e força segunda leitura
        closeStoreResources()
        resetStoreSingleton()
        FinanceDbHelper(context).use { helper ->
            helper.writableDatabase.update(
                "settings",
                ContentValues().apply {
                    put("salario_01_cents", 500_000L)
                },
                "id = 1",
                null
            )
        }

        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)

        // Segunda leitura não recalcula percentuais sobre o novo salário porque o banco já está em v2
        val secondAllocation = store.state.value.settings.budgetAllocation
        assertFalse(secondAllocation.isLegacy)
        assertEquals(60_000L, secondAllocation.goalCents)
        assertEquals(60_000L, secondAllocation.plannedCentsFor("Alimentação"))
        assertEquals(30_000L, secondAllocation.plannedCentsFor("Transporte"))
    }

    @Test
    fun `10 FinanceDbHelper permanece na versao atual e splitFixedBillFromMonth preserva meses passados`() {
        FinanceDbHelper(context).use { helper ->
            assertEquals(20, FinanceDbHelper.DATABASE_VERSION)
            assertEquals(FinanceDbHelper.DATABASE_VERSION, helper.readableDatabase.version)
        }

        val aluguelAntigo = com.financasquinzenal.app.domain.model.FixedBill(
            id = "fb-aluguel",
            nome = "Aluguel",
            categoria = "Moradia",
            valor = java.math.BigDecimal("1200.00"),
            diaVencimento = 10,
            formaPagamento = "Pix",
            inicioYm = "2026-01"
        )
        store.upsertFixedBill(aluguelAntigo)
        store.toggleFixedBillPaid(java.time.YearMonth.of(2026, 11), "fb-aluguel")
        flushStoreIo()

        val reajustado = aluguelAntigo.copy(valor = java.math.BigDecimal("1400.00"))
        store.splitFixedBillFromMonth("fb-aluguel", reajustado, java.time.YearMonth.of(2026, 12))
        flushStoreIo()

        val curState = store.state.value
        val activeNov = com.financasquinzenal.app.domain.rules.activeFixedBillsOf(
            java.time.YearMonth.of(2026, 11),
            curState,
            emptyList(),
            java.time.YearMonth.of(2026, 12)
        )
        val activeDez = com.financasquinzenal.app.domain.rules.activeFixedBillsOf(
            java.time.YearMonth.of(2026, 12),
            curState,
            emptyList(),
            java.time.YearMonth.of(2026, 12)
        )
        assertEquals(1, activeNov.size)
        assertEquals(java.math.BigDecimal("1200.00"), activeNov.first().valor)
        assertEquals(1, activeDez.size)
        assertEquals(java.math.BigDecimal("1400.00"), activeDez.first().valor)
    }
}