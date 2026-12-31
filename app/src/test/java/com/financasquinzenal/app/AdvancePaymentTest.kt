package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.activeFixedBillsOf
import com.financasquinzenal.app.domain.rules.advancedFixedBillIdsForMonth
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.ui.home.calculateRealizedBalance
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdvancePaymentTest {

    private lateinit var context: Context
    private val jan2027 = YearMonth.of(2027, 1)
    private val fev2027 = YearMonth.of(2027, 2)
    private val hojeJan = LocalDate.of(2027, 1, 10)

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
    fun `antecipar conta fixa futura desconta saldo atual e remove do mes futuro sem duplicar`() {
        val store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }

        val aluguel = FixedBill("f-aluguel", "Aluguel", "Moradia", BigDecimal("1200.00"), 5, "Pix", "2027-01")
        val salario = TransactionItem("sal-1", TransactionType.INCOME, "Salário", BigDecimal("3000.00"), "Salário", "2027-01-01", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        store.updateSettings(AppSettings(salarioDia01 = BigDecimal("3000.00"), mensalUnico = true))
        store.upsertFixedBill(aluguel)
        store.upsertTransaction(salario)
        store.toggleFixedBillPaid(jan2027, aluguel.id)
        runBlocking { store.awaitIdle(30_000L) }

        val saldoAntes = calculateRealizedBalance(jan2027, store.state.value, store.state.value.transactions.filter { it.effectiveYearMonth() == jan2027 }, hojeJan)
        assertEquals(BigDecimal("1800.00"), saldoAntes)

        // Antecipar Aluguel de Fev/27 em Jan/27
        val created = store.advanceFixedBillPayment(aluguel, fev2027, BigDecimal("1200.00"), "Pix", paymentDate = hojeJan)
        runBlocking { store.awaitIdle(30_000L) }
        assertNotNull(created)
        assertEquals("adv-fixed-2027-02--f-aluguel", created!!.id)

        val stateDepois = store.state.value
        val txsJan = stateDepois.transactions.filter { it.effectiveYearMonth() == jan2027 }
        val txsFev = stateDepois.transactions.filter { it.effectiveYearMonth() == fev2027 }

        // Saldo em conta de Janeiro caiu na hora de 1.800 para 600
        assertEquals(BigDecimal("600.00"), calculateRealizedBalance(jan2027, stateDepois, txsJan, hojeJan))

        // Em Fevereiro, o Aluguel já foi antecipado e não é cobrado em dobro
        assertTrue(advancedFixedBillIdsForMonth(fev2027, stateDepois.transactions).contains("f-aluguel"))
        assertTrue(activeFixedBillsOf(fev2027, stateDepois, txsFev, jan2027).none { it.id == "f-aluguel" })

        // Soma de despesas nos 2 meses = exatamente 2x 1.200 = 2.400
        val resumoJan = calcularResumoMensal(jan2027, stateDepois, txsJan, jan2027)
        val resumoFev = calcularResumoMensal(fev2027, stateDepois, txsFev, jan2027)
        assertEquals(BigDecimal("2400.00"), resumoJan.fixTotal + resumoJan.varTotal + resumoFev.fixTotal + resumoFev.varTotal)

        // Desfazer devolve o Aluguel para Fevereiro e restaura saldo de Janeiro
        store.deleteTransaction(created.id)
        runBlocking { store.awaitIdle(30_000L) }
        val stateDesfeito = store.state.value
        val txsJanDesfeito = stateDesfeito.transactions.filter { it.effectiveYearMonth() == jan2027 }
        val txsFevDesfeito = stateDesfeito.transactions.filter { it.effectiveYearMonth() == fev2027 }
        assertEquals(BigDecimal("1800.00"), calculateRealizedBalance(jan2027, stateDesfeito, txsJanDesfeito, hojeJan))
        assertTrue(activeFixedBillsOf(fev2027, stateDesfeito, txsFevDesfeito, jan2027).any { it.id == "f-aluguel" })
    }

    @Test
    fun `antecipar conta fixa no cartao remove da fatura futura e desconta no saldo atual`() {
        val store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }

        val netflix = FixedBill("f-netflix", "Netflix", "Assinaturas", BigDecimal("55.90"), 10, "Crédito", "2027-01")
        val salario = TransactionItem("sal-1", TransactionType.INCOME, "Salário", BigDecimal("1000.00"), "Salário", "2027-01-01", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        store.upsertFixedBill(netflix)
        store.upsertTransaction(salario)
        runBlocking { store.awaitIdle(30_000L) }

        val created = store.advanceFixedBillPayment(netflix, fev2027, BigDecimal("55.90"), "Pix", paymentDate = hojeJan)
        runBlocking { store.awaitIdle(30_000L) }
        assertNotNull(created)

        val cur = store.state.value
        val txsJan = cur.transactions.filter { it.effectiveYearMonth() == jan2027 }
        val txsFev = cur.transactions.filter { it.effectiveYearMonth() == fev2027 }
        assertEquals(BigDecimal("944.10"), calculateRealizedBalance(jan2027, cur, txsJan, hojeJan))
        assertFalse(activeFixedBillsOf(fev2027, cur, txsFev, jan2027).any { it.id == "f-netflix" })
    }

    @Test
    fun `antecipar parcela no cartao pagando agora com desconto sai de Fev e desconta Jan`() {
        val store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }

        val salario = TransactionItem("sal-1", TransactionType.INCOME, "Salário", BigDecimal("1000.00"), "Salário", "2027-01-01", "Pix", PaymentStatus.PAID_OR_RECEIVED)
        val parcela = TransactionItem("p-2", TransactionType.EXPENSE, "Fone (2/3)", BigDecimal("100.00"), "Compras e Pessoal", "2027-01-02", "Crédito", PaymentStatus.PENDING, faturaYm = "2027-02", faturaDia = 15)
        store.upsertTransaction(salario)
        store.upsertTransaction(parcela)
        runBlocking { store.awaitIdle(30_000L) }

        val updated = store.advanceCreditTransaction(parcela, payNowWithCash = true, amount = BigDecimal("95.00"), cashPaymentMethod = "Pix", targetMonthNow = jan2027, paymentDate = hojeJan)
        runBlocking { store.awaitIdle(30_000L) }
        assertNotNull(updated)
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, updated!!.status)
        assertEquals("Pix", updated.formaPagamento)
        assertEquals("", updated.faturaYm)

        val cur = store.state.value
        val txsJan = cur.transactions.filter { it.effectiveYearMonth() == jan2027 }
        val txsFev = cur.transactions.filter { it.effectiveYearMonth() == fev2027 }
        assertEquals(BigDecimal("905.00"), calculateRealizedBalance(jan2027, cur, txsJan, hojeJan))
        assertTrue(txsFev.none { it.id == "p-2" })
    }

    @Test
    fun `antecipar parcela no cartao trazendo para fatura atual muda faturaYm e mantem pendente`() {
        val store = FinanceStore.getInstance(context)
        runBlocking { store.awaitLoaded(30_000L) }

        val parcela = TransactionItem("p-2", TransactionType.EXPENSE, "Fone (2/3)", BigDecimal("100.00"), "Compras e Pessoal", "2027-01-02", "Crédito", PaymentStatus.PENDING, faturaYm = "2027-02", faturaDia = 15)
        store.upsertTransaction(parcela)
        runBlocking { store.awaitIdle(30_000L) }

        val updated = store.advanceCreditTransaction(parcela, payNowWithCash = false, amount = BigDecimal("100.00"), cashPaymentMethod = "Pix", targetMonthNow = jan2027, paymentDate = hojeJan)
        runBlocking { store.awaitIdle(30_000L) }
        assertNotNull(updated)
        assertEquals("2027-01", updated!!.faturaYm)
        assertEquals("Crédito", updated.formaPagamento)
        assertEquals(PaymentStatus.PENDING, updated.status)

        val cur = store.state.value
        assertTrue(cur.transactions.filter { it.effectiveYearMonth() == fev2027 }.none { it.id == "p-2" })
        assertTrue(cur.transactions.filter { it.effectiveYearMonth() == jan2027 }.any { it.id == "p-2" })
    }
}
