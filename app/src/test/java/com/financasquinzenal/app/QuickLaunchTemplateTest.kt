package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.CreditEntryType
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.suggestFrequentTemplates
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuickLaunchTemplateTest {

    private fun tx(
        id: String,
        nome: String,
        tipo: TransactionType = TransactionType.EXPENSE,
        categoria: String = "Alimentação",
        formaPagamento: String = "Pix",
        dataIso: String = "2026-12-10",
        installmentGroupId: String = ""
    ) = TransactionItem(
        id = id,
        tipo = tipo,
        nome = nome,
        valor = BigDecimal("50.00"),
        categoria = categoria,
        dataIso = dataIso,
        formaPagamento = formaPagamento,
        status = PaymentStatus.PAID_OR_RECEIVED,
        installmentGroupId = installmentGroupId
    )

    @Test
    fun `ordena por frequencia e desempata por data mais recente preservando dados do mais recente`() {
        val list = listOf(
            tx(id = "1", nome = "mercado", categoria = "Outros", formaPagamento = "Pix", dataIso = "2026-11-01"),
            tx(id = "2", nome = "Mercado", categoria = "Alimentação", formaPagamento = "Crédito", dataIso = "2026-12-15"),
            tx(id = "3", nome = "Uber", categoria = "Transporte", formaPagamento = "Pix", dataIso = "2026-12-20"),
            tx(id = "4", nome = "Padaria", categoria = "Alimentação", formaPagamento = "Débito", dataIso = "2026-12-18")
        )

        val templates = suggestFrequentTemplates(list, TransactionType.EXPENSE)
        assertEquals(listOf("Mercado", "Uber", "Padaria"), templates.map { it.nome })

        val mercado = templates.first()
        assertEquals(2, mercado.count)
        assertEquals("Alimentação", mercado.categoria)
        assertEquals("Crédito", mercado.formaPagamento)
        assertEquals("2026-12-15", mercado.lastDateIso)
    }

    @Test
    fun `exclui lancamentos automaticos do sistema, compras parceladas e nomes vazios`() {
        val list = listOf(
            tx(id = "sal-2026-12-01", nome = "Salário 1ª quinzena", tipo = TransactionType.INCOME),
            tx(id = "rollover-2026-12", nome = "Sobra de Dez/26", tipo = TransactionType.INCOME),
            tx(id = "adv-fixed-2027-01--f1", nome = "Aluguel (antecipado)", tipo = TransactionType.EXPENSE),
            tx(id = "parc-1", nome = "Notebook (1/10)", installmentGroupId = "grp-1"),
            tx(id = "empty-1", nome = "   "),
            tx(id = "real-1", nome = "Farmácia", categoria = "Saúde", formaPagamento = "Débito")
        )

        val expenses = suggestFrequentTemplates(list, TransactionType.EXPENSE)
        assertEquals(listOf("Farmácia"), expenses.map { it.nome })

        val incomes = suggestFrequentTemplates(list, TransactionType.INCOME)
        assertTrue(incomes.isEmpty())
    }

    @Test
    fun `separa despesas e receitas e respeita o limite`() {
        val list = listOf(
            tx(id = "e1", nome = "A"),
            tx(id = "e2", nome = "B"),
            tx(id = "e3", nome = "C"),
            tx(id = "i1", nome = "Freelance", tipo = TransactionType.INCOME, categoria = "Extra", formaPagamento = "Crédito")
        )

        val limited = suggestFrequentTemplates(list, TransactionType.EXPENSE, limit = 2)
        assertEquals(2, limited.size)

        val incomes = suggestFrequentTemplates(list, TransactionType.INCOME, limit = 5)
        assertEquals(1, incomes.size)
        assertEquals("Freelance", incomes.first().nome)
        assertEquals("Pix", incomes.first().formaPagamento)
        assertTrue(suggestFrequentTemplates(list, TransactionType.EXPENSE, limit = 0).isEmpty())
    }

    @Test
    fun `retorna lista vazia quando nao ha transacoes elegiveis`() {
        assertTrue(suggestFrequentTemplates(emptyList(), TransactionType.EXPENSE).isEmpty())
    }

    @Test
    fun `bug3 exclui ADVANCE CARRYOVER CHARGE e REFUND do repetir rapido mantendo PURCHASE`() {
        val list = listOf(
            TransactionItem(
                id = "c-pur", tipo = TransactionType.EXPENSE, nome = "Mercado Crédito",
                valor = BigDecimal("100.00"), categoria = "Alimentação", dataIso = "2026-12-10",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2027-01",
                creditEntryType = CreditEntryType.PURCHASE
            ),
            TransactionItem(
                id = "c-adv", tipo = TransactionType.EXPENSE, nome = "Adiantamento fatura 02/27",
                valor = BigDecimal("300.00"), categoria = "Outros", dataIso = "2026-12-31",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2027-02",
                creditEntryType = CreditEntryType.ADVANCE
            ),
            TransactionItem(
                id = "c-co", tipo = TransactionType.EXPENSE, nome = "Saldo restante fatura 01/27",
                valor = BigDecimal("500.00"), categoria = "Outros", dataIso = "2026-12-31",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2027-02",
                creditEntryType = CreditEntryType.CARRYOVER
            ),
            TransactionItem(
                id = "c-chg", tipo = TransactionType.EXPENSE, nome = "Encargos fatura 01/27",
                valor = BigDecimal("45.00"), categoria = "Outros", dataIso = "2026-12-31",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2027-02",
                creditEntryType = CreditEntryType.CHARGE
            ),
            TransactionItem(
                id = "c-ref", tipo = TransactionType.EXPENSE, nome = "Estorno Mercado",
                valor = BigDecimal("50.00"), categoria = "Alimentação", dataIso = "2026-12-31",
                formaPagamento = "Crédito", status = PaymentStatus.PENDING, faturaYm = "2027-02",
                creditEntryType = CreditEntryType.REFUND
            ),
            tx(id = "pix-1", nome = "Padaria Pix", categoria = "Alimentação", formaPagamento = "Pix")
        )

        val templates = suggestFrequentTemplates(list, TransactionType.EXPENSE, limit = 10)
        assertEquals(listOf("Mercado Crédito", "Padaria Pix"), templates.map { it.nome })
    }
}
