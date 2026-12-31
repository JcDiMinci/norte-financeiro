package com.financasquinzenal.app.ui.screens.lancamentos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.FixedIncome
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.NEAR_LIMIT_PERCENT
import com.financasquinzenal.app.domain.rules.advancedFixedTransactionsForMonth
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.effectiveCreditCardsOf
import com.financasquinzenal.app.domain.rules.effectiveFixedBillCashDay
import com.financasquinzenal.app.domain.rules.effectiveFixedBillDueDay
import com.financasquinzenal.app.domain.rules.formatMesCurtoRollover
import com.financasquinzenal.app.domain.rules.isCreditPaymentMethod
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import com.financasquinzenal.app.domain.rules.signedCategoryExpenseCents
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.CardOverflowMenu
import com.financasquinzenal.app.ui.components.CategoryIconBadge
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.EditorialPillBadge
import com.financasquinzenal.app.ui.components.EditorialProgressBar
import com.financasquinzenal.app.ui.components.EditorialSegmentedTabs
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.format.formatShortDay
import com.financasquinzenal.app.ui.format.formatShortDayMonth
import com.financasquinzenal.app.ui.home.calcularDiasAteVencimento
import com.financasquinzenal.app.ui.screens.common.calculateMonthlySnapshot
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

internal fun calculateLancamentosFilterMatches(
    showFixas: Boolean,
    showDiarias: Boolean,
    showCredito: Boolean,
    showReceitas: Boolean,
    filteredFixedBillsCount: Int,
    filteredDespesasVarCount: Int,
    scopedFilteredCreditoCount: Int,
    scopedFilteredCreditFixedCount: Int,
    filteredReceitasCount: Int,
    filteredFixedIncomesCount: Int
): Int {
    val fixasCount = if (showFixas) filteredFixedBillsCount else 0
    val diariasCount = if (showDiarias) filteredDespesasVarCount else 0
    val creditoOnlyCount = if (showCredito && !showDiarias) {
        scopedFilteredCreditoCount + scopedFilteredCreditFixedCount
    } else {
        0
    }
    val receitasCount = if (showReceitas) {
        filteredReceitasCount + filteredFixedIncomesCount
    } else {
        0
    }
    return fixasCount + diariasCount + creditoOnlyCount + receitasCount
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LancamentosScreen(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    transactionsByMonth: Map<YearMonth, List<TransactionItem>> = emptyMap(),
    transactionsByInstallmentGroup: Map<String, List<TransactionItem>> = emptyMap(),
    selectedFilter: Int,
    onFilterSelected: (Int) -> Unit,
    onToggleFixedPaid: (String) -> Unit,
    onUpsertFixed: (FixedBill) -> Unit,
    onSplitFixedFromMonth: ((String, FixedBill, YearMonth) -> Unit)? = null,
    onEndFixedFromMonth: ((String, YearMonth) -> Unit)? = null,
    onDeleteFixed: (FixedBill) -> Unit,
    onToggleTxStatus: (TransactionItem) -> Unit,
    onEditTx: (TransactionItem) -> Unit,
    onDeleteTx: (TransactionItem) -> Unit,
    onDeleteTxBatch: (List<TransactionItem>) -> Unit = { items -> items.forEach(onDeleteTx) },
    onLancarSalarioPadrao: () -> Unit,
    onOpenNewTx: (TransactionType) -> Unit,
    onOpenNewCredit: () -> Unit = { onOpenNewTx(TransactionType.EXPENSE) },
    onPayCreditInvoice: (YearMonth) -> Unit = {},
    onReopenCreditInvoice: (YearMonth) -> Unit = {},
    onAdvanceFixedBill: (FixedBill, YearMonth, BigDecimal, String) -> Unit = { _, _, _, _ -> },
    onUndoAdvanceFixedBill: (TransactionItem) -> Unit = {},
    onAdvanceCreditTx: (TransactionItem, Boolean, BigDecimal, String) -> Unit = { _, _, _, _ -> },
    onToggleFixedIncomeReceived: (String) -> Unit = {},
    onUpsertFixedIncome: (FixedIncome) -> Unit = {},
    onSplitFixedIncomeFromMonth: ((String, FixedIncome, YearMonth) -> Unit)? = null,
    onEndFixedIncomeFromMonth: ((String, YearMonth) -> Unit)? = null,
    onDeleteFixedIncome: (FixedIncome) -> Unit = {},
    onPayCreditInvoiceForCard: ((YearMonth, String?) -> Unit)? = null,
    onReopenCreditInvoiceForCard: ((YearMonth, String?) -> Unit)? = null,
    onOpenNewCreditForCard: ((String?) -> Unit)? = null,
    onSelectMonth: ((YearMonth) -> Unit)? = null,
    referenceDate: LocalDate = LocalDate.now(),
    onCreditFixedClick: ((FixedBill) -> Unit)? = null,
    onOpenCreditoTab: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    requestedCategoryFilter: String? = null,
    requestedCategoryFilterToken: Int = 0,
    onConsumedCategoryFilter: () -> Unit = {}
) {
    val colors = FinanceTheme.colors
    val ocultar = state.settings.ocultarSaldos
    val ymStr = mesAtual.toString()
    val hojeYm = YearMonth.from(referenceDate)
    val isFutureMonth = mesAtual.isAfter(hojeYm)
    var editingFixedBill by remember { mutableStateOf<FixedBill?>(null) }
    var isNewFixedBill by remember { mutableStateOf(false) }
    var fixedBillPendingDelete by remember { mutableStateOf<FixedBill?>(null) }
    var editingFixedIncome by remember { mutableStateOf<FixedIncome?>(null) }
    var isNewFixedIncome by remember { mutableStateOf(false) }
    var fixedIncomePendingDelete by remember { mutableStateOf<FixedIncome?>(null) }
    var installmentTxPendingDelete by remember { mutableStateOf<TransactionItem?>(null) }
    var fixedBillToAdvance by remember { mutableStateOf<FixedBill?>(null) }

    val advancedFixedMap = remember(mesAtual, state.transactions) {
        advancedFixedTransactionsForMonth(mesAtual, state.transactions)
    }
    val advancedFixedBills = remember(mesAtual, state.fixedBills, advancedFixedMap) {
        state.fixedBills.filter { it.id in advancedFixedMap.keys }
    }

    val requestDeleteTx: (TransactionItem) -> Unit = { tx ->
        if (tx.installmentGroupId.isNotBlank()) {
            installmentTxPendingDelete = tx
        } else {
            onDeleteTx(tx)
        }
    }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var statusFilter by rememberSaveable { mutableIntStateOf(0) } // 0 = Todos | 1 = Pendentes | 2 = Pagos
    var selectedCategoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var sortByHighestValue by rememberSaveable { mutableStateOf(false) } // false = Mais recentes/vencimento | true = Maior valor

    LaunchedEffect(requestedCategoryFilterToken) {
        if (requestedCategoryFilterToken > 0 && !requestedCategoryFilter.isNullOrBlank()) {
            searchQuery = ""
            statusFilter = 0
            selectedCategoryFilter = requestedCategoryFilter
            onConsumedCategoryFilter()
        }
    }

    val hasActiveFilter = searchQuery.isNotBlank() || statusFilter != 0 || selectedCategoryFilter != null

    val effectiveCards = remember(
        state.creditCards,
        state.settings.diaFechamentoCartao,
        state.settings.diaVencimentoCartao
    ) {
        effectiveCreditCardsOf(state)
    }

    val snapshot = remember(
        mesAtual,
        hojeYm,
        txsDoMes,
        advancedFixedMap,
        state.fixedBills,
        state.paidFixedKeys,
        state.fixedIncomes,
        state.receivedFixedIncomeKeys,
        state.settings.salarioDia01,
        state.settings.salarioDia15,
        state.settings.mensalUnico,
        state.settings.tetoVariavel,
        state.settings.colchaoValor,
        state.settings.colchaoMeses,
        state.settings.budgetAllocation
    ) {
        calculateMonthlySnapshot(mesAtual, state, txsDoMes, hojeYm = hojeYm)
    }

    val activeFixedBills = snapshot.activeFixedBills
    val despesasVar = snapshot.despesasVar
    val receitas = snapshot.receitas
    val fixTotal = snapshot.fixTotal
    val varTotal = snapshot.varTotal
    val baseRenda = snapshot.baseRenda
    val tetoDiarioAtivo = snapshot.tetoDiarioAtivo

    val queryTrim = searchQuery.trim()
    val filteredFixedBills = remember(
        activeFixedBills,
        state.paidFixedKeys,
        ymStr,
        queryTrim,
        statusFilter,
        selectedCategoryFilter,
        sortByHighestValue
    ) {
        val base = activeFixedBills.filter { bill ->
            val isPaid = state.paidFixedKeys.contains("$ymStr|${bill.id}")
            val matchesQuery = queryTrim.isEmpty() ||
                    bill.nome.contains(queryTrim, ignoreCase = true) ||
                    bill.categoria.contains(queryTrim, ignoreCase = true) ||
                    bill.formaPagamento.contains(queryTrim, ignoreCase = true)
            val matchesStatus = when (statusFilter) {
                1 -> !isPaid
                2 -> isPaid
                else -> true
            }
            val matchesCat = selectedCategoryFilter == null ||
                    bill.categoria.equals(selectedCategoryFilter, ignoreCase = true)
            matchesQuery && matchesStatus && matchesCat
        }
        if (sortByHighestValue) {
            base.sortedWith(compareByDescending<FixedBill> { it.valor }.thenBy { effectiveFixedBillDueDay(it, state) })
        } else {
            base.sortedWith(
                compareBy<FixedBill> { state.paidFixedKeys.contains("$ymStr|${it.id}") }
                    .thenBy { effectiveFixedBillDueDay(it, state) }
                    .thenByDescending { it.valor }
            )
        }
    }

    val filteredDespesasVar = remember(despesasVar, queryTrim, statusFilter, selectedCategoryFilter, sortByHighestValue) {
        val base = despesasVar.filter { tx ->
            val catNorm = CategoryCatalog.normalizeCategory(tx.categoria)
            val isPaid = tx.status == PaymentStatus.PAID_OR_RECEIVED
            val matchesQuery = queryTrim.isEmpty() ||
                    tx.nome.contains(queryTrim, ignoreCase = true) ||
                    tx.observacao.contains(queryTrim, ignoreCase = true) ||
                    catNorm.contains(queryTrim, ignoreCase = true) ||
                    tx.formaPagamento.contains(queryTrim, ignoreCase = true)
            val matchesStatus = when (statusFilter) {
                1 -> !isPaid
                2 -> isPaid
                else -> true
            }
            val matchesCat = selectedCategoryFilter == null ||
                    catNorm.equals(CategoryCatalog.normalizeCategory(selectedCategoryFilter!!), ignoreCase = true)
            matchesQuery && matchesStatus && matchesCat
        }
        if (sortByHighestValue) {
            base.sortedWith(compareByDescending<TransactionItem> { it.valor }.thenByDescending { it.dataIso })
        } else {
            base.sortedWith(compareByDescending<TransactionItem> { it.dataIso }.thenByDescending { it.valor })
        }
    }

    val filteredReceitas = remember(receitas, queryTrim, statusFilter, selectedCategoryFilter, sortByHighestValue) {
        val base = receitas.filter { tx ->
            val isPaid = tx.status == PaymentStatus.PAID_OR_RECEIVED
            val matchesQuery = queryTrim.isEmpty() ||
                    tx.nome.contains(queryTrim, ignoreCase = true) ||
                    tx.observacao.contains(queryTrim, ignoreCase = true) ||
                    tx.categoria.contains(queryTrim, ignoreCase = true) ||
                    tx.formaPagamento.contains(queryTrim, ignoreCase = true)
            val matchesStatus = when (statusFilter) {
                1 -> !isPaid
                2 -> isPaid
                else -> true
            }
            val matchesCat = selectedCategoryFilter == null ||
                    CategoryCatalog.normalizeIncomeCategory(tx.categoria)
                        .equals(CategoryCatalog.normalizeIncomeCategory(selectedCategoryFilter!!), ignoreCase = true)
            matchesQuery && matchesStatus && matchesCat
        }
        if (sortByHighestValue) {
            base.sortedWith(compareByDescending<TransactionItem> { it.valor }.thenByDescending { it.dataIso })
        } else {
            base.sortedWith(compareByDescending<TransactionItem> { it.dataIso }.thenByDescending { it.valor })
        }
    }

    val filteredFixedIncomes = remember(
        snapshot.activeFixedIncomes,
        state.receivedFixedIncomeKeys,
        ymStr,
        queryTrim,
        statusFilter,
        selectedCategoryFilter,
        sortByHighestValue
    ) {
        val base = snapshot.activeFixedIncomes.filter { inc ->
            val isReceived = state.receivedFixedIncomeKeys.contains("$ymStr|${inc.id}")
            val matchesQuery = queryTrim.isEmpty() ||
                inc.nome.contains(queryTrim, ignoreCase = true) ||
                inc.categoria.contains(queryTrim, ignoreCase = true) ||
                inc.formaRecebimento.contains(queryTrim, ignoreCase = true)
            val matchesStatus = when (statusFilter) {
                1 -> !isReceived
                2 -> isReceived
                else -> true
            }
            val matchesCat = selectedCategoryFilter == null ||
                CategoryCatalog.normalizeIncomeCategory(inc.categoria)
                    .equals(CategoryCatalog.normalizeIncomeCategory(selectedCategoryFilter!!), ignoreCase = true)
            matchesQuery && matchesStatus && matchesCat
        }
        if (sortByHighestValue) {
            base.sortedWith(compareByDescending<FixedIncome> { it.valor }.thenBy { it.diaRecebimento })
        } else {
            base.sortedWith(
                compareBy<FixedIncome> { state.receivedFixedIncomeKeys.contains("$ymStr|${it.id}") }
                    .thenBy { it.diaRecebimento }
                    .thenByDescending { it.valor }
            )
        }
    }

    val safeFilter = selectedFilter.coerceIn(0, 3)
    val showFixas = safeFilter == 0 || safeFilter == 3
    val showDiarias = safeFilter == 1 || safeFilter == 3
    val showCredito = false
    val showReceitas = safeFilter == 2 || safeFilter == 3
    val isIncomeOnlyTab = safeFilter == 2
    val categoryFilterOptions = remember(safeFilter, state.customCategories) {
        when (safeFilter) {
            2 -> CategoryCatalog.incomeCategories
            3 -> (CategoryCatalog.expenseCategories + CategoryCatalog.incomeCategories).distinct()
            else -> CategoryCatalog.expenseCategories
        }
    }
    LaunchedEffect(safeFilter) {
        val currentCat = selectedCategoryFilter
        if (currentCat != null && categoryFilterOptions.none { it.equals(currentCat, ignoreCase = true) }) {
            selectedCategoryFilter = null
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 172.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            EditorialSegmentedTabs(
                options = listOf("Fixas", "Diárias", "Receitas", "Todos"),
                selectedIndex = safeFilter,
                onSelected = onFilterSelected
            )
        }

        item(key = "credito-tab-shortcut") {
            CleanCard(contentPadding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CreditCard,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Faturas e cartões agora ficam na aba Crédito.",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onOpenCreditoTab,
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.primary),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Text("Abrir Crédito", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = colors.primary)
                    }
                }
            }
        }

        // BARRA DE BUSCA E FILTROS RÁPIDOS
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = "Buscar descrição, observação ou categoria...",
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = "Buscar",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = "Limpar busca",
                                    tint = colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.card,
                        unfocusedContainerColor = colors.card,
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.cardBorder.copy(alpha = 0.85f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf(
                        Pair(0, "Todos"),
                        Pair(1, "Pendentes"),
                        Pair(2, if (isIncomeOnlyTab) "Recebidos" else "Pagos")
                    ).forEach { (idxSt, labelSt) ->
                        FilterChip(
                            selected = statusFilter == idxSt,
                            onClick = { statusFilter = idxSt },
                            label = { Text(labelSt, fontSize = 11.sp) },
                            shape = CircleShape
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(colors.cardBorder)
                    )

                    FilterChip(
                        selected = sortByHighestValue,
                        onClick = { sortByHighestValue = !sortByHighestValue },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.SwapVert,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = {
                            Text(
                                text = if (sortByHighestValue) "Maior valor" else if (selectedFilter == 0) "Por vencimento" else "Mais recentes",
                                fontSize = 11.sp
                            )
                        },
                        shape = CircleShape
                    )

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .height(20.dp)
                            .background(colors.cardBorder)
                    )

                    categoryFilterOptions.forEach { cat ->
                        val isCatSel = selectedCategoryFilter == cat
                        val isIncomeCategoryChip = isIncomeOnlyTab || (
                            CategoryCatalog.incomeCategories.any { it.equals(cat, ignoreCase = true) } &&
                                !cat.equals("Outros", ignoreCase = true)
                        )
                        val dotColor = if (isIncomeCategoryChip) {
                            colors.income
                        } else {
                            colors.categoryChartColor(CategoryCatalog.categoryKeyOf(cat, comoContaFixa = false))
                        }
                        FilterChip(
                            selected = isCatSel,
                            onClick = {
                                selectedCategoryFilter = if (isCatSel) null else cat
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            },
                            label = { Text(cat, fontSize = 11.sp) },
                            shape = CircleShape
                        )
                    }
                }

                if (hasActiveFilter) {
                    val totalMatches = calculateLancamentosFilterMatches(
                        showFixas = showFixas,
                        showDiarias = showDiarias,
                        showCredito = showCredito,
                        showReceitas = showReceitas,
                        filteredFixedBillsCount = filteredFixedBills.size,
                        filteredDespesasVarCount = filteredDespesasVar.size,
                        scopedFilteredCreditoCount = 0,
                        scopedFilteredCreditFixedCount = 0,
                        filteredReceitasCount = filteredReceitas.size,
                        filteredFixedIncomesCount = filteredFixedIncomes.size
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(colors.cardSecondary)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$totalMatches ${if (totalMatches == 1) "resultado encontrado" else "resultados encontrados"}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary
                        )
                        TextButton(
                            onClick = {
                                searchQuery = ""
                                statusFilter = 0
                                selectedCategoryFilter = null
                            },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Limpar filtros",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.primary
                            )
                        }
                    }
                    if (totalMatches == 0) {
                        CleanCard {
                            Text(
                                text = "Nenhum lançamento encontrado para os filtros selecionados.",
                                fontSize = 13.sp,
                                color = colors.textSecondary
                            )
                        }
                    }
                }
            }
        }

        // 1. DESPESAS FIXAS
        if (showFixas) {
            item {
                val filteredFixTotal = filteredFixedBills.fold(MoneyUtil.ZERO) { acc, f -> acc + f.valor }
                val paidFixedCount = activeFixedBills.count { state.paidFixedKeys.contains("$ymStr|${it.id}") }
                val pendingFixTotal = activeFixedBills
                    .filterNot { state.paidFixedKeys.contains("$ymStr|${it.id}") }
                    .fold(MoneyUtil.ZERO) { acc, b -> acc + b.valor }
                val fixSubtitle = when {
                    hasActiveFilter -> "Subtotal filtrado: ${MoneyUtil.formatBrl(filteredFixTotal, ocultar)}"
                    activeFixedBills.isNotEmpty() && paidFixedCount >= activeFixedBills.size ->
                        "Todas pagas · Total ${MoneyUtil.formatBrl(fixTotal, ocultar)}"
                    activeFixedBills.isNotEmpty() ->
                        "$paidFixedCount de ${activeFixedBills.size} pagas · Faltam ${MoneyUtil.formatBrl(pendingFixTotal, ocultar)}"
                    else -> "Total fixo: ${MoneyUtil.formatBrl(fixTotal, ocultar)}"
                }
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Despesas fixas (${filteredFixedBills.size})",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            TnumText(
                                text = fixSubtitle,
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        }
                        FilledTonalButton(
                            onClick = {
                                isNewFixedBill = true
                                editingFixedBill = FixedBill(
                                    id = UUID.randomUUID().toString(),
                                    nome = "",
                                    categoria = "Moradia",
                                    valor = MoneyUtil.ZERO,
                                    diaVencimento = 10,
                                    formaPagamento = "Pix",
                                    inicioYm = mesAtual.toString()
                                )
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.cardSecondary,
                                contentColor = colors.primary
                            )
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Nova fixa", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    if (filteredFixedBills.isEmpty()) {
                        Text(
                            text = if (hasActiveFilter) {
                                "Nenhuma despesa fixa corresponde aos filtros aplicados."
                            } else {
                                "Nenhuma despesa fixa vigente neste mês. Toque em + Nova fixa para adicionar."
                            },
                            fontSize = 14.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        filteredFixedBills.forEachIndexed { idx, bill ->
                            if (idx > 0) {
                                HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.cardBorder.copy(alpha = 0.6f))
                            }
                            val isPaid = state.paidFixedKeys.contains("$ymStr|${bill.id}")
                            val isCreditBill = isCreditPaymentMethod(bill.formaPagamento)
                            val effectiveDueDay = effectiveFixedBillDueDay(bill, state)
                            val billFormaLabel = if (isCreditBill && effectiveCards.size > 1) {
                                "${bill.formaPagamento} (${resolveCreditCardFor(bill.cardId, state).nome})"
                            } else {
                                bill.formaPagamento
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        isNewFixedBill = false
                                        editingFixedBill = bill
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CategoryIconBadge(
                                        key = CategoryCatalog.categoryKeyOf(bill.categoria, comoContaFixa = true),
                                        tintOverride = colors.tx2
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bill.nome,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "${bill.categoria} • $billFormaLabel",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary
                                        )
                                    }
                                    TnumText(
                                        text = "- ${MoneyUtil.formatBrl(bill.valor, ocultar)}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.expense
                                    )
                                }

                                Spacer(Modifier.height(4.dp))

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    FlowRow(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier.align(Alignment.CenterVertically)
                                        ) {
                                            EditorialPillBadge(
                                                text = if (isCreditBill) "Fat. dia $effectiveDueDay" else "Dia ${bill.diaVencimento}",
                                                containerColor = colors.cardSecondary,
                                                contentColor = colors.textSecondary
                                            )
                                        }
                                        val daysUntilDue = calcularDiasAteVencimento(referenceDate, mesAtual, effectiveDueDay)
                                        val statusText = when {
                                            isCreditBill && isPaid -> "Fatura paga"
                                            isCreditBill -> "Na fatura"
                                            isPaid -> "Paga"
                                            daysUntilDue < 0 -> "Atrasada"
                                            daysUntilDue == 0 -> "Hoje"
                                            else -> "Pendente"
                                        }
                                        val statusBg = when {
                                            isPaid -> colors.income.copy(alpha = 0.14f)
                                            isCreditBill -> colors.alertContainer
                                            daysUntilDue < 0 -> colors.expense.copy(alpha = 0.14f)
                                            else -> colors.alertContainer
                                        }
                                        val statusFg = when {
                                            isPaid -> colors.income
                                            isCreditBill -> colors.alert
                                            daysUntilDue < 0 -> colors.expense
                                            else -> colors.alert
                                        }
                                        val statusAction: () -> Unit = if (isCreditBill) {
                                            { onCreditFixedClick?.invoke(bill) ?: onOpenCreditoTab() }
                                        } else {
                                            { onToggleFixedPaid(bill.id) }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.CenterVertically)
                                                .heightIn(min = 32.dp)
                                                .clip(CircleShape)
                                                .clickable(role = Role.Button, onClick = statusAction),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            EditorialPillBadge(
                                                text = statusText,
                                                containerColor = statusBg,
                                                contentColor = statusFg
                                            )
                                        }
                                        if (isFutureMonth && !isPaid) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.CenterVertically)
                                                    .heightIn(min = 32.dp)
                                                    .clip(CircleShape)
                                                    .clickable(role = Role.Button) { fixedBillToAdvance = bill },
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                EditorialPillBadge(
                                                    text = "Antecipar",
                                                    containerColor = colors.primaryContainer,
                                                    contentColor = colors.onPrimaryContainer
                                                )
                                            }
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (isCreditBill) {
                                            IconButton(
                                                onClick = { onCreditFixedClick?.invoke(bill) ?: onOpenCreditoTab() },
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isPaid) Icons.Filled.CheckCircle else Icons.Filled.CreditCard,
                                                    contentDescription = "Abrir fatura do cartão",
                                                    tint = if (isPaid) colors.income else colors.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        } else {
                                            IconButton(
                                                onClick = { onToggleFixedPaid(bill.id) },
                                                modifier = Modifier.size(44.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isPaid) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                                    contentDescription = "Marcar conta fixa como paga",
                                                    tint = if (isPaid) colors.income else colors.textSecondary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        CardOverflowMenu(
                                            contentDescription = "Opções da conta fixa ${bill.nome}",
                                            onEdit = {
                                                isNewFixedBill = false
                                                editingFixedBill = bill
                                            },
                                            onDelete = { fixedBillPendingDelete = bill }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (advancedFixedBills.isNotEmpty()) {
                        HorizontalDivider(Modifier.padding(vertical = 12.dp), color = colors.cardBorder)
                        Text(
                            text = "Antecipadas em outro mês (${advancedFixedBills.size})",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textSecondary
                        )
                        Spacer(Modifier.height(8.dp))
                        advancedFixedBills.forEachIndexed { advIdx, bill ->
                            val advTx = advancedFixedMap[bill.id] ?: return@forEachIndexed
                            if (advIdx > 0) {
                                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.cardBorder.copy(alpha = 0.6f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CategoryIconBadge(
                                    key = CategoryCatalog.categoryKeyOf(bill.categoria, comoContaFixa = true),
                                    tintOverride = colors.income
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = bill.nome,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textPrimary
                                    )
                                    EditorialPillBadge(
                                        text = "Antecipada em ${formatMesCurtoRollover(advTx.effectiveYearMonth())}",
                                        containerColor = colors.income.copy(alpha = 0.14f),
                                        contentColor = colors.income
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    TnumText(
                                        text = MoneyUtil.formatBrl(advTx.valor, ocultar),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.textSecondary
                                    )
                                    TextButton(
                                        onClick = { onUndoAdvanceFixedBill(advTx) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        modifier = Modifier.heightIn(min = 36.dp)
                                    ) {
                                        Text(
                                            text = "Desfazer",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. DESPESAS DIÁRIAS + ORÇAMENTO UNIFICADO (COM RITMO QUINZENAL)
        if (showDiarias) {
            item {
                val quinzenaPlan = remember(mesAtual, state, txsDoMes, referenceDate) {
                    if (!state.settings.mensalUnico) {
                        calcularPlanoOrcamentoQuinzenal(
                            mesAtual = mesAtual,
                            state = state,
                            txsPreFiltradas = txsDoMes,
                            hoje = referenceDate
                        )
                    } else null
                }
                val activeQ = quinzenaPlan?.activeQuinzena
                val hasVariableBudget = (quinzenaPlan?.monthlyVariableLimit ?: tetoDiarioAtivo) > MoneyUtil.ZERO
                val targetLimit = activeQ?.variableLimitEffective ?: tetoDiarioAtivo
                val targetSpent = activeQ?.variableSpent ?: varTotal
                val saldoLivre = (targetLimit - targetSpent).max(MoneyUtil.ZERO)
                val excedido = hasVariableBudget && targetSpent > targetLimit
                val ratio = when {
                    hasVariableBudget && targetLimit > MoneyUtil.ZERO ->
                        (targetSpent.toFloat() / targetLimit.toFloat()).coerceIn(0f, 1f)
                    hasVariableBudget && targetSpent > MoneyUtil.ZERO -> 1f
                    else -> 0f
                }
                val pctUsado = if (hasVariableBudget && targetLimit > MoneyUtil.ZERO) {
                    ((targetSpent.toFloat() / targetLimit.toFloat()) * 100f).toInt()
                } else 0
                val alertThreshold = NEAR_LIMIT_PERCENT / 100f
                val progressTint = when {
                    !hasVariableBudget -> colors.textSecondary
                    excedido -> colors.expense
                    ratio >= alertThreshold -> colors.alert
                    else -> colors.primary
                }

                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeQ != null) {
                                    "Orçamento da ${activeQ.title} (${"%02d".format(activeQ.startDay)} a ${"%02d".format(activeQ.endDay)})"
                                } else {
                                    "Orçamento de despesas diárias"
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = if (activeQ != null) {
                                    "Renda ${MoneyUtil.formatBrl(activeQ.incomePlanned, ocultar)} − fixas ${MoneyUtil.formatBrl(activeQ.fixedPlanned, ocultar)} nesta quinzena"
                                } else {
                                    "Base mensal: ${MoneyUtil.formatBrl(baseRenda, ocultar)}"
                                },
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        }
                        EditorialPillBadge(
                            text = when {
                                ocultar -> "••%"
                                !hasVariableBudget -> "Sem teto"
                                targetLimit <= MoneyUtil.ZERO && targetSpent > MoneyUtil.ZERO -> "Acima"
                                else -> "$pctUsado%"
                            },
                            containerColor = progressTint.copy(alpha = 0.14f),
                            contentColor = progressTint
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    val dailyBudgetDesc = when {
                        ocultar -> "Orçamento diário: valores ocultos"
                        !hasVariableBudget -> "Despesas diárias: ${MoneyUtil.formatBrl(targetSpent)} gastos (sem teto definido)"
                        else -> "Orçamento diário: ${MoneyUtil.formatBrl(targetSpent)} gastos de ${MoneyUtil.formatBrl(targetLimit)} ($pctUsado%)"
                    }
                    EditorialProgressBar(
                        progress = ratio,
                        fillColor = progressTint,
                        trackColor = colors.cardSecondary,
                        height = 8.dp,
                        modifier = Modifier.semantics { contentDescription = dailyBudgetDesc }
                    )
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = if (activeQ != null) "Gasto na quinzena" else "Gasto diário",
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                            TnumText(
                                text = MoneyUtil.formatBrl(targetSpent, ocultar),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (activeQ != null) "Teto da quinzena" else "Orçamento",
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                            TnumText(
                                text = if (hasVariableBudget) MoneyUtil.formatBrl(targetLimit, ocultar) else "Não definido",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (hasVariableBudget) colors.textPrimary else colors.textSecondary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = when {
                                    !hasVariableBudget -> "Status"
                                    excedido -> "Excedido"
                                    else -> "Disponível"
                                },
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                            TnumText(
                                text = when {
                                    !hasVariableBudget -> "Sem teto"
                                    excedido -> MoneyUtil.formatBrl(targetSpent - targetLimit, ocultar)
                                    else -> MoneyUtil.formatBrl(saldoLivre, ocultar)
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    !hasVariableBudget -> colors.textSecondary
                                    excedido -> colors.expense
                                    else -> colors.income
                                }
                            )
                        }
                    }

                    if (activeQ != null) {
                        Spacer(Modifier.height(10.dp))
                        HorizontalDivider(color = colors.cardBorder.copy(alpha = 0.6f))
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (hasVariableBudget && !excedido && activeQ.dailyRecommended > MoneyUtil.ZERO) {
                                Text(
                                    text = "Média segura: ${MoneyUtil.formatBrl(activeQ.dailyRecommended, ocultar)}/dia até dia ${"%02d".format(activeQ.endDay)}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primary
                                )
                            }
                            TnumText(
                                text = if (hasVariableBudget) {
                                    "Acumulado do mês (${mesAtual.lengthOfMonth()} dias): ${MoneyUtil.formatBrl(varTotal, ocultar)} de ${MoneyUtil.formatBrl(tetoDiarioAtivo, ocultar)}"
                                } else {
                                    "Acumulado do mês (${mesAtual.lengthOfMonth()} dias): ${MoneyUtil.formatBrl(varTotal, ocultar)} (sem teto definido)"
                                },
                                fontSize = 12.sp,
                                color = colors.textSecondary,
                                autoResizeMinFontSize = 9.5.sp
                            )
                        }
                    }
                }
            }

            item {
                val filteredVarTotal = remember(filteredDespesasVar) {
                    MoneyUtil.fromCents(
                        filteredDespesasVar.sumOf { signedCategoryExpenseCents(it) }.coerceAtLeast(0L)
                    )
                }
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Despesas diárias (${filteredDespesasVar.size})",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            if (hasActiveFilter) {
                                TnumText(
                                    text = "Subtotal filtrado: ${MoneyUtil.formatBrl(filteredVarTotal, ocultar)}",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        FilledTonalButton(
                            onClick = { onOpenNewTx(TransactionType.EXPENSE) },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.cardSecondary,
                                contentColor = colors.primary
                            )
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Novo gasto", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    if (filteredDespesasVar.isEmpty()) {
                        Text(
                            text = when {
                                hasActiveFilter -> "Nenhum gasto diário corresponde aos filtros aplicados."
                                tetoDiarioAtivo > MoneyUtil.ZERO -> "Nenhum gasto diário registrado neste mês. Você tem ${MoneyUtil.formatBrl(tetoDiarioAtivo, ocultar)} no orçamento."
                                else -> "Nenhum gasto diário registrado neste mês."
                            },
                            fontSize = 14.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        filteredDespesasVar.forEachIndexed { idx, tx ->
                            if (idx > 0) {
                                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.cardBorder.copy(alpha = 0.6f))
                            }
                            val isPaid = tx.status == PaymentStatus.PAID_OR_RECEIVED
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onEditTx(tx) },
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CategoryIconBadge(
                                        key = CategoryCatalog.categoryKeyOf(tx.categoria, comoContaFixa = false)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = tx.nome,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${formatShortDayMonth(tx.dataIso)} • ${tx.categoria} • ${tx.formaPagamento}",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (tx.observacao.isNotBlank()) {
                                            Text(
                                                text = tx.observacao,
                                                fontSize = 11.sp,
                                                color = colors.textSecondary.copy(alpha = 0.85f),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    TnumText(
                                        text = if (tx.isCredit() && tx.creditEntryType == com.financasquinzenal.app.domain.model.CreditEntryType.REFUND) {
                                            "+ ${MoneyUtil.formatBrl(tx.valor, ocultar)}"
                                        } else {
                                            "- ${MoneyUtil.formatBrl(tx.valor, ocultar)}"
                                        },
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (tx.isCredit() && tx.creditEntryType == com.financasquinzenal.app.domain.model.CreditEntryType.REFUND) {
                                            colors.income
                                        } else {
                                            colors.expense
                                        },
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 52.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) { onToggleTxStatus(tx) },
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        EditorialPillBadge(
                                            text = tx.status.labelFor(TransactionType.EXPENSE),
                                            containerColor = if (isPaid) colors.income.copy(alpha = 0.14f) else colors.alertContainer,
                                            contentColor = if (isPaid) colors.income else colors.alert
                                        )
                                    }
                                    CardOverflowMenu(
                                        contentDescription = "Opções de ${tx.nome}",
                                        onEdit = { onEditTx(tx) },
                                        onDelete = { requestDeleteTx(tx) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // A subaba dedicada de Crédito foi movida para a aba principal Crédito (Fase 2B).
        // As compras no crédito continuam visíveis e pesquisáveis em Diárias e Todos.

        // 4. RECEITAS + DISTRIBUIÇÃO DO ORÇAMENTO
        if (showReceitas) {
            item {
                val filteredFixedIncomeTotal = filteredFixedIncomes.fold(MoneyUtil.ZERO) { acc, i -> acc + i.valor }
                val receivedFixedIncomeCount = snapshot.activeFixedIncomes.count {
                    state.receivedFixedIncomeKeys.contains("$ymStr|${it.id}")
                }
                val pendingFixedIncomeTotal = snapshot.activeFixedIncomes
                    .filterNot { state.receivedFixedIncomeKeys.contains("$ymStr|${it.id}") }
                    .fold(MoneyUtil.ZERO) { acc, i -> acc + i.valor }
                val fixedIncomeSubtitle = when {
                    hasActiveFilter -> "Subtotal filtrado: ${MoneyUtil.formatBrl(filteredFixedIncomeTotal, ocultar)}"
                    snapshot.activeFixedIncomes.isNotEmpty() && receivedFixedIncomeCount >= snapshot.activeFixedIncomes.size ->
                        "Todas recebidas · Total ${MoneyUtil.formatBrl(snapshot.fixedIncomeTotal, ocultar)}"
                    snapshot.activeFixedIncomes.isNotEmpty() ->
                        "$receivedFixedIncomeCount de ${snapshot.activeFixedIncomes.size} recebidas · Faltam ${MoneyUtil.formatBrl(pendingFixedIncomeTotal, ocultar)}"
                    else -> null
                }
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Receitas recorrentes (${filteredFixedIncomes.size})",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            if (fixedIncomeSubtitle != null) {
                                TnumText(
                                    text = fixedIncomeSubtitle,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                isNewFixedIncome = true
                                editingFixedIncome = FixedIncome(
                                    id = UUID.randomUUID().toString(),
                                    nome = "",
                                    categoria = "Renda Extra",
                                    valor = MoneyUtil.ZERO,
                                    diaRecebimento = 5,
                                    formaRecebimento = "Pix",
                                    inicioYm = mesAtual.toString()
                                )
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.cardSecondary,
                                contentColor = colors.primary
                            )
                        ) {
                            Text("+ Recorrente", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (filteredFixedIncomes.isEmpty()) {
                        Text(
                            text = if (hasActiveFilter) {
                                "Nenhuma receita recorrente corresponde aos filtros aplicados."
                            } else {
                                "Cadastre entradas fixas além do salário (ex.: vale-alimentação, aluguel recebido, freela fixo)."
                            },
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        filteredFixedIncomes.forEachIndexed { idx, inc ->
                            if (idx > 0) {
                                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.cardBorder.copy(alpha = 0.6f))
                            }
                            val isRec = state.receivedFixedIncomeKeys.contains("$ymStr|${inc.id}")
                            val diaFmt = inc.diaRecebimento.coerceIn(1, 31).toString().padStart(2, '0')
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        isNewFixedIncome = false
                                        editingFixedIncome = inc
                                    },
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CategoryIconBadge(key = CategoryKey.RECEITA)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = inc.nome,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Dia $diaFmt • ${inc.categoria} • ${inc.formaRecebimento}",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TnumText(
                                        text = "+ ${MoneyUtil.formatBrl(inc.valor, ocultar)}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.income,
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 32.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) { onToggleFixedIncomeReceived(inc.id) },
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        EditorialPillBadge(
                                            text = if (isRec) "Recebida" else "A receber",
                                            containerColor = if (isRec) colors.income.copy(alpha = 0.14f) else colors.alertContainer,
                                            contentColor = if (isRec) colors.income else colors.alert
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        IconButton(
                                            onClick = { onToggleFixedIncomeReceived(inc.id) },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isRec) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                                contentDescription = if (isRec) "Marcar ${inc.nome} como a receber" else "Marcar ${inc.nome} como recebida",
                                                tint = if (isRec) colors.income else colors.textSecondary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                        CardOverflowMenu(
                                            contentDescription = "Opções de ${inc.nome}",
                                            onEdit = {
                                                isNewFixedIncome = false
                                                editingFixedIncome = inc
                                            },
                                            onDelete = { fixedIncomePendingDelete = inc }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                val filteredReceitasTotal = filteredReceitas.fold(MoneyUtil.ZERO) { acc, r -> acc + r.valor }
                val recTotalAvulsas = receitas.fold(MoneyUtil.ZERO) { acc, r -> acc + r.valor }
                val receivedReceitasCount = receitas.count { it.status == PaymentStatus.PAID_OR_RECEIVED }
                val pendingReceitasTotal = receitas
                    .filterNot { it.status == PaymentStatus.PAID_OR_RECEIVED }
                    .fold(MoneyUtil.ZERO) { acc, r -> acc + r.valor }
                val receitasSubtitle = when {
                    hasActiveFilter -> "Subtotal filtrado: ${MoneyUtil.formatBrl(filteredReceitasTotal, ocultar)}"
                    receitas.isNotEmpty() && receivedReceitasCount >= receitas.size ->
                        "Todas recebidas · Total ${MoneyUtil.formatBrl(recTotalAvulsas, ocultar)}"
                    receitas.isNotEmpty() ->
                        "$receivedReceitasCount de ${receitas.size} recebidas · Faltam ${MoneyUtil.formatBrl(pendingReceitasTotal, ocultar)}"
                    else -> null
                }
                val hasDefaultSalaryConfigured = state.settings.salarioPadraoMensalCents > 0L
                val salaryAlreadyLaunched = remember(
                    state.transactions,
                    ymStr,
                    state.settings.mensalUnico,
                    state.settings.salarioDia01,
                    state.settings.salarioDia15
                ) {
                    val existingIds = state.transactions.mapTo(HashSet()) { it.id }
                    val needs01 = state.settings.salarioDia01 > MoneyUtil.ZERO
                    val needs15 = !state.settings.mensalUnico && state.settings.salarioDia15 > MoneyUtil.ZERO
                    (needs01 || needs15) &&
                        (!needs01 || "sal-$ymStr-01" in existingIds) &&
                        (!needs15 || "sal-$ymStr-15" in existingIds)
                }
                val showLaunchSalaryBtn = hasDefaultSalaryConfigured && !salaryAlreadyLaunched

                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Receitas do mês (${filteredReceitas.size})",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            if (receitasSubtitle != null) {
                                TnumText(
                                    text = receitasSubtitle,
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = {
                                if (showLaunchSalaryBtn) {
                                    onLancarSalarioPadrao()
                                } else {
                                    onOpenNewTx(TransactionType.INCOME)
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.cardSecondary,
                                contentColor = colors.primary
                            )
                        ) {
                            Text(
                                text = if (showLaunchSalaryBtn) "Lançar salário padrão" else "+ Nova receita",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (filteredReceitas.isEmpty()) {
                        Text(
                            text = if (hasActiveFilter) {
                                "Nenhuma receita corresponde aos filtros aplicados."
                            } else {
                                "Nenhuma receita lançada neste mês."
                            },
                            fontSize = 14.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        filteredReceitas.forEachIndexed { idx, rec ->
                            if (idx > 0) {
                                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.cardBorder.copy(alpha = 0.6f))
                            }
                            val isRec = rec.status == PaymentStatus.PAID_OR_RECEIVED
                            val catReceita = rec.categoria.ifBlank { "Receita" }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onEditTx(rec) },
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CategoryIconBadge(key = CategoryKey.RECEITA)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = rec.nome,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Dia ${formatShortDay(rec.dataIso)} • $catReceita • ${rec.formaPagamento}",
                                            fontSize = 12.sp,
                                            color = colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (rec.observacao.isNotBlank()) {
                                            Text(
                                                text = rec.observacao,
                                                fontSize = 11.sp,
                                                color = colors.textSecondary.copy(alpha = 0.85f),
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    TnumText(
                                        text = "+ ${MoneyUtil.formatBrl(rec.valor, ocultar)}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = colors.income,
                                        softWrap = false
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 52.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 36.dp)
                                            .clip(CircleShape)
                                            .clickable(role = Role.Button) { onToggleTxStatus(rec) },
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        EditorialPillBadge(
                                            text = rec.status.labelFor(TransactionType.INCOME),
                                            containerColor = if (isRec) colors.income.copy(alpha = 0.14f) else colors.alertContainer,
                                            contentColor = if (isRec) colors.income else colors.alert
                                        )
                                    }
                                    CardOverflowMenu(
                                        contentDescription = "Opções de ${rec.nome}",
                                        onEdit = { onEditTx(rec) },
                                        onDelete = { onDeleteTx(rec) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    fixedBillPendingDelete?.let { billToDelete ->
        val startedBeforeCurrentMonth = remember(billToDelete.inicioYm, mesAtual) {
            if (billToDelete.inicioYm.isBlank()) {
                true
            } else {
                val parsed = runCatching { YearMonth.parse(billToDelete.inicioYm) }.getOrNull()
                parsed == null || parsed.isBefore(mesAtual)
            }
        }
        AlertDialog(
            onDismissRequest = { fixedBillPendingDelete = null },
            containerColor = colors.card,
            title = {
                Text(
                    text = if (startedBeforeCurrentMonth && onEndFixedFromMonth != null) {
                        "Encerrar ou excluir conta fixa?"
                    } else {
                        "Excluir despesa fixa?"
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (startedBeforeCurrentMonth && onEndFixedFromMonth != null) {
                            "Escolha se '${billToDelete.nome}' (${MoneyUtil.formatBrl(billToDelete.valor, ocultar)}) deve apenas parar de cobrar a partir de ${MoneyUtil.formatMesExtenso(mesAtual)} (mantendo os meses anteriores intactos) ou ser apagada de todo o histórico:"
                        } else {
                            "Deseja remover '${billToDelete.nome}' (${MoneyUtil.formatBrl(billToDelete.valor, ocultar)}) das suas contas fixas?"
                        },
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                    if (startedBeforeCurrentMonth && onEndFixedFromMonth != null) {
                        Button(
                            onClick = {
                                onEndFixedFromMonth(billToDelete.id, mesAtual)
                                fixedBillPendingDelete = null
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Encerrar de ${MoneyUtil.formatMesExtenso(mesAtual)} em diante", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                onDeleteFixed(billToDelete)
                                fixedBillPendingDelete = null
                            },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, colors.expense),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Excluir de todos os meses", color = colors.expense, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                if (!startedBeforeCurrentMonth || onEndFixedFromMonth == null) {
                    Button(
                        onClick = {
                            onDeleteFixed(billToDelete)
                            fixedBillPendingDelete = null
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.expense,
                            contentColor = colors.onExpense
                        )
                    ) {
                        Text("Excluir", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { fixedBillPendingDelete = null }) {
                    Text("Cancelar", color = colors.textSecondary)
                }
            }
        )
    }

    fixedIncomePendingDelete?.let { incToDelete ->
        val startedBeforeCurrentMonth = remember(incToDelete.inicioYm, mesAtual) {
            if (incToDelete.inicioYm.isBlank()) {
                true
            } else {
                val parsed = runCatching { YearMonth.parse(incToDelete.inicioYm) }.getOrNull()
                parsed == null || parsed.isBefore(mesAtual)
            }
        }
        AlertDialog(
            onDismissRequest = { fixedIncomePendingDelete = null },
            containerColor = colors.card,
            title = {
                Text(
                    text = if (startedBeforeCurrentMonth && onEndFixedIncomeFromMonth != null) {
                        "Encerrar ou excluir receita recorrente?"
                    } else {
                        "Excluir receita recorrente?"
                    },
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (startedBeforeCurrentMonth && onEndFixedIncomeFromMonth != null) {
                            "Escolha se '${incToDelete.nome}' (${MoneyUtil.formatBrl(incToDelete.valor, ocultar)}) deve apenas parar a partir de ${MoneyUtil.formatMesExtenso(mesAtual)} (mantendo os meses anteriores intactos) ou ser apagada de todo o histórico:"
                        } else {
                            "Deseja remover '${incToDelete.nome}' (${MoneyUtil.formatBrl(incToDelete.valor, ocultar)}) das suas receitas recorrentes?"
                        },
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                    if (startedBeforeCurrentMonth && onEndFixedIncomeFromMonth != null) {
                        Button(
                            onClick = {
                                onEndFixedIncomeFromMonth(incToDelete.id, mesAtual)
                                fixedIncomePendingDelete = null
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Encerrar de ${MoneyUtil.formatMesExtenso(mesAtual)} em diante", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = {
                                onDeleteFixedIncome(incToDelete)
                                fixedIncomePendingDelete = null
                            },
                            shape = CircleShape,
                            border = BorderStroke(1.dp, colors.expense),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text("Excluir de todos os meses", color = colors.expense, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            },
            confirmButton = {
                if (!startedBeforeCurrentMonth || onEndFixedIncomeFromMonth == null) {
                    Button(
                        onClick = {
                            onDeleteFixedIncome(incToDelete)
                            fixedIncomePendingDelete = null
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.expense,
                            contentColor = colors.onExpense
                        )
                    ) {
                        Text("Excluir", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { fixedIncomePendingDelete = null }) {
                    Text("Cancelar", color = colors.textSecondary)
                }
            }
        )
    }

    editingFixedIncome?.let { inc ->
        FixedIncomeEditorDialog(
            initialIncome = inc,
            isNew = isNewFixedIncome,
            referenceMonth = mesAtual,
            onDismiss = { editingFixedIncome = null },
            onSave = { updated ->
                onUpsertFixedIncome(updated)
                editingFixedIncome = null
            },
            onSaveFromReferenceMonthOnly = if (onSplitFixedIncomeFromMonth != null) {
                { updated ->
                    onSplitFixedIncomeFromMonth(inc.id, updated, mesAtual)
                    editingFixedIncome = null
                }
            } else null
        )
    }

    installmentTxPendingDelete?.let { txToDelete ->
        val todasParcelas = transactionsByInstallmentGroup[txToDelete.installmentGroupId]
            ?: state.transactions.filter { it.installmentGroupId == txToDelete.installmentGroupId }
        AlertDialog(
            onDismissRequest = { installmentTxPendingDelete = null },
            containerColor = colors.card,
            title = {
                Text(
                    text = "Excluir lançamento parcelado",
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Esta compra possui ${todasParcelas.size.coerceAtLeast(1)} parcelas. Escolha o que deseja excluir:",
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                    OutlinedButton(
                        onClick = {
                            installmentTxPendingDelete = null
                            onDeleteTx(txToDelete)
                        },
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Excluir só esta parcela", color = colors.textPrimary, fontWeight = FontWeight.SemiBold)
                    }
                    Button(
                        onClick = {
                            installmentTxPendingDelete = null
                            if (todasParcelas.isNotEmpty()) {
                                onDeleteTxBatch(todasParcelas)
                            } else {
                                onDeleteTx(txToDelete)
                            }
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.expense,
                            contentColor = colors.onExpense
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text("Excluir todas (${todasParcelas.size.coerceAtLeast(1)} parcelas)", fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = { installmentTxPendingDelete = null },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancelar", color = colors.textSecondary, fontWeight = FontWeight.Medium)
                }
            }
        )
    }

    fixedBillToAdvance?.let { bill ->
        AdvanceFixedBillDialog(
            bill = bill,
            sourceMonth = hojeYm,
            targetMonth = mesAtual,
            onDismiss = { fixedBillToAdvance = null },
            onConfirm = { valor, metodo ->
                fixedBillToAdvance = null
                onAdvanceFixedBill(bill, mesAtual, valor, metodo)
            }
        )
    }

    editingFixedBill?.let { billToEdit ->
        FixedBillEditorDialog(
            initialBill = billToEdit,
            isNew = isNewFixedBill,
            referenceMonth = mesAtual,
            creditCards = effectiveCards,
            customCategories = state.customCategories,
            onDismiss = { editingFixedBill = null },
            onSave = { updated ->
                onUpsertFixed(updated)
                editingFixedBill = null
            },
            onSaveFromReferenceMonthOnly = if (!isNewFixedBill && onSplitFixedFromMonth != null) {
                { updatedFromMonth ->
                    onSplitFixedFromMonth(billToEdit.id, updatedFromMonth, mesAtual)
                    editingFixedBill = null
                }
            } else {
                null
            }
        )
    }
}

@Composable
private fun AdvanceFixedBillDialog(
    bill: FixedBill,
    sourceMonth: YearMonth,
    targetMonth: YearMonth,
    onDismiss: () -> Unit,
    onConfirm: (BigDecimal, String) -> Unit
) {
    val colors = FinanceTheme.colors
    var centsRaw by remember(bill.id) { mutableStateOf(MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)) }
    var paymentMethod by remember(bill.id) { mutableStateOf("Pix") }
    val isInvalid = centsRaw <= 0L
    val sourceShort = formatMesCurtoRollover(sourceMonth)
    val targetShort = formatMesCurtoRollover(targetMonth)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Antecipar ${bill.nome}?",
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "O valor será descontado hoje do saldo de $sourceShort e a conta ficará quitada em $targetShort (sem duplicar gastos).",
                    fontSize = 13.sp,
                    color = colors.textSecondary
                )
                CentsMaskedField(
                    centsRaw = centsRaw,
                    onCentsChange = { centsRaw = it },
                    label = "Valor pago (R$)",
                    isError = isInvalid,
                    supportingText = if (isInvalid) {
                        { Text("Informe um valor maior que zero.", fontSize = 11.sp) }
                    } else null
                )
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Forma de pagamento",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Pix", "Débito", "Dinheiro").forEach { pm ->
                            FilterChip(
                                selected = paymentMethod == pm,
                                onClick = { paymentMethod = pm },
                                label = { Text(pm, fontSize = 12.sp) },
                                shape = CircleShape
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!isInvalid) onConfirm(MoneyUtil.fromCents(centsRaw), paymentMethod)
                },
                enabled = !isInvalid,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text("Confirmar antecipação", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.textSecondary)
            }
        }
    )
}
