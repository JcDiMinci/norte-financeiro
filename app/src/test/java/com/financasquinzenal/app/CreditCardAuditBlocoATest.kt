package com.financasquinzenal.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.financasquinzenal.app.data.db.FinanceDbHelper
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FixedBill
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
class CreditCardAuditBlocoATest {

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
        context.deleteDatabase("financas_quinzenal_v2.db")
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
    fun `payCreditInvoiceDetailed e restoreCreditInvoiceAction funcionam quando fatura tem apenas conta fixa`() {
        val ym = YearMonth.of(2026, 12)
        val card = CreditCard(
            id = "card-picpay",
            nome = "PicPay",
            diaFechamento = 4,
            diaVencimento = 10,
            isDefault = true
        )
        store.upsertCreditCard(card)

        val fixedBill = FixedBill(
            id = "bill-netflix",
            nome = "Netflix",
            categoria = "Lazer e Assinaturas",
            valor = BigDecimal("39.90"),
            diaVencimento = 10,
            formaPagamento = "Crédito",
            inicioYm = ym.toString(),
            cardId = card.id
        )
        store.upsertFixedBill(fixedBill)

        val paymentKey = "$ym|${fixedBill.id}"
        val payResult = store.payCreditInvoiceDetailed(ym, card.id)
        assertTrue(payResult.isNotEmpty)
        assertEquals(0, payResult.previousTransactions.size)
        assertEquals(1, payResult.affectedFixedBillKeys.size)
        assertEquals(1, payResult.totalCount)
        assertTrue(store.state.value.paidFixedKeys.contains(paymentKey))

        store.restoreCreditInvoiceAction(
            previousTransactions = payResult.previousTransactions,
            fixedBillKeys = payResult.affectedFixedBillKeys,
            markFixedPaid = false
        )
        assertFalse(store.state.value.paidFixedKeys.contains(paymentKey))

        val reopened = reopenStoreKeepingDatabase()
        assertFalse(reopened.state.value.paidFixedKeys.contains(paymentKey))
    }

    @Test
    fun `pay reopen e desfazer com mix de compras e fixas respeitam filtro de cartao`() {
        val ym = YearMonth.of(2026, 12)
        val cardA = CreditCard(
            id = "card-a",
            nome = "Nubank",
            diaFechamento = 8,
            diaVencimento = 15,
            isDefault = true
        )
        val cardB = CreditCard(
            id = "card-b",
            nome = "PicPay",
            diaFechamento = 4,
            diaVencimento = 10,
            isDefault = false
        )
        store.upsertCreditCard(cardA)
        store.upsertCreditCard(cardB)

        val txA = TransactionItem(
            id = "tx-a",
            tipo = TransactionType.EXPENSE,
            nome = "Mercado",
            valor = BigDecimal("120.00"),
            categoria = "Alimentação",
            dataIso = "2026-12-02",
            formaPagamento = "Crédito",
            status = PaymentStatus.PENDING,
            faturaYm = ym.toString(),
            faturaDia = 15,
            cardId = cardA.id
        )
        val txB = TransactionItem(
            id = "tx-b",
            tipo = TransactionType.EXPENSE,
            nome = "Farmácia",
            valor = BigDecimal("50.00"),
            categoria = "Saúde",
            dataIso = "2026-12-02",
            formaPagamento = "Crédito",
            status = PaymentStatus.PENDING,
            faturaYm = ym.toString(),
            faturaDia = 10,
            cardId = cardB.id
        )
        val fixedA = FixedBill(
            id = "fix-a",
            nome = "Spotify",
            categoria = "Lazer e Assinaturas",
            valor = BigDecimal("21.90"),
            diaVencimento = 15,
            formaPagamento = "Crédito",
            inicioYm = ym.toString(),
            cardId = cardA.id
        )
        val fixedB = FixedBill(
            id = "fix-b",
            nome = "iCloud",
            categoria = "Lazer e Assinaturas",
            valor = BigDecimal("4.90"),
            diaVencimento = 10,
            formaPagamento = "Crédito",
            inicioYm = ym.toString(),
            cardId = cardB.id
        )
        store.upsertTransaction(txA)
        store.upsertTransaction(txB)
        store.upsertFixedBill(fixedA)
        store.upsertFixedBill(fixedB)

        val payA = store.payCreditInvoiceDetailed(ym, cardA.id)
        assertEquals(2, payA.totalCount)
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, store.state.value.transactions.first { it.id == "tx-a" }.status)
        assertTrue(store.state.value.paidFixedKeys.contains("$ym|fix-a"))
        assertEquals(PaymentStatus.PENDING, store.state.value.transactions.first { it.id == "tx-b" }.status)
        assertFalse(store.state.value.paidFixedKeys.contains("$ym|fix-b"))

