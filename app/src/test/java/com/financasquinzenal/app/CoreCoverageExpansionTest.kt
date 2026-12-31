package com.financasquinzenal.app

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.export.buildMonthCsv
import com.financasquinzenal.app.data.export.sanitizeCsvFormula
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.notifications.ReminderScheduler
import com.financasquinzenal.app.ui.format.formatShortDay
import com.financasquinzenal.app.ui.format.formatShortDayMonth
import com.financasquinzenal.app.ui.home.HomeUiState
import com.financasquinzenal.app.ui.home.QuinzenaUi
import com.financasquinzenal.app.ui.home.RecentEntryUi
import com.financasquinzenal.app.ui.home.UpcomingBillUi
import com.financasquinzenal.app.ui.theme.AppThemeMode
import com.financasquinzenal.app.ui.theme.BeatriceFinanceColors
import com.financasquinzenal.app.ui.theme.DarkFinanceColors
import com.financasquinzenal.app.ui.theme.DarkM3ColorScheme
import com.financasquinzenal.app.ui.theme.FishmansFinanceColors
import com.financasquinzenal.app.ui.theme.LarksTonguesFinanceColors
import com.financasquinzenal.app.ui.theme.LightFinanceColors
import com.financasquinzenal.app.ui.theme.LightM3ColorScheme
import com.financasquinzenal.app.ui.theme.financeColorsFor
import com.financasquinzenal.app.ui.theme.m3ColorSchemeFor
import com.financasquinzenal.app.ui.theme.resolveActiveThemeMode
import java.math.BigDecimal
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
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
class CoreCoverageExpansionTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        FinanceStore.resetForTests()
        context.deleteDatabase(FinanceDbHelper.DATABASE_NAME)
    }

    @After
    fun tearDown() {
        FinanceStore.resetForTests()
    }

    @Test
    fun `DateFormat formata datas validas e preserva texto em entradas invalidas`() {
        assertEquals("05/12", formatShortDayMonth("2026-12-05"))
        assertEquals("05", formatShortDay("2026-12-05"))
        assertEquals("31/01", formatShortDayMonth("2026-01-31"))
        assertEquals("31", formatShortDay("2026-01-31"))
        assertEquals("invalido", formatShortDayMonth("invalido"))
        assertEquals("invalido", formatShortDay("invalido"))
    }

    @Test
    fun `MonthCsvExporter usa BOM UTF-8, CRLF, sanitiza pipe e multilinha e ordena deterministicamente`() {
        assertEquals("'|cmd", sanitizeCsvFormula("|cmd"))
        assertEquals("Aluguel\n'=HYPERLINK(\"x\")", sanitizeCsvFormula("Aluguel\n=HYPERLINK(\"x\")"))
        assertEquals("-150,00", sanitizeCsvFormula("-150,00"))

        val ym = YearMonth.of(2026, 12)
        val state = FinanceUiState(
            fixedBills = listOf(
                FixedBill("fb-2", "Luz", "Moradia", BigDecimal("180.00"), 15, "Pix", "2026-01"),
                FixedBill("fb-1", "Aluguel", "Moradia", BigDecimal("1200.00"), 5, "Pix", "2026-01"),
                FixedBill("fb-future", "Futuro", "Outros", BigDecimal("99.00"), 20, "Pix", "2027-02")
            ),
            paidFixedKeys = setOf("2026-12|fb-1"),
            transactions = listOf(
                TransactionItem("t-2", TransactionType.EXPENSE, "Mercado", BigDecimal("200.00"), "Alimentação", "2026-12-05", "Crédito", PaymentStatus.PENDING, faturaYm = "2026-12", faturaDia = 15),
                TransactionItem("t-1", TransactionType.INCOME, "Salário", BigDecimal("4000.00"), "Salário", "2026-12-01", "Pix", PaymentStatus.PAID_OR_RECEIVED)
            ),
            isLoading = false
        )

        val csv = buildMonthCsv(ym, state, hojeYm = ym)
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\r\n"))
        assertFalse(csv.contains("Futuro"))
        assertTrue(csv.contains("[Fatura 2026-12 (venc. dia 15)]"))
        // Aluguel (dia 5) aparece antes de Luz (dia 15)
        assertTrue(csv.indexOf("Aluguel") < csv.indexOf("Luz"))
        // Salário (dia 01) aparece antes de Mercado (dia 05)
        assertTrue(csv.indexOf("Salário") < csv.indexOf("Mercado"))
    }

    @Test
    fun `HomeUiState e modelos auxiliares calculam percentuais, saldos e titulos corretamente`() {
        val state = HomeUiState(
            yearMonth = YearMonth.of(2026, 12),
            totalIncome = BigDecimal("5000.00"),
            totalExpenses = BigDecimal("2500.00"),
            fixedBillsTotal = BigDecimal("1500.00")
        )
        assertTrue(state.hasIncome)
        assertEquals(BigDecimal("2500.00"), state.projectedBalance)
        assertEquals(BigDecimal("3500.00"), state.availableBudget)
        assertEquals(0.5f, state.committedRatio, 0.001f)
        assertEquals(50, state.committedPercentInt)
        assertEquals("Dezembro 2026", state.monthYearTitle)

        val q = QuinzenaUi("1ª Quinzena", "Atual", true, "01 a 14", BigDecimal("500.00"), BigDecimal("500.00"), BigDecimal("1000.00"))
        assertEquals(0.5f, q.progress, 0.001f)

        val billUi = UpcomingBillUi("b1", "Internet", 10, "Pix", BigDecimal("100.00"), 2, "Moradia")
        assertEquals(CategoryKey.MORADIA, billUi.categoryKey)

        val incUi = RecentEntryUi("t1", "Salário", "meta", BigDecimal("3000.00"), true, "Salário")
        assertEquals(CategoryKey.RECEITA, incUi.categoryKey)
    }

    @Test
    fun `AppThemeMode resolve tema ativo e retorna paletas e ColorSchemes corretos`() {
        assertEquals(AppThemeMode.ESCURO, resolveActiveThemeMode(AppThemeMode.SISTEMA, isSystemDark = true))
        assertEquals(AppThemeMode.CLARO, resolveActiveThemeMode(AppThemeMode.SISTEMA, isSystemDark = false))
        assertEquals(AppThemeMode.BEATRICE, resolveActiveThemeMode(AppThemeMode.BEATRICE, isSystemDark = true))

        assertEquals(LightFinanceColors, financeColorsFor(AppThemeMode.CLARO))
        assertEquals(DarkFinanceColors, financeColorsFor(AppThemeMode.ESCURO))
        assertEquals(FishmansFinanceColors, financeColorsFor(AppThemeMode.FISHMANS))
        assertEquals(LarksTonguesFinanceColors, financeColorsFor(AppThemeMode.LARKS_TONGUES))
        assertEquals(BeatriceFinanceColors, financeColorsFor(AppThemeMode.BEATRICE))
        assertEquals(DarkM3ColorScheme, m3ColorSchemeFor(AppThemeMode.SISTEMA))
        assertEquals(LightM3ColorScheme, m3ColorSchemeFor(AppThemeMode.CLARO))
    }

    @Test
    fun `MLH-12 e MLH-17 persistem diaPagamentoUnico, preservam salario editado, aplicam FK CASCADE e restauram meta`() {
        val store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }

        val bill = FixedBill("fb-casc", "Internet", "Moradia", BigDecimal("120.00"), 10, "Pix", "2026-12")
        val goal = GoalItem("g-undo", "Viagem", BigDecimal("3000.00"), isDivida = false)

        store.completeOnboarding(
            newSettings = AppSettings(salarioDia01 = BigDecimal("4500.00"), mensalUnico = true),
            bills = listOf(bill),
            goalsWithInitialSaved = listOf(goal to BigDecimal("500.00")),
            lancarSalarioMesAtual = false,
            diaPagamentoUnico = 7
        )
        store.toggleFixedBillPaid(YearMonth.of(2026, 12), "fb-casc")
        runBlocking { store.awaitIdle(30_000L) }

        // Reinicia o store e verifica persistência de diaPagamentoUnico no SQLite v12
        FinanceStore.resetForTests()
        val reopened = FinanceStore.getInstance(context)
        runBlocking { reopened.awaitLoaded(30_000L) }
        assertEquals(7, reopened.state.value.settings.diaPagamentoUnico)

        // lancarSalarioPadraoDoMes usa dia 7 e não sobrescreve edição manual
        val jan2027 = YearMonth.of(2027, 1)
        reopened.lancarSalarioPadraoDoMes(jan2027)
        val salOriginal = reopened.state.value.transactions.first { it.id == "sal-2027-01-01" }
        assertEquals("2027-01-07", salOriginal.dataIso)
        reopened.upsertTransaction(salOriginal.copy(valor = BigDecimal("5100.00")))
        reopened.lancarSalarioPadraoDoMes(jan2027)
        assertEquals(
            BigDecimal("5100.00"),
            reopened.state.value.transactions.first { it.id == "sal-2027-01-01" }.valor
        )

        // addGoalMovement rejeita meta inexistente
        assertFalse(reopened.addGoalMovement("meta-inexistente", BigDecimal("100.00"), "Teste"))

        // Excluir e restaurar meta com movimentações (Undo)
        val savedGoal = reopened.state.value.goals.first { it.id == "g-undo" }
        val savedMovs = reopened.state.value.goalLedger.filter { it.goalId == "g-undo" }
        reopened.deleteGoal("g-undo")
        assertTrue(reopened.state.value.goals.none { it.id == "g-undo" })
        reopened.restoreGoalWithMovements(savedGoal, savedMovs)
        assertTrue(reopened.state.value.goals.any { it.id == "g-undo" })
        assertEquals(1, reopened.state.value.goalLedger.count { it.goalId == "g-undo" })

        // FIX-01: editar conta fixa já paga NÃO pode apagar pagamentos em fixed_bill_payments via CASCADE
        reopened.toggleFixedBillPaid(YearMonth.of(2026, 11), "fb-casc")
        val billEditada = reopened.state.value.fixedBills.first { it.id == "fb-casc" }
            .copy(valor = BigDecimal("180.00"), diaVencimento = 12)
        reopened.upsertFixedBill(billEditada)
        runBlocking { reopened.awaitIdle(30_000L) }
        reopened.closeForTests()
        FinanceStore.resetForTests()

        val afterBillEdit = FinanceStore.getInstance(context)
        runBlocking { afterBillEdit.awaitLoaded(30_000L) }
        assertTrue(afterBillEdit.state.value.paidFixedKeys.contains("2026-12|fb-casc"))
        assertTrue(afterBillEdit.state.value.paidFixedKeys.contains("2026-11|fb-casc"))
        assertEquals(BigDecimal("180.00"), afterBillEdit.state.value.fixedBills.first { it.id == "fb-casc" }.valor)

        // FK ON DELETE CASCADE em fixed_bill_payments e recusa de órfão no SQLite v12
        afterBillEdit.deleteFixedBill("fb-casc")
        runBlocking { afterBillEdit.awaitIdle(30_000L) }

        val db = FinanceDbHelper(context).writableDatabase
        try {
            db.rawQuery("SELECT COUNT(*) FROM fixed_bill_payments WHERE bill_id = 'fb-casc'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            assertThrows(SQLiteConstraintException::class.java) {
                db.execSQL("INSERT INTO fixed_bill_payments (payment_key, bill_id) VALUES ('2026-12|orfao', 'orfao')")
            }
        } finally {
            db.close()
        }

        // Smoke tests para Widget e ReminderScheduler
        FinanceWidgetProvider.updateAllWidgets(context)
        ReminderScheduler.scheduleDaily(context, AppSettings(lembretesAtivos = false))
    }
}
