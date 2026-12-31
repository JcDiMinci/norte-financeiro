package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.calcularFaturaSugerida
import com.financasquinzenal.app.domain.rules.calcularPlanoParcelamento
import com.financasquinzenal.app.domain.rules.defaultPaymentStatusFor
import com.financasquinzenal.app.domain.rules.formatarResumoParcelamento
import com.financasquinzenal.app.domain.rules.gerarParcelasCredito
import com.financasquinzenal.app.domain.rules.isFixedBillActiveInMonth
import com.financasquinzenal.app.domain.rules.percentsLargestRemainder
import com.financasquinzenal.app.ui.home.calcularDiasAteVencimento
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FaturaAndFixedBillsTest {

    @Test
    fun `compra antes do dia de fechamento entra na fatura do mes corrente`() {
        val fatura = calcularFaturaSugerida(LocalDate.of(2026, 12, 7), diaFechamento = 8)
        assertEquals(YearMonth.of(2026, 12), fatura)
    }

    @Test
    fun `compra no dia ou apos fechamento transita para a fatura do mes seguinte`() {
        val noDia = calcularFaturaSugerida(LocalDate.of(2026, 12, 8), diaFechamento = 8)
        val aposDia = calcularFaturaSugerida(LocalDate.of(2026, 12, 25), diaFechamento = 8)

        assertEquals(YearMonth.of(2027, 1), noDia)
        assertEquals(YearMonth.of(2027, 1), aposDia)
    }

    @Test
    fun `DEC-02 1A fechamento nos dias 28 a 31 ajusta ao ultimo dia de meses curtos e bissextos`() {
        // Fevereiro nao-bissexto (2026, 28 dias) com fechamento dia 31 -> ajusta para dia 28
        assertEquals(
            YearMonth.of(2026, 2),
            calcularFaturaSugerida(LocalDate.of(2026, 2, 27), diaFechamento = 31)
        )
        assertEquals(
            YearMonth.of(2026, 3),
            calcularFaturaSugerida(LocalDate.of(2026, 2, 28), diaFechamento = 31)
        )

        // Fevereiro bissexto (2028, 29 dias) com fechamento dia 31 -> ajusta para dia 29
        assertEquals(
            YearMonth.of(2028, 2),
            calcularFaturaSugerida(LocalDate.of(2028, 2, 28), diaFechamento = 31)
        )
        assertEquals(
            YearMonth.of(2028, 3),
            calcularFaturaSugerida(LocalDate.of(2028, 2, 29), diaFechamento = 31)
        )

        // Fevereiro nao-bissexto com fechamento dia 29 e 30 -> ambos ajustam para dia 28
        assertEquals(
            YearMonth.of(2026, 3),
            calcularFaturaSugerida(LocalDate.of(2026, 2, 28), diaFechamento = 29)
        )
        assertEquals(
            YearMonth.of(2026, 3),
            calcularFaturaSugerida(LocalDate.of(2026, 2, 28), diaFechamento = 30)
        )

        // Mes de 30 dias (abril) com fechamento dia 31 -> ajusta para dia 30
        assertEquals(
            YearMonth.of(2026, 4),
            calcularFaturaSugerida(LocalDate.of(2026, 4, 29), diaFechamento = 31)
        )
        assertEquals(
            YearMonth.of(2026, 5),
            calcularFaturaSugerida(LocalDate.of(2026, 4, 30), diaFechamento = 31)
        )

        // Mes de 31 dias (marco e dezembro) com fechamento dia 31 -> vira apenas no dia 31
        assertEquals(
            YearMonth.of(2026, 3),
            calcularFaturaSugerida(LocalDate.of(2026, 3, 30), diaFechamento = 31)
        )
        assertEquals(
            YearMonth.of(2026, 4),
            calcularFaturaSugerida(LocalDate.of(2026, 3, 31), diaFechamento = 31)
        )
        assertEquals(
            YearMonth.of(2027, 1),
            calcularFaturaSugerida(LocalDate.of(2026, 12, 31), diaFechamento = 31)
        )
    }

    @Test
    fun `DEC-02 2A quando diaFechamento maior que diaVencimento faturaYm representa mes de vencimento`() {
        // Cartao fecha dia 25, vence dia 05 do mes seguinte
        // Compra 10/03 (antes de 25/03) -> fecha em mar/26, vence 05/04 -> fatura 2026-04
        assertEquals(
            YearMonth.of(2026, 4),
            calcularFaturaSugerida(LocalDate.of(2026, 3, 10), diaFechamento = 25, diaVencimento = 5)
        )
        // Compra 25/03 (no fechamento) -> fecha em abr/26, vence 05/05 -> fatura 2026-05
        assertEquals(
            YearMonth.of(2026, 5),
            calcularFaturaSugerida(LocalDate.of(2026, 3, 25), diaFechamento = 25, diaVencimento = 5)
        )
        // Virada de ano: compra 10/12 -> vence 05/01/2027; compra 26/12 -> vence 05/02/2027
        assertEquals(
            YearMonth.of(2027, 1),
            calcularFaturaSugerida(LocalDate.of(2026, 12, 10), diaFechamento = 25, diaVencimento = 5)
        )
        assertEquals(
            YearMonth.of(2027, 2),
            calcularFaturaSugerida(LocalDate.of(2026, 12, 26), diaFechamento = 25, diaVencimento = 5)
        )

        // Combinacao 1A + 2A: fecha dia 31, vence dia 05 em fevereiro/2026
        assertEquals(
            YearMonth.of(2026, 3),
            calcularFaturaSugerida(LocalDate.of(2026, 2, 27), diaFechamento = 31, diaVencimento = 5)
        )
        assertEquals(
            YearMonth.of(2026, 4),
            calcularFaturaSugerida(LocalDate.of(2026, 2, 28), diaFechamento = 31, diaVencimento = 5)
        )

        // Quando fechamento <= vencimento (ex.: fecha 08, vence 15 ou fecha 15, vence 15), permanece no mes do fechamento
        assertEquals(
            YearMonth.of(2026, 12),
            calcularFaturaSugerida(LocalDate.of(2026, 12, 7), diaFechamento = 8, diaVencimento = 15)
        )
        assertEquals(
            YearMonth.of(2027, 1),
            calcularFaturaSugerida(LocalDate.of(2026, 12, 8), diaFechamento = 8, diaVencimento = 15)
        )
        assertEquals(
            YearMonth.of(2026, 12),
            calcularFaturaSugerida(LocalDate.of(2026, 12, 14), diaFechamento = 15, diaVencimento = 15)
        )
    }

    @Test
    fun `FIN-06 defaultPaymentStatusFor inicia novas compras no Credito como PENDING e demais como PAID_OR_RECEIVED`() {
        assertEquals(PaymentStatus.PENDING, defaultPaymentStatusFor(TransactionType.EXPENSE, "Crédito"))
        assertEquals(PaymentStatus.PENDING, defaultPaymentStatusFor(TransactionType.EXPENSE, "crédito"))
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, defaultPaymentStatusFor(TransactionType.EXPENSE, "Pix"))
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, defaultPaymentStatusFor(TransactionType.EXPENSE, "Débito"))
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, defaultPaymentStatusFor(TransactionType.EXPENSE, "Dinheiro"))
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, defaultPaymentStatusFor(TransactionType.INCOME, "Crédito"))
    }

    @Test
    fun `percentuais por categoria no cartao via percentsLargestRemainder somam 100 sem perda por truncamento`() {
        val shares = percentsLargestRemainder(listOf(10_000L, 10_000L, 10_000L))
        assertEquals(listOf(34, 33, 33), shares)
        assertEquals(100, shares.sum())
    }

    @Test
    fun `effectiveYearMonth deve priorizar faturaYm apenas para lancamentos no Credito`() {
        val credito = TransactionItem(
            id = "tx-1",
            tipo = TransactionType.EXPENSE,
            nome = "Notebook",
            valor = BigDecimal("300.00"),
            categoria = "Compras e Pessoal",
            dataIso = "2026-12-09",
            formaPagamento = "Crédito",
            status = PaymentStatus.PENDING,
            faturaYm = "2027-01"
        )
        val pix = credito.copy(id = "tx-2", formaPagamento = "Pix")

        assertEquals(YearMonth.of(2027, 1), credito.effectiveYearMonth())
        assertEquals(YearMonth.of(2026, 12), pix.effectiveYearMonth())
    }

    @Test
    fun `isFixedBillActiveInMonth deve respeitar inicioYm, fimYm, pagamentos registrados e meses passados`() {
        val hojeYm = YearMonth.of(2026, 12)
        val billComInicio = FixedBill(
            id = "b-1",
            nome = "Internet",
            categoria = "Moradia",
            valor = BigDecimal("119.90"),
            diaVencimento = 10,
            formaPagamento = "Pix",
            inicioYm = "2026-11",
            fimYm = "2027-01"
        )
        val billSemInicio = billComInicio.copy(id = "b-2", inicioYm = "", fimYm = "")

        assertFalse(isFixedBillActiveInMonth(billComInicio, YearMonth.of(2026, 10), emptySet(), hojeYm))
        assertTrue(isFixedBillActiveInMonth(billComInicio, YearMonth.of(2026, 11), emptySet(), hojeYm))
        assertTrue(isFixedBillActiveInMonth(billComInicio, YearMonth.of(2027, 1), emptySet(), hojeYm))
        assertFalse(
            "Conta encerrada em 2027-01 não deve cobrar em 2027-02",
            isFixedBillActiveInMonth(billComInicio, YearMonth.of(2027, 2), emptySet(), hojeYm)
        )
        assertFalse(isFixedBillActiveInMonth(billSemInicio, YearMonth.of(2026, 10), emptySet(), hojeYm, hasActivity = false))
        assertTrue(isFixedBillActiveInMonth(billSemInicio, YearMonth.of(2026, 10), setOf("2026-10|b-2"), hojeYm))
    }

    @Test
    fun `calcularDiasAteVencimento deve limitar dia 31 ao ultimo dia de fevereiro`() {
        val hoje = LocalDate.of(2026, 2, 25)
        val dias = calcularDiasAteVencimento(hoje, YearMonth.of(2026, 2), diaVencimento = 31)
        assertEquals(3, dias)
    }

    @Test
    fun `MLH-08 suggestCategory classifica gasolina como Transporte e evita falsos positivos`() {
        assertEquals("Transporte", CategoryCatalog.suggestCategory("Gasolina posto Shell"))
        assertEquals("Moradia", CategoryCatalog.suggestCategory("Botijão de gás"))
        assertEquals("Moradia", CategoryCatalog.suggestCategory("Conta de gas"))
        assertEquals("Alimentação", CategoryCatalog.suggestCategory("Ótima padaria"))
        assertEquals("Lazer e Assinaturas", CategoryCatalog.suggestCategory("Show ao vivo"))
        assertEquals("Alimentação", CategoryCatalog.suggestCategory("Água de coco"))
        assertEquals("Moradia", CategoryCatalog.suggestCategory("Conta de água"))
        assertEquals("Compras e Pessoal", CategoryCatalog.suggestCategory("Presente 99"))
        assertEquals("Transporte", CategoryCatalog.suggestCategory("Corrida 99"))
    }

    @Test
    fun `MLH-09 gerarParcelasCredito e formatarResumoParcelamento mantem consistencia exata de centavos`() {
        val total = BigDecimal("20.00")
        val plan = calcularPlanoParcelamento(total, 3)
        assertTrue(plan.hasDifferentLastInstallment)
        assertEquals(listOf(BigDecimal("6.66"), BigDecimal("6.66"), BigDecimal("6.68")), plan.valores)
        assertEquals(total, plan.valores.fold(BigDecimal("0.00")) { acc, v -> acc + v })

        val resumo = formatarResumoParcelamento(total, 3, YearMonth.of(2026, 12)).replace('\u00A0', ' ')
        assertTrue(resumo.contains("2x de R$ 6,66 + 1x de R$ 6,68"))

        val items = gerarParcelasCredito(
            nome = "Fone Bluetooth",
            valorTotal = total,
            categoria = "Compras e Pessoal",
            dataCompra = LocalDate.of(2026, 12, 10),
            formaPagamento = "Crédito",
            primeiraParcelaStatus = PaymentStatus.PAID_OR_RECEIVED,
            primeiraFatura = YearMonth.of(2026, 12),
            faturaDia = 15,
            totalParcelas = 3,
            groupId = "grp-1",
            idProvider = { "id-$it" }
        )
        assertEquals(3, items.size)
        assertEquals("Fone Bluetooth (1/3)", items[0].nome)
        assertEquals(BigDecimal("6.66"), items[0].valor)
        assertEquals(PaymentStatus.PAID_OR_RECEIVED, items[0].status)
        assertEquals("2026-12", items[0].faturaYm)
        assertEquals(BigDecimal("6.68"), items[2].valor)
        assertEquals(PaymentStatus.PENDING, items[2].status)
        assertEquals("2027-02", items[2].faturaYm)
    }
}
