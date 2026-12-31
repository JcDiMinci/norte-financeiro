package com.financasquinzenal.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.calculateCreditLimitUsage
import com.financasquinzenal.app.domain.rules.calculateFutureInstallmentsCommitment
import com.financasquinzenal.app.domain.rules.describeCreditCardCycleStatus
import java.math.BigDecimal
import java.time.LocalDate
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
class CreditCardBlocoBAndLimitTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun closeCurrentStore() {
        if (::store.isInitialized) {
            runCatching {
                val scopeField = FinanceStore::class.java.getDeclaredField("ioScope").apply { isAccessible = true }
                val scope = scopeField.get(store) as CoroutineScope
                val job = scope.coroutineContext[Job]!!
                runBlocking {
                    withTimeoutOrNull(15_000L) {
                        job.children.toList().joinAll()
                    }
                }
                scope.cancel()
            }
            runCatching {
                val helperField = FinanceStore::class.java.getDeclaredField("helper").apply { isAccessible = true }
                (helperField.get(store) as FinanceDbHelper).close()
            }
        }
        val instanceField = FinanceStore::class.java.getDeclaredField("INSTANCE").apply { isAccessible = true }
        instanceField.set(null, null)
    }

    private fun resetStore() {
        closeCurrentStore()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
    }

    private fun reopenStoreKeepingDatabase(): FinanceStore {
        closeCurrentStore()
        val reopened = FinanceStore.getInstance(context)
        store = reopened
        runBlocking { reopened.awaitLoaded(30_000L) }
        return reopened
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        resetStore()
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }
    }

    @After
    fun tearDown() {
        resetStore()
    }

    @Test
    fun `describeCreditCardCycleStatus cobre fechamento menor e maior que vencimento`() {
        val cardSameMonth = CreditCard(id = "c1", nome = "Nubank", diaFechamento = 8, diaVencimento = 15)
        val ym = YearMonth.of(2026, 12)

        val openStatus = describeCreditCardCycleStatus(cardSameMonth, ym, hasPendingItems = true, today = LocalDate.of(2026, 12, 3))
        assertTrue(openStatus.isOpen)
        assertFalse(openStatus.isOverdue)
        assertEquals("Fatura aberta · fecha em 5 dias", openStatus.label)

        val closedStatus = describeCreditCardCycleStatus(cardSameMonth, ym, hasPendingItems = true, today = LocalDate.of(2026, 12, 10))
        assertFalse(closedStatus.isOpen)
        assertFalse(closedStatus.isOverdue)
        assertEquals("Fatura fechada · vence em 5 dias", closedStatus.label)

        val dueToday = describeCreditCardCycleStatus(cardSameMonth, ym, hasPendingItems = true, today = LocalDate.of(2026, 12, 15))
        assertFalse(dueToday.isOpen)
        assertEquals("Fatura fechada · vence hoje", dueToday.label)

        val overdue = describeCreditCardCycleStatus(cardSameMonth, ym, hasPendingItems = true, today = LocalDate.of(2026, 12, 20))
        assertTrue(overdue.isOverdue)
        assertEquals("Vencida · venceu dia 15", overdue.label)

        val paidAfterDue = describeCreditCardCycleStatus(cardSameMonth, ym, hasPendingItems = false, today = LocalDate.of(2026, 12, 20))
        assertFalse(paidAfterDue.isOverdue)
        assertEquals("Ciclo encerrado · venc. dia 15", paidAfterDue.label)

        // Fecha dia 25 do mes anterior e vence dia 5 do mes atual
        val cardCrossMonth = CreditCard(id = "c2", nome = "Itaú", diaFechamento = 25, diaVencimento = 5)
        val crossOpen = describeCreditCardCycleStatus(cardCrossMonth, YearMonth.of(2027, 1), hasPendingItems = true, today = LocalDate.of(2026, 12, 24))
        assertTrue(crossOpen.isOpen)
        assertEquals("Fatura aberta · fecha em 1 dia", crossOpen.label)

        val crossClosed = describeCreditCardCycleStatus(cardCrossMonth, YearMonth.of(2027, 1), hasPendingItems = true, today = LocalDate.of(2026, 12, 27))
        assertFalse(crossClosed.isOpen)
        assertEquals("Fatura fechada · vence em 9 dias", crossClosed.label)
    }

    @Test
    fun `calculateFutureInstallmentsCommitment soma apenas parcelas futuras pendentes e filtra por cartao`() {
        val cardA = CreditCard(id = "c-a", nome = "Nubank", diaFechamento = 8, diaVencimento = 15, isDefault = true)
        val cardB = CreditCard(id = "c-b", nome = "PicPay", diaFechamento = 4, diaVencimento = 10)
        store.upsertCreditCard(cardA)
        store.upsertCreditCard(cardB)

        val txs = listOf(
            // Atual (ignorar)
            TransactionItem("t1", TransactionType.EXPENSE, "TV (1/3)", BigDecimal("100.00"), "Compras e Pessoal", "2026-12-01", "Crédito", PaymentStatus.PENDING, "2026-12", 15, "grp1", "c-a"),
            // Futura pendente cardA
            TransactionItem("t2", TransactionType.EXPENSE, "TV (2/3)", BigDecimal("100.00"), "Compras e Pessoal", "2026-12-01", "Crédito", PaymentStatus.PENDING, "2027-01", 15, "grp1", "c-a"),
            // Futura pendente cardA
            TransactionItem("t3", TransactionType.EXPENSE, "TV (3/3)", BigDecimal("100.00"), "Compras e Pessoal", "2026-12-01", "Crédito", PaymentStatus.PENDING, "2027-02", 15, "grp1", "c-a"),
            // Futura ja paga (ignorar)
            TransactionItem("t4", TransactionType.EXPENSE, "Fone (2/2)", BigDecimal("50.00"), "Compras e Pessoal", "2026-12-01", "Crédito", PaymentStatus.PAID_OR_RECEIVED, "2027-01", 15, "grp2", "c-a"),
            // Futura avulsa sem installmentGroupId (ignorar)
            TransactionItem("t5", TransactionType.EXPENSE, "Avulsa", BigDecimal("40.00"), "Outros", "2026-12-20", "Crédito", PaymentStatus.PENDING, "2027-01", 15, "", "c-a"),
            // Futura pendente cardB
            TransactionItem("t6", TransactionType.EXPENSE, "Sofá (2/4)", BigDecimal("250.00"), "Moradia", "2026-12-01", "Crédito", PaymentStatus.PENDING, "2027-03", 10, "grp3", "c-b")
        )
        store.upsertTransactionsBatch(txs)

        val state = store.state.value
        val ym = YearMonth.of(2026, 12)
        val allSummary = calculateFutureInstallmentsCommitment(ym, state, selectedCardId = null)
        assertEquals(3, allSummary.count)
        assertEquals(BigDecimal("450.00"), allSummary.total)
        assertEquals(YearMonth.of(2027, 3), allSummary.lastMonth)

        val cardASummary = calculateFutureInstallmentsCommitment(ym, state, selectedCardId = "c-a")
        assertEquals(2, cardASummary.count)
        assertEquals(BigDecimal("200.00"), cardASummary.total)
        assertEquals(YearMonth.of(2027, 2), cardASummary.lastMonth)
    }

    @Test
    fun `calculateCreditLimitUsage soma pendentes e fixas e retorna null sem limite`() {
        val ym = YearMonth.of(2026, 12)
        val cardSemLimite = CreditCard(id = "c0", nome = "SemLimite", diaFechamento = 8, diaVencimento = 15, isDefault = true, limite = BigDecimal.ZERO)
        store.upsertCreditCard(cardSemLimite)
        assertNull(calculateCreditLimitUsage(ym, store.state.value, "c0"))

        val card = CreditCard(id = "c1", nome = "Nubank", diaFechamento = 8, diaVencimento = 15, isDefault = true, limite = BigDecimal("1000.00"))
        store.upsertCreditCard(card)

        store.upsertTransactionsBatch(
            listOf(
                TransactionItem("t1", TransactionType.EXPENSE, "Compra", BigDecimal("600.00"), "Outros", "2026-12-01", "Crédito", PaymentStatus.PENDING, "2026-12", 15, "g1", "c1"),
                TransactionItem("t2", TransactionType.EXPENSE, "Parcela futura", BigDecimal("250.00"), "Outros", "2026-12-01", "Crédito", PaymentStatus.PENDING, "2027-01", 15, "g1", "c1"),
                TransactionItem("t3", TransactionType.EXPENSE, "Paga", BigDecimal("300.00"), "Outros", "2026-11-01", "Crédito", PaymentStatus.PAID_OR_RECEIVED, "2026-11", 15, "", "c1")
            )
        )
        store.upsertFixedBill(
            FixedBill("b1", "Streaming", "Lazer e Assinaturas", BigDecimal("50.00"), 15, "Crédito", "2026-12", "", "c1")
        )

        val usage = calculateCreditLimitUsage(ym, store.state.value, "c1")
        assertNotNull(usage)
        assertEquals(BigDecimal("1000.00"), usage!!.limitTotal)
        assertEquals(BigDecimal("900.00"), usage.used)
        assertEquals(BigDecimal("100.00"), usage.available)
        assertEquals(BigDecimal("0.00"), usage.exceededBy)
        assertEquals(90, usage.percentUsed)
        assertFalse(usage.isExceeded)

        // Estouro do limite
        store.upsertTransaction(
            TransactionItem("t4", TransactionType.EXPENSE, "Extra", BigDecimal("250.00"), "Outros", "2026-12-02", "Crédito", PaymentStatus.PENDING, "2026-12", 15, "", "c1")
        )
        val exceeded = calculateCreditLimitUsage(ym, store.state.value, "c1")!!
        assertTrue(exceeded.isExceeded)
        assertEquals(BigDecimal("1150.00"), exceeded.used)
        assertEquals(BigDecimal("0.00"), exceeded.available)
        assertEquals(BigDecimal("150.00"), exceeded.exceededBy)
        assertEquals(115, exceeded.percentUsed)
    }

    @Test
    fun `limite do cartao persiste no SQLite e no backup JSON incluindo compatibilidade com backup antigo`() {
        val card = CreditCard(
            id = "card-nu",
            nome = "Nubank",
            diaFechamento = 8,
            diaVencimento = 15,
            isDefault = true,
            limite = BigDecimal("4500.50")
        )
        store.upsertCreditCard(card)

        val reopened = reopenStoreKeepingDatabase()
        assertEquals(BigDecimal("4500.50"), reopened.state.value.creditCards.first { it.id == "card-nu" }.limite)

        val json = reopened.exportBackupJson()
        val parsed = JSONObject(json)
        val cardsArr = parsed.getJSONArray("creditCards")
        var found = false
        for (i in 0 until cardsArr.length()) {
            val obj = cardsArr.getJSONObject(i)
            if (obj.getString("id") == "card-nu") {
                assertEquals(450050L, obj.getLong("limiteCents"))
                found = true
            }
        }
        assertTrue(found)

        // Restaura backup atual
        assertTrue(reopened.restoreBackupJson(json))
        assertEquals(BigDecimal("4500.50"), reopened.state.value.creditCards.first { it.id == "card-nu" }.limite)

        // Simula backup antigo sem campo limiteCents
        for (i in 0 until cardsArr.length()) {
            cardsArr.getJSONObject(i).remove("limiteCents")
        }
        assertTrue(reopened.restoreBackupJson(parsed.toString()))
        assertEquals(BigDecimal("0.00"), reopened.state.value.creditCards.first { it.id == "card-nu" }.limite)
    }

    @Test
    fun `migracao SQLite v18 para v19 adiciona coluna limite_cents com default 0`() {
        closeCurrentStore()
        val dbFile = context.getDatabasePath(FinanceDbHelper.DATABASE_NAME)
        dbFile.parentFile?.mkdirs()
        if (dbFile.exists()) dbFile.delete()

        val legacyDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            legacyDb.execSQL(
                """
                CREATE TABLE credit_cards (
                    id TEXT PRIMARY KEY,
                    nome TEXT NOT NULL,
                    dia_fechamento INTEGER NOT NULL,
                    dia_vencimento INTEGER NOT NULL,
                    is_default INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            legacyDb.execSQL(
                "INSERT INTO credit_cards (id, nome, dia_fechamento, dia_vencimento, is_default) VALUES ('legacy-c1', 'Inter', 5, 12, 1)"
            )
            legacyDb.execSQL(
                "CREATE TABLE fixed_bills (id TEXT PRIMARY KEY, nome TEXT NOT NULL, categoria TEXT NOT NULL, valor_cents INTEGER NOT NULL, dia_vencimento INTEGER NOT NULL, forma_pagamento TEXT NOT NULL, inicio_ym TEXT NOT NULL DEFAULT '', fim_ym TEXT NOT NULL DEFAULT '', card_id TEXT NOT NULL DEFAULT '')"
            )
            legacyDb.execSQL(
                "CREATE TABLE fixed_bill_payments (payment_key TEXT PRIMARY KEY, bill_id TEXT NOT NULL)"
            )
            legacyDb.execSQL(
                "CREATE TABLE transactions (id TEXT PRIMARY KEY, tipo TEXT NOT NULL, nome TEXT NOT NULL, valor_cents INTEGER NOT NULL, categoria TEXT NOT NULL, data_iso TEXT NOT NULL, forma_pagamento TEXT NOT NULL, status TEXT NOT NULL, fatura_ym TEXT NOT NULL DEFAULT '', fatura_dia INTEGER NOT NULL DEFAULT 0, installment_group_id TEXT NOT NULL DEFAULT '', card_id TEXT NOT NULL DEFAULT '', observacao TEXT NOT NULL DEFAULT '')"
            )
            legacyDb.execSQL(
                "CREATE TABLE goals (id TEXT PRIMARY KEY, nome TEXT NOT NULL, meta_cents INTEGER NOT NULL, is_divida INTEGER NOT NULL)"
            )
            legacyDb.execSQL(
                "CREATE TABLE goal_ledger (id TEXT PRIMARY KEY, goal_id TEXT NOT NULL, valor_cents INTEGER NOT NULL, data_iso TEXT NOT NULL, observacao TEXT NOT NULL)"
            )
            legacyDb.execSQL(
                "CREATE TABLE fixed_incomes (id TEXT PRIMARY KEY, nome TEXT NOT NULL, categoria TEXT NOT NULL, valor_cents INTEGER NOT NULL, dia_recebimento INTEGER NOT NULL, forma_recebimento TEXT NOT NULL, inicio_ym TEXT NOT NULL DEFAULT '', fim_ym TEXT NOT NULL DEFAULT '', card_id TEXT NOT NULL DEFAULT '')"
            )
            legacyDb.execSQL(
                "CREATE TABLE fixed_income_receipts (receipt_key TEXT PRIMARY KEY, income_id TEXT NOT NULL)"
            )
            legacyDb.execSQL(
                "CREATE TABLE custom_categories (id TEXT PRIMARY KEY, nome TEXT NOT NULL, layer TEXT NOT NULL, icon_key TEXT NOT NULL)"
            )
            legacyDb.execSQL(
                "CREATE TABLE settings (id INTEGER PRIMARY KEY, salario_01_cents INTEGER NOT NULL, salario_15_cents INTEGER NOT NULL, teto_variavel_cents INTEGER NOT NULL, colchao_cents INTEGER NOT NULL, colchao_meses TEXT NOT NULL, ocultar_saldos INTEGER NOT NULL, dia_fechamento_cartao INTEGER NOT NULL DEFAULT 8, dia_vencimento_cartao INTEGER NOT NULL DEFAULT 15, lembretes_ativos INTEGER NOT NULL DEFAULT 0, lembrete_hora INTEGER NOT NULL DEFAULT 9, lembrete_minuto INTEGER NOT NULL DEFAULT 0, lembrete_dias_antecedencia INTEGER NOT NULL DEFAULT 1, budget_allocation_json TEXT NOT NULL DEFAULT '', biometric_lock_enabled INTEGER NOT NULL DEFAULT 0, theme_mode TEXT NOT NULL DEFAULT 'SISTEMA', onboarding_completed INTEGER NOT NULL DEFAULT 1, mensal_unico INTEGER NOT NULL DEFAULT 0, dia_pagamento_unico INTEGER NOT NULL DEFAULT 1, dia_pagamento_q1 INTEGER NOT NULL DEFAULT 1, dia_pagamento_q2 INTEGER NOT NULL DEFAULT 15, handled_rollover_months TEXT NOT NULL DEFAULT '', last_backup_iso TEXT NOT NULL DEFAULT '', backup_reminder_snoozed_until_iso TEXT NOT NULL DEFAULT '')"
            )
            legacyDb.execSQL(
                "INSERT INTO settings (id, salario_01_cents, salario_15_cents, teto_variavel_cents, colchao_cents, colchao_meses, ocultar_saldos) VALUES (1, 0, 0, 0, 0, '', 0)"
            )
            legacyDb.version = 18
        } finally {
            legacyDb.close()
        }

        val helper = FinanceDbHelper(context)
        try {
            val upgraded = helper.writableDatabase
            assertEquals(FinanceDbHelper.DATABASE_VERSION, upgraded.version)
            upgraded.rawQuery("SELECT id, nome, limite_cents FROM credit_cards WHERE id = 'legacy-c1'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Inter", c.getString(1))
                assertEquals(0L, c.getLong(2))
            }
        } finally {
            helper.close()
        }
    }
}
