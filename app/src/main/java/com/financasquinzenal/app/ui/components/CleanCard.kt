package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.financasquinzenal.app.ui.theme.FinanceTheme

@Composable
fun CleanCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    contentPadding: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = FinanceTheme.colors
    val shape = RoundedCornerShape(cornerRadius)
    val shadowMod = if (!colors.isDark) {
        Modifier.shadow(
            elevation = 6.dp,
            shape = shape,
            ambientColor = colors.cardShadowTint.copy(alpha = 0.08f),
            spotColor = colors.cardShadowTint.copy(alpha = 0.08f)
        )
    } else {
        Modifier
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(shadowMod),
        shape = shape,
        color = colors.card,
        border = BorderStroke(
            width = 1.dp,
            color = colors.cardBorder.copy(alpha = if (colors.isDark) 0.9f else 0.85f)
        )
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}
