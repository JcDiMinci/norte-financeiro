package com.financasquinzenal.app.ui.screens.credito

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.CreditEntryType
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.rules.ActiveInstallmentGroup
import com.financasquinzenal.app.domain.rules.IncomeCommitmentLevel
import com.financasquinzenal.app.domain.rules.InvoiceCoverageMode
import com.financasquinzenal.app.domain.rules.InvoiceFilter
import com.financasquinzenal.app.domain.rules.InvoiceStatus
import com.financasquinzenal.app.domain.rules.QuinzenaReserveStatus
import com.financasquinzenal.app.domain.rules.UNASSIGNED_CARD_FILTER_ID
import com.financasquinzenal.app.domain.rules.activeCreditCardsOf
import com.financasquinzenal.app.domain.rules.archivedCreditCardsOf
import com.financasquinzenal.app.domain.rules.calculateActiveInstallmentGroups
import com.financasquinzenal.app.domain.rules.calculateCreditIncomeCommitment
import com.financasquinzenal.app.domain.rules.calculateCreditInvoiceQuinzenaCoverage
import com.financasquinzenal.app.domain.rules.calculateCreditLimitSummary
import com.financasquinzenal.app.domain.rules.calculateCreditProjection
import com.financasquinzenal.app.domain.rules.calculateInvoiceCategoryBreakdown
import com.financasquinzenal.app.domain.rules.calculateInvoiceSummary
import com.financasquinzenal.app.domain.rules.canReopenInvoiceScope
import com.financasquinzenal.app.domain.rules.effectiveFixedBillDueDay
import com.financasquinzenal.app.domain.rules.hasUnassignedCreditEntries
import com.financasquinzenal.app.domain.rules.isBestPurchaseDay
import com.financasquinzenal.app.domain.rules.nextBestPurchaseDate
import com.financasquinzenal.app.domain.rules.reopenRefundBalanceCents
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import com.financasquinzenal.app.domain.rules.resolveInvoiceItems
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.BankIconBadge
import com.financasquinzenal.app.ui.components.CategoryIconBadge
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.EditorialPillBadge
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.format.formatShortDayMonth
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CreditoScreen(
    mesAtual: YearMonth,
    state: FinanceUiState,
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>,
    referenceDate: LocalDate,
    selectedCardId: String?,
    onSelectCard: (String?) -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onAddCardClick: () -> Unit,
    onEditCardClick: (CreditCard) -> Unit,
    onUnarchiveCard: (String) -> Unit,
    onPayInvoiceFull: (YearMonth, String?, String) -> Unit,
    onReopenInvoice: (YearMonth, String?) -> Unit,
    onAdvanceOpenInvoice: (YearMonth, String?, Long, String) -> Unit,
    onPayInvoicePartial: (YearMonth, String?, Long, Long, String) -> Unit,
    onRecordRefund: (String, YearMonth, String, Long, String) -> Unit,
    onAnticipateInstallments: (String, Int, Boolean, YearMonth, Long) -> Unit,
    onEditTx: (TransactionItem) -> Unit,
    onDeleteTx: (TransactionItem) -> Unit,
    onDeleteTxBatch: (List<TransactionItem>) -> Unit,
    onEditFixedBill: (FixedBill) -> Unit,
    onDeleteFixedBill: (FixedBill) -> Unit,
    listState: LazyListState = rememberLazyListState()
) {
    val colors = FinanceTheme.colors
    val hideValues = state.settings.ocultarSaldos
    val dateBr = remember { DateTimeFormatter.ofPattern("dd/MM") }

    var invoiceFilterName by rememberSaveable { mutableStateOf(InvoiceFilter.ALL.name) }
    val invoiceFilter = remember(invoiceFilterName) {
        runCatching { InvoiceFilter.valueOf(invoiceFilterName) }.getOrDefault(InvoiceFilter.ALL)
    }
    var projectionMonths by rememberSaveable { mutableIntStateOf(6) }

    var showPayFullDialog by remember { mutableStateOf(false) }
    var showReopenDialog by remember { mutableStateOf(false) }
    var showAdvanceDialog by remember { mutableStateOf(false) }
    var showPartialDialog by remember { mutableStateOf(false) }
    var showRefundDialog by remember { mutableStateOf(false) }
    var showSimulatorSheet by remember { mutableStateOf(false) }
    var groupToAnticipate by remember { mutableStateOf<ActiveInstallmentGroup?>(null) }
    var installmentTxPendingDelete by remember { mutableStateOf<Pair<TransactionItem, List<TransactionItem>>?>(null) }
    var txPendingDelete by remember { mutableStateOf<TransactionItem?>(null) }
    var fixedPendingDelete by remember { mutableStateOf<FixedBill?>(null) }

    val activeCards = remember(state) { activeCreditCardsOf(state) }
    val archivedCards = remember(state) { archivedCreditCardsOf(state) }
    val hasUnassigned = remember(state) { hasUnassignedCreditEntries(state) }

    val effectiveSelectedCardId = remember(selectedCardId, activeCards, hasUnassigned) {
        when {
            selectedCardId == null -> null
            selectedCardId == UNASSIGNED_CARD_FILTER_ID && hasUnassigned -> UNASSIGNED_CARD_FILTER_ID
            activeCards.any { it.id == selectedCardId } -> selectedCardId
            else -> null
        }
    }

    val scopeSummary = remember(mesAtual, state, effectiveSelectedCardId, referenceDate, transactionsByMonth) {
        calculateInvoiceSummary(mesAtual, state, effectiveSelectedCardId, referenceDate, transactionsByMonth)
    }
    val allSummary = remember(mesAtual, state, referenceDate, transactionsByMonth) {
        calculateInvoiceSummary(mesAtual, state, null, referenceDate, transactionsByMonth)
    }
    val unassignedSummary = remember(mesAtual, state, hasUnassigned, referenceDate, transactionsByMonth) {
        if (hasUnassigned) {
            calculateInvoiceSummary(mesAtual, state, UNASSIGNED_CARD_FILTER_ID, referenceDate, transactionsByMonth)
        } else null
    }
    val scopeLimit = remember(state, effectiveSelectedCardId, referenceDate) {
        calculateCreditLimitSummary(state, effectiveSelectedCardId, referenceDate)
    }
    val commitment = remember(mesAtual, state, effectiveSelectedCardId, referenceDate, transactionsByMonth) {
        calculateCreditIncomeCommitment(mesAtual, state, effectiveSelectedCardId, referenceDate, transactionsByMonth)
    }
    val selectedCard = remember(activeCards, effectiveSelectedCardId) {
        activeCards.firstOrNull { it.id == effectiveSelectedCardId }
    }
    val invoiceItems = remember(mesAtual, state, effectiveSelectedCardId, invoiceFilter, referenceDate, transactionsByMonth) {
        resolveInvoiceItems(mesAtual, state, effectiveSelectedCardId, invoiceFilter, referenceDate, transactionsByMonth)
    }
    val categoryBreakdown = remember(mesAtual, state, effectiveSelectedCardId, referenceDate, transactionsByMonth) {
        calculateInvoiceCategoryBreakdown(mesAtual, state, effectiveSelectedCardId, referenceDate, transactionsByMonth)
    }
    val projection = remember(mesAtual, projectionMonths, state, effectiveSelectedCardId, referenceDate, transactionsByMonth) {
        calculateCreditProjection(mesAtual, projectionMonths, state, effectiveSelectedCardId, referenceDate, transactionsByMonth)
    }
    val activeInstallments = remember(state, effectiveSelectedCardId) {
        calculateActiveInstallmentGroups(state, effectiveSelectedCardId)
    }
    val canReopen = remember(mesAtual, state, effectiveSelectedCardId, referenceDate) {
        canReopenInvoiceScope(mesAtual, state, effectiveSelectedCardId, referenceDate)
    }
    val quinzenaCoverage = remember(mesAtual, state, effectiveSelectedCardId, referenceDate, transactionsByMonth) {
        calculateCreditInvoiceQuinzenaCoverage(
            invoiceYm = mesAtual,
            state = state,
            selectedCardId = effectiveSelectedCardId,
            today = referenceDate,
            transactionsByMonth = transactionsByMonth
        )
    }
    val refundBalanceCents = remember(mesAtual, state, effectiveSelectedCardId, referenceDate, showReopenDialog) {
        if (showReopenDialog) reopenRefundBalanceCents(mesAtual, state, effectiveSelectedCardId, referenceDate) else 0L
    }

    val singleScopeActive = effectiveSelectedCardId != null || activeCards.size <= 1
    val singleScopeCardIdForOps = effectiveSelectedCardId ?: activeCards.singleOrNull()?.id

    val (commitmentBg, commitmentFg) = when (commitment.level) {
        IncomeCommitmentLevel.SAFE -> Color(0xFFD9F99D) to Color(0xFF14532D)
        IncomeCommitmentLevel.WARNING -> Color(0xFFFDE68A) to Color(0xFF78350F)
        IncomeCommitmentLevel.CRITICAL -> Color(0xFFFECACA) to Color(0xFF7F1D1D)
    }
    val commitmentLabel = when (commitment.level) {
        IncomeCommitmentLevel.SAFE -> "Saudável"
        IncomeCommitmentLevel.WARNING -> "Atenção"
        IncomeCommitmentLevel.CRITICAL -> "Crítico"
    }

    val scopeDisplayTitle = when {
        effectiveSelectedCardId == UNASSIGNED_CARD_FILTER_ID -> "fatura sem cartão"
        selectedCard != null -> "fatura ${selectedCard.nome}"
        else -> "todas as faturas"
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 172.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "credito-header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Crédito",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp,
                        color = colors.tx
                    )
                    Text(
                        text = when {
                            effectiveSelectedCardId == UNASSIGNED_CARD_FILTER_ID -> "Lançamentos sem cartão"
                            selectedCard != null -> selectedCard.nome
                            else -> "Visão consolidada dos cartões"
                        },
                        fontSize = 12.sp,
                        color = colors.tx2,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = onAddCardClick,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Novo cartão", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                }
            }
        }

        if (activeCards.isNotEmpty() || hasUnassigned) {
            item(key = "credito-resumo") {
                CleanCard(contentPadding = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val statusColors = invoiceStatusColors(scopeSummary.status)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (selectedCard != null) "Fatura de ${selectedCard.nome}" else "Total das faturas",
                                fontSize = 12.sp,
                                color = colors.tx2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TnumText(
                                    text = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(scopeSummary.totalCents),
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.tx,
                                    autoResizeMinFontSize = 18.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(shape = CircleShape, color = statusColors.first) {
                                    Text(
                                        text = invoiceStatusLabel(scopeSummary.status),
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = statusColors.second,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        if (scopeSummary.previousCreditCents > 0L) {
                            Text(
                                text = if (hideValues) {
                                    "Crédito abatido da fatura anterior: − R$ ••••"
                                } else {
                                    "Crédito abatido da fatura anterior: − ${MoneyUtil.formatBrlCents(scopeSummary.previousCreditCents)}"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.receita
                            )
                        }
                        if (scopeSummary.excessCreditCents > 0L) {
                            Text(
                                text = if (hideValues) {
                                    "Crédito disponível para a próxima fatura: R$ ••••"
                                } else {
                                    "Crédito disponível para a próxima fatura: ${MoneyUtil.formatBrlCents(scopeSummary.excessCreditCents)}"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.receita
                            )
                        }

                        if (scopeLimit != null) {
                            val fraction = (scopeLimit.percentUsed / 100f).coerceIn(0f, 1f)
                            val fillColor = when {
                                scopeLimit.isExceeded -> colors.despesa
                                scopeLimit.percentUsed >= 80 -> colors.alerta
                                else -> colors.primary
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(CircleShape)
                                        .background(colors.card2)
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
                                TnumText(
                                    text = if (hideValues) {
                                        "Usado R$ •••• · Livre R$ •••• de R$ ••••"
                                    } else {
                                        "Usado ${MoneyUtil.formatBrlCents(scopeLimit.usedLimitCents)} · Livre ${MoneyUtil.formatBrlCents(scopeLimit.availableLimitCents)} de ${MoneyUtil.formatBrlCents(scopeLimit.limitCents)}"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.tx2,
                                    maxLines = 2
                                )
                                if (scopeLimit.isExceeded) {
                                    Text(
                                        text = if (hideValues) "Limite ultrapassado" else "Limite ultrapassado em ${MoneyUtil.formatBrlCents(scopeLimit.overLimitCents)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.despesa
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = commitmentBg,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (commitment.level != IncomeCommitmentLevel.SAFE) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = commitmentFg,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    TnumText(
                                        text = if (hideValues) {
                                            "Comprometimento no crédito · $commitmentLabel"
                                        } else if (commitment.baseIncomeCents <= 0L && commitment.invoicesTotalCents > 0L) {
                                            "Fatura em aberto sem renda cadastrada · $commitmentLabel"
                                        } else {
                                            "${commitment.percentInt}% da sua renda no crédito · $commitmentLabel"
                                        },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = commitmentFg,
                                        maxLines = 2
                                    )
                                    if (commitment.level != IncomeCommitmentLevel.SAFE) {
                                        Text(
                                            text = "Limite não é renda extra",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = commitmentFg
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (activeCards.isEmpty()) {
            item(key = "credito-empty") {
                CleanCard(contentPadding = 20.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.CreditCard,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = "Nenhum cartão cadastrado",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.tx
                        )
                        Text(
                            text = "Cadastre seus cartões para acompanhar faturas, limites, melhor dia de compra e evitar comprometer sua renda.",
                            fontSize = 13.sp,
                            color = colors.tx2
                        )
                        Button(
                            onClick = onAddCardClick,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cadastrar primeiro cartão", fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = { showSimulatorSheet = true },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Simular compra", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        } else {
            item(key = "credito-carousel") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 4.dp)
                ) {
                    item(key = "carousel-all") {
                        AllCardsCarouselCard(
                            activeCardsCount = activeCards.size,
                            invoiceSummary = allSummary,
                            selected = effectiveSelectedCardId == null,
                            hideValues = hideValues,
                            onClick = { onSelectCard(null) }
                        )
                    }
                    items(activeCards, key = { it.id }) { card ->
                        val cardSummary = remember(mesAtual, state, card.id, referenceDate, transactionsByMonth) {
                            calculateInvoiceSummary(mesAtual, state, card.id, referenceDate, transactionsByMonth)
                        }
                        val cardLimit = remember(state, card.id, referenceDate) {
                            calculateCreditLimitSummary(state, card.id, referenceDate)
                        }
                        val bestDay = remember(card, referenceDate) { isBestPurchaseDay(card, referenceDate) }
                        CreditCardVisual(
                            card = card,
                            invoiceSummary = cardSummary,
                            limitSummary = cardLimit,
                            isBestDay = bestDay,
                            selected = effectiveSelectedCardId == card.id,
                            hideValues = hideValues,
                            onClick = { onSelectCard(card.id) },
                            modifier = Modifier.width(276.dp)
                        )
                    }
                    if (unassignedSummary != null) {
                        item(key = "carousel-unassigned") {
                            UnassignedCreditCarouselCard(
                                invoiceSummary = unassignedSummary,
                                selected = effectiveSelectedCardId == UNASSIGNED_CARD_FILTER_ID,
                                hideValues = hideValues,
                                onClick = { onSelectCard(UNASSIGNED_CARD_FILTER_ID) }
                            )
                        }
                    }
                }
            }
        }

        if (activeCards.isNotEmpty() || hasUnassigned) {
            item(key = "credito-invoice-panel") {
                CleanCard(contentPadding = 16.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (selectedCard != null) {
                                BankIconBadge(card = selectedCard, size = 34.dp)
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (selectedCard != null) "Fatura ${selectedCard.nome}" else if (effectiveSelectedCardId == UNASSIGNED_CARD_FILTER_ID) "Fatura sem cartão" else "Painel da fatura",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.tx
                                )
                                if (scopeSummary.closeDate != null && scopeSummary.dueDate != null) {
                                    val dueExtra = if (scopeSummary.effectiveOverdueDate != null && scopeSummary.effectiveOverdueDate != scopeSummary.dueDate) {
                                        " (útil ${scopeSummary.effectiveOverdueDate.format(dateBr)})"
                                    } else ""
                                    Text(
                                        text = "Fecha ${scopeSummary.closeDate.format(dateBr)} · Vence ${scopeSummary.dueDate.format(dateBr)}$dueExtra",
                                        fontSize = 11.5.sp,
                                        color = colors.tx2
                                    )
                                }
                                if (selectedCard != null) {
                                    val isBestToday = remember(selectedCard, referenceDate) { isBestPurchaseDay(selectedCard, referenceDate) }
                                    val nextBest = remember(selectedCard, referenceDate) { nextBestPurchaseDate(selectedCard, referenceDate) }
                                    Text(
                                        text = if (isBestToday) "Melhor dia de compra hoje!" else "Melhor dia: ${nextBest.format(dateBr)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primary
                                    )
                                }
                            }
                        }

                        when (quinzenaCoverage.mode) {
                            InvoiceCoverageMode.EMPTY -> Unit
                            InvoiceCoverageMode.PAID -> {
                                val paidMsg = when {
                                    quinzenaCoverage.paidDate != null && quinzenaCoverage.paidQuinzenaIndex != null ->
                                        "Fatura quitada em ${quinzenaCoverage.paidDate.format(dateBr)} (${quinzenaCoverage.paidQuinzenaIndex}ª quinzena)"
                                    quinzenaCoverage.paidDate != null ->
                                        "Fatura quitada em ${quinzenaCoverage.paidDate.format(dateBr)}"
                                    else -> "Fatura quitada"
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color(0xFFD9F99D),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = paidMsg,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color(0xFF14532D),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                    )
                                }
                            }
                            InvoiceCoverageMode.NO_INCOME -> {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = colors.card2,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Cadastre sua renda para verificar a cobertura da quinzena.",
                                        fontSize = 12.sp,
                                        color = colors.tx2,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                                    )
                                }
                            }
                            InvoiceCoverageMode.MONTHLY_SINGLE,
                            InvoiceCoverageMode.QUINZENAL -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    quinzenaCoverage.buckets.forEach { b ->
                                        val isMonthly = quinzenaCoverage.mode == InvoiceCoverageMode.MONTHLY_SINGLE
                                        val bg = if (b.isCovered) Color(0xFFD9F99D) else Color(0xFFFDE68A)
                                        val fg = if (b.isCovered) Color(0xFF14532D) else Color(0xFF78350F)
                                        val headerText = when {
                                            isMonthly -> "Cobertura do mês"
                                            b.dueDate != null -> "Sai da ${b.label} (venc. ${b.dueDate.format(dateBr)})"
                                            else -> "Sai da ${b.label}"
                                        }
                                        val totalAllText = if (b.cardsCountInQuinzena > 1) {
                                            val totalFmt = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(b.allInvoicesInQuinzenaCents)
                                            if (isMonthly) {
                                                "Total de ${b.cardsCountInQuinzena} faturas no mês: $totalFmt"
                                            } else {
                                                "Total de ${b.cardsCountInQuinzena} faturas na ${b.label}: $totalFmt"
                                            }
                                        } else null
                                        val statusText = when {
                                            b.isCovered && hideValues ->
                                                if (isMonthly) "Coberta pelo previsto do mês" else "Coberta pela ${b.label}"
                                            b.isCovered ->
                                                if (isMonthly) "Coberta pelo previsto do mês · sobra ${MoneyUtil.formatBrlCents(b.surplusAfterAllCents)}"
                                                else "Coberta pela ${b.label} · sobra prevista ${MoneyUtil.formatBrlCents(b.surplusAfterAllCents)}"
                                            isMonthly && hideValues -> "Previsto do mês não cobre totalmente"
                                            isMonthly -> "Faltam ${MoneyUtil.formatBrlCents(b.shortfallCents)} no previsto do mês"
                                            b.reserveStatus == QuinzenaReserveStatus.FULL_RESERVE_POSSIBLE && hideValues ->
                                                "Requer reserva na ${b.previousPeriodLabel}"
                                            b.reserveStatus == QuinzenaReserveStatus.FULL_RESERVE_POSSIBLE ->
                                                "Faltam ${MoneyUtil.formatBrlCents(b.shortfallCents)} na ${b.label} · reserve ${MoneyUtil.formatBrlCents(b.suggestedReserveCents)} na ${b.previousPeriodLabel}"
                                            b.reserveStatus == QuinzenaReserveStatus.PARTIAL_RESERVE_ONLY && hideValues ->
                                                "A ${b.previousPeriodLabel} cobre só parte da falta"
                                            b.reserveStatus == QuinzenaReserveStatus.PARTIAL_RESERVE_ONLY ->
                                                "Faltam ${MoneyUtil.formatBrlCents(b.shortfallCents)} na ${b.label} · reserve até ${MoneyUtil.formatBrlCents(b.suggestedReserveCents)} na ${b.previousPeriodLabel} (ainda faltam ${MoneyUtil.formatBrlCents(b.uncoveredShortfallCents)})"
                                            b.reserveStatus == QuinzenaReserveStatus.PREVIOUS_PASSED && hideValues ->
                                                "Falta na ${b.label} (${b.previousPeriodLabel} já encerrou)"
                                            b.reserveStatus == QuinzenaReserveStatus.PREVIOUS_PASSED ->
                                                "Faltam ${MoneyUtil.formatBrlCents(b.shortfallCents)} na ${b.label} (${b.previousPeriodLabel} já encerrou)"
                                            hideValues -> "Falta na ${b.label} (${b.previousPeriodLabel} sem sobra)"
                                            else -> "Faltam ${MoneyUtil.formatBrlCents(b.shortfallCents)} na ${b.label} (${b.previousPeriodLabel} sem sobra)"
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = bg,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = headerText,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = fg
                                                )
                                                if (totalAllText != null) {
                                                    TnumText(
                                                        text = totalAllText,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = fg.copy(alpha = 0.9f)
                                                    )
                                                }
                                                TnumText(
                                                    text = statusText,
                                                    fontSize = 11.5.sp,
                                                    color = fg
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { showSimulatorSheet = true },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, colors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Calculate, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Simular compra (Posso parcelar?)", fontWeight = FontWeight.SemiBold)
                        }

                        if (scopeSummary.pendingTotalCents > 0L) {
                            Button(
                                onClick = { showPayFullDialog = true },
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (hideValues) "Pagar fatura" else "Pagar fatura (${MoneyUtil.formatBrlCents(scopeSummary.pendingTotalCents)})",
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        } else if (canReopen) {
                            OutlinedButton(
                                onClick = { showReopenDialog = true },
                                shape = CircleShape,
                                border = BorderStroke(1.dp, colors.primary),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Reabrir fatura", fontWeight = FontWeight.Bold)
                            }
                        }

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (singleScopeActive && scopeSummary.status == InvoiceStatus.OPEN && scopeSummary.pendingTotalCents > 0L) {
                                OutlinedButton(
                                    onClick = { showAdvanceDialog = true },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.FastForward, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Adiantar", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (singleScopeActive && (scopeSummary.status == InvoiceStatus.CLOSED || scopeSummary.status == InvoiceStatus.OVERDUE) && scopeSummary.pendingTotalCents > 1L) {
                                OutlinedButton(
                                    onClick = { showPartialDialog = true },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Parcial", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (activeCards.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showRefundDialog = true },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Replay, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Estorno", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (canReopen && scopeSummary.pendingTotalCents > 0L) {
                                OutlinedButton(
                                    onClick = { showReopenDialog = true },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reabrir", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (selectedCard != null) {
                                OutlinedButton(
                                    onClick = { onEditCardClick(selectedCard) },
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Editar cartão", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }

                        if (!singleScopeActive) {
                            Text(
                                text = "Selecione um cartão no carrossel para adiantar fatura aberta ou fazer pagamento parcial.",
                                fontSize = 11.sp,
                                color = colors.tx2
                            )
                        }

                        if (categoryBreakdown.isNotEmpty()) {
                            HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.7f))
                            Text(
                                text = "Por categoria nesta fatura",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.tx
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                categoryBreakdown.forEach { catItem ->
                                    val catColor = colors.categoryChartColor(CategoryCatalog.categoryKeyOf(catItem.category, comoContaFixa = false))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(catColor)
                                        )
                                        Text(
                                            text = catItem.category,
                                            fontSize = 12.5.sp,
                                            color = colors.tx,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        TnumText(
                                            text = if (hideValues) "••%" else "${catItem.percentInt}%",
                                            fontSize = 11.5.sp,
                                            color = colors.tx2
                                        )
                                        TnumText(
                                            text = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(catItem.amountCents),
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.tx
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.7f))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                InvoiceFilter.ALL to "Todos",
                                InvoiceFilter.ONE_SHOT to "À vista",
                                InvoiceFilter.INSTALLMENTS to "Parceladas",
                                InvoiceFilter.REFUNDS to "Estornos"
                            ).forEach { (filterOpt, label) ->
                                FilterChip(
                                    selected = invoiceFilter == filterOpt,
                                    onClick = { invoiceFilterName = filterOpt.name },
                                    label = { Text(label, fontSize = 11.5.sp) },
                                    shape = CircleShape
                                )
                            }
                        }

                        if (invoiceItems.totalCount == 0) {
                            Text(
                                text = "Nenhum lançamento para este filtro em ${MoneyUtil.formatMesExtenso(mesAtual)}.",
                                fontSize = 13.sp,
                                color = colors.tx2
                            )
                        } else {
                            invoiceItems.fixedBills.forEachIndexed { idx, bill ->
                                if (idx > 0) HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.5f))
                                val isBillPaid = state.paidFixedKeys.contains("$mesAtual|${bill.id}")
                                val resolvedCard = resolveCreditCardFor(bill.cardId, state)
                                val dueDay = effectiveFixedBillDueDay(bill, state)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onEditFixedBill(bill) }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CategoryIconBadge(
                                        key = CategoryCatalog.categoryKeyOf(bill.categoria, comoContaFixa = true),
                                        size = 34.dp
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = bill.nome,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.tx,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append("Fixa · ${bill.categoria}")
                                                if (selectedCard == null && activeCards.size > 1) append(" · ${resolvedCard.nome}")
                                                append(" · Venc. $dueDay")
                                            },
                                            fontSize = 11.sp,
                                            color = colors.tx2
                                        )
                                        EditorialPillBadge(
                                            text = if (isBillPaid) "Fatura paga" else "Na fatura",
                                            containerColor = if (isBillPaid) colors.receita.copy(alpha = 0.14f) else colors.alertaBg,
                                            contentColor = if (isBillPaid) colors.receita else colors.alerta
                                        )
                                    }
                                    TnumText(
                                        text = if (hideValues) "R$ ••••" else "− ${MoneyUtil.formatBrl(bill.valor)}",
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.despesa
                                    )
                                    IconButton(
                                        onClick = { fixedPendingDelete = bill },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Excluir ${bill.nome}", tint = colors.tx2, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            if (invoiceItems.fixedBills.isNotEmpty() && invoiceItems.transactions.isNotEmpty()) {
                                HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.7f))
                            }

                            invoiceItems.transactions.forEachIndexed { idx, tx ->
                                if (idx > 0) HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.5f))
                                val isCreditAbatement = tx.creditEntryType == CreditEntryType.REFUND || tx.creditEntryType == CreditEntryType.ADVANCE
                                val isPaid = tx.status == PaymentStatus.PAID_OR_RECEIVED
                                val resolvedCard = resolveCreditCardFor(tx.cardId, state)
                                val entryTypeBadge = when (tx.creditEntryType) {
                                    CreditEntryType.REFUND -> "Estorno"
                                    CreditEntryType.ADVANCE -> "Adiantamento"
                                    CreditEntryType.CARRYOVER -> "Saldo restante"
                                    CreditEntryType.CHARGE -> "Encargos"
                                    CreditEntryType.PURCHASE -> null
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { onEditTx(tx) }
                                        .padding(vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CategoryIconBadge(
                                        key = CategoryCatalog.categoryKeyOf(tx.categoria, comoContaFixa = false),
                                        size = 34.dp
                                    )
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = tx.nome,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.tx,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = buildString {
                                                append(formatShortDayMonth(tx.dataIso))
                                                append(" · ${tx.categoria}")
                                                if (selectedCard == null && activeCards.size > 1) append(" · ${resolvedCard.nome}")
                                            },
                                            fontSize = 11.sp,
                                            color = colors.tx2
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            EditorialPillBadge(
                                                text = if (isPaid) "Fatura paga" else "Na fatura",
                                                containerColor = if (isPaid) colors.receita.copy(alpha = 0.14f) else colors.alertaBg,
                                                contentColor = if (isPaid) colors.receita else colors.alerta
                                            )
                                            if (entryTypeBadge != null) {
                                                EditorialPillBadge(
                                                    text = entryTypeBadge,
                                                    containerColor = if (isCreditAbatement) colors.primaryContainer else colors.card2,
                                                    contentColor = if (isCreditAbatement) colors.onPrimaryContainer else colors.tx2
                                                )
                                            }
                                        }
                                    }
                                    TnumText(
                                        text = if (hideValues) {
                                            "R$ ••••"
                                        } else {
                                            val prefix = if (isCreditAbatement) "+ " else "− "
                                            "$prefix${MoneyUtil.formatBrl(tx.valor)}"
                                        },
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isCreditAbatement) colors.receita else colors.despesa
                                    )
                                    IconButton(
                                        onClick = {
                                            if (tx.installmentGroupId.isNotBlank()) {
                                                val thisYm = tx.effectiveYearMonth()
                                                val thisAndFuture = state.transactions
                                                    .filter {
                                                        it.installmentGroupId == tx.installmentGroupId &&
                                                            it.status == PaymentStatus.PENDING &&
                                                            !it.effectiveYearMonth().isBefore(thisYm)
                                                    }
                                                    .sortedBy { it.effectiveYearMonth() }
                                                    .ifEmpty { listOf(tx) }
                                                installmentTxPendingDelete = tx to thisAndFuture
                                            } else {
                                                txPendingDelete = tx
                                            }
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Excluir ${tx.nome}", tint = colors.tx2, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item(key = "credito-projection") {
                CreditProjectionCard(
                    projection = projection,
                    monthsCount = projectionMonths,
                    onMonthsCountChange = { projectionMonths = it },
                    selectedMonth = mesAtual,
                    hideValues = hideValues,
                    onSelectMonth = onSelectMonth
                )
            }

            item(key = "credito-installments") {
                ActiveInstallmentsCard(
                    groups = activeInstallments,
                    showCardBadge = selectedCard == null && activeCards.size > 1,
                    hideValues = hideValues,
                    onAnticipateClick = { grp -> groupToAnticipate = grp },
                    onDeleteClick = { grp ->
                        val firstPending = grp.pendingInstallments.firstOrNull()
                        if (firstPending != null) {
                            installmentTxPendingDelete = firstPending to grp.pendingInstallments
                        }
                    }
                )
            }
        }

        if (archivedCards.isNotEmpty()) {
            item(key = "credito-archived-section") {
                CleanCard(contentPadding = 16.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Cartões arquivados (${archivedCards.size})",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.tx
                        )
                        archivedCards.forEach { card ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.card2,
                                border = BorderStroke(1.dp, colors.cardBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    BankIconBadge(card = card, size = 30.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = card.nome,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.tx,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Fecha dia ${card.diaFechamento} · Vence dia ${card.diaVencimento}",
                                            fontSize = 11.sp,
                                            color = colors.tx2
                                        )
                                    }
                                    Button(
                                        onClick = { onUnarchiveCard(card.id) },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Filled.Restore, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Restaurar", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPayFullDialog) {
        PayFullInvoiceDialog(
            titleLabel = scopeDisplayTitle,
            invoiceYm = mesAtual,
            pendingAmountCents = scopeSummary.pendingTotalCents,
            pendingItemsCount = scopeSummary.pendingItemCount,
            hideValues = hideValues,
            onDismiss = { showPayFullDialog = false },
            onConfirm = { method ->
                showPayFullDialog = false
                onPayInvoiceFull(mesAtual, effectiveSelectedCardId, method)
            }
        )
    }

    if (showReopenDialog) {
        ReopenInvoiceDialog(
            titleLabel = scopeDisplayTitle,
            invoiceYm = mesAtual,
            refundBalanceCents = refundBalanceCents,
            hideValues = hideValues,
            onDismiss = { showReopenDialog = false },
            onConfirm = {
                showReopenDialog = false
                onReopenInvoice(mesAtual, effectiveSelectedCardId)
            }
        )
    }

    if (showAdvanceDialog && singleScopeActive) {
        AdvanceOpenInvoiceDialog(
            cardName = selectedCard?.nome ?: "Fatura",
            invoiceYm = mesAtual,
            maxAmountCents = scopeSummary.pendingTotalCents,
            hideValues = hideValues,
            onDismiss = { showAdvanceDialog = false },
            onConfirm = { amountCents, method ->
                showAdvanceDialog = false
                onAdvanceOpenInvoice(mesAtual, singleScopeCardIdForOps, amountCents, method)
            }
        )
    }

    if (showPartialDialog && singleScopeActive) {
        PartialPaymentInvoiceDialog(
            cardName = selectedCard?.nome ?: "Fatura",
            invoiceYm = mesAtual,
            pendingAmountCents = scopeSummary.pendingTotalCents,
            hideValues = hideValues,
            onDismiss = { showPartialDialog = false },
            onConfirm = { paidCents, chargesCents, method ->
                showPartialDialog = false
                onPayInvoicePartial(mesAtual, singleScopeCardIdForOps, paidCents, chargesCents, method)
            }
        )
    }

    if (showRefundDialog && activeCards.isNotEmpty()) {
        RecordRefundDialog(
            activeCards = activeCards,
            initialCardId = selectedCard?.id ?: activeCards.first().id,
            invoiceYm = mesAtual,
            onDismiss = { showRefundDialog = false },
            onConfirm = { cardId, nome, valorCents, categoria ->
                showRefundDialog = false
                onRecordRefund(cardId, mesAtual, nome, valorCents, categoria)
            }
        )
    }

    groupToAnticipate?.let { grp ->
        AnticipateInstallmentsDialog(
            group = grp,
            state = state,
            referenceDate = referenceDate,
            hideValues = hideValues,
            onDismiss = { groupToAnticipate = null },
            onConfirm = { count, fromEnd, targetYm, discountCents ->
                groupToAnticipate = null
                onAnticipateInstallments(grp.groupId, count, fromEnd, targetYm, discountCents)
            }
        )
    }

    installmentTxPendingDelete?.let { (thisTx, thisAndFuture) ->
        DeleteInstallmentChoiceDialog(
            title = thisTx.nome,
            thisItem = thisTx,
            thisAndFutureItems = thisAndFuture,
            hideValues = hideValues,
            onDismiss = { installmentTxPendingDelete = null },
            onDeleteOnlyThis = {
                installmentTxPendingDelete = null
                onDeleteTx(thisTx)
            },
            onDeleteThisAndFuture = {
                installmentTxPendingDelete = null
                onDeleteTxBatch(thisAndFuture)
            }
        )
    }

    txPendingDelete?.let { tx ->
        AlertDialog(
            onDismissRequest = { txPendingDelete = null },
            containerColor = colors.card,
            title = { Text("Excluir lançamento?", fontWeight = FontWeight.Bold, color = colors.tx) },
            text = {
                Text(
                    text = "Deseja excluir '${tx.nome}' (${if (hideValues) "R$ ••••" else MoneyUtil.formatBrl(tx.valor)})?",
                    fontSize = 14.sp,
                    color = colors.tx2
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        txPendingDelete = null
                        onDeleteTx(tx)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.despesa, contentColor = colors.onDespesa)
                ) { Text("Excluir", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { txPendingDelete = null }) {
                    Text("Cancelar", color = colors.tx2)
                }
            }
        )
    }

    fixedPendingDelete?.let { bill ->
        AlertDialog(
            onDismissRequest = { fixedPendingDelete = null },
            containerColor = colors.card,
            title = { Text("Excluir conta fixa?", fontWeight = FontWeight.Bold, color = colors.tx) },
            text = {
                Text(
                    text = "Deseja remover '${bill.nome}' (${if (hideValues) "R$ ••••" else MoneyUtil.formatBrl(bill.valor)}) de todos os meses?",
                    fontSize = 14.sp,
                    color = colors.tx2
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        fixedPendingDelete = null
                        onDeleteFixedBill(bill)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.despesa, contentColor = colors.onDespesa)
                ) { Text("Excluir", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { fixedPendingDelete = null }) {
                    Text("Cancelar", color = colors.tx2)
                }
            }
        )
    }

    if (showSimulatorSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSimulatorSheet = false },
            sheetState = sheetState,
            containerColor = colors.card
        ) {
            InstallmentSimulatorSheet(
                state = state,
                initialCardId = singleScopeCardIdForOps,
                referenceDate = referenceDate,
                onAddCardClick = {
                    showSimulatorSheet = false
                    onAddCardClick()
                },
                onDismiss = { showSimulatorSheet = false }
            )
        }
    }
}
