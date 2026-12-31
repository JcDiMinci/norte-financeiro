package com.financasquinzenal.app.data.store

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.financasquinzenal.app.FinanceWidgetProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.export.buildMonthCsv
import com.financasquinzenal.app.domain.model.*
import com.financasquinzenal.app.domain.rules.*
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.notifications.ReminderScheduler
import com.financasquinzenal.app.security.BiometricLockHelper
import com.financasquinzenal.app.security.SnapshotCryptoHelper
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class CreditInvoiceActionResult(
    val previousTransactions: List<TransactionItem>,
    val affectedFixedBillKeys: List<Pair<String, String>>,
    val createdPaymentId: String? = null,
    val removedPayments: List<CreditInvoicePayment> = emptyList(),
    val removedGeneratedTransactions: List<TransactionItem> = emptyList()
) {
    val totalCount: Int get() = previousTransactions.size + affectedFixedBillKeys.size
    val isNotEmpty: Boolean get() = totalCount > 0 || createdPaymentId != null || removedPayments.isNotEmpty()
}

data class AdvanceInvoiceResult(
    val success: Boolean,
    val errorReason: String? = null,
    val payment: CreditInvoicePayment? = null,
    val advanceTransaction: TransactionItem? = null
)

data class PartialPaymentResult(
    val success: Boolean,
    val errorReason: String? = null,
    val payment: CreditInvoicePayment? = null,
    val previousTransactions: List<TransactionItem> = emptyList(),
    val affectedFixedBillKeys: List<Pair<String, String>> = emptyList(),
    val carryoverTransaction: TransactionItem? = null,
    val chargeTransaction: TransactionItem? = null
)

data class ReopenInvoiceResult(
    val success: Boolean,
    val blockedReason: String? = null,
    val previousTransactions: List<TransactionItem> = emptyList(),
    val affectedFixedBillKeys: List<Pair<String, String>> = emptyList(),
    val removedPayments: List<CreditInvoicePayment> = emptyList(),
    val removedGeneratedTransactions: List<TransactionItem> = emptyList()
) {
    val totalCount: Int get() = previousTransactions.size + affectedFixedBillKeys.size
    val isNotEmpty: Boolean get() = totalCount > 0 || removedPayments.isNotEmpty()
}

data class AnticipateInstallmentsResult(
    val success: Boolean,
    val errorReason: String? = null,
    val previousItems: List<TransactionItem> = emptyList(),
    val updatedItems: List<TransactionItem> = emptyList()
)

