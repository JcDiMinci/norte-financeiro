package com.financasquinzenal.app

import com.financasquinzenal.app.domain.model.BankPresetCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.UNASSIGNED_CARD_FILTER_ID
import com.financasquinzenal.app.domain.rules.hasUnassignedCreditEntries
import com.financasquinzenal.app.domain.rules.resolveCreditFabTargetCardId
import java.math.BigDecimal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BankPresetAndNavTest {

    @Test
    fun `catalogo possui exatamente 19 presets com ids cores e monogramas esperados`() {
        assertEquals(19, BankPresetCatalog.presets.size)

        val expected = listOf(
            Triple("NUBANK", "#820AD1", "NU"),
            Triple("PICPAY", "#11C76F", "PP"),
            Triple("ITAU", "#EC7000", "IT"),
            Triple("INTER", "#FF7A00", "IN"),
            Triple("BRADESCO", "#CC092F", "BR"),
            Triple("SANTANDER", "#CC0000", "ST"),
            Triple("BANCO_DO_BRASIL", "#F8D117", "BB"),
            Triple("CAIXA", "#005CA9", "CX"),
            Triple("C6", "#18181B", "C6"),
            Triple("MERCADO_PAGO", "#009EE3", "MP"),
            Triple("PAGBANK", "#00A859", "PB"),
            Triple("BTG", "#001E62", "BT"),
            Triple("BANCO_PAN", "#00A8E8", "PN"),
            Triple("XP", "#111111", "XP"),
            Triple("NEON", "#00A4D3", "NE"),
            Triple("RECARGAPAY", "#1D4ED8", "RP"),
            Triple("SICOOB", "#003641", "SC"),
            Triple("SICREDI", "#3FA110", "SI"),
            Triple("CUSTOM", "#1E293B", "CC")
        )

        expected.forEach { (id, hex, monogram) ->
            val preset = BankPresetCatalog.byId(id)
            assertEquals(id, preset.id)
            assertEquals(hex, preset.containerColorHex)
            assertEquals(monogram, preset.monogram)
        }
    }

    @Test
    fun `todos os 19 presets e cores custom tem contraste WCAG minimo de 4_5 para 1`() {
        BankPresetCatalog.presets.forEach { preset ->
            val ratio = BankPresetCatalog.contrastRatio(preset.containerColorHex, preset.contentColorHex)
            assertTrue(
                "Preset ${preset.id} (${preset.containerColorHex} / ${preset.contentColorHex}) teve contraste $ratio < 4.5",
                ratio >= 4.5
            )
        }
        BankPresetCatalog.customColorPalette.forEach { option ->
            val ratio = BankPresetCatalog.contrastRatio(option.hex, option.contentHex)
            assertTrue(
                "Cor custom ${option.name} (${option.hex} / ${option.contentHex}) teve contraste $ratio < 4.5",
                ratio >= 4.5
            )
        }
    }

    @Test
    fun `id desconhecido ou vazio cai em CUSTOM e busca ignora acentos e caixa`() {
        assertEquals("CUSTOM", BankPresetCatalog.byId("BANCO_INEXISTENTE").id)
        assertEquals("CUSTOM", BankPresetCatalog.byId("").id)
        assertEquals("CUSTOM", BankPresetCatalog.byId(null).id)
        assertEquals("NUBANK", BankPresetCatalog.byId("nubank").id)

        val itauMatches = BankPresetCatalog.search("itau")
        assertTrue(itauMatches.any { it.id == "ITAU" })
        assertTrue(itauMatches.any { it.id == "CUSTOM" })

        val c6Matches = BankPresetCatalog.search("C6")
        assertTrue(c6Matches.any { it.id == "C6" })
    }

    @Test
    fun `resolveCardVisualSpec respeita preset cor custom e iniciais derivadas`() {
        val nubankCard = CreditCard(id = "c1", nome = "Meu Roxinho", bankPresetId = "NUBANK")
        val nubankSpec = BankPresetCatalog.resolveCardVisualSpec(nubankCard)
        assertEquals("#820AD1", nubankSpec.containerColorHex)
        assertEquals("#FFFFFF", nubankSpec.contentColorHex)
        assertEquals("NU", nubankSpec.monogram)
        assertFalse(nubankSpec.isDarkContainer)

        val c6Spec = BankPresetCatalog.resolveCardVisualSpec(CreditCard(id = "c2", nome = "C6", bankPresetId = "C6"))
        assertTrue(c6Spec.isDarkContainer)

        val customWithInitials = CreditCard(
            id = "c3",
            nome = "Cartão Loja",
            bankPresetId = "CUSTOM",
            colorHex = "#FDE047",
            customInitials = "cl"
        )
        val customSpec = BankPresetCatalog.resolveCardVisualSpec(customWithInitials)
        assertEquals("#FDE047", customSpec.containerColorHex)
        assertEquals("#111111", customSpec.contentColorHex)
        assertEquals("CL", customSpec.monogram)

        val customDerived = CreditCard(
            id = "c4",
            nome = "Banco Aleatório",
            bankPresetId = "UNKNOWN",
            colorHex = "#0F766E",
            customInitials = ""
        )
        val derivedSpec = BankPresetCatalog.resolveCardVisualSpec(customDerived)
        assertEquals("#0F766E", derivedSpec.containerColorHex)
        assertEquals("#FFFFFF", derivedSpec.contentColorHex)
        assertEquals("BA", derivedSpec.monogram)
    }

    @Test
    fun `resolveCreditFabTargetCardId trata zero cartoes selecionado Todos e ultimo cartao usado`() {
        val emptyState = FinanceUiState()
        assertNull(resolveCreditFabTargetCardId(null, emptyState))

        val cardA = CreditCard(id = "a", nome = "Nubank", isDefault = true)
        val cardB = CreditCard(id = "b", nome = "Inter", isDefault = false)
        val cardArch = CreditCard(id = "arch", nome = "Antigo", isArchived = true)

        val stateNoTxs = FinanceUiState(creditCards = listOf(cardA, cardB, cardArch))
        assertEquals("a", resolveCreditFabTargetCardId(null, stateNoTxs))
        assertEquals("b", resolveCreditFabTargetCardId("b", stateNoTxs))
        assertEquals("a", resolveCreditFabTargetCardId("arch", stateNoTxs))
        assertEquals("a", resolveCreditFabTargetCardId(UNASSIGNED_CARD_FILTER_ID, stateNoTxs))
        assertFalse(hasUnassignedCreditEntries(stateNoTxs))

        val stateWithRecentB = stateNoTxs.copy(
            transactions = listOf(
                TransactionItem(
                    id = "t1",
                    tipo = TransactionType.EXPENSE,
                    nome = "Café",
                    valor = BigDecimal("10.00"),
                    categoria = "Alimentação",
                    dataIso = "2026-12-01",
                    formaPagamento = "Crédito",
                    status = PaymentStatus.PENDING,
                    faturaYm = "2026-12",
                    cardId = "a"
                ),
                TransactionItem(
                    id = "t2",
                    tipo = TransactionType.EXPENSE,
                    nome = "Mercado",
                    valor = BigDecimal("90.00"),
                    categoria = "Alimentação",
                    dataIso = "2026-12-10",
                    formaPagamento = "Crédito",
                    status = PaymentStatus.PENDING,
                    faturaYm = "2026-12",
                    cardId = "b"
                )
            )
        )
        // Em Todos (null), usa o cartão ativo do lançamento de crédito mais recente ("b")
        assertEquals("b", resolveCreditFabTargetCardId(null, stateWithRecentB))
        // Quando um cartão específico está selecionado, respeita o selecionado ("a")
        assertEquals("a", resolveCreditFabTargetCardId("a", stateWithRecentB))

        // Lançamento sem cartão ativa hasUnassignedCreditEntries
        val stateWithOrphan = stateWithRecentB.copy(
            transactions = stateWithRecentB.transactions + TransactionItem(
                id = "t3",
                tipo = TransactionType.EXPENSE,
                nome = "Sem cartão",
                valor = BigDecimal("40.00"),
                categoria = "Outros",
                dataIso = "2026-12-11",
                formaPagamento = "Crédito",
                status = PaymentStatus.PENDING,
                faturaYm = "2026-12",
                cardId = "id-inexistente"
            )
        )
        assertTrue(hasUnassignedCreditEntries(stateWithOrphan))
    }
}
