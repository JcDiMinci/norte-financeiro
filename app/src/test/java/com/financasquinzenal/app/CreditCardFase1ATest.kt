package com.financasquinzenal.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.CreditEntryType
import com.financasquinzenal.app.domain.model.CreditInvoicePayment
import com.financasquinzenal.app.domain.model.CreditPaymentKind
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.UNASSIGNED_CARD_FILTER_ID
import com.financasquinzenal.app.domain.rules.activeCreditCardsOf
import com.financasquinzenal.app.domain.rules.archivedCreditCardsOf
import com.financasquinzenal.app.domain.rules.calcularFaturaSugerida
import com.financasquinzenal.app.domain.rules.calculateInstallmentTotalCentsSafe
import com.financasquinzenal.app.domain.rules.canDeleteCreditCard
import com.financasquinzenal.app.domain.rules.evaluateArchiveCreditCard
import com.financasquinzenal.app.domain.rules.isUnassignedCreditCard
import com.financasquinzenal.app.domain.rules.matchesCreditCardFilter
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreditCardFase1ATest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun reopenStoreKeepingDb(): FinanceStore {
        FinanceStore.resetForTests()
        val reopened = FinanceStore.getInstance(context)
        store = reopened
        runBlocking { reopened.awaitLoaded(30_000L) }
        return reopened
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FinanceStore.resetForTests()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }
    }

    @After
    fun tearDown() {
        FinanceStore.resetForTests()
    }

    @Test
    fun `banco novo inicia com zero cartoes e resolveCreditCardFor usa AppSettings`() {
        val state = store.state.value
        assertTrue(state.creditCards.isEmpty())
        assertTrue(activeCreditCardsOf(state).isEmpty())
        assertTrue(archivedCreditCardsOf(state).isEmpty())

        val fallback = resolveCreditCardFor("", state)
        assertEquals(8, fallback.diaFechamento)
        assertEquals(15, fallback.diaVencimento)

        store.updateSettings(state.settings.copy(diaFechamentoCartao = 22, diaVencimentoCartao = 2))
        runBlocking { store.awaitIdle() }

        val updatedFallback = resolveCreditCardFor("", store.state.value)
        assertEquals(22, updatedFallback.diaFechamento)
        assertEquals(2, updatedFallback.diaVencimento)
    }

    @Test
    fun `completeOnboarding respeita createDefaultCard e vincula cardId em conta fixa no credito`() {
        store.completeOnboarding(
            newSettings = AppSettings(
                salarioDia01 = BigDecimal("3000.00"),
                mensalUnico = true,
                diaFechamentoCartao = 10,
                diaVencimentoCartao = 17
            ),
            bills = emptyList(),
            goalsWithInitialSaved = emptyList(),
            lancarSalarioMesAtual = false,
            diaPagamentoUnico = 5,
            defaultCardName = "",
            createDefaultCard = false
        )
        runBlocking { store.awaitIdle() }
        assertTrue(store.state.value.creditCards.isEmpty())

        val reopenedEmpty = reopenStoreKeepingDb()
        assertTrue(reopenedEmpty.state.value.creditCards.isEmpty())

        val fixedCredit = FixedBill(
            id = "fix-net",
            nome = "Netflix",
            categoria = "Lazer e Assinaturas",
            valor = BigDecimal("39.90"),
            diaVencimento = 17,
            formaPagamento = "Crédito",
            inicioYm = "2026-12",
            cardId = ""
        )
        reopenedEmpty.completeOnboarding(
            newSettings = AppSettings(
                salarioDia01 = BigDecimal("3000.00"),
                mensalUnico = true,
                diaFechamentoCartao = 10,
                diaVencimentoCartao = 17
            ),
            bills = listOf(fixedCredit),
            goalsWithInitialSaved = emptyList(),
            lancarSalarioMesAtual = false,
            diaPagamentoUnico = 5,
            defaultCardName = "Nubank",
            createDefaultCard = true
        )
        runBlocking { reopenedEmpty.awaitIdle() }

        assertEquals(1, reopenedEmpty.state.value.creditCards.size)
        val createdCard = reopenedEmpty.state.value.creditCards.first()
        assertEquals("Nubank", createdCard.nome)
        assertEquals(createdCard.id, reopenedEmpty.state.value.fixedBills.first { it.id == "fix-net" }.cardId)
    }

    @Test
    fun `migracao SQLite v19 para v20 preserva cartoes existentes e cria novas colunas e tabela`() {
        FinanceStore.resetForTests()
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
                    is_default INTEGER NOT NULL DEFAULT 0,
                    limite_cents INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            legacyDb.execSQL(
                "INSERT INTO credit_cards (id, nome, dia_fechamento, dia_vencimento, is_default, limite_cents) VALUES ('c-legacy', 'Itaú', 25, 5, 1, 500000)"
            )
            legacyDb.execSQL(
                "INSERT INTO credit_cards (id, nome, dia_fechamento, dia_vencimento, is_default, limite_cents) VALUES ('c-legacy-2', 'Inter', 10, 17, 0, 200000)"
            )
            legacyDb.execSQL(
                "CREATE TABLE fixed_bills (id TEXT PRIMARY KEY, nome TEXT NOT NULL, categoria TEXT NOT NULL, valor_cents INTEGER NOT NULL, dia_vencimento INTEGER NOT NULL, forma_pagamento TEXT NOT NULL, inicio_ym TEXT NOT NULL DEFAULT '', fim_ym TEXT NOT NULL DEFAULT '', card_id TEXT NOT NULL DEFAULT '')"
            )
            legacyDb.execSQL(
                "INSERT INTO fixed_bills (id, nome, categoria, valor_cents, dia_vencimento, forma_pagamento, inicio_ym, fim_ym, card_id) VALUES ('fb-legacy', 'Internet', 'Moradia', 12000, 10, 'Pix', '2026-01', '', '')"
            )
            legacyDb.execSQL(
                "CREATE TABLE fixed_bill_payments (payment_key TEXT PRIMARY KEY, bill_id TEXT NOT NULL)"
            )
            legacyDb.execSQL(
                "INSERT INTO fixed_bill_payments (payment_key, bill_id) VALUES ('2026-12|fb-legacy', 'fb-legacy')"
            )
            legacyDb.execSQL(
                "CREATE TABLE transactions (id TEXT PRIMARY KEY, tipo TEXT NOT NULL, nome TEXT NOT NULL, valor_cents INTEGER NOT NULL, categoria TEXT NOT NULL, data_iso TEXT NOT NULL, forma_pagamento TEXT NOT NULL, status TEXT NOT NULL, fatura_ym TEXT NOT NULL DEFAULT '', fatura_dia INTEGER NOT NULL DEFAULT 0, installment_group_id TEXT NOT NULL DEFAULT '', card_id TEXT NOT NULL DEFAULT '', observacao TEXT NOT NULL DEFAULT '')"
            )
            legacyDb.execSQL(
                "INSERT INTO transactions (id, tipo, nome, valor_cents, categoria, data_iso, forma_pagamento, status, fatura_ym, fatura_dia, installment_group_id, card_id, observacao) VALUES ('tx-legacy', 'EXPENSE', 'Café', 1500, 'Alimentação', '2026-12-01', 'Crédito', 'PENDING', '2026-12', 5, '', 'c-legacy', 'obs')"
            )
            legacyDb.execSQL(
                "INSERT INTO transactions (id, tipo, nome, valor_cents, categoria, data_iso, forma_pagamento, status, fatura_ym, fatura_dia, installment_group_id, card_id, observacao) VALUES ('tx-legacy-paid', 'EXPENSE', 'Livro', 8000, 'Educação', '2026-11-10', 'Crédito', 'PAID', '2026-11', 17, '', 'c-legacy-2', 'pago')"
            )
            legacyDb.execSQL(
                "INSERT INTO transactions (id, tipo, nome, valor_cents, categoria, data_iso, forma_pagamento, status, fatura_ym, fatura_dia, installment_group_id, card_id, observacao) VALUES ('tx-legacy-pix', 'EXPENSE', 'Padaria', 2200, 'Alimentação', '2026-12-03', 'Pix', 'PAID', '', 0, '', '', '')"
            )
            legacyDb.execSQL(
                "CREATE TABLE goals (id TEXT PRIMARY KEY, nome TEXT NOT NULL, meta_cents INTEGER NOT NULL, is_divida INTEGER NOT NULL)"
            )
            legacyDb.execSQL(
                "INSERT INTO goals (id, nome, meta_cents, is_divida) VALUES ('g-legacy', 'Reserva', 1000000, 0)"
            )
            legacyDb.execSQL(
                "CREATE TABLE goal_ledger (id TEXT PRIMARY KEY, goal_id TEXT NOT NULL, valor_cents INTEGER NOT NULL, data_iso TEXT NOT NULL, observacao TEXT NOT NULL)"
            )
            legacyDb.execSQL(
                "INSERT INTO goal_ledger (id, goal_id, valor_cents, data_iso, observacao) VALUES ('gl-legacy', 'g-legacy', 250000, '2026-12-01', 'Aporte')"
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
                "INSERT INTO settings (id, salario_01_cents, salario_15_cents, teto_variavel_cents, colchao_cents, colchao_meses, ocultar_saldos, dia_fechamento_cartao, dia_vencimento_cartao) VALUES (1, 450000, 0, 120000, 0, '', 1, 25, 5)"
            )
            legacyDb.version = 19
        } finally {
            legacyDb.close()
        }

        val migratedStore = FinanceStore.getInstance(context)
        store = migratedStore
        runBlocking { migratedStore.awaitLoaded(30_000L) }

        val migrated = migratedStore.state.value
        assertEquals(2, migrated.creditCards.size)
        val c1 = migrated.creditCards.first { it.id == "c-legacy" }
        assertEquals("Itaú", c1.nome)
        assertEquals(25, c1.diaFechamento)
        assertEquals(5, c1.diaVencimento)
        assertTrue(c1.isDefault)
        assertEquals(BigDecimal("5000.00"), c1.limite)
        assertEquals("CUSTOM", c1.bankPresetId)
        assertFalse(c1.isArchived)
        assertEquals("", c1.colorHex)
        assertEquals("", c1.cardBrand)
        assertEquals("", c1.customInitials)
        assertEquals("", c1.lastDigits)
        val c2 = migrated.creditCards.first { it.id == "c-legacy-2" }
        assertEquals("Inter", c2.nome)
        assertEquals(BigDecimal("2000.00"), c2.limite)

        assertEquals(3, migrated.transactions.size)
        val tx = migrated.transactions.first { it.id == "tx-legacy" }
        assertEquals(BigDecimal("15.00"), tx.valor)
        assertEquals("c-legacy", tx.cardId)
        assertEquals("obs", tx.observacao)
        assertEquals(CreditEntryType.PURCHASE, tx.creditEntryType)
        assertEquals("", tx.originInvoiceYm)
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, migrated.transactions.first { it.id == "tx-legacy-paid" }.status)
        assertEquals("Pix", migrated.transactions.first { it.id == "tx-legacy-pix" }.formaPagamento)

        assertEquals(1, migrated.fixedBills.size)
        assertEquals("Internet", migrated.fixedBills.first().nome)
        assertTrue(migrated.paidFixedKeys.contains("2026-12|fb-legacy"))
        assertEquals(1, migrated.goals.size)
        assertEquals(BigDecimal("2500.00"), migrated.goalLedger.first().valor)
        assertEquals(BigDecimal("4500.00"), migrated.settings.salarioDia01)
        assertTrue(migrated.settings.ocultarSaldos)
        assertTrue(migrated.creditInvoicePayments.isEmpty())
    }

    @Test
    fun `backup v8 preserva novos campos pagamentos e zero cartoes e aceita backup v7`() {
        val card = CreditCard(
            id = "c-nu",
            nome = "Nubank",
            diaFechamento = 25,
            diaVencimento = 5,
            isDefault = true,
            limite = BigDecimal("3500.00"),
            bankPresetId = "NUBANK",
            colorHex = "#820AD1",
            cardBrand = "Mastercard",
            isArchived = false,
            customInitials = "NU",
            lastDigits = "4321"
        )
        store.upsertCreditCard(card)
        store.upsertTransaction(
            TransactionItem(
                id = "tx-ref",
                tipo = TransactionType.EXPENSE,
                nome = "Estorno Loja",
                valor = BigDecimal("120.00"),
                categoria = "Compras e Pessoal",
                dataIso = "2026-12-10",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = "2027-01",
                faturaDia = 5,
                cardId = "c-nu",
                creditEntryType = CreditEntryType.REFUND,
                originInvoiceYm = "2026-12"
            )
        )
        runBlocking { store.awaitIdle() }

        val exportedV8 = JSONObject(store.exportBackupJson())
        assertEquals(8, exportedV8.getInt("version"))

        // Injeta um CreditInvoicePayment válido no JSON v8 para testar round-trip completo
        exportedV8.put(
            "creditInvoicePayments",
            JSONArray().put(
                JSONObject().apply {
                    put("id", "pay-1")
                    put("cardId", "c-nu")
                    put("invoiceYm", "2026-12")
                    put("paymentDateIso", "2026-12-04")
                    put("amountCents", 50000L)
                    put("kind", CreditPaymentKind.FULL.code)
                    put("paymentMethod", "Pix")
                    put("settledTransactionIds", JSONArray().put("tx-old"))
                    put("settledFixedBillKeys", JSONArray().put("2026-12|fb-1"))
                    put("generatedTransactionIds", JSONArray())
                    put("observacao", "Pago antecipado")
                }
            )
        )

        // cardId órfão é preservado exatamente como veio no backup (sem reatribuição silenciosa)
        exportedV8.getJSONArray("transactions").put(
            JSONObject().apply {
                put("id", "tx-orphan")
                put("tipo", "EXPENSE")
                put("nome", "Órfã")
                put("valorCents", 1000L)
                put("categoria", "Outros")
                put("dataIso", "2026-12-10")
                put("formaPagamento", "Crédito")
                put("status", "PENDING")
                put("faturaYm", "2027-01")
                put("faturaDia", 5)
                put("cardId", "cartao-que-nao-existe")
            }
        )

        assertTrue(store.restoreBackupJson(exportedV8.toString()))
        val restored = store.state.value
        val rCard = restored.creditCards.first { it.id == "c-nu" }
        assertEquals("NUBANK", rCard.bankPresetId)
        assertEquals("#820AD1", rCard.colorHex)
        assertEquals("Mastercard", rCard.cardBrand)
        assertEquals("NU", rCard.customInitials)
        assertEquals("4321", rCard.lastDigits)

        val rTx = restored.transactions.first { it.id == "tx-ref" }
        assertEquals(CreditEntryType.REFUND, rTx.creditEntryType)
        assertEquals("2026-12", rTx.originInvoiceYm)

        val orphanTx = restored.transactions.first { it.id == "tx-orphan" }
        assertEquals("cartao-que-nao-existe", orphanTx.cardId)
        assertTrue(isUnassignedCreditCard(orphanTx.cardId, restored))
        assertTrue(matchesCreditCardFilter(orphanTx.cardId, null, restored))
        assertTrue(matchesCreditCardFilter(orphanTx.cardId, UNASSIGNED_CARD_FILTER_ID, restored))
        assertFalse(matchesCreditCardFilter(orphanTx.cardId, "c-nu", restored))
        assertTrue(matchesCreditCardFilter("", null, restored))
        assertFalse(matchesCreditCardFilter("", "c-nu", restored))

        assertEquals(1, restored.creditInvoicePayments.size)
        val rPay = restored.creditInvoicePayments.first()
        assertEquals("pay-1", rPay.id)
        assertEquals(50000L, rPay.amountCents)
        assertEquals(listOf("tx-old"), rPay.settledTransactionIds)
        assertEquals(listOf("2026-12|fb-1"), rPay.settledFixedBillKeys)

        // Backup v8 explícito com 0 cartões mantém 0 cartões
        val zeroCardsBackup = JSONObject().apply {
            put("version", 8)
            put("fixedBills", JSONArray())
            put("paidFixedKeys", JSONArray())
            put("transactions", JSONArray())
            put("goals", JSONArray())
            put("goalLedger", JSONArray())
            put("creditCards", JSONArray())
            put(
                "settings",
                JSONObject()
                    .put("salarioDia01Cents", 0L)
                    .put("salarioDia15Cents", 0L)
                    .put("tetoVariavelCents", 0L)
                    .put("colchaoValorCents", 0L)
            )
        }
        assertTrue(store.restoreBackupJson(zeroCardsBackup.toString()))
        assertTrue(store.state.value.creditCards.isEmpty())

        // Backup v7 completo sem novos campos restaura tudo e aplica defaults seguros
        val v7Backup = JSONObject().apply {
            put("version", 7)
            put(
                "fixedBills",
                JSONArray().put(
                    JSONObject()
                        .put("id", "fb-v7")
                        .put("nome", "Streaming")
                        .put("categoria", "Lazer e Assinaturas")
                        .put("valorCents", 3990L)
                        .put("diaVencimento", 10)
                        .put("formaPagamento", "Crédito")
                        .put("inicioYm", "2026-12")
                        .put("cardId", "c-v7")
                )
            )
            put("paidFixedKeys", JSONArray())
            put(
                "transactions",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("id", "tx-v7-cred")
                            .put("tipo", "EXPENSE")
                            .put("nome", "Mercado")
                            .put("valorCents", 15000L)
                            .put("categoria", "Alimentação")
                            .put("dataIso", "2026-12-02")
                            .put("formaPagamento", "Crédito")
                            .put("status", "PENDING")
                            .put("faturaYm", "2026-12")
                            .put("faturaDia", 10)
                            .put("cardId", "c-v7")
                    )
                    .put(
                        JSONObject()
                            .put("id", "tx-v7-pix")
                            .put("tipo", "EXPENSE")
                            .put("nome", "Uber")
                            .put("valorCents", 2500L)
                            .put("categoria", "Transporte")
                            .put("dataIso", "2026-12-03")
                            .put("formaPagamento", "Pix")
                            .put("status", "PAID")
                    )
            )
            put(
                "goals",
                JSONArray().put(
                    JSONObject()
                        .put("id", "g-v7")
                        .put("nome", "Viagem")
                        .put("metaCents", 300000L)
                        .put("isDivida", false)
                )
            )
            put("goalLedger", JSONArray())
            put(
                "creditCards",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("id", "c-v7")
                            .put("nome", "Inter")
                            .put("diaFechamento", 4)
                            .put("diaVencimento", 10)
                            .put("isDefault", true)
                            .put("limiteCents", 200000L)
                    )
                    .put(
                        JSONObject()
                            .put("id", "c-v7-2")
                            .put("nome", "Nubank")
                            .put("diaFechamento", 25)
                            .put("diaVencimento", 5)
                            .put("isDefault", false)
                            .put("limiteCents", 400000L)
                    )
            )
            put(
                "settings",
                JSONObject()
                    .put("salarioDia01Cents", 350000L)
                    .put("salarioDia15Cents", 0L)
                    .put("tetoVariavelCents", 0L)
                    .put("colchaoValorCents", 0L)
            )
        }
        assertTrue(store.restoreBackupJson(v7Backup.toString()))
        val v7State = store.state.value
        assertEquals(2, v7State.creditCards.size)
        val v7Card = v7State.creditCards.first { it.id == "c-v7" }
        assertEquals("CUSTOM", v7Card.bankPresetId)
        assertFalse(v7Card.isArchived)
        assertEquals(2, v7State.transactions.size)
        assertEquals(CreditEntryType.PURCHASE, v7State.transactions.first { it.id == "tx-v7-cred" }.creditEntryType)
        assertEquals(1, v7State.fixedBills.size)
        assertEquals(1, v7State.goals.size)
        assertTrue(v7State.creditInvoicePayments.isEmpty())
    }

    @Test
    fun `mudar fechamento e vencimento atualiza so faturaDia nas pendentes sem juntar nem pular ciclos`() {
        val card = CreditCard(
            id = "c-cycle",
            nome = "Nubank",
            diaFechamento = 8,
            diaVencimento = 15,
            isDefault = true
        )
        store.upsertCreditCard(card)

        // Compra antes do fechamento (05/12 -> fatura 2026-12)
        val faturaAntes = calcularFaturaSugerida(LocalDate.of(2026, 12, 5), 8, 15)
        assertEquals(YearMonth.of(2026, 12), faturaAntes)
        store.upsertTransaction(
            TransactionItem(
                id = "tx-pending",
                tipo = TransactionType.EXPENSE,
                nome = "Mercado",
                valor = BigDecimal("100.00"),
                categoria = "Alimentação",
                dataIso = "2026-12-05",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = faturaAntes.toString(),
                faturaDia = 15,
                cardId = card.id
            )
        )
        store.upsertTransaction(
            TransactionItem(
                id = "tx-paid",
                tipo = TransactionType.EXPENSE,
                nome = "Antiga",
                valor = BigDecimal("50.00"),
                categoria = "Alimentação",
                dataIso = "2026-11-05",
                formaPagamento = "Crédito",
                status = PaymentStatus.PAID_OR_RECEIVED,
                faturaYm = "2026-11",
                faturaDia = 15,
                cardId = card.id
            )
        )

        // Altera para fecha 25 / vence 5
        store.upsertCreditCard(card.copy(diaFechamento = 25, diaVencimento = 5))
        runBlocking { store.awaitIdle() }

        val afterPending = store.state.value.transactions.first { it.id == "tx-pending" }
        val afterPaid = store.state.value.transactions.first { it.id == "tx-paid" }
        assertEquals("2026-12", afterPending.faturaYm)
        assertEquals(5, afterPending.faturaDia)
        assertEquals("2026-11", afterPaid.faturaYm)
        assertEquals(15, afterPaid.faturaDia)

        // Nova compra em 20/12 (antes do novo fechamento 25) cai em 2027-01; em 25/12 cai em 2027-02
        assertEquals(YearMonth.of(2027, 1), calcularFaturaSugerida(LocalDate.of(2026, 12, 20), 25, 5))
        assertEquals(YearMonth.of(2027, 2), calcularFaturaSugerida(LocalDate.of(2026, 12, 25), 25, 5))
    }

    @Test
    fun `arquivar e restaurar cartao exige pendencias zeradas e excluir bloqueia com vinculos`() {
        val card = CreditCard(
            id = "c-arch",
            nome = "Inter",
            diaFechamento = 8,
            diaVencimento = 15,
            isDefault = true
        )
        store.upsertCreditCard(card)
        store.upsertTransaction(
            TransactionItem(
                id = "tx-open",
                tipo = TransactionType.EXPENSE,
                nome = "Fone",
                valor = BigDecimal("200.00"),
                categoria = "Compras e Pessoal",
                dataIso = "2026-12-01",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = "2026-12",
                faturaDia = 15,
                cardId = card.id
            )
        )
        runBlocking { store.awaitIdle() }

        assertFalse(canDeleteCreditCard(card.id, store.state.value))
        assertFalse(evaluateArchiveCreditCard(card.id, store.state.value, LocalDate.of(2026, 12, 10)).canArchive)
        assertFalse(store.archiveCreditCard(card.id, LocalDate.of(2026, 12, 10)).canArchive)

        // Quita a fatura -> pode arquivar, mas ainda não pode excluir (tem histórico)
        store.payCreditInvoiceDetailed(YearMonth.of(2026, 12), card.id)
        runBlocking { store.awaitIdle() }

        assertFalse(canDeleteCreditCard(card.id, store.state.value))
        assertTrue(store.archiveCreditCard(card.id, LocalDate.of(2026, 12, 10)).canArchive)
        assertTrue(activeCreditCardsOf(store.state.value).isEmpty())
        assertEquals(1, archivedCreditCardsOf(store.state.value).size)

        // Restaura do arquivo
        assertTrue(store.unarchiveCreditCard(card.id))
        assertEquals(1, activeCreditCardsOf(store.state.value).size)
        assertTrue(activeCreditCardsOf(store.state.value).first().isDefault)
    }

    @Test
    fun `calculateInstallmentTotalCentsSafe evita overflow de Long`() {
        assertEquals(30000L, calculateInstallmentTotalCentsSafe(10000L, 3))
        assertEquals(Long.MAX_VALUE, calculateInstallmentTotalCentsSafe(Long.MAX_VALUE / 2L + 100L, 4))
        assertEquals(0L, calculateInstallmentTotalCentsSafe(-500L, 5))
    }
}
