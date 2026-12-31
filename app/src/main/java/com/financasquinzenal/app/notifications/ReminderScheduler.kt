package com.financasquinzenal.app.notifications

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.financasquinzenal.app.MainActivity
import com.financasquinzenal.app.R
import com.financasquinzenal.app.ReminderReceiver
import com.financasquinzenal.app.ReminderWorker
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.InvoiceStatus
import com.financasquinzenal.app.domain.rules.UNASSIGNED_CARD_FILTER_ID
import com.financasquinzenal.app.domain.rules.activeCreditCardsOf
import com.financasquinzenal.app.domain.rules.advancedFixedBillIdsForMonth
import com.financasquinzenal.app.domain.rules.calculateInvoiceSummary
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.domain.rules.isCreditPaymentMethod
import com.financasquinzenal.app.domain.rules.isFixedBillActiveInMonth
import com.financasquinzenal.app.domain.rules.isUnassignedCreditCard
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

object ReminderScheduler {
    private const val CHANNEL_ID = "financas_vencimentos"
    private const val CHANNEL_NAME = "Lembretes de Vencimento"
    private const val ALARM_REQUEST_CODE = 4401
    internal const val NOTIF_ID = 4402
    private const val WORK_UNIQUE_NAME = "financas_daily_reminder_work"
    internal const val PREFS_NAME = "financas_reminder_prefs"
    internal const val KEY_LAST_NOTIFIED_DATE = "last_notified_date"
    internal const val KEY_LAST_SCHEDULE_SIGNATURE = "last_schedule_signature"

