package com.financasquinzenal.app.domain.model

import java.text.Normalizer
import java.util.Locale
import kotlin.math.pow

data class BankPreset(
    val id: String,
    val displayName: String,
    val monogram: String,
    val containerColorHex: String,
    val contentColorHex: String,
    val accentColorHex: String? = null
)

data class CustomColorOption(
    val hex: String,
    val name: String,
    val contentHex: String
)

data class ResolvedCardVisualSpec(
    val preset: BankPreset,
    val containerColorHex: String,
    val contentColorHex: String,
    val accentColorHex: String?,
    val monogram: String,
    val isDarkContainer: Boolean
)

object BankPresetCatalog {
    val cardBrands: List<String> = listOf("Visa", "Mastercard", "Elo", "Amex", "Outra")

    val customColorPalette: List<CustomColorOption> = listOf(
        CustomColorOption("#1E293B", "Grafite", "#FFFFFF"),
        CustomColorOption("#A3E635", "Matcha", "#111111"),
        CustomColorOption("#FDE047", "Amarelo", "#111111"),
        CustomColorOption("#0F766E", "Petróleo", "#FFFFFF"),
        CustomColorOption("#4F46E5", "Índigo", "#FFFFFF"),
        CustomColorOption("#BE123C", "Rubi", "#FFFFFF"),
        CustomColorOption("#B45309", "Âmbar", "#FFFFFF"),
        CustomColorOption("#93C5FD", "Céu", "#111111"),
        CustomColorOption("#C4B5FD", "Lavanda", "#111111"),
        CustomColorOption("#27272A", "Carvão", "#FFFFFF")
    )

    val presets: List<BankPreset> = listOf(
        BankPreset("NUBANK", "Nubank", "NU", "#820AD1", "#FFFFFF"),
        BankPreset("PICPAY", "PicPay", "PP", "#11C76F", "#111111"),
        BankPreset("ITAU", "Itaú", "IT", "#EC7000", "#111111"),
        BankPreset("INTER", "Inter", "IN", "#FF7A00", "#111111"),
        BankPreset("BRADESCO", "Bradesco", "BR", "#CC092F", "#FFFFFF"),
        BankPreset("SANTANDER", "Santander", "ST", "#CC0000", "#FFFFFF"),
        BankPreset("BANCO_DO_BRASIL", "Banco do Brasil", "BB", "#F8D117", "#111111"),
        BankPreset("CAIXA", "Caixa", "CX", "#005CA9", "#FFFFFF"),
        BankPreset("C6", "C6 Bank", "C6", "#18181B", "#F4F5F2"),
        BankPreset("MERCADO_PAGO", "Mercado Pago", "MP", "#009EE3", "#111111"),
        BankPreset("PAGBANK", "PagBank", "PB", "#00A859", "#111111"),
        BankPreset("BTG", "BTG Pactual", "BT", "#001E62", "#FFFFFF"),
        BankPreset("BANCO_PAN", "Banco Pan", "PN", "#00A8E8", "#111111"),
        BankPreset("XP", "XP", "XP", "#111111", "#FACC15"),
        BankPreset("NEON", "Neon", "NE", "#00A4D3", "#111111"),
        BankPreset("RECARGAPAY", "RecargaPay", "RP", "#1D4ED8", "#FFFFFF"),
        BankPreset("SICOOB", "Sicoob", "SC", "#003641", "#FFFFFF"),
        BankPreset("SICREDI", "Sicredi", "SI", "#3FA110", "#111111"),
        BankPreset("CUSTOM", "Personalizado", "CC", "#1E293B", "#FFFFFF")
    )

    val customPreset: BankPreset = presets.last()

    private val presetByIdMap: Map<String, BankPreset> =
        presets.associateBy { it.id.uppercase(Locale.ROOT) }

    fun byId(id: String?): BankPreset {
        val clean = id?.trim().orEmpty().uppercase(Locale.ROOT)
        return presetByIdMap[clean] ?: customPreset
    }

