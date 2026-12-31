package com.financasquinzenal.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.ui.screens.ajustes.shouldPersistAjustesOnExit
import com.financasquinzenal.app.ui.screens.lancamentos.parseAndNormalizeYearMonthInput
import java.math.BigDecimal
import java.time.YearMonth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PersistenceEtapa02Test {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun flushStoreIo(target: FinanceStore = store) {
        val scopeField = FinanceStore::class.java.getDeclaredField("ioScope").apply {
            isAccessible = true
        }
        val scope = scopeField.get(target) as CoroutineScope
        val job = scope.coroutineContext[Job]!!
        runBlocking {
            withTimeoutOrNull(30_000L) {
                while (true) {
                    val activeChildren = job.children.filter { it.isActive }.toList()
                    if (activeChildren.isEmpty()) break
                    activeChildren.joinAll()
                }
            }
        }
    }

    private fun resetStoreSingleton(deleteDb: Boolean = true) {
        if (::store.isInitialized) {
            runCatching { flushStoreIo(store) }
            runCatching {
                val scopeField = FinanceStore::class.java.getDeclaredField("ioScope").apply {
                    isAccessible = true
                }
                (scopeField.get(store) as CoroutineScope).cancel()
            }
            runCatching {
                val helperField = FinanceStore::class.java.getDeclaredField("helper").apply {
                    isAccessible = true
                }
                (helperField.get(store) as FinanceDbHelper).close()
            }
        }
        val instanceField = FinanceStore::class.java.getDeclaredField("INSTANCE").apply {
            isAccessible = true
        }
        instanceField.set(null, null)
        if (deleteDb) {
            context.deleteDatabase("financas_quinzenal_v2.db")
            java.io.File(context.noBackupFilesDir, "auto_backups").deleteRecursively()
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetStoreSingleton(deleteDb = true)
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded() }
    }

    @After
    fun tearDown() {
        resetStoreSingleton(deleteDb = false)
    }

    // =========================================================================
    // DAT-01 — Restauração atômica pós-commit no SQLite
    // =========================================================================

    @Test
    fun `DAT-01 restoreBackupJson so retorna true apos commit efetivo no SQLite`() {
        store.upsertTransaction(
            TransactionItem(
                id = "tx-commit",
                tipo = TransactionType.INCOME,
                nome = "Salário",
                valor = BigDecimal("5000.00"),
                categoria = "Salário",
                dataIso = "2026-12-01",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        flushStoreIo()
        val exported = store.exportBackupJson()

        val emptyBackup = """{"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[],"goalLedger":[],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}}"""
        assertTrue(store.restoreBackupJson(emptyBackup))

        // Sem chamar flushStoreIo(): banco já deve estar vazio imediatamente após o retorno
        FinanceDbHelper(context).readableDatabase.rawQuery("SELECT COUNT(*) FROM transactions", null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }

        // Restaura via API suspensa e valida commit imediato no SQLite sem flush extra
        val ok = runBlocking { store.restoreBackupJsonSuspending(exported) }
        assertTrue(ok)
        FinanceDbHelper(context).readableDatabase.rawQuery("SELECT id, valor_cents FROM transactions", null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("tx-commit", c.getString(0))
            assertEquals(500000L, c.getLong(1))
        }
    }

    @Test
    fun `DAT-01 e DAT-08 restoreBackupJson rejeita budgetAllocationJson corrompido sem alterar banco`() {
        store.upsertTransaction(
            TransactionItem(
                id = "tx-keep",
                tipo = TransactionType.EXPENSE,
                nome = "Mercado",
                valor = BigDecimal("120.00"),
                categoria = "Alimentação",
                dataIso = "2026-12-02",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        flushStoreIo()

        val brokenAllocJson = JSONObject(store.exportBackupJson()).apply {
            getJSONObject("settings").put("budgetAllocationJson", "{json_quebrado")
        }.toString()

        assertFalse(store.restoreBackupJson(brokenAllocJson))
        assertEquals(1, store.state.value.transactions.size)
        assertEquals("tx-keep", store.state.value.transactions.first().id)
    }

    // =========================================================================
    // DAT-02 — Guarda de saída em AjustesBottomSheet
    // =========================================================================

    @Test
    fun `DAT-02 shouldPersistAjustesOnExit nunca sobrescreve backup restaurado quando isDirty e falso`() {
        val antigo = AppSettings(salarioDia01 = BigDecimal("2000.00"), lembreteMinuto = 30)
        val restaurado = AppSettings(salarioDia01 = BigDecimal("4500.00"), lembreteMinuto = 15)

        assertFalse(shouldPersistAjustesOnExit(isDirty = false, candidate = antigo, persisted = restaurado))
        assertFalse(shouldPersistAjustesOnExit(isDirty = true, candidate = restaurado, persisted = restaurado))
        assertTrue(shouldPersistAjustesOnExit(isDirty = true, candidate = antigo, persisted = restaurado))
    }

    // =========================================================================
    // DAT-03 — Rollback de memória quando gravação SQLite falha
    // =========================================================================

    @Test
    fun `DAT-03 falha de gravacao no SQLite reverte estado em memoria para manter paridade com o banco`() {
        val db = FinanceDbHelper(context).writableDatabase
        db.execSQL(
            """
            CREATE TRIGGER trg_fail_tx_insert
            BEFORE INSERT ON transactions
            WHEN NEW.id = 'tx-fail'
            BEGIN
                SELECT RAISE(ABORT, 'simulated sqlite write error');
            END
            """.trimIndent()
        )
        try {
            store.upsertTransaction(
                TransactionItem(
                    id = "tx-fail",
                    tipo = TransactionType.EXPENSE,
                    nome = "Falha Simulada",
                    valor = BigDecimal("99.00"),
                    categoria = "Outros",
                    dataIso = "2026-12-10",
                    formaPagamento = "Pix",
                    status = PaymentStatus.PAID_OR_RECEIVED
                )
            )
            flushStoreIo()

            assertTrue(
                "Transação não gravada no SQLite deve ser revertida da memória",
                store.state.value.transactions.none { it.id == "tx-fail" }
            )
        } finally {
            db.execSQL("DROP TRIGGER IF EXISTS trg_fail_tx_insert")
            db.close()
        }
    }

    // =========================================================================
    // DAT-04 — Auto-snapshot de fatura deve gravar estado pré-pagamento
    // =========================================================================

    @Test
    fun `DAT-04 restoreLastAutoSnapshot desfaz pagamento de fatura devolvendo itens para PENDING`() {
        val alvo = YearMonth.of(2026, 12)
        store.upsertTransactionsBatch(
            listOf(
                TransactionItem("cc-1", TransactionType.EXPENSE, "Farmácia", BigDecimal("85.00"), "Saúde", "2026-12-03", "Crédito", PaymentStatus.PENDING, faturaYm = "2026-12"),
                TransactionItem("cc-2", TransactionType.EXPENSE, "Padaria", BigDecimal("45.00"), "Alimentação", "2026-12-04", "Crédito", PaymentStatus.PENDING, faturaYm = "2026-12")
            )
        )
        flushStoreIo()

        val pagas = store.payCreditInvoiceForMonth(alvo)
        flushStoreIo()
        assertEquals(2, pagas.size)
        assertTrue(store.state.value.transactions.all { it.status == PaymentStatus.PAID_OR_RECEIVED })
        assertTrue(store.hasAutoSnapshot())

        assertTrue(store.restoreLastAutoSnapshot())
        assertEquals(2, store.state.value.transactions.size)
        assertTrue(
            "Snapshot pré-fatura deve devolver transações para PENDING",
            store.state.value.transactions.all { it.status == PaymentStatus.PENDING }
        )

        FinanceDbHelper(context).readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM transactions WHERE status = ?",
            arrayOf(PaymentStatus.PENDING.code)
        ).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(2, c.getInt(0))
        }
    }

    // =========================================================================
    // DAT-05 — Validação de inicioYm em FixedBillEditorDialog e FinanceStore
    // =========================================================================

    @Test
    fun `DAT-05 parseAndNormalizeYearMonthInput valida formatos e rejeita entradas invalidas`() {
        assertEquals("", parseAndNormalizeYearMonthInput(""))
        assertEquals("", parseAndNormalizeYearMonthInput("   "))
        assertEquals("2026-12", parseAndNormalizeYearMonthInput("2026-12"))
        assertEquals("2026-12", parseAndNormalizeYearMonthInput("12/2026"))
        assertEquals("2027-03", parseAndNormalizeYearMonthInput("3/2027"))

        assertNull(parseAndNormalizeYearMonthInput("2026-13"))
        assertNull(parseAndNormalizeYearMonthInput("13/2026"))
        assertNull(parseAndNormalizeYearMonthInput("00/2026"))
        assertNull(parseAndNormalizeYearMonthInput("dezembro"))
    }

    @Test
    fun `DAT-05 FinanceStore sanitiza inicioYm invalido preservando restauracao de backups futuros`() {
        store.upsertFixedBill(
            FixedBill("fb-bad", "Internet", "Moradia", BigDecimal("120.00"), 10, "Pix", inicioYm = "12/2026")
        )
        flushStoreIo()

        assertEquals("", store.state.value.fixedBills.first { it.id == "fb-bad" }.inicioYm)
        val exported = store.exportBackupJson()
        assertTrue("Backup exportado após sanitização deve restaurar sem erro", store.restoreBackupJson(exported))
    }

    // =========================================================================
    // DAT-06 — deleteFixedBill limpa paidFixedKeys e backup filtra órfãs
    // =========================================================================

    @Test
    fun `DAT-06 deleteFixedBill remove chaves pagas orfas da memoria e do SQLite`() {
        store.upsertFixedBill(FixedBill("fb-a", "Luz", "Moradia", BigDecimal("180.00"), 10, "Pix"))
        store.upsertFixedBill(FixedBill("fb-b", "Água", "Moradia", BigDecimal("90.00"), 15, "Pix"))
        store.toggleFixedBillPaid(YearMonth.of(2026, 11), "fb-a")
        store.toggleFixedBillPaid(YearMonth.of(2026, 12), "fb-a")
        store.toggleFixedBillPaid(YearMonth.of(2026, 12), "fb-b")
        flushStoreIo()

        store.deleteFixedBill("fb-a")
        flushStoreIo()

        assertEquals(setOf("2026-12|fb-b"), store.state.value.paidFixedKeys)

        val keysInDb = mutableSetOf<String>()
        FinanceDbHelper(context).readableDatabase.rawQuery("SELECT payment_key FROM fixed_bill_payments", null).use { c ->
            while (c.moveToNext()) keysInDb.add(c.getString(0))
        }
        assertEquals(setOf("2026-12|fb-b"), keysInDb)
    }

    @Test
    fun `DAT-06 restoreBackupJson filtra paidFixedKeys orfas mantendo compatibilidade com backups antigos`() {
        val legacyBackupWithOrphan = """
            {
              "fixedBills": [
                {"id":"fb-valida","nome":"Aluguel","categoria":"Moradia","valorCents":150000,"diaVencimento":5,"formaPagamento":"Pix","inicioYm":"2026-01"}
              ],
              "paidFixedKeys": ["2026-12|fb-valida", "2026-12|fb-excluida-antiga"],
              "transactions": [],
              "goals": [],
              "goalLedger": [],
              "settings": {"salarioDia01Cents":300000,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}
            }
        """.trimIndent()

        assertTrue(store.restoreBackupJson(legacyBackupWithOrphan))
        assertEquals(setOf("2026-12|fb-valida"), store.state.value.paidFixedKeys)
    }

    // =========================================================================
    // DAT-07 — Cold-start race condition sem perda de mutações precoces
    // =========================================================================

    @Test
    fun `DAT-07 mutacoes disparadas antes do termino do loadAll inicial nao sao sobrescritas`() {
        resetStoreSingleton(deleteDb = true)
        // Cria instância SEM chamar awaitLoaded() para simular cold-start concorrente
        store = FinanceStore.getInstance(context)

        val goal = GoalItem("g-race", "Reserva", BigDecimal("5000.00"), isDivida = false)
        store.upsertGoal(goal)
        store.addGoalMovement("g-race", BigDecimal("400.00"), "Aporte 1")
        store.addGoalMovement("g-race", BigDecimal("600.00"), "Aporte 2")
        flushStoreIo()

        assertEquals(1, store.state.value.goals.size)
        assertEquals(2, store.state.value.goalLedger.count { it.goalId == "g-race" })
        assertFalse(store.state.value.isLoading)
    }

    // =========================================================================
    // DAT-08 — Migração v1->v11 idempotente e helpers sem conversão silenciosa
    // =========================================================================

    @Test
    fun `DAT-08 migracao de banco v1 para v11 adiciona todas as colunas e indices corretamente`() {
        resetStoreSingleton(deleteDb = true)
        val dbFile = context.getDatabasePath("financas_quinzenal_v2.db")
        dbFile.parentFile?.mkdirs()

        val v1Db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            v1Db.execSQL("CREATE TABLE fixed_bills (id TEXT PRIMARY KEY, nome TEXT NOT NULL, categoria TEXT NOT NULL, valor_cents INTEGER NOT NULL, dia_vencimento INTEGER NOT NULL, forma_pagamento TEXT NOT NULL)")
            v1Db.execSQL("CREATE TABLE fixed_bill_payments (payment_key TEXT PRIMARY KEY)")
            v1Db.execSQL("CREATE TABLE transactions (id TEXT PRIMARY KEY, tipo TEXT NOT NULL, nome TEXT NOT NULL, valor_cents INTEGER NOT NULL, categoria TEXT NOT NULL, data_iso TEXT NOT NULL, forma_pagamento TEXT NOT NULL, status TEXT NOT NULL)")
            v1Db.execSQL("CREATE TABLE goals (id TEXT PRIMARY KEY, nome TEXT NOT NULL, meta_cents INTEGER NOT NULL, is_divida INTEGER NOT NULL)")
            v1Db.execSQL("CREATE TABLE goal_ledger (id TEXT PRIMARY KEY, goal_id TEXT NOT NULL, valor_cents INTEGER NOT NULL, data_iso TEXT NOT NULL, observacao TEXT NOT NULL)")
            v1Db.execSQL("CREATE TABLE settings (id INTEGER PRIMARY KEY, salario_01_cents INTEGER NOT NULL, salario_15_cents INTEGER NOT NULL, teto_variavel_cents INTEGER NOT NULL, colchao_cents INTEGER NOT NULL, colchao_meses TEXT NOT NULL, ocultar_saldos INTEGER NOT NULL)")
            v1Db.execSQL("INSERT INTO settings VALUES (1, 300000, 0, 100000, 0, '', 0)")
            v1Db.execSQL("PRAGMA user_version = 1")
        } finally {
            v1Db.close()
        }

        val helper = FinanceDbHelper(context)
        try {
            val db = helper.writableDatabase
            assertEquals(FinanceDbHelper.DATABASE_VERSION, db.version)
            val cols = mutableSetOf<String>()
            db.rawQuery("PRAGMA table_info(settings)", null).use { c ->
                val idx = c.getColumnIndex("name")
                while (c.moveToNext()) cols.add(c.getString(idx))
            }
            assertTrue(cols.contains("budget_allocation_json"))
            assertTrue(cols.contains("biometric_lock_enabled"))
            assertTrue(cols.contains("theme_mode"))
            assertTrue(cols.contains("onboarding_completed"))
            assertTrue(cols.contains("mensal_unico"))
        } finally {
            helper.close()
        }
    }

    @Test
    fun `DAT-08 effectiveYearMonthOrNull e fromJsonStringOrNull sinalizam dados invalidos`() {
        val txInvalida = TransactionItem(
            id = "bad-date",
            tipo = TransactionType.EXPENSE,
            nome = "Teste",
            valor = BigDecimal("10.00"),
            categoria = "Outros",
            dataIso = "data-invalida",
            formaPagamento = "Pix",
            status = PaymentStatus.PAID_OR_RECEIVED
        )
        assertNull(txInvalida.effectiveYearMonthOrNull())
        assertNull(CategoryBudgetAllocation.fromJsonStringOrNull("{malformado"))
    }

    // =========================================================================
    // DAT-09 — Paridade de ordenação entre memória, restore e recarga do SQLite
    // =========================================================================

    @Test
    fun `DAT-09 ordenacao de lancamentos na mesma data permanece identica apos backup restore e reinicio`() {
        val batch = listOf(
            TransactionItem("t-1", TransactionType.EXPENSE, "Primeiro", BigDecimal("10.00"), "Outros", "2026-12-10", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t-2", TransactionType.EXPENSE, "Segundo", BigDecimal("20.00"), "Outros", "2026-12-10", "Pix", PaymentStatus.PAID_OR_RECEIVED),
            TransactionItem("t-3", TransactionType.EXPENSE, "Terceiro", BigDecimal("30.00"), "Outros", "2026-12-10", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )
        store.upsertTransactionsBatch(batch)
        flushStoreIo()

        val orderInMemory = store.state.value.transactions.map { it.id }
        assertEquals(listOf("t-1", "t-2", "t-3"), orderInMemory)

        // Exporta e restaura backup
        val json = store.exportBackupJson()
        assertTrue(store.restoreBackupJson(json))
        assertEquals(orderInMemory, store.state.value.transactions.map { it.id })

        // Simula reinício completo do app recarregando do SQLite
        resetStoreSingleton(deleteDb = false)
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded() }

        assertEquals(orderInMemory, store.state.value.transactions.map { it.id })
    }
}
