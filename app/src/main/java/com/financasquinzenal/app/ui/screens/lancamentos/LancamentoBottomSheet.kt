package com.financasquinzenal.app.ui.screens.lancamentos

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.CustomCategory
import com.financasquinzenal.app.domain.model.DEFAULT_CREDIT_CARD_ID
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.TargetInvoiceCycleWarning
import com.financasquinzenal.app.domain.rules.calcularFaturaSugerida
import com.financasquinzenal.app.domain.rules.calculateInstallmentTotalCentsSafe
import com.financasquinzenal.app.domain.rules.defaultPaymentStatusFor
import com.financasquinzenal.app.domain.rules.formatarResumoParcelamento
import com.financasquinzenal.app.domain.rules.gerarParcelasCredito
import com.financasquinzenal.app.domain.rules.previewCreditPurchaseImpact
import com.financasquinzenal.app.domain.rules.suggestFrequentTemplates
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.BankIconBadge
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.EditorialSegmentedTabs
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LancamentoBottomSheet(
    mesAtual: YearMonth,
    initialType: TransactionType,
    editingItem: TransactionItem?,
    settings: AppSettings,
    onDismiss: () -> Unit,
    onSave: (TransactionItem) -> Unit,
    onSaveBatch: (List<TransactionItem>) -> Unit = {},
    onSaveFixed: (FixedBill) -> Unit = {},
    initialPaymentMethod: String = "Pix",
    existingTransactions: List<TransactionItem> = emptyList(),
    creditCards: List<CreditCard> = emptyList(),
    customCategories: List<CustomCategory> = emptyList(),
    initialCardId: String? = null,
    financeState: FinanceUiState? = null,
    referenceDate: LocalDate = LocalDate.now()
) {
    val colors = FinanceTheme.colors
    val focusManager = LocalFocusManager.current
    val isEditing = editingItem != null

    var tipoCode by rememberSaveable { mutableStateOf((editingItem?.tipo ?: initialType).code) }
    val tipo = TransactionType.fromCode(tipoCode)
    var salvarComoFixa by rememberSaveable { mutableStateOf(false) }
    var diaVencimentoFixaStr by rememberSaveable { mutableStateOf("10") }

    var nome by rememberSaveable { mutableStateOf(editingItem?.nome ?: "") }
    var observacao by rememberSaveable(editingItem?.id) { mutableStateOf(editingItem?.observacao ?: "") }
    var centsRaw by rememberSaveable { mutableLongStateOf(editingItem?.let { MoneyUtil.toCents(it.valor) } ?: 0L) }
    var categoria by rememberSaveable {
        mutableStateOf(
            if (editingItem != null) {
                if (editingItem.tipo == TransactionType.INCOME) {
                    CategoryCatalog.normalizeIncomeCategory(editingItem.categoria)
                } else {
                    CategoryCatalog.normalizeCategory(editingItem.categoria)
                }
            } else {
                if (initialType == TransactionType.INCOME) "Salário" else "Alimentação"
            }
        )
    }
    var formaPgto by rememberSaveable {
        mutableStateOf(
            editingItem?.formaPagamento ?: if (
                initialType == TransactionType.INCOME &&
                initialPaymentMethod.equals("Crédito", ignoreCase = true)
            ) {
                "Pix"
            } else {
                initialPaymentMethod
            }
        )
    }
    var statusTouchedByUser by rememberSaveable { mutableStateOf(isEditing) }
    var statusCode by rememberSaveable {
        mutableStateOf(
            (editingItem?.status ?: defaultPaymentStatusFor(initialType, initialPaymentMethod)).code
        )
    }
    val status = PaymentStatus.fromCode(statusCode)

    val effectiveCards = remember(creditCards, editingItem?.cardId, settings.diaFechamentoCartao, settings.diaVencimentoCartao) {
        val eligible = creditCards.filter { !it.isArchived || (editingItem != null && it.id == editingItem.cardId) }
        if (eligible.isNotEmpty()) {
            eligible.sortedWith(compareByDescending<CreditCard> { it.isDefault }.thenBy { it.nome.lowercase() })
        } else {
            listOf(
                CreditCard(
                    id = DEFAULT_CREDIT_CARD_ID,
                    nome = "Cartão Principal",
                    diaFechamento = settings.diaFechamentoCartao.coerceIn(1, 31),
                    diaVencimento = settings.diaVencimentoCartao.coerceIn(1, 31),
                    isDefault = true
                )
            )
        }
    }
    var selectedCardId by rememberSaveable(editingItem?.id, initialCardId) {
        mutableStateOf(
            editingItem?.cardId?.takeIf { id -> effectiveCards.any { it.id == id } }
                ?: initialCardId?.takeIf { id -> effectiveCards.any { it.id == id } }
                ?: effectiveCards.firstOrNull { it.isDefault }?.id
                ?: effectiveCards.first().id
        )
    }
    val selectedCard = remember(effectiveCards, selectedCardId) {
        effectiveCards.firstOrNull { it.id == selectedCardId } ?: effectiveCards.first()
    }

    val initialDate: LocalDate = remember(editingItem, mesAtual) {
        if (editingItem != null) {
            runCatching { LocalDate.parse(editingItem.dataIso) }.getOrElse { LocalDate.now() }
        } else {
            val hoje = LocalDate.now()
            if (YearMonth.from(hoje) == mesAtual) hoje else mesAtual.atDay(1)
        }
    }
    var selectedDateIso by rememberSaveable { mutableStateOf(initialDate.toString()) }
    val selectedDate = remember(selectedDateIso) {
        runCatching { LocalDate.parse(selectedDateIso) }.getOrElse { initialDate }
    }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }

    var parcelado by rememberSaveable { mutableStateOf(false) }
    var totalParcelas by rememberSaveable { mutableIntStateOf(2) }
    var valorPorParcela by rememberSaveable { mutableStateOf(false) }
    val siblingInstallments = remember(editingItem?.installmentGroupId, existingTransactions) {
        val gid = editingItem?.installmentGroupId.orEmpty()
        if (gid.isBlank()) emptyList() else existingTransactions.filter { it.installmentGroupId == gid }
    }
    var propagateToAllInstallments by rememberSaveable(editingItem?.id) {
        mutableStateOf(siblingInstallments.size > 1)
    }

    var faturaYmStrState by rememberSaveable(editingItem?.id) {
        mutableStateOf(
            (if (editingItem != null && editingItem.faturaYm.isNotBlank()) {
                runCatching { YearMonth.parse(editingItem.faturaYm) }
                    .getOrElse {
                        calcularFaturaSugerida(
                            selectedDate,
                            selectedCard.diaFechamento,
                            selectedCard.diaVencimento
                        )
                    }
            } else {
                calcularFaturaSugerida(
                    selectedDate,
                    selectedCard.diaFechamento,
                    selectedCard.diaVencimento
                )
            }).toString()
        )
    }
    var lastAutoInvoiceDateIso by rememberSaveable(editingItem?.id) { mutableStateOf(selectedDateIso) }
    var lastAutoCardId by rememberSaveable(editingItem?.id) { mutableStateOf(selectedCard.id) }
    LaunchedEffect(selectedDateIso, selectedCard.id, selectedCard.diaFechamento, selectedCard.diaVencimento) {
        if (selectedDateIso != lastAutoInvoiceDateIso || selectedCard.id != lastAutoCardId) {
            lastAutoInvoiceDateIso = selectedDateIso
            lastAutoCardId = selectedCard.id
            faturaYmStrState = calcularFaturaSugerida(
                selectedDate,
                selectedCard.diaFechamento,
                selectedCard.diaVencimento
            ).toString()
        }
    }
    val faturaYmSelecionada = remember(faturaYmStrState) {
        runCatching { YearMonth.parse(faturaYmStrState) }.getOrElse { mesAtual }
    }

    var erroMsg by rememberSaveable { mutableStateOf<String?>(null) }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("dd/MM/yyyy") }
    val ptBrLocale = remember { Locale.forLanguageTag("pt-BR") }

    val isCreditSelected = tipo == TransactionType.EXPENSE && !salvarComoFixa &&
            formaPgto.equals("Crédito", ignoreCase = true)
    val isCreditFixedSelected = salvarComoFixa && tipo == TransactionType.EXPENSE &&
            formaPgto.equals("Crédito", ignoreCase = true)

    val frequentTemplates = remember(existingTransactions, tipo) {
        suggestFrequentTemplates(
            transactions = existingTransactions,
            tipo = tipo,
            limit = 5
        )
    }
    val valorFocusRequester = remember { FocusRequester() }

    val hasPotentialDuplicate = remember(
        isEditing,
        salvarComoFixa,
        tipo,
        nome,
        centsRaw,
        selectedDateIso,
        existingTransactions
    ) {
        val nomeNorm = nome.trim()
        if (isEditing || salvarComoFixa || nomeNorm.isEmpty() || centsRaw <= 0L) {
            false
        } else {
            existingTransactions.any { tx ->
                tx.tipo == tipo &&
                    tx.dataIso == selectedDateIso &&
                    MoneyUtil.toCents(tx.valor) == centsRaw &&
                    tx.nome.trim().equals(nomeNorm, ignoreCase = true)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isEditing) "Editar lançamento" else "Novo lançamento",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = colors.textPrimary
                )
                Text(
                    text = if (tipo == TransactionType.INCOME) "Registre uma entrada no mês" else "Registre uma saída ou conta recorrente",
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )
            }
            Surface(
                onClick = onDismiss,
                shape = CircleShape,
                color = colors.cardSecondary,
                border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.7f))
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Fechar",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        if (!isEditing) {
            val types = listOf(TransactionType.EXPENSE, TransactionType.INCOME)
            EditorialSegmentedTabs(
                options = types.map { it.label },
                selectedIndex = types.indexOf(tipo).coerceAtLeast(0),
                onSelected = { idx ->
                    val t = types[idx]
                    tipoCode = t.code
                    if (t == TransactionType.INCOME) {
                        if (CategoryCatalog.incomeCategories.none { it.equals(categoria, ignoreCase = true) }) {
                            categoria = "Salário"
                        }
                        if (formaPgto.equals("Crédito", ignoreCase = true)) {
                            formaPgto = "Pix"
                        }
                        salvarComoFixa = false
                        parcelado = false
                    } else if (CategoryCatalog.expenseCategories.none { it.equals(categoria, ignoreCase = true) }) {
                        categoria = "Alimentação"
                    }
                    if (!isEditing && !statusTouchedByUser) {
                        statusCode = defaultPaymentStatusFor(t, formaPgto).code
                    }
                }
            )
        }

        if (!isEditing && tipo == TransactionType.EXPENSE) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = colors.cardSecondary,
                border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.7f))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .toggleable(
                            value = salvarComoFixa,
                            role = Role.Switch,
                            onValueChange = {
                                salvarComoFixa = it
                                if (it) {
                                    diaVencimentoFixaStr = selectedDate.dayOfMonth.toString()
                                    parcelado = false
                                }
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Despesa fixa mensal",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Repete todo mês no dia do vencimento",
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Switch(
                        checked = salvarComoFixa,
                        onCheckedChange = null
                    )
                }
            }
        }

        if (!isEditing && !salvarComoFixa && frequentTemplates.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Bolt,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Repetir rápido",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textSecondary
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    frequentTemplates.forEach { tpl ->
                        val isSel = nome.trim().equals(tpl.nome, ignoreCase = true)
                        val dotColor = if (tipo == TransactionType.INCOME) {
                            colors.income
                        } else {
                            colors.categoryChartColor(
                                CategoryCatalog.categoryKeyOf(tpl.categoria, comoContaFixa = false)
                            )
                        }
                        FilterChip(
                            selected = isSel,
                            onClick = {
                                nome = tpl.nome
                                categoria = tpl.categoria
                                formaPgto = tpl.formaPagamento
                                if (!tpl.formaPagamento.equals("Crédito", ignoreCase = true)) {
                                    parcelado = false
                                } else if (tpl.cardId.isNotBlank() && effectiveCards.any { it.id == tpl.cardId }) {
                                    selectedCardId = tpl.cardId
                                }
                                if (!statusTouchedByUser) {
                                    statusCode = defaultPaymentStatusFor(tipo, tpl.formaPagamento).code
                                }
                                erroMsg = null
                                runCatching { valorFocusRequester.requestFocus() }
                            },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(dotColor)
                                )
                            },
                            label = {
                                Text(
                                    text = tpl.nome,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            shape = CircleShape
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = nome,
            onValueChange = {
                nome = it
                erroMsg = null
                if (!isEditing && tipo == TransactionType.EXPENSE) {
                    CategoryCatalog.suggestCategory(it)?.let { sug -> categoria = sug }
                }
            },
            label = { Text(if (salvarComoFixa) "Nome da despesa fixa" else "Descrição") },
            placeholder = {
                Text(
                    if (tipo == TransactionType.INCOME) "Ex: Salário, Freelance"
                    else if (salvarComoFixa) "Ex: Internet, Academia"
                    else "Ex: Almoço, Mercado, Uber"
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            modifier = Modifier.fillMaxWidth()
        )

        CentsMaskedField(
            centsRaw = centsRaw,
            onCentsChange = {
                centsRaw = it
                erroMsg = null
            },
            label = when {
                parcelado && valorPorParcela -> "Valor de cada parcela (R$)"
                parcelado -> "Valor total (R$)"
                else -> "Valor (R$)"
            },
            modifier = Modifier.focusRequester(valorFocusRequester)
        )

        if (salvarComoFixa) {
            if (isCreditFixedSelected) {
                OutlinedTextField(
                    value = "Dia ${selectedCard.diaVencimento}",
                    onValueChange = {},
                    enabled = false,
                    readOnly = true,
                    label = { Text("Na fatura (${selectedCard.nome})") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Contas fixas no Crédito acompanham automaticamente o vencimento da fatura.",
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = colors.textSecondary
                )
            } else {
                OutlinedTextField(
                    value = diaVencimentoFixaStr,
                    onValueChange = { diaVencimentoFixaStr = it.filter { ch -> ch.isDigit() }.take(2) },
                    label = { Text("Dia do vencimento (1 a 31)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            Surface(
                onClick = { showDatePicker = true },
                shape = RoundedCornerShape(16.dp),
                color = colors.cardSecondary,
                border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.8f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CalendarToday, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Data: ${selectedDate.format(dateFormatter)}",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text("Alterar", fontSize = 12.sp, color = colors.primary, fontWeight = FontWeight.Bold)
                }
            }
            OutlinedTextField(
                value = observacao,
                onValueChange = { observacao = it.take(240) },
                label = { Text("Observação (opcional)") },
                placeholder = { Text("Ex.: Local, pedido, detalhe pesquisável...") },
                maxLines = 2,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (tipo == TransactionType.EXPENSE) {
            val expenseCategoryOptions = remember(customCategories) { CategoryCatalog.expenseCategories }
            Text("Categoria", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                expenseCategoryOptions.forEach { cat ->
                    FilterChip(
                        selected = categoria == cat,
                        onClick = { categoria = cat },
                        label = { Text(cat, fontSize = 12.sp) },
                        shape = CircleShape
                    )
                }
            }
        } else {
            val incomeOptions = remember(categoria) {
                if (categoria.isNotBlank() && CategoryCatalog.incomeCategories.none { it.equals(categoria, ignoreCase = true) }) {
                    CategoryCatalog.incomeCategories + categoria
                } else {
                    CategoryCatalog.incomeCategories
                }
            }
            Text("Categoria da receita", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                incomeOptions.forEach { cat ->
                    FilterChip(
                        selected = categoria.equals(cat, ignoreCase = true),
                        onClick = { categoria = cat },
                        label = { Text(cat, fontSize = 12.sp) },
                        shape = CircleShape
                    )
                }
            }
        }

        val paymentMethodOptions = remember(tipo, isEditing, editingItem?.formaPagamento) {
            if (tipo == TransactionType.INCOME) {
                val base = CategoryCatalog.paymentMethods.filterNot { it.equals("Crédito", ignoreCase = true) }
                if (isEditing && editingItem?.formaPagamento.equals("Crédito", ignoreCase = true)) {
                    base + "Crédito"
                } else {
                    base
                }
            } else {
                CategoryCatalog.paymentMethods
            }
        }
        Text(
            text = if (tipo == TransactionType.INCOME) "Forma de recebimento" else "Forma de pagamento",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = colors.textSecondary
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            paymentMethodOptions.forEach { pm ->
                FilterChip(
                    selected = formaPgto == pm,
                    onClick = {
                        formaPgto = pm
                        if (!pm.equals("Crédito", ignoreCase = true)) {
                            parcelado = false
                            valorPorParcela = false
                        }
                        if (!isEditing && !statusTouchedByUser) {
                            statusCode = defaultPaymentStatusFor(tipo, pm).code
                        }
                    },
                    label = { Text(pm, fontSize = 12.sp) },
                    shape = CircleShape
                )
            }
        }

        if (tipo == TransactionType.EXPENSE && formaPgto.equals("Crédito", ignoreCase = true) && effectiveCards.size > 1) {
            Text(
                text = "Qual cartão?",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = colors.textSecondary
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                effectiveCards.forEach { card ->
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

        if (isCreditSelected) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.cardSecondary,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BankIconBadge(
                            card = selectedCard,
                            size = 22.dp,
                            borderWidth = 1.dp
                        )
                        Text(
                            text = "${selectedCard.nome} (fechamento dia ${selectedCard.diaFechamento} · venc. dia ${selectedCard.diaVencimento})",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (parcelado && !isEditing) "Mês da 1ª parcela (fatura)" else "Mês da fatura",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "Sugerido pelo fechamento do cartão. Toque se quiser ajustar.",
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val baseSugerida = calcularFaturaSugerida(
                            selectedDate,
                            selectedCard.diaFechamento,
                            selectedCard.diaVencimento
                        )
                        listOf(
                            faturaYmSelecionada,
                            baseSugerida.minusMonths(1),
                            baseSugerida,
                            baseSugerida.plusMonths(1),
                            baseSugerida.plusMonths(2)
                        ).distinct().sorted().forEach { ymOpt ->
                            val mesCurto = ymOpt.month
                                .getDisplayName(TextStyle.SHORT, ptBrLocale)
                                .replace(".", "")
                                .replaceFirstChar { it.uppercase(ptBrLocale) }
                            val labelCurto = "$mesCurto/${ymOpt.year.toString().takeLast(2)}"
                            FilterChip(
                                selected = faturaYmSelecionada == ymOpt,
                                onClick = { faturaYmStrState = ymOpt.toString() },
                                label = { Text(labelCurto, fontSize = 11.sp) },
                                shape = CircleShape
                            )
                        }
                    }

                    if (!isEditing) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .toggleable(
                                    value = parcelado,
                                    role = Role.Switch,
                                    onValueChange = {
                                        parcelado = it
                                        if (!it) valorPorParcela = false
                                    }
                                )
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Compra parcelada?", fontSize = 13.sp, color = colors.textPrimary)
                            Switch(checked = parcelado, onCheckedChange = null)
                        }

                        if (parcelado) {
                            EditorialSegmentedTabs(
                                options = listOf("Valor total", "Valor da parcela"),
                                selectedIndex = if (valorPorParcela) 1 else 0,
                                onSelected = { idx -> valorPorParcela = idx == 1 }
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 18, 24).forEach { n ->
                                    FilterChip(
                                        selected = totalParcelas == n,
                                        onClick = { totalParcelas = n },
                                        label = { Text("${n}x", fontSize = 11.sp) },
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
                                    text = "Ajuste fino (2x a 48x):",
                                    fontSize = 11.sp,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = { totalParcelas = (totalParcelas - 1).coerceAtLeast(2) },
                                    enabled = totalParcelas > 2,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 38.dp)
                                ) {
                                    Text("−", fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    text = "${totalParcelas}x",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                                OutlinedButton(
                                    onClick = { totalParcelas = (totalParcelas + 1).coerceAtMost(48) },
                                    enabled = totalParcelas < 48,
                                    shape = CircleShape,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                    modifier = Modifier.heightIn(min = 38.dp)
                                ) {
                                    Text("+", fontWeight = FontWeight.Bold)
                                }
                            }
                            if (centsRaw > 0L) {
                                val resumoParcela = remember(centsRaw, totalParcelas, faturaYmSelecionada, valorPorParcela) {
                                    if (valorPorParcela) {
                                        val parcelaBd = MoneyUtil.fromCents(centsRaw)
                                        val totalBd = MoneyUtil.fromCents(
                                            calculateInstallmentTotalCentsSafe(centsRaw, totalParcelas)
                                        )
                                        val inicioStr = MoneyUtil.formatMesExtenso(faturaYmSelecionada)
                                        "${totalParcelas}x de ${MoneyUtil.formatBrl(parcelaBd)} (total ${MoneyUtil.formatBrl(totalBd)}) a partir de $inicioStr"
                                    } else {
                                        formatarResumoParcelamento(
                                            valorTotal = MoneyUtil.fromCents(centsRaw),
                                            totalParcelas = totalParcelas,
                                            primeiraFatura = faturaYmSelecionada
                                        )
                                    }
                                }
                                Text(
                                    text = resumoParcela,
                                    fontSize = 12.sp,
                                    color = colors.primary,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    } else if (siblingInstallments.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .toggleable(
                                    value = propagateToAllInstallments,
                                    role = Role.Switch,
                                    onValueChange = { propagateToAllInstallments = it }
                                )
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Atualizar nome, categoria, cartão e observação nas ${siblingInstallments.size} parcelas",
                                fontSize = 12.sp,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Switch(
                                checked = propagateToAllInstallments,
                                onCheckedChange = null
                            )
                        }
                    }

                    val previewState = remember(financeState, creditCards, existingTransactions, settings) {
                        financeState ?: FinanceUiState(
                            settings = settings,
                            creditCards = creditCards,
                            transactions = existingTransactions
                        )
                    }
                    val totalCentsForPreview = remember(centsRaw, parcelado, isEditing, valorPorParcela, totalParcelas) {
                        when {
                            centsRaw <= 0L -> 0L
                            !isEditing && parcelado && valorPorParcela ->
                                calculateInstallmentTotalCentsSafe(centsRaw, totalParcelas)
                            else -> centsRaw
                        }
                    }
                    val installmentsForPreview = if (!isEditing && parcelado) totalParcelas else 1
                    val invoicePreview = remember(
                        previewState,
                        selectedCard,
                        selectedDate,
                        faturaYmSelecionada,
                        totalCentsForPreview,
                        installmentsForPreview,
                        status,
                        editingItem,
                        propagateToAllInstallments,
                        referenceDate
                    ) {
                        previewCreditPurchaseImpact(
                            state = previewState,
                            card = selectedCard,
                            purchaseDate = selectedDate,
                            targetYm = faturaYmSelecionada,
                            totalPurchaseCents = totalCentsForPreview,
                            installmentsCount = installmentsForPreview,
                            draftStatus = status,
                            editingItem = editingItem,
                            excludeInstallmentGroup = false,
                            propagateCardChangeToSiblings = isEditing && propagateToAllInstallments && siblingInstallments.size > 1,
                            today = referenceDate
                        )
                    }
                    val hideVals = settings.ocultarSaldos
                    val shortDueFmt = remember { DateTimeFormatter.ofPattern("dd/MM") }
                    val destMesCurto = remember(invoicePreview.targetYm) {
                        val m = invoicePreview.targetYm.month.getDisplayName(TextStyle.SHORT, ptBrLocale)
                            .replace(".", "")
                            .replaceFirstChar { it.uppercase(ptBrLocale) }
                        "$m/${invoicePreview.targetYm.year.toString().takeLast(2)}"
                    }
                    val lastMesCurto = remember(invoicePreview.lastInvoiceYm) {
                        val m = invoicePreview.lastInvoiceYm.month.getDisplayName(TextStyle.SHORT, ptBrLocale)
                            .replace(".", "")
                            .replaceFirstChar { it.uppercase(ptBrLocale) }
                        "$m/${invoicePreview.lastInvoiceYm.year.toString().takeLast(2)}"
                    }
                    val previewBg = when {
                        invoicePreview.cycleWarning != TargetInvoiceCycleWarning.NONE -> Color(0xFFFDE68A)
                        invoicePreview.exceedsLimitAfter -> Color(0xFFFECACA)
                        else -> colors.card
                    }
                    val previewInk = when {
                        invoicePreview.cycleWarning != TargetInvoiceCycleWarning.NONE -> Color(0xFF78350F)
                        invoicePreview.exceedsLimitAfter -> Color(0xFF7F1D1D)
                        else -> colors.textPrimary
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = previewBg,
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val titleText = if (invoicePreview.installmentsCount > 1) {
                                "1ª parcela na fatura de $destMesCurto · vence ${invoicePreview.dueDate.format(shortDueFmt)}"
                            } else {
                                "Entra na fatura de $destMesCurto · vence ${invoicePreview.dueDate.format(shortDueFmt)}"
                            }
                            Text(
                                text = titleText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = previewInk
                            )
                            if (invoicePreview.effectiveOverdueDate != invoicePreview.dueDate) {
                                Text(
                                    text = "Vence no fim de semana · dia útil: ${invoicePreview.effectiveOverdueDate.format(shortDueFmt)}",
                                    fontSize = 11.sp,
                                    color = previewInk.copy(alpha = 0.85f)
                                )
                            }
                            if (invoicePreview.isManuallyAdjusted) {
                                Text(
                                    text = "Mês ajustado manualmente",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = previewInk.copy(alpha = 0.85f)
                                )
                            } else if (invoicePreview.isOnOrAfterClosingDay) {
                                Text(
                                    text = "Data no fechamento ou depois: próximo ciclo",
                                    fontSize = 11.sp,
                                    color = previewInk.copy(alpha = 0.85f)
                                )
                            }
                            if (invoicePreview.cycleWarning != TargetInvoiceCycleWarning.NONE) {
                                val warnLabel = if (invoicePreview.cycleWarning == TargetInvoiceCycleWarning.PAID) {
                                    "Atenção: a fatura de $destMesCurto já está paga."
                                } else {
                                    "Atenção: a fatura de $destMesCurto já está fechada."
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Warning,
                                        contentDescription = null,
                                        tint = previewInk,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = warnLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = previewInk
                                    )
                                }
                            }
                            if (invoicePreview.totalPurchaseCents > 0L) {
                                if (invoicePreview.installmentsCount > 1) {
                                    TnumText(
                                        text = if (hideVals) {
                                            "${invoicePreview.installmentsCount}x de R$ •••• · última em $lastMesCurto"
                                        } else {
                                            "${invoicePreview.installmentsCount}x de ${MoneyUtil.formatBrlCents(invoicePreview.firstInstallmentCents)} · última em $lastMesCurto"
                                        },
                                        fontSize = 11.5.sp,
                                        color = previewInk
                                    )
                                }
                                if (invoicePreview.hasLimitConfigured) {
                                    val limitLine = when {
                                        hideVals && invoicePreview.exceedsLimitAfter -> "Ultrapassa o limite disponível"
                                        hideVals -> "Limite após compra: R$ ••••"
                                        invoicePreview.exceedsLimitAfter -> "Ultrapassa o limite em ${MoneyUtil.formatBrlCents(invoicePreview.overLimitAfterCents)}"
                                        else -> "Limite livre após compra: ${MoneyUtil.formatBrlCents(invoicePreview.availableLimitAfterCents)}"
                                    }
                                    TnumText(
                                        text = limitLine,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = previewInk
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (!salvarComoFixa) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(PaymentStatus.PAID_OR_RECEIVED, PaymentStatus.PENDING).forEach { st ->
                        val sel = status == st
                        val chipLabel = if (isCreditSelected) {
                            if (st == PaymentStatus.PAID_OR_RECEIVED) "Fatura paga" else "Na fatura"
                        } else {
                            st.labelFor(tipo)
                        }
                        FilterChip(
                            selected = sel,
                            onClick = {
                                statusCode = st.code
                                statusTouchedByUser = true
                            },
                            label = { Text(chipLabel) },
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                if (isCreditSelected) {
                    Text(
                        text = "Compras no crédito entram “Na fatura” e só descontam da conta quando você pagar a fatura.",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = colors.textSecondary
                    )
                }
            }
        }

        if (erroMsg != null) {
            Text(
                text = erroMsg!!,
                fontSize = 12.sp,
                color = colors.expense,
                fontWeight = FontWeight.Medium
            )
        }

        if (hasPotentialDuplicate) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.alertContainer,
                border = BorderStroke(1.dp, colors.alert.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = colors.alert,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Já existe um lançamento parecido com este valor nesta data. Confira antes de salvar.",
                        fontSize = 12.sp,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Button(
            onClick = {
                val nomeTrim = nome.trim()
                val valorTotalBd = MoneyUtil.fromCents(centsRaw)
                if (nomeTrim.isEmpty()) {
                    erroMsg = "Informe uma descrição."
                    return@Button
                }
                if (valorTotalBd <= MoneyUtil.ZERO) {
                    erroMsg = "Informe um valor maior que R$ 0,00."
                    return@Button
                }

                if (salvarComoFixa && !isEditing && tipo == TransactionType.EXPENSE) {
                    val isCreditFix = formaPgto.equals("Crédito", ignoreCase = true)
                    val diaFix = if (isCreditFix) {
                        selectedCard.diaVencimento
                    } else {
                        val parsedDia = diaVencimentoFixaStr.toIntOrNull()
                        if (parsedDia == null || parsedDia !in 1..31) {
                            erroMsg = "Dia de vencimento deve estar entre 1 e 31."
                            return@Button
                        }
                        parsedDia
                    }
                    onSaveFixed(
                        FixedBill(
                            id = UUID.randomUUID().toString(),
                            nome = nomeTrim,
                            categoria = categoria,
                            valor = valorTotalBd,
                            diaVencimento = diaFix,
                            formaPagamento = formaPgto,
                            inicioYm = YearMonth.from(selectedDate).toString(),
                            cardId = if (isCreditFix && creditCards.isNotEmpty()) selectedCard.id else ""
                        )
                    )
                    return@Button
                }

                val faturaYmStr = if (isCreditSelected) faturaYmSelecionada.toString() else ""
                val cardIdFinal = if (isCreditSelected && creditCards.isNotEmpty()) selectedCard.id else ""
                val faturaDiaInt = when {
                    !isCreditSelected -> 0
                    isEditing && editingItem?.cardId == selectedCard.id && (editingItem.faturaDia > 0) -> editingItem.faturaDia
                    else -> selectedCard.diaVencimento
                }

                if (!isEditing && isCreditSelected && parcelado && totalParcelas >= 2) {
                    val totalParaGerar = if (valorPorParcela) {
                        MoneyUtil.fromCents(calculateInstallmentTotalCentsSafe(centsRaw, totalParcelas))
                    } else {
                        valorTotalBd
                    }
                    val items = gerarParcelasCredito(
                        nome = nomeTrim,
                        valorTotal = totalParaGerar,
                        categoria = categoria,
                        dataCompra = selectedDate,
                        formaPagamento = formaPgto,
                        primeiraParcelaStatus = status,
                        primeiraFatura = faturaYmSelecionada,
                        faturaDia = faturaDiaInt,
                        totalParcelas = totalParcelas,
                        cardId = cardIdFinal,
                        observacao = observacao.trim()
                    )
                    onSaveBatch(items)
                    return@Button
                }

                val updatedSingle = TransactionItem(
                    id = editingItem?.id ?: UUID.randomUUID().toString(),
                    tipo = tipo,
                    nome = nomeTrim,
                    valor = valorTotalBd,
                    categoria = if (tipo == TransactionType.INCOME) {
                        CategoryCatalog.normalizeIncomeCategory(categoria)
                    } else {
                        categoria
                    },
                    dataIso = selectedDate.toString(),
                    formaPagamento = formaPgto,
                    status = status,
                    faturaYm = faturaYmStr,
                    faturaDia = faturaDiaInt,
                    installmentGroupId = editingItem?.installmentGroupId ?: "",
                    cardId = cardIdFinal,
                    observacao = observacao.trim()
                )

                if (isEditing && propagateToAllInstallments && siblingInstallments.size > 1) {
                    val suffixRegex = Regex("""(\s*\(\d+/\d+\)\s*)$""")
                    val baseName = nomeTrim.replace(suffixRegex, "").trim().ifEmpty { nomeTrim }
                    val updatedSiblings = siblingInstallments.map { sibling ->
                        if (sibling.id == updatedSingle.id) {
                            updatedSingle
                        } else {
                            val existingSuffix = suffixRegex.find(sibling.nome)?.value ?: ""
                            sibling.copy(
                                nome = if (existingSuffix.isNotEmpty()) "$baseName$existingSuffix" else baseName,
                                categoria = updatedSingle.categoria,
                                cardId = updatedSingle.cardId,
                                faturaDia = if (sibling.cardId != updatedSingle.cardId || sibling.status == PaymentStatus.PENDING) {
                                    updatedSingle.faturaDia
                                } else {
                                    sibling.faturaDia
                                },
                                observacao = updatedSingle.observacao
                            )
                        }
                    }
                    onSaveBatch(updatedSiblings)
                    return@Button
                }

                onSave(updatedSingle)
            },
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = colors.primary,
                contentColor = colors.onPrimary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
        ) {
            Text(
                text = if (isEditing) "Salvar alterações" else "Salvar lançamento",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

        Spacer(Modifier.height(8.dp))
    }

    if (showDatePicker) {
        val initialMillis = remember(selectedDate) {
            selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDateIso = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Confirmar", color = colors.primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancelar", color = colors.textSecondary)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}
