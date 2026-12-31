package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.notifications.ReminderScheduler
import com.financasquinzenal.app.ui.screens.ajustes.validateAjustesPaymentDays
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsAndRemindersAuditTest {

    @Test
    fun `validateAjustesPaymentDays valida modo unico e quinzenal corretamente`() {
        assertNull(validateAjustesPaymentDays(true, "5", "1", "15"))
        assertNull(validateAjustesPaymentDays(true, "31", "1", "15"))
        assertNotNull(validateAjustesPaymentDays(true, "", "1", "15"))
        assertNotNull(validateAjustesPaymentDays(true, "0", "1", "15"))
        assertNotNull(validateAjustesPaymentDays(true, "32", "1", "15"))

        assertNull(validateAjustesPaymentDays(false, "1", "5", "20"))
        assertNull(validateAjustesPaymentDays(false, "1", "1", "2"))

        val q2Um = validateAjustesPaymentDays(false, "1", "1", "1")
        assertNotNull(q2Um)
        assertTrue(q2Um!!.contains("a partir do dia 2"))

        val invertido = validateAjustesPaymentDays(false, "1", "20", "5")
        assertNotNull(invertido)
        assertTrue(invertido!!.contains("menor que o dia da 2ª parcela"))

        val iguais = validateAjustesPaymentDays(false, "1", "15", "15")
        assertNotNull(iguais)
        assertTrue(iguais!!.contains("menor que o dia da 2ª parcela"))

        val vazio = validateAjustesPaymentDays(false, "1", "", "20")
        assertNotNull(vazio)
        assertTrue(vazio!!.contains("entre 1 e 31"))
    }

    @Test
    fun `resolveDueCardInvoicesForReminder usa diaVencimento do cartao e separa multiplos cartoes`() {
        val hoje = LocalDate.of(2026, 12, 14)
        val nubank = CreditCard(
            id = "card-nubank",
            nome = "Nubank",
            diaFechamento = 8,
            diaVencimento = 15,
            isDefault = true
        )
        val inter = CreditCard(
            id = "card-inter",
            nome = "Inter",
            diaFechamento = 10,
            diaVencimento = 14,
            isDefault = false
        )
        val state = FinanceUiState(
            creditCards = listOf(nubank, inter),
            transactions = listOf(
                // faturaDia antigo (28) deve ser ignorado em favor de nubank.diaVencimento (15)
                TransactionItem(
                    id = "tx-nu",
                    tipo = TransactionType.EXPENSE,
                    nome = "Mercado",
                    categoria = "Alimentação",
                    valor = MoneyUtil.bd(200.0),
                    dataIso = "2026-12-01",
                    formaPagamento = "Crédito",
                    status = PaymentStatus.PENDING,
                    faturaYm = "2026-12",
                    faturaDia = 28,
                    cardId = "card-nubank"
                ),
                TransactionItem(
                    id = "tx-in",
                    tipo = TransactionType.EXPENSE,
                    nome = "Farmácia",
                    categoria = "Saúde",
                    valor = MoneyUtil.bd(120.0),
                    dataIso = "2026-12-02",
                    formaPagamento = "Crédito",
                    status = PaymentStatus.PENDING,
                    faturaYm = "2026-12",
                    faturaDia = 14,
                    cardId = "card-inter"
                )
            )
        )

        val due = ReminderScheduler.resolveDueCardInvoicesForReminder(
            state = state,
            hoje = hoje,
            antecedencia = 2
        )

        assertEquals(2, due.size)
        val dueNu = due.first { it.cardId == "card-nubank" }
        val dueIn = due.first { it.cardId == "card-inter" }

        assertEquals("Nubank", dueNu.cardName)
        assertEquals(MoneyUtil.bd(200.0), dueNu.total)
        assertEquals(1L, dueNu.diffDays)

        assertEquals("Inter", dueIn.cardName)
        assertEquals(MoneyUtil.bd(120.0), dueIn.total)
        assertEquals(0L, dueIn.diffDays)
    }

    @Test
    fun `buildReminderNotificationContent diferencia vence hoje atrasada e nomes de cartoes quando visivel`() {
        val bills = listOf(
            FixedBill("b-hoje", "Internet", "Moradia", MoneyUtil.bd(100.0), 14, "PIX"),
            FixedBill("b-atraso", "Energia", "Moradia", MoneyUtil.bd(180.0), 12, "PIX")
        )
        val invoices = listOf(
            ReminderScheduler.DueCardInvoiceReminderInfo("c1", "Nubank", MoneyUtil.bd(300.0), 0L),
            ReminderScheduler.DueCardInvoiceReminderInfo("c2", "Inter", MoneyUtil.bd(150.0), -1L)
        )
        val visible = ReminderScheduler.buildReminderNotificationContent(
            contasProximas = bills,
            faturaVencendo = true,
            totalFatura = MoneyUtil.bd(450.0),
            avisarSobraFimMes = false,
            saldoLivreAtual = MoneyUtil.ZERO,
            antecedencia = 2,
            settings = AppSettings(ocultarSaldos = false, biometricLockEnabled = false),
            dueBillDiffById = mapOf("b-hoje" to 0L, "b-atraso" to -2L),
            dueCardInvoices = invoices
        )
        assertTrue(visible.body.contains("Internet (vence hoje)"))
        assertTrue(visible.body.contains("Energia (vencida há 2d)"))
        assertTrue(visible.body.contains("Fatura Nubank (${MoneyUtil.formatBrl(MoneyUtil.bd(300.0))}) · hoje"))
        assertTrue(visible.body.contains("Fatura Inter (${MoneyUtil.formatBrl(MoneyUtil.bd(150.0))}) · vencida há 1d"))

        val privateContent = ReminderScheduler.buildReminderNotificationContent(
            contasProximas = bills,
            faturaVencendo = true,
            totalFatura = MoneyUtil.bd(450.0),
            avisarSobraFimMes = false,
            saldoLivreAtual = MoneyUtil.ZERO,
            antecedencia = 2,
            settings = AppSettings(ocultarSaldos = true, biometricLockEnabled = false),
            dueBillDiffById = mapOf("b-hoje" to 0L, "b-atraso" to -2L),
            dueCardInvoices = invoices
        )
        assertFalse(privateContent.body.contains("Nubank"))
        assertFalse(privateContent.body.contains("Inter"))
        assertFalse(privateContent.body.contains("Internet"))
        assertFalse(privateContent.body.contains("vence hoje"))
        assertFalse(privateContent.body.contains("vencida há"))
        assertFalse(privateContent.body.contains("R$"))
    }

    @Test
    fun `buildWidgetDailyDisplay exibe Sem teto sem alerta quando limite e zero e respeita privacidade`() {
        val semTeto = FinanceWidgetProvider.buildWidgetDailyDisplay(
            livreAmount = MoneyUtil.ZERO,
            activeLimit = MoneyUtil.ZERO,
            ocultar = false
        )
        assertEquals("Sem teto", semTeto.formattedValue)
        assertFalse(semTeto.isExhausted)

        val comFolga = FinanceWidgetProvider.buildWidgetDailyDisplay(
            livreAmount = MoneyUtil.bd(250.0),
            activeLimit = MoneyUtil.bd(1000.0),
            ocultar = false
        )
        assertEquals(MoneyUtil.formatBrl(MoneyUtil.bd(250.0)), comFolga.formattedValue)
        assertFalse(comFolga.isExhausted)

        val esgotado = FinanceWidgetProvider.buildWidgetDailyDisplay(
            livreAmount = MoneyUtil.ZERO,
            activeLimit = MoneyUtil.bd(1000.0),
            ocultar = false
        )
        assertEquals(MoneyUtil.formatBrl(MoneyUtil.ZERO), esgotado.formattedValue)
        assertTrue(esgotado.isExhausted)

        val oculto = FinanceWidgetProvider.buildWidgetDailyDisplay(
            livreAmount = MoneyUtil.ZERO,
            activeLimit = MoneyUtil.ZERO,
            ocultar = true
        )
        assertEquals("R$ ••••", oculto.formattedValue)
        assertFalse(oculto.isExhausted)
    }
}
