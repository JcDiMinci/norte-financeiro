package com.financasquinzenal.app.ui.screens.credito

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.BankPresetCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.rules.CreditInvoiceSummary
import com.financasquinzenal.app.domain.rules.CreditLimitSummary
import com.financasquinzenal.app.domain.rules.InvoiceStatus
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.BankIconBadge
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.components.parseHexColor
import com.financasquinzenal.app.ui.theme.FinanceTheme

fun invoiceStatusLabel(status: InvoiceStatus): String = when (status) {
    InvoiceStatus.EMPTY -> "Sem lançamentos"
    InvoiceStatus.PAID -> "Paga"
    InvoiceStatus.OVERDUE -> "Vencida"
    InvoiceStatus.CLOSED -> "Fechada"
    InvoiceStatus.OPEN -> "Aberta"
}

@Composable
internal fun invoiceStatusColors(status: InvoiceStatus): Pair<Color, Color> = when (status) {
    InvoiceStatus.PAID -> Color(0xFFD9F99D) to Color(0xFF14532D)
    InvoiceStatus.OVERDUE -> Color(0xFFFECACA) to Color(0xFF7F1D1D)
    InvoiceStatus.CLOSED -> Color(0xFFFDE68A) to Color(0xFF78350F)
    InvoiceStatus.OPEN -> Color(0xFFDBEAFE) to Color(0xFF1E3A8A)
    InvoiceStatus.EMPTY -> Color(0xFFE5E7EB) to Color(0xFF374151)
}

