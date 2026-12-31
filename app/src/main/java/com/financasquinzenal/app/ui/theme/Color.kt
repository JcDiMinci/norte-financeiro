package com.financasquinzenal.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.financasquinzenal.app.domain.model.CategoryKey

// Tokens Tema Escuro (Obsidian Midnight & Glacier Sky — Editorial v2)
private val DarkBg = Color(0xFF080D14)
private val DarkCard = Color(0xFF101824)
private val DarkCard2 = Color(0xFF172233)
private val DarkLine = Color(0xFF223247)
private val DarkCtl = Color(0xFF637B96)
private val DarkTx = Color(0xFFF0F5FA)
private val DarkTx2 = Color(0xFF93AAC4)
private val DarkPrimary = Color(0xFF7BC4F8)
private val DarkOnPrimary = Color(0xFF071D33)
private val DarkPrimaryContainer = Color(0xFF163454)
private val DarkOnPrimaryContainer = Color(0xFFD8EEFF)
private val DarkHero = Color(0xFF122740)
private val DarkHeroStart = Color(0xFF153254)
private val DarkHeroEnd = Color(0xFF0C1A2D)
private val DarkHeroGlow = Color(0xFF7BC4F8).copy(alpha = 0.22f)
private val DarkOnHero = Color(0xFFF0F5FA)
private val DarkOnHero2 = Color(0xFFBAD5F0)
private val DarkReceita = Color(0xFF5EE0A3)
private val DarkDespesa = Color(0xFFFF7D95)
private val DarkAlerta = Color(0xFFF7C95C)
private val DarkAlertaBg = Color(0xFF282110)
private val DarkInfo = Color(0xFFA6A8FF)

// Tokens Tema Claro (Alabaster & Deep Pine — Editorial v2)
private val LightBg = Color(0xFFF6F7F5)
private val LightCard = Color(0xFFFFFFFF)
private val LightCard2 = Color(0xFFF0F3F1)
private val LightLine = Color(0xFFE3E8E5)
private val LightCtl = Color(0xFF7B8781)
private val LightTx = Color(0xFF0E1512)
private val LightTx2 = Color(0xFF56645E)
private val LightPrimary = Color(0xFF0A5C36)
private val LightOnPrimary = Color(0xFFFFFFFF)
private val LightPrimaryContainer = Color(0xFFE0F4EA)
private val LightOnPrimaryContainer = Color(0xFF063B22)
private val LightHero = Color(0xFF0C2A21)
private val LightHeroStart = Color(0xFF0B221B)
private val LightHeroEnd = Color(0xFF105239)
private val LightHeroGlow = Color(0xFF34D399).copy(alpha = 0.22f)
private val LightOnHero = Color(0xFFF7FBF9)
private val LightOnHero2 = Color(0xFFBBDCD0)
private val LightReceita = Color(0xFF0A6E3F)
private val LightDespesa = Color(0xFFC42836)
private val LightAlerta = Color(0xFFA64B00)
private val LightAlertaBg = Color(0xFFFFF4DE)
private val LightInfo = Color(0xFF1B57B8)

@Immutable
data class FinanceColors(
    val bg: Color,
    val card: Color,
    val card2: Color,
    val line: Color,
    val ctl: Color,
    val tx: Color,
    val tx2: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val hero: Color,
    val onHero: Color,
    val onHero2: Color,
    val heroTrack: Color,
    val heroCellBg: Color,
    val receita: Color,
    val receitaTint: Color,
    val despesa: Color,
    val onDespesa: Color = if (despesa.luminance() > 0.35f) Color(0xFF3B0712) else Color.White,
    val alerta: Color,
    val alertaBg: Color,
    val info: Color,
    val c1Alimentacao: Color,
    val c2Moradia: Color,
    val c3Educacao: Color,
    val catTransporte: Color,
    val catSaude: Color,
    val catLazer: Color,
    val catCompras: Color,
    val c6Outros: Color,
    val categoryTintAlpha: Float = if (bg.luminance() < 0.5f) 0.16f else 0.12f,
    val heroGradientStart: Color = hero,
    val heroGradientEnd: Color = hero,
    val heroGlow: Color = onHero.copy(alpha = 0.16f),
    val cardShadowTint: Color = if (bg.luminance() < 0.5f) Color.Black else Color(0xFF0E1B16)
) {
    val background: Color get() = bg
    val surface: Color get() = card
    val surfaceVariant: Color get() = card2
    val cardBorder: Color get() = line
    val cardSecondary: Color get() = card2
    val control: Color get() = ctl
    val textPrimary: Color get() = tx
    val textSecondary: Color get() = tx2
    val income: Color get() = receita
    val expense: Color get() = despesa
    val onExpense: Color get() = onDespesa
    val alert: Color get() = alerta
    val alertContainer: Color get() = alertaBg
    val isDark: Boolean get() = bg.luminance() < 0.5f

    fun categoryTint(key: CategoryKey): Color = when (key) {
        CategoryKey.MORADIA,
        CategoryKey.EDUCACAO,
        CategoryKey.ASSINATURAS_FIXAS -> tx2
        CategoryKey.ALIMENTACAO,
        CategoryKey.CAFE,
        CategoryKey.COMBUSTIVEL -> c1Alimentacao
        CategoryKey.TRANSPORTE,
        CategoryKey.VEICULO,
        CategoryKey.VIAGEM -> catTransporte
        CategoryKey.SAUDE,
        CategoryKey.ACADEMIA -> catSaude
        CategoryKey.TRABALHO,
        CategoryKey.TECNOLOGIA -> c2Moradia
        CategoryKey.LAZER,
        CategoryKey.PET,
        CategoryKey.MANUTENCAO -> catLazer
        CategoryKey.JOGOS,
        CategoryKey.ROUPAS -> c3Educacao
        CategoryKey.COMPRAS,
        CategoryKey.FAMILIA,
        CategoryKey.BELEZA,
        CategoryKey.PRESENTES -> catCompras
        CategoryKey.OUTROS,
        CategoryKey.IMPOSTOS -> c6Outros
        CategoryKey.META -> info
        CategoryKey.RECEITA -> receita
    }

    fun categoryChartColor(key: CategoryKey): Color = when (key) {
        CategoryKey.MORADIA -> c2Moradia
        CategoryKey.EDUCACAO -> c3Educacao
        CategoryKey.ASSINATURAS_FIXAS -> catLazer
        else -> categoryTint(key)
    }
}

