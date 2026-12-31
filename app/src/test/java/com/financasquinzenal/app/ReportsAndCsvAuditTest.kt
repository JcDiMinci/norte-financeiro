package com.financasquinzenal.app

import com.financasquinzenal.app.data.export.buildMonthCsv
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import java.math.BigDecimal
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportsAndCsvAuditTest {

    private val dez2026 = YearMonth.of(2026, 12)

    @Test
    fun `buildMonthCsv exporta conta fixa no credito com vencimento da fatura e status correto`() {
        val card = CreditCard(
            id = "c1",
            nome = "Nubank",
            diaFechamento = 20,
            diaVencimento = 27,
            isDefault = true
        )
        val billPending = FixedBill(
            id = "f1",
            nome = "Netflix",
            categoria = "Lazer e Assinaturas",
            valor = BigDecimal("55.90"),
            diaVencimento = 5,
            formaPagamento = "Crédito",
            inicioYm = "2026-12",
            cardId = "c1"
        )
        val billPaid = FixedBill(
            id = "f2",
            nome = "Spotify",
            categoria = "Lazer e Assinaturas",
            valor = BigDecimal("21.90"),
            diaVencimento = 10,
            formaPagamento = "Crédito",
            inicioYm = "2026-12",
            cardId = "c1"
        )
        val state = FinanceUiState(
            creditCards = listOf(card),
            fixedBills = listOf(billPending, billPaid),
            paidFixedKeys = setOf("2026-12|f2"),
            isLoading = false
        )

        val csv = buildMonthCsv(dez2026, state, hojeYm = dez2026)
        assertTrue(csv.contains("Conta Fixa;Netflix;Lazer e Assinaturas;Fatura (dia 27);Crédito;Na fatura;-55,90;55,90"))
        assertTrue(csv.contains("Conta Fixa;Spotify;Lazer e Assinaturas;Fatura (dia 27);Crédito;Fatura paga;-21,90;21,90"))
    }

    @Test
    fun `buildMonthCsv inclui coluna Observacao neutralizada apenas quando ha observacao`() {
        val stateSemObs = FinanceUiState(
            transactions = listOf(
                TransactionItem(
                    id = "t1",
                    tipo = TransactionType.EXPENSE,
                    nome = "Padaria",
                    valor = BigDecimal("18.50"),
                    categoria = "Alimentação",
                    dataIso = "2026-12-05",
                    formaPagamento = "Pix",
                    status = PaymentStatus.PAID_OR_RECEIVED
                )
            ),
            isLoading = false
        )
        val csvSemObs = buildMonthCsv(dez2026, stateSemObs, hojeYm = dez2026)
        val headerSemObs = csvSemObs.trimStart('\uFEFF').lines().first()
        assertFalse(headerSemObs.contains("Observacao"))
        assertEquals(8, headerSemObs.split(';').size)

        val stateComObs = FinanceUiState(
            transactions = listOf(
                TransactionItem(
                    id = "t2",
                    tipo = TransactionType.EXPENSE,
                    nome = "Mercado",
                    valor = BigDecimal("120.00"),
                    categoria = "Alimentação",
                    dataIso = "2026-12-06",
                    formaPagamento = "Pix",
                    status = PaymentStatus.PAID_OR_RECEIVED,
                    observacao = "=SUM(A1:A2)"
                )
            ),
            isLoading = false
        )
        val csvComObs = buildMonthCsv(dez2026, stateComObs, hojeYm = dez2026)
        val lines = csvComObs.trimStart('\uFEFF').lines().filter { it.isNotBlank() }
        assertTrue(lines[0].endsWith(";Observacao"))
        assertTrue("Observação maliciosa deve ser neutralizada: ${lines[1]}", lines[1].endsWith(";\"'=SUM(A1:A2)\"") || lines[1].endsWith(";'=SUM(A1:A2)"))
    }
}
