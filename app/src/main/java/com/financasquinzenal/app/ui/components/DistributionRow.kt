package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal

@Composable
internal fun DistributionRow(
    label: String,
    valor: BigDecimal,
    ocultar: Boolean,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    Row(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = typography.meta.copy(
                fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = if (highlight) colors.textPrimary else colors.textSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        TnumText(
            text = MoneyUtil.formatBrl(valor, ocultar),
            fontSize = 13.sp,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.SemiBold,
            color = if (highlight) colors.primary else colors.textPrimary,
            softWrap = false
        )
    }
}
