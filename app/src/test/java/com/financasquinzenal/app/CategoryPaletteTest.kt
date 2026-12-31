package com.financasquinzenal.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.financasquinzenal.app.domain.model.CategoryKey
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryPaletteTest {

    private data class NamedPalette(
        val name: String,
        val colors: FinanceColors
    )

    private data class NamedCategory(
        val key: CategoryKey,
        val label: String,
        val isNewColor: Boolean
    )

    private val palettes: List<NamedPalette> = listOf(
        NamedPalette("Escuro", DarkFinanceColors),
        NamedPalette("Claro", LightFinanceColors),
        NamedPalette("Fishmans", FishmansFinanceColors),
        NamedPalette("LarksTongues", LarksTonguesFinanceColors),
        NamedPalette("Beatrice", BeatriceFinanceColors)
    )

    private val categories = listOf(
        NamedCategory(CategoryKey.ALIMENTACAO, "Alimentação", isNewColor = false),
        NamedCategory(CategoryKey.TRANSPORTE, "Transporte", isNewColor = true),
        NamedCategory(CategoryKey.SAUDE, "Saúde", isNewColor = true),
        NamedCategory(CategoryKey.LAZER, "Lazer", isNewColor = true),
        NamedCategory(CategoryKey.COMPRAS, "Compras", isNewColor = true),
        NamedCategory(CategoryKey.OUTROS, "Outros", isNewColor = false)
    )

    @Test
    fun verificacao1_temaEscuroValoresExatosDoMockup() {
        val escuro = DarkFinanceColors
        assertEquals(
            "Tema Escuro / Transporte: cor difere do valor exato do mockup",
            Color(0xFF5BC0F8),
            escuro.catTransporte
        )
        assertEquals(
            "Tema Escuro / Saúde: cor difere do valor exato do mockup",
            Color(0xFF3FD0B5),
            escuro.catSaude
        )
        assertEquals(
            "Tema Escuro / Lazer: cor difere do valor exato do mockup",
            Color(0xFFFFD166),
            escuro.catLazer
        )
        assertEquals(
            "Tema Escuro / Compras: cor difere do valor exato do mockup",
            Color(0xFFF58FB8),
            escuro.catCompras
        )
    }

    @Test
    fun verificacao2_matizPreservadoNasOutrasPaletas() {
        val escuro = DarkFinanceColors
        val novasCategorias = categories.filter { it.isNewColor }

        for (paleta in palettes.filter { it.name != "Escuro" }) {
            for (cat in novasCategorias) {
                val hueEscuro = hueDegrees(escuro.categoryTint(cat.key))
                val hueAtual = hueDegrees(paleta.colors.categoryTint(cat.key))
                val diferenca = circularHueDiffDegrees(hueAtual, hueEscuro)
                assertTrue(
                    String.format(
                        Locale.US,
                        "Tema %s / %s: matiz OKLCH desviou %.2f° (máximo permitido: 2.00°; Escuro=%.2f°, %s=%.2f°)",
                        paleta.name,
                        cat.label,
                        diferenca,
                        hueEscuro,
                        paleta.name,
                        hueAtual
                    ),
                    diferenca <= 2.0
                )
            }
        }
    }

    @Test
    fun verificacao3_contrasteNoCard() {
        for (paleta in palettes) {
            for (cat in categories) {
                val tint = paleta.colors.categoryTint(cat.key)
                val ratio = contrast(tint, paleta.colors.card)
                val minimo = if (cat.isNewColor) 4.5 else 3.0
                assertTrue(
                    String.format(
                        Locale.US,
                        "Tema %s / %s: contraste no card = %.2f (mínimo exigido: %.1f)",
                        paleta.name,
                        cat.label,
                        ratio,
                        minimo
                    ),
                    ratio >= minimo
                )
            }
        }
    }

    @Test
    fun verificacao4_contrasteNoFundoDoBadge() {
        for (paleta in palettes) {
            for (cat in categories) {
                val tint = paleta.colors.categoryTint(cat.key)
                val badgeBg = tint.copy(alpha = paleta.colors.categoryTintAlpha)
                    .compositeOver(paleta.colors.card)
                val ratio = contrast(tint, badgeBg)
                assertTrue(
                    String.format(
                        Locale.US,
                        "Tema %s / %s: contraste no fundo do badge = %.2f (mínimo exigido: 3.0)",
                        paleta.name,
                        cat.label,
                        ratio
                    ),
                    ratio >= 3.0
                )
            }
        }
    }

    @Test
    fun verificacao5_distanciaEntreCategorias() {
        for (paleta in palettes) {
            for (i in categories.indices) {
                for (j in i + 1 until categories.size) {
                    val catA = categories[i]
                    val catB = categories[j]
                    val de = deltaE(
                        paleta.colors.categoryTint(catA.key),
                        paleta.colors.categoryTint(catB.key)
                    )
                    assertTrue(
                        String.format(
                            Locale.US,
                            "Tema %s / %s vs %s: ΔE = %.2f (mínimo exigido: 7.5)",
                            paleta.name,
                            catA.label,
                            catB.label,
                            de
                        ),
                        de >= 7.5
                    )
                }
            }
        }
    }

    @Test
    fun verificacao6_distanciaContraTokensSemanticosApenasImprime() {
        for (paleta in palettes) {
            val tokensSemanticos = listOf(
                "primary" to paleta.colors.primary,
                "receita" to paleta.colors.receita,
                "despesa" to paleta.colors.despesa,
                "alerta" to paleta.colors.alerta,
                "info" to paleta.colors.info
            )
            for (cat in categories) {
                val tint = paleta.colors.categoryTint(cat.key)
                val maisProximo = tokensSemanticos.minBy { (_, tokenColor) ->
                    deltaE(tint, tokenColor)
                }
                val menorDeltaE = deltaE(tint, maisProximo.second)
                println(
                    String.format(
                        Locale.US,
                        "%s/%s → %s: %.2f",
                        paleta.name,
                        cat.label,
                        maisProximo.first,
                        menorDeltaE
                    )
                )
            }
        }
    }

    @Test
    fun verificacao7_larksTonguesTokensPropriosEContrasteHero() {
        val larks = palettes.first { it.name == "LarksTongues" }.colors
        val claro = LightFinanceColors

        assertTrue("LarksTongues deve definir hero próprio (não herdar verde padrão)", larks.hero != claro.hero)
        assertTrue("LarksTongues deve definir primaryContainer próprio", larks.primaryContainer != claro.primaryContainer)
        assertTrue("LarksTongues deve definir onPrimaryContainer próprio", larks.onPrimaryContainer != claro.onPrimaryContainer)
        assertTrue("LarksTongues deve definir ctl próprio", larks.ctl != claro.ctl)

        val heroContrast = contrast(larks.onHero, larks.hero)
        assertTrue(
            String.format(Locale.US, "LarksTongues onHero/hero contraste = %.2f (mínimo 4.5)", heroContrast),
            heroContrast >= 4.5
        )
        val containerContrast = contrast(larks.onPrimaryContainer, larks.primaryContainer)
        assertTrue(
            String.format(
                Locale.US,
                "LarksTongues onPrimaryContainer/primaryContainer contraste = %.2f (mínimo 4.5)",
                containerContrast
            ),
            containerContrast >= 4.5
        )
    }

    @Test
    fun verificacao8_contrasteWcagAATokensSemanticosEmTodasAsPaletas() {
        for (p in palettes) {
            val c = p.colors
            val pairs = listOf(
                "onPrimary/primary" to (c.onPrimary to c.primary),
                "primary/card" to (c.primary to c.card),
                "onExpense/expense" to (c.onExpense to c.expense),
                "alerta/alertaBg" to (c.alerta to c.alertaBg),
                "tx/card" to (c.tx to c.card),
                "tx2/card" to (c.tx2 to c.card),
                "onHero/hero" to (c.onHero to c.hero)
            )
            for ((label, pair) in pairs) {
                val ratio = contrast(pair.first, pair.second)
                assertTrue(
                    String.format(Locale.US, "[%s] %s contraste = %.2f (mínimo 4.5)", p.name, label, ratio),
                    ratio >= 4.5
                )
            }
        }
    }

    private fun circularHueDiffDegrees(a: Double, b: Double): Double {
        val raw = ((a - b + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        return kotlin.math.abs(raw)
    }
}

private fun lin(c: Float): Double {
    val x = c.toDouble()
    return if (x <= 0.04045) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
}

private fun oklab(c: Color): DoubleArray {
    val r = lin(c.red)
    val g = lin(c.green)
    val b = lin(c.blue)
    val l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
    val m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
    val s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b
    val l1 = Math.cbrt(l)
    val m1 = Math.cbrt(m)
    val s1 = Math.cbrt(s)
    return doubleArrayOf(
        0.2104542553 * l1 + 0.7936177850 * m1 - 0.0040720468 * s1,
        1.9779984951 * l1 - 2.4285922050 * m1 + 0.4505937099 * s1,
        0.0259040371 * l1 + 0.7827717662 * m1 - 0.8086757660 * s1
    )
}

/** ΔE = 100 × distância euclidiana em OKLab. */
fun deltaE(a: Color, b: Color): Double {
    val x = oklab(a)
    val y = oklab(b)
    return 100.0 * Math.sqrt((0..2).sumOf { i -> (x[i] - y[i]).let { it * it } })
}

fun hueDegrees(c: Color): Double {
    val o = oklab(c)
    return (Math.toDegrees(Math.atan2(o[2], o[1])) + 360.0) % 360.0
}

fun contrast(a: Color, b: Color): Double {
    val la = a.luminance().toDouble()
    val lb = b.luminance().toDouble()
    return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
}