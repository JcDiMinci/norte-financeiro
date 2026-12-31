package com.financasquinzenal.app.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.ui.theme.FinanceTheme

@Composable
fun TnumText(
    text: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    color: Color = FinanceTheme.colors.textPrimary,
    maxLines: Int = 1,
    softWrap: Boolean = true,
    autoResizeMinFontSize: TextUnit? = null
) {
    val fontScale = LocalDensity.current.fontScale
    var scaledFontSize by remember(text, fontSize, fontScale) { mutableStateOf(fontSize) }
    val activeFontSize = if (autoResizeMinFontSize != null) scaledFontSize else fontSize

    Text(
        text = text,
        modifier = modifier,
        fontSize = activeFontSize,
        fontWeight = fontWeight,
        color = color,
        maxLines = maxLines,
        softWrap = if (autoResizeMinFontSize != null) false else softWrap,
        overflow = TextOverflow.Ellipsis,
        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
        onTextLayout = { result ->
            if (autoResizeMinFontSize != null &&
                result.hasVisualOverflow &&
                scaledFontSize.value > autoResizeMinFontSize.value + 0.5f
            ) {
                val nextSize = (scaledFontSize.value * 0.90f).coerceAtLeast(autoResizeMinFontSize.value)
                if (nextSize < scaledFontSize.value) {
                    scaledFontSize = nextSize.sp
                }
            }
        }
    )
}
