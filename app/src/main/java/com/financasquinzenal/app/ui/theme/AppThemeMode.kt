package com.financasquinzenal.app.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val code: String, val label: String, val subtitle: String) {
    SISTEMA(
        code = "SISTEMA",
        label = "Sistema (Automático)",
        subtitle = "Abre em Claro ou Escuro conforme o Android"
    ),
    CLARO(
        code = "CLARO",
        label = "Claro",
        subtitle = "Superfícies claras e leitura diurna limpa"
    ),
    ESCURO(
        code = "ESCURO",
        label = "Escuro",
        subtitle = "Céu de entardecer em azul-marinho profundo"
    ),
    FISHMANS(
        code = "FISHMANS",
        label = "Fishmans",
        subtitle = "Céu de tarde azul-celeste, nuvens suaves e branco arejado"
    ),
    LARKS_TONGUES(
        code = "LARKS_TONGUES",
        label = "Lark's Tongues in Aspic",
        subtitle = "Marfim quente, moldura carmesim e sol dourado/celeste"
    ),
    BEATRICE(
        code = "BEATRICE",
        label = "Beatrice",
        subtitle = "Ouro luminoso da Bruxa Dourada com borboletas de ouro"
    );

    companion object {
        fun fromCode(raw: String?): AppThemeMode {
            val normalized = raw?.trim().orEmpty()
            return entries.find { it.code.equals(normalized, ignoreCase = true) } ?: SISTEMA
        }
    }
}

object AppThemeController {
    var mode by mutableStateOf(AppThemeMode.SISTEMA)
        private set

    fun selectMode(newMode: AppThemeMode) {
        mode = newMode
    }
}

val FishmansFinanceColors: FinanceColors = LightFinanceColors.copy(
        bg = Color(0xFFF2F8FD),
        card = Color(0xFFFFFFFF),
        card2 = Color(0xFFE7F1FB),
        line = Color(0xFFC8E0F4),
        ctl = Color(0xFF6B8CAE),
        tx = Color(0xFF14283D),
        tx2 = Color(0xFF4D6B88),
        primary = Color(0xFF216DB3),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD6ECFF),
        onPrimaryContainer = Color(0xFF0E3559),
        hero = Color(0xFFA9D6F5),
        onHero = Color(0xFF14283D),
        onHero2 = Color(0xFF294A6B),
        heroTrack = Color(0xFF14283D).copy(alpha = 0.16f),
        heroCellBg = Color.White.copy(alpha = 0.42f),
        receita = Color(0xFF0B7450),
        receitaTint = Color(0xFF0B7450).copy(alpha = 0.14f),
        despesa = Color(0xFFC23A4B),
        alerta = Color(0xFFA85A00),
        alertaBg = Color(0xFFFFF3DC),
        info = Color(0xFF494DC2),
        c1Alimentacao = Color(0xFFC9410B),
        c2Moradia = Color(0xFF1D5FD4),
        c3Educacao = Color(0xFF6E35D8),
        catTransporte = Color(0xFF0474A4),
        catSaude = Color(0xFF057B69),
        catLazer = Color(0xFF8A6804),
        catCompras = Color(0xFFAA4D75),
        c6Outros = Color(0xFF5B636E),
        heroGradientStart = Color(0xFFBFE2FB),
        heroGradientEnd = Color(0xFF8CC4EE),
        heroGlow = Color.White.copy(alpha = 0.55f),
        cardShadowTint = Color(0xFF14283D)
    )