    private val notificationLock = Any()
    private val scheduleExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "norte-reminder-scheduler").apply { isDaemon = true }
    }

    internal data class ReminderNotificationContent(
        val title: String,
        val body: String,
        val publicTitle: String,
        val publicBody: String
    )

    internal data class DueCardInvoiceReminderInfo(
        val cardId: String,
        val cardName: String,
        val total: BigDecimal,
        val diffDays: Long
    )

    internal fun resolveDueCardInvoicesForReminder(
        state: FinanceUiState,
        hoje: LocalDate,
        antecedencia: Int
    ): List<DueCardInvoiceReminderInfo> {
        val ymAtual = YearMonth.from(hoje)
        val safeAntecedencia = antecedencia.coerceIn(0, 7)
        val targetMonths = buildList {
            val ymPassado = YearMonth.from(hoje.minusDays(3))
            if (ymPassado != ymAtual) {
                add(ymPassado)
            }
            add(ymAtual)
            val ymLimite = YearMonth.from(hoje.plusDays(safeAntecedencia.toLong()))
            if (ymLimite != ymAtual) {
                add(ymLimite)
            }
        }
        val txsByMonth = state.transactions.groupBy { it.effectiveYearMonth() }
        val scopes = buildList {
            state.creditCards.forEach { card ->
                add(Triple(card.id, card.id, card.nome))
            }
            val hasUnassigned = state.transactions.any {
                it.tipo == TransactionType.EXPENSE &&
                    it.isCredit() &&
                    isUnassignedCreditCard(it.cardId, state)
            } || state.fixedBills.any {
                isCreditPaymentMethod(it.formaPagamento) &&
                    isUnassignedCreditCard(it.cardId, state)
            }
            if (hasUnassigned) {
                val fallback = resolveCreditCardFor("", state)
                val idForInfo = if (state.creditCards.isEmpty()) fallback.id else UNASSIGNED_CARD_FILTER_ID
                val nameForInfo = if (state.creditCards.isEmpty()) fallback.nome else "Sem cartão"
                add(Triple(UNASSIGNED_CARD_FILTER_ID, idForInfo, nameForInfo))
            }
        }
        return targetMonths.flatMap { ymTarget ->
            scopes.mapNotNull { (scopeCardId, infoCardId, infoCardName) ->
                val summary = calculateInvoiceSummary(
                    invoiceYm = ymTarget,
                    state = state,
                    selectedCardId = scopeCardId,
                    today = hoje,
                    transactionsByMonth = txsByMonth
                )
                if (
                    summary.pendingTotalCents <= 0L ||
                    summary.status == InvoiceStatus.EMPTY ||
                    summary.status == InvoiceStatus.PAID
                ) {
                    return@mapNotNull null
                }
                val dataVencFat = summary.dueDate ?: return@mapNotNull null
                val cutoffDate = summary.effectiveOverdueDate ?: dataVencFat
                val diffFat = when {
                    !hoje.isAfter(dataVencFat) -> java.time.temporal.ChronoUnit.DAYS.between(hoje, dataVencFat)
                    !hoje.isAfter(cutoffDate) -> 0L
                    else -> java.time.temporal.ChronoUnit.DAYS.between(hoje, cutoffDate)
                }
                if (diffFat in -3L..safeAntecedencia.toLong()) {
                    DueCardInvoiceReminderInfo(
                        cardId = infoCardId,
                        cardName = infoCardName,
                        total = MoneyUtil.fromCents(summary.pendingTotalCents),
                        diffDays = diffFat
                    )
                } else {
                    null
                }
            }
        }
    }

    internal fun buildReminderNotificationContent(
        contasProximas: List<FixedBill>,
        faturaVencendo: Boolean,
        totalFatura: BigDecimal,
        avisarSobraFimMes: Boolean,
        saldoLivreAtual: BigDecimal,
        antecedencia: Int,
        settings: AppSettings,
        dueBillDiffById: Map<String, Long> = emptyMap(),
        dueCardInvoices: List<DueCardInvoiceReminderInfo> = emptyList()
    ): ReminderNotificationContent {
        val publicTitle = "Norte Financeiro"
        val publicBody = "Você tem lembretes financeiros pendentes. Desbloqueie para ver."

        if (contasProximas.isEmpty() && !faturaVencendo && !avisarSobraFimMes) {
            return ReminderNotificationContent(
                title = "Norte Financeiro · Lembretes ativos",
                body = "Nenhuma conta fixa ou fatura pendente vence nos próximos ${antecedencia} dia(s).",
                publicTitle = publicTitle,
                publicBody = publicBody
            )
        }

        val hideSensitiveDetails = settings.ocultarSaldos || settings.biometricLockEnabled
        if (hideSensitiveDetails) {
            val partes = mutableListOf<String>()
            if (contasProximas.isNotEmpty()) {
                val qtd = contasProximas.size
                partes.add(
                    if (qtd == 1) "1 conta fixa próxima do vencimento"
                    else "$qtd contas fixas próximas do vencimento"
                )
            }
            if (faturaVencendo) {
                partes.add("Fatura do cartão próxima do vencimento")
            }
            if (avisarSobraFimMes) {
                partes.add("Sobra livre disponível para metas")
            }
            val titulo = if (contasProximas.isNotEmpty() || faturaVencendo) {
                "Vencimentos próximos"
            } else {
                "Fechamento do mês · Sobra para metas"
            }
            return ReminderNotificationContent(
                title = titulo,
                body = partes.joinToString(" · "),
                publicTitle = publicTitle,
                publicBody = publicBody
            )
        }

        val totalFixas = contasProximas.fold(MoneyUtil.ZERO) { acc, b -> acc + b.valor }
        val totalFaturaEfetivo = if (faturaVencendo) totalFatura else MoneyUtil.ZERO
        val totalGeral = totalFixas + totalFaturaEfetivo
        val partes = mutableListOf<String>()
        contasProximas.forEach { bill ->
            val diff = dueBillDiffById[bill.id]
            val sufixo = when {
                diff == 0L -> "vence hoje"
                diff != null && diff < 0L -> "vencida há ${-diff}d"
                else -> "dia ${bill.diaVencimento}"
            }
            partes.add("${bill.nome} ($sufixo)")
        }
        if (faturaVencendo) {
            if (dueCardInvoices.isNotEmpty()) {
                dueCardInvoices.forEach { inv ->
                    val statusTag = when {
                        inv.diffDays == 0L -> " · hoje"
                        inv.diffDays < 0L -> " · vencida há ${-inv.diffDays}d"
                        else -> ""
                    }
                    partes.add("Fatura ${inv.cardName} (${MoneyUtil.formatBrl(inv.total)})$statusTag")
                }
            } else {
                partes.add("Fatura do cartão (${MoneyUtil.formatBrl(totalFaturaEfetivo)})")
            }
        }
        if (avisarSobraFimMes) {
            partes.add("Sobra livre de ${MoneyUtil.formatBrl(saldoLivreAtual)} disponível para metas")
        }
        val titulo = if (totalGeral > MoneyUtil.ZERO) {
            "Vencimentos próximos · ${MoneyUtil.formatBrl(totalGeral)}"
        } else {
            "Fechamento do mês · Sobra para metas"
        }
        return ReminderNotificationContent(
            title = titulo,
            body = partes.joinToString(" · "),
            publicTitle = publicTitle,
            publicBody = publicBody
        )
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            manager.areNotificationsEnabled()
        } else {
            true
        }
    }

    internal fun buildCardScheduleSignature(state: FinanceUiState): String {
        val activeCards = activeCreditCardsOf(state).sortedBy { it.id }
        return if (activeCards.isEmpty()) {
            "none:${state.settings.diaVencimentoCartao.coerceIn(1, 31)}"
        } else {
            activeCards.joinToString(",") { "${it.id}:${it.diaVencimento.coerceIn(1, 31)}" }
        }
    }

    private fun collectDueNonCreditFixedBills(
        state: FinanceUiState,
        hoje: LocalDate,
        antecedencia: Int
    ): Pair<List<FixedBill>, Map<String, Long>> {
        val ymAtual = YearMonth.from(hoje)
        val targetMonths = buildList {
            add(ymAtual)
            val ymLimite = YearMonth.from(hoje.plusDays(antecedencia.toLong()))
            if (ymLimite != ymAtual) {
                add(ymLimite)
            }
        }
        val seenBillIds = LinkedHashSet<String>()
        val dueBillDiffById = mutableMapOf<String, Long>()
        val contasProximas = buildList {
            for (ymTarget in targetMonths) {
                val ymTargetStr = ymTarget.toString()
                val advancedIds = advancedFixedBillIdsForMonth(ymTarget, state.transactions)
                state.fixedBills
                    .filter { it.id !in advancedIds }
                    .filter { isFixedBillActiveInMonth(it, ymTarget, state.paidFixedKeys, ymAtual, hasActivity = true) }
                    .filterNot { isCreditPaymentMethod(it.formaPagamento) }
                    .filter { !state.paidFixedKeys.contains("$ymTargetStr|${it.id}") }
                    .forEach { bill ->
                        val diaValido = bill.diaVencimento.coerceIn(1, ymTarget.lengthOfMonth())
                        val dataVenc = ymTarget.atDay(diaValido)
                        val diff = java.time.temporal.ChronoUnit.DAYS.between(hoje, dataVenc)
                        if (diff in -3L..antecedencia.toLong() && seenBillIds.add(bill.id)) {
                            dueBillDiffById[bill.id] = diff
                            add(bill)
                        }
                    }
            }
        }
        return contasProximas to dueBillDiffById
    }

    private fun evaluateEndOfMonthSurplus(
        state: FinanceUiState,
        hoje: LocalDate
    ): Pair<Boolean, BigDecimal> {
        val ymAtual = YearMonth.from(hoje)
        val diasParaFimMes = ymAtual.lengthOfMonth() - hoje.dayOfMonth
        val summaryAtual = calcularResumoMensal(
            mesAtual = ymAtual,
            state = state,
            hojeYm = ymAtual
        )
        val saldoLivreAtual = summaryAtual.livreDiarias
        val metasIncompletas = state.goals.any { g ->
            val guardado = state.goalLedger
                .filter { it.goalId == g.id }
                .fold(MoneyUtil.ZERO) { acc, m -> acc + m.valor }
                .max(MoneyUtil.ZERO)
            g.metaValor > MoneyUtil.ZERO && guardado < g.metaValor
        }
        val avisarSobraFimMes = diasParaFimMes in 0..2 &&
            saldoLivreAtual > MoneyUtil.bd(20.0) &&
            metasIncompletas
        return avisarSobraFimMes to saldoLivreAtual
    }

    private fun ensureNotificationChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Avisos diários de contas fixas e faturas próximas do vencimento"
                lockscreenVisibility = Notification.VISIBILITY_PRIVATE
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun postReminderNotification(
        appCtx: Context,
        manager: NotificationManager,
        content: ReminderNotificationContent
    ): Boolean {
        ensureNotificationChannel(manager)
        val openAppIntent = Intent(appCtx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            appCtx,
            4403,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun createBuilder(): Notification.Builder =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(appCtx, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(appCtx)
            }

        val publicNotification = createBuilder()
            .setSmallIcon(R.drawable.ic_notification_norte)
            .setContentTitle(content.publicTitle)
            .setContentText(content.publicBody)
            .setAutoCancel(true)
            .build()

        val notification = createBuilder()
            .setSmallIcon(R.drawable.ic_notification_norte)
            .setContentTitle(content.title)
            .setContentText(content.body)
            .setStyle(Notification.BigTextStyle().bigText(content.body))
            .setContentIntent(contentPendingIntent)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(publicNotification)
            .setAutoCancel(true)
            .build()

        return runCatching {
            manager.notify(NOTIF_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun syncAfterFinanceChange(
        context: Context,
        state: FinanceUiState,
        forceReschedule: Boolean = true
    ) {
        val appCtx = context.applicationContext
        val cardsSignature = buildCardScheduleSignature(state)
        scheduleExecutor.execute {
            scheduleDailyInternal(appCtx, state.settings, forceReschedule, cardsSignature)
            refreshOrCancelActiveReminderInternal(appCtx, state)
        }
    }

    internal fun awaitScheduleIdleForTests() {
        val latch = java.util.concurrent.CountDownLatch(1)
        scheduleExecutor.execute { latch.countDown() }
        latch.await(5, TimeUnit.SECONDS)
    }

    internal fun refreshOrCancelActiveReminderInternal(
        appCtx: Context,
        state: FinanceUiState,
        hoje: LocalDate = LocalDate.now()
    ): Boolean = synchronized(notificationLock) {
        val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return@synchronized false
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        if (!state.settings.lembretesAtivos) {
            manager.cancel(NOTIF_ID)
            prefs.edit().remove(KEY_LAST_NOTIFIED_DATE).apply()
            return@synchronized false
        }

        val antecedencia = state.settings.lembreteDiasAntecedencia.coerceIn(0, 7)
        val (contasProximas, dueBillDiffById) = collectDueNonCreditFixedBills(state, hoje, antecedencia)
        val dueCardInvoices = resolveDueCardInvoicesForReminder(state, hoje, antecedencia)
        val faturaVencendo = dueCardInvoices.isNotEmpty()
        val (avisarSobraFimMes, saldoLivreAtual) = evaluateEndOfMonthSurplus(state, hoje)

        if (contasProximas.isEmpty() && !faturaVencendo && !avisarSobraFimMes) {
            manager.cancel(NOTIF_ID)
            prefs.edit().remove(KEY_LAST_NOTIFIED_DATE).apply()
            return@synchronized false
        }

        if (prefs.getString(KEY_LAST_NOTIFIED_DATE, null) == hoje.toString() && hasNotificationPermission(appCtx)) {
            val totalFatura = dueCardInvoices.fold(MoneyUtil.ZERO) { acc, inv -> acc + inv.total }
            val content = buildReminderNotificationContent(
                contasProximas = contasProximas,
                faturaVencendo = faturaVencendo,
                totalFatura = totalFatura,
                avisarSobraFimMes = avisarSobraFimMes,
                saldoLivreAtual = saldoLivreAtual,
                antecedencia = antecedencia,
                settings = state.settings,
                dueBillDiffById = dueBillDiffById,
                dueCardInvoices = dueCardInvoices
            )
            return@synchronized postReminderNotification(appCtx, manager, content)
        }
        false
    }

    fun scheduleDaily(
        context: Context,
        settings: AppSettings,
        forceReschedule: Boolean = false
    ) {
        val appCtx = context.applicationContext
        scheduleExecutor.execute {
            scheduleDailyInternal(appCtx, settings, forceReschedule)
        }
    }

    internal fun scheduleDailyInternal(
        appCtx: Context,
        settings: AppSettings,
        forceReschedule: Boolean,
        cardsSignature: String = ""
    ) {
        val alarmManager = appCtx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        val intent = Intent(appCtx, ReminderReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            appCtx,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        if (!settings.lembretesAtivos) {
            alarmManager?.cancel(pendingIntent)
            runCatching {
                WorkManager.getInstance(appCtx).cancelUniqueWork(WORK_UNIQUE_NAME)
            }
            val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            manager?.cancel(NOTIF_ID)
            prefs.edit().remove(KEY_LAST_SCHEDULE_SIGNATURE).remove(KEY_LAST_NOTIFIED_DATE).apply()
            return
        }

        val hora = settings.lembreteHora.coerceIn(0, 23)
        val minuto = settings.lembreteMinuto.coerceIn(0, 59)
        val antecedencia = settings.lembreteDiasAntecedencia.coerceIn(0, 7)
        val zone = ZoneId.systemDefault()
        val signature = "${zone.id}|$hora:$minuto|$antecedencia|$cardsSignature"
        val previousSignature = prefs.getString(KEY_LAST_SCHEDULE_SIGNATURE, null)
        val signatureChanged = signature != previousSignature

        val agora = LocalDateTime.now(zone)
        var alvo = LocalDateTime.of(agora.toLocalDate(), LocalTime.of(hora, minuto))
        if (!alvo.isAfter(agora)) {
            alvo = alvo.plusDays(1)
        }
        val triggerMillis = alvo.atZone(zone).toInstant().toEpochMilli()
        val initialDelayMillis = Duration.between(agora, alvo).toMillis().coerceAtLeast(1_000L)

        if (forceReschedule || signatureChanged) {
            alarmManager?.setInexactRepeating(
                AlarmManager.RTC_WAKEUP,
                triggerMillis,
                AlarmManager.INTERVAL_DAY,
                pendingIntent
            )
            prefs.edit().putString(KEY_LAST_SCHEDULE_SIGNATURE, signature).apply()
        }

        runCatching {
            val workRequest = PeriodicWorkRequestBuilder<ReminderWorker>(24, TimeUnit.HOURS)
                .setInitialDelay(initialDelayMillis, TimeUnit.MILLISECONDS)
                .build()
            val policy = if (forceReschedule || signatureChanged) {
                ExistingPeriodicWorkPolicy.UPDATE
            } else {
                ExistingPeriodicWorkPolicy.KEEP
            }
            WorkManager.getInstance(appCtx).enqueueUniquePeriodicWork(
                WORK_UNIQUE_NAME,
                policy,
                workRequest
            )
        }
    }

    fun sendNotificationIfNeeded(
        context: Context,
        isTest: Boolean,
        maxLoadWaitMs: Long = 3_500L
    ): Boolean {
        val appCtx = context.applicationContext
        if (!hasNotificationPermission(appCtx)) return false

        val store = FinanceStore.getInstance(appCtx)
        if (store.state.value.isLoading) {
            val loadedInTime = runBlocking {
                withTimeoutOrNull(maxLoadWaitMs) {
                    store.state.first { !it.isLoading }
                }
            } != null
            if (!loadedInTime && !isTest) return false
        }

        return synchronized(notificationLock) {
            sendNotificationLocked(appCtx, store, isTest)
        }
    }

    private fun sendNotificationLocked(
        appCtx: Context,
        store: FinanceStore,
        isTest: Boolean
    ): Boolean {
        val manager = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return false
        ensureNotificationChannel(manager)

        val state = store.state.value
        val settings = state.settings
        if (!isTest && !settings.lembretesAtivos) return false

        val hoje = LocalDate.now()
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!isTest && prefs.getString(KEY_LAST_NOTIFIED_DATE, null) == hoje.toString()) {
            return false
        }

        val antecedencia = settings.lembreteDiasAntecedencia.coerceIn(0, 7)
        val (contasProximas, dueBillDiffById) = collectDueNonCreditFixedBills(state, hoje, antecedencia)
        val dueCardInvoices = resolveDueCardInvoicesForReminder(
            state = state,
            hoje = hoje,
            antecedencia = antecedencia
        )
        val faturaVencendo = dueCardInvoices.isNotEmpty()
        val (avisarSobraFimMes, saldoLivreAtual) = evaluateEndOfMonthSurplus(state, hoje)

        if (contasProximas.isEmpty() && !faturaVencendo && !avisarSobraFimMes && !isTest) return false

        val totalFatura = if (faturaVencendo) {
            dueCardInvoices.fold(MoneyUtil.ZERO) { acc, inv -> acc + inv.total }
        } else {
            MoneyUtil.ZERO
        }
        val content = buildReminderNotificationContent(
            contasProximas = contasProximas,
            faturaVencendo = faturaVencendo,
            totalFatura = totalFatura,
            avisarSobraFimMes = avisarSobraFimMes,
            saldoLivreAtual = saldoLivreAtual,
            antecedencia = antecedencia,
            settings = settings,
            dueBillDiffById = dueBillDiffById,
            dueCardInvoices = dueCardInvoices
        )

        val posted = postReminderNotification(appCtx, manager, content)
        if (posted && !isTest) {
            prefs.edit().putString(KEY_LAST_NOTIFIED_DATE, hoje.toString()).commit()
        }
        return posted
    }
}