        val reopenA = store.reopenCreditInvoiceDetailed(ym, cardA.id)
        assertEquals(2, reopenA.totalCount)
        assertEquals(PaymentStatus.PENDING, store.state.value.transactions.first { it.id == "tx-a" }.status)
        assertFalse(store.state.value.paidFixedKeys.contains("$ym|fix-a"))

        store.restoreCreditInvoiceAction(
            previousTransactions = reopenA.previousTransactions,
            fixedBillKeys = reopenA.affectedFixedBillKeys,
            markFixedPaid = true
        )
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, store.state.value.transactions.first { it.id == "tx-a" }.status)
        assertTrue(store.state.value.paidFixedKeys.contains("$ym|fix-a"))

        val reopened = reopenStoreKeepingDatabase()
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, reopened.state.value.transactions.first { it.id == "tx-a" }.status)
        assertTrue(reopened.state.value.paidFixedKeys.contains("$ym|fix-a"))
        assertEquals(PaymentStatus.PENDING, reopened.state.value.transactions.first { it.id == "tx-b" }.status)
        assertFalse(reopened.state.value.paidFixedKeys.contains("$ym|fix-b"))
    }

    @Test
    fun `upsertCreditCard atualiza faturaDia em compras pendentes e preserva compras ja pagas`() {
        val card = CreditCard(
            id = "card-picpay",
            nome = "PicPay",
            diaFechamento = 4,
            diaVencimento = 10,
            isDefault = true
        )
        store.upsertCreditCard(card)

        val pendingTx = TransactionItem(
            id = "tx-pending",
            tipo = TransactionType.EXPENSE,
            nome = "Livro",
            valor = BigDecimal("80.00"),
            categoria = "Educação",
            dataIso = "2026-12-10",
            formaPagamento = "Crédito",
            status = PaymentStatus.PENDING,
            faturaYm = "2027-01",
            faturaDia = 10,
            cardId = card.id
        )
        val paidTx = TransactionItem(
            id = "tx-paid",
            tipo = TransactionType.EXPENSE,
            nome = "Almoço",
            valor = BigDecimal("40.00"),
            categoria = "Alimentação",
            dataIso = "2026-11-10",
            formaPagamento = "Crédito",
            status = PaymentStatus.PAID_OR_RECEIVED,
            faturaYm = "2026-12",
            faturaDia = 10,
            cardId = card.id
        )
        store.upsertTransaction(pendingTx)
        store.upsertTransaction(paidTx)

        store.upsertCreditCard(card.copy(diaVencimento = 15))

        assertEquals(15, store.state.value.transactions.first { it.id == "tx-pending" }.faturaDia)
        assertEquals(10, store.state.value.transactions.first { it.id == "tx-paid" }.faturaDia)

        val reopened = reopenStoreKeepingDatabase()
        assertEquals(15, reopened.state.value.transactions.first { it.id == "tx-pending" }.faturaDia)
        assertEquals(10, reopened.state.value.transactions.first { it.id == "tx-paid" }.faturaDia)
    }
}
