package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.calculateMonthRolloverOffer
import com.financasquinzenal.app.domain.rules.formatMesCurtoRollover
import com.financasquinzenal.app.domain.rules.rolloverTransactionId
import com.financasquinzenal.app.domain.util.MoneyUtil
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
class MonthRolloverTest {

    private lateinit var context: Context
    private val dez2026 = YearMonth.of(2026, 12)
    private val jan2027 = YearMonth.of(2027, 1)
    private val hoje27Dez = LocalDate.of(2026, 12, 27)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FinanceStore.resetForTests()
        context.deleteDatabase("financas_quinzenal_v2.db")
    }

    @After
    fun tearDown() {
        FinanceStore.resetForTests()
    }

    @Test
    fun `calculateMonthRolloverOffer retorna sobra realizada positiva e alerta pendencias`() {
        val aluguel = FixedBill("f1", "Aluguel", "Moradia", BigDecimal("1200.00"), 5, "Pix", "2026-12")
        val state = FinanceUiState(
            fixedBills = listOf(aluguel),
            paidFixedKeys = setOf("2026-12|f1"),
            transactions = listOf(
                TransactionItem("sal-1", TransactionType.INCOME, "Salário", BigDecimal("2500.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
                TransactionItem("m-1", TransactionType.EXPENSE, "Mercado", BigDecimal("300.00"), "Alimentação", "2026-12-07", "Crédito", PaymentStatus.PENDING, faturaYm = "2026-12", faturaDia = 15)
            ),
            isLoading = false
        )

        val offer = calculateMonthRolloverOffer(jan2027, state, hoje = hoje27Dez)
        assertNotNull(offer)
        assertEquals(dez2026, offer!!.sourceMonth)
        assertEquals(jan2027, offer.targetMonth)
        assertEquals(BigDecimal("1300.00"), offer.realizedSurplus)
        assertTrue(offer.hasPendingBillsOrExpensesInSource)
        assertEquals("Dez/26", formatMesCurtoRollover(dez2026))
        assertEquals("Jan/27", formatMesCurtoRollover(jan2027))
    }

    @Test
    fun `calculateMonthRolloverOffer nao retorna oferta em deficit ou zero`() {
        val stateDeficit = FinanceUiState(
            transactions = listOf(
                TransactionItem("sal-1", TransactionType.INCOME, "Salário", BigDecimal("1000.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
                TransactionItem("d-1", TransactionType.EXPENSE, "Gasto", BigDecimal("1200.00"), "Outros", "2026-12-05", "Pix", PaymentStatus.PAID_OR_RECEIVED)
            ),
            isLoading = false
        )
        assertNull(calculateMonthRolloverOffer(jan2027, stateDeficit, hoje = hoje27Dez))

        val stateZero = FinanceUiState(
            transactions = listOf(
                TransactionItem("sal-1", TransactionType.INCOME, "Salário", BigDecimal("1000.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED),
                TransactionItem("d-1", TransactionType.EXPENSE, "Gasto", BigDecimal("1000.00"), "Outros", "2026-12-05", "Pix", PaymentStatus.PAID_OR_RECEIVED)
            ),
            isLoading = false
        )
        assertNull(calculateMonthRolloverOffer(jan2027, stateZero, hoje = hoje27Dez))
    }

    @Test
    fun `calculateMonthRolloverOffer oculta mes passado, tratado ou ja transferido`() {
        val baseState = FinanceUiState(
            transactions = listOf(
                TransactionItem("sal-1", TransactionType.INCOME, "Salário", BigDecimal("2500.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED)
            ),
            isLoading = false
        )

        // Mês anterior a hojeYm
        assertNull(calculateMonthRolloverOffer(YearMonth.of(2026, 11), baseState, hoje = hoje27Dez))

        // Marcado em handledRolloverMonths
        val handledState = baseState.copy(settings = AppSettings(handledRolloverMonths = "2026-12"))
        assertNull(calculateMonthRolloverOffer(jan2027, handledState, hoje = hoje27Dez))

        // Já existe transação de rollover
        val withTxState = baseState.copy(
            transactions = baseState.transactions + TransactionItem(
                id = rolloverTransactionId(dez2026),
                tipo = TransactionType.INCOME,
                nome = "Sobra de Dez/26",
                valor = BigDecimal("2500.00"),
                categoria = "Renda Extra",
                dataIso = "2027-01-01",
                formaPagamento = "Pix",
                status = PaymentStatus.PAID_OR_RECEIVED
            )
        )
        assertNull(calculateMonthRolloverOffer(jan2027, withTxState, hoje = hoje27Dez))
    }

    @Test
    fun `FinanceStore persiste transferencia, aporte em meta, ignore e desfazer com backup JSON`() {
        val store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }

        val goal = GoalItem("g-reserva", "Reserva", BigDecimal("5000.00"), isDivida = false)
        store.upsertGoal(goal)
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }

        // 1. Transferir para Janeiro/2027
        val tx = store.transferMonthSurplusToNextMonth(dez2026, jan2027, BigDecimal("1300.00"))
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }
        assertNotNull(tx)
        assertEquals("rollover-2026-12", tx!!.id)
        assertEquals("Renda Extra", tx.categoria)
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, tx.status)
        assertEquals("2027-01-01", tx.dataIso)
        assertTrue(store.state.value.settings.isRolloverHandled(dez2026))

        // Sobrevive a backup/restore JSON
        val backupJson = store.exportBackupJson()
        val emptyBackup = """{"version":7,"fixedBills":[],"paidFixedKeys":[],"transactions":[],"goals":[],"goalLedger":[],"settings":{"salarioDia01Cents":0,"salarioDia15Cents":0,"tetoVariavelCents":0,"colchaoValorCents":0}}"""
        assertTrue(store.restoreBackupJson(emptyBackup))
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }
        assertFalse(store.state.value.settings.isRolloverHandled(dez2026))

        assertTrue(store.restoreBackupJson(backupJson))
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }
        assertTrue(store.state.value.settings.isRolloverHandled(dez2026))
        assertTrue(store.state.value.transactions.any { it.id == "rollover-2026-12" })

        // Desfazer transferência
        store.undoTransferMonthSurplus(dez2026, tx.id)
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }
        assertFalse(store.state.value.settings.isRolloverHandled(dez2026))
        assertTrue(store.state.value.transactions.none { it.id == "rollover-2026-12" })

        // 2. Guardar em meta e desfazer
        val mov = store.saveMonthSurplusToGoal(dez2026, goal.id, BigDecimal("800.00"), "Sobra de Dez/26")
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }
        assertNotNull(mov)
        assertTrue(store.state.value.settings.isRolloverHandled(dez2026))
        assertEquals(MoneyUtil.bd(800.0), store.state.value.goalLedger.first { it.id == mov!!.id }.valor)

        store.undoSaveMonthSurplusToGoal(dez2026, mov!!.id)
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }
        assertFalse(store.state.value.settings.isRolloverHandled(dez2026))
        assertTrue(store.state.value.goalLedger.none { it.id == mov.id })

        // 3. Ignorar e desfazer
        store.dismissMonthRollover(dez2026)
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }
        assertTrue(store.state.value.settings.isRolloverHandled(dez2026))

        store.unmarkMonthRollover(dez2026)
        runBlocking { store.awaitIdle(timeoutMs = 30_000L) }
        assertFalse(store.state.value.settings.isRolloverHandled(dez2026))
    }
}
