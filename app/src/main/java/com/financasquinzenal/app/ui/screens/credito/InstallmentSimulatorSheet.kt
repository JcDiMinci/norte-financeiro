package com.financasquinzenal.app.ui.screens.credito

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.rules.IncomeCommitmentLevel
import com.financasquinzenal.app.domain.rules.TargetInvoiceCycleWarning
import com.financasquinzenal.app.domain.rules.activeCreditCardsOf
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import com.financasquinzenal.app.domain.rules.simulateInstallmentPurchase
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.BankIconBadge
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private val simPtBr: Locale = Locale.forLanguageTag("pt-BR")

private fun formatYmShort(ym: YearMonth): String {
    val mes = ym.month.getDisplayName(TextStyle.SHORT, simPtBr)
        .replace(".", "")
        .replaceFirstChar { it.uppercase(simPtBr) }
    return "$mes/${ym.year.toString().takeLast(2)}"
}

/**
 * Simulador somente leitura "Posso parcelar?" (Item 2 da Fase 4 — Editorial v2).
 * Nunca persiste nenhum dado no banco.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InstallmentSimulatorSheet(
    state: FinanceUiState,
    initialCardId: String?,
    referenceDate: LocalDate,
    onAddCardClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FinanceTheme.colors
    val hideValues = state.settings.ocultarSaldos
    val dateBr = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val dateShortBr = remember { DateTimeFormatter.ofPattern("dd/MM") }

    val activeCards = remember(state) { activeCreditCardsOf(state) }
    var selectedCardId by rememberSaveable(initialCardId) {
        mutableStateOf(
            initialCardId?.takeIf { id -> activeCards.any { it.id == id } }
                ?: activeCards.firstOrNull { it.isDefault }?.id
                ?: activeCards.firstOrNull()?.id
                ?: ""
        )
    }
    val selectedCard: CreditCard = remember(activeCards, selectedCardId, state) {
        activeCards.firstOrNull { it.id == selectedCardId }
            ?: resolveCreditCardFor(selectedCardId, state)
    }

    var amountCents by rememberSaveable { mutableLongStateOf(0L) }
    var installments by rememberSaveable { mutableIntStateOf(6) }
    var purchaseDateIso by rememberSaveable { mutableStateOf(referenceDate.toString()) }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    val purchaseDate = remember(purchaseDateIso, referenceDate) {
        runCatching { LocalDate.parse(purchaseDateIso) }.getOrElse { referenceDate }
    }

    val sim = remember(state, selectedCard, amountCents, installments, purchaseDate, referenceDate) {
        simulateInstallmentPurchase(
            state = state,
            card = selectedCard,
            totalPurchaseCents = amountCents,
            installmentsCount = installments,
            purchaseDate = purchaseDate,
            today = referenceDate
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Posso parcelar?",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.tx
                )
                Text(
                    text = "Simulação rápida — nada é salvo no app.",
                    fontSize = 12.sp,
                    color = colors.tx2
                )
            }
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Fechar simulador", tint = colors.tx2)
            }
        }

        if (activeCards.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.card2,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Sem cartão cadastrado. Simulando com fechamento dia ${selectedCard.diaFechamento} e venc. dia ${selectedCard.diaVencimento}.",
                        fontSize = 11.5.sp,
                        color = colors.tx2,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onAddCardClick) {
                        Text("Cadastrar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Cartão", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.tx2)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    activeCards.forEach { card ->
                        FilterChip(
                            selected = selectedCard.id == card.id,
                            onClick = { selectedCardId = card.id },
                            leadingIcon = {
                                BankIconBadge(
                                    card = card,
                                    size = 20.dp,
                                    borderWidth = 1.dp
                                )
                            },
                            label = { Text(card.nome, fontSize = 12.sp) },
                            shape = CircleShape
                        )
                    }
                }
            }
        }

        CentsMaskedField(
            centsRaw = amountCents,
            onCentsChange = { amountCents = it },
            label = "Valor total da compra (R$)"
        )

        Surface(
            onClick = { showDatePicker = true },
            shape = RoundedCornerShape(14.dp),
            color = colors.card2,
            border = BorderStroke(1.dp, colors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.CalendarToday, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Data da compra: ${purchaseDate.format(dateBr)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.tx,
                    modifier = Modifier.weight(1f)
                )
                Text("Alterar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Parcelas", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.tx2)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(1, 2, 3, 6, 10, 12, 18, 24).forEach { n ->
                    FilterChip(
                        selected = installments == n,
                        onClick = { installments = n },
                        label = { Text(if (n == 1) "1x (à vista)" else "${n}x", fontSize = 11.5.sp) },
                        shape = CircleShape
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Ajuste fino (1x a 48x):",
                    fontSize = 11.5.sp,
                    color = colors.tx2,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = { installments = (installments - 1).coerceAtLeast(1) },
                    enabled = installments > 1,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 38.dp)
                ) { Text("−", fontWeight = FontWeight.Bold) }
                TnumText(
                    text = "${installments}x",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.tx
                )
                OutlinedButton(
                    onClick = { installments = (installments + 1).coerceAtMost(48) },
                    enabled = installments < 48,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.heightIn(min = 38.dp)
                ) { Text("+", fontWeight = FontWeight.Bold) }
            }
        }

        if (sim.firstInvoiceWarning != TargetInvoiceCycleWarning.NONE) {
            val warnText = if (sim.firstInvoiceWarning == TargetInvoiceCycleWarning.PAID) {
                "Atenção: a 1ª fatura (${formatYmShort(sim.firstInvoiceYm)}) já está paga. Confira a data da compra."
            } else {
                "Atenção: a 1ª fatura (${formatYmShort(sim.firstInvoiceYm)}) já está fechada. Confira a data da compra."
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFFDE68A))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFF78350F), modifier = Modifier.size(16.dp))
                Text(
                    text = warnText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF78350F)
                )
            }
        }

        if (amountCents <= 0L) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.card2,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Informe um valor para simular o impacto nas próximas faturas, no limite e na renda.",
                    fontSize = 13.sp,
                    color = colors.tx2,
                    modifier = Modifier.padding(14.dp)
                )
            }
        } else {
            val firstFmt = formatYmShort(sim.firstInvoiceYm)
            val lastFmt = formatYmShort(sim.lastInvoiceYm)
            val dueFmt = sim.firstInvoiceDueDate.format(dateShortBr)
            val summaryText = when {
                hideValues && sim.installmentsCount == 1 ->
                    "À vista R$ •••• na fatura de $firstFmt (vence $dueFmt)"
                hideValues ->
                    "${sim.installmentsCount}x de R$ •••• · 1ª fatura em $firstFmt · termina em $lastFmt"
                sim.installmentsCount == 1 ->
                    "À vista ${MoneyUtil.formatBrlCents(sim.totalPurchaseCents)} na fatura de $firstFmt (vence $dueFmt)"
                sim.hasDifferentLastInstallment ->
                    "${sim.installmentsCount - 1}x de ${MoneyUtil.formatBrlCents(sim.baseInstallmentCents)} + 1x de ${MoneyUtil.formatBrlCents(sim.lastInstallmentCents)} · $firstFmt até $lastFmt"
                else ->
                    "${sim.installmentsCount}x de ${MoneyUtil.formatBrlCents(sim.baseInstallmentCents)} · 1ª fatura em $firstFmt · termina em $lastFmt"
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "Resumo da simulação",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onPrimaryContainer
                    )
                    TnumText(
                        text = summaryText,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.onPrimaryContainer,
                        maxLines = 3
                    )
                }
            }

            if (sim.hasLimitConfigured && sim.limitCents > 0L) {
                val fracBefore = (sim.usedLimitBeforeCents.toFloat() / sim.limitCents.toFloat()).coerceIn(0f, 1f)
                val fracAfter = (sim.usedLimitAfterCents.toFloat() / sim.limitCents.toFloat()).coerceIn(0f, 1f)
                val limitA11y = when {
                    hideValues && sim.exceedsLimitAfter -> "Impacto no limite: compra ultrapassa o limite disponível. Valores ocultos."
                    hideValues -> "Impacto no limite: compra cabe no limite disponível. Valores ocultos."
                    sim.exceedsLimitAfter -> "Impacto no limite: ultrapassa o limite em ${MoneyUtil.formatBrlCents(sim.overLimitAfterCents)}."
                    else -> "Limite livre cai de ${MoneyUtil.formatBrlCents(sim.availableLimitBeforeCents)} para ${MoneyUtil.formatBrlCents(sim.availableLimitAfterCents)}."
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.card2,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) { contentDescription = limitA11y }
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Impacto no limite (${selectedCard.nome})", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.tx)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(CircleShape)
                                .background(colors.card)
                        ) {
                            if (fracAfter > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fracAfter)
                                        .fillMaxHeight()
                                        .background(if (sim.exceedsLimitAfter) colors.despesa.copy(alpha = 0.5f) else Color(0xFFFDE68A))
                                )
                            }
                            if (fracBefore > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(fracBefore)
                                        .fillMaxHeight()
                                        .background(colors.primary)
                                )
                            }
                        }
                        TnumText(
                            text = when {
                                hideValues && sim.exceedsLimitAfter -> "Ultrapassa o limite (valores ocultos)"
                                hideValues -> "Limite livre: R$ •••• → R$ ••••"
                                sim.exceedsLimitAfter -> "Ultrapassa o limite em ${MoneyUtil.formatBrlCents(sim.overLimitAfterCents)}"
                                else -> "Limite livre cai de ${MoneyUtil.formatBrlCents(sim.availableLimitBeforeCents)} para ${MoneyUtil.formatBrlCents(sim.availableLimitAfterCents)}"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (sim.exceedsLimitAfter) colors.despesa else colors.tx,
                            maxLines = 2
                        )
                    }
                }
            }

            sim.worstMonthImpact?.let { worst ->
                val (bgColor, fgColor) = when (worst.commitmentAfter.level) {
                    IncomeCommitmentLevel.SAFE -> Color(0xFFD9F99D) to Color(0xFF14532D)
                    IncomeCommitmentLevel.WARNING -> Color(0xFFFDE68A) to Color(0xFF78350F)
                    IncomeCommitmentLevel.CRITICAL -> Color(0xFFFECACA) to Color(0xFF7F1D1D)
                }
                val levelLabel = when (worst.commitmentAfter.level) {
                    IncomeCommitmentLevel.SAFE -> "Saudável"
                    IncomeCommitmentLevel.WARNING -> "Atenção"
                    IncomeCommitmentLevel.CRITICAL -> "Crítico"
                }
                val worstLabel = formatYmShort(worst.invoiceYm)
                val commitText = when {
                    worst.baseIncomeCents <= 0L -> "Cadastre sua renda para medir o comprometimento (%) · $levelLabel"
                    hideValues -> "Pior mês ($worstLabel): de ••% para ••% da renda · $levelLabel"
                    else -> "Pior mês ($worstLabel): de ${worst.commitmentBefore.percentInt}% para ${worst.commitmentAfter.percentInt}% da renda · $levelLabel"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgColor)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (worst.commitmentAfter.level != IncomeCommitmentLevel.SAFE) {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = fgColor, modifier = Modifier.size(16.dp))
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        TnumText(
                            text = commitText,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = fgColor,
                            maxLines = 2
                        )
                        if (worst.commitmentAfter.level != IncomeCommitmentLevel.SAFE) {
                            Text(
                                text = "Limite não é renda extra",
                                fontSize = 11.sp,
                                color = fgColor
                            )
                        }
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.card2,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Impacto mês a mês (${sim.monthImpacts.size} ${if (sim.monthImpacts.size == 1) "fatura" else "faturas"})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.tx
                    )
                    sim.monthImpacts.forEachIndexed { idx, m ->
                        if (idx > 0) HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.6f))
                        val ymLbl = formatYmShort(m.invoiceYm)
                        val warnTag = when (m.cycleWarning) {
                            TargetInvoiceCycleWarning.PAID -> " · Paga"
                            TargetInvoiceCycleWarning.CLOSED -> " · Fechada"
                            TargetInvoiceCycleWarning.NONE -> ""
                        }
                        val detailText = if (hideValues) {
                            "R$ •••• + R$ •••• = R$ ••••"
                        } else {
                            "${MoneyUtil.formatBrlCents(m.currentCardInvoiceCents)} + ${MoneyUtil.formatBrlCents(m.installmentAmountCents)} = ${MoneyUtil.formatBrlCents(m.newCardInvoiceCents)}"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "$ymLbl (${m.installmentIndex}/${sim.installmentsCount})$warnTag",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (m.cycleWarning != TargetInvoiceCycleWarning.NONE) colors.despesa else colors.tx,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            TnumText(
                                text = detailText,
                                fontSize = 11.5.sp,
                                color = colors.tx2
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showDatePicker) {
        val initialMillis = remember(purchaseDate) {
            purchaseDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            purchaseDateIso = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Confirmar", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancelar", color = colors.tx2)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