val FishmansM3ColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF216DB3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD6ECFF),
    onPrimaryContainer = Color(0xFF0E3559),
    secondary = Color(0xFF216DB3),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD6ECFF),
    onSecondaryContainer = Color(0xFF0E3559),
    tertiary = Color(0xFF0B7450),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE7F1FB),
    onTertiaryContainer = Color(0xFF14283D),
    background = Color(0xFFF2F8FD),
    onBackground = Color(0xFF14283D),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14283D),
    surfaceVariant = Color(0xFFE7F1FB),
    onSurfaceVariant = Color(0xFF4D6B88),
    surfaceTint = Color(0xFF216DB3),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF2F8FD),
    surfaceContainer = Color(0xFFE7F1FB),
    surfaceContainerHigh = Color(0xFFE7F1FB),
    surfaceContainerHighest = Color(0xFFE7F1FB),
    outline = Color(0xFFC8E0F4),
    outlineVariant = Color(0xFFC8E0F4),
    inverseSurface = Color(0xFF14283D),
    inverseOnSurface = Color(0xFFF2F8FD),
    inversePrimary = Color(0xFF8CC8FA),
    error = Color(0xFFC23A4B),
    onError = Color.White
)

val LarksTonguesFinanceColors: FinanceColors = LightFinanceColors.copy(
        bg = Color(0xFFFBF7EC),
        card = Color(0xFFFFFDF7),
        card2 = Color(0xFFF3EAD6),
        line = Color(0xFFE2D6C1),
        ctl = Color(0xFF7D6B5D),
        tx = Color(0xFF241614),
        tx2 = Color(0xFF63463E),
        primary = Color(0xFF9E1F33),
        onPrimary = Color(0xFFFFFDF7),
        primaryContainer = Color(0xFFF9DCE1),
        onPrimaryContainer = Color(0xFF4D0C17),
        hero = Color(0xFF8C1B2D),
        onHero = Color(0xFFFFFDF7),
        onHero2 = Color(0xFFF5D6DB),
        heroTrack = Color(0xFFFFFDF7).copy(alpha = 0.20f),
        heroCellBg = Color(0xFFFFFDF7).copy(alpha = 0.14f),
        receita = Color(0xFF1E7350),
        receitaTint = Color(0xFF1E7350).copy(alpha = 0.14f),
        despesa = Color(0xFFB3261E),
        alerta = Color(0xFFA85C00),
        alertaBg = Color(0xFFFFF2D6),
        info = Color(0xFF1D6F9E),
        c1Alimentacao = Color(0xFFC4420B),
        c2Moradia = Color(0xFF9E1F33),
        c3Educacao = Color(0xFF6935D0),
        catTransporte = Color(0xFF0371A0),
        catSaude = Color(0xFF077867),
        catLazer = Color(0xFF866502),
        catCompras = Color(0xFFA74B73),
        c6Outros = Color(0xFF6B5850),
        heroGradientStart = Color(0xFF9F1D32),
        heroGradientEnd = Color(0xFF6B1020),
        heroGlow = Color(0xFFF4C553).copy(alpha = 0.24f),
        cardShadowTint = Color(0xFF3A1219)
    )

val LarksTonguesM3ColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF9E1F33),
    onPrimary = Color(0xFFFFFDF7),
    primaryContainer = Color(0xFFF9DCE1),
    onPrimaryContainer = Color(0xFF4D0C17),
    secondary = Color(0xFF9E1F33),
    onSecondary = Color(0xFFFFFDF7),
    secondaryContainer = Color(0xFFF9DCE1),
    onSecondaryContainer = Color(0xFF4D0C17),
    tertiary = Color(0xFF1D6F9E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF3EAD6),
    onTertiaryContainer = Color(0xFF241614),
    background = Color(0xFFFBF7EC),
    onBackground = Color(0xFF241614),
    surface = Color(0xFFFFFDF7),
    onSurface = Color(0xFF241614),
    surfaceVariant = Color(0xFFF3EAD6),
    onSurfaceVariant = Color(0xFF63463E),
    surfaceTint = Color(0xFF9E1F33),
    surfaceContainerLowest = Color(0xFFFFFDF7),
    surfaceContainerLow = Color(0xFFFBF7EC),
    surfaceContainer = Color(0xFFF3EAD6),
    surfaceContainerHigh = Color(0xFFF3EAD6),
    surfaceContainerHighest = Color(0xFFF3EAD6),
    outline = Color(0xFFCBBBA4),
    outlineVariant = Color(0xFFE2D6C1),
    inverseSurface = Color(0xFF241614),
    inverseOnSurface = Color(0xFFFBF7EC),
    inversePrimary = Color(0xFFF5A7B4),
    error = Color(0xFFB3261E),
    onError = Color.White
)

