package com.financasquinzenal.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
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
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FinanceStoreBackupAndFlowTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun waitUntilLoaded(target: FinanceStore) {
        runBlocking {
            target.awaitLoaded(timeoutMs = 30_000L)
        }
    }

    private fun flushStoreIo() {
        val scopeField = FinanceStore::class.java.getDeclaredField("ioScope").apply {
            isAccessible = true
        }
        val scope = scopeField.get(store) as CoroutineScope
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

    private fun closeStoreResources() {
        if (!::store.isInitialized) return
        runCatching { flushStoreIo() }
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

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val instanceField = FinanceStore::class.java.getDeclaredField("INSTANCE").apply {
            isAccessible = true
        }
        instanceField.set(null, null)
        context.deleteDatabase("financas_quinzenal_v2.db")
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)
    }

    @After
    fun tearDown() {
        closeStoreResources()
    }

    @Test
    fun `deve exportar e restaurar backup JSON preservando todas as entidades e configuracoes`() {
        val settings = AppSettings(
            salarioDia01 = BigDecimal("4200.00"),
            salarioDia15 = BigDecimal.ZERO,
            tetoVariavel = BigDecimal("1100.00"),
            colchaoValor = BigDecimal("300.00"),
            colchaoMeses = "2026-12",
            diaFechamentoCartao = 10,
            diaVencimentoCartao = 17,
            onboardingCompleted = true,
            mensalUnico = true
        )
        val bill = FixedBill("fb-1", "Aluguel", "Moradia", BigDecimal("950.00"), 5, "Pix", "2026-01")
        val goal = GoalItem("gl-1", "Reserva Emergência", BigDecimal("10000.00"), isDivida = false)

        store.completeOnboarding(
            newSettings = settings,
            bills = listOf(bill),
            goalsWithInitialSaved = listOf(goal to BigDecimal("1500.00")),
            lancarSalarioMesAtual = false
        )
        store.toggleFixedBillPaid(YearMonth.of(2026, 12), "fb-1")
        store.upsertTransaction(
            TransactionItem(
                id = "tx-1",
                tipo = TransactionType.EXPENSE,
                nome = "Supermercado",
                valor = BigDecimal("245.80"),
                categoria = "Alimentação",
                dataIso = "2026-12-03",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = "2026-12",
                faturaDia = 17
            )
        )

        val exportedJson = store.exportBackupJson()

        // Limpa o estado atual restaurando um backup vazio válido antes de reimportar
        val emptyBackup = """{"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[],"goalLedger":[],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}}"""
        assertTrue(store.restoreBackupJson(emptyBackup))
        assertTrue(store.state.value.transactions.isEmpty())

        // Restaura o backup completo exportado
        assertTrue(store.restoreBackupJson(exportedJson))
        val restored = store.state.value

        assertEquals(1, restored.fixedBills.size)
        assertEquals("Aluguel", restored.fixedBills.first().nome)
        assertTrue(restored.paidFixedKeys.contains("2026-12|fb-1"))
        assertEquals(1, restored.transactions.size)
        assertEquals(BigDecimal("245.80"), restored.transactions.first().valor)
        assertEquals(1, restored.goals.size)
        assertEquals(1, restored.goalLedger.size)
        assertEquals(BigDecimal("1500.00"), restored.goalLedger.first().valor)
        assertTrue(restored.settings.mensalUnico)
        assertEquals(10, restored.settings.diaFechamentoCartao)
    }

    @Test
    fun `deve rejeitar JSON corrompido ou com violacoes de integridade sem sobrescrever estado atual`() {
        val validTx = TransactionItem(
            id = "tx-safe",
            tipo = TransactionType.INCOME,
            nome = "Bônus",
            valor = BigDecimal("500.00"),
            categoria = "Salário",
            dataIso = "2026-12-01",
            formaPagamento = "Pix",
            status = PaymentStatus.PAID_OR_RECEIVED
        )
        store.upsertTransaction(validTx)

        // 1. JSON sintaticamente inválido
        assertFalse(store.restoreBackupJson("{corrompido"))

        // 2. Valor negativo em transação
        val negativeTxJson = JSONObject(store.exportBackupJson()).apply {
            getJSONArray("transactions").getJSONObject(0).put("valorCents", -100L)
        }.toString()
        assertFalse(store.restoreBackupJson(negativeTxJson))

        // 3. Lançamento de meta apontando para goalId inexistente
        val orphanLedgerJson = JSONObject(store.exportBackupJson()).apply {
            getJSONArray("goalLedger").put(
                JSONObject()
                    .put("id", "led-orphan")
                    .put("goalId", "meta-inexistente")
                    .put("valorCents", 10000L)
                    .put("dataIso", "2026-12-01")
                    .put("observacao", "")
            )
        }.toString()
        assertFalse(store.restoreBackupJson(orphanLedgerJson))

        // Garante que o dado anterior permaneceu intacto
        assertEquals(1, store.state.value.transactions.size)
        assertEquals("tx-safe", store.state.value.transactions.first().id)
    }

    @Test
    fun `payCreditInvoiceForMonth deve quitar apenas despesas pendentes de Credito da fatura alvo`() {
        val alvo = YearMonth.of(2026, 12)
        val txs = listOf(
            TransactionItem("c1", TransactionType.EXPENSE, "Item 1", BigDecimal("100.00"), "Outros", "2026-12-01", "Crédito", PaymentStatus.PENDING, faturaYm = "2026-12"),
            TransactionItem("c2", TransactionType.EXPENSE, "Item 2", BigDecimal("200.00"), "Outros", "2026-12-09", "Crédito", PaymentStatus.PENDING, faturaYm = "2027-01"),
            TransactionItem("p1", TransactionType.EXPENSE, "Pix", BigDecimal("50.00"), "Outros", "2026-12-02", "Pix", PaymentStatus.PENDING)
        )
        store.upsertTransactionsBatch(txs)

        val quitadas = store.payCreditInvoiceForMonth(alvo)
        val porId = store.state.value.transactions.associateBy { it.id }

        assertEquals(listOf("c1"), quitadas.map { it.id })
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, porId.getValue("c1").status)
        assertEquals(PaymentStatus.PENDING, porId.getValue("c2").status)
        assertEquals(PaymentStatus.PENDING, porId.getValue("p1").status)
    }

    @Test
    fun `setMensalUnico e lancarSalarioPadraoDoMes devem gerar apenas uma receita mensal`() {
        store.updateSettings(
            AppSettings(
                salarioDia01 = BigDecimal("3200.00"),
                salarioDia15 = BigDecimal("1600.00"),
                mensalUnico = false
            )
        )
        store.setMensalUnico(true)

        assertTrue(store.state.value.settings.mensalUnico)
        assertEquals(BigDecimal("0.00"), store.state.value.settings.salarioDia15)

        val ym = YearMonth.of(2026, 12)
        store.lancarSalarioPadraoDoMes(ym)

        val salarios = store.state.value.transactions.filter { it.tipo == TransactionType.INCOME }
        assertEquals(1, salarios.size)
        assertEquals("sal-2026-12-01", salarios.first().id)
        assertEquals("Salário Mensal", salarios.first().nome)
        assertEquals(BigDecimal("3200.00"), salarios.first().valor)
    }

    @Test
    fun `FK ligada deve rejeitar insertOrThrow em goal_ledger com goal_id inexistente e reverter memoria`() {
        val helper = FinanceDbHelper(context)
        val db = helper.writableDatabase

        db.rawQuery("PRAGMA foreign_keys", null).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }

        val invalidValues = ContentValues().apply {
            put("id", "led-invalido")
            put("goal_id", "meta-que-nao-existe")
            put("valor_cents", 15000L)
            put("data_iso", "2026-12-11")
            put("observacao", "Teste FK")
        }
        assertThrows(SQLiteConstraintException::class.java) {
            db.insertOrThrow("goal_ledger", null, invalidValues)
        }

        // Também valida que addGoalMovement com goalId inexistente não deixa estado divergente em memória
        store.addGoalMovement("meta-que-nao-existe", BigDecimal("150.00"), "Órfão via store")
        flushStoreIo()
        assertTrue(store.state.value.goalLedger.none { it.goalId == "meta-que-nao-existe" })
    }

    @Test
    fun `Cascade deve remover movimentacoes da meta excluida sem afetar outras metas`() {
        val metaAlvo = GoalItem("g-alvo", "Viagem", BigDecimal("5000.00"), isDivida = false)
        val metaPreservada = GoalItem("g-outra", "Reserva", BigDecimal("10000.00"), isDivida = false)

        store.upsertGoal(metaAlvo)
        store.upsertGoal(metaPreservada)
        store.addGoalMovement("g-alvo", BigDecimal("300.00"), "Aporte viagem 1")
        store.addGoalMovement("g-alvo", BigDecimal("200.00"), "Aporte viagem 2")
        store.addGoalMovement("g-outra", BigDecimal("1000.00"), "Aporte reserva")
        flushStoreIo()

        store.deleteGoal("g-alvo")
        flushStoreIo()

        val db = FinanceDbHelper(context).readableDatabase
        db.rawQuery("SELECT COUNT(*) FROM goal_ledger WHERE goal_id = ?", arrayOf("g-alvo")).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(0, c.getInt(0))
        }
        db.rawQuery("SELECT COUNT(*) FROM goal_ledger WHERE goal_id = ?", arrayOf("g-outra")).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(1, c.getInt(0))
        }
        assertEquals(1, store.state.value.goalLedger.size)
        assertEquals("g-outra", store.state.value.goalLedger.first().goalId)
    }

    @Test
    fun `Regressao REPLACE editar meta via upsertGoal nao deve apagar movimentacoes no banco`() {
        val goal = GoalItem("g-edit", "Notebook Novo", BigDecimal("4000.00"), isDivida = false)
        store.upsertGoal(goal)
        store.addGoalMovement("g-edit", BigDecimal("800.00"), "Parcela 1")
        store.addGoalMovement("g-edit", BigDecimal("700.00"), "Parcela 2")
        flushStoreIo()

        // Edita nome e valor alvo da meta
        store.upsertGoal(goal.copy(nome = "Notebook Pro", metaValor = BigDecimal("6500.00")))
        flushStoreIo()

        val db = FinanceDbHelper(context).readableDatabase
        db.rawQuery("SELECT nome, meta_cents FROM goals WHERE id = ?", arrayOf("g-edit")).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Notebook Pro", c.getString(0))
            assertEquals(650000L, c.getLong(1))
        }
        db.rawQuery("SELECT COUNT(*) FROM goal_ledger WHERE goal_id = ?", arrayOf("g-edit")).use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(2, c.getInt(0))
        }
        assertEquals(2, store.state.value.goalLedger.count { it.goalId == "g-edit" })
    }

    @Test
    fun `DEC-04 Opcao A addGoalMovement bloqueia resgate acima do saldo disponivel e aceita ate o maximo`() {
        val goal = GoalItem("g-resgate", "Reserva", BigDecimal("2000.00"), isDivida = false)
        store.upsertGoal(goal)
        assertTrue(store.addGoalMovement("g-resgate", BigDecimal("500.00"), "Aporte inicial"))
        flushStoreIo()

        // Resgate acima do saldo (R$ 800 > R$ 500) deve ser bloqueado sem alterar memoria nem banco
        assertFalse(store.addGoalMovement("g-resgate", BigDecimal("-800.00"), "Excesso"))
        flushStoreIo()
        assertEquals(1, store.state.value.goalLedger.count { it.goalId == "g-resgate" })

        // Resgate dentro do limite (R$ 200) e depois resgate exato do saldo restante (R$ 300) sao aceitos
        assertTrue(store.addGoalMovement("g-resgate", BigDecimal("-200.00"), "Parcial"))
        assertTrue(store.addGoalMovement("g-resgate", BigDecimal("-300.00"), "Total restante"))
        // Com saldo zerado, qualquer novo resgate e bloqueado
        assertFalse(store.addGoalMovement("g-resgate", BigDecimal("-0.01"), "Sem saldo"))
        flushStoreIo()

        assertEquals(3, store.state.value.goalLedger.count { it.goalId == "g-resgate" })
    }

    @Test
    fun `Migracao v10 para v11 deve descartar orfaos preservar ordem das validas criar indices e ativar FK`() {
        closeStoreResources()
        val dbFile = context.getDatabasePath("financas_quinzenal_v2.db")
        context.deleteDatabase("financas_quinzenal_v2.db")
        dbFile.parentFile?.mkdirs()

        // Cria banco v10 com DDL legado (sem FK em goal_ledger e sem os novos índices)
        val legacyDb = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try {
            legacyDb.execSQL("CREATE TABLE fixed_bills (id TEXT PRIMARY KEY, nome TEXT NOT NULL, categoria TEXT NOT NULL, valor_cents INTEGER NOT NULL, dia_vencimento INTEGER NOT NULL, forma_pagamento TEXT NOT NULL, inicio_ym TEXT NOT NULL DEFAULT '')")
            legacyDb.execSQL("CREATE TABLE fixed_bill_payments (payment_key TEXT PRIMARY KEY)")
            legacyDb.execSQL("CREATE TABLE transactions (id TEXT PRIMARY KEY, tipo TEXT NOT NULL, nome TEXT NOT NULL, valor_cents INTEGER NOT NULL, categoria TEXT NOT NULL, data_iso TEXT NOT NULL, forma_pagamento TEXT NOT NULL, status TEXT NOT NULL, fatura_ym TEXT NOT NULL DEFAULT '', fatura_dia INTEGER NOT NULL DEFAULT 0, installment_group_id TEXT NOT NULL DEFAULT '')")
            legacyDb.execSQL("CREATE TABLE goals (id TEXT PRIMARY KEY, nome TEXT NOT NULL, meta_cents INTEGER NOT NULL, is_divida INTEGER NOT NULL)")
            legacyDb.execSQL("CREATE TABLE goal_ledger (id TEXT PRIMARY KEY, goal_id TEXT NOT NULL, valor_cents INTEGER NOT NULL, data_iso TEXT NOT NULL, observacao TEXT NOT NULL)")
            legacyDb.execSQL("CREATE TABLE settings (id INTEGER PRIMARY KEY, salario_01_cents INTEGER NOT NULL, salario_15_cents INTEGER NOT NULL, teto_variavel_cents INTEGER NOT NULL, colchao_cents INTEGER NOT NULL, colchao_meses TEXT NOT NULL, ocultar_saldos INTEGER NOT NULL, dia_fechamento_cartao INTEGER NOT NULL DEFAULT 8, dia_vencimento_cartao INTEGER NOT NULL DEFAULT 15, lembretes_ativos INTEGER NOT NULL DEFAULT 0, lembrete_hora INTEGER NOT NULL DEFAULT 9, lembrete_minuto INTEGER NOT NULL DEFAULT 0, lembrete_dias_antecedencia INTEGER NOT NULL DEFAULT 1, budget_allocation_json TEXT NOT NULL DEFAULT '', biometric_lock_enabled INTEGER NOT NULL DEFAULT 0, theme_mode TEXT NOT NULL DEFAULT 'SISTEMA', onboarding_completed INTEGER NOT NULL DEFAULT 0, mensal_unico INTEGER NOT NULL DEFAULT 0)")

            legacyDb.execSQL("INSERT INTO goals VALUES ('g-1', 'Reserva', 100000, 0)")
            legacyDb.execSQL("INSERT INTO goals VALUES ('g-2', 'Viagem', 200000, 0)")

            // Insere movimentações válidas intercaladas com órfãs na mesma data para validar preservação de rowid
            legacyDb.execSQL("INSERT INTO goal_ledger VALUES ('m-1', 'g-1', 10000, '2026-12-01', 'Primeiro')")
            legacyDb.execSQL("INSERT INTO goal_ledger VALUES ('m-orfao-1', 'g-removida-1', 5000, '2026-12-01', 'Órfão 1')")
            legacyDb.execSQL("INSERT INTO goal_ledger VALUES ('m-2', 'g-2', 20000, '2026-12-01', 'Segundo')")
            legacyDb.execSQL("INSERT INTO goal_ledger VALUES ('m-orfao-2', 'g-removida-2', 7000, '2026-12-01', 'Órfão 2')")
            legacyDb.execSQL("INSERT INTO goal_ledger VALUES ('m-3', 'g-1', 30000, '2026-12-01', 'Terceiro')")
            legacyDb.execSQL("PRAGMA user_version = 10")
        } finally {
            legacyDb.close()
        }

        val helper = FinanceDbHelper(context)
        try {
            val upgradedDb = helper.writableDatabase
            assertEquals(FinanceDbHelper.DATABASE_VERSION, upgradedDb.version)

            // 1. Órfãs removidas e válidas preservadas na mesma ordem relativa
            val idsAsc = mutableListOf<String>()
            upgradedDb.rawQuery("SELECT id FROM goal_ledger ORDER BY rowid ASC", null).use { c ->
                while (c.moveToNext()) idsAsc.add(c.getString(0))
            }
            assertEquals(listOf("m-1", "m-2", "m-3"), idsAsc)

            val idsAppOrder = mutableListOf<String>()
            upgradedDb.rawQuery("SELECT id FROM goal_ledger ORDER BY data_iso DESC, rowid DESC", null).use { c ->
                while (c.moveToNext()) idsAppOrder.add(c.getString(0))
            }
            assertEquals(listOf("m-3", "m-2", "m-1"), idsAppOrder)

            // 2. Índices presentes no sqlite_master
            val indexes = mutableSetOf<String>()
            upgradedDb.rawQuery("SELECT name FROM sqlite_master WHERE type = 'index'", null).use { c ->
                while (c.moveToNext()) indexes.add(c.getString(0))
            }
            assertTrue(indexes.contains("idx_goal_ledger_goal_id"))
            assertTrue(indexes.contains("idx_goal_ledger_data_iso"))
            assertTrue(indexes.contains("idx_transactions_data_iso"))

            // 3. FK ativa com ON DELETE CASCADE validada diretamente no banco migrado
            upgradedDb.rawQuery("PRAGMA foreign_keys", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            assertThrows(SQLiteConstraintException::class.java) {
                upgradedDb.execSQL(
                    "INSERT INTO goal_ledger VALUES ('m-orfao-pos-migracao', 'g-inexistente', 1000, '2026-12-02', 'Bloqueado pela FK')"
                )
            }
            upgradedDb.execSQL("DELETE FROM goals WHERE id = 'g-1'")
            upgradedDb.rawQuery("SELECT COUNT(*) FROM goal_ledger WHERE goal_id = 'g-1'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
        } finally {
            helper.close()
        }
    }

    @Test
    fun `MLH-03 backup deve rejeitar versao futura, saldo negativo em meta e garantir restaurabilidade apos escrita normal`() {
        val futureVersionBackup = """{"version":99,"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[],"goalLedger":[],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}}"""
        assertFalse(store.restoreBackupJson(futureVersionBackup))

        val negativeGoalBalanceBackup = """{"version":7,"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[{"id":"g1","nome":"Reserva","metaCents":10000,"isDivida":false}],"goalLedger":[{"id":"m1","goalId":"g1","valorCents":-500,"dataIso":"2026-12-01","observacao":"Resgate indevido"}],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}}"""
        assertFalse(store.restoreBackupJson(negativeGoalBalanceBackup))

        // Escrita normal sanitiza valor negativo, id com '|' e campos vazios para manter backup restaurável
        store.upsertFixedBill(FixedBill("b|1", "   ", "Moradia", BigDecimal("-50.00"), 10, "", "2026-12"))
        store.upsertTransaction(
            TransactionItem(
                id = "t|1",
                tipo = TransactionType.EXPENSE,
                nome = "",
                valor = BigDecimal("-10.00"),
                categoria = "Outros",
                dataIso = "2026-12-05",
                formaPagamento = "",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        store.upsertGoal(GoalItem("g|1", "", BigDecimal("-20.00"), isDivida = false))
        flushStoreIo()

        val exported = store.exportBackupJson()
        assertTrue(store.restoreBackupJson(exported))
        assertTrue(store.hasAutoSnapshotState.value)
    }

    @Test
    fun `Lote 1 deleteGoalMovement impede saldo liquido negativo mantendo backup sempre restauravel e reopenCreditInvoiceForMonth preserva dados novos`() {
        val goal = GoalItem("g-safe", "Reserva", BigDecimal("5000.00"), isDivida = false)
        store.completeOnboarding(
            newSettings = AppSettings(salarioDia01 = BigDecimal("3000.00"), onboardingCompleted = true),
            bills = emptyList(),
            goalsWithInitialSaved = listOf(GoalItem("g|raw", "   ", BigDecimal("1000.00"), isDivida = false) to BigDecimal.ZERO),
            lancarSalarioMesAtual = false
        )
        store.upsertGoal(goal)
        assertTrue(store.addGoalMovement("g-safe", BigDecimal("100.00"), "Aporte 1"))
        assertTrue(store.addGoalMovement("g-safe", BigDecimal("-80.00"), "Resgate 1"))
        flushStoreIo()

        val aporteId = store.state.value.goalLedger.first { it.goalId == "g-safe" && it.valor > BigDecimal.ZERO }.id
        assertFalse(
            "Não deve permitir excluir aporte que deixaria saldo líquido negativo (-80)",
            store.deleteGoalMovement(aporteId)
        )
        val exported = store.exportBackupJson()
        assertTrue("Backup exportado deve continuar 100% restaurável", store.restoreBackupJson(exported))

        // Reabrir fatura cirurgicamente sem apagar transações lançadas depois do pagamento
        val ym = YearMonth.of(2026, 12)
        store.upsertTransaction(
            TransactionItem("cc-a", TransactionType.EXPENSE, "Cartão Dez", BigDecimal("150.00"), "Compras e Pessoal", "2026-12-02", "Crédito", PaymentStatus.PENDING, faturaYm = "2026-12")
        )
        store.payCreditInvoiceForMonth(ym)
        store.upsertTransaction(
            TransactionItem("pix-novo", TransactionType.EXPENSE, "Mercado pós-fatura", BigDecimal("90.00"), "Alimentação", "2026-12-20", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        )
        val reabertas = store.reopenCreditInvoiceForMonth(ym)
        flushStoreIo()

        assertEquals(1, reabertas.size)
        val porId = store.state.value.transactions.associateBy { it.id }
        assertEquals(PaymentStatus.PENDING, porId.getValue("cc-a").status)
        assertTrue("Gasto lançado após pagamento da fatura deve permanecer intacto", porId.containsKey("pix-novo"))
    }
}