    fun search(query: String): List<BankPreset> {
        val normalizedQuery = normalizeForSearch(query)
        if (normalizedQuery.isEmpty()) return presets
        val matches = presets.filter { preset ->
            preset.id != customPreset.id && (
                normalizeForSearch(preset.displayName).contains(normalizedQuery) ||
                    normalizeForSearch(preset.id).contains(normalizedQuery) ||
                    normalizeForSearch(preset.monogram).contains(normalizedQuery)
                )
        }
        return matches + customPreset
    }

    private fun normalizeForSearch(value: String): String {
        val decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase(Locale.ROOT)
    }

    fun isValidHex(hex: String?): Boolean {
        if (hex.isNullOrBlank()) return false
        val clean = hex.trim()
        return HEX_COLOR_REGEX.matches(clean)
    }

    fun relativeLuminance(hex: String): Double {
        val rgb = parseRgb(hex) ?: return 0.0
        fun channel(c: Int): Double {
            val s = c / 255.0
            return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(rgb.first) + 0.7152 * channel(rgb.second) + 0.0722 * channel(rgb.third)
    }

    fun contrastRatio(hexA: String, hexB: String): Double {
        val lumA = relativeLuminance(hexA)
        val lumB = relativeLuminance(hexB)
        val lighter = maxOf(lumA, lumB)
        val darker = minOf(lumA, lumB)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun bestContentColorHexFor(containerHex: String): String {
        val darkRatio = contrastRatio(containerHex, "#111111")
        val lightRatio = contrastRatio(containerHex, "#FFFFFF")
        return if (darkRatio >= lightRatio) "#111111" else "#FFFFFF"
    }

    fun isDarkCardColor(hex: String): Boolean = relativeLuminance(hex) < 0.08

    fun deriveMonogramFromName(name: String, fallback: String = "CC"): String {
        val words = name
            .trim()
            .split(Regex("\\s+"))
            .map { word -> word.filter { it.isLetterOrDigit() } }
            .filter { it.isNotEmpty() }
        return when {
            words.size >= 2 -> "${words[0].first()}${words[1].first()}".uppercase(Locale.ROOT)
            words.size == 1 -> words[0].take(2).uppercase(Locale.ROOT).ifEmpty { fallback }
            else -> fallback
        }
    }

    fun resolveCardVisualSpec(card: CreditCard): ResolvedCardVisualSpec {
        val preset = byId(card.bankPresetId)
        val isCustom = preset.id == customPreset.id
        val containerHex = if (isCustom && isValidHex(card.colorHex)) {
            card.colorHex.trim().uppercase(Locale.ROOT)
        } else {
            preset.containerColorHex
        }
        val contentHex = if (isCustom && isValidHex(card.colorHex)) {
            bestContentColorHexFor(containerHex)
        } else {
            preset.contentColorHex
        }
        val monogram = if (isCustom) {
            val cleanInitials = card.customInitials
                .trim()
                .filter { it.isLetterOrDigit() }
                .take(2)
                .uppercase(Locale.ROOT)
            when {
                cleanInitials.isNotEmpty() -> cleanInitials
                card.nome.isNotBlank() -> deriveMonogramFromName(card.nome, preset.monogram)
                else -> preset.monogram
            }
        } else {
            preset.monogram
        }
        return ResolvedCardVisualSpec(
            preset = preset,
            containerColorHex = containerHex,
            contentColorHex = contentHex,
            accentColorHex = preset.accentColorHex,
            monogram = monogram,
            isDarkContainer = isDarkCardColor(containerHex)
        )
    }

    private fun parseRgb(hex: String): Triple<Int, Int, Int>? {
        val clean = hex.trim().removePrefix("#")
        if (clean.length != 6) return null
        val r = clean.substring(0, 2).toIntOrNull(16) ?: return null
        val g = clean.substring(2, 4).toIntOrNull(16) ?: return null
        val b = clean.substring(4, 6).toIntOrNull(16) ?: return null
        return Triple(r, g, b)
    }

    private val HEX_COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")
}
