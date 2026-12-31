package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.ui.theme.DarkFinanceColors
import com.financasquinzenal.app.ui.theme.FinanceColors
import com.financasquinzenal.app.ui.theme.FinanceTheme
import com.financasquinzenal.app.ui.theme.LightFinanceColors
import com.financasquinzenal.app.ui.theme.LocalFinanceColors
import com.financasquinzenal.app.ui.theme.LocalFinanceTypography

@Composable
fun CategoryIconBadge(
    key: CategoryKey,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    tintOverride: Color? = null
) {
    val colors = FinanceTheme.colors
    val tint = tintOverride ?: colors.categoryTint(key)
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(tint.copy(alpha = colors.categoryTintAlpha))
            .border(1.dp, tint.copy(alpha = if (colors.isDark) 0.22f else 0.14f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = categoryIcon(key),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun CategoryIconBadge(
    categoria: String,
    modifier: Modifier = Modifier,
    comoContaFixa: Boolean = false,
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    tintOverride: Color? = null
) {
    CategoryIconBadge(
        key = CategoryCatalog.categoryKeyOf(categoria, comoContaFixa),
        modifier = modifier,
        size = size,
        iconSize = iconSize,
        tintOverride = tintOverride
    )
}

@Composable
private fun BadgeGalleryContent(colors: FinanceColors, title: String) {
    val items = listOf(
        "Moradia (Fixo)" to CategoryKey.MORADIA,
        "Educação (Fixo)" to CategoryKey.EDUCACAO,
        "Assinaturas (Fixo)" to CategoryKey.ASSINATURAS_FIXAS,
        "Alimentação" to CategoryKey.ALIMENTACAO,
        "Transporte" to CategoryKey.TRANSPORTE,
        "Saúde" to CategoryKey.SAUDE,
        "Lazer e Assinaturas" to CategoryKey.LAZER,
        "Compras e Pessoal" to CategoryKey.COMPRAS,
        "Outros" to CategoryKey.OUTROS,
        "Metas e Acordos" to CategoryKey.META,
        "Receita" to CategoryKey.RECEITA
    )

    CompositionLocalProvider(
        LocalFinanceColors provides colors,
        LocalFinanceTypography provides com.financasquinzenal.app.ui.theme.DefaultFinanceTypography
    ) {
        Column(
            modifier = Modifier
                .background(colors.bg)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = title,
                color = colors.tx,
                style = FinanceTheme.typography.sectionTitle
            )
            items.forEach { (label, key) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.card)
                            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CategoryIconBadge(key = key)
                        Text(
                            text = label,
                            color = colors.tx,
                            style = FinanceTheme.typography.labelMedium
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.card2)
                            .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                            .padding(10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CategoryIconBadge(key = key)
                    }
                }
            }
        }
    }
}

@Preview(name = "Galeria Badges - Escuro", showBackground = true)
@Composable
private fun CategoryBadgeGalleryDarkPreview() {
    BadgeGalleryContent(colors = DarkFinanceColors, title = "Tema Escuro (card / card2)")
}

@Preview(name = "Galeria Badges - Claro", showBackground = true)
@Composable
private fun CategoryBadgeGalleryLightPreview() {
    BadgeGalleryContent(colors = LightFinanceColors, title = "Tema Claro (card / card2)")
}