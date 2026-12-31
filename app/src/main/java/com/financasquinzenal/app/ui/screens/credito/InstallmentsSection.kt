package com.financasquinzenal.app.ui.screens.credito

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.rules.ActiveInstallmentGroup
import com.financasquinzenal.app.domain.rules.CreditProjectionResult
import com.financasquinzenal.app.domain.rules.InvoiceStatus
import com.financasquinzenal.app.domain.rules.formatMesAbrevPtBr
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.CategoryIconBadge
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.time.YearMonth

@Composable
fun CreditProjectionCard(
    projection: CreditProjectionResult,
    monthsCount: Int,
    onMonthsCountChange: (Int) -> Unit,
    selectedMonth: YearMonth,
    hideValues: Boolean,
    onSelectMonth: (YearMonth) -> Unit
) {
    val colors = FinanceTheme.colors
    val maxBarCents = remember(projection.months) {
        projection.months.maxOfOrNull { it.totalCents + it.overduePriorUnpaidCents }?.coerceAtLeast(1L) ?: 1L
    }

    val chartA11yDescription = remember(projection.months, hideValues) {
        buildString {
            append("Projeção das próximas faturas. ")
            projection.months.forEach { m ->
                val mesLabel = "${formatMesAbrevPtBr(m.ym)}/${m.ym.year.toString().takeLast(2)}"
                val valText = if (hideValues) "valor oculto" else MoneyUtil.formatBrlCents(m.totalCents)
                append("$mesLabel: $valText")
                if (m.overduePriorUnpaidCents > 0L) {
                    val ov = if (hideValues) "valor oculto" else MoneyUtil.formatBrlCents(m.overduePriorUnpaidCents)
                    append(" (inclui $ov de atrasadas)")
                }
                append(". ")
            }
        }
    }

    CleanCard(contentPadding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Parcelas futuras",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.tx
                    )
                    Text(
                        text = "Toque em um mês para abrir a fatura",
                        fontSize = 11.5.sp,
                        color = colors.tx2
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = monthsCount == 6,
                        onClick = { onMonthsCountChange(6) },
                        label = { Text("6m", fontSize = 11.5.sp) },
                        shape = CircleShape
                    )
                    FilterChip(
                        selected = monthsCount == 12,
                        onClick = { onMonthsCountChange(12) },
                        label = { Text("12m", fontSize = 11.5.sp) },
                        shape = CircleShape
                    )
                }
            }

            if (projection.overdueUnpaidTotalCents > 0L) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFECACA))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = Color(0xFF7F1D1D),
                        modifier = Modifier.size(16.dp)
                    )
                    TnumText(
                        text = if (hideValues) "Há faturas vencidas em aberto" else "Vencidas em aberto: ${MoneyUtil.formatBrlCents(projection.overdueUnpaidTotalCents)}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF7F1D1D),
                        maxLines = 2
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (monthsCount > 6) Modifier.horizontalScroll(rememberScrollState()) else Modifier
                    )
                    .semantics { contentDescription = chartA11yDescription },
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                projection.months.forEach { item ->
                    val isSelected = item.ym == selectedMonth
                    val barTotal = item.totalCents + item.overduePriorUnpaidCents
                    val ratio = (barTotal.toFloat() / maxBarCents.toFloat()).coerceIn(0f, 1f)
                    val barFill = when {
                        isSelected -> colors.primary
                        item.status == InvoiceStatus.OVERDUE || item.overduePriorUnpaidCents > 0L -> colors.despesa
                        barTotal > 0L -> colors.info
                        else -> colors.card2
                    }
                    val mesLabel = formatMesAbrevPtBr(item.ym)
                    val compactVal = if (hideValues) {
                        "••"
                    } else if (item.totalCents == 0L) {
                        "0"
                    } else {
                        val reais = item.totalCents / 100L
                        if (reais >= 1000L) "${"%.1f".format(reais / 1000.0).replace('.', ',')}k" else reais.toString()
                    }
                    val columnModifier = if (monthsCount <= 6) {
                        Modifier.weight(1f)
                    } else {
                        Modifier.width(50.dp)
                    }

                    Column(
                        modifier = columnModifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectMonth(item.ym) }
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TnumText(
                            text = compactVal,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSelected) colors.tx else colors.tx2
                        )
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .height(86.dp)
                        ) {
                            val barWidth = size.width
                            val minH = if (barTotal > 0L) 10.dp.toPx() else 4.dp.toPx()
                            val barHeight = (size.height * ratio).coerceAtLeast(minH)
                            val topY = size.height - barHeight
                            drawRoundRect(
                                color = barFill,
                                topLeft = Offset(0f, topY),
                                size = Size(barWidth, barHeight),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                        }
                        Text(
                            text = mesLabel,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) colors.tx else colors.tx2,
                            maxLines = 1,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ActiveInstallmentsCard(
    groups: List<ActiveInstallmentGroup>,
    showCardBadge: Boolean,
    hideValues: Boolean,
    onAnticipateClick: (ActiveInstallmentGroup) -> Unit,
    onDeleteClick: (ActiveInstallmentGroup) -> Unit
) {
    val colors = FinanceTheme.colors

    CleanCard(contentPadding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Parcelamentos ativos (${groups.size})",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
            if (groups.isEmpty()) {
                Text(
                    text = "Nenhum parcelamento pendente neste escopo.",
                    fontSize = 13.sp,
                    color = colors.tx2
                )
            } else {
                groups.forEachIndexed { idx, group ->
                    if (idx > 0) {
                        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.7f))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CategoryIconBadge(
                                key = CategoryCatalog.categoryKeyOf(group.categoria, comoContaFixa = false),
                                size = 36.dp
                            )
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = group.title,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.tx,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val meta = buildList {
                                    if (showCardBadge) add(group.cardName)
                                    add("${group.currentInstallment}/${group.totalInstallments}")
                                    add("Termina em ${formatMesAbrevPtBr(group.lastYearMonth)}/${group.lastYearMonth.year.toString().takeLast(2)}")
                                }.joinToString(" · ")
                                Text(
                                    text = meta,
                                    fontSize = 11.sp,
                                    color = colors.tx2,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            TnumText(
                                text = if (hideValues) {
                                    "Faltam ${group.remainingCount}x"
                                } else {
                                    "${group.remainingCount}x · ${MoneyUtil.formatBrlCents(group.remainingTotalCents)}"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.tx
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onAnticipateClick(group) },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Filled.FastForward, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Antecipar", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            OutlinedButton(
                                onClick = { onDeleteClick(group) },
                                shape = CircleShape,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.despesa),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Filled.Delete, contentDescription = "Excluir parcelamento", modifier = Modifier.size(15.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