val DarkFinanceColors = FinanceColors(
    bg = DarkBg,
    card = DarkCard,
    card2 = DarkCard2,
    line = DarkLine,
    ctl = DarkCtl,
    tx = DarkTx,
    tx2 = DarkTx2,
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    hero = DarkHero,
    onHero = DarkOnHero,
    onHero2 = DarkOnHero2,
    heroTrack = Color.White.copy(alpha = 0.22f),
    heroCellBg = Color.White.copy(alpha = 0.10f),
    receita = DarkReceita,
    receitaTint = DarkReceita.copy(alpha = 0.14f),
    despesa = DarkDespesa,
    alerta = DarkAlerta,
    alertaBg = DarkAlertaBg,
    info = DarkInfo,
    c1Alimentacao = Color(0xFFFF8A5B),
    c2Moradia = Color(0xFF7AA2FF),
    c3Educacao = Color(0xFFB79BFF),
    catTransporte = Color(0xFF5BC0F8),
    catSaude = Color(0xFF3FD0B5),
    catLazer = Color(0xFFFFD166),
    catCompras = Color(0xFFF58FB8),
    c6Outros = Color(0xFF9AA8B8),
    categoryTintAlpha = 0.16f,
    heroGradientStart = DarkHeroStart,
    heroGradientEnd = DarkHeroEnd,
    heroGlow = DarkHeroGlow,
    cardShadowTint = Color.Black
)

val LightFinanceColors = FinanceColors(
    bg = LightBg,
    card = LightCard,
    card2 = LightCard2,
    line = LightLine,
    ctl = LightCtl,
    tx = LightTx,
    tx2 = LightTx2,
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    hero = LightHero,
    onHero = LightOnHero,
    onHero2 = LightOnHero2,
    heroTrack = Color.White.copy(alpha = 0.22f),
    heroCellBg = Color.White.copy(alpha = 0.10f),
    receita = LightReceita,
    receitaTint = LightReceita.copy(alpha = 0.14f),
    despesa = LightDespesa,
    alerta = LightAlerta,
    alertaBg = LightAlertaBg,
    info = LightInfo,
    c1Alimentacao = Color(0xFFD9480F),
    c2Moradia = Color(0xFF2563EB),
    c3Educacao = Color(0xFF7C3AED),
    catTransporte = Color(0xFF007EB2),
    catSaude = Color(0xFF008673),
    catLazer = Color(0xFF967100),
    catCompras = Color(0xFFB6567F),
    c6Outros = Color(0xFF64748B),
    categoryTintAlpha = 0.12f,
    heroGradientStart = LightHeroStart,
    heroGradientEnd = LightHeroEnd,
    heroGlow = LightHeroGlow,
    cardShadowTint = Color(0xFF0B1F17)
)

val DarkM3ColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkPrimary,
    onSecondary = DarkOnPrimary,
    secondaryContainer = DarkPrimaryContainer,
    onSecondaryContainer = DarkOnPrimaryContainer,
    tertiary = DarkReceita,
    onTertiary = Color(0xFF06291A),
    tertiaryContainer = DarkCard2,
    onTertiaryContainer = DarkTx,
    background = DarkBg,
    onBackground = DarkTx,
    surface = DarkCard,
    onSurface = DarkTx,
    surfaceVariant = DarkCard2,
    onSurfaceVariant = DarkTx2,
    surfaceTint = DarkPrimary,
    surfaceContainerLowest = DarkBg,
    surfaceContainerLow = DarkCard,
    surfaceContainer = DarkCard,
    surfaceContainerHigh = DarkCard2,
    surfaceContainerHighest = DarkCard2,
    outline = DarkLine,
    outlineVariant = DarkLine,
    inverseSurface = DarkTx,
    inverseOnSurface = DarkBg,
    inversePrimary = Color(0xFF14568A),
    error = DarkDespesa,
    onError = DarkFinanceColors.onDespesa
)

val LightM3ColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightPrimary,
    onSecondary = LightOnPrimary,
    secondaryContainer = LightPrimaryContainer,
    onSecondaryContainer = LightOnPrimaryContainer,
    tertiary = LightInfo,
    onTertiary = Color.White,
    tertiaryContainer = LightCard2,
    onTertiaryContainer = LightTx,
    background = LightBg,
    onBackground = LightTx,
    surface = LightCard,
    onSurface = LightTx,
    surfaceVariant = LightCard2,
    onSurfaceVariant = LightTx2,
    surfaceTint = LightPrimary,
    surfaceContainerLowest = LightCard,
    surfaceContainerLow = LightBg,
    surfaceContainer = LightCard2,
    surfaceContainerHigh = LightCard2,
    surfaceContainerHighest = LightCard2,
    outline = LightLine,
    outlineVariant = LightLine,
    inverseSurface = Color(0xFF17261E),
    inverseOnSurface = Color(0xFFF2F7F4),
    inversePrimary = Color(0xFF7CE0A8),
    error = LightDespesa,
    onError = LightFinanceColors.onDespesa
)

val LocalFinanceColors = staticCompositionLocalOf { DarkFinanceColors }