class FinanceStore private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val helper = FinanceDbHelper(appContext)
    private val ioDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val ioScope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val stateLock = Any()
    private val mutationSeq = AtomicLong(0L)
    private val initialLoadComplete = CompletableDeferred<Unit>()

    private val _state = MutableStateFlow(FinanceUiState(isLoading = true))
    val state: StateFlow<FinanceUiState> = _state.asStateFlow()

    private val _hasAutoSnapshot = MutableStateFlow(false)
    val hasAutoSnapshotState: StateFlow<Boolean> = _hasAutoSnapshot.asStateFlow()

    private val _persistenceErrors = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val persistenceErrors: SharedFlow<String> = _persistenceErrors.asSharedFlow()

    init {
        ioScope.launch {
            refreshHasAutoSnapshotFlag()
            val loaded = runCatching { loadAll() }.getOrElse { err ->
                Log.e("FinanceStore", "Falha ao carregar dados iniciais: ${err.javaClass.simpleName}")
                FinanceUiState(isLoading = false)
            }
            val needsResync = synchronized(stateLock) {
                if (mutationSeq.get() == 0L) {
                    _state.value = loaded
                    false
                } else {
                    true
                }
            }
            if (!needsResync) {
                initialLoadComplete.complete(Unit)
                notifyWidgets()
            } else {
                // Mutações ocorreram durante o carregamento inicial: re-sincronizar após as escritas já enfileiradas
                ioScope.launch {
                    val synced = runCatching { loadAll() }.getOrElse { err ->
                        Log.e("FinanceStore", "Falha ao re-sincronizar dados iniciais: ${err.javaClass.simpleName}")
                        synchronized(stateLock) { _state.value.copy(isLoading = false) }
                    }
                    synchronized(stateLock) {
                        _state.value = synced
                    }
                    initialLoadComplete.complete(Unit)
                    notifyWidgets()
                }
            }
        }
    }

    private fun refreshHasAutoSnapshotFlag() {
        val hasAny = runCatching {
            val baseDir = runCatching { appContext.noBackupFilesDir }.getOrNull() ?: appContext.filesDir
            val dir = java.io.File(baseDir, "auto_backups")
            dir.exists() && dir.listFiles()?.isNotEmpty() == true
        }.getOrDefault(false)
        _hasAutoSnapshot.value = hasAny
    }

    suspend fun awaitLoaded(timeoutMs: Long = 5_000L): Boolean =
        withTimeoutOrNull(timeoutMs) {
            initialLoadComplete.await()
            true
        } ?: !_state.value.isLoading

    @VisibleForTesting
    internal suspend fun awaitIdle(timeoutMs: Long = 30_000L) {
        val job = ioScope.coroutineContext[Job] ?: return
        withTimeoutOrNull(timeoutMs) {
            initialLoadComplete.await()
            while (true) {
                val active = job.children.filter { it.isActive }.toList()
                if (active.isEmpty()) break
                active.joinAll()
            }
        }
    }

    @VisibleForTesting
    internal fun closeForTests() {
        runCatching { runBlocking { awaitIdle(10_000L) } }
        runCatching { ioScope.cancel() }
        runCatching { helper.close() }
    }

    private fun notifyWidgets() {
        runCatching {
            FinanceWidgetProvider.updateAllWidgets(appContext)
        }
    }

    private fun requireWrittenRow(rowId: Long, table: String) {
        if (rowId == -1L) {
            throw IllegalStateException("Falha ao gravar registro em $table")
        }
    }

    private fun launchPersistedMutation(
        tag: String,
        userErrorMessage: String = "Não foi possível salvar a alteração no banco de dados.",
        dbBlock: (SQLiteDatabase) -> Unit
    ) {
        mutationSeq.incrementAndGet()
        ioScope.launch {
            runCatching {
                val db = helper.writableDatabase
                dbBlock(db)
            }.onSuccess {
                notifyWidgets()
            }.onFailure { err ->
                Log.e("FinanceStore", "Falha ao persistir ($tag): ${err.javaClass.simpleName}")
                runCatching {
                    val reloaded = loadAll()
                    synchronized(stateLock) { _state.value = reloaded }
                }
                _persistenceErrors.tryEmit(userErrorMessage)
                notifyWidgets()
            }
        }
    }

    private inline fun <T> commitStateAndPersist(
        tag: String,
        userErrorMessage: String = "Não foi possível salvar a alteração no banco de dados.",
        reducer: (FinanceUiState) -> Pair<FinanceUiState, T>,
        crossinline shouldPersist: (T) -> Boolean = { true },
        crossinline dbBlock: (SQLiteDatabase, T) -> Unit
    ): T {
        return synchronized(stateLock) {
            val (nextState, payload) = reducer(_state.value)
            _state.value = nextState
            if (shouldPersist(payload)) {
                launchPersistedMutation(tag, userErrorMessage) { db ->
                    dbBlock(db, payload)
                }
            }
            payload
        }
    }

    private fun autoBackupDir(): java.io.File {
        val baseDir = runCatching { appContext.noBackupFilesDir }.getOrNull() ?: appContext.filesDir
        return java.io.File(baseDir, "auto_backups").apply {
            if (!exists()) mkdirs()
        }
    }

    private fun loadAll(): FinanceUiState {
        val db = helper.readableDatabase

        // Carrega categorias personalizadas ANTES de normalizar contas fixas, transações e orçamento
        val customCategories = mutableListOf<CustomCategory>()
        runCatching {
            db.rawQuery(
                "SELECT id, nome, layer, icon_key FROM custom_categories ORDER BY nome ASC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val nome = c.getString(1)?.trim().orEmpty()
                    if (nome.isNotEmpty() && !CategoryCatalog.isBuiltInExpenseCategory(nome)) {
                        val rawLayer = CategoryLayer.fromCode(c.getString(2))
                        val safeLayer = if (rawLayer == CategoryLayer.ESSENTIAL) CategoryLayer.ESSENTIAL else CategoryLayer.FLEXIBLE
                        customCategories.add(
                            CustomCategory(
                                id = c.getString(0),
                                nome = nome,
                                layer = safeLayer,
                                iconKey = CategoryKey.fromCode(c.getString(3))
                            )
                        )
                    }
                }
            }
        }
        CategoryCatalog.setCustomCategories(customCategories)

        val bills = mutableListOf<FixedBill>()
        val hasFimYmCol = hasTableColumn(db, "fixed_bills", "fim_ym")
        val hasBillCardIdCol = hasTableColumn(db, "fixed_bills", "card_id")
        val billsSql = buildString {
            append("SELECT id, nome, categoria, valor_cents, dia_vencimento, forma_pagamento, inicio_ym")
            if (hasFimYmCol) append(", fim_ym")
            if (hasBillCardIdCol) append(", card_id")
            append(" FROM fixed_bills ORDER BY dia_vencimento ASC, nome ASC")
        }
        db.rawQuery(billsSql, null).use { c ->
            while (c.moveToNext()) {
                val inicio = sanitizeInicioYm(c.getString(6) ?: "")
                var nextIdx = 7
                val fim = if (hasFimYmCol) sanitizeFimYm(c.getString(nextIdx++) ?: "", inicio) else ""
                val cardId = if (hasBillCardIdCol) c.getString(nextIdx) ?: "" else ""
                bills.add(
                    FixedBill(
                        id = c.getString(0),
                        nome = c.getString(1),
                        categoria = CategoryCatalog.normalizeCategory(c.getString(2)),
                        valor = MoneyUtil.fromCents(c.getLong(3)),
                        diaVencimento = c.getInt(4).coerceIn(1, 31),
                        formaPagamento = c.getString(5),
                        inicioYm = inicio,
                        fimYm = fim,
                        cardId = cardId
                    )
                )
            }
        }

        val paidKeys = mutableSetOf<String>()
        db.rawQuery("SELECT payment_key FROM fixed_bill_payments", null).use { c ->
            while (c.moveToNext()) paidKeys.add(c.getString(0))
        }

        val fixedIncomes = mutableListOf<FixedIncome>()
        runCatching {
            db.rawQuery(
                "SELECT id, nome, categoria, valor_cents, dia_recebimento, forma_recebimento, inicio_ym, fim_ym FROM fixed_incomes ORDER BY dia_recebimento ASC, nome ASC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    val inicio = sanitizeInicioYm(c.getString(6) ?: "")
                    val fim = sanitizeFimYm(c.getString(7) ?: "", inicio)
                    fixedIncomes.add(
                        FixedIncome(
                            id = c.getString(0),
                            nome = c.getString(1),
                            categoria = CategoryCatalog.normalizeIncomeCategory(c.getString(2)),
                            valor = MoneyUtil.fromCents(c.getLong(3)),
                            diaRecebimento = c.getInt(4).coerceIn(1, 31),
                            formaRecebimento = c.getString(5),
                            inicioYm = inicio,
                            fimYm = fim
                        )
                    )
                }
            }
        }

        val receivedFixedIncomeKeys = mutableSetOf<String>()
        runCatching {
            db.rawQuery("SELECT receipt_key FROM fixed_income_receipts", null).use { c ->
                while (c.moveToNext()) receivedFixedIncomeKeys.add(c.getString(0))
            }
        }

        val hasTxCardIdCol = hasTableColumn(db, "transactions", "card_id")
        val hasTxObsCol = hasTableColumn(db, "transactions", "observacao")
        val hasTxCreditEntryTypeCol = hasTableColumn(db, "transactions", "credit_entry_type")
        val hasTxOriginInvoiceYmCol = hasTableColumn(db, "transactions", "origin_invoice_ym")
        val txsSql = buildString {
            append("SELECT id, tipo, nome, valor_cents, categoria, data_iso, forma_pagamento, status, fatura_ym, fatura_dia, installment_group_id")
            if (hasTxCardIdCol) append(", card_id")
            if (hasTxObsCol) append(", observacao")
            if (hasTxCreditEntryTypeCol) append(", credit_entry_type")
            if (hasTxOriginInvoiceYmCol) append(", origin_invoice_ym")
            append(" FROM transactions ORDER BY data_iso DESC, rowid DESC")
        }
        val txs = mutableListOf<TransactionItem>()
        db.rawQuery(txsSql, null).use { c ->
            while (c.moveToNext()) {
                val tipo = TransactionType.fromCode(c.getString(1))
                val rawDataIso = c.getString(5)
                if (runCatching { LocalDate.parse(rawDataIso) }.isFailure) {
                    Log.w("FinanceStore", "Transação carregada com data_iso inválida no banco.")
                }
                var extraIdx = 11
                val txCardId = if (hasTxCardIdCol) c.getString(extraIdx++) ?: "" else ""
                val txObs = if (hasTxObsCol) c.getString(extraIdx++) ?: "" else ""
                val txCreditEntryType = if (hasTxCreditEntryTypeCol) {
                    CreditEntryType.fromCode(c.getString(extraIdx++))
                } else {
                    CreditEntryType.PURCHASE
                }
                val txOriginInvoiceYm = if (hasTxOriginInvoiceYmCol) {
                    c.getString(extraIdx)?.trim().orEmpty()
                } else {
                    ""
                }
                txs.add(
                    TransactionItem(
                        id = c.getString(0),
                        tipo = tipo,
                        nome = c.getString(2),
                        valor = MoneyUtil.fromCents(c.getLong(3)),
                        categoria = if (tipo == TransactionType.INCOME) {
                            c.getString(4)?.trim().orEmpty().ifEmpty { "Salário" }
                        } else {
                            CategoryCatalog.normalizeCategory(c.getString(4))
                        },
                        dataIso = rawDataIso,
                        formaPagamento = c.getString(6),
                        status = PaymentStatus.fromCode(c.getString(7)),
                        faturaYm = c.getString(8) ?: "",
                        faturaDia = c.getInt(9),
                        installmentGroupId = c.getString(10) ?: "",
                        cardId = txCardId,
                        observacao = txObs,
                        creditEntryType = txCreditEntryType,
                        originInvoiceYm = txOriginInvoiceYm
                    )
                )
            }
        }

        val goals = mutableListOf<GoalItem>()
        db.rawQuery("SELECT id, nome, meta_cents, is_divida FROM goals ORDER BY is_divida DESC, rowid ASC", null)
            .use { c ->
                while (c.moveToNext()) {
                    goals.add(
                        GoalItem(
                            id = c.getString(0),
                            nome = c.getString(1),
                            metaValor = MoneyUtil.fromCents(c.getLong(2)),
                            isDivida = c.getInt(3) == 1
                        )
                    )
                }
            }

        val ledger = mutableListOf<GoalLedgerItem>()
        db.rawQuery(
            "SELECT id, goal_id, valor_cents, data_iso, observacao FROM goal_ledger ORDER BY data_iso DESC, rowid DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                ledger.add(
                    GoalLedgerItem(
                        id = c.getString(0),
                        goalId = c.getString(1),
                        valor = MoneyUtil.fromCents(c.getLong(2)),
                        dataIso = c.getString(3),
                        observacao = c.getString(4)
                    )
                )
            }
        }

        var settings = AppSettings()
        var migratedLegacyAllocation = false
        db.rawQuery("SELECT * FROM settings WHERE id = 1", null).use { c ->
            if (c.moveToFirst()) {
                fun colInt(name: String, defaultVal: Int): Int {
                    val idx = c.getColumnIndex(name)
                    return if (idx >= 0 && !c.isNull(idx)) c.getInt(idx) else defaultVal
                }
                fun colLong(name: String, defaultVal: Long): Long {
                    val idx = c.getColumnIndex(name)
                    return if (idx >= 0 && !c.isNull(idx)) c.getLong(idx) else defaultVal
                }
                fun colStr(name: String, defaultVal: String): String {
                    val idx = c.getColumnIndex(name)
                    return if (idx >= 0 && !c.isNull(idx)) (c.getString(idx) ?: defaultVal) else defaultVal
                }

                val allocJson = colStr("budget_allocation_json", "")
                val biometricEnabled = colInt("biometric_lock_enabled", 0) == 1
                val savedTheme = colStr("theme_mode", "SISTEMA").takeIf { it.isNotBlank() } ?: "SISTEMA"
                val onboardingDone = colInt("onboarding_completed", 1) == 1
                val isMensalUnico = colInt("mensal_unico", 0) == 1
                val diaPagUnico = colInt("dia_pagamento_unico", 1).coerceIn(1, 31)
                val diaPagQ1 = colInt("dia_pagamento_q1", 1).coerceIn(1, 31)
                val diaPagQ2 = colInt("dia_pagamento_q2", 15).coerceIn(1, 31)

                val sal01 = MoneyUtil.fromCents(colLong("salario_01_cents", 0L))
                val sal15 = if (isMensalUnico) MoneyUtil.ZERO else MoneyUtil.fromCents(colLong("salario_15_cents", 0L))
                val rawAllocation = CategoryBudgetAllocation.fromJsonStringOrNull(allocJson) ?: run {
                    Log.w("FinanceStore", "budget_allocation_json corrompido no banco; usando alocação vazia.")
                    CategoryBudgetAllocation()
                }
                val resolvedAllocation = if (rawAllocation.isLegacy) {
                    migratedLegacyAllocation = true
                    val standardIncomeCents = MoneyUtil.toCents(if (isMensalUnico) sal01 else sal01 + sal15)
                    migrateAllocationFromPercentages(
                        legacyPercentages = rawAllocation.legacyPercentages.orEmpty(),
                        legacyGoalsPercentage = rawAllocation.legacyGoalsPercentage,
                        incomeCents = standardIncomeCents
                    )
                } else {
                    rawAllocation
                }

                settings = AppSettings(
                    salarioDia01 = sal01,
                    salarioDia15 = sal15,
                    tetoVariavel = MoneyUtil.fromCents(colLong("teto_variavel_cents", 0L)),
                    colchaoValor = MoneyUtil.fromCents(colLong("colchao_cents", 0L)),
                    colchaoMeses = colStr("colchao_meses", ""),
                    ocultarSaldos = colInt("ocultar_saldos", 0) == 1,
                    diaFechamentoCartao = colInt("dia_fechamento_cartao", 8).coerceIn(1, 31),
                    diaVencimentoCartao = colInt("dia_vencimento_cartao", 15).coerceIn(1, 31),
                    lembretesAtivos = colInt("lembretes_ativos", 0) == 1,
                    lembreteHora = colInt("lembrete_hora", 9).coerceIn(0, 23),
                    lembreteMinuto = colInt("lembrete_minuto", 0).coerceIn(0, 59),
                    lembreteDiasAntecedencia = colInt("lembrete_dias_antecedencia", 1).coerceIn(0, 7),
                    budgetAllocation = resolvedAllocation,
                    biometricLockEnabled = biometricEnabled,
                    themeMode = savedTheme,
                    onboardingCompleted = onboardingDone,
                    mensalUnico = isMensalUnico,
                    diaPagamentoUnico = diaPagUnico,
                    diaPagamentoQ1 = diaPagQ1,
                    diaPagamentoQ2 = diaPagQ2,
                    handledRolloverMonths = sanitizeColchaoMeses(colStr("handled_rollover_months", "")),
                    lastBackupIso = sanitizeIsoDate(colStr("last_backup_iso", "")),
                    backupReminderSnoozedUntilIso = sanitizeIsoDate(colStr("backup_reminder_snoozed_until_iso", ""))
                )
            }
        }

        if (migratedLegacyAllocation) {
            runCatching {
                helper.writableDatabase.update(
                    "settings",
                    ContentValues().apply {
                        put("budget_allocation_json", settings.budgetAllocation.toJsonString())
                    },
                    "id = 1",
                    null
                )
            }
        }

        val creditCards = mutableListOf<CreditCard>()
        val hasCardLimiteCol = hasTableColumn(db, "credit_cards", "limite_cents")
        val hasCardPresetCol = hasTableColumn(db, "credit_cards", "bank_preset_id")
        val hasCardColorCol = hasTableColumn(db, "credit_cards", "color_hex")
        val hasCardBrandCol = hasTableColumn(db, "credit_cards", "card_brand")
        val hasCardArchivedCol = hasTableColumn(db, "credit_cards", "is_archived")
        val hasCardInitialsCol = hasTableColumn(db, "credit_cards", "custom_initials")
        val hasCardLastDigitsCol = hasTableColumn(db, "credit_cards", "last_digits")
        val cardsSql = buildString {
            append("SELECT id, nome, dia_fechamento, dia_vencimento, is_default")
            if (hasCardLimiteCol) append(", limite_cents")
            if (hasCardPresetCol) append(", bank_preset_id")
            if (hasCardColorCol) append(", color_hex")
            if (hasCardBrandCol) append(", card_brand")
            if (hasCardArchivedCol) append(", is_archived")
            if (hasCardInitialsCol) append(", custom_initials")
            if (hasCardLastDigitsCol) append(", last_digits")
            append(" FROM credit_cards ORDER BY ")
            if (hasCardArchivedCol) append("is_archived ASC, ")
            append("is_default DESC, nome ASC")
        }
        runCatching {
            db.rawQuery(cardsSql, null).use { c ->
                while (c.moveToNext()) {
                    var idx = 5
                    val limiteVal = if (hasCardLimiteCol) {
                        MoneyUtil.fromCents(c.getLong(idx++).coerceAtLeast(0L))
                    } else {
                        MoneyUtil.ZERO
                    }
                    val bankPresetId = if (hasCardPresetCol) {
                        c.getString(idx++)?.trim()?.uppercase(java.util.Locale.ROOT).orEmpty().ifEmpty { "CUSTOM" }
                    } else {
                        "CUSTOM"
                    }
                    val colorHex = if (hasCardColorCol) c.getString(idx++)?.trim().orEmpty() else ""
                    val cardBrand = if (hasCardBrandCol) c.getString(idx++)?.trim().orEmpty() else ""
                    val isArchived = if (hasCardArchivedCol) c.getInt(idx++) == 1 else false
                    val customInitials = if (hasCardInitialsCol) {
                        c.getString(idx++)?.trim()?.uppercase(java.util.Locale.ROOT).orEmpty().take(2)
                    } else {
                        ""
                    }
                    val lastDigits = if (hasCardLastDigitsCol) {
                        c.getString(idx)?.filter { it.isDigit() }?.take(4).orEmpty()
                    } else {
                        ""
                    }
                    creditCards.add(
                        CreditCard(
                            id = c.getString(0),
                            nome = c.getString(1),
                            diaFechamento = c.getInt(2).coerceIn(1, 31),
                            diaVencimento = c.getInt(3).coerceIn(1, 31),
                            isDefault = c.getInt(4) == 1,
                            limite = limiteVal,
                            bankPresetId = bankPresetId,
                            colorHex = colorHex,
                            cardBrand = cardBrand,
                            isArchived = isArchived,
                            customInitials = customInitials,
                            lastDigits = lastDigits
                        )
                    )
                }
            }
        }

        val creditInvoicePayments = mutableListOf<CreditInvoicePayment>()
        runCatching {
            db.rawQuery(
                "SELECT id, card_id, invoice_ym, payment_date_iso, amount_cents, kind, payment_method, settled_tx_ids, settled_fixed_keys, generated_tx_ids, observacao FROM credit_invoice_payments ORDER BY payment_date_iso DESC, rowid DESC",
                null
            ).use { c ->
                while (c.moveToNext()) {
                    creditInvoicePayments.add(
                        CreditInvoicePayment(
                            id = c.getString(0),
                            cardId = c.getString(1) ?: "",
                            invoiceYm = c.getString(2) ?: "",
                            paymentDateIso = c.getString(3) ?: "",
                            amountCents = c.getLong(4).coerceAtLeast(0L),
                            kind = CreditPaymentKind.fromCode(c.getString(5)),
                            paymentMethod = c.getString(6)?.ifBlank { "Pix" } ?: "Pix",
                            settledTransactionIds = decodeStringList(c.getString(7) ?: "[]"),
                            settledFixedBillKeys = decodeStringList(c.getString(8) ?: "[]"),
                            generatedTransactionIds = decodeStringList(c.getString(9) ?: "[]"),
                            observacao = c.getString(10) ?: ""
                        )
                    )
                }
            }
        }

        return FinanceUiState(
            fixedBills = bills,
            paidFixedKeys = paidKeys,
            transactions = txs,
            goals = goals,
            goalLedger = ledger,
            settings = settings,
            isLoading = false,
            fixedIncomes = fixedIncomes,
            receivedFixedIncomeKeys = receivedFixedIncomeKeys,
            creditCards = creditCards,
            customCategories = customCategories,
            creditInvoicePayments = creditInvoicePayments
        )
    }

    private fun hasTableColumn(db: SQLiteDatabase, table: String, column: String): Boolean =
        runCatching {
            db.rawQuery("PRAGMA table_info($table)", null).use { info ->
                val idx = info.getColumnIndex("name")
                var found = false
                while (info.moveToNext()) {
                    if (idx >= 0 && info.getString(idx).equals(column, ignoreCase = true)) {
                        found = true
                        break
                    }
                }
                found
            }
        }.getOrDefault(false)

    private fun sanitizeInicioYm(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching { YearMonth.parse(trimmed).toString() }.getOrElse {
            Log.w("FinanceStore", "inicioYm inválido descartado ao normalizar conta fixa.")
            ""
        }
    }

    private fun sanitizeFimYm(raw: String, inicioYm: String = ""): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val parsedFim = runCatching { YearMonth.parse(trimmed) }.getOrNull() ?: run {
            Log.w("FinanceStore", "fimYm inválido descartado ao normalizar conta fixa.")
            return ""
        }
        val parsedInicio = inicioYm.takeIf { it.isNotBlank() }?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        return if (parsedInicio != null && parsedFim.isBefore(parsedInicio)) {
            parsedInicio.toString()
        } else {
            parsedFim.toString()
        }
    }

    private fun normalizeTx(item: TransactionItem): TransactionItem {
        val safeId = item.id.trim().replace("|", "_").ifEmpty { UUID.randomUUID().toString() }
        val safeNome = item.nome.trim().ifEmpty { "Sem descrição" }
        val safeValor = item.valor.max(MoneyUtil.ZERO)
        val safeForma = item.formaPagamento.trim().ifEmpty { "Pix" }
        val safeDataIso = runCatching { LocalDate.parse(item.dataIso.trim()).toString() }.getOrElse {
            Log.w("FinanceStore", "dataIso inválida normalizada para data atual.")
            LocalDate.now().toString()
        }
        val safeFaturaYm = if (item.faturaYm.isBlank()) {
            ""
        } else {
            runCatching { YearMonth.parse(item.faturaYm.trim()).toString() }.getOrElse {
                Log.w("FinanceStore", "faturaYm inválida descartada ao normalizar transação.")
                ""
            }
        }
        val normalizedCat = if (item.tipo == TransactionType.INCOME) {
            item.categoria.trim().ifEmpty { "Salário" }
        } else {
            CategoryCatalog.normalizeCategory(item.categoria)
        }
        val isCreditItem = isCreditPaymentMethod(safeForma)
        val safeOriginInvoiceYm = if (item.originInvoiceYm.isBlank()) {
            ""
        } else {
            runCatching { YearMonth.parse(item.originInvoiceYm.trim()).toString() }.getOrElse {
                Log.w("FinanceStore", "originInvoiceYm inválida descartada ao normalizar transação.")
                ""
            }
        }
        return item.copy(
            id = safeId,
            nome = safeNome,
            valor = safeValor,
            categoria = normalizedCat,
            dataIso = safeDataIso,
            formaPagamento = safeForma,
            faturaYm = safeFaturaYm,
            faturaDia = item.faturaDia.coerceIn(0, 31),
            cardId = if (isCreditItem) item.cardId.trim().replace("|", "_") else "",
            observacao = item.observacao.trim().take(240),
            creditEntryType = if (isCreditItem) item.creditEntryType else CreditEntryType.PURCHASE,
            originInvoiceYm = if (isCreditItem) safeOriginInvoiceYm else ""
        )
    }

    private fun encodeStringList(list: List<String>): String {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeStringList(raw: String): List<String> =
        runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i, "")
                    if (v.isNotEmpty()) add(v)
                }
            }
        }.getOrDefault(emptyList())

    private fun creditInvoicePaymentToContentValues(p: CreditInvoicePayment): ContentValues =
        ContentValues().apply {
            put("id", p.id)
            put("card_id", p.cardId)
            put("invoice_ym", p.invoiceYm)
            put("payment_date_iso", p.paymentDateIso)
            put("amount_cents", p.amountCents.coerceAtLeast(0L))
            put("kind", p.kind.code)
            put("payment_method", p.paymentMethod.ifBlank { "Pix" })
            put("settled_tx_ids", encodeStringList(p.settledTransactionIds))
            put("settled_fixed_keys", encodeStringList(p.settledFixedBillKeys))
            put("generated_tx_ids", encodeStringList(p.generatedTransactionIds))
            put("observacao", p.observacao.trim().take(240))
        }

    private fun normalizeBill(bill: FixedBill): FixedBill {
        val cleanInicio = sanitizeInicioYm(bill.inicioYm)
        val safeForma = bill.formaPagamento.trim().ifEmpty { "Pix" }
        return bill.copy(
            id = bill.id.trim().replace("|", "_").ifEmpty { UUID.randomUUID().toString() },
            nome = bill.nome.trim().ifEmpty { "Conta fixa" },
            valor = bill.valor.max(MoneyUtil.ZERO),
            categoria = CategoryCatalog.normalizeCategory(bill.categoria),
            diaVencimento = bill.diaVencimento.coerceIn(1, 31),
            formaPagamento = safeForma,
            inicioYm = cleanInicio,
            fimYm = sanitizeFimYm(bill.fimYm, cleanInicio),
            cardId = if (isCreditPaymentMethod(safeForma)) bill.cardId.trim().replace("|", "_") else ""
        )
    }

    private fun normalizeCreditCard(card: CreditCard): CreditCard =
        card.copy(
            id = card.id.trim().replace("|", "_").ifEmpty { UUID.randomUUID().toString() },
            nome = card.nome.trim().ifEmpty { "Cartão" },
            diaFechamento = card.diaFechamento.coerceIn(1, 31),
            diaVencimento = card.diaVencimento.coerceIn(1, 31),
            limite = card.limite.max(MoneyUtil.ZERO),
            bankPresetId = card.bankPresetId.trim().uppercase(java.util.Locale.ROOT).ifEmpty { "CUSTOM" },
            colorHex = card.colorHex.trim().take(16),
            cardBrand = card.cardBrand.trim().take(24),
            customInitials = card.customInitials.trim().uppercase(java.util.Locale.ROOT).take(2),
            lastDigits = card.lastDigits.filter { it.isDigit() }.take(4)
        )

    private fun upsertCreditCardRow(db: SQLiteDatabase, card: CreditCard) {
        val values = ContentValues().apply {
            put("id", card.id)
            put("nome", card.nome)
            put("dia_fechamento", card.diaFechamento)
            put("dia_vencimento", card.diaVencimento)
            put("is_default", if (card.isDefault) 1 else 0)
            put("limite_cents", MoneyUtil.toCents(card.limite).coerceAtLeast(0L))
            put("bank_preset_id", card.bankPresetId)
            put("color_hex", card.colorHex)
            put("card_brand", card.cardBrand)
            put("is_archived", if (card.isArchived) 1 else 0)
            put("custom_initials", card.customInitials)
            put("last_digits", card.lastDigits)
        }
        val updated = db.update("credit_cards", values, "id = ?", arrayOf(card.id))
        if (updated == 0) {
            db.insertOrThrow("credit_cards", null, values)
        }
    }

    private fun normalizeFixedIncome(income: FixedIncome): FixedIncome {
        val cleanInicio = sanitizeInicioYm(income.inicioYm)
        return income.copy(
            id = income.id.trim().replace("|", "_").ifEmpty { UUID.randomUUID().toString() },
            nome = income.nome.trim().ifEmpty { "Receita recorrente" },
            valor = income.valor.max(MoneyUtil.ZERO),
            categoria = CategoryCatalog.normalizeIncomeCategory(income.categoria),
            diaRecebimento = income.diaRecebimento.coerceIn(1, 31),
            formaRecebimento = income.formaRecebimento.trim().ifEmpty { "Pix" },
            inicioYm = cleanInicio,
            fimYm = sanitizeFimYm(income.fimYm, cleanInicio)
        )
    }

    private fun normalizeGoal(goal: GoalItem): GoalItem =
        goal.copy(
            id = goal.id.trim().replace("|", "_").ifEmpty { UUID.randomUUID().toString() },
            nome = goal.nome.trim().ifEmpty { "Meta" },
            metaValor = goal.metaValor.max(MoneyUtil.ZERO)
        )

    private fun sanitizeIsoDate(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        return runCatching { LocalDate.parse(trimmed).toString() }.getOrDefault("")
    }

    private fun sanitizeColchaoMeses(raw: String): String {
        if (raw.isBlank()) return ""
        return raw.split(",")
            .map { it.trim() }
            .filter { token -> token.isNotEmpty() && runCatching { YearMonth.parse(token) }.isSuccess }
            .distinct()
            .joinToString(", ")
    }

    private fun sanitizeThemeMode(raw: String): String {
        val candidate = raw.trim().uppercase(java.util.Locale.ROOT)
        return if (candidate in VALID_THEME_MODES) candidate else "SISTEMA"
    }

    private fun transactionToContentValues(item: TransactionItem): ContentValues =
        ContentValues().apply {
            put("id", item.id)
            put("tipo", item.tipo.code)
            put("nome", item.nome)
            put("valor_cents", MoneyUtil.toCents(item.valor))
            put("categoria", item.categoria)
            put("data_iso", item.dataIso)
            put("forma_pagamento", item.formaPagamento)
            put("status", item.status.code)
            put("fatura_ym", item.faturaYm)
            put("fatura_dia", item.faturaDia)
            put("installment_group_id", item.installmentGroupId)
            put("card_id", item.cardId)
            put("observacao", item.observacao)
            put("credit_entry_type", item.creditEntryType.code)
            put("origin_invoice_ym", item.originInvoiceYm)
        }

    private fun settingsToContentValues(sanitized: AppSettings): ContentValues =
        ContentValues().apply {
            put("id", 1)
            put("salario_01_cents", MoneyUtil.toCents(sanitized.salarioDia01))
            put("salario_15_cents", MoneyUtil.toCents(sanitized.salarioDia15))
            put("teto_variavel_cents", MoneyUtil.toCents(sanitized.tetoVariavel))
            put("colchao_cents", MoneyUtil.toCents(sanitized.colchaoValor))
            put("colchao_meses", sanitized.colchaoMeses)
            put("ocultar_saldos", if (sanitized.ocultarSaldos) 1 else 0)
            put("dia_fechamento_cartao", sanitized.diaFechamentoCartao)
            put("dia_vencimento_cartao", sanitized.diaVencimentoCartao)
            put("lembretes_ativos", if (sanitized.lembretesAtivos) 1 else 0)
            put("lembrete_hora", sanitized.lembreteHora)
            put("lembrete_minuto", sanitized.lembreteMinuto)
            put("lembrete_dias_antecedencia", sanitized.lembreteDiasAntecedencia)
            put("budget_allocation_json", sanitized.budgetAllocation.toJsonString())
            put("biometric_lock_enabled", if (sanitized.biometricLockEnabled) 1 else 0)
            put("theme_mode", sanitized.themeMode)
            put("onboarding_completed", if (sanitized.onboardingCompleted) 1 else 0)
            put("mensal_unico", if (sanitized.mensalUnico) 1 else 0)
            put("dia_pagamento_unico", sanitized.diaPagamentoUnico)
            put("dia_pagamento_q1", sanitized.diaPagamentoQ1)
            put("dia_pagamento_q2", sanitized.diaPagamentoQ2)
            put("handled_rollover_months", sanitized.handledRolloverMonths)
            put("last_backup_iso", sanitized.lastBackupIso)
            put("backup_reminder_snoozed_until_iso", sanitized.backupReminderSnoozedUntilIso)
        }

    private fun upsertTransactionRow(db: SQLiteDatabase, item: TransactionItem) {
        val values = transactionToContentValues(item)
        val updated = db.update("transactions", values, "id = ?", arrayOf(item.id))
        if (updated == 0) {
            requireWrittenRow(db.insertOrThrow("transactions", null, values), "transactions")
        }
    }

    fun upsertTransaction(item: TransactionItem) {
        val normalized = normalizeTx(item)
        commitStateAndPersist(
            tag = "upsertTransaction",
            reducer = { cur ->
                val exists = cur.transactions.any { it.id == normalized.id }
                val nextTxs = if (exists) {
                    cur.transactions.map { if (it.id == normalized.id) normalized else it }
                } else {
                    listOf(normalized) + cur.transactions
                }.sortedByDescending { it.dataIso }
                cur.copy(transactions = nextTxs) to normalized
            }
        ) { db, saved ->
            upsertTransactionRow(db, saved)
        }
    }

    fun upsertTransactionsBatch(items: List<TransactionItem>) {
        if (items.isEmpty()) return
        val normalizedItems = items.map(::normalizeTx)
        val byId = normalizedItems.associateBy { it.id }
        commitStateAndPersist(
            tag = "upsertTransactionsBatch",
            reducer = { cur ->
                val remaining = cur.transactions.filterNot { byId.containsKey(it.id) }
                val nextTxs = (normalizedItems + remaining).sortedByDescending { it.dataIso }
                cur.copy(transactions = nextTxs) to normalizedItems
            }
        ) { db, batch ->
            db.beginTransaction()
            try {
                // Insere em ordem reversa para que o primeiro item do lote receba o maior rowid
                // e mantenha exatamente a mesma ordem após ORDER BY data_iso DESC, rowid DESC
                batch.asReversed().forEach { item ->
                    requireWrittenRow(
                        db.insertWithOnConflict(
                            "transactions",
                            null,
                            transactionToContentValues(item),
                            SQLiteDatabase.CONFLICT_REPLACE
                        ),
                        "transactions"
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun deleteTransaction(id: String) {
        val rolloverYm = if (id.startsWith("rollover-")) {
            runCatching { YearMonth.parse(id.removePrefix("rollover-")) }.getOrNull()
        } else {
            null
        }
        commitStateAndPersist(
            tag = "deleteTransaction",
            reducer = { cur ->
                val nextTxs = cur.transactions.filterNot { it.id == id }
                val removed = nextTxs.size != cur.transactions.size
                val nextSettings = if (removed && rolloverYm != null) {
                    cur.settings.copy(
                        handledRolloverMonths = withHandledRolloverMonth(
                            cur.settings.handledRolloverMonths,
                            rolloverYm,
                            include = false
                        )
                    )
                } else {
                    cur.settings
                }
                val settingsChanged = nextSettings != cur.settings
                cur.copy(transactions = nextTxs, settings = nextSettings) to Triple(removed, if (settingsChanged) nextSettings else null, id)
            },
            shouldPersist = { it.first }
        ) { db, (_, updatedSettings, targetId) ->
            db.beginTransaction()
            try {
                db.delete("transactions", "id = ?", arrayOf(targetId))
                if (updatedSettings != null) {
                    persistSettingsRow(db, updatedSettings)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun deleteTransactionsByIds(ids: List<String>) {
        if (ids.isEmpty()) return
        val idSet = ids.toSet()
        commitStateAndPersist(
            tag = "deleteTransactionsByIds",
            reducer = { cur ->
                val nextTxs = cur.transactions.filterNot { idSet.contains(it.id) }
                cur.copy(transactions = nextTxs) to ids
            }
        ) { db, targetIds ->
            db.beginTransaction()
            try {
                targetIds.forEach { id ->
                    db.delete("transactions", "id = ?", arrayOf(id))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun toggleTransactionStatus(item: TransactionItem) {
        val next = if (item.status == PaymentStatus.PAID_OR_RECEIVED) {
            PaymentStatus.PENDING
        } else {
            PaymentStatus.PAID_OR_RECEIVED
        }
        upsertTransaction(item.copy(status = next))
    }

    fun advanceFixedBillPayment(
        bill: FixedBill,
        targetMonth: YearMonth,
        amount: BigDecimal,
        paymentMethod: String,
        paymentDate: LocalDate = LocalDate.now()
    ): TransactionItem? {
        val sanitizedAmount = amount.setScale(2, java.math.RoundingMode.HALF_UP)
        if (sanitizedAmount <= MoneyUtil.ZERO) return null
        val normalizedBill = normalizeBill(bill)
        val paidKey = "$targetMonth|${normalizedBill.id}"
        val tx = normalizeTx(
            TransactionItem(
                id = advanceFixedTransactionId(targetMonth, normalizedBill.id),
                tipo = TransactionType.EXPENSE,
                nome = "${normalizedBill.nome} (antecipada de ${formatMesCurtoRollover(targetMonth)})",
                valor = sanitizedAmount,
                categoria = CategoryCatalog.normalizeCategory(normalizedBill.categoria),
                dataIso = paymentDate.toString(),
                formaPagamento = paymentMethod,
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        return commitStateAndPersist(
            tag = "advanceFixedBillPayment",
            reducer = { cur ->
                val exists = cur.transactions.any { it.id == tx.id }
                val nextTxs = if (exists) {
                    cur.transactions.map { if (it.id == tx.id) tx else it }
                } else {
                    listOf(tx) + cur.transactions
                }.sortedByDescending { it.dataIso }
                val removeKey = cur.paidFixedKeys.contains(paidKey)
                val nextPaidKeys = if (removeKey) cur.paidFixedKeys - paidKey else cur.paidFixedKeys
                cur.copy(transactions = nextTxs, paidFixedKeys = nextPaidKeys) to (tx to removeKey)
            }
        ) { db, (savedTx, shouldDeleteKey) ->
            db.beginTransaction()
            try {
                upsertTransactionRow(db, savedTx)
                if (shouldDeleteKey) {
                    db.delete("fixed_bill_payments", "payment_key = ?", arrayOf(paidKey))
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }.first
    }

    fun advanceCreditTransaction(
        original: TransactionItem,
        payNowWithCash: Boolean,
        amount: BigDecimal,
        cashPaymentMethod: String,
        targetMonthNow: YearMonth,
        paymentDate: LocalDate = LocalDate.now()
    ): TransactionItem? {
        val sanitizedAmount = amount.setScale(2, java.math.RoundingMode.HALF_UP)
        if (sanitizedAmount <= MoneyUtil.ZERO) return null
        val origYm = original.effectiveYearMonth()
        val suffix = " (antecipada de ${formatMesCurtoRollover(origYm)})"
        val updatedName = if (original.nome.contains("antecipada de", ignoreCase = true)) {
            original.nome
        } else {
            "${original.nome}$suffix"
        }
        val updated = if (payNowWithCash) {
            original.copy(
                nome = updatedName,
                valor = sanitizedAmount,
                dataIso = paymentDate.toString(),
                formaPagamento = cashPaymentMethod,
                status = PaymentStatus.PAID_OR_RECEIVED,
                faturaYm = "",
                faturaDia = 0,
                cardId = ""
            )
        } else {
            original.copy(
                nome = updatedName,
                valor = sanitizedAmount,
                faturaYm = targetMonthNow.toString(),
                status = PaymentStatus.PENDING
            )
        }
        upsertTransaction(updated)
        return updated
    }

    private data class PayInvoiceCommit(
        val pendentes: List<TransactionItem>,
        val prePaymentState: FinanceUiState?,
        val paidList: List<TransactionItem>,
        val fixedBillKeysToMarkPaid: List<Pair<String, String>> = emptyList(),
        val createdPayment: CreditInvoicePayment? = null
    )

    fun payCreditInvoiceFull(
        anoMes: YearMonth,
        cardId: String? = null,
        paymentDate: LocalDate = LocalDate.now(),
        paymentMethod: String = "Pix",
        today: LocalDate = paymentDate
    ): CreditInvoiceActionResult {
        val ymStr = anoMes.toString()
        val safeMethod = paymentMethod.trim().ifEmpty { "Pix" }
        val commit = commitStateAndPersist(
            tag = "payCreditInvoiceForMonth",
            reducer = { cur ->
                val txsDoMes = cur.transactions.filter { it.effectiveYearMonth() == anoMes }
                val pendingNow = txsDoMes.filter {
                    it.tipo == TransactionType.EXPENSE &&
                        it.isCredit() &&
                        it.status == PaymentStatus.PENDING &&
                        matchesCreditCardFilter(it.cardId, cardId, cur)
                }
                val creditFixedBillsToPay = activeFixedBillsOf(anoMes, cur, txsDoMes, YearMonth.from(today))
                    .filter { bill ->
                        isCreditPaymentMethod(bill.formaPagamento) &&
                            !cur.paidFixedKeys.contains("$ymStr|${bill.id}") &&
                            matchesCreditCardFilter(bill.cardId, cardId, cur)
                    }
                    .map { bill -> "$ymStr|${bill.id}" to bill.id }

                if (pendingNow.isEmpty() && creditFixedBillsToPay.isEmpty()) {
                    cur to PayInvoiceCommit(emptyList(), null, emptyList(), emptyList(), null)
                } else {
                    val summary = calculateInvoiceSummary(
                        invoiceYm = anoMes,
                        state = cur,
                        selectedCardId = cardId,
                        today = today
                    )
                    val paymentAmountCents = summary.pendingTotalCents.coerceAtLeast(0L)
                    val payment = CreditInvoicePayment(
                        id = UUID.randomUUID().toString(),
                        cardId = cardId?.trim().orEmpty(),
                        invoiceYm = ymStr,
                        paymentDateIso = paymentDate.toString(),
                        amountCents = paymentAmountCents,
                        kind = CreditPaymentKind.FULL,
                        paymentMethod = safeMethod,
                        settledTransactionIds = pendingNow.map { it.id },
                        settledFixedBillKeys = creditFixedBillsToPay.map { it.first }
                    )
                    val nextPaidMap = pendingNow.associate { it.id to it.copy(status = PaymentStatus.PAID_OR_RECEIVED) }
                    val nextPaidFixedKeys = cur.paidFixedKeys + creditFixedBillsToPay.map { it.first }
                    val nextState = cur.copy(
                        transactions = if (nextPaidMap.isEmpty()) cur.transactions else cur.transactions.map { nextPaidMap[it.id] ?: it },
                        paidFixedKeys = nextPaidFixedKeys,
                        creditInvoicePayments = listOf(payment) + cur.creditInvoicePayments
                    )
                    nextState to PayInvoiceCommit(
                        pendentes = pendingNow,
                        prePaymentState = cur,
                        paidList = nextPaidMap.values.toList(),
                        fixedBillKeysToMarkPaid = creditFixedBillsToPay,
                        createdPayment = payment
                    )
                }
            },
            shouldPersist = { it.pendentes.isNotEmpty() || it.fixedBillKeysToMarkPaid.isNotEmpty() }
        ) { db, payload ->
            payload.prePaymentState?.let { preState ->
                saveAutoSafetySnapshotContent("fatura_${anoMes}", exportBackupJsonFromState(preState))
            }
            db.beginTransaction()
            try {
                payload.paidList.forEach { paidTx ->
                    requireWrittenRow(
                        db.insertWithOnConflict(
                            "transactions",
                            null,
                            transactionToContentValues(paidTx),
                            SQLiteDatabase.CONFLICT_REPLACE
                        ),
                        "transactions"
                    )
                }
                payload.fixedBillKeysToMarkPaid.forEach { (paymentKey, billId) ->
                    db.insertWithOnConflict("fixed_bill_payments", null, ContentValues().apply {
                        put("payment_key", paymentKey)
                        put("bill_id", billId)
                    }, SQLiteDatabase.CONFLICT_IGNORE)
                }
                payload.createdPayment?.let { payment ->
                    requireWrittenRow(
                        db.insertWithOnConflict(
                            "credit_invoice_payments",
                            null,
                            creditInvoicePaymentToContentValues(payment),
                            SQLiteDatabase.CONFLICT_REPLACE
                        ),
                        "credit_invoice_payments"
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (commit.createdPayment != null || commit.pendentes.isNotEmpty() || commit.fixedBillKeysToMarkPaid.isNotEmpty()) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
        }
        return CreditInvoiceActionResult(
            previousTransactions = commit.pendentes,
            affectedFixedBillKeys = commit.fixedBillKeysToMarkPaid,
            createdPaymentId = commit.createdPayment?.id
        )
    }

    fun payCreditInvoiceDetailed(
        anoMes: YearMonth,
        cardId: String? = null,
        paymentDate: LocalDate = LocalDate.now(),
        paymentMethod: String = "Pix"
    ): CreditInvoiceActionResult =
        payCreditInvoiceFull(anoMes, cardId, paymentDate, paymentMethod, today = paymentDate)

    fun payCreditInvoiceForMonth(anoMes: YearMonth, cardId: String? = null): List<TransactionItem> =
        payCreditInvoiceDetailed(anoMes, cardId).previousTransactions

    fun advanceOpenCreditInvoice(
        anoMes: YearMonth,
        cardId: String?,
        amountCents: Long,
        paymentDate: LocalDate = LocalDate.now(),
        paymentMethod: String = "Pix",
        today: LocalDate = paymentDate
    ): AdvanceInvoiceResult {
        if (amountCents <= 0L) {
            return AdvanceInvoiceResult(false, "Informe um valor maior que R$ 0,00.")
        }
        val safeMethod = paymentMethod.trim().ifEmpty { "Pix" }
        val ymStr = anoMes.toString()
        val mmYy = "${"%02d".format(anoMes.monthValue)}/${anoMes.year.toString().takeLast(2)}"
        var result = AdvanceInvoiceResult(false, "Não foi possível registrar o adiantamento.")
        commitStateAndPersist(
            tag = "advanceOpenCreditInvoice",
            reducer = { cur ->
                val summary = calculateInvoiceSummary(anoMes, cur, cardId, today)
                when {
                    summary.status != InvoiceStatus.OPEN -> {
                        result = AdvanceInvoiceResult(false, "Só é possível adiantar uma fatura aberta.")
                        cur to null
                    }
                    amountCents > summary.pendingTotalCents -> {
                        result = AdvanceInvoiceResult(
                            false,
                            "O adiantamento não pode ser maior que o total pendente da fatura (${MoneyUtil.formatBrlCents(summary.pendingTotalCents)})."
                        )
                        cur to null
                    }
                    else -> {
                        val resolvedCard = resolveCreditCardFor(cardId.orEmpty(), cur)
                        val advTx = normalizeTx(
                            TransactionItem(
                                id = UUID.randomUUID().toString(),
                                tipo = TransactionType.EXPENSE,
                                nome = "Adiantamento fatura $mmYy",
                                valor = MoneyUtil.fromCents(amountCents),
                                categoria = "Outros",
                                dataIso = paymentDate.toString(),
                                formaPagamento = "Crédito",
                                status = PaymentStatus.PENDING,
                                faturaYm = ymStr,
                                faturaDia = resolvedCard.diaVencimento,
                                cardId = cardId?.trim().orEmpty(),
                                creditEntryType = CreditEntryType.ADVANCE,
                                originInvoiceYm = ymStr
                            )
                        )
                        val payment = CreditInvoicePayment(
                            id = UUID.randomUUID().toString(),
                            cardId = cardId?.trim().orEmpty(),
                            invoiceYm = ymStr,
                            paymentDateIso = paymentDate.toString(),
                            amountCents = amountCents,
                            kind = CreditPaymentKind.ADVANCE,
                            paymentMethod = safeMethod,
                            generatedTransactionIds = listOf(advTx.id)
                        )
                        result = AdvanceInvoiceResult(true, null, payment, advTx)
                        cur.copy(
                            transactions = (listOf(advTx) + cur.transactions).sortedByDescending { it.dataIso },
                            creditInvoicePayments = listOf(payment) + cur.creditInvoicePayments
                        ) to (payment to advTx)
                    }
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (payment, advTx) = payload
                db.beginTransaction()
                try {
                    upsertTransactionRow(db, advTx)
                    requireWrittenRow(
                        db.insertWithOnConflict(
                            "credit_invoice_payments",
                            null,
                            creditInvoicePaymentToContentValues(payment),
                            SQLiteDatabase.CONFLICT_REPLACE
                        ),
                        "credit_invoice_payments"
                    )
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        if (result.success) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
        }
        return result
    }

    fun undoAdvanceOpenInvoice(paymentId: String): Boolean {
        val undone = commitStateAndPersist(
            tag = "undoAdvanceOpenInvoice",
            reducer = { cur ->
                val payment = cur.creditInvoicePayments.firstOrNull {
                    it.id == paymentId && it.kind == CreditPaymentKind.ADVANCE
                }
                if (payment == null) {
                    cur to null
                } else {
                    val txIdsToRemove = payment.generatedTransactionIds.toSet()
                    cur.copy(
                        transactions = cur.transactions.filterNot { it.id in txIdsToRemove },
                        creditInvoicePayments = cur.creditInvoicePayments.filterNot { it.id == paymentId }
                    ) to (paymentId to txIdsToRemove)
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (remPayId, txIds) = payload
                db.beginTransaction()
                try {
                    txIds.forEach { txId -> db.delete("transactions", "id = ?", arrayOf(txId)) }
                    db.delete("credit_invoice_payments", "id = ?", arrayOf(remPayId))
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        if (undone != null) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
        }
        return undone != null
    }

    fun payCreditInvoicePartial(
        anoMes: YearMonth,
        cardId: String?,
        paidAmountCents: Long,
        chargesCents: Long = 0L,
        paymentDate: LocalDate = LocalDate.now(),
        paymentMethod: String = "Pix",
        today: LocalDate = paymentDate
    ): PartialPaymentResult {
        if (paidAmountCents <= 0L) {
            return PartialPaymentResult(false, "Informe um valor pago maior que R$ 0,00.")
        }
        if (chargesCents < 0L) {
            return PartialPaymentResult(false, "Os encargos não podem ser negativos.")
        }
        val safeMethod = paymentMethod.trim().ifEmpty { "Pix" }
        val ymStr = anoMes.toString()
        val nextYm = anoMes.plusMonths(1)
        val mmYy = "${"%02d".format(anoMes.monthValue)}/${anoMes.year.toString().takeLast(2)}"
        var result = PartialPaymentResult(false, "Não foi possível registrar o pagamento parcial.")

        commitStateAndPersist(
            tag = "payCreditInvoicePartial",
            reducer = { cur ->
                val summary = calculateInvoiceSummary(anoMes, cur, cardId, today)
                when {
                    summary.status != InvoiceStatus.CLOSED && summary.status != InvoiceStatus.OVERDUE -> {
                        result = PartialPaymentResult(false, "Pagamento parcial só está disponível para faturas fechadas ou vencidas.")
                        cur to null
                    }
                    paidAmountCents >= summary.pendingTotalCents -> {
                        result = PartialPaymentResult(false, "Para quitar o valor total, use 'Pagar fatura'.")
                        cur to null
                    }
                    else -> {
                        val txsDoMes = cur.transactions.filter { it.effectiveYearMonth() == anoMes }
                        val pendingNow = txsDoMes.filter {
                            it.tipo == TransactionType.EXPENSE &&
                                it.isCredit() &&
                                it.status == PaymentStatus.PENDING &&
                                matchesCreditCardFilter(it.cardId, cardId, cur)
                        }
                        val fixedKeysToPay = activeFixedBillsOf(anoMes, cur, txsDoMes, YearMonth.from(today))
                            .filter { bill ->
                                isCreditPaymentMethod(bill.formaPagamento) &&
                                    !cur.paidFixedKeys.contains("$ymStr|${bill.id}") &&
                                    matchesCreditCardFilter(bill.cardId, cardId, cur)
                            }
                            .map { bill -> "$ymStr|${bill.id}" to bill.id }

                        val remainingCents = (summary.pendingTotalCents - paidAmountCents).coerceAtLeast(0L)
                        val resolvedCard = resolveCreditCardFor(cardId.orEmpty(), cur)
                        val carryoverTx = normalizeTx(
                            TransactionItem(
                                id = UUID.randomUUID().toString(),
                                tipo = TransactionType.EXPENSE,
                                nome = "Saldo restante fatura $mmYy",
                                valor = MoneyUtil.fromCents(remainingCents),
                                categoria = "Outros",
                                dataIso = paymentDate.toString(),
                                formaPagamento = "Crédito",
                                status = PaymentStatus.PENDING,
                                faturaYm = nextYm.toString(),
                                faturaDia = resolvedCard.diaVencimento,
                                cardId = cardId?.trim().orEmpty(),
                                creditEntryType = CreditEntryType.CARRYOVER,
                                originInvoiceYm = ymStr
                            )
                        )
                        val chargeTx = if (chargesCents > 0L) {
                            normalizeTx(
                                TransactionItem(
                                    id = UUID.randomUUID().toString(),
                                    tipo = TransactionType.EXPENSE,
                                    nome = "Encargos fatura $mmYy",
                                    valor = MoneyUtil.fromCents(chargesCents),
                                    categoria = "Outros",
                                    dataIso = paymentDate.toString(),
                                    formaPagamento = "Crédito",
                                    status = PaymentStatus.PENDING,
                                    faturaYm = nextYm.toString(),
                                    faturaDia = resolvedCard.diaVencimento,
                                    cardId = cardId?.trim().orEmpty(),
                                    creditEntryType = CreditEntryType.CHARGE,
                                    originInvoiceYm = ymStr
                                )
                            )
                        } else null

                        val generated = listOfNotNull(carryoverTx, chargeTx)
                        val payment = CreditInvoicePayment(
                            id = UUID.randomUUID().toString(),
                            cardId = cardId?.trim().orEmpty(),
                            invoiceYm = ymStr,
                            paymentDateIso = paymentDate.toString(),
                            amountCents = paidAmountCents,
                            kind = CreditPaymentKind.PARTIAL,
                            paymentMethod = safeMethod,
                            settledTransactionIds = pendingNow.map { it.id },
                            settledFixedBillKeys = fixedKeysToPay.map { it.first },
                            generatedTransactionIds = generated.map { it.id }
                        )
                        val paidMap = pendingNow.associate { it.id to it.copy(status = PaymentStatus.PAID_OR_RECEIVED) }
                        val nextTxs = (generated + cur.transactions.map { paidMap[it.id] ?: it })
                            .sortedByDescending { it.dataIso }
                        val nextPaidKeys = cur.paidFixedKeys + fixedKeysToPay.map { it.first }

                        result = PartialPaymentResult(
                            success = true,
                            payment = payment,
                            previousTransactions = pendingNow,
                            affectedFixedBillKeys = fixedKeysToPay,
                            carryoverTransaction = carryoverTx,
                            chargeTransaction = chargeTx
                        )
                        cur.copy(
                            transactions = nextTxs,
                            paidFixedKeys = nextPaidKeys,
                            creditInvoicePayments = listOf(payment) + cur.creditInvoicePayments
                        ) to Triple(cur, Triple(paidMap.values.toList(), generated, fixedKeysToPay), payment)
                    }
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (preState, txBundle, payment) = payload
                val (paidList, generatedList, fixedKeys) = txBundle
                saveAutoSafetySnapshotContent("fatura_parcial_${anoMes}", exportBackupJsonFromState(preState))
                db.beginTransaction()
                try {
                    paidList.forEach { paidTx -> upsertTransactionRow(db, paidTx) }
                    generatedList.forEach { genTx -> upsertTransactionRow(db, genTx) }
                    fixedKeys.forEach { (paymentKey, billId) ->
                        db.insertWithOnConflict("fixed_bill_payments", null, ContentValues().apply {
                            put("payment_key", paymentKey)
                            put("bill_id", billId)
                        }, SQLiteDatabase.CONFLICT_IGNORE)
                    }
                    requireWrittenRow(
                        db.insertWithOnConflict(
                            "credit_invoice_payments",
                            null,
                            creditInvoicePaymentToContentValues(payment),
                            SQLiteDatabase.CONFLICT_REPLACE
                        ),
                        "credit_invoice_payments"
                    )
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        if (result.success) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
        }
        return result
    }

    fun reopenCreditInvoice(
        anoMes: YearMonth,
        cardId: String? = null,
        today: LocalDate = LocalDate.now()
    ): ReopenInvoiceResult {
        val ymStr = anoMes.toString()
        val nextYmStr = anoMes.plusMonths(1).toString()
        var result = ReopenInvoiceResult(success = true)

        commitStateAndPersist(
            tag = "reopenCreditInvoiceForMonth",
            reducer = { cur ->
                val matchingPayments = cur.creditInvoicePayments.filter { p ->
                    p.invoiceYm == ymStr &&
                        (p.kind == CreditPaymentKind.FULL || p.kind == CreditPaymentKind.PARTIAL) &&
                        matchesCreditCardFilter(p.cardId, cardId, cur)
                }
                val generatedIds = matchingPayments.flatMap { it.generatedTransactionIds }.toSet()
                val generatedTxs = cur.transactions.filter { it.id in generatedIds }

                // Se algum pagamento parcial gerou saldo restante/encargos na fatura seguinte e ela já foi paga, bloquear!
                val hasPartialGenerated = generatedIds.isNotEmpty()
                val nextInvoicePaid = if (hasPartialGenerated) {
                    generatedTxs.any { it.status == PaymentStatus.PAID_OR_RECEIVED } ||
                        cur.creditInvoicePayments.any { p ->
                            p.invoiceYm == nextYmStr &&
                                (p.kind == CreditPaymentKind.FULL || p.kind == CreditPaymentKind.PARTIAL) &&
                                matchesCreditCardFilter(p.cardId, cardId, cur)
                        }
                } else false

                if (nextInvoicePaid) {
                    val nextLabel = formatMesCurtoRollover(anoMes.plusMonths(1))
                    result = ReopenInvoiceResult(
                        success = false,
                        blockedReason = "Não é possível reabrir esta fatura porque a fatura seguinte ($nextLabel) já foi paga. Reabra a fatura seguinte primeiro."
                    )
                    cur to null
                } else {
                    val txsDoMes = cur.transactions.filter { it.effectiveYearMonth() == anoMes }
                    val paidFromPaymentsIds = matchingPayments.flatMap { it.settledTransactionIds }.toSet()
                    val fixedFromPaymentsKeys = matchingPayments.flatMap { it.settledFixedBillKeys }.toSet()

                    val paidNow = if (matchingPayments.isNotEmpty()) {
                        cur.transactions.filter { it.id in paidFromPaymentsIds && it.status == PaymentStatus.PAID_OR_RECEIVED }
                    } else {
                        // Fallback legado (faturas pagas antes da v20 sem CreditInvoicePayment)
                        txsDoMes.filter {
                            it.tipo == TransactionType.EXPENSE &&
                                it.isCredit() &&
                                it.status == PaymentStatus.PAID_OR_RECEIVED &&
                                matchesCreditCardFilter(it.cardId, cardId, cur)
                        }
                    }
                    val fixedKeysToUnpay = if (matchingPayments.isNotEmpty()) {
                        fixedFromPaymentsKeys.filter { cur.paidFixedKeys.contains(it) }
                            .map { key -> key to key.substringAfter('|', "") }
                    } else {
                        activeFixedBillsOf(anoMes, cur, txsDoMes, YearMonth.from(today))
                            .filter { bill ->
                                isCreditPaymentMethod(bill.formaPagamento) &&
                                    cur.paidFixedKeys.contains("$ymStr|${bill.id}") &&
                                    matchesCreditCardFilter(bill.cardId, cardId, cur)
                            }
                            .map { bill -> "$ymStr|${bill.id}" to bill.id }
                    }

                    if (paidNow.isEmpty() && fixedKeysToUnpay.isEmpty() && matchingPayments.isEmpty()) {
                        result = ReopenInvoiceResult(success = true)
                        cur to null
                    } else {
                        val reopenedMap = paidNow.associate { it.id to it.copy(status = PaymentStatus.PENDING) }
                        val paymentIdsToRemove = matchingPayments.map { it.id }.toSet()
                        val nextTxs = cur.transactions
                            .filterNot { it.id in generatedIds }
                            .map { reopenedMap[it.id] ?: it }
                        val nextPaidKeys = cur.paidFixedKeys - fixedKeysToUnpay.map { it.first }.toSet()
                        val nextPayments = cur.creditInvoicePayments.filterNot { it.id in paymentIdsToRemove }

                        result = ReopenInvoiceResult(
                            success = true,
                            previousTransactions = paidNow,
                            affectedFixedBillKeys = fixedKeysToUnpay,
                            removedPayments = matchingPayments,
                            removedGeneratedTransactions = generatedTxs
                        )
                        cur.copy(
                            transactions = nextTxs,
                            paidFixedKeys = nextPaidKeys,
                            creditInvoicePayments = nextPayments
                        ) to Triple(
                            reopenedMap.values.toList(),
                            fixedKeysToUnpay,
                            paymentIdsToRemove to generatedIds
                        )
                    }
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (reopenedList, fixedKeysToUnpay, removals) = payload
                val (paymentIdsToRemove, generatedIdsToRemove) = removals
                db.beginTransaction()
                try {
                    reopenedList.forEach { reopenedTx -> upsertTransactionRow(db, reopenedTx) }
                    fixedKeysToUnpay.forEach { (paymentKey, _) ->
                        db.delete("fixed_bill_payments", "payment_key = ?", arrayOf(paymentKey))
                    }
                    generatedIdsToRemove.forEach { genId ->
                        db.delete("transactions", "id = ?", arrayOf(genId))
                    }
                    paymentIdsToRemove.forEach { payId ->
                        db.delete("credit_invoice_payments", "id = ?", arrayOf(payId))
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        if (result.success && result.isNotEmpty) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
        }
        return result
    }

    fun reopenCreditInvoiceDetailed(anoMes: YearMonth, cardId: String? = null): CreditInvoiceActionResult {
        val res = reopenCreditInvoice(anoMes, cardId)
        return CreditInvoiceActionResult(
            previousTransactions = res.previousTransactions,
            affectedFixedBillKeys = res.affectedFixedBillKeys,
            removedPayments = res.removedPayments,
            removedGeneratedTransactions = res.removedGeneratedTransactions
        )
    }

    fun reopenCreditInvoiceForMonth(anoMes: YearMonth, cardId: String? = null): List<TransactionItem> =
        reopenCreditInvoiceDetailed(anoMes, cardId).previousTransactions

    fun restoreCreditInvoiceAction(
        previousTransactions: List<TransactionItem>,
        fixedBillKeys: List<Pair<String, String>>,
        markFixedPaid: Boolean,
        paymentIdToRemove: String? = null,
        paymentsToRestore: List<CreditInvoicePayment> = emptyList(),
        generatedTransactionsToRestore: List<TransactionItem> = emptyList()
    ) {
        if (
            previousTransactions.isEmpty() &&
            fixedBillKeys.isEmpty() &&
            paymentIdToRemove == null &&
            paymentsToRestore.isEmpty() &&
            generatedTransactionsToRestore.isEmpty()
        ) return
        commitStateAndPersist(
            tag = "restoreCreditInvoiceAction",
            reducer = { cur ->
                val txMap = previousTransactions.associateBy { it.id }
                val genIds = generatedTransactionsToRestore.mapTo(HashSet()) { it.id }
                val baseTxs = if (txMap.isEmpty()) {
                    cur.transactions
                } else {
                    cur.transactions.map { txMap[it.id] ?: it }
                }
                val nextTxs = if (generatedTransactionsToRestore.isEmpty()) {
                    baseTxs
                } else {
                    (generatedTransactionsToRestore + baseTxs.filterNot { it.id in genIds })
                        .sortedByDescending { it.dataIso }
                }
                val keysSet = fixedBillKeys.map { it.first }.toSet()
                val nextPaidFixedKeys = if (keysSet.isEmpty()) {
                    cur.paidFixedKeys
                } else if (markFixedPaid) {
                    cur.paidFixedKeys + keysSet
                } else {
                    cur.paidFixedKeys - keysSet
                }
                val afterRemovePay = if (paymentIdToRemove != null) {
                    cur.creditInvoicePayments.filterNot { it.id == paymentIdToRemove }
                } else {
                    cur.creditInvoicePayments
                }
                val restoreIds = paymentsToRestore.mapTo(HashSet()) { it.id }
                val nextPayments = if (paymentsToRestore.isEmpty()) {
                    afterRemovePay
                } else {
                    (paymentsToRestore + afterRemovePay.filterNot { it.id in restoreIds })
                        .sortedByDescending { it.paymentDateIso }
                }
                cur.copy(
                    transactions = nextTxs,
                    paidFixedKeys = nextPaidFixedKeys,
                    creditInvoicePayments = nextPayments
                ) to Triple(previousTransactions, fixedBillKeys, Triple(paymentIdToRemove, paymentsToRestore, generatedTransactionsToRestore))
            }
        ) { db, (txsToRestore, fixedKeysToRestore, payBundle) ->
            val (remPayId, paysToRestore, gensToRestore) = payBundle
            db.beginTransaction()
            try {
                txsToRestore.forEach { tx -> upsertTransactionRow(db, tx) }
                gensToRestore.forEach { genTx -> upsertTransactionRow(db, genTx) }
                fixedKeysToRestore.forEach { (paymentKey, billId) ->
                    if (markFixedPaid) {
                        db.insertWithOnConflict("fixed_bill_payments", null, ContentValues().apply {
                            put("payment_key", paymentKey)
                            put("bill_id", billId)
                        }, SQLiteDatabase.CONFLICT_IGNORE)
                    } else {
                        db.delete("fixed_bill_payments", "payment_key = ?", arrayOf(paymentKey))
                    }
                }
                if (remPayId != null) {
                    db.delete("credit_invoice_payments", "id = ?", arrayOf(remPayId))
                }
                paysToRestore.forEach { p ->
                    requireWrittenRow(
                        db.insertWithOnConflict(
                            "credit_invoice_payments",
                            null,
                            creditInvoicePaymentToContentValues(p),
                            SQLiteDatabase.CONFLICT_REPLACE
                        ),
                        "credit_invoice_payments"
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
    }

    fun undoReopenCreditInvoice(reopenResult: ReopenInvoiceResult) {
        restoreCreditInvoiceAction(
            previousTransactions = reopenResult.previousTransactions,
            fixedBillKeys = reopenResult.affectedFixedBillKeys,
            markFixedPaid = true,
            paymentsToRestore = reopenResult.removedPayments,
            generatedTransactionsToRestore = reopenResult.removedGeneratedTransactions
        )
    }

    fun anticipateInstallments(
        installmentGroupId: String,
        count: Int,
        fromEnd: Boolean,
        targetOpenInvoiceYm: YearMonth,
        discountCents: Long = 0L,
        today: LocalDate = LocalDate.now()
    ): AnticipateInstallmentsResult {
        if (count < 1) {
            return AnticipateInstallmentsResult(false, "Escolha ao menos 1 parcela para antecipar.")
        }
        if (discountCents < 0L) {
            return AnticipateInstallmentsResult(false, "O desconto não pode ser negativo.")
        }
        var result = AnticipateInstallmentsResult(false, "Parcelamento não encontrado.")
        commitStateAndPersist(
            tag = "anticipateInstallments",
            reducer = { cur ->
                val futurePending = cur.transactions
                    .filter { tx ->
                        tx.installmentGroupId == installmentGroupId &&
                            tx.tipo == TransactionType.EXPENSE &&
                            tx.isCredit() &&
                            tx.creditEntryType == CreditEntryType.PURCHASE &&
                            tx.status == PaymentStatus.PENDING &&
                            tx.effectiveYearMonth().isAfter(targetOpenInvoiceYm)
                    }
                    .sortedBy { it.effectiveYearMonth() }

                if (futurePending.isEmpty()) {
                    result = AnticipateInstallmentsResult(false, "Não há parcelas futuras pendentes após esta fatura.")
                    cur to null
                } else {
                    val sampleCardId = futurePending.first().cardId
                    val targetCard = resolveCreditCardFor(sampleCardId, cur)
                    val targetSummary = calculateInvoiceSummary(
                        invoiceYm = targetOpenInvoiceYm,
                        state = cur,
                        selectedCardId = if (sampleCardId.isNotBlank()) sampleCardId else null,
                        today = today
                    )
                    val closeDate = invoiceCloseDate(targetCard, targetOpenInvoiceYm)
                    val isTargetOpen = today.isBefore(closeDate) && targetSummary.status != InvoiceStatus.PAID
                    if (!isTargetOpen) {
                        result = AnticipateInstallmentsResult(false, "Só é possível antecipar parcelas para uma fatura aberta.")
                        cur to null
                    } else {
                        val selected = if (fromEnd) futurePending.takeLast(count) else futurePending.take(count)
                        val sumSelected = selected.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
                        if (discountCents > sumSelected) {
                            result = AnticipateInstallmentsResult(
                                false,
                                "O desconto não pode ser maior que o valor antecipado (${MoneyUtil.formatBrlCents(sumSelected)})."
                            )
                            cur to null
                        } else {
                            var remainingDiscount = discountCents
                            val updatedReversed = selected.asReversed().map { tx ->
                                val origCents = MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)
                                val applied = minOf(origCents, remainingDiscount)
                                remainingDiscount -= applied
                                val nextCents = (origCents - applied).coerceAtLeast(0L)
                                tx.copy(
                                    valor = MoneyUtil.fromCents(nextCents),
                                    faturaYm = targetOpenInvoiceYm.toString(),
                                    faturaDia = targetCard.diaVencimento
                                )
                            }
                            val updated = updatedReversed.asReversed()
                            val updatedMap = updated.associateBy { it.id }
                            result = AnticipateInstallmentsResult(
                                success = true,
                                previousItems = selected,
                                updatedItems = updated
                            )
                            cur.copy(
                                transactions = cur.transactions.map { updatedMap[it.id] ?: it }
                            ) to updated
                        }
                    }
                }
            },
            shouldPersist = { it != null }
        ) { db, updatedList ->
            if (updatedList != null) {
                db.beginTransaction()
                try {
                    updatedList.forEach { tx -> upsertTransactionRow(db, tx) }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        return result
    }

    fun undoAnticipateInstallments(previousItems: List<TransactionItem>) {
        if (previousItems.isEmpty()) return
        upsertTransactionsBatch(previousItems)
    }

    fun recordCreditRefund(
        cardId: String,
        invoiceYm: YearMonth,
        nome: String,
        valorCents: Long,
        categoria: String,
        dataIso: String = LocalDate.now().toString(),
        observacao: String = ""
    ): TransactionItem? {
        if (valorCents <= 0L) return null
        val resolvedCard = resolveCreditCardFor(cardId, _state.value)
        val refundTx = normalizeTx(
            TransactionItem(
                id = UUID.randomUUID().toString(),
                tipo = TransactionType.EXPENSE,
                nome = nome.trim().ifEmpty { "Estorno" },
                valor = MoneyUtil.fromCents(valorCents),
                categoria = CategoryCatalog.normalizeCategory(categoria),
                dataIso = dataIso,
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = invoiceYm.toString(),
                faturaDia = resolvedCard.diaVencimento,
                cardId = cardId.trim(),
                observacao = observacao.trim(),
                creditEntryType = CreditEntryType.REFUND,
                originInvoiceYm = invoiceYm.toString()
            )
        )
        upsertTransaction(refundTx)
        return refundTx
    }

    fun lancarSalarioPadraoDoMes(anoMes: YearMonth): List<TransactionItem> {
        val snapshot = _state.value
        val s = snapshot.settings
        val existingIds = snapshot.transactions.mapTo(HashSet()) { it.id }
        val ym = anoMes.toString()
        val hoje = LocalDate.now()
        val itens = mutableListOf<TransactionItem>()

        if (s.salarioDia01 > MoneyUtil.ZERO && "sal-$ym-01" !in existingIds) {
            val diaSal01 = if (s.mensalUnico) {
                s.diaPagamentoUnico.coerceIn(1, anoMes.lengthOfMonth())
            } else {
                s.diaPagamentoQ1.coerceIn(1, anoMes.lengthOfMonth())
            }
            val dataSal01 = anoMes.atDay(diaSal01)
            val status01 = if (!dataSal01.isAfter(hoje)) {
                PaymentStatus.PAID_OR_RECEIVED
            } else {
                PaymentStatus.PENDING
            }
            val nome01 = if (!s.mensalUnico && s.salarioDia15 > MoneyUtil.ZERO) "Salário 1ª Quinzena" else "Salário Mensal"
            itens.add(
                TransactionItem(
                    id = "sal-$ym-01",
                    tipo = TransactionType.INCOME,
                    nome = nome01,
                    valor = s.salarioDia01,
                    categoria = "Salário",
                    dataIso = dataSal01.toString(),
                    formaPagamento = "Pix",
                    status = status01
                )
            )
        }

        if (!s.mensalUnico && s.salarioDia15 > MoneyUtil.ZERO && "sal-$ym-15" !in existingIds) {
            val diaSal15 = s.diaPagamentoQ2.coerceIn(1, anoMes.lengthOfMonth())
            val dataSal15 = anoMes.atDay(diaSal15)
            val status15 = if (!dataSal15.isAfter(hoje)) {
                PaymentStatus.PAID_OR_RECEIVED
            } else {
                PaymentStatus.PENDING
            }
            itens.add(
                TransactionItem(
                    id = "sal-$ym-15",
                    tipo = TransactionType.INCOME,
                    nome = "Salário 2ª Quinzena",
                    valor = s.salarioDia15,
                    categoria = "Salário",
                    dataIso = dataSal15.toString(),
                    formaPagamento = "Pix",
                    status = status15
                )
            )
        }

        upsertTransactionsBatch(itens)
        return itens
    }

    fun completeOnboarding(
        newSettings: AppSettings,
        bills: List<FixedBill>,
        goalsWithInitialSaved: List<Pair<GoalItem, BigDecimal>>,
        lancarSalarioMesAtual: Boolean,
        diaPagamentoUnico: Int = 1,
        defaultCardName: String = "",
        createDefaultCard: Boolean = true
    ) {
        val hoje = LocalDate.now()
        val ymHoje = YearMonth.from(hoje)
        val ymStr = ymHoje.toString()
        val normalizedBills = bills.map(::normalizeBill)
        val normalizedGoalsWithSaved = goalsWithInitialSaved.map { (goal, initialSaved) ->
            normalizeGoal(goal) to initialSaved.max(MoneyUtil.ZERO)
        }
        val initialLedgerEntries = normalizedGoalsWithSaved.mapNotNull { (goal, initialSaved) ->
            if (initialSaved > MoneyUtil.ZERO) {
                GoalLedgerItem(
                    id = UUID.randomUUID().toString(),
                    goalId = goal.id,
                    valor = initialSaved,
                    dataIso = hoje.toString(),
                    observacao = "Saldo inicial"
                )
            } else null
        }

        val finalSettings = sanitizeSettings(
            newSettings.copy(
                onboardingCompleted = true,
                diaPagamentoUnico = diaPagamentoUnico.coerceIn(1, 31)
            )
        )

        val salaryTxs = mutableListOf<TransactionItem>()
        if (lancarSalarioMesAtual) {
            if (finalSettings.salarioDia01 > MoneyUtil.ZERO) {
                val diaSal01 = if (finalSettings.mensalUnico) {
                    diaPagamentoUnico.coerceIn(1, ymHoje.lengthOfMonth())
                } else {
                    finalSettings.diaPagamentoQ1.coerceIn(1, ymHoje.lengthOfMonth())
                }
                val dataSal01 = ymHoje.atDay(diaSal01)
                val status01 = if (!dataSal01.isAfter(hoje)) {
                    PaymentStatus.PAID_OR_RECEIVED
                } else {
                    PaymentStatus.PENDING
                }
                val nome01 = if (!finalSettings.mensalUnico && finalSettings.salarioDia15 > MoneyUtil.ZERO) "Salário 1ª Quinzena" else "Salário Mensal"
                salaryTxs.add(
                    TransactionItem(
                        id = "sal-$ymStr-01",
                        tipo = TransactionType.INCOME,
                        nome = nome01,
                        valor = finalSettings.salarioDia01,
                        categoria = "Salário",
                        dataIso = dataSal01.toString(),
                        formaPagamento = "Pix",
                        status = status01
                    )
                )
            }
            if (!finalSettings.mensalUnico && finalSettings.salarioDia15 > MoneyUtil.ZERO) {
                val diaSal15 = finalSettings.diaPagamentoQ2.coerceIn(1, ymHoje.lengthOfMonth())
                val dataSal15 = ymHoje.atDay(diaSal15)
                val status15 = if (!dataSal15.isAfter(hoje)) {
                    PaymentStatus.PAID_OR_RECEIVED
                } else {
                    PaymentStatus.PENDING
                }
                salaryTxs.add(
                    TransactionItem(
                        id = "sal-$ymStr-15",
                        tipo = TransactionType.INCOME,
                        nome = "Salário 2ª Quinzena",
                        valor = finalSettings.salarioDia15,
                        categoria = "Salário",
                        dataIso = dataSal15.toString(),
                        formaPagamento = "Pix",
                        status = status15
                    )
                )
            }
        }

        val customCardName = defaultCardName.trim().take(32)
        val (updatedDefaultCard, resolvedBills) = synchronized(stateLock) {
            val cur = _state.value
            val nextCards = if (createDefaultCard) {
                if (cur.creditCards.any { !it.isArchived }) {
                    val defaultIndex = cur.creditCards.indexOfFirst { !it.isArchived && it.isDefault }
                        .let { if (it >= 0) it else cur.creditCards.indexOfFirst { !it.isArchived } }
                    cur.creditCards.mapIndexed { index, card ->
                        if (index == defaultIndex) {
                            card.copy(
                                nome = customCardName.ifEmpty { card.nome.trim().ifEmpty { "Cartão Principal" } },
                                diaFechamento = finalSettings.diaFechamentoCartao,
                                diaVencimento = finalSettings.diaVencimentoCartao,
                                isDefault = true
                            )
                        } else {
                            card
                        }
                    }
                } else {
                    cur.creditCards + CreditCard(
                        id = DEFAULT_CREDIT_CARD_ID,
                        nome = customCardName.ifEmpty { "Cartão Principal" },
                        diaFechamento = finalSettings.diaFechamentoCartao,
                        diaVencimento = finalSettings.diaVencimentoCartao,
                        isDefault = true
                    )
                }
            } else {
                cur.creditCards
            }
            val defaultCard = nextCards.firstOrNull { !it.isArchived && it.isDefault }
                ?: nextCards.firstOrNull { !it.isArchived }

            val linkedBills = if (defaultCard != null) {
                normalizedBills.map { bill ->
                    if (isCreditPaymentMethod(bill.formaPagamento) && bill.cardId.isBlank()) {
                        bill.copy(cardId = defaultCard.id)
                    } else {
                        bill
                    }
                }
            } else {
                normalizedBills
            }

            val billIds = linkedBills.map { it.id }.toSet()
            val nextBills = (cur.fixedBills.filterNot { billIds.contains(it.id) } + linkedBills)
                .sortedWith(compareBy<FixedBill> { it.diaVencimento }.thenBy { it.nome })

            val goalIds = normalizedGoalsWithSaved.map { it.first.id }.toSet()
            val newGoals = normalizedGoalsWithSaved.map { it.first }
            val nextGoals = (cur.goals.filterNot { goalIds.contains(it.id) } + newGoals)
                .sortedByDescending { it.isDivida }

            val nextLedger = (initialLedgerEntries + cur.goalLedger).sortedByDescending { it.dataIso }

            val salIds = salaryTxs.map { it.id }.toSet()
            val nextTxs = (salaryTxs + cur.transactions.filterNot { salIds.contains(it.id) })
                .sortedByDescending { it.dataIso }

            _state.value = cur.copy(
                fixedBills = nextBills,
                goals = nextGoals,
                goalLedger = nextLedger,
                transactions = nextTxs,
                creditCards = nextCards,
                settings = finalSettings,
                isLoading = false
            )
            (if (createDefaultCard) defaultCard else null) to linkedBills
        }
        ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = true)

        launchPersistedMutation("completeOnboarding") { db ->
            db.beginTransaction()
            try {
                resolvedBills.forEach { bill ->
                    upsertFixedBillRow(db, bill)
                }

                normalizedGoalsWithSaved.forEach { (goal, _) ->
                    upsertGoalRow(db, goal)
                }

                initialLedgerEntries.asReversed().forEach { entry ->
                    db.insertOrThrow("goal_ledger", null, ContentValues().apply {
                        put("id", entry.id)
                        put("goal_id", entry.goalId)
                        put("valor_cents", MoneyUtil.toCents(entry.valor))
                        put("data_iso", entry.dataIso)
                        put("observacao", entry.observacao)
                    })
                }

                requireWrittenRow(
                    db.insertWithOnConflict("settings", null, settingsToContentValues(finalSettings), SQLiteDatabase.CONFLICT_REPLACE),
                    "settings"
                )
                if (updatedDefaultCard != null) {
                    upsertCreditCardRow(db, updatedDefaultCard)
                }

                salaryTxs.asReversed().forEach { tx ->
                    requireWrittenRow(
                        db.insertWithOnConflict(
                            "transactions",
                            null,
                            transactionToContentValues(tx),
                            SQLiteDatabase.CONFLICT_REPLACE
                        ),
                        "transactions"
                    )
                }

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun toggleFixedBillPaid(anoMes: YearMonth, billId: String) {
        val key = "${anoMes}|$billId"
        commitStateAndPersist(
            tag = "toggleFixedBillPaid",
            reducer = { cur ->
                val nextPaid = !cur.paidFixedKeys.contains(key)
                val nextKeys = if (nextPaid) cur.paidFixedKeys + key else cur.paidFixedKeys - key
                cur.copy(paidFixedKeys = nextKeys) to nextPaid
            }
        ) { db, persistPaid ->
            if (persistPaid) {
                db.insertWithOnConflict("fixed_bill_payments", null, ContentValues().apply {
                    put("payment_key", key)
                    put("bill_id", billId)
                }, SQLiteDatabase.CONFLICT_IGNORE)
            } else {
                db.delete("fixed_bill_payments", "payment_key = ?", arrayOf(key))
            }
        }
    }

    private fun upsertFixedBillRow(db: SQLiteDatabase, bill: FixedBill) {
        val values = ContentValues().apply {
            put("id", bill.id)
            put("nome", bill.nome)
            put("categoria", bill.categoria)
            put("valor_cents", MoneyUtil.toCents(bill.valor))
            put("dia_vencimento", bill.diaVencimento)
            put("forma_pagamento", bill.formaPagamento)
            put("inicio_ym", bill.inicioYm)
            put("fim_ym", bill.fimYm)
            put("card_id", bill.cardId)
        }
        val updated = db.update("fixed_bills", values, "id = ?", arrayOf(bill.id))
        if (updated == 0) {
            db.insertOrThrow("fixed_bills", null, values)
        }
    }

    fun upsertFixedBill(bill: FixedBill) {
        val normalized = normalizeBill(bill)
        val hojeYm = YearMonth.now()
        val evalYm = normalized.inicioYm
            .takeIf { it.isNotBlank() }
            ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
            ?.let { if (it.isAfter(hojeYm)) it else hojeYm }
            ?: hojeYm
        commitStateAndPersist(
            tag = "upsertFixedBill",
            reducer = { cur ->
                val txsDoMes = cur.transactions.filter { it.effectiveYearMonth() == evalYm }
                val fixedBeforeCents = activeFixedBillsOf(evalYm, cur, txsDoMes, hojeYm)
                    .sumOf { MoneyUtil.toCents(it.valor) }

                val exists = cur.fixedBills.any { it.id == normalized.id }
                val nextBills = if (exists) {
                    cur.fixedBills.map { if (it.id == normalized.id) normalized else it }
                } else {
                    cur.fixedBills + normalized
                }.sortedWith(compareBy<FixedBill> { it.diaVencimento }.thenBy { it.nome })

                val previewState = cur.copy(fixedBills = nextBills)
                val fixedAfterCents = activeFixedBillsOf(evalYm, previewState, txsDoMes, hojeYm)
                    .sumOf { MoneyUtil.toCents(it.valor) }
                val deltaCents = fixedAfterCents - fixedBeforeCents

                var compensatedSettings: AppSettings? = null
                val nextSettings = if (!cur.isLoading && deltaCents > 0L) {
                    val incomeCents = baseIncomeCentsOf(previewState, txsDoMes, mesAtual = evalYm, hojeYm = hojeYm)
                    val availCents = availableCents(incomeCents, fixedAfterCents)
                    val compensated = compensateGoalIfOver(
                        allocation = cur.settings.budgetAllocation,
                        availableCents = availCents,
                        reasonCode = "fixed_up",
                        deltaCents = deltaCents
                    )
                    if (compensated != cur.settings.budgetAllocation) {
                        cur.settings.copy(budgetAllocation = compensated).also { compensatedSettings = it }
                    } else {
                        cur.settings
                    }
                } else {
                    cur.settings
                }

                cur.copy(fixedBills = nextBills, settings = nextSettings) to compensatedSettings
            }
        ) { db, updatedSettings ->
            db.beginTransaction()
            try {
                // UPDATE + INSERT evita DELETE+INSERT do CONFLICT_REPLACE que acionaria ON DELETE CASCADE em fixed_bill_payments (FIX-01)
                upsertFixedBillRow(db, normalized)

                updatedSettings?.let { updated ->
                    requireWrittenRow(
                        db.insertWithOnConflict("settings", null, settingsToContentValues(updated), SQLiteDatabase.CONFLICT_REPLACE),
                        "settings"
                    )
                }

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    /**
     * Reajusta uma conta fixa apenas de [fromYm] em diante: encerra a vigência anterior em `fromYm - 1`
     * (preservando todo o histórico e pagamentos dos meses passados) e cria nova vigência a partir de [fromYm].
     */
    fun splitFixedBillFromMonth(existingId: String, updatedTemplate: FixedBill, fromYm: YearMonth): Pair<FixedBill, FixedBill>? {
        val current = _state.value.fixedBills.firstOrNull { it.id == existingId } ?: return null
        val prevEndYm = fromYm.minusMonths(1)
        val currentStartYm = current.inicioYm.takeIf { it.isNotBlank() }?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        if (currentStartYm != null && !currentStartYm.isBefore(fromYm)) {
            val direct = normalizeBill(updatedTemplate.copy(id = current.id))
            upsertFixedBill(direct)
            return current to direct
        }
        val closedPrevious = normalizeBill(current.copy(fimYm = prevEndYm.toString()))
        val newFuture = normalizeBill(
            updatedTemplate.copy(
                id = UUID.randomUUID().toString(),
                inicioYm = fromYm.toString(),
                fimYm = if (updatedTemplate.fimYm.isNotBlank()) updatedTemplate.fimYm else current.fimYm
            )
        )
        val ymKeyPrefix = "$fromYm|"
        commitStateAndPersist(
            tag = "splitFixedBillFromMonth",
            reducer = { cur ->
                val nextBills = (cur.fixedBills.filterNot { it.id == current.id } + closedPrevious + newFuture)
                    .sortedWith(compareBy<FixedBill> { it.diaVencimento }.thenBy { it.nome })
                // Migra eventual pagamento já marcado no mês fromYm (ou posterior) para a nova vigência
                val keysToMigrate = cur.paidFixedKeys.filter { key ->
                    val sep = key.indexOf('|')
                    if (sep <= 0) false else {
                        val ymPart = runCatching { YearMonth.parse(key.substring(0, sep)) }.getOrNull()
                        val idPart = key.substring(sep + 1)
                        idPart == current.id && ymPart != null && !ymPart.isBefore(fromYm)
                    }
                }
                val migratedNewKeys = keysToMigrate.map { key -> "${key.substringBefore('|')}|${newFuture.id}" }
                val nextPaidKeys = (cur.paidFixedKeys - keysToMigrate.toSet()) + migratedNewKeys
                cur.copy(fixedBills = nextBills, paidFixedKeys = nextPaidKeys) to Triple(closedPrevious, newFuture, keysToMigrate to migratedNewKeys)
            }
        ) { db, (savedOld, savedNew, keyMigration) ->
            db.beginTransaction()
            try {
                upsertFixedBillRow(db, savedOld)
                upsertFixedBillRow(db, savedNew)
                keyMigration.first.forEach { oldKey ->
                    db.delete("fixed_bill_payments", "payment_key = ?", arrayOf(oldKey))
                }
                keyMigration.second.forEach { newKey ->
                    db.insertWithOnConflict("fixed_bill_payments", null, ContentValues().apply {
                        put("payment_key", newKey)
                        put("bill_id", savedNew.id)
                    }, SQLiteDatabase.CONFLICT_IGNORE)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        if (ymKeyPrefix.isNotEmpty()) notifyWidgets()
        return closedPrevious to newFuture
    }

    /** Encerra uma conta fixa para que deixe de cobrar a partir de [stopFromYm] (última cobrança = `stopFromYm - 1`). */
    fun endFixedBillFromMonth(billId: String, stopFromYm: YearMonth) {
        val current = _state.value.fixedBills.firstOrNull { it.id == billId } ?: return
        val lastActiveYm = stopFromYm.minusMonths(1)
        val startYm = current.inicioYm.takeIf { it.isNotBlank() }?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        if (startYm != null && lastActiveYm.isBefore(startYm)) {
            deleteFixedBill(billId)
        } else {
            upsertFixedBill(current.copy(fimYm = lastActiveYm.toString()))
        }
    }

    fun deleteFixedBill(id: String) {
        commitStateAndPersist(
            tag = "deleteFixedBill",
            reducer = { cur ->
                cur.copy(
                    fixedBills = cur.fixedBills.filterNot { it.id == id },
                    paidFixedKeys = cur.paidFixedKeys.filterNot { key ->
                        key.substringAfter('|', missingDelimiterValue = "") == id
                    }.toSet()
                ) to id
            }
        ) { db, deletedId ->
            // ON DELETE CASCADE em fixed_bill_payments(bill_id) remove pagamentos associados usando índice
            db.delete("fixed_bills", "id = ?", arrayOf(deletedId))
        }
    }

    fun upsertCreditCard(card: CreditCard) {
        val normalized = normalizeCreditCard(card)
        commitStateAndPersist(
            tag = "upsertCreditCard",
            reducer = { cur ->
                val currentCards = cur.creditCards
                val previousCard = currentCards.firstOrNull { it.id == normalized.id }
                val exists = previousCard != null
                val rawList = if (exists) {
                    currentCards.map { if (it.id == normalized.id) normalized else it }
                } else {
                    currentCards + normalized
                }
                val activeList = rawList.filterNot { it.isArchived }
                val targetDefaultId = when {
                    activeList.isEmpty() -> null
                    !normalized.isArchived && normalized.isDefault -> normalized.id
                    activeList.any { it.isDefault } -> activeList.first { it.isDefault }.id
                    else -> activeList.first().id
                }
                val nextCards = rawList
                    .map { it.copy(isDefault = targetDefaultId != null && it.id == targetDefaultId) }
                    .sortedWith(
                        compareBy<CreditCard> { it.isArchived }
                            .thenByDescending { it.isDefault }
                            .thenBy { it.nome.lowercase() }
                    )
                val defaultCard = nextCards.firstOrNull { !it.isArchived && it.isDefault }
                val nextSettings = if (defaultCard != null) {
                    cur.settings.copy(
                        diaFechamentoCartao = defaultCard.diaFechamento,
                        diaVencimentoCartao = defaultCard.diaVencimento
                    )
                } else {
                    cur.settings
                }
                // Decisão #3 (Opção A): atualiza apenas faturaDia nas pendentes; nunca altera faturaYm nem pagas.
                val updatedPendingTxs = if (previousCard != null && previousCard.diaVencimento != normalized.diaVencimento) {
                    cur.transactions.mapNotNull { tx ->
                        if (
                            tx.tipo == TransactionType.EXPENSE &&
                            tx.isCredit() &&
                            tx.status == PaymentStatus.PENDING &&
                            resolveCreditCardFor(tx.cardId, cur).id == normalized.id &&
                            tx.faturaDia != normalized.diaVencimento
                        ) {
                            tx.copy(faturaDia = normalized.diaVencimento)
                        } else {
                            null
                        }
                    }
                } else {
                    emptyList()
                }
                val updatedMap = updatedPendingTxs.associateBy { it.id }
                val nextTxs = if (updatedMap.isEmpty()) {
                    cur.transactions
                } else {
                    cur.transactions.map { updatedMap[it.id] ?: it }
                }
                cur.copy(
                    creditCards = nextCards,
                    settings = nextSettings,
                    transactions = nextTxs
                ) to Triple(nextCards, nextSettings, updatedPendingTxs)
            }
        ) { db, (savedCards, savedSettings, updatedPendingTxs) ->
            db.beginTransaction()
            try {
                savedCards.forEach { c -> upsertCreditCardRow(db, c) }
                persistSettingsRow(db, savedSettings)
                updatedPendingTxs.forEach { tx ->
                    requireWrittenRow(
                        db.insertWithOnConflict(
                            "transactions",
                            null,
                            transactionToContentValues(tx),
                            SQLiteDatabase.CONFLICT_REPLACE
                        ),
                        "transactions"
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = true)
    }

    private fun normalizeCustomCategory(cat: CustomCategory): CustomCategory {
        val safeLayer = if (cat.layer == CategoryLayer.ESSENTIAL) CategoryLayer.ESSENTIAL else CategoryLayer.FLEXIBLE
        return cat.copy(
            id = cat.id.trim().replace("|", "_").ifEmpty { UUID.randomUUID().toString() },
            nome = cat.nome.trim().take(32),
            layer = safeLayer,
            iconKey = cat.iconKey
        )
    }

    private fun upsertCustomCategoryRow(db: SQLiteDatabase, cat: CustomCategory) {
        val values = ContentValues().apply {
            put("id", cat.id)
            put("nome", cat.nome)
            put("layer", cat.layer.code)
            put("icon_key", cat.iconKey.code)
        }
        val updated = db.update("custom_categories", values, "id = ?", arrayOf(cat.id))
        if (updated == 0) {
            db.insertOrThrow("custom_categories", null, values)
        }
    }

    fun upsertCustomCategory(category: CustomCategory): Boolean {
        val normalized = normalizeCustomCategory(category)
        if (normalized.nome.isEmpty() || CategoryCatalog.isBuiltInExpenseCategory(normalized.nome)) {
            return false
        }
        val saved = commitStateAndPersist(
            tag = "upsertCustomCategory",
            reducer = { cur ->
                val conflict = cur.customCategories.any {
                    it.id != normalized.id && it.nome.equals(normalized.nome, ignoreCase = true)
                }
                if (conflict) {
                    cur to null
                } else {
                    val existing = cur.customCategories.firstOrNull { it.id == normalized.id }
                    val nextCategories = if (existing != null) {
                        cur.customCategories.map { if (it.id == normalized.id) normalized else it }
                    } else {
                        cur.customCategories + normalized
                    }.sortedBy { it.nome.lowercase(java.util.Locale.forLanguageTag("pt-BR")) }

                    CategoryCatalog.setCustomCategories(nextCategories)

                    val renamedFrom = existing?.nome?.takeIf { !it.equals(normalized.nome, ignoreCase = false) }
                    if (renamedFrom == null) {
                        cur.copy(customCategories = nextCategories) to Triple(normalized, null as String?, null as AppSettings?)
                    } else {
                        val nextTxs = cur.transactions.map { tx ->
                            if (tx.tipo == TransactionType.EXPENSE && tx.categoria.equals(renamedFrom, ignoreCase = true)) {
                                tx.copy(categoria = normalized.nome)
                            } else tx
                        }
                        val nextBills = cur.fixedBills.map { bill ->
                            if (bill.categoria.equals(renamedFrom, ignoreCase = true)) {
                                bill.copy(categoria = normalized.nome)
                            } else bill
                        }
                        val oldItems = cur.settings.budgetAllocation.items
                        val movedPlan = oldItems.entries.firstOrNull { it.key.equals(renamedFrom, ignoreCase = true) }?.value
                        val nextSettings = if (movedPlan != null) {
                            val newItems = LinkedHashMap<String, BudgetItemPlan>()
                            oldItems.forEach { (k, v) ->
                                if (!k.equals(renamedFrom, ignoreCase = true)) newItems[k] = v
                            }
                            newItems[normalized.nome] = movedPlan
                            cur.settings.copy(
                                budgetAllocation = cur.settings.budgetAllocation.copy(items = newItems)
                            )
                        } else null

                        cur.copy(
                            customCategories = nextCategories,
                            transactions = nextTxs,
                            fixedBills = nextBills,
                            settings = nextSettings ?: cur.settings
                        ) to Triple(normalized, renamedFrom, nextSettings)
                    }
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (cat, renamedFrom, updatedSettings) = payload
                db.beginTransaction()
                try {
                    upsertCustomCategoryRow(db, cat)
                    if (renamedFrom != null) {
                        db.update(
                            "transactions",
                            ContentValues().apply { put("categoria", cat.nome) },
                            "tipo = 'EXPENSE' AND LOWER(categoria) = LOWER(?)",
                            arrayOf(renamedFrom)
                        )
                        db.update(
                            "fixed_bills",
                            ContentValues().apply { put("categoria", cat.nome) },
                            "LOWER(categoria) = LOWER(?)",
                            arrayOf(renamedFrom)
                        )
                        if (updatedSettings != null) {
                            persistSettingsRow(db, updatedSettings)
                        }
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        return saved != null
    }

    fun deleteCustomCategory(categoryId: String): Boolean {
        val deleted = commitStateAndPersist(
            tag = "deleteCustomCategory",
            reducer = { cur ->
                val target = cur.customCategories.firstOrNull { it.id == categoryId }
                if (target == null) {
                    cur to null
                } else {
                    val nextCategories = cur.customCategories.filterNot { it.id == categoryId }
                    CategoryCatalog.setCustomCategories(nextCategories)

                    val nextTxs = cur.transactions.map { tx ->
                        if (tx.tipo == TransactionType.EXPENSE && tx.categoria.equals(target.nome, ignoreCase = true)) {
                            tx.copy(categoria = "Outros")
                        } else tx
                    }
                    val nextBills = cur.fixedBills.map { bill ->
                        if (bill.categoria.equals(target.nome, ignoreCase = true)) {
                            bill.copy(categoria = "Outros")
                        } else bill
                    }
                    val oldItems = cur.settings.budgetAllocation.items
                    val hadBudgetEntry = oldItems.keys.any { it.equals(target.nome, ignoreCase = true) }
                    val nextSettings = if (hadBudgetEntry) {
                        val newItems = LinkedHashMap<String, BudgetItemPlan>()
                        oldItems.forEach { (k, v) ->
                            if (!k.equals(target.nome, ignoreCase = true)) newItems[k] = v
                        }
                        cur.settings.copy(
                            budgetAllocation = cur.settings.budgetAllocation.copy(items = newItems)
                        )
                    } else null

                    cur.copy(
                        customCategories = nextCategories,
                        transactions = nextTxs,
                        fixedBills = nextBills,
                        settings = nextSettings ?: cur.settings
                    ) to Triple(target, nextSettings, categoryId)
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (target, updatedSettings, removedId) = payload
                db.beginTransaction()
                try {
                    db.update(
                        "transactions",
                        ContentValues().apply { put("categoria", "Outros") },
                        "tipo = 'EXPENSE' AND LOWER(categoria) = LOWER(?)",
                        arrayOf(target.nome)
                    )
                    db.update(
                        "fixed_bills",
                        ContentValues().apply { put("categoria", "Outros") },
                        "LOWER(categoria) = LOWER(?)",
                        arrayOf(target.nome)
                    )
                    db.delete("custom_categories", "id = ?", arrayOf(removedId))
                    if (updatedSettings != null) {
                        persistSettingsRow(db, updatedSettings)
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        return deleted != null
    }

    fun deleteCreditCard(cardId: String): Boolean {
        val deleted = commitStateAndPersist(
            tag = "deleteCreditCard",
            reducer = { cur ->
                if (!canDeleteCreditCard(cardId, cur)) {
                    cur to null
                } else {
                    val remainingRaw = cur.creditCards.filterNot { it.id == cardId }
                    val remainingActive = remainingRaw.filterNot { it.isArchived }
                    val targetDefaultId = when {
                        remainingActive.isEmpty() -> null
                        remainingActive.any { it.isDefault } -> remainingActive.first { it.isDefault }.id
                        else -> remainingActive.first().id
                    }
                    val nextCards = remainingRaw
                        .map { it.copy(isDefault = targetDefaultId != null && it.id == targetDefaultId) }
                        .sortedWith(
                            compareBy<CreditCard> { it.isArchived }
                                .thenByDescending { it.isDefault }
                                .thenBy { it.nome.lowercase() }
                        )
                    val defaultCard = nextCards.firstOrNull { !it.isArchived && it.isDefault }
                    val nextSettings = if (defaultCard != null) {
                        cur.settings.copy(
                            diaFechamentoCartao = defaultCard.diaFechamento,
                            diaVencimentoCartao = defaultCard.diaVencimento
                        )
                    } else {
                        cur.settings
                    }
                    cur.copy(
                        creditCards = nextCards,
                        settings = nextSettings
                    ) to Triple(cardId, nextCards, nextSettings)
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (removedId, savedCards, savedSettings) = payload
                db.beginTransaction()
                try {
                    db.delete("credit_cards", "id = ?", arrayOf(removedId))
                    savedCards.forEach { c -> upsertCreditCardRow(db, c) }
                    persistSettingsRow(db, savedSettings)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        if (deleted != null) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = true)
        }
        return deleted != null
    }

    fun archiveCreditCard(cardId: String, today: LocalDate = LocalDate.now()): ArchiveCardResult {
        var result = ArchiveCardResult(false, "Cartão não encontrado.")
        commitStateAndPersist(
            tag = "archiveCreditCard",
            reducer = { cur ->
                val evaluation = evaluateArchiveCreditCard(cardId, cur, today)
                result = evaluation
                if (!evaluation.canArchive) {
                    cur to null
                } else {
                    val rawList = cur.creditCards.map { c ->
                        if (c.id == cardId) c.copy(isArchived = true, isDefault = false) else c
                    }
                    val activeList = rawList.filterNot { it.isArchived }
                    val targetDefaultId = when {
                        activeList.isEmpty() -> null
                        activeList.any { it.isDefault } -> activeList.first { it.isDefault }.id
                        else -> activeList.first().id
                    }
                    val nextCards = rawList
                        .map { it.copy(isDefault = targetDefaultId != null && it.id == targetDefaultId) }
                        .sortedWith(
                            compareBy<CreditCard> { it.isArchived }
                                .thenByDescending { it.isDefault }
                                .thenBy { it.nome.lowercase() }
                        )
                    val defaultCard = nextCards.firstOrNull { !it.isArchived && it.isDefault }
                    val nextSettings = if (defaultCard != null) {
                        cur.settings.copy(
                            diaFechamentoCartao = defaultCard.diaFechamento,
                            diaVencimentoCartao = defaultCard.diaVencimento
                        )
                    } else {
                        cur.settings
                    }
                    cur.copy(creditCards = nextCards, settings = nextSettings) to (nextCards to nextSettings)
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (savedCards, savedSettings) = payload
                db.beginTransaction()
                try {
                    savedCards.forEach { c -> upsertCreditCardRow(db, c) }
                    persistSettingsRow(db, savedSettings)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        if (result.canArchive) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = true)
        }
        return result
    }

    fun unarchiveCreditCard(cardId: String): Boolean {
        val restored = commitStateAndPersist(
            tag = "unarchiveCreditCard",
            reducer = { cur ->
                val target = cur.creditCards.firstOrNull { it.id == cardId && it.isArchived }
                if (target == null) {
                    cur to null
                } else {
                    val hadActiveDefault = cur.creditCards.any { !it.isArchived && it.isDefault }
                    val rawList = cur.creditCards.map { c ->
                        if (c.id == cardId) c.copy(isArchived = false, isDefault = !hadActiveDefault) else c
                    }
                    val activeList = rawList.filterNot { it.isArchived }
                    val targetDefaultId = activeList.firstOrNull { it.isDefault }?.id ?: activeList.firstOrNull()?.id
                    val nextCards = rawList
                        .map { it.copy(isDefault = targetDefaultId != null && it.id == targetDefaultId) }
                        .sortedWith(
                            compareBy<CreditCard> { it.isArchived }
                                .thenByDescending { it.isDefault }
                                .thenBy { it.nome.lowercase() }
                        )
                    val defaultCard = nextCards.firstOrNull { !it.isArchived && it.isDefault }
                    val nextSettings = if (defaultCard != null) {
                        cur.settings.copy(
                            diaFechamentoCartao = defaultCard.diaFechamento,
                            diaVencimentoCartao = defaultCard.diaVencimento
                        )
                    } else {
                        cur.settings
                    }
                    cur.copy(creditCards = nextCards, settings = nextSettings) to (nextCards to nextSettings)
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (savedCards, savedSettings) = payload
                db.beginTransaction()
                try {
                    savedCards.forEach { c -> upsertCreditCardRow(db, c) }
                    persistSettingsRow(db, savedSettings)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }
        if (restored != null) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = true)
        }
        return restored != null
    }

    fun toggleFixedIncomeReceived(anoMes: YearMonth, incomeId: String) {
        val key = "${anoMes}|$incomeId"
        commitStateAndPersist(
            tag = "toggleFixedIncomeReceived",
            reducer = { cur ->
                val nextReceived = !cur.receivedFixedIncomeKeys.contains(key)
                val nextKeys = if (nextReceived) cur.receivedFixedIncomeKeys + key else cur.receivedFixedIncomeKeys - key
                cur.copy(receivedFixedIncomeKeys = nextKeys) to nextReceived
            }
        ) { db, persistReceived ->
            if (persistReceived) {
                db.insertWithOnConflict("fixed_income_receipts", null, ContentValues().apply {
                    put("receipt_key", key)
                    put("income_id", incomeId)
                }, SQLiteDatabase.CONFLICT_IGNORE)
            } else {
                db.delete("fixed_income_receipts", "receipt_key = ?", arrayOf(key))
            }
        }
    }

    private fun upsertFixedIncomeRow(db: SQLiteDatabase, income: FixedIncome) {
        val values = ContentValues().apply {
            put("id", income.id)
            put("nome", income.nome)
            put("categoria", income.categoria)
            put("valor_cents", MoneyUtil.toCents(income.valor))
            put("dia_recebimento", income.diaRecebimento)
            put("forma_recebimento", income.formaRecebimento)
            put("inicio_ym", income.inicioYm)
            put("fim_ym", income.fimYm)
        }
        val updated = db.update("fixed_incomes", values, "id = ?", arrayOf(income.id))
        if (updated == 0) {
            db.insertOrThrow("fixed_incomes", null, values)
        }
    }

    fun upsertFixedIncome(income: FixedIncome) {
        val normalized = normalizeFixedIncome(income)
        commitStateAndPersist(
            tag = "upsertFixedIncome",
            reducer = { cur ->
                val exists = cur.fixedIncomes.any { it.id == normalized.id }
                val nextIncomes = if (exists) {
                    cur.fixedIncomes.map { if (it.id == normalized.id) normalized else it }
                } else {
                    cur.fixedIncomes + normalized
                }.sortedWith(compareBy<FixedIncome> { it.diaRecebimento }.thenBy { it.nome })
                cur.copy(fixedIncomes = nextIncomes) to normalized
            }
        ) { db, saved ->
            upsertFixedIncomeRow(db, saved)
        }
    }

    fun splitFixedIncomeFromMonth(
        existingId: String,
        updatedTemplate: FixedIncome,
        fromYm: YearMonth
    ): Pair<FixedIncome, FixedIncome>? {
        val current = _state.value.fixedIncomes.firstOrNull { it.id == existingId } ?: return null
        val prevEndYm = fromYm.minusMonths(1)
        val currentStartYm = current.inicioYm.takeIf { it.isNotBlank() }?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        if (currentStartYm != null && !currentStartYm.isBefore(fromYm)) {
            val direct = normalizeFixedIncome(updatedTemplate.copy(id = current.id))
            upsertFixedIncome(direct)
            return current to direct
        }
        val closedPrevious = normalizeFixedIncome(current.copy(fimYm = prevEndYm.toString()))
        val newFuture = normalizeFixedIncome(
            updatedTemplate.copy(
                id = UUID.randomUUID().toString(),
                inicioYm = fromYm.toString(),
                fimYm = if (updatedTemplate.fimYm.isNotBlank()) updatedTemplate.fimYm else current.fimYm
            )
        )
        commitStateAndPersist(
            tag = "splitFixedIncomeFromMonth",
            reducer = { cur ->
                val nextIncomes = (cur.fixedIncomes.filterNot { it.id == current.id } + closedPrevious + newFuture)
                    .sortedWith(compareBy<FixedIncome> { it.diaRecebimento }.thenBy { it.nome })
                val keysToMigrate = cur.receivedFixedIncomeKeys.filter { key ->
                    val sep = key.indexOf('|')
                    if (sep <= 0) false else {
                        val ymPart = runCatching { YearMonth.parse(key.substring(0, sep)) }.getOrNull()
                        val idPart = key.substring(sep + 1)
                        idPart == current.id && ymPart != null && !ymPart.isBefore(fromYm)
                    }
                }
                val migratedNewKeys = keysToMigrate.map { key -> "${key.substringBefore('|')}|${newFuture.id}" }
                val nextKeys = (cur.receivedFixedIncomeKeys - keysToMigrate.toSet()) + migratedNewKeys
                cur.copy(fixedIncomes = nextIncomes, receivedFixedIncomeKeys = nextKeys) to
                    Triple(closedPrevious, newFuture, keysToMigrate to migratedNewKeys)
            }
        ) { db, (savedOld, savedNew, keyMigration) ->
            db.beginTransaction()
            try {
                upsertFixedIncomeRow(db, savedOld)
                upsertFixedIncomeRow(db, savedNew)
                keyMigration.first.forEach { oldKey ->
                    db.delete("fixed_income_receipts", "receipt_key = ?", arrayOf(oldKey))
                }
                keyMigration.second.forEach { newKey ->
                    db.insertWithOnConflict("fixed_income_receipts", null, ContentValues().apply {
                        put("receipt_key", newKey)
                        put("income_id", savedNew.id)
                    }, SQLiteDatabase.CONFLICT_IGNORE)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
        return closedPrevious to newFuture
    }

    fun endFixedIncomeFromMonth(incomeId: String, stopFromYm: YearMonth) {
        val current = _state.value.fixedIncomes.firstOrNull { it.id == incomeId } ?: return
        val lastActiveYm = stopFromYm.minusMonths(1)
        val startYm = current.inicioYm.takeIf { it.isNotBlank() }?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
        if (startYm != null && lastActiveYm.isBefore(startYm)) {
            deleteFixedIncome(incomeId)
        } else {
            upsertFixedIncome(current.copy(fimYm = lastActiveYm.toString()))
        }
    }

    fun deleteFixedIncome(id: String) {
        commitStateAndPersist(
            tag = "deleteFixedIncome",
            reducer = { cur ->
                cur.copy(
                    fixedIncomes = cur.fixedIncomes.filterNot { it.id == id },
                    receivedFixedIncomeKeys = cur.receivedFixedIncomeKeys.filterNot { key ->
                        key.substringAfter('|', missingDelimiterValue = "") == id
                    }.toSet()
                ) to id
            }
        ) { db, deletedId ->
            db.delete("fixed_incomes", "id = ?", arrayOf(deletedId))
        }
    }

    private fun upsertGoalRow(db: SQLiteDatabase, goal: GoalItem) {
        val values = ContentValues().apply {
            put("id", goal.id)
            put("nome", goal.nome)
            put("meta_cents", MoneyUtil.toCents(goal.metaValor))
            put("is_divida", if (goal.isDivida) 1 else 0)
        }
        val updated = db.update("goals", values, "id = ?", arrayOf(goal.id))
        if (updated == 0) {
            db.insertOrThrow("goals", null, values)
        }
    }

    fun upsertGoal(goal: GoalItem) {
        val normalized = normalizeGoal(goal)
        commitStateAndPersist(
            tag = "upsertGoal",
            reducer = { cur ->
                val exists = cur.goals.any { it.id == normalized.id }
                val nextGoals = if (exists) {
                    cur.goals.map { if (it.id == normalized.id) normalized else it }
                } else {
                    cur.goals + normalized
                }.sortedByDescending { it.isDivida }
                cur.copy(goals = nextGoals) to normalized
            }
        ) { db, saved ->
            upsertGoalRow(db, saved)
        }
    }

    fun deleteGoal(id: String) {
        commitStateAndPersist(
            tag = "deleteGoal",
            reducer = { cur ->
                cur.copy(
                    goals = cur.goals.filterNot { it.id == id },
                    goalLedger = cur.goalLedger.filterNot { it.goalId == id }
                ) to id
            }
        ) { db, deletedId ->
            db.delete("goals", "id = ?", arrayOf(deletedId))
        }
    }

    fun restoreGoalWithMovements(goal: GoalItem, movements: List<GoalLedgerItem>) {
        val normalizedGoal = normalizeGoal(goal)
        val validMovs = movements.filter { it.goalId == normalizedGoal.id }
        commitStateAndPersist(
            tag = "restoreGoalWithMovements",
            reducer = { cur ->
                val nextGoals = (cur.goals.filterNot { it.id == normalizedGoal.id } + normalizedGoal)
                    .sortedByDescending { it.isDivida }
                val movIds = validMovs.map { it.id }.toSet()
                val nextLedger = (validMovs + cur.goalLedger.filterNot { movIds.contains(it.id) })
                    .sortedByDescending { it.dataIso }
                cur.copy(goals = nextGoals, goalLedger = nextLedger) to (normalizedGoal to validMovs)
            }
        ) { db, (savedGoal, savedMovs) ->
            db.beginTransaction()
            try {
                upsertGoalRow(db, savedGoal)
                savedMovs.asReversed().forEach { item ->
                    requireWrittenRow(
                        db.insertWithOnConflict("goal_ledger", null, ContentValues().apply {
                            put("id", item.id)
                            put("goal_id", item.goalId)
                            put("valor_cents", MoneyUtil.toCents(item.valor))
                            put("data_iso", item.dataIso)
                            put("observacao", item.observacao)
                        }, SQLiteDatabase.CONFLICT_REPLACE),
                        "goal_ledger"
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun addGoalMovement(goalId: String, valorSigned: BigDecimal, obs: String): Boolean =
        addGoalMovementReturning(goalId, valorSigned, obs) != null

    fun addGoalMovementReturning(
        goalId: String,
        valorSigned: BigDecimal,
        obs: String,
        dataIso: String = LocalDate.now().toString()
    ): GoalLedgerItem? {
        val sanitized = valorSigned.setScale(2, java.math.RoundingMode.HALF_UP)
        if (sanitized.compareTo(MoneyUtil.ZERO) == 0) return null
        val entry = GoalLedgerItem(
            id = UUID.randomUUID().toString(),
            goalId = goalId,
            valor = sanitized,
            dataIso = dataIso,
            observacao = obs
        )
        var rejectedReason: String? = null
        synchronized(stateLock) {
            val cur = _state.value
            val goal = cur.goals.firstOrNull { it.id == goalId }
            if (goal == null) {
                rejectedReason = "Meta não encontrada."
            } else {
                if (sanitized < MoneyUtil.ZERO) {
                    if (goal.isDivida) {
                        rejectedReason = "Acordos e dívidas não permitem resgate."
                    } else {
                        val saldoAtual = com.financasquinzenal.app.domain.rules
                            .saldoLiquidoMeta(goalId, cur.goalLedger)
                            .max(MoneyUtil.ZERO)
                        val err = com.financasquinzenal.app.domain.rules
                            .validarResgateMeta(sanitized.abs(), saldoAtual)
                        if (err != null) {
                            rejectedReason = err
                        }
                    }
                }
                if (rejectedReason == null) {
                    _state.value = cur.copy(
                        goalLedger = (listOf(entry) + cur.goalLedger).sortedByDescending { it.dataIso }
                    )
                    mutationSeq.incrementAndGet()
                    ioScope.launch {
                        runCatching {
                            helper.writableDatabase.insertOrThrow("goal_ledger", null, ContentValues().apply {
                                put("id", entry.id)
                                put("goal_id", entry.goalId)
                                put("valor_cents", MoneyUtil.toCents(entry.valor))
                                put("data_iso", entry.dataIso)
                                put("observacao", entry.observacao)
                            })
                        }.onSuccess {
                            notifyWidgets()
                        }.onFailure { err ->
                            Log.e("FinanceStore", "Falha ao persistir movimentação de meta: ${err.javaClass.simpleName}")
                            synchronized(stateLock) {
                                _state.value = _state.value.copy(
                                    goalLedger = _state.value.goalLedger.filterNot { it.id == entry.id }
                                )
                            }
                            _persistenceErrors.tryEmit("Não foi possível registrar a movimentação da meta.")
                            notifyWidgets()
                        }
                    }
                }
            }
        }
        if (rejectedReason != null) {
            _persistenceErrors.tryEmit(rejectedReason!!)
            return null
        }
        return entry
    }

    fun deleteGoalMovement(id: String): Boolean {
        var rejectedReason: String? = null
        val deleted = commitStateAndPersist(
            tag = "deleteGoalMovement",
            reducer = { cur ->
                val target = cur.goalLedger.firstOrNull { it.id == id }
                if (target == null) {
                    cur to false
                } else {
                    val remaining = cur.goalLedger.filterNot { it.id == id }
                    val nextGoalBalance = saldoLiquidoMeta(target.goalId, remaining)
                    if (nextGoalBalance < MoneyUtil.ZERO) {
                        rejectedReason = "Não é possível remover este aporte pois existem resgates que dependem dele."
                        cur to false
                    } else {
                        cur.copy(goalLedger = remaining) to true
                    }
                }
            },
            shouldPersist = { it }
        ) { db, _ ->
            db.delete("goal_ledger", "id = ?", arrayOf(id))
        }
        if (rejectedReason != null) {
            _persistenceErrors.tryEmit(rejectedReason!!)
        }
        return deleted
    }

    fun restoreGoalMovement(item: GoalLedgerItem): Boolean {
        val restored = commitStateAndPersist(
            tag = "restoreGoalMovement",
            reducer = { cur ->
                if (cur.goals.none { it.id == item.goalId } || item.valor.compareTo(MoneyUtil.ZERO) == 0) {
                    cur to false
                } else {
                    val remainingIfReplaced = cur.goalLedger.filterNot { it.id == item.id } + item
                    if (saldoLiquidoMeta(item.goalId, remainingIfReplaced) < MoneyUtil.ZERO) {
                        cur to false
                    } else {
                        val nextLedger = remainingIfReplaced.sortedByDescending { it.dataIso }
                        cur.copy(goalLedger = nextLedger) to true
                    }
                }
            },
            shouldPersist = { it }
        ) { db, _ ->
            requireWrittenRow(
                db.insertWithOnConflict("goal_ledger", null, ContentValues().apply {
                    put("id", item.id)
                    put("goal_id", item.goalId)
                    put("valor_cents", MoneyUtil.toCents(item.valor))
                    put("data_iso", item.dataIso)
                    put("observacao", item.observacao)
                }, SQLiteDatabase.CONFLICT_REPLACE),
                "goal_ledger"
            )
        }
        return restored
    }

    private fun sanitizeSettings(raw: AppSettings): AppSettings =
        raw.copy(
            salarioDia01 = raw.salarioDia01.max(MoneyUtil.ZERO),
            salarioDia15 = if (raw.mensalUnico) MoneyUtil.ZERO else raw.salarioDia15.max(MoneyUtil.ZERO),
            tetoVariavel = raw.tetoVariavel.max(MoneyUtil.ZERO),
            colchaoValor = raw.colchaoValor.max(MoneyUtil.ZERO),
            colchaoMeses = sanitizeColchaoMeses(raw.colchaoMeses),
            diaFechamentoCartao = raw.diaFechamentoCartao.coerceIn(1, 31),
            diaVencimentoCartao = raw.diaVencimentoCartao.coerceIn(1, 31),
            lembreteHora = raw.lembreteHora.coerceIn(0, 23),
            lembreteMinuto = raw.lembreteMinuto.coerceIn(0, 59),
            lembreteDiasAntecedencia = raw.lembreteDiasAntecedencia.coerceIn(0, 7),
            themeMode = sanitizeThemeMode(raw.themeMode),
            diaPagamentoUnico = raw.diaPagamentoUnico.coerceIn(1, 31),
            diaPagamentoQ1 = raw.diaPagamentoQ1.coerceIn(1, 31),
            diaPagamentoQ2 = raw.diaPagamentoQ2.coerceIn(1, 31),
            handledRolloverMonths = sanitizeColchaoMeses(raw.handledRolloverMonths),
            lastBackupIso = sanitizeIsoDate(raw.lastBackupIso),
            backupReminderSnoozedUntilIso = sanitizeIsoDate(raw.backupReminderSnoozedUntilIso)
        )

    private fun withHandledRolloverMonth(
        current: String,
        ym: YearMonth,
        include: Boolean
    ): String {
        val target = ym.toString()
        val list = current.split(",")
            .map { it.trim() }
            .filter { token -> token.isNotEmpty() && runCatching { YearMonth.parse(token) }.isSuccess }
            .toMutableList()
        if (include) {
            if (target !in list) list.add(target)
        } else {
            list.removeAll { it == target }
        }
        return list.distinct().joinToString(", ")
    }

    fun dismissMonthRollover(sourceMonth: YearMonth) {
        transformSettingsSafely("dismissMonthRollover") { cur ->
            cur.settings.copy(
                handledRolloverMonths = withHandledRolloverMonth(
                    cur.settings.handledRolloverMonths,
                    sourceMonth,
                    include = true
                )
            )
        }
    }

    fun unmarkMonthRollover(sourceMonth: YearMonth) {
        transformSettingsSafely("unmarkMonthRollover") { cur ->
            cur.settings.copy(
                handledRolloverMonths = withHandledRolloverMonth(
                    cur.settings.handledRolloverMonths,
                    sourceMonth,
                    include = false
                )
            )
        }
    }

    fun transferMonthSurplusToNextMonth(
        sourceMonth: YearMonth,
        targetMonth: YearMonth,
        amount: BigDecimal
    ): TransactionItem? {
        val sanitizedAmount = amount.setScale(2, java.math.RoundingMode.HALF_UP)
        if (sanitizedAmount <= MoneyUtil.ZERO) return null
        val tx = normalizeTx(
            TransactionItem(
                id = rolloverTransactionId(sourceMonth),
                tipo = TransactionType.INCOME,
                nome = "Sobra de ${formatMesCurtoRollover(sourceMonth)}",
                valor = sanitizedAmount,
                categoria = "Renda Extra",
                dataIso = targetMonth.atDay(1).toString(),
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        return commitStateAndPersist(
            tag = "transferMonthSurplusToNextMonth",
            reducer = { cur ->
                val exists = cur.transactions.any { it.id == tx.id }
                val nextTxs = if (exists) {
                    cur.transactions.map { if (it.id == tx.id) tx else it }
                } else {
                    listOf(tx) + cur.transactions
                }.sortedByDescending { it.dataIso }
                val nextSettings = cur.settings.copy(
                    handledRolloverMonths = withHandledRolloverMonth(
                        cur.settings.handledRolloverMonths,
                        sourceMonth,
                        include = true
                    )
                )
                cur.copy(transactions = nextTxs, settings = nextSettings) to (tx to nextSettings)
            }
        ) { db, (savedTx, savedSettings) ->
            db.beginTransaction()
            try {
                upsertTransactionRow(db, savedTx)
                persistSettingsRow(db, savedSettings)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }.first
    }

    fun undoTransferMonthSurplus(sourceMonth: YearMonth, transactionId: String) {
        commitStateAndPersist(
            tag = "undoTransferMonthSurplus",
            reducer = { cur ->
                val nextTxs = cur.transactions.filterNot { it.id == transactionId }
                val nextSettings = cur.settings.copy(
                    handledRolloverMonths = withHandledRolloverMonth(
                        cur.settings.handledRolloverMonths,
                        sourceMonth,
                        include = false
                    )
                )
                cur.copy(transactions = nextTxs, settings = nextSettings) to (transactionId to nextSettings)
            }
        ) { db, (removedId, savedSettings) ->
            db.beginTransaction()
            try {
                db.delete("transactions", "id = ?", arrayOf(removedId))
                persistSettingsRow(db, savedSettings)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun saveMonthSurplusToGoal(
        sourceMonth: YearMonth,
        goalId: String,
        amount: BigDecimal,
        obs: String
    ): GoalLedgerItem? {
        val sanitizedAmount = amount.setScale(2, java.math.RoundingMode.HALF_UP)
        if (sanitizedAmount <= MoneyUtil.ZERO) return null
        val entry = GoalLedgerItem(
            id = UUID.randomUUID().toString(),
            goalId = goalId,
            valor = sanitizedAmount,
            dataIso = LocalDate.now().toString(),
            observacao = obs
        )
        return commitStateAndPersist(
            tag = "saveMonthSurplusToGoal",
            reducer = { cur ->
                if (cur.goals.none { it.id == goalId }) {
                    cur to null
                } else {
                    val nextLedger = (listOf(entry) + cur.goalLedger).sortedByDescending { it.dataIso }
                    val nextSettings = cur.settings.copy(
                        handledRolloverMonths = withHandledRolloverMonth(
                            cur.settings.handledRolloverMonths,
                            sourceMonth,
                            include = true
                        )
                    )
                    cur.copy(goalLedger = nextLedger, settings = nextSettings) to (entry to nextSettings)
                }
            },
            shouldPersist = { it != null }
        ) { db, payload ->
            if (payload != null) {
                val (savedEntry, savedSettings) = payload
                db.beginTransaction()
                try {
                    requireWrittenRow(
                        db.insertWithOnConflict("goal_ledger", null, ContentValues().apply {
                            put("id", savedEntry.id)
                            put("goal_id", savedEntry.goalId)
                            put("valor_cents", MoneyUtil.toCents(savedEntry.valor))
                            put("data_iso", savedEntry.dataIso)
                            put("observacao", savedEntry.observacao)
                        }, SQLiteDatabase.CONFLICT_REPLACE),
                        "goal_ledger"
                    )
                    persistSettingsRow(db, savedSettings)
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
        }?.first
    }

    fun undoSaveMonthSurplusToGoal(sourceMonth: YearMonth, ledgerId: String) {
        commitStateAndPersist(
            tag = "undoSaveMonthSurplusToGoal",
            reducer = { cur ->
                val nextLedger = cur.goalLedger.filterNot { it.id == ledgerId }
                val nextSettings = cur.settings.copy(
                    handledRolloverMonths = withHandledRolloverMonth(
                        cur.settings.handledRolloverMonths,
                        sourceMonth,
                        include = false
                    )
                )
                cur.copy(goalLedger = nextLedger, settings = nextSettings) to (ledgerId to nextSettings)
            }
        ) { db, (removedId, savedSettings) ->
            db.beginTransaction()
            try {
                db.delete("goal_ledger", "id = ?", arrayOf(removedId))
                persistSettingsRow(db, savedSettings)
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    private fun persistSettingsRow(db: SQLiteDatabase, sanitized: AppSettings) {
        requireWrittenRow(
            db.insertWithOnConflict(
                "settings",
                null,
                settingsToContentValues(sanitized),
                SQLiteDatabase.CONFLICT_REPLACE
            ),
            "settings"
        )
    }

    private fun transformSettingsSafely(
        tag: String,
        transform: (FinanceUiState) -> AppSettings?
    ) {
        if (synchronized(stateLock) { _state.value.isLoading }) {
            // Adia mutações incrementais de settings para após o carregamento inicial na fila única de I/O
            ioScope.launch {
                val updated = commitStateAndPersist(
                    tag = tag,
                    reducer = { cur ->
                        val nextSettings = transform(cur)?.let(::sanitizeSettings)
                        if (nextSettings == null) cur to null else cur.copy(settings = nextSettings) to nextSettings
                    },
                    shouldPersist = { it != null }
                ) { db, saved ->
                    persistSettingsRow(db, saved!!)
                }
                if (updated != null) {
                    ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
                }
            }
            return
        }
        val updated = commitStateAndPersist(
            tag = tag,
            reducer = { cur ->
                val nextSettings = transform(cur)?.let(::sanitizeSettings)
                if (nextSettings == null) cur to null else cur.copy(settings = nextSettings) to nextSettings
            },
            shouldPersist = { it != null }
        ) { db, saved ->
            persistSettingsRow(db, saved!!)
        }
        if (updated != null) {
            ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
        }
    }

    fun updateSettings(newSettings: AppSettings) {
        if (synchronized(stateLock) { _state.value.isLoading }) {
            ioScope.launch {
                applyUpdateSettingsInternal(newSettings)
            }
            return
        }
        applyUpdateSettingsInternal(newSettings)
    }

    private fun applyUpdateSettingsInternal(newSettings: AppSettings) {
        val sanitized = sanitizeSettings(newSettings)
        val anoMes = YearMonth.now()
        val updated = commitStateAndPersist(
            tag = "updateSettings",
            reducer = { cur ->
                val oldSalaryCents = cur.settings.salarioPadraoMensalCents
                val newSalaryCents = sanitized.salarioPadraoMensalCents
                val salaryDropCents = oldSalaryCents - newSalaryCents

                val resolvedSettings = if (!cur.isLoading && salaryDropCents > 0L) {
                    val previewState = cur.copy(settings = sanitized)
                    val txsDoMes = previewState.transactions.filter { it.effectiveYearMonth() == anoMes }
                    val incomeCents = baseIncomeCentsOf(previewState, txsDoMes, mesAtual = anoMes, hojeYm = anoMes)
                    val fixedCents = activeFixedBillsOf(anoMes, previewState, txsDoMes, anoMes)
                        .sumOf { MoneyUtil.toCents(it.valor) }
                    val availCents = availableCents(incomeCents, fixedCents)
                    val compensated = compensateGoalIfOver(
                        allocation = sanitized.budgetAllocation,
                        availableCents = availCents,
                        reasonCode = "income_down",
                        deltaCents = salaryDropCents
                    )
                    sanitized.copy(budgetAllocation = compensated)
                } else {
                    sanitized
                }
                val nextCards = if (cur.creditCards.any { !it.isArchived }) {
                    cur.creditCards.map { c ->
                        if (!c.isArchived && c.isDefault) {
                            c.copy(
                                diaFechamento = resolvedSettings.diaFechamentoCartao,
                                diaVencimento = resolvedSettings.diaVencimentoCartao
                            )
                        } else c
                    }
                } else {
                    cur.creditCards
                }
                val defaultCardChanged = nextCards != cur.creditCards
                cur.copy(settings = resolvedSettings, creditCards = nextCards) to
                    (resolvedSettings to if (defaultCardChanged) nextCards.firstOrNull { !it.isArchived && it.isDefault } else null)
            }
        ) { db, (saved, updatedDefaultCard) ->
            persistSettingsRow(db, saved)
            if (updatedDefaultCard != null) {
                upsertCreditCardRow(db, updatedDefaultCard)
            }
        }
        ReminderScheduler.syncAfterFinanceChange(appContext, _state.value, forceReschedule = false)
    }

    fun updateBudgetAllocation(allocation: CategoryBudgetAllocation) {
        transformSettingsSafely("updateBudgetAllocation") { cur ->
            cur.settings.copy(budgetAllocation = allocation)
        }
    }

    fun acknowledgeBudgetNotice() {
        transformSettingsSafely("acknowledgeBudgetNotice") { cur ->
            val notice = cur.settings.budgetAllocation.notice
            if (notice == null || notice.acknowledged) {
                null
            } else {
                cur.settings.copy(
                    budgetAllocation = cur.settings.budgetAllocation.copy(
                        notice = notice.copy(acknowledged = true)
                    )
                )
            }
        }
    }

    fun toggleOcultarSaldos() {
        transformSettingsSafely("toggleOcultarSaldos") { cur ->
            cur.settings.copy(ocultarSaldos = !cur.settings.ocultarSaldos)
        }
    }

    fun setMensalUnico(enabled: Boolean) {
        val anoMes = YearMonth.now()
        transformSettingsSafely("setMensalUnico") { cur ->
            if (cur.settings.mensalUnico == enabled) {
                null
            } else {
                val baseNext = sanitizeSettings(
                    cur.settings.copy(
                        mensalUnico = enabled,
                        salarioDia15 = if (enabled) MoneyUtil.ZERO else cur.settings.salarioDia15
                    )
                )
                val salaryDropCents = cur.settings.salarioPadraoMensalCents - baseNext.salarioPadraoMensalCents
                if (salaryDropCents > 0L) {
                    val previewState = cur.copy(settings = baseNext)
                    val txsDoMes = previewState.transactions.filter { it.effectiveYearMonth() == anoMes }
                    val incomeCents = baseIncomeCentsOf(previewState, txsDoMes, mesAtual = anoMes, hojeYm = anoMes)
                    val fixedCents = activeFixedBillsOf(anoMes, previewState, txsDoMes, anoMes)
                        .sumOf { MoneyUtil.toCents(it.valor) }
                    val availCents = availableCents(incomeCents, fixedCents)
                    val compensated = compensateGoalIfOver(
                        allocation = baseNext.budgetAllocation,
                        availableCents = availCents,
                        reasonCode = "income_down",
                        deltaCents = salaryDropCents
                    )
                    baseNext.copy(budgetAllocation = compensated)
                } else {
                    baseNext
                }
            }
        }
    }

    fun exportMonthCsv(anoMes: YearMonth): String =
        buildMonthCsv(anoMes = anoMes, state = _state.value)

    fun recordBackupCompleted(date: LocalDate = LocalDate.now()) {
        transformSettingsSafely("recordBackupCompleted") { cur ->
            cur.settings.copy(
                lastBackupIso = date.toString(),
                backupReminderSnoozedUntilIso = ""
            )
        }
    }

    fun snoozeBackupReminder(
        days: Long = BACKUP_REMINDER_SNOOZE_DAYS,
        hoje: LocalDate = LocalDate.now()
    ) {
        transformSettingsSafely("snoozeBackupReminder") { cur ->
            cur.settings.copy(
                backupReminderSnoozedUntilIso = hoje.plusDays(days.coerceAtLeast(1L)).toString()
            )
        }
    }

    fun setBackupReminderSnoozedUntil(iso: String) {
        transformSettingsSafely("setBackupReminderSnoozedUntil") { cur ->
            cur.settings.copy(
                backupReminderSnoozedUntilIso = sanitizeIsoDate(iso)
            )
        }
    }

    fun exportBackupJson(overrideLastBackupIso: String? = null): String {
        val current = _state.value
        val targetState = if (overrideLastBackupIso != null) {
            current.copy(
                settings = current.settings.copy(
                    lastBackupIso = sanitizeIsoDate(overrideLastBackupIso),
                    backupReminderSnoozedUntilIso = ""
                )
            )
        } else {
            current
        }
        return exportBackupJsonFromState(targetState)
    }

    private fun exportBackupJsonFromState(st: FinanceUiState): String {
        val root = JSONObject()
        root.put("version", CURRENT_BACKUP_VERSION)
        root.put("exportedAt", LocalDate.now().toString())

        val billsArr = JSONArray()
        st.fixedBills.forEach { b ->
            billsArr.put(JSONObject().apply {
                put("id", b.id)
                put("nome", b.nome)
                put("categoria", b.categoria)
                put("valorCents", MoneyUtil.toCents(b.valor))
                put("diaVencimento", b.diaVencimento)
                put("formaPagamento", b.formaPagamento)
                put("inicioYm", b.inicioYm)
                put("fimYm", b.fimYm)
                put("cardId", b.cardId)
            })
        }
        root.put("fixedBills", billsArr)

        val paidArr = JSONArray()
        st.paidFixedKeys.forEach { paidArr.put(it) }
        root.put("paidFixedKeys", paidArr)

        val fixedIncomesArr = JSONArray()
        st.fixedIncomes.forEach { inc ->
            fixedIncomesArr.put(JSONObject().apply {
                put("id", inc.id)
                put("nome", inc.nome)
                put("categoria", inc.categoria)
                put("valorCents", MoneyUtil.toCents(inc.valor))
                put("diaRecebimento", inc.diaRecebimento)
                put("formaRecebimento", inc.formaRecebimento)
                put("inicioYm", inc.inicioYm)
                put("fimYm", inc.fimYm)
            })
        }
        root.put("fixedIncomes", fixedIncomesArr)

        val receivedIncomesArr = JSONArray()
        st.receivedFixedIncomeKeys.forEach { receivedIncomesArr.put(it) }
        root.put("receivedFixedIncomeKeys", receivedIncomesArr)

        val txArr = JSONArray()
        st.transactions.forEach { t ->
            txArr.put(JSONObject().apply {
                put("id", t.id)
                put("tipo", t.tipo.code)
                put("nome", t.nome)
                put("valorCents", MoneyUtil.toCents(t.valor))
                put("categoria", t.categoria)
                put("dataIso", t.dataIso)
                put("formaPagamento", t.formaPagamento)
                put("status", t.status.code)
                put("faturaYm", t.faturaYm)
                put("faturaDia", t.faturaDia)
                put("installmentGroupId", t.installmentGroupId)
                put("cardId", t.cardId)
                put("observacao", t.observacao)
                put("creditEntryType", t.creditEntryType.code)
                put("originInvoiceYm", t.originInvoiceYm)
            })
        }
        root.put("transactions", txArr)

        val creditCardsArr = JSONArray()
        effectiveCreditCardsOf(st).forEach { c ->
            creditCardsArr.put(JSONObject().apply {
                put("id", c.id)
                put("nome", c.nome)
                put("diaFechamento", c.diaFechamento)
                put("diaVencimento", c.diaVencimento)
                put("isDefault", c.isDefault)
                put("limiteCents", MoneyUtil.toCents(c.limite).coerceAtLeast(0L))
                put("bankPresetId", c.bankPresetId)
                put("colorHex", c.colorHex)
                put("cardBrand", c.cardBrand)
                put("isArchived", c.isArchived)
                put("customInitials", c.customInitials)
                put("lastDigits", c.lastDigits)
            })
        }
        root.put("creditCards", creditCardsArr)

        val invoicePaymentsArr = JSONArray()
        st.creditInvoicePayments.forEach { p ->
            invoicePaymentsArr.put(JSONObject().apply {
                put("id", p.id)
                put("cardId", p.cardId)
                put("invoiceYm", p.invoiceYm)
                put("paymentDateIso", p.paymentDateIso)
                put("amountCents", p.amountCents.coerceAtLeast(0L))
                put("kind", p.kind.code)
                put("paymentMethod", p.paymentMethod)
                put("settledTransactionIds", JSONArray(p.settledTransactionIds))
                put("settledFixedBillKeys", JSONArray(p.settledFixedBillKeys))
                put("generatedTransactionIds", JSONArray(p.generatedTransactionIds))
                put("observacao", p.observacao)
            })
        }
        root.put("creditInvoicePayments", invoicePaymentsArr)

        val customCatsArr = JSONArray()
        st.customCategories.forEach { cat ->
            customCatsArr.put(JSONObject().apply {
                put("id", cat.id)
                put("nome", cat.nome)
                put("layer", cat.layer.code)
                put("iconKey", cat.iconKey.code)
            })
        }
        root.put("customCategories", customCatsArr)

        val goalsArr = JSONArray()
        st.goals.forEach { g ->
            goalsArr.put(JSONObject().apply {
                put("id", g.id)
                put("nome", g.nome)
                put("metaCents", MoneyUtil.toCents(g.metaValor))
                put("isDivida", g.isDivida)
            })
        }
        root.put("goals", goalsArr)

        val ledgerArr = JSONArray()
        st.goalLedger.forEach { m ->
            ledgerArr.put(JSONObject().apply {
                put("id", m.id)
                put("goalId", m.goalId)
                put("valorCents", MoneyUtil.toCents(m.valor))
                put("dataIso", m.dataIso)
                put("observacao", m.observacao)
            })
        }
        root.put("goalLedger", ledgerArr)

        val s = st.settings
        root.put("settings", JSONObject().apply {
            put("salarioDia01Cents", MoneyUtil.toCents(s.salarioDia01))
            put("salarioDia15Cents", MoneyUtil.toCents(s.salarioDia15))
            put("tetoVariavelCents", MoneyUtil.toCents(s.tetoVariavel))
            put("colchaoValorCents", MoneyUtil.toCents(s.colchaoValor))
            put("colchaoMeses", s.colchaoMeses)
            put("ocultarSaldos", s.ocultarSaldos)
            put("diaFechamentoCartao", s.diaFechamentoCartao)
            put("diaVencimentoCartao", s.diaVencimentoCartao)
            put("lembretesAtivos", s.lembretesAtivos)
            put("lembreteHora", s.lembreteHora)
            put("lembreteMinuto", s.lembreteMinuto)
            put("lembreteDiasAntecedencia", s.lembreteDiasAntecedencia)
            put("budgetAllocationJson", s.budgetAllocation.toJsonString())
            put("biometricLockEnabled", s.biometricLockEnabled)
            put("themeMode", s.themeMode)
            put("onboardingCompleted", s.onboardingCompleted)
            put("mensalUnico", s.mensalUnico)
            put("diaPagamentoUnico", s.diaPagamentoUnico)
            put("diaPagamentoQ1", s.diaPagamentoQ1)
            put("diaPagamentoQ2", s.diaPagamentoQ2)
            put("handledRolloverMonths", s.handledRolloverMonths)
            put("lastBackupIso", s.lastBackupIso)
            put("backupReminderSnoozedUntilIso", s.backupReminderSnoozedUntilIso)
        })

        return root.toString(2)
    }

    private fun listValidSnapshotFiles(dir: java.io.File): List<java.io.File> =
        dir.listFiles()
            ?.filter { it.isFile && !it.name.endsWith(".tmp") }
            ?.sortedWith(compareByDescending<java.io.File> { it.lastModified() }.thenByDescending { it.name })
            .orEmpty()

    private fun executeRestoreLastAutoSnapshotOnIoThread(): Boolean {
        val dir = autoBackupDir()
        val candidates = listValidSnapshotFiles(dir)
        if (candidates.isEmpty()) {
            _hasAutoSnapshot.value = false
            return false
        }
        for (file in candidates) {
            val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull() ?: continue
            val json = SnapshotCryptoHelper.decryptIfNeeded(raw) ?: continue
            if (executeRestoreOnIoThread(json, createSafetySnapshot = true)) {
                return true
            }
        }
        return false
    }

    @VisibleForTesting
    fun restoreLastAutoSnapshot(): Boolean =
        runBlocking(ioDispatcher) {
            executeRestoreLastAutoSnapshotOnIoThread()
        }

    suspend fun restoreLastAutoSnapshotSuspending(): Boolean =
        withContext(ioDispatcher) {
            executeRestoreLastAutoSnapshotOnIoThread()
        }

    @VisibleForTesting
    fun hasAutoSnapshot(): Boolean {
        val dir = autoBackupDir()
        val hasAny = dir.listFiles()?.isNotEmpty() == true
        _hasAutoSnapshot.value = hasAny
        return hasAny
    }

    @VisibleForTesting
    fun restoreBackupJson(rawJson: String): Boolean =
        runBlocking(ioDispatcher) {
            executeRestoreOnIoThread(rawJson, createSafetySnapshot = true)
        }

    suspend fun restoreBackupJsonSuspending(rawJson: String): Boolean =
        withContext(ioDispatcher) {
            executeRestoreOnIoThread(rawJson, createSafetySnapshot = true)
        }

    private data class ValidatedBackupPayload(
        val fixedBills: List<FixedBill>,
        val paidFixedKeys: Set<String>,
        val transactions: List<TransactionItem>,
        val goals: List<GoalItem>,
        val goalLedger: List<GoalLedgerItem>,
        val settings: AppSettings,
        val fixedIncomes: List<FixedIncome> = emptyList(),
        val receivedFixedIncomeKeys: Set<String> = emptySet(),
        val creditCards: List<CreditCard> = emptyList(),
        val customCategories: List<CustomCategory> = emptyList(),
        val creditInvoicePayments: List<CreditInvoicePayment> = emptyList()
    )

    private fun parseAndValidateBackupPayload(rawJson: String): ValidatedBackupPayload? {
        if (rawJson.isBlank() || rawJson.length > MAX_BACKUP_JSON_CHARS) {
            Log.e("FinanceStore", "Falha ao validar backup: conteúdo JSON vazio ou acima do limite.")
            return null
        }
        return runCatching {
            val root = JSONObject(rawJson)
            if (root.has("version")) {
                val backupVersion = root.optInt("version", -1)
                require(backupVersion in 1..CURRENT_BACKUP_VERSION) {
                    "Versão de backup não suportada: $backupVersion"
                }
            }
            val billsArr = root.optJSONArray("fixedBills") ?: error("Campo obrigatório 'fixedBills' ausente ou inválido.")
            val txArr = root.optJSONArray("transactions") ?: error("Campo obrigatório 'transactions' ausente ou inválido.")
            val goalsArr = root.optJSONArray("goals") ?: error("Campo obrigatório 'goals' ausente ou inválido.")
            val sObj = root.optJSONObject("settings") ?: error("Campo obrigatório 'settings' ausente ou inválido.")

            val seenCustomCatIds = HashSet<String>()
            val seenCustomCatNames = HashSet<String>()
            val parsedCustomCategories = mutableListOf<CustomCategory>()
            val customCatsArr = root.optJSONArray("customCategories") ?: JSONArray()
            for (i in 0 until customCatsArr.length()) {
                val o = customCatsArr.getJSONObject(i)
                val id = o.getString("id").trim()
                val nome = o.getString("nome").trim().take(32)
                require(id.isNotEmpty() && !id.contains('|') && seenCustomCatIds.add(id)) {
                    "ID de categoria personalizada inválido ou duplicado."
                }
                require(nome.isNotEmpty() && !CategoryCatalog.isBuiltInExpenseCategory(nome)) {
                    "Nome de categoria personalizada inválido ou reservado."
                }
                val nameKey = nome.lowercase(java.util.Locale.forLanguageTag("pt-BR"))
                require(seenCustomCatNames.add(nameKey)) { "Nome de categoria personalizada duplicado." }
                val rawLayer = CategoryLayer.fromCode(o.optString("layer", "flexible"))
                val safeLayer = if (rawLayer == CategoryLayer.ESSENTIAL) CategoryLayer.ESSENTIAL else CategoryLayer.FLEXIBLE
                val iconKey = CategoryKey.fromCode(o.optString("iconKey", "outros"))
                parsedCustomCategories.add(CustomCategory(id = id, nome = nome, layer = safeLayer, iconKey = iconKey))
            }

            val previousCatalog = CategoryCatalog.customCategories()
            CategoryCatalog.setCustomCategories(parsedCustomCategories)
            try {

            val seenBillIds = HashSet<String>(billsArr.length())
            val parsedBills = ArrayList<FixedBill>(billsArr.length())
            for (i in 0 until billsArr.length()) {
                val o = billsArr.getJSONObject(i)
                val id = o.getString("id").trim()
                val nome = o.getString("nome").trim()
                val categoriaRaw = o.getString("categoria").trim()
                val valorCents = o.getLong("valorCents")
                val diaVenc = o.getInt("diaVencimento")
                val formaPagamento = o.getString("formaPagamento").trim()
                val inicioYm = o.optString("inicioYm", "").trim()
                val fimYm = o.optString("fimYm", "").trim()
                val billCardId = o.optString("cardId", "").trim()

                require(id.isNotEmpty() && !id.contains('|') && seenBillIds.add(id)) { "ID de conta fixa inválido ou duplicado." }
                require(nome.isNotEmpty() && categoriaRaw.isNotEmpty()) { "Conta fixa com campos obrigatórios vazios." }
                require(valorCents >= 0L) { "Valor negativo em conta fixa." }
                require(diaVenc in 1..31) { "Dia de vencimento fora do intervalo permitido." }
                require(formaPagamento.isNotEmpty()) { "Forma de pagamento vazia em conta fixa." }
                if (inicioYm.isNotEmpty()) {
                    YearMonth.parse(inicioYm)
                }
                if (fimYm.isNotEmpty()) {
                    YearMonth.parse(fimYm)
                }

                parsedBills.add(
                    FixedBill(
                        id = id,
                        nome = nome,
                        categoria = CategoryCatalog.normalizeCategory(categoriaRaw),
                        valor = MoneyUtil.fromCents(valorCents),
                        diaVencimento = diaVenc,
                        formaPagamento = formaPagamento,
                        inicioYm = inicioYm,
                        fimYm = sanitizeFimYm(fimYm, inicioYm),
                        cardId = billCardId
                    )
                )
            }

            val parsedPaidKeys = LinkedHashSet<String>()
            val paidArr = root.optJSONArray("paidFixedKeys") ?: JSONArray()
            for (i in 0 until paidArr.length()) {
                val key = paidArr.getString(i).trim()
                val sepIdx = key.indexOf('|')
                require(sepIdx > 0 && sepIdx < key.lastIndex) { "Chave de pagamento fixo inválida." }
                YearMonth.parse(key.substring(0, sepIdx))
                val billId = key.substring(sepIdx + 1)
                if (seenBillIds.contains(billId)) {
                    parsedPaidKeys.add(key)
                } else {
                    Log.w("FinanceStore", "Chave órfã em paidFixedKeys descartada durante restauração de backup.")
                }
            }

            val seenIncomeIds = HashSet<String>()
            val parsedFixedIncomes = mutableListOf<FixedIncome>()
            val fixedIncomesArr = root.optJSONArray("fixedIncomes") ?: JSONArray()
            for (i in 0 until fixedIncomesArr.length()) {
                val o = fixedIncomesArr.getJSONObject(i)
                val id = o.getString("id").trim()
                val nome = o.getString("nome").trim()
                val categoriaRaw = o.optString("categoria", "Renda Extra").trim().ifEmpty { "Renda Extra" }
                val valorCents = o.getLong("valorCents")
                val diaRec = o.getInt("diaRecebimento")
                val formaRec = o.optString("formaRecebimento", "Pix").trim().ifEmpty { "Pix" }
                val inicioYm = o.optString("inicioYm", "").trim()
                val fimYm = o.optString("fimYm", "").trim()

                require(id.isNotEmpty() && !id.contains('|') && seenIncomeIds.add(id)) { "ID de receita recorrente inválido ou duplicado." }
                require(nome.isNotEmpty()) { "Receita recorrente com nome vazio." }
                require(valorCents >= 0L) { "Valor negativo em receita recorrente." }
                require(diaRec in 1..31) { "Dia de recebimento fora do intervalo permitido." }
                if (inicioYm.isNotEmpty()) YearMonth.parse(inicioYm)
                if (fimYm.isNotEmpty()) YearMonth.parse(fimYm)

                parsedFixedIncomes.add(
                    FixedIncome(
                        id = id,
                        nome = nome,
                        categoria = CategoryCatalog.normalizeIncomeCategory(categoriaRaw),
                        valor = MoneyUtil.fromCents(valorCents),
                        diaRecebimento = diaRec,
                        formaRecebimento = formaRec,
                        inicioYm = inicioYm,
                        fimYm = sanitizeFimYm(fimYm, inicioYm)
                    )
                )
            }

            val parsedReceivedIncomeKeys = LinkedHashSet<String>()
            val receivedIncomesArr = root.optJSONArray("receivedFixedIncomeKeys") ?: JSONArray()
            for (i in 0 until receivedIncomesArr.length()) {
                val key = receivedIncomesArr.getString(i).trim()
                val sepIdx = key.indexOf('|')
                require(sepIdx > 0 && sepIdx < key.lastIndex) { "Chave de recebimento fixo inválida." }
                YearMonth.parse(key.substring(0, sepIdx))
                val incomeId = key.substring(sepIdx + 1)
                if (seenIncomeIds.contains(incomeId)) {
                    parsedReceivedIncomeKeys.add(key)
                } else {
                    Log.w("FinanceStore", "Chave órfã em receivedFixedIncomeKeys descartada durante restauração de backup.")
                }
            }

            val seenTxIds = HashSet<String>(txArr.length())
            val parsedTxs = ArrayList<TransactionItem>(txArr.length())
            for (i in 0 until txArr.length()) {
                val o = txArr.getJSONObject(i)
                val id = o.getString("id").trim()
                val tipoCode = o.getString("tipo").trim()
                require(tipoCode == TransactionType.INCOME.code || tipoCode == TransactionType.EXPENSE.code) {
                    "Tipo de transação inválido."
                }
                val tipo = TransactionType.fromCode(tipoCode)
                val nome = o.getString("nome").trim()
                val valorCents = o.getLong("valorCents")
                val categoriaRaw = o.optString("categoria", "").trim().ifEmpty {
                    if (tipo == TransactionType.INCOME) "Salário" else ""
                }
                val dataIso = o.getString("dataIso").trim()
                val formaPagamentoRaw = o.optString("formaPagamento", "").trim()
                val formaPagamento = formaPagamentoRaw.ifEmpty {
                    if (tipo == TransactionType.INCOME) "Pix" else ""
                }
                val statusCode = o.getString("status").trim()
                require(statusCode == PaymentStatus.PAID_OR_RECEIVED.code || statusCode == PaymentStatus.PENDING.code) {
                    "Status de transação inválido."
                }
                val faturaYm = o.optString("faturaYm", "").trim()
                val faturaDia = o.optInt("faturaDia", 0)
                val installmentGroupId = o.optString("installmentGroupId", "").trim()
                val txCardId = o.optString("cardId", "").trim()
                val txObs = o.optString("observacao", "").trim().take(240)
                val isCreditTx = isCreditPaymentMethod(formaPagamento)
                val txCreditEntryType = if (isCreditTx) {
                    CreditEntryType.fromCode(o.optString("creditEntryType", CreditEntryType.PURCHASE.code))
                } else {
                    CreditEntryType.PURCHASE
                }
                val rawOriginInvoiceYm = if (isCreditTx) o.optString("originInvoiceYm", "").trim() else ""
                val txOriginInvoiceYm = if (rawOriginInvoiceYm.isNotEmpty()) {
                    runCatching { YearMonth.parse(rawOriginInvoiceYm).toString() }.getOrDefault("")
                } else {
                    ""
                }

                require(id.isNotEmpty() && seenTxIds.add(id)) { "ID de transação inválido ou duplicado." }
                require(nome.isNotEmpty() && categoriaRaw.isNotEmpty()) { "Transação com nome ou categoria vazios." }
                require(valorCents >= 0L) { "Valor negativo em transação." }
                LocalDate.parse(dataIso)
                require(formaPagamento.isNotEmpty()) { "Forma de pagamento vazia em transação." }
                if (faturaYm.isNotEmpty()) {
                    YearMonth.parse(faturaYm)
                }
                require(faturaDia in 0..31) { "Dia de fatura inválido." }

                parsedTxs.add(
                    TransactionItem(
                        id = id,
                        tipo = tipo,
                        nome = nome,
                        valor = MoneyUtil.fromCents(valorCents),
                        categoria = if (tipo == TransactionType.INCOME) categoriaRaw else CategoryCatalog.normalizeCategory(categoriaRaw),
                        dataIso = dataIso,
                        formaPagamento = formaPagamento,
                        status = PaymentStatus.fromCode(statusCode),
                        faturaYm = faturaYm,
                        faturaDia = faturaDia,
                        installmentGroupId = installmentGroupId,
                        cardId = txCardId,
                        observacao = txObs,
                        creditEntryType = txCreditEntryType,
                        originInvoiceYm = txOriginInvoiceYm
                    )
                )
            }

            val seenGoalIds = HashSet<String>(goalsArr.length())
            val parsedGoals = ArrayList<GoalItem>(goalsArr.length())
            for (i in 0 until goalsArr.length()) {
                val o = goalsArr.getJSONObject(i)
                val id = o.getString("id").trim()
                val nome = o.getString("nome").trim()
                val metaCents = o.getLong("metaCents")
                val isDivida = o.optBoolean("isDivida", false)

                require(id.isNotEmpty() && seenGoalIds.add(id)) { "ID de meta inválido ou duplicado." }
                require(nome.isNotEmpty()) { "Nome de meta vazio." }
                require(metaCents >= 0L) { "Valor alvo negativo em meta." }

                parsedGoals.add(
                    GoalItem(
                        id = id,
                        nome = nome,
                        metaValor = MoneyUtil.fromCents(metaCents),
                        isDivida = isDivida
                    )
                )
            }

            val ledgerArr = root.optJSONArray("goalLedger") ?: JSONArray()
            val seenLedgerIds = HashSet<String>(ledgerArr.length())
            val parsedLedger = ArrayList<GoalLedgerItem>(ledgerArr.length())
            for (i in 0 until ledgerArr.length()) {
                val o = ledgerArr.getJSONObject(i)
                val id = o.getString("id").trim()
                val goalId = o.getString("goalId").trim()
                val valorCents = o.getLong("valorCents")
                val dataIso = o.getString("dataIso").trim()
                val observacao = o.optString("observacao", "")

                require(id.isNotEmpty() && seenLedgerIds.add(id)) { "ID de lançamento de meta inválido ou duplicado." }
                require(goalId.isNotEmpty() && seenGoalIds.contains(goalId)) { "Lançamento aponta para meta inexistente." }
                require(valorCents != 0L) { "Movimentação de meta com valor zero." }
                LocalDate.parse(dataIso)

                parsedLedger.add(
                    GoalLedgerItem(
                        id = id,
                        goalId = goalId,
                        valor = MoneyUtil.fromCents(valorCents),
                        dataIso = dataIso,
                        observacao = observacao
                    )
                )
            }

            // Valida invariante DEC-04: nenhuma meta pode ter saldo líquido negativo no backup
            val balanceByGoalCents = HashMap<String, Long>()
            parsedLedger.forEach { entry ->
                balanceByGoalCents[entry.goalId] = (balanceByGoalCents[entry.goalId] ?: 0L) + MoneyUtil.toCents(entry.valor)
            }
            require(balanceByGoalCents.values.all { it >= 0L }) {
                "Backup contém meta com saldo líquido negativo."
            }

            val sal01Cents = sObj.getLong("salarioDia01Cents")
            val sal15Cents = sObj.getLong("salarioDia15Cents")
            val tetoVarCents = sObj.getLong("tetoVariavelCents")
            val colchaoCents = sObj.getLong("colchaoValorCents")
            require(sal01Cents >= 0L && sal15Cents >= 0L && tetoVarCents >= 0L && colchaoCents >= 0L) {
                "Configurações monetárias negativas."
            }

            val isMensalUnico = sObj.optBoolean("mensalUnico", false)
            val effectiveSal15Cents = if (isMensalUnico) 0L else sal15Cents
            val backupIncomeCents = sal01Cents + effectiveSal15Cents

            val rawAllocJson = sObj.optString("budgetAllocationJson", "")
            val parsedAllocation = if (rawAllocJson.isBlank()) {
                CategoryBudgetAllocation()
            } else {
                val decoded = CategoryBudgetAllocation.fromJsonStringOrNull(rawAllocJson)
                    ?: error("budgetAllocationJson inválido no backup.")
                if (decoded.isLegacy) {
                    migrateAllocationFromPercentages(
                        legacyPercentages = decoded.legacyPercentages.orEmpty(),
                        legacyGoalsPercentage = decoded.legacyGoalsPercentage,
                        incomeCents = backupIncomeCents
                    )
                } else {
                    decoded
                }
            }

            val requestedBiometricLock = sObj.optBoolean("biometricLockEnabled", false)
            val safeBiometricLock = requestedBiometricLock && BiometricLockHelper.isDeviceSecure(appContext)

            val parsedSettings = AppSettings(
                salarioDia01 = MoneyUtil.fromCents(sal01Cents),
                salarioDia15 = MoneyUtil.fromCents(effectiveSal15Cents),
                tetoVariavel = MoneyUtil.fromCents(tetoVarCents),
                colchaoValor = MoneyUtil.fromCents(colchaoCents),
                colchaoMeses = sanitizeColchaoMeses(sObj.optString("colchaoMeses", "")),
                ocultarSaldos = sObj.optBoolean("ocultarSaldos", false),
                diaFechamentoCartao = sObj.optInt("diaFechamentoCartao", 8).coerceIn(1, 31),
                diaVencimentoCartao = sObj.optInt("diaVencimentoCartao", 15).coerceIn(1, 31),
                lembretesAtivos = sObj.optBoolean("lembretesAtivos", false),
                lembreteHora = sObj.optInt("lembreteHora", 9).coerceIn(0, 23),
                lembreteMinuto = sObj.optInt("lembreteMinuto", 0).coerceIn(0, 59),
                lembreteDiasAntecedencia = sObj.optInt("lembreteDiasAntecedencia", 1).coerceIn(0, 7),
                budgetAllocation = parsedAllocation,
                biometricLockEnabled = safeBiometricLock,
                themeMode = sanitizeThemeMode(sObj.optString("themeMode", "SISTEMA")),
                onboardingCompleted = sObj.optBoolean("onboardingCompleted", true),
                mensalUnico = isMensalUnico,
                diaPagamentoUnico = sObj.optInt("diaPagamentoUnico", 1).coerceIn(1, 31),
                diaPagamentoQ1 = sObj.optInt("diaPagamentoQ1", 1).coerceIn(1, 31),
                diaPagamentoQ2 = sObj.optInt("diaPagamentoQ2", 15).coerceIn(1, 31),
                handledRolloverMonths = sanitizeColchaoMeses(sObj.optString("handledRolloverMonths", "")),
                lastBackupIso = sanitizeIsoDate(sObj.optString("lastBackupIso", "")),
                backupReminderSnoozedUntilIso = sanitizeIsoDate(sObj.optString("backupReminderSnoozedUntilIso", ""))
            )

            val hasCreditCardsKey = root.has("creditCards")
            val seenCardIds = HashSet<String>()
            val parsedCardsRaw = mutableListOf<CreditCard>()
            val cardsArr = root.optJSONArray("creditCards") ?: JSONArray()
            for (i in 0 until cardsArr.length()) {
                val o = cardsArr.getJSONObject(i)
                val id = o.getString("id").trim()
                val nome = o.getString("nome").trim()
                val diaFech = o.getInt("diaFechamento")
                val diaVenc = o.getInt("diaVencimento")
                val isDef = o.optBoolean("isDefault", false)
                val limiteCents = o.optLong("limiteCents", 0L).coerceAtLeast(0L)
                val bankPresetId = o.optString("bankPresetId", "CUSTOM").trim()
                    .uppercase(java.util.Locale.ROOT).ifEmpty { "CUSTOM" }
                val colorHex = o.optString("colorHex", "").trim().take(16)
                val cardBrand = o.optString("cardBrand", "").trim().take(24)
                val isArchived = o.optBoolean("isArchived", false)
                val customInitials = o.optString("customInitials", "").trim()
                    .uppercase(java.util.Locale.ROOT).take(2)
                val lastDigits = o.optString("lastDigits", "").filter { it.isDigit() }.take(4)
                require(id.isNotEmpty() && !id.contains('|') && seenCardIds.add(id)) { "ID de cartão inválido ou duplicado." }
                require(nome.isNotEmpty()) { "Nome de cartão vazio." }
                require(diaFech in 1..31 && diaVenc in 1..31) { "Dias de fechamento/vencimento inválidos no cartão." }
                parsedCardsRaw.add(
                    CreditCard(
                        id = id,
                        nome = nome,
                        diaFechamento = diaFech,
                        diaVencimento = diaVenc,
                        isDefault = isDef,
                        limite = MoneyUtil.fromCents(limiteCents),
                        bankPresetId = bankPresetId,
                        colorHex = colorHex,
                        cardBrand = cardBrand,
                        isArchived = isArchived,
                        customInitials = customInitials,
                        lastDigits = lastDigits
                    )
                )
            }
            val parsedCreditCards = when {
                parsedCardsRaw.isNotEmpty() -> {
                    val activeCards = parsedCardsRaw.filterNot { it.isArchived }
                    val defaultId = activeCards.firstOrNull { it.isDefault }?.id ?: activeCards.firstOrNull()?.id
                    parsedCardsRaw
                        .map { it.copy(isDefault = defaultId != null && it.id == defaultId) }
                        .sortedWith(
                            compareBy<CreditCard> { it.isArchived }
                                .thenByDescending { it.isDefault }
                                .thenBy { it.nome.lowercase() }
                        )
                }
                hasCreditCardsKey -> emptyList()
                else -> listOf(
                    CreditCard(
                        id = DEFAULT_CREDIT_CARD_ID,
                        nome = "Cartão Principal",
                        diaFechamento = parsedSettings.diaFechamentoCartao,
                        diaVencimento = parsedSettings.diaVencimentoCartao,
                        isDefault = true
                    )
                )
            }

            // Preserva cardId órfão exatamente como veio no backup (nunca reatribui silenciosamente para outro cartão).
            if (parsedCreditCards.isNotEmpty()) {
                val validIds = parsedCreditCards.mapTo(HashSet()) { it.id }
                val orphanTxCount = parsedTxs.count { it.cardId.isNotEmpty() && it.cardId !in validIds }
                val orphanBillCount = parsedBills.count { it.cardId.isNotEmpty() && it.cardId !in validIds }
                if (orphanTxCount > 0 || orphanBillCount > 0) {
                    Log.w("FinanceStore", "Backup contém $orphanTxCount transação(ões) e $orphanBillCount conta(s) fixa(s) com cardId não encontrado; preservados sem reatribuição.")
                }
            }

            val seenPaymentIds = HashSet<String>()
            val parsedInvoicePayments = mutableListOf<CreditInvoicePayment>()
            val paymentsArr = root.optJSONArray("creditInvoicePayments") ?: JSONArray()
            for (i in 0 until paymentsArr.length()) {
                val o = paymentsArr.getJSONObject(i)
                val id = o.getString("id").trim()
                val cardId = o.optString("cardId", "").trim()
                val invoiceYm = o.getString("invoiceYm").trim()
                val paymentDateIso = o.getString("paymentDateIso").trim()
                val amountCents = o.getLong("amountCents")
                val kindCode = o.optString("kind", CreditPaymentKind.FULL.code).trim()
                val paymentMethod = o.optString("paymentMethod", "Pix").trim().ifEmpty { "Pix" }
                val observacao = o.optString("observacao", "").trim().take(240)

                require(id.isNotEmpty() && seenPaymentIds.add(id)) { "ID de pagamento de fatura inválido ou duplicado." }
                YearMonth.parse(invoiceYm)
                LocalDate.parse(paymentDateIso)
                require(amountCents >= 0L) { "Valor negativo em pagamento de fatura." }
                require(CreditPaymentKind.entries.any { it.code.equals(kindCode, ignoreCase = true) }) {
                    "Tipo de pagamento de fatura inválido."
                }

                fun optStringList(key: String): List<String> {
                    val arr = o.optJSONArray(key) ?: return emptyList()
                    return buildList(arr.length()) {
                        for (j in 0 until arr.length()) {
                            val item = arr.optString(j, "").trim()
                            if (item.isNotEmpty()) add(item)
                        }
                    }
                }

                parsedInvoicePayments.add(
                    CreditInvoicePayment(
                        id = id,
                        cardId = cardId,
                        invoiceYm = invoiceYm,
                        paymentDateIso = paymentDateIso,
                        amountCents = amountCents,
                        kind = CreditPaymentKind.fromCode(kindCode),
                        paymentMethod = paymentMethod,
                        settledTransactionIds = optStringList("settledTransactionIds"),
                        settledFixedBillKeys = optStringList("settledFixedBillKeys"),
                        generatedTransactionIds = optStringList("generatedTransactionIds"),
                        observacao = observacao
                    )
                )
            }

            ValidatedBackupPayload(
                fixedBills = parsedBills.sortedWith(compareBy<FixedBill> { it.diaVencimento }.thenBy { it.nome }),
                paidFixedKeys = parsedPaidKeys,
                transactions = parsedTxs.sortedByDescending { it.dataIso },
                goals = parsedGoals.sortedByDescending { it.isDivida },
                goalLedger = parsedLedger.sortedByDescending { it.dataIso },
                settings = parsedSettings,
                fixedIncomes = parsedFixedIncomes.sortedWith(compareBy<FixedIncome> { it.diaRecebimento }.thenBy { it.nome }),
                receivedFixedIncomeKeys = parsedReceivedIncomeKeys,
                creditCards = parsedCreditCards,
                customCategories = parsedCustomCategories.sortedBy { it.nome.lowercase(java.util.Locale.forLanguageTag("pt-BR")) },
                creditInvoicePayments = parsedInvoicePayments.sortedByDescending { it.paymentDateIso }
            )
            } finally {
                CategoryCatalog.setCustomCategories(previousCatalog)
            }
        }.onFailure { err ->
            Log.e("FinanceStore", "Falha ao validar backup JSON: ${err.javaClass.simpleName} (${err.message})")
        }.getOrNull()
    }

    private fun sanitizeSnapshotReason(reason: String): String =
        reason.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .trim('_')
            .take(32)
            .ifEmpty { "auto" }

    private fun saveAutoSafetySnapshotContent(reason: String, backupJson: String) {
        runCatching {
            val dir = autoBackupDir()
            val safeReason = sanitizeSnapshotReason(reason)
            val timestamp = LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS"))
            val outFile = java.io.File(dir, "snapshot_${safeReason}_$timestamp.json")
            val tmpFile = java.io.File(dir, "${outFile.name}.tmp")
            val contentToStore = SnapshotCryptoHelper.encryptRequired(backupJson)
            try {
                tmpFile.writeText(contentToStore, Charsets.UTF_8)
                if (!tmpFile.renameTo(outFile)) {
                    outFile.writeText(contentToStore, Charsets.UTF_8)
                    tmpFile.delete()
                }
            } catch (err: Throwable) {
                tmpFile.delete()
                throw err
            }

            val files = listValidSnapshotFiles(dir)
            files.drop(5).forEach { it.delete() }
            _hasAutoSnapshot.value = listValidSnapshotFiles(dir).isNotEmpty()
        }.onFailure { err ->
            Log.w("FinanceStore", "Falha ao gravar snapshot de segurança: ${err.javaClass.simpleName}")
        }
    }

    private fun executeRestoreOnIoThread(rawJson: String, createSafetySnapshot: Boolean): Boolean {
        val payload = parseAndValidateBackupPayload(rawJson) ?: return false
        mutationSeq.incrementAndGet()

        val previousBackupJson = if (createSafetySnapshot) {
            val currentSnapshot = synchronized(stateLock) { _state.value }
            exportBackupJsonFromState(currentSnapshot)
        } else null
        if (previousBackupJson != null) {
            saveAutoSafetySnapshotContent("pre_restore", previousBackupJson)
        }

        val commitResult = runCatching {
            val db = helper.writableDatabase
            db.beginTransaction()
            try {
                db.delete("goal_ledger", null, null)
                db.delete("goals", null, null)
                db.delete("fixed_income_receipts", null, null)
                db.delete("fixed_incomes", null, null)
                db.delete("fixed_bill_payments", null, null)
                db.delete("fixed_bills", null, null)
                db.delete("transactions", null, null)
                db.delete("credit_invoice_payments", null, null)
                db.delete("credit_cards", null, null)
                db.delete("custom_categories", null, null)
                db.delete("settings", null, null)

                payload.customCategories.forEach { cat ->
                    db.insertOrThrow("custom_categories", null, ContentValues().apply {
                        put("id", cat.id)
                        put("nome", cat.nome)
                        put("layer", cat.layer.code)
                        put("icon_key", cat.iconKey.code)
                    })
                }
                CategoryCatalog.setCustomCategories(payload.customCategories)

                payload.creditCards.forEach { c ->
                    db.insertOrThrow("credit_cards", null, ContentValues().apply {
                        put("id", c.id)
                        put("nome", c.nome)
                        put("dia_fechamento", c.diaFechamento)
                        put("dia_vencimento", c.diaVencimento)
                        put("is_default", if (c.isDefault) 1 else 0)
                        put("limite_cents", MoneyUtil.toCents(c.limite).coerceAtLeast(0L))
                        put("bank_preset_id", c.bankPresetId)
                        put("color_hex", c.colorHex)
                        put("card_brand", c.cardBrand)
                        put("is_archived", if (c.isArchived) 1 else 0)
                        put("custom_initials", c.customInitials)
                        put("last_digits", c.lastDigits)
                    })
                }

                payload.creditInvoicePayments.asReversed().forEach { p ->
                    db.insertOrThrow("credit_invoice_payments", null, creditInvoicePaymentToContentValues(p))
                }

                payload.fixedBills.forEach { b ->
                    db.insertOrThrow("fixed_bills", null, ContentValues().apply {
                        put("id", b.id)
                        put("nome", b.nome)
                        put("categoria", b.categoria)
                        put("valor_cents", MoneyUtil.toCents(b.valor))
                        put("dia_vencimento", b.diaVencimento)
                        put("forma_pagamento", b.formaPagamento)
                        put("inicio_ym", b.inicioYm)
                        put("fim_ym", b.fimYm)
                        put("card_id", b.cardId)
                    })
                }

                payload.paidFixedKeys.forEach { key ->
                    val billId = key.substringAfter('|', missingDelimiterValue = "")
                    db.insertOrThrow("fixed_bill_payments", null, ContentValues().apply {
                        put("payment_key", key)
                        put("bill_id", billId)
                    })
                }

                payload.fixedIncomes.forEach { inc ->
                    db.insertOrThrow("fixed_incomes", null, ContentValues().apply {
                        put("id", inc.id)
                        put("nome", inc.nome)
                        put("categoria", inc.categoria)
                        put("valor_cents", MoneyUtil.toCents(inc.valor))
                        put("dia_recebimento", inc.diaRecebimento)
                        put("forma_recebimento", inc.formaRecebimento)
                        put("inicio_ym", inc.inicioYm)
                        put("fim_ym", inc.fimYm)
                    })
                }

                payload.receivedFixedIncomeKeys.forEach { key ->
                    val incomeId = key.substringAfter('|', missingDelimiterValue = "")
                    db.insertOrThrow("fixed_income_receipts", null, ContentValues().apply {
                        put("receipt_key", key)
                        put("income_id", incomeId)
                    })
                }

                // Insere transações e ledger em ordem reversa para preservar a ordem exata no ORDER BY data_iso DESC, rowid DESC
                payload.transactions.asReversed().forEach { tx ->
                    db.insertOrThrow("transactions", null, transactionToContentValues(tx))
                }

                payload.goals.forEach { g ->
                    db.insertOrThrow("goals", null, ContentValues().apply {
                        put("id", g.id)
                        put("nome", g.nome)
                        put("meta_cents", MoneyUtil.toCents(g.metaValor))
                        put("is_divida", if (g.isDivida) 1 else 0)
                    })
                }

                payload.goalLedger.asReversed().forEach { m ->
                    db.insertOrThrow("goal_ledger", null, ContentValues().apply {
                        put("id", m.id)
                        put("goal_id", m.goalId)
                        put("valor_cents", MoneyUtil.toCents(m.valor))
                        put("data_iso", m.dataIso)
                        put("observacao", m.observacao)
                    })
                }

                db.insertOrThrow("settings", null, settingsToContentValues(payload.settings))

                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }

        if (commitResult.isFailure) {
            Log.e(
                "FinanceStore",
                "Falha ao persistir restauração no SQLite: ${commitResult.exceptionOrNull()?.javaClass?.simpleName}"
            )
            runCatching {
                val reloaded = loadAll()
                synchronized(stateLock) { _state.value = reloaded }
            }
            _persistenceErrors.tryEmit("Falha ao gravar o backup restaurado no banco de dados.")
            notifyWidgets()
            return false
        }

        val reloaded = runCatching { loadAll() }.getOrElse {
            FinanceUiState(
                fixedBills = payload.fixedBills,
                paidFixedKeys = payload.paidFixedKeys,
                transactions = payload.transactions,
                goals = payload.goals,
                goalLedger = payload.goalLedger,
                settings = payload.settings,
                isLoading = false,
                fixedIncomes = payload.fixedIncomes,
                receivedFixedIncomeKeys = payload.receivedFixedIncomeKeys,
                creditCards = payload.creditCards,
                customCategories = payload.customCategories,
                creditInvoicePayments = payload.creditInvoicePayments
            )
        }
        synchronized(stateLock) {
            _state.value = reloaded
        }
        ReminderScheduler.syncAfterFinanceChange(appContext, reloaded, forceReschedule = true)
        notifyWidgets()
        return true
    }

    companion object {
        private const val CURRENT_BACKUP_VERSION = 8
        private const val MAX_BACKUP_JSON_CHARS = 10_000_000
        private val VALID_THEME_MODES = setOf(
            "SISTEMA", "CLARO", "ESCURO", "FISHMANS", "LARKS_TONGUES", "BEATRICE"
        )

        @Volatile
        private var INSTANCE: FinanceStore? = null

        fun getInstance(context: Context): FinanceStore =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: FinanceStore(context).also { INSTANCE = it }
            }

        @VisibleForTesting
        internal fun resetForTests() {
            synchronized(this) {
                INSTANCE?.closeForTests()
                INSTANCE = null
                CategoryCatalog.setCustomCategories(emptyList())
            }
        }
    }
}
