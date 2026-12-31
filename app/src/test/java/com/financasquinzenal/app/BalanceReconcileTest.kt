package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.BALANCE_ADJUSTMENT_ID_PREFIX
import com.financasquinzenal.app.domain.rules.buildBalanceAdjustmentTransaction
import com.financasquinzenal.app.domain.rules.resolveAdjustmentDate
import com.financasquinzenal.app.domain.rules.suggestFrequentTemplates
import com.financasquinzenal.app.ui.home.calculateRealizedBalance
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BalanceReconcileTest {

    @Test
    fun `ajuste positivo cria receita realizada em Extra e iguala saldo realizado`() {
        val mes = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 27)
        val inicial = TransactionItem(
            id = "sal-2026-12-01",
            tipo = TransactionType.INCOME,
            nome = "Salário",
            valor = BigDecimal("1000.00"),
            categoria = "Salário",
            dataIso = "2026-12-01",
            formaPagamento = "Pix",
            status = PaymentStatus.PAID_OR_RECEIVED
        )
        val state = FinanceUiState(transactions = listOf(inicial))
        val atual = calculateRealizedBalance(mes, state, listOf(inicial), hoje)
        assertEquals(BigDecimal("1000.00"), atual)

        val adj = buildBalanceAdjustmentTransaction(
            currentRealizedBalance = atual,
            targetBankBalance = BigDecimal("1045.50"),
            mesAtual = mes,
            referenceDate = hoje
        )
        assertNotNull(adj)
        assertTrue(adj!!.id.startsWith(BALANCE_ADJUSTMENT_ID_PREFIX))
        assertEquals(TransactionType.INCOME, adj.tipo)
        assertEquals(BigDecimal("45.50"), adj.valor)
        assertEquals("Extra", adj.categoria)
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, adj.status)
        assertEquals("2026-12-27", adj.dataIso)

        val txsApos = listOf(inicial, adj)
        val finalBalance = calculateRealizedBalance(mes, state.copy(transactions = txsApos), txsApos, hoje)
        assertEquals(BigDecimal("1045.50"), finalBalance)
    }

    @Test
    fun `ajuste negativo cria despesa realizada em Outros e iguala saldo realizado`() {
        val mes = YearMonth.of(2026, 12)
        val hoje = LocalDate.of(2026, 12, 27)
        val inicial = TransactionItem(
            id = "sal-2026-12-01",
            tipo = TransactionType.INCOME,
            nome = "Salário",
            valor = BigDecimal("1000.00"),
            categoria = "Salário",
            dataIso = "2026-12-01",
            formaPagamento = "Pix",
            status = PaymentStatus.PAID_OR_RECEIVED
        )
        val state = FinanceUiState(transactions = listOf(inicial))

        val adj = buildBalanceAdjustmentTransaction(
            currentRealizedBalance = BigDecimal("1000.00"),
            targetBankBalance = BigDecimal("962.25"),
            mesAtual = mes,
            referenceDate = hoje
        )
        assertNotNull(adj)
        assertEquals(TransactionType.EXPENSE, adj!!.tipo)
        assertEquals(BigDecimal("37.75"), adj.valor)
        assertEquals("Outros", adj.categoria)
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, adj.status)

        val txsApos = listOf(inicial, adj)
        val finalBalance = calculateRealizedBalance(mes, state.copy(transactions = txsApos), txsApos, hoje)
        assertEquals(BigDecimal("962.25"), finalBalance)
    }

    @Test
    fun `ajuste para saldo negativo no banco calcula diferenca correta`() {
        val adj = buildBalanceAdjustmentTransaction(
            currentRealizedBalance = BigDecimal("100.00"),
            targetBankBalance = BigDecimal("-50.00"),
            mesAtual = YearMonth.of(2026, 12),
            referenceDate = LocalDate.of(2026, 12, 27)
        )
        assertNotNull(adj)
        assertEquals(TransactionType.EXPENSE, adj!!.tipo)
        assertEquals(BigDecimal("150.00"), adj.valor)
    }

    @Test
    fun `diferenca zero retorna null`() {
        val adj = buildBalanceAdjustmentTransaction(
            currentRealizedBalance = BigDecimal("250.00"),
            targetBankBalance = BigDecimal("250.00"),
            mesAtual = YearMonth.of(2026, 12),
            referenceDate = LocalDate.of(2026, 12, 27)
        )
        assertNull(adj)
    }

    @Test
    fun `resolveAdjustmentDate escolhe hoje no mes atual, fim no passado e dia 1 no futuro`() {
        val hoje = LocalDate.of(2026, 12, 27)
        assertEquals(LocalDate.of(2026, 12, 27), resolveAdjustmentDate(YearMonth.of(2026, 12), hoje))
        assertEquals(LocalDate.of(2026, 11, 30), resolveAdjustmentDate(YearMonth.of(2026, 11), hoje))
        assertEquals(LocalDate.of(2027, 1, 1), resolveAdjustmentDate(YearMonth.of(2027, 1), hoje))
    }

    @Test
    fun `motivo opcional e anexado ao nome e ajustes sao excluidos de repetir rapido`() {
        val adj = buildBalanceAdjustmentTransaction(
            currentRealizedBalance = BigDecimal("100.00"),
            targetBankBalance = BigDecimal("85.00"),
            mesAtual = YearMonth.of(2026, 12),
            referenceDate = LocalDate.of(2026, 12, 27),
            note = "  troco padaria  "
        )
        assertNotNull(adj)
        assertEquals("Ajuste de saldo · troco padaria", adj!!.nome)

        val templates = suggestFrequentTemplates(listOf(adj), TransactionType.EXPENSE)
        assertTrue(templates.isEmpty())
    }
}
