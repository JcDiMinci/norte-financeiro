package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.evaluateBackupReminderStatus
import com.financasquinzenal.app.domain.rules.formatBackupBannerTitle
import com.financasquinzenal.app.domain.rules.formatBackupStatusSubtitle
import java.math.BigDecimal
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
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
class BackupReminderTest {

    private lateinit var context: Context
    private lateinit var store: FinanceStore

    private fun resetStoreSingleton() {
        FinanceStore.resetForTests()
    }

    private fun waitUntilLoaded(target: FinanceStore) {
        runBlocking { target.awaitLoaded(timeoutMs = 30_000L) }
    }

    private fun sampleTx(dateIso: String) = TransactionItem(
        id = "tx-$dateIso",
        tipo = TransactionType.EXPENSE,
        nome = "Mercado",
        valor = BigDecimal("100.00"),
        categoria = "Alimentação",
        dataIso = dateIso,
        formaPagamento = "Pix",
        status = PaymentStatus.PAID_OR_RECEIVED
    )

    private fun sampleBill() = FixedBill(
        id = "fb-1",
        nome = "Aluguel",
        categoria = "Moradia",
        valor = BigDecimal("1200.00"),
        diaVencimento = 10,
        formaPagamento = "Pix"
    )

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
    fun `estado vazio nao exibe lembrete de backup`() {
        val hoje = LocalDate.of(2026, 12, 27)
        val status = evaluateBackupReminderStatus(FinanceUiState(), hoje)

        assertFalse(status.hasUserData)
        assertFalse(status.shouldShowBanner)
        assertNull(status.lastBackupDate)
        assertNull(status.daysSinceLastBackup)
    }

    @Test
    fun `nunca fez backup so exibe lembrete quando atividade mais antiga tem 7 dias ou mais`() {
        val hoje = LocalDate.of(2026, 12, 27)

        val recentState = FinanceUiState(transactions = listOf(sampleTx(hoje.minusDays(6).toString())))
        val recentStatus = evaluateBackupReminderStatus(recentState, hoje)
        assertTrue(recentStatus.hasUserData)
        assertFalse(recentStatus.shouldShowBanner)
        assertNull(recentStatus.lastBackupDate)

        val oldState = FinanceUiState(transactions = listOf(sampleTx(hoje.minusDays(7).toString())))
        val oldStatus = evaluateBackupReminderStatus(oldState, hoje)
        assertTrue(oldStatus.shouldShowBanner)
        assertNull(oldStatus.lastBackupDate)
    }

    @Test
    fun `ultimo backup ha 6 dias nao exibe e ha 7 dias exibe`() {
        val hoje = LocalDate.of(2026, 12, 27)

        val state6 = FinanceUiState(
            fixedBills = listOf(sampleBill()),
            settings = AppSettings(lastBackupIso = hoje.minusDays(6).toString())
        )
        val status6 = evaluateBackupReminderStatus(state6, hoje)
        assertFalse(status6.shouldShowBanner)
        assertEquals(6L, status6.daysSinceLastBackup)

        val state7 = FinanceUiState(
            fixedBills = listOf(sampleBill()),
            settings = AppSettings(lastBackupIso = hoje.minusDays(7).toString())
        )
        val status7 = evaluateBackupReminderStatus(state7, hoje)
        assertTrue(status7.shouldShowBanner)
        assertEquals(7L, status7.daysSinceLastBackup)
    }

    @Test
    fun `adiar lembrete suprime por 7 dias e volta a exibir no dia do vencimento`() {
        val hoje = LocalDate.of(2026, 12, 27)
        val snoozedUntil = hoje.plusDays(7)
        val state = FinanceUiState(
            fixedBills = listOf(sampleBill()),
            settings = AppSettings(
                lastBackupIso = hoje.minusDays(45).toString(),
                backupReminderSnoozedUntilIso = snoozedUntil.toString()
            )
        )

        val duringSnooze = evaluateBackupReminderStatus(state, hoje.plusDays(6))
        assertTrue(duringSnooze.isSnoozed)
        assertFalse(duringSnooze.shouldShowBanner)

        val afterSnooze = evaluateBackupReminderStatus(state, snoozedUntil)
        assertFalse(afterSnooze.isSnoozed)
        assertTrue(afterSnooze.shouldShowBanner)
    }