val BeatriceFinanceColors: FinanceColors = LightFinanceColors.copy(
        bg = Color(0xFFFDF8EA),
        card = Color(0xFFFFFDF6),
        card2 = Color(0xFFF6ECCE),
        line = Color(0xFFDDBB68),
        ctl = Color(0xFF9A772A),
        tx = Color(0xFF2B1E08),
        tx2 = Color(0xFF6D5527),
        primary = Color(0xFF8A5E00),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFFCE9B2),
        onPrimaryContainer = Color(0xFF3E2900),
        hero = Color(0xFFF1CA63),
        onHero = Color(0xFF241804),
        onHero2 = Color(0xFF4F380B),
        heroTrack = Color(0xFF241804).copy(alpha = 0.16f),
        heroCellBg = Color.White.copy(alpha = 0.48f),
        receita = Color(0xFF1D754F),
        receitaTint = Color(0xFF1D754F).copy(alpha = 0.14f),
        despesa = Color(0xFFA62639),
        alerta = Color(0xFF964E00),
        alertaBg = Color(0xFFFFF1D0),
        info = Color(0xFF5943A6),
        c1Alimentacao = Color(0xFFC6420A),
        c2Moradia = Color(0xFFA62639),
        c3Educacao = Color(0xFF654BB0),
        catTransporte = Color(0xFF0572A0),
        catSaude = Color(0xFF097968),
        catLazer = Color(0xFF876605),
        catCompras = Color(0xFFA84B74),
        c6Outros = Color(0xFF5B6572),
        heroGradientStart = Color(0xFFF6D472),
        heroGradientEnd = Color(0xFFDDA833),
        heroGlow = Color(0xFFFFF8DC).copy(alpha = 0.50f),
        cardShadowTint = Color(0xFF4A3408)
    )

val BeatriceM3ColorScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF8A5E00),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFCE9B2),
    onPrimaryContainer = Color(0xFF3E2900),
    secondary = Color(0xFF8A5E00),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFCE9B2),
    onSecondaryContainer = Color(0xFF3E2900),
    tertiary = Color(0xFF1D754F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFF6ECCE),
    onTertiaryContainer = Color(0xFF2B1E08),
    background = Color(0xFFFDF8EA),
    onBackground = Color(0xFF2B1E08),
    surface = Color(0xFFFFFDF6),
    onSurface = Color(0xFF2B1E08),
    surfaceVariant = Color(0xFFF6ECCE),
    onSurfaceVariant = Color(0xFF6D5527),
    surfaceTint = Color(0xFF8A5E00),
    surfaceContainerLowest = Color(0xFFFFFDF6),
    surfaceContainerLow = Color(0xFFFDF8EA),
    surfaceContainer = Color(0xFFF6ECCE),
    surfaceContainerHigh = Color(0xFFF6ECCE),
    surfaceContainerHighest = Color(0xFFF6ECCE),
    outline = Color(0xFFDDBB68),
    outlineVariant = Color(0xFFDDBB68),
    inverseSurface = Color(0xFF2B1E08),
    inverseOnSurface = Color(0xFFFDF8EA),
    inversePrimary = Color(0xFFF7CA59),
    error = Color(0xFFA62639),
    onError = Color.White
)

fun resolveActiveThemeMode(selectedMode: AppThemeMode, isSystemDark: Boolean): AppThemeMode {
    return when (selectedMode) {
        AppThemeMode.SISTEMA -> if (isSystemDark) AppThemeMode.ESCURO else AppThemeMode.CLARO
        else -> selectedMode
    }
}

