package com.financasquinzenal.app

import com.financasquinzenal.app.data.export.buildMonthCsv
import com.financasquinzenal.app.data.export.escapeCsvField
import com.financasquinzenal.app.data.export.sanitizeCsvFormula
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.notifications.ReminderScheduler
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityEtapa01Test {

    // =========================================================================
    // SEC-02 — Privacidade de Notificações
    // =========================================================================

    @Test
    fun `notificacao exibe valores quando ocultarSaldos e biometria estao desativados mas mantem publicVersion redigida`() {
        val bill = FixedBill(
            id = "b1",
            nome = "Aluguel Apartamento",
            categoria = "Moradia",
            valor = MoneyUtil.bd(1800.0),
            diaVencimento = 10,
            formaPagamento = "PIX"
        )
        val settings = AppSettings(
            ocultarSaldos = false,
            biometricLockEnabled = false
        )

        val content = ReminderScheduler.buildReminderNotificationContent(
            contasProximas = listOf(bill),
            faturaVencendo = true,
            totalFatura = MoneyUtil.bd(650.0),
            avisarSobraFimMes = true,
            saldoLivreAtual = MoneyUtil.bd(320.0),
            antecedencia = 2,
            settings = settings
        )

        assertTrue(content.title.contains("2.450,00"))
        assertTrue(content.body.contains("Aluguel Apartamento"))
        assertTrue(content.body.contains("650,00"))
        assertTrue(content.body.contains("320,00"))

        // Versão pública (tela de bloqueio) nunca deve expor valores nem nomes de contas
        assertEquals("Norte Financeiro", content.publicTitle)
        assertFalse(content.publicBody.contains("R$"))
        assertFalse(content.publicBody.contains("Aluguel"))
        assertFalse(content.publicBody.contains("2.450"))
        assertFalse(content.publicBody.contains("650"))
    }

    @Test
    fun `notificacao oculta valores e nomes de contas quando ocultarSaldos esta ativo`() {
        val bill = FixedBill(
            id = "b1",
            nome = "Condomínio Secreto",
            categoria = "Moradia",
            valor = MoneyUtil.bd(900.0),
            diaVencimento = 12,
            formaPagamento = "PIX"
        )
        val settings = AppSettings(
            ocultarSaldos = true,
            biometricLockEnabled = false
        )

        val content = ReminderScheduler.buildReminderNotificationContent(
            contasProximas = listOf(bill),
            faturaVencendo = true,
            totalFatura = MoneyUtil.bd(1200.0),
            avisarSobraFimMes = true,
            saldoLivreAtual = MoneyUtil.bd(500.0),
            antecedencia = 3,
            settings = settings
        )

        assertEquals("Vencimentos próximos", content.title)
        assertFalse(content.title.contains("R$"))
        assertFalse(content.body.contains("R$"))
        assertFalse(content.body.contains("Condomínio"))
        assertFalse(content.body.contains("900"))
        assertFalse(content.body.contains("1.200"))
        assertFalse(content.body.contains("500"))
        assertTrue(content.body.contains("1 conta fixa próxima do vencimento"))
        assertTrue(content.body.contains("Fatura do cartão próxima do vencimento"))
        assertTrue(content.body.contains("Sobra livre disponível para metas"))
    }

    @Test
    fun `notificacao oculta valores e nomes de contas quando bloqueio biometrico esta ativo`() {
        val bills = listOf(
            FixedBill("b1", "Energia", "Moradia", MoneyUtil.bd(250.0), 10, "PIX"),
            FixedBill("b2", "Internet", "Moradia", MoneyUtil.bd(120.0), 11, "PIX")
        )
        val settings = AppSettings(
            ocultarSaldos = false,
            biometricLockEnabled = true
        )

        val content = ReminderScheduler.buildReminderNotificationContent(
            contasProximas = bills,
            faturaVencendo = false,
            totalFatura = MoneyUtil.ZERO,
            avisarSobraFimMes = false,
            saldoLivreAtual = MoneyUtil.ZERO,
            antecedencia = 2,
            settings = settings
        )

        assertEquals("Vencimentos próximos", content.title)
        assertFalse(content.title.contains("R$"))
        assertFalse(content.body.contains("Energia"))
        assertFalse(content.body.contains("Internet"))
        assertTrue(content.body.contains("2 contas fixas próximas do vencimento"))
    }

    // =========================================================================
    // SEC-03 — Privacidade do Widget
    // =========================================================================

    @Test
    fun `widget oculta saldos quando ocultarSaldos ou biometricLockEnabled esta ativo`() {
        assertFalse(
            FinanceWidgetProvider.shouldHideWidgetBalances(
                AppSettings(ocultarSaldos = false, biometricLockEnabled = false)
            )
        )
        assertTrue(
            FinanceWidgetProvider.shouldHideWidgetBalances(
                AppSettings(ocultarSaldos = true, biometricLockEnabled = false)
            )
        )
        assertTrue(
            FinanceWidgetProvider.shouldHideWidgetBalances(
                AppSettings(ocultarSaldos = false, biometricLockEnabled = true)
            )
        )
        assertTrue(
            FinanceWidgetProvider.shouldHideWidgetBalances(
                AppSettings(ocultarSaldos = true, biometricLockEnabled = true)
            )
        )
    }

    @Test
    fun `widget destaca deficit quando visivel e preserva privacidade quando oculto`() {
        val deficitVisivel = FinanceWidgetProvider.buildWidgetBalanceDisplay(
            saldoPrevisto = MoneyUtil.bd(-250.0),
            ocultar = false
        )
        assertEquals("Déficit previsto", deficitVisivel.label)
        assertTrue(deficitVisivel.isDeficitHighlight)
        assertTrue(deficitVisivel.formattedValue.contains("-"))

        val saldoPositivo = FinanceWidgetProvider.buildWidgetBalanceDisplay(
            saldoPrevisto = MoneyUtil.bd(480.0),
            ocultar = false
        )
        assertEquals("Saldo previsto", saldoPositivo.label)
        assertFalse(saldoPositivo.isDeficitHighlight)

        val deficitOculto = FinanceWidgetProvider.buildWidgetBalanceDisplay(
            saldoPrevisto = MoneyUtil.bd(-250.0),
            ocultar = true
        )
        assertEquals("Saldo previsto", deficitOculto.label)
        assertEquals("R$ ••••", deficitOculto.formattedValue)
        assertFalse(deficitOculto.isDeficitHighlight)
    }

    // =========================================================================
    // SEC-04 — Neutralização de CSV Formula Injection
    // =========================================================================

    @Test
    fun `sanitizeCsvFormula neutraliza payloads de formula com prefixo aspa simples`() {
        assertEquals("'=1+1", sanitizeCsvFormula("=1+1"))
        assertEquals("'+cmd|' /C calc'!A0", sanitizeCsvFormula("+cmd|' /C calc'!A0"))
        assertEquals("'-SUM(A1:A2)", sanitizeCsvFormula("-SUM(A1:A2)"))
        assertEquals("'-1+1", sanitizeCsvFormula("-1+1"))
        assertEquals("'@SUM(1+1)", sanitizeCsvFormula("@SUM(1+1)"))
        assertEquals("'\t=1+1", sanitizeCsvFormula("\t=1+1"))
        assertEquals("'\r=1+1", sanitizeCsvFormula("\r=1+1"))
        assertEquals("'   =HYPERLINK(\"http://evil\")", sanitizeCsvFormula("   =HYPERLINK(\"http://evil\")"))
        assertEquals("'  +2+2", sanitizeCsvFormula("  +2+2"))
        assertEquals("'\u200B=1+1", sanitizeCsvFormula("\u200B=1+1"))
        assertEquals("Nota\r'=1+1", sanitizeCsvFormula("Nota\r=1+1"))
    }

    @Test
    fun `sanitizeCsvFormula preserva numeros negativos puros pt-BR e textos comuns`() {
        assertEquals("-120,50", sanitizeCsvFormula("-120,50"))
        assertEquals("-1.250,00", sanitizeCsvFormula("-1.250,00"))
        assertEquals("-100", sanitizeCsvFormula("-100"))
        assertEquals("Supermercado", sanitizeCsvFormula("Supermercado"))
        assertEquals("", sanitizeCsvFormula(""))
    }

    @Test
    fun `escapeCsvField aplica sanitizacao antes de encapsular delimitadores RFC 4180`() {
        assertEquals(
            "\"'=HYPERLINK(\"\"http://evil\"\";\"\"clique\"\")\"",
            escapeCsvField("=HYPERLINK(\"http://evil\";\"clique\")")
        )
        assertEquals("\"Café; Padaria\"", escapeCsvField("Café; Padaria"))
        assertEquals("\"Item \"\"A\"\"\"", escapeCsvField("Item \"A\""))
    }

    @Test
    fun `buildMonthCsv neutraliza nomes maliciosos em contas fixas e lancamentos`() {
        val ym = YearMonth.of(2026, 12)
        val state = FinanceUiState(
            isLoading = false,
            fixedBills = listOf(
                FixedBill(
                    id = "f1",
                    nome = "=HYPERLINK(\"https://evil.example\";\"Pagar\")",
                    categoria = "Outros",
                    valor = MoneyUtil.bd(150.0),
                    diaVencimento = 10,
                    formaPagamento = "PIX",
                    inicioYm = "2026-12"
                )
            ),
            transactions = listOf(
                TransactionItem(
                    id = "t1",
                    tipo = TransactionType.EXPENSE,
                    nome = "+cmd|' /C calc'!A0",
                    categoria = "Alimentação",
                    valor = MoneyUtil.bd(42.5),
                    dataIso = "2026-12-05",
                    formaPagamento = "PIX",
                    status = PaymentStatus.PAID_OR_RECEIVED
                )
            )
        )

        val csv = buildMonthCsv(anoMes = ym, state = state, hojeYm = ym)
        val lines = csv.trimStart('\uFEFF').lines().filter { it.isNotBlank() }

        assertEquals(3, lines.size)
        assertTrue(
            "Conta fixa maliciosa deve iniciar com aspa simples neutralizada: ${lines[1]}",
            lines[1].contains("\"'=HYPERLINK(\"\"https://evil.example\"\";\"\"Pagar\"\")\"")
        )
        assertTrue(
            "Lançamento malicioso deve iniciar com aspa simples neutralizada: ${lines[2]}",
            lines[2].contains(";'+cmd|' /C calc'!A0;")
        )
        assertTrue("Valor líquido negativo deve constar para despesa: ${lines[2]}", lines[2].contains(";-42,50;42,50"))
        assertTrue("Valor numérico deve permanecer intacto: ${lines[2]}", lines[2].endsWith(";42,50"))
    }
}