    @Test
    fun `recordBackupCompleted persiste no SQLite e limpa snooze apos reinicio do store`() {
        val hoje = LocalDate.of(2026, 12, 27)
        store.snoozeBackupReminder(days = 7, hoje = hoje)
        assertEquals(hoje.plusDays(7).toString(), store.state.value.settings.backupReminderSnoozedUntilIso)

        store.recordBackupCompleted(date = hoje)
        runBlocking { store.awaitIdle() }

        resetStoreSingleton()
        store = FinanceStore.getInstance(context)
        waitUntilLoaded(store)

        assertEquals(hoje.toString(), store.state.value.settings.lastBackupIso)
        assertEquals("", store.state.value.settings.backupReminderSnoozedUntilIso)
    }

    @Test
    fun `exportacao e restauracao JSON preservam lastBackupIso e snooze incluindo override`() {
        val dataBackup = LocalDate.of(2026, 11, 20)
        val snooze = LocalDate.of(2026, 12, 30)
        store.recordBackupCompleted(dataBackup)
        store.setBackupReminderSnoozedUntil(snooze.toString())
        runBlocking { store.awaitIdle() }

        val jsonPadrao = store.exportBackupJson()
        val jsonOverride = store.exportBackupJson(overrideLastBackupIso = "2026-12-27")

        // override nao altera o estado atual do store antes da gravacao confirmar sucesso
        assertEquals(dataBackup.toString(), store.state.value.settings.lastBackupIso)
        assertEquals(snooze.toString(), store.state.value.settings.backupReminderSnoozedUntilIso)

        assertTrue(store.restoreBackupJson(jsonPadrao))
        assertEquals(dataBackup.toString(), store.state.value.settings.lastBackupIso)
        assertEquals(snooze.toString(), store.state.value.settings.backupReminderSnoozedUntilIso)

        assertTrue(store.restoreBackupJson(jsonOverride))
        assertEquals("2026-12-27", store.state.value.settings.lastBackupIso)
        assertEquals("", store.state.value.settings.backupReminderSnoozedUntilIso)
    }

    @Test
    fun `formatadores exibem textos amigaveis para nunca hoje ontem e 35 dias`() {
        val hoje = LocalDate.of(2026, 12, 27)
        val bill = listOf(sampleBill())

        val nunca = evaluateBackupReminderStatus(FinanceUiState(fixedBills = bill), hoje)
        assertEquals("Nenhum backup .json exportado ainda", formatBackupStatusSubtitle(nunca))
        assertEquals("Proteja seus dados com um backup", formatBackupBannerTitle(nunca))

        val hojeStatus = evaluateBackupReminderStatus(
            FinanceUiState(fixedBills = bill, settings = AppSettings(lastBackupIso = hoje.toString())),
            hoje
        )
        assertEquals("Último backup hoje (27/12/2026)", formatBackupStatusSubtitle(hojeStatus))

        val ontemStatus = evaluateBackupReminderStatus(
            FinanceUiState(fixedBills = bill, settings = AppSettings(lastBackupIso = hoje.minusDays(1).toString())),
            hoje
        )
        assertEquals("Último backup ontem (26/12/2026)", formatBackupStatusSubtitle(ontemStatus))

        val antigoStatus = evaluateBackupReminderStatus(
            FinanceUiState(fixedBills = bill, settings = AppSettings(lastBackupIso = hoje.minusDays(35).toString())),
            hoje
        )
        assertEquals("Último backup há 35 dias (22/11/2026)", formatBackupStatusSubtitle(antigoStatus))
        assertEquals("Faz 35 dias desde o último backup", formatBackupBannerTitle(antigoStatus))
    }
}