fun financeColorsFor(resolvedMode: AppThemeMode): FinanceColors = when (resolvedMode) {
    AppThemeMode.CLARO -> LightFinanceColors
    AppThemeMode.ESCURO -> DarkFinanceColors
    AppThemeMode.FISHMANS -> FishmansFinanceColors
    AppThemeMode.LARKS_TONGUES -> LarksTonguesFinanceColors
    AppThemeMode.BEATRICE -> BeatriceFinanceColors
    AppThemeMode.SISTEMA -> DarkFinanceColors
}

fun m3ColorSchemeFor(resolvedMode: AppThemeMode): ColorScheme = when (resolvedMode) {
    AppThemeMode.CLARO -> LightM3ColorScheme
    AppThemeMode.ESCURO -> DarkM3ColorScheme
    AppThemeMode.FISHMANS -> FishmansM3ColorScheme
    AppThemeMode.LARKS_TONGUES -> LarksTonguesM3ColorScheme
    AppThemeMode.BEATRICE -> BeatriceM3ColorScheme
    AppThemeMode.SISTEMA -> DarkM3ColorScheme
}

// ============================================================================
// ORNAMENTOS DE BORBOLETAS DOURADAS (TEMA BEATRICE)
// ============================================================================

@Composable
fun BeatriceGoldenButterfliesOverlay(
    modifier: Modifier = Modifier,
    visible: Boolean = AppThemeController.mode == AppThemeMode.BEATRICE
) {
    if (!visible) return

    val goldBright = Color(0xFFF7C948)
    val goldDeep = Color(0xFFC88A14)
    val goldGlow = Color(0xFFFFE58F)

    Canvas(modifier = modifier.fillMaxSize()) {
        val motes = listOf(
            Triple(0.14f, 0.12f, 5.dp.toPx()),
            Triple(0.86f, 0.09f, 6.dp.toPx()),
            Triple(0.78f, 0.24f, 4.dp.toPx()),
            Triple(0.10f, 0.42f, 4.5.dp.toPx()),
            Triple(0.91f, 0.56f, 5.5.dp.toPx()),
            Triple(0.18f, 0.78f, 4.dp.toPx()),
            Triple(0.84f, 0.85f, 6.dp.toPx())
        )
        motes.forEach { (fx, fy, radius) ->
            val center = Offset(size.width * fx, size.height * fy)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(goldGlow.copy(alpha = 0.28f), Color.Transparent),
                    center = center,
                    radius = radius * 2.4f
                ),
                radius = radius * 2.4f,
                center = center
            )
            drawCircle(
                color = goldBright.copy(alpha = 0.34f),
                radius = radius * 0.45f,
                center = center
            )
        }

        drawGoldenButterfly(
            center = Offset(size.width * 0.96f, size.height * 0.045f),
            wingSpan = 22.dp.toPx(),
            angleDegrees = -22f,
            fillColor = goldBright.copy(alpha = 0.10f),
            strokeColor = goldDeep.copy(alpha = 0.20f),
            glowColor = goldGlow.copy(alpha = 0.12f)
        )
        drawGoldenButterfly(
            center = Offset(size.width * 0.04f, size.height * 0.44f),
            wingSpan = 18.dp.toPx(),
            angleDegrees = 18f,
            fillColor = goldBright.copy(alpha = 0.10f),
            strokeColor = goldDeep.copy(alpha = 0.20f),
            glowColor = goldGlow.copy(alpha = 0.12f)
        )
        drawGoldenButterfly(
            center = Offset(size.width * 0.96f, size.height * 0.62f),
            wingSpan = 16.dp.toPx(),
            angleDegrees = -14f,
            fillColor = goldBright.copy(alpha = 0.10f),
            strokeColor = goldDeep.copy(alpha = 0.20f),
            glowColor = goldGlow.copy(alpha = 0.12f)
        )
        drawGoldenButterfly(
            center = Offset(size.width * 0.05f, size.height * 0.88f),
            wingSpan = 20.dp.toPx(),
            angleDegrees = 26f,
            fillColor = goldBright.copy(alpha = 0.10f),
            strokeColor = goldDeep.copy(alpha = 0.20f),
            glowColor = goldGlow.copy(alpha = 0.12f)
        )
    }
}

