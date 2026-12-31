package com.financasquinzenal.app.ui.screens.lancamentos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.CustomCategory
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.rules.isCreditPaymentMethod
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.time.YearMonth

private val BR_MONTH_YEAR_REGEX = Regex("^(\\d{1,2})/(\\d{4})$")

internal fun formatYearMonthBr(ym: YearMonth): String =
    "${"%02d".format(ym.monthValue)}/${ym.year}"

internal fun formatYearMonthBr(rawOrIso: String): String {
    val trimmed = rawOrIso.trim()
    if (trimmed.isEmpty()) return ""
    val normalized = parseAndNormalizeYearMonthInput(trimmed) ?: return trimmed
    if (normalized.isEmpty()) return ""
    val ym = runCatching { YearMonth.parse(normalized) }.getOrNull() ?: return trimmed
    return formatYearMonthBr(ym)
}

internal fun parseAndNormalizeYearMonthInput(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    runCatching { YearMonth.parse(trimmed).toString() }.getOrNull()?.let { return it }
    val match = BR_MONTH_YEAR_REGEX.matchEntire(trimmed)
    if (match != null) {
        val month = match.groupValues[1].toIntOrNull()
        val year = match.groupValues[2].toIntOrNull()
        if (month != null && year != null && month in 1..12) {
            return runCatching { YearMonth.of(year, month).toString() }.getOrNull()
        }
    }
    return null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FixedBillEditorDialog(
    initialBill: FixedBill,
    isNew: Boolean,
    referenceMonth: YearMonth,
    onDismiss: () -> Unit,
    onSave: (FixedBill) -> Unit,
    onSaveFromReferenceMonthOnly: ((FixedBill) -> Unit)? = null,
    creditCards: List<CreditCard> = emptyList(),
    customCategories: List<CustomCategory> = emptyList()
) {
    val colors = FinanceTheme.colors
    var nome by rememberSaveable(initialBill.id) { mutableStateOf(initialBill.nome) }
    var categoria by rememberSaveable(initialBill.id) { mutableStateOf(CategoryCatalog.normalizeCategory(initialBill.categoria)) }
    var centsRaw by rememberSaveable(initialBill.id) { mutableLongStateOf(MoneyUtil.toCents(initialBill.valor)) }
    var diaStr by rememberSaveable(initialBill.id) { mutableStateOf(initialBill.diaVencimento.toString()) }
    var formaPgto by rememberSaveable(initialBill.id) { mutableStateOf(initialBill.formaPagamento) }
    var cardId by rememberSaveable(initialBill.id) {
        mutableStateOf(
            initialBill.cardId.takeIf { id -> creditCards.any { it.id == id } }
                ?: creditCards.firstOrNull { it.isDefault }?.id
                ?: creditCards.firstOrNull()?.id
                ?: ""
        )
    }
    var inicioYmStr by rememberSaveable(initialBill.id) {
        mutableStateOf(formatYearMonthBr(initialBill.inicioYm.ifBlank { if (isNew) referenceMonth.toString() else "" }))
    }
    var fimYmStr by rememberSaveable(initialBill.id) { mutableStateOf(formatYearMonthBr(initialBill.fimYm)) }
    val isCredit = isCreditPaymentMethod(formaPgto)
    val selectedCard = creditCards.firstOrNull { it.id == cardId }
        ?: creditCards.firstOrNull { it.isDefault }
        ?: creditCards.firstOrNull()
    val creditDueDay = (selectedCard?.diaVencimento ?: 15).coerceIn(1, 31)
    val existedBeforeReferenceMonth = remember(isNew, initialBill.inicioYm, referenceMonth) {
        if (isNew) {
            false
        } else if (initialBill.inicioYm.isBlank()) {
            true
        } else {
            val parsed = runCatching { YearMonth.parse(initialBill.inicioYm) }.getOrNull()
            parsed == null || parsed.isBefore(referenceMonth)
        }
    }
    var applyOnlyFromReferenceMonth by rememberSaveable(initialBill.id, referenceMonth.toString()) {
        mutableStateOf(existedBeforeReferenceMonth)
    }
    var erroMsg by rememberSaveable(initialBill.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.card,
        title = {
            Text(
                text = if (isNew) "Nova despesa fixa" else "Editar despesa fixa",
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = nome,
                    onValueChange = {
                        nome = it
                        erroMsg = null
                        if (isNew) {
                            CategoryCatalog.suggestCategory(it)?.let { sug -> categoria = sug }
                        }
                    },
                    label = { Text("Nome da conta fixa") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                CentsMaskedField(
                    centsRaw = centsRaw,
                    onCentsChange = {
                        centsRaw = it
                        erroMsg = null
                    },
                    label = "Valor mensal (R$)"
                )

                if (isCredit) {
                    OutlinedTextField(
                        value = "Na fatura (dia ${"%02d".format(creditDueDay)})",
                        onValueChange = {},
                        readOnly = true,
                        enabled = false,
                        label = { Text("Vencimento") },
                        supportingText = {
                            Text(
                                text = "Acompanha automaticamente o vencimento da fatura do cartão.",
                                fontSize = 11.sp
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = diaStr,
                        onValueChange = {
                            diaStr = it.filter { ch -> ch.isDigit() }.take(2)
                            erroMsg = null
                        },
                        label = { Text("Dia do vencimento (1 a 31)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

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
                            label = { Text(cat, fontSize = 11.sp) },
                            shape = CircleShape
                        )
                    }
                }

                Text("Forma de pagamento", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryCatalog.paymentMethods.forEach { pm ->
                        FilterChip(
                            selected = formaPgto == pm,
                            onClick = { formaPgto = pm },
                            label = { Text(pm, fontSize = 11.sp) },
                            shape = CircleShape
                        )
                    }
                }

                if (isCreditPaymentMethod(formaPgto) && creditCards.size > 1) {
                    Text("Cartão de crédito", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        creditCards.forEach { card ->
                            FilterChip(
                                selected = cardId == card.id,
                                onClick = { cardId = card.id },
                                label = { Text(card.nome, fontSize = 11.sp) },
                                shape = CircleShape
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val baseYm = parseAndNormalizeYearMonthInput(inicioYmStr)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                                ?: referenceMonth
                            inicioYmStr = formatYearMonthBr(baseYm.minusMonths(1))
                            erroMsg = null
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("−", fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = inicioYmStr,
                        onValueChange = {
                            inicioYmStr = it
                            erroMsg = null
                        },
                        label = { Text("Mês de início (MM/AAAA)") },
                        placeholder = { Text("ex: 12/2026") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val baseYm = parseAndNormalizeYearMonthInput(inicioYmStr)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                                ?: referenceMonth
                            inicioYmStr = formatYearMonthBr(baseYm.plusMonths(1))
                            erroMsg = null
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("+", fontWeight = FontWeight.Bold)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            val baseYm = parseAndNormalizeYearMonthInput(fimYmStr)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                                ?: referenceMonth
                            fimYmStr = formatYearMonthBr(baseYm.minusMonths(1))
                            erroMsg = null
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("−", fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(
                        value = fimYmStr,
                        onValueChange = {
                            fimYmStr = it
                            erroMsg = null
                        },
                        label = { Text("Último mês / encerramento (opcional)") },
                        placeholder = { Text("Em branco = contínua") },
                        trailingIcon = if (fimYmStr.isNotBlank()) {
                            {
                                IconButton(
                                    onClick = {
                                        fimYmStr = ""
                                        erroMsg = null
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Limpar mês de encerramento",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        } else null,
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = {
                            val baseYm = parseAndNormalizeYearMonthInput(fimYmStr)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
                                ?: referenceMonth
                            fimYmStr = formatYearMonthBr(baseYm.plusMonths(1))
                            erroMsg = null
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("+", fontWeight = FontWeight.Bold)
                    }
                }

                val hasFinancialChange = !isNew && (
                        centsRaw != MoneyUtil.toCents(initialBill.valor) ||
                                diaStr != initialBill.diaVencimento.toString() ||
                                categoria != CategoryCatalog.normalizeCategory(initialBill.categoria) ||
                                formaPgto != initialBill.formaPagamento ||
                                (isCreditPaymentMethod(formaPgto) && cardId != initialBill.cardId)
                        )
                if (existedBeforeReferenceMonth && hasFinancialChange && onSaveFromReferenceMonthOnly != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.cardSecondary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Vigência da alteração",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            FilterChip(
                                selected = applyOnlyFromReferenceMonth,
                                onClick = { applyOnlyFromReferenceMonth = true },
                                label = {
                                    Text(
                                        "De ${MoneyUtil.formatMesExtenso(referenceMonth)} em diante (preserva meses anteriores)",
                                        fontSize = 11.sp
                                    )
                                },
                                shape = CircleShape
                            )
                            FilterChip(
                                selected = !applyOnlyFromReferenceMonth,
                                onClick = { applyOnlyFromReferenceMonth = false },
                                label = { Text("Alterar também todos os meses passados", fontSize = 11.sp) },
                                shape = CircleShape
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
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val nomeTrim = nome.trim()
                    val valorBd = MoneyUtil.fromCents(centsRaw)
                    val diaVal = if (isCredit) creditDueDay else diaStr.toIntOrNull()
                    val normalizedInicioYm = parseAndNormalizeYearMonthInput(inicioYmStr)
                    val normalizedFimYm = parseAndNormalizeYearMonthInput(fimYmStr)
                    if (nomeTrim.isEmpty()) {
                        erroMsg = "Informe o nome da despesa fixa."
                        return@Button
                    }
                    if (valorBd <= MoneyUtil.ZERO) {
                        erroMsg = "Informe um valor maior que R$ 0,00."
                        return@Button
                    }
                    if (!isCredit && (diaVal == null || diaVal !in 1..31)) {
                        erroMsg = "Dia de vencimento deve estar entre 1 e 31."
                        return@Button
                    }
                    val safeDiaVal = diaVal ?: creditDueDay
                    if (normalizedInicioYm == null) {
                        erroMsg = "Mês de início inválido. Use MM/AAAA (ex.: 12/2026) ou AAAA-MM."
                        return@Button
                    }
                    if (normalizedFimYm == null) {
                        erroMsg = "Último mês inválido. Use MM/AAAA (ex.: 12/2026) ou deixe em branco."
                        return@Button
                    }
                    if (normalizedInicioYm.isNotBlank() && normalizedFimYm.isNotBlank()) {
                        val ymStart = YearMonth.parse(normalizedInicioYm)
                        val ymEnd = YearMonth.parse(normalizedFimYm)
                        if (ymEnd.isBefore(ymStart)) {
                            erroMsg = "O mês de encerramento não pode ser anterior ao mês de início."
                            return@Button
                        }
                    }
                    val finalCardId = if (isCreditPaymentMethod(formaPgto)) cardId else ""
                    val updatedBill = initialBill.copy(
                        nome = nomeTrim,
                        categoria = categoria,
                        valor = valorBd,
                        diaVencimento = safeDiaVal,
                        formaPagamento = formaPgto,
                        inicioYm = normalizedInicioYm,
                        fimYm = normalizedFimYm,
                        cardId = finalCardId
                    )
                    val hasFinancialChangeOnSave = !isNew && (
                            centsRaw != MoneyUtil.toCents(initialBill.valor) ||
                                    safeDiaVal != initialBill.diaVencimento ||
                                    categoria != CategoryCatalog.normalizeCategory(initialBill.categoria) ||
                                    formaPgto != initialBill.formaPagamento ||
                                    finalCardId != initialBill.cardId
                            )
                    if (existedBeforeReferenceMonth && hasFinancialChangeOnSave && applyOnlyFromReferenceMonth && onSaveFromReferenceMonthOnly != null) {
                        onSaveFromReferenceMonthOnly(updatedBill)
                    } else {
                        onSave(updatedBill)
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text("Salvar", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.textSecondary)
            }
        }
    )
}
