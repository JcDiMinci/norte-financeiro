package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.theme.FinanceTheme

private class PtBrCurrencyVisualTransformation : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val digitsOnly = text.text.filter { it.isDigit() }
        val cents = digitsOnly.toLongOrNull() ?: 0L
        val formatted = MoneyUtil.formatBrlCents(cents.coerceAtLeast(0L))

        val offsetMapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = formatted.length
            override fun transformedToOriginal(offset: Int): Int = digitsOnly.length
        }
        return TransformedText(AnnotatedString(formatted), offsetMapping)
    }
}

@Composable
fun CentsMaskedField(
    centsRaw: Long,
    onCentsChange: (Long) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    imeAction: ImeAction = ImeAction.Done,
    keyboardActions: KeyboardActions? = null,
    isError: Boolean = false,
    supportingText: (@Composable () -> Unit)? = null,
    enabled: Boolean = true
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val focusManager = LocalFocusManager.current
    val safeCents = centsRaw.coerceAtLeast(0L)
    val digitsText = if (safeCents == 0L) "" else safeCents.toString()
    val formattedValue = remember(safeCents) { MoneyUtil.formatBrlCents(safeCents) }

    OutlinedTextField(
        value = digitsText,
        onValueChange = { raw ->
            val onlyDigits = raw.filter { it.isDigit() }.take(12)
            val parsed = onlyDigits.toLongOrNull() ?: 0L
            onCentsChange(parsed)
        },
        label = { Text(label) },
        enabled = enabled,
        isError = isError,
        supportingText = supportingText,
        visualTransformation = remember { PtBrCurrencyVisualTransformation() },
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Number,
            imeAction = imeAction
        ),
        keyboardActions = keyboardActions ?: KeyboardActions(
            onDone = { focusManager.clearFocus() }
        ),
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        textStyle = typography.listValue.copy(
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary,
            fontFeatureSettings = "tnum"
        ),
        modifier = modifier
            .fillMaxWidth()
            .semantics {
                stateDescription = formattedValue
            }
    )
}