private fun DrawScope.drawGoldenButterfly(
    center: Offset,
    wingSpan: Float,
    angleDegrees: Float,
    fillColor: Color,
    strokeColor: Color,
    glowColor: Color
) {
    val half = wingSpan / 2f
    rotate(degrees = angleDegrees, pivot = center) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(glowColor, Color.Transparent),
                center = center,
                radius = wingSpan * 0.95f
            ),
            radius = wingSpan * 0.95f,
            center = center
        )

        val leftUpper = Path().apply {
            moveTo(center.x, center.y - half * 0.08f)
            cubicTo(
                center.x - half * 0.45f, center.y - half * 0.92f,
                center.x - half * 1.15f, center.y - half * 0.68f,
                center.x - half * 0.88f, center.y + half * 0.04f
            )
            cubicTo(
                center.x - half * 0.58f, center.y + half * 0.20f,
                center.x - half * 0.22f, center.y + half * 0.12f,
                center.x, center.y + half * 0.06f
            )
            close()
        }

        val leftLower = Path().apply {
            moveTo(center.x, center.y + half * 0.06f)
            cubicTo(
                center.x - half * 0.32f, center.y + half * 0.16f,
                center.x - half * 0.78f, center.y + half * 0.36f,
                center.x - half * 0.54f, center.y + half * 0.78f
            )
            cubicTo(
                center.x - half * 0.28f, center.y + half * 0.92f,
                center.x - half * 0.10f, center.y + half * 0.52f,
                center.x, center.y + half * 0.24f
            )
            close()
        }

        val rightUpper = Path().apply {
            moveTo(center.x, center.y - half * 0.08f)
            cubicTo(
                center.x + half * 0.45f, center.y - half * 0.92f,
                center.x + half * 1.15f, center.y - half * 0.68f,
                center.x + half * 0.88f, center.y + half * 0.04f
            )
            cubicTo(
                center.x + half * 0.58f, center.y + half * 0.20f,
                center.x + half * 0.22f, center.y + half * 0.12f,
                center.x, center.y + half * 0.06f
            )
            close()
        }

        val rightLower = Path().apply {
            moveTo(center.x, center.y + half * 0.06f)
            cubicTo(
                center.x + half * 0.32f, center.y + half * 0.16f,
                center.x + half * 0.78f, center.y + half * 0.36f,
                center.x + half * 0.54f, center.y + half * 0.78f
            )
            cubicTo(
                center.x + half * 0.28f, center.y + half * 0.92f,
                center.x + half * 0.10f, center.y + half * 0.52f,
                center.x, center.y + half * 0.24f
            )
            close()
        }

        listOf(leftUpper, leftLower, rightUpper, rightLower).forEach { wing ->
            drawPath(path = wing, color = fillColor)
            drawPath(
                path = wing,
                color = strokeColor,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2.dp.toPx())
            )
        }

        drawLine(
            color = strokeColor,
            start = Offset(center.x, center.y - half * 0.22f),
            end = Offset(center.x, center.y + half * 0.34f),
            strokeWidth = 1.5.dp.toPx()
        )
    }
}

@Composable
fun BeatriceThemedContainer(
    modifier: Modifier = Modifier,
    visible: Boolean = AppThemeController.mode == AppThemeMode.BEATRICE,
    content: @Composable () -> Unit
) {
    Box(modifier = modifier) {
        content()
        BeatriceGoldenButterfliesOverlay(visible = visible)
    }
}