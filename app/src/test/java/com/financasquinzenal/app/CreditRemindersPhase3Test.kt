package com.financasquinzenal.app

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.CreditEntryType
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.notifications.ReminderScheduler
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CreditRemindersPhase3Test {

    private lateinit var context: Context
    private lateinit var store: FinanceStore
    private lateinit var notificationManager: NotificationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancelAll()
        context.getSharedPreferences(ReminderScheduler.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        FinanceStore.resetForTests()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
        store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }
    }

    @After
    fun tearDown() {
        notificationManager.cancelAll()
        FinanceStore.resetForTests()
    }

    private fun pendingCreditTx(
        id: String,
        cardId: String,
        valor: String,
        faturaYm: String = "2026-12",
        dia: Int = 15,
        status: PaymentStatus = PaymentStatus.PENDING
    ) = TransactionItem(
        id = id,
        tipo = TransactionType.EXPENSE,
        nome = "Compra $id",
        valor = BigDecimal(valor),
        categoria = "Alimentação",
        dataIso = "2026-12-01",
        formaPagamento = "Crédito",
        status = status,
        faturaYm = faturaYm,
        faturaDia = dia,
        cardId = cardId,
        creditEntryType = CreditEntryType.PURCHASE
    )

    @Test
    fun `lembrete usa vencimento individual de cada cartao e ignora cartao pago ou fora da janela`() {
        val nubank = CreditCard(id = "c-nu", nome = "Nubank", diaFechamento = 8, diaVencimento = 15, isDefault = true)
        val inter = CreditCard(id = "c-in", nome = "Inter", diaFechamento = 18, diaVencimento = 25, isDefault = false)
        val c6 = CreditCard(id = "c-c6", nome = "C6", diaFechamento = 8, diaVencimento = 15, isDefault = false)

        store.upsertCreditCard(nubank)
        store.upsertCreditCard(inter)
        store.upsertCreditCard(c6)
        store.upsertTransactionsBatch(
            listOf(
                pendingCreditTx("t-nu", nubank.id, "200.00", dia = 15),
                pendingCreditTx("t-in", inter.id, "300.00", dia = 25),
                pendingCreditTx("t-c6", c6.id, "150.00", dia = 15, status = PaymentStatus.PAID_OR_RECEIVED)
            )
        )
        runBlocking { store.awaitIdle() }

        val due = ReminderScheduler.resolveDueCardInvoicesForReminder(
            state = store.state.value,
            hoje = LocalDate.of(2026, 12, 14),
            antecedencia = 2
        )
        assertEquals(1, due.size)
        assertEquals(nubank.id, due.first().cardId)
        assertEquals(BigDecimal("200.00"), due.first().total)
        assertEquals(1L, due.first().diffDays)
    }

    @Test
    fun `pagar unica fatura pendente cancela notificacao ativa e limpa last_notified_date`() {
        val hoje = LocalDate.now()
        val ym = YearMonth.from(hoje)
        val dia = hoje.dayOfMonth
        val fech = if (dia > 5) dia - 5 else 1
        val nubank = CreditCard(id = "c-nu", nome = "Nubank", diaFechamento = fech, diaVencimento = dia, isDefault = true)
        store.updateSettings(AppSettings(lembretesAtivos = true, lembreteDiasAntecedencia = 2, ocultarSaldos = false))
        store.upsertCreditCard(nubank)
        store.upsertTransaction(pendingCreditTx("t-nu", nubank.id, "200.00", faturaYm = ym.toString(), dia = dia))
        runBlocking { store.awaitIdle() }
        ReminderScheduler.awaitScheduleIdleForTests()

        val prefs = context.getSharedPreferences(ReminderScheduler.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(ReminderScheduler.KEY_LAST_NOTIFIED_DATE, hoje.toString()).commit()

        val posted = ReminderScheduler.refreshOrCancelActiveReminderInternal(context, store.state.value, hoje)
        assertTrue(posted)
        assertEquals(1, Shadows.shadowOf(notificationManager).allNotifications.size)

        store.payCreditInvoiceFull(ym, nubank.id, paymentDate = hoje, today = hoje)
        runBlocking { store.awaitIdle() }
        ReminderScheduler.awaitScheduleIdleForTests()

        val afterPay = ReminderScheduler.refreshOrCancelActiveReminderInternal(context, store.state.value, hoje)
        assertFalse(afterPay)
        assertEquals(0, Shadows.shadowOf(notificationManager).allNotifications.size)
        assertNull(prefs.getString(ReminderScheduler.KEY_LAST_NOTIFIED_DATE, null))
    }

    @Test
    fun `pagar um de dois cartoes atualiza notificacao ativa removendo o cartao pago`() {
        val hoje = LocalDate.now()
        val ym = YearMonth.from(hoje)
        val dia = hoje.dayOfMonth
        val fech = if (dia > 5) dia - 5 else 1
        val nubank = CreditCard(id = "c-nu", nome = "Nubank", diaFechamento = fech, diaVencimento = dia, isDefault = true)
        val inter = CreditCard(id = "c-in", nome = "Inter", diaFechamento = fech, diaVencimento = dia, isDefault = false)
        store.updateSettings(AppSettings(lembretesAtivos = true, lembreteDiasAntecedencia = 2, ocultarSaldos = false))
        store.upsertCreditCard(nubank)
        store.upsertCreditCard(inter)
        store.upsertTransactionsBatch(
            listOf(
                pendingCreditTx("t-nu", nubank.id, "200.00", faturaYm = ym.toString(), dia = dia),
                pendingCreditTx("t-in", inter.id, "120.00", faturaYm = ym.toString(), dia = dia)
            )
        )
        runBlocking { store.awaitIdle() }
        ReminderScheduler.awaitScheduleIdleForTests()

        val prefs = context.getSharedPreferences(ReminderScheduler.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(ReminderScheduler.KEY_LAST_NOTIFIED_DATE, hoje.toString()).commit()
        assertTrue(ReminderScheduler.refreshOrCancelActiveReminderInternal(context, store.state.value, hoje))

        store.payCreditInvoiceFull(ym, nubank.id, paymentDate = hoje, today = hoje)
        runBlocking { store.awaitIdle() }
        ReminderScheduler.awaitScheduleIdleForTests()

        assertTrue(ReminderScheduler.refreshOrCancelActiveReminderInternal(context, store.state.value, hoje))
        val notif = Shadows.shadowOf(notificationManager).getNotification(ReminderScheduler.NOTIF_ID)
        assertNotNull(notif)
        val body = notif!!.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertFalse(body.contains("Nubank"))
        assertTrue(body.contains("Inter"))
    }

    @Test
    fun `notificacao ativa respeita ocultarSaldos e biometricLockEnabled ao atualizar`() {
        val hoje = LocalDate.now()
        val ym = YearMonth.from(hoje)
        val dia = hoje.dayOfMonth
        val fech = if (dia > 5) dia - 5 else 1
        val nubank = CreditCard(id = "c-nu", nome = "Nubank", diaFechamento = fech, diaVencimento = dia, isDefault = true)
        store.updateSettings(AppSettings(lembretesAtivos = true, lembreteDiasAntecedencia = 2, ocultarSaldos = false, biometricLockEnabled = false))
        store.upsertCreditCard(nubank)
        store.upsertTransaction(pendingCreditTx("t-nu", nubank.id, "200.00", faturaYm = ym.toString(), dia = dia))
        runBlocking { store.awaitIdle() }
        ReminderScheduler.awaitScheduleIdleForTests()

        val prefs = context.getSharedPreferences(ReminderScheduler.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(ReminderScheduler.KEY_LAST_NOTIFIED_DATE, hoje.toString()).commit()

        // 1. ocultarSaldos = true
        store.updateSettings(store.state.value.settings.copy(ocultarSaldos = true))
        runBlocking { store.awaitIdle() }
        ReminderScheduler.awaitScheduleIdleForTests()
        assertTrue(ReminderScheduler.refreshOrCancelActiveReminderInternal(context, store.state.value, hoje))
        val n1 = Shadows.shadowOf(notificationManager).getNotification(ReminderScheduler.NOTIF_ID)!!
        val body1 = n1.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertFalse(body1.contains("Nubank"))
        assertFalse(body1.contains("R$"))
        assertEquals(Notification.VISIBILITY_PRIVATE, n1.visibility)
        assertNotNull(n1.publicVersion)

        // 2. ocultarSaldos = false, biometricLockEnabled = true
        store.updateSettings(store.state.value.settings.copy(ocultarSaldos = false, biometricLockEnabled = true))
        runBlocking { store.awaitIdle() }
        ReminderScheduler.awaitScheduleIdleForTests()
        assertTrue(ReminderScheduler.refreshOrCancelActiveReminderInternal(context, store.state.value, hoje))
        val n2 = Shadows.shadowOf(notificationManager).getNotification(ReminderScheduler.NOTIF_ID)!!
        val body2 = n2.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        assertFalse(body2.contains("Nubank"))
        assertFalse(body2.contains("R$"))
        assertEquals(Notification.VISIBILITY_PRIVATE, n2.visibility)
    }

    @Test
    fun `assinatura de agendamento muda ao editar vencimento arquivar restaurar e restaurar backup`() {
        val prefs = context.getSharedPreferences(ReminderScheduler.PREFS_NAME, Context.MODE_PRIVATE)
        val settings = AppSettings(lembretesAtivos = true, lembreteHora = 9, lembreteMinuto = 0, lembreteDiasAntecedencia = 2)
        store.updateSettings(settings)

        val card = CreditCard(id = "c-sig", nome = "Inter", diaFechamento = 5, diaVencimento = 12, isDefault = true)
        store.upsertCreditCard(card)
        runBlocking { store.awaitIdle() }

        val sig1 = ReminderScheduler.buildCardScheduleSignature(store.state.value)
        ReminderScheduler.scheduleDailyInternal(context, store.state.value.settings, forceReschedule = true, cardsSignature = sig1)
        val saved1 = prefs.getString(ReminderScheduler.KEY_LAST_SCHEDULE_SIGNATURE, null)
        assertNotNull(saved1)
        assertTrue(saved1!!.contains("c-sig:12"))

        // Editar dia de vencimento altera assinatura
        store.upsertCreditCard(card.copy(diaVencimento = 20))
        runBlocking { store.awaitIdle() }
        val sig2 = ReminderScheduler.buildCardScheduleSignature(store.state.value)
        assertNotEquals(sig1, sig2)
        assertTrue(sig2.contains("c-sig:20"))

        val backupJson = store.exportBackupJson()

        // Arquivar altera assinatura
        assertTrue(store.archiveCreditCard(card.id, LocalDate.of(2026, 12, 14)).canArchive)
        runBlocking { store.awaitIdle() }
        val sigArchived = ReminderScheduler.buildCardScheduleSignature(store.state.value)
        assertTrue(sigArchived.startsWith("none:"))

        // Desarquivar restaura assinatura
        assertTrue(store.unarchiveCreditCard(card.id))
        runBlocking { store.awaitIdle() }
        assertEquals(sig2, ReminderScheduler.buildCardScheduleSignature(store.state.value))

        // Restaurar backup com vencimento atualizado + reagendamento após boot
        assertTrue(runBlocking { store.restoreBackupJsonSuspending(backupJson) })
        val sigRestored = ReminderScheduler.buildCardScheduleSignature(store.state.value)
        assertEquals(sig2, sigRestored)
        ReminderScheduler.scheduleDailyInternal(context, store.state.value.settings, forceReschedule = true, cardsSignature = sigRestored)
        val savedAfterBoot = prefs.getString(ReminderScheduler.KEY_LAST_SCHEDULE_SIGNATURE, null)
        assertNotNull(savedAfterBoot)
        assertTrue(savedAfterBoot!!.contains("c-sig:20"))
    }
}
