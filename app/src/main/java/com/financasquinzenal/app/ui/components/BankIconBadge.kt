package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.BankPreset
import com.financasquinzenal.app.domain.model.BankPresetCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.ui.theme.FinanceTheme

fun parseHexColor(hex: String, fallback: Color = Color(0xFF1E293B)): Color {
    val clean = hex.trim().removePrefix("#")
    if (clean.length != 6) return fallback
    val value = clean.toLongOrNull(16) ?: return fallback
    return Color((0xFF000000L or value).toInt())
}

@Composable
fun BankIconBadge(
    card: CreditCard,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    borderWidth: Dp = 1.dp
) {
    val spec = remember(card.bankPresetId, card.colorHex, card.customInitials, card.nome) {
        BankPresetCatalog.resolveCardVisualSpec(card)
    }
    BankIconBadge(
        monogram = spec.monogram,
        containerColorHex = spec.containerColorHex,
        contentColorHex = spec.contentColorHex,
        isDarkContainer = spec.isDarkContainer,
        modifier = modifier,
        size = size,
        borderWidth = borderWidth
    )
}

@Composable
fun BankIconBadge(
    preset: BankPreset,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    borderWidth: Dp = 1.dp
) {
    BankIconBadge(
        monogram = preset.monogram,
        containerColorHex = preset.containerColorHex,
        contentColorHex = preset.contentColorHex,
        isDarkContainer = BankPresetCatalog.isDarkCardColor(preset.containerColorHex),
        modifier = modifier,
        size = size,
        borderWidth = borderWidth
    )
}

@Composable
fun BankIconBadge(
    monogram: String,
    containerColorHex: String,
    contentColorHex: String,
    modifier: Modifier = Modifier,
    isDarkContainer: Boolean = BankPresetCatalog.isDarkCardColor(containerColorHex),
    size: Dp = 32.dp,
    borderWidth: Dp = 1.dp
) {
    val colors = FinanceTheme.colors
    val bgColor = remember(containerColorHex) { parseHexColor(containerColorHex) }
    val fgColor = remember(contentColorHex) { parseHexColor(contentColorHex, Color.White) }
    val shape = RoundedCornerShape(if (size <= 24.dp) 6.dp else 10.dp)
    val borderColor = if (colors.isDark && isDarkContainer) {
        Color.White.copy(alpha = 0.50f)
    } else if (colors.isDark) {
        Color.White.copy(alpha = 0.18f)
    } else {
        Color.Black.copy(alpha = 0.14f)
    }
    val fontSize = remember(size) {
        when {
            size <= 22.dp -> 8.5.sp
            size <= 28.dp -> 10.sp
            size <= 36.dp -> 12.sp
            else -> 14.sp
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bgColor, shape)
            .border(borderWidth, borderColor, shape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = monogram.take(2).uppercase(),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            color = fgColor,
            maxLines = 1,
            softWrap = false
        )
    }
}
