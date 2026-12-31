package com.financasquinzenal.app.ui.screens.credito

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.BankPresetCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.rules.CreditInvoiceSummary
import com.financasquinzenal.app.domain.rules.CreditLimitSummary
import com.financasquinzenal.app.domain.rules.InvoiceStatus
import com.financasquinzenal.app.domain.rules.canDeleteCreditCard
import com.financasquinzenal.app.domain.rules.evaluateArchiveCreditCard
import com.financasquinzenal.app.domain.rules.invoiceCloseDate
import com.financasquinzenal.app.domain.rules.invoiceDueDate
import com.financasquinzenal.app.domain.rules.isBestPurchaseDay
import com.financasquinzenal.app.domain.rules.nextBestPurchaseDate
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.BankIconBadge
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.parseHexColor
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreditCardEditorSheet(
    initialCard: CreditCard,
    isNew: Boolean,
    appState: FinanceUiState,
    referenceDate: LocalDate,
    onDismiss: () -> Unit,
    onSave: (CreditCard) -> Unit,
    onArchive: (String) -> Unit,
    onDelete: (String) -> Unit
) {
    val colors = FinanceTheme.colors
    val dateBr = remember { DateTimeFormatter.ofPattern("dd/MM") }

    var bankPresetId by rememberSaveable(initialCard.id) {
        mutableStateOf(BankPresetCatalog.byId(initialCard.bankPresetId).id)
    }
    var bankSearch by rememberSaveable(initialCard.id) { mutableStateOf("") }
    var colorHex by rememberSaveable(initialCard.id) {
        mutableStateOf(
            initialCard.colorHex.takeIf { BankPresetCatalog.isValidHex(it) }
                ?: BankPresetCatalog.customColorPalette.first().hex
        )
    }
    var customInitials by rememberSaveable(initialCard.id) {
        mutableStateOf(initialCard.customInitials.take(2))
    }
    var nome by rememberSaveable(initialCard.id) { mutableStateOf(initialCard.nome) }
    var lastAutoPresetName by rememberSaveable(initialCard.id) { mutableStateOf("") }
    var cardBrand by rememberSaveable(initialCard.id) { mutableStateOf(initialCard.cardBrand) }
    var lastDigits by rememberSaveable(initialCard.id) {
        mutableStateOf(initialCard.lastDigits.filter { it.isDigit() }.take(4))
    }
    var limiteCents by rememberSaveable(initialCard.id) {
        mutableLongStateOf(MoneyUtil.toCents(initialCard.limite).coerceAtLeast(0L))
    }
    var fechamentoStr by rememberSaveable(initialCard.id) {
        mutableStateOf(initialCard.diaFechamento.coerceIn(1, 31).toString())
    }
    var vencimentoStr by rememberSaveable(initialCard.id) {
        mutableStateOf(initialCard.diaVencimento.coerceIn(1, 31).toString())
    }
    var isDefault by rememberSaveable(initialCard.id) {
        mutableStateOf(
            if (isNew && appState.creditCards.none { !it.isArchived }) true else initialCard.isDefault
        )
    }
    var erroMsg by rememberSaveable(initialCard.id) { mutableStateOf<String?>(null) }
    var showConfirmArchive by remember { mutableStateOf(false) }
    var showConfirmDelete by remember { mutableStateOf(false) }

    val selectedPreset = remember(bankPresetId) { BankPresetCatalog.byId(bankPresetId) }
    val filteredPresets = remember(bankSearch) { BankPresetCatalog.search(bankSearch) }
    val isCustom = selectedPreset.id == BankPresetCatalog.customPreset.id

    val previewFech = (fechamentoStr.toIntOrNull() ?: initialCard.diaFechamento).coerceIn(1, 31)
    val previewVenc = (vencimentoStr.toIntOrNull() ?: initialCard.diaVencimento).coerceIn(1, 31)
    val previewCard = remember(
        initialCard,
        nome,
        bankPresetId,
        colorHex,
        customInitials,
        cardBrand,
        lastDigits,
        limiteCents,
        previewFech,
        previewVenc,
        isDefault
    ) {
        initialCard.copy(
            nome = nome.trim().ifEmpty { selectedPreset.displayName },
            bankPresetId = bankPresetId,
            colorHex = if (isCustom) colorHex else "",
            customInitials = if (isCustom) customInitials.trim().uppercase().take(2) else "",
            cardBrand = cardBrand,
            lastDigits = lastDigits.filter { it.isDigit() }.take(4),
            limite = MoneyUtil.fromCents(limiteCents),
            diaFechamento = previewFech,
            diaVencimento = previewVenc,
            isDefault = isDefault
        )
    }

    val currentYm = remember(referenceDate) { YearMonth.from(referenceDate) }
    val previewCloseDate = remember(previewCard, currentYm) { invoiceCloseDate(previewCard, currentYm) }
    val previewDueDate = remember(previewCard, currentYm) { invoiceDueDate(previewCard, currentYm) }
    val previewBestDay = remember(previewCard, referenceDate) { nextBestPurchaseDate(previewCard, referenceDate) }
    val previewIsBestToday = remember(previewCard, referenceDate) { isBestPurchaseDay(previewCard, referenceDate) }

    val previewSummary = remember(initialCard.id, currentYm, previewCloseDate, previewDueDate) {
        CreditInvoiceSummary(
            cardId = initialCard.id,
            invoiceYm = currentYm,
            purchasesCents = 0L,
            carryoverCents = 0L,
            chargesCents = 0L,
            refundsCents = 0L,
            advancesCents = 0L,
            previousCreditCents = 0L,
            rawNetCents = 0L,
            totalCents = 0L,
            excessCreditCents = 0L,
            pendingTotalCents = 0L,
            paidTotalCents = 0L,
            itemCount = 0,
            pendingItemCount = 0,
            status = InvoiceStatus.OPEN,
            closeDate = previewCloseDate,
            dueDate = previewDueDate,
            effectiveOverdueDate = previewDueDate
        )
    }
    val previewLimitSummary = remember(limiteCents) {
        if (limiteCents > 0L) {
            CreditLimitSummary(
                limitCents = limiteCents,
                usedLimitCents = 0L,
                availableLimitCents = limiteCents,
                overLimitCents = 0L,
                percentUsed = 0,
                isExceeded = false,
                configuredCardsCount = 1,
                totalCardsCount = 1
            )
        } else null
    }

    val archiveEvaluation = remember(isNew, initialCard.id, appState, referenceDate) {
        if (isNew) null else evaluateArchiveCreditCard(initialCard.id, appState, referenceDate)
    }
    val canDelete = remember(isNew, initialCard.id, appState) {
        if (isNew) false else canDeleteCreditCard(initialCard.id, appState)
    }
    val canToggleDefault = remember(isNew, initialCard.isDefault, appState.creditCards) {
        appState.creditCards.count { !it.isArchived } > (if (isNew) 0 else 1) || !isDefault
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
                    text = if (isNew) "Novo cartão" else "Editar cartão",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.4).sp,
                    color = colors.tx
                )
                Text(
                    text = "Identificação visual, limite e datas da fatura",
                    fontSize = 12.sp,
                    color = colors.tx2
                )
            }
            Surface(
                onClick = onDismiss,
                shape = CircleShape,
                color = colors.card2,
                border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.7f))
            ) {
                Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Close, contentDescription = "Fechar", tint = colors.tx2, modifier = Modifier.size(20.dp))
                }
            }
        }

        CreditCardVisual(
            card = previewCard,
            invoiceSummary = previewSummary,
            limitSummary = previewLimitSummary,
            isBestDay = previewIsBestToday,
            selected = false,
            hideValues = false,
            isPreview = true,
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Banco ou emissor",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.tx
            )
            OutlinedTextField(
                value = bankSearch,
                onValueChange = { bankSearch = it },
                placeholder = { Text("Buscar banco (ex.: Nubank, Itaú, C6)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                filteredPresets.forEach { preset ->
                    val isSel = preset.id == bankPresetId
                    FilterChip(
                        selected = isSel,
                        onClick = {
                            bankPresetId = preset.id
                            erroMsg = null
                            if (preset.id != BankPresetCatalog.customPreset.id) {
                                if (nome.isBlank() || nome.trim().equals(lastAutoPresetName, ignoreCase = true)) {
                                    nome = preset.displayName
                                    lastAutoPresetName = preset.displayName
                                }
                            }
                        },
                        leadingIcon = {
                            BankIconBadge(
                                preset = preset,
                                size = 20.dp,
                                borderWidth = 1.dp
                            )
                        },
                        label = {
                            Text(
                                text = preset.displayName,
                                fontSize = 12.sp,
                                maxLines = 1
                            )
                        },
                        shape = CircleShape
                    )
                }
            }
        }

        if (isCustom) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Cor do cartão",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.tx
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BankPresetCatalog.customColorPalette.forEach { opt ->
                        val isSel = colorHex.equals(opt.hex, ignoreCase = true)
                        val swatchColor = parseHexColor(opt.hex)
                        val checkColor = parseHexColor(opt.contentHex)
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(swatchColor)
                                .border(
                                    width = if (isSel) 2.5.dp else 1.dp,
                                    color = if (isSel) colors.primary else colors.cardBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { colorHex = opt.hex },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSel) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = "Cor ${opt.name} selecionada",
                                    tint = checkColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = customInitials,
                    onValueChange = { raw ->
                        customInitials = raw.filter { it.isLetterOrDigit() }.uppercase().take(2)
                    },
                    label = { Text("Iniciais do ícone (opcional)") },
                    placeholder = { Text("Ex.: CL, LO") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        OutlinedTextField(
            value = nome,
            onValueChange = {
                nome = it.take(36)
                erroMsg = null
            },
            label = { Text("Nome do cartão") },
            placeholder = { Text("Ex.: Nubank Principal") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "Bandeira (opcional)",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.tx
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = cardBrand.isBlank(),
                    onClick = { cardBrand = "" },
                    label = { Text("Nenhuma", fontSize = 11.5.sp) },
                    shape = CircleShape
                )
                BankPresetCatalog.cardBrands.forEach { brand ->
                    FilterChip(
                        selected = cardBrand.equals(brand, ignoreCase = true),
                        onClick = { cardBrand = brand },
                        label = { Text(brand, fontSize = 11.5.sp) },
                        shape = CircleShape
                    )
                }
            }
        }

        OutlinedTextField(
            value = lastDigits,
            onValueChange = { raw ->
                lastDigits = raw.filter { it.isDigit() }.take(4)
            },
            label = { Text("Últimos 4 dígitos (opcional)") },
            placeholder = { Text("Ex.: 1234") },
            supportingText = {
                Text(
                    text = "Apenas para identificação. Nunca informe número completo, validade ou CVV.",
                    fontSize = 11.sp,
                    color = colors.tx2
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CentsMaskedField(
                centsRaw = limiteCents,
                onCentsChange = { limiteCents = it.coerceAtLeast(0L) },
                label = "Limite do cartão (opcional)"
            )
            Text(
                text = "Deixe R$ 0,00 se não quiser acompanhar o limite.",
                fontSize = 11.sp,
                color = colors.tx2
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = fechamentoStr,
                onValueChange = {
                    fechamentoStr = it.filter { ch -> ch.isDigit() }.take(2)
                    erroMsg = null
                },
                label = { Text("Fecha dia") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = vencimentoStr,
                onValueChange = {
                    vencimentoStr = it.filter { ch -> ch.isDigit() }.take(2)
                    erroMsg = null
                },
                label = { Text("Vence dia") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.weight(1f)
            )
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colors.primaryContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = if (previewIsBestToday) {
                        "Hoje é o melhor dia para comprar neste cartão!"
                    } else {
                        "Próximo melhor dia de compra: ${previewBestDay.format(dateBr)}"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onPrimaryContainer
                )
                Text(
                    text = "Neste ciclo: fecha em ${previewCloseDate.format(dateBr)} · vence em ${previewDueDate.format(dateBr)}. Compras no dia do fechamento ou depois entram na próxima fatura.",
                    fontSize = 11.sp,
                    color = colors.onPrimaryContainer.copy(alpha = 0.85f)
                )
                if (!isNew) {
                    Text(
                        text = "Mudanças de data valem para novas compras; lançamentos antigos não mudam de fatura.",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onPrimaryContainer.copy(alpha = 0.82f)
                    )
                }
            }
        }

        if (canToggleDefault) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = colors.card2,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .toggleable(
                            value = isDefault,
                            role = Role.Switch,
                            onValueChange = { isDefault = it }
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Definir como cartão padrão",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.tx,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(checked = isDefault, onCheckedChange = null)
                }
            }
        }

        if (erroMsg != null) {
            Text(
                text = erroMsg!!,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.despesa
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                shape = CircleShape,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Cancelar", fontWeight = FontWeight.SemiBold)
            }
            Button(
                onClick = {
                    val nomeTrim = nome.trim()
                    val fech = fechamentoStr.toIntOrNull()
                    val venc = vencimentoStr.toIntOrNull()
                    if (nomeTrim.isEmpty()) {
                        erroMsg = "Informe o nome do cartão."
                        return@Button
                    }
                    if (fech == null || fech !in 1..31 || venc == null || venc !in 1..31) {
                        erroMsg = "Fechamento e vencimento devem estar entre 1 e 31."
                        return@Button
                    }
                    val duplicate = appState.creditCards.any {
                        it.id != initialCard.id && it.nome.equals(nomeTrim, ignoreCase = true)
                    }
                    if (duplicate) {
                        erroMsg = "Já existe um cartão cadastrado com esse nome."
                        return@Button
                    }
                    onSave(
                        initialCard.copy(
                            nome = nomeTrim,
                            diaFechamento = fech,
                            diaVencimento = venc,
                            isDefault = isDefault,
                            limite = MoneyUtil.fromCents(limiteCents),
                            bankPresetId = bankPresetId,
                            colorHex = if (isCustom) colorHex else "",
                            customInitials = if (isCustom) customInitials.trim().uppercase().take(2) else "",
                            cardBrand = cardBrand,
                            lastDigits = lastDigits.filter { it.isDigit() }.take(4)
                        )
                    )
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Salvar cartão", fontWeight = FontWeight.Bold)
            }
        }

        if (!isNew) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.card2,
                border = BorderStroke(1.dp, colors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Gerenciar cartão",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.tx
                    )
                    if (!initialCard.isArchived && archiveEvaluation != null) {
                        OutlinedButton(
                            onClick = { showConfirmArchive = true },
                            enabled = archiveEvaluation.canArchive,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Arquivar cartão", fontWeight = FontWeight.SemiBold)
                        }
                        if (!archiveEvaluation.canArchive && !archiveEvaluation.reason.isNullOrBlank()) {
                            Text(
                                text = archiveEvaluation.reason,
                                fontSize = 11.sp,
                                color = colors.tx2
                            )
                        }
                    }
                    Button(
                        onClick = { showConfirmDelete = true },
                        enabled = canDelete,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.despesa,
                            contentColor = colors.onDespesa
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Excluir cartão", fontWeight = FontWeight.SemiBold)
                    }
                    if (!canDelete) {
                        Text(
                            text = "Só é possível excluir cartões sem nenhum lançamento, conta fixa ou pagamento vinculado.",
                            fontSize = 11.sp,
                            color = colors.tx2
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
    }

    if (showConfirmArchive) {
        AlertDialog(
            onDismissRequest = { showConfirmArchive = false },
            containerColor = colors.card,
            title = { Text("Arquivar cartão?", fontWeight = FontWeight.Bold, color = colors.tx) },
            text = {
                Text(
                    text = "O cartão '${initialCard.nome}' sairá do carrossel e dos novos lançamentos, mas poderá ser restaurado quando você quiser.",
                    fontSize = 14.sp,
                    color = colors.tx2
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmArchive = false
                        onArchive(initialCard.id)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
                ) {
                    Text("Arquivar", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmArchive = false }) {
                    Text("Cancelar", color = colors.tx2)
                }
            }
        )
    }

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            containerColor = colors.card,
            title = { Text("Excluir cartão?", fontWeight = FontWeight.Bold, color = colors.tx) },
            text = {
                Text(
                    text = "Deseja excluir permanentemente '${initialCard.nome}'?",
                    fontSize = 14.sp,
                    color = colors.tx2
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmDelete = false
                        onDelete(initialCard.id)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.despesa, contentColor = colors.onDespesa)
                ) {
                    Text("Excluir", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text("Cancelar", color = colors.tx2)
                }
            }
        )
    }
}