@Composable
fun CreditCardVisual(
    card: CreditCard,
    invoiceSummary: CreditInvoiceSummary,
    limitSummary: CreditLimitSummary?,
    isBestDay: Boolean,
    selected: Boolean,
    hideValues: Boolean,
    modifier: Modifier = Modifier,
    isPreview: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    val spec = remember(card.bankPresetId, card.colorHex, card.customInitials, card.nome) {
        BankPresetCatalog.resolveCardVisualSpec(card)
    }
    val containerColor = remember(spec.containerColorHex) { parseHexColor(spec.containerColorHex) }
    val contentColor = remember(spec.contentColorHex) { parseHexColor(spec.contentColorHex, Color.White) }
    val mutedContentColor = contentColor.copy(alpha = 0.84f)
    val cardShape = RoundedCornerShape(20.dp)
    val borderColor = when {
        selected -> colors.primary
        colors.isDark && spec.isDarkContainer -> Color.White.copy(alpha = 0.45f)
        colors.isDark -> Color.White.copy(alpha = 0.16f)
        else -> Color.Black.copy(alpha = 0.12f)
    }
    val borderWidth = if (selected) 2.5.dp else 1.dp
    val statusColors = invoiceStatusColors(invoiceSummary.status)
    val statusLabel = invoiceStatusLabel(invoiceSummary.status)
    val invoiceValueText = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(invoiceSummary.totalCents)
    val badgeDesc = buildString {
        append(card.nome.ifBlank { "Cartão" })
        if (card.lastDigits.isNotBlank()) append(", final ${card.lastDigits}")
        append(", fatura $invoiceValueText, status $statusLabel")
        if (isBestDay) append(", melhor dia para comprar")
    }
    val shadowMod = if (!colors.isDark) {
        Modifier.shadow(
            elevation = if (selected) 10.dp else 5.dp,
            shape = cardShape,
            ambientColor = colors.cardShadowTint.copy(alpha = 0.14f),
            spotColor = colors.cardShadowTint.copy(alpha = 0.14f)
        )
    } else Modifier

    val innerContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BankIconBadge(
                    monogram = spec.monogram,
                    containerColorHex = spec.containerColorHex,
                    contentColorHex = spec.contentColorHex,
                    isDarkContainer = spec.isDarkContainer,
                    size = 30.dp,
                    borderWidth = 1.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.nome.ifBlank { spec.preset.displayName },
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val metaParts = buildList {
                        if (card.lastDigits.isNotBlank()) add("•••• ${card.lastDigits}")
                        if (card.cardBrand.isNotBlank()) add(card.cardBrand)
                    }
                    if (metaParts.isNotEmpty()) {
                        Text(
                            text = metaParts.joinToString(" · "),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = mutedContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (isBestDay) {
                    Surface(
                        shape = CircleShape,
                        color = Color(0xFFD9F99D)
                    ) {
                        Text(
                            text = "Melhor dia!",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF14532D),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                } else if (selected && !isPreview) {
                    Surface(
                        shape = CircleShape,
                        color = contentColor.copy(alpha = 0.2f)
                    ) {
                        Text(
                            text = "Ativo",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = contentColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Fatura do mês",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = mutedContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TnumText(
                        text = invoiceValueText,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = contentColor,
                        autoResizeMinFontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Surface(
                        shape = CircleShape,
                        color = statusColors.first
                    ) {
                        Text(
                            text = statusLabel,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = statusColors.second,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (limitSummary != null) {
                val fraction = (limitSummary.percentUsed / 100f).coerceIn(0f, 1f)
                val fillColor = when {
                    limitSummary.isExceeded -> Color(0xFFFCA5A5)
                    limitSummary.percentUsed >= 80 -> Color(0xFFFDE047)
                    else -> Color(0xFFA3E635)
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.30f))
                    ) {
                        if (fraction > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(fillColor)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TnumText(
                            text = if (hideValues) "Usado ••••" else "Usado ${MoneyUtil.formatBrlCents(limitSummary.usedLimitCents)}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = mutedContentColor,
                            autoResizeMinFontSize = 7.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            TnumText(
                                text = if (hideValues) "Livre ••••" else "Livre ${MoneyUtil.formatBrlCents(limitSummary.availableLimitCents)}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = contentColor,
                                autoResizeMinFontSize = 7.5.sp
                            )
                        }
                    }
                }
            }

            Text(
                text = "Fecha dia ${card.diaFechamento} · Vence dia ${card.diaVencimento}",
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = mutedContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier
                .then(shadowMod)
                .semantics(mergeDescendants = true) { contentDescription = badgeDesc },
            shape = cardShape,
            color = containerColor,
            border = BorderStroke(borderWidth, borderColor)
        ) {
            innerContent()
        }
    } else {
        Surface(
            modifier = modifier
                .then(shadowMod)
                .semantics(mergeDescendants = true) { contentDescription = badgeDesc },
            shape = cardShape,
            color = containerColor,
            border = BorderStroke(borderWidth, borderColor)
        ) {
            innerContent()
        }
    }
}

@Composable
fun AllCardsCarouselCard(
    activeCardsCount: Int,
    invoiceSummary: CreditInvoiceSummary,
    selected: Boolean,
    hideValues: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val bgColor = if (selected) colors.primaryContainer else colors.card
    val fgColor = if (selected) colors.onPrimaryContainer else colors.tx
    val fgMuted = if (selected) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.tx2
    val cardShape = RoundedCornerShape(20.dp)
    val statusColors = invoiceStatusColors(invoiceSummary.status)
    val statusLabel = invoiceStatusLabel(invoiceSummary.status)
    val valueText = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(invoiceSummary.totalCents)
    val shadowMod = if (!colors.isDark) {
        Modifier.shadow(
            elevation = if (selected) 8.dp else 4.dp,
            shape = cardShape,
            ambientColor = colors.cardShadowTint.copy(alpha = 0.10f),
            spotColor = colors.cardShadowTint.copy(alpha = 0.10f)
        )
    } else Modifier

    Surface(
        onClick = onClick,
        modifier = modifier
            .width(168.dp)
            .then(shadowMod),
        shape = cardShape,
        color = bgColor,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colors.primary else colors.cardBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) colors.primary else colors.card2),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Layers,
                        contentDescription = null,
                        tint = if (selected) colors.onPrimary else colors.tx,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Todos",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = fgColor,
                        maxLines = 1
                    )
                    Text(
                        text = if (activeCardsCount == 1) "1 cartão" else "$activeCardsCount cartões",
                        fontSize = 10.5.sp,
                        color = fgMuted,
                        maxLines = 1
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Consolidado",
                    fontSize = 10.5.sp,
                    color = fgMuted
                )
                TnumText(
                    text = valueText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = fgColor,
                    autoResizeMinFontSize = 13.sp
                )
            }

            Surface(shape = CircleShape, color = statusColors.first) {
                Text(
                    text = statusLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = statusColors.second,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            Spacer(Modifier.height(2.dp))
            Text(
                text = "Visão geral do mês",
                fontSize = 10.5.sp,
                color = fgMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun UnassignedCreditCarouselCard(
    invoiceSummary: CreditInvoiceSummary,
    selected: Boolean,
    hideValues: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val cardShape = RoundedCornerShape(20.dp)
    val valueText = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(invoiceSummary.totalCents)

    Surface(
        onClick = onClick,
        modifier = modifier.width(196.dp),
        shape = cardShape,
        color = if (selected) colors.alertaBg else colors.card2,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) colors.alerta else colors.cardBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(colors.alertaBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = colors.alerta,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Sem cartão",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.tx,
                        maxLines = 1
                    )
                    Text(
                        text = "Itens não vinculados",
                        fontSize = 10.5.sp,
                        color = colors.tx2,
                        maxLines = 1
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = "Fatura no mês",
                    fontSize = 10.5.sp,
                    color = colors.tx2
                )
                TnumText(
                    text = valueText,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.tx,
                    autoResizeMinFontSize = 13.sp
                )
            }
            Text(
                text = "${invoiceSummary.itemCount} lançamento(s) preservado(s)",
                fontSize = 10.5.sp,
                color = colors.tx2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
