package com.financasquinzenal.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

object FinanceTheme {
    val colors: FinanceColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFinanceColors.current

    val typography: FinanceTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalFinanceTypography.current
}

@Composable
fun FinancasQuinzenalDesignTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    themeMode: AppThemeMode = AppThemeController.mode,
    content: @Composable () -> Unit
) {
    val resolvedMode = resolveActiveThemeMode(themeMode, darkTheme)
    val financeColors = financeColorsFor(resolvedMode)
    val m3Colors = m3ColorSchemeFor(resolvedMode)
    CompositionLocalProvider(
        LocalFinanceColors provides financeColors,
        LocalFinanceTypography provides DefaultFinanceTypography
    ) {
        MaterialTheme(
            colorScheme = m3Colors,
            typography = AppM3Typography
        ) {
            BeatriceThemedContainer(
                visible = resolvedMode == AppThemeMode.BEATRICE,
                content = content
            )
        }
    }
}
