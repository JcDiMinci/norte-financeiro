package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import com.financasquinzenal.app.ui.theme.AppThemeMode
import com.financasquinzenal.app.ui.theme.FinancasQuinzenalDesignTheme
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal

internal class AppThemePreviewProvider : PreviewParameterProvider<AppThemeMode> {
    override val values: Sequence<AppThemeMode> = sequenceOf(
        AppThemeMode.ESCURO,
        AppThemeMode.CLARO,
        AppThemeMode.FISHMANS,
        AppThemeMode.LARKS_TONGUES,
        AppThemeMode.BEATRICE
    )
}

@Preview(showBackground = true, name = "Componentes Base · Temas")
@Preview(showBackground = true, fontScale = 1.5f, name = "Componentes Base · Fonte 1.5x")
@Composable
private fun CoreComponentsPreview(
    @PreviewParameter(AppThemePreviewProvider::class) themeMode: AppThemeMode
) {
    FinancasQuinzenalDesignTheme(
        darkTheme = themeMode == AppThemeMode.ESCURO,
        themeMode = themeMode
    ) {
        Surface(color = FinanceTheme.colors.bg) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CleanCard {
                    Text(
                        text = "Resumo · ${themeMode.label}",
                        style = FinanceTheme.typography.sectionTitle,
                        color = FinanceTheme.colors.textPrimary
                    )
                    DistributionRow(
                        label = "Despesas diárias planejadas",
                        valor = BigDecimal("1450.00"),
                        ocultar = false
                    )
                    DistributionRow(
                        label = "Aporte em metas do mês",
                        valor = BigDecimal("850.50"),
                        ocultar = false,
                        highlight = true
                    )
                    TnumText(text = "R$ 2.300,50")
                }
                CentsMaskedField(
                    centsRaw = 125_000L,
                    onCentsChange = {},
                    label = "Valor mensal (R$)"
                )
            }
        }
    }
}
