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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.FixedIncome
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.time.YearMonth

private val INCOME_RECEIPT_METHODS = listOf("Pix", "Transferência", "Cartão Benefício", "Dinheiro")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FixedIncomeEditorDialog(
    initialIncome: FixedIncome,
    isNew: Boolean,
    referenceMonth: YearMonth,
    onDismiss: () -> Unit,
    onSave: (FixedIncome) -> Unit,
    onSaveFromReferenceMonthOnly: ((FixedIncome) -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    var nome by rememberSaveable(initialIncome.id) { mutableStateOf(initialIncome.nome) }
    var categoria by rememberSaveable(initialIncome.id) {
        mutableStateOf(
            if (isNew && initialIncome.categoria.isBlank()) "Renda Extra"
            else CategoryCatalog.normalizeIncomeCategory(initialIncome.categoria)
        )
    }
    var centsRaw by rememberSaveable(initialIncome.id) { mutableLongStateOf(MoneyUtil.toCents(initialIncome.valor)) }
    var diaStr by rememberSaveable(initialIncome.id) { mutableStateOf(initialIncome.diaRecebimento.toString()) }
    var formaRecebimento by rememberSaveable(initialIncome.id) {
        mutableStateOf(initialIncome.formaRecebimento.ifBlank { "Pix" })
    }
    var inicioYmStr by rememberSaveable(initialIncome.id) {
        mutableStateOf(formatYearMonthBr(initialIncome.inicioYm.ifBlank { if (isNew) referenceMonth.toString() else "" }))
    }
    var fimYmStr by rememberSaveable(initialIncome.id) { mutableStateOf(formatYearMonthBr(initialIncome.fimYm)) }
    val existedBeforeReferenceMonth = remember(isNew, initialIncome.inicioYm, referenceMonth) {
        if (isNew) {
            false
        } else if (initialIncome.inicioYm.isBlank()) {
            true
        } else {
            val parsed = runCatching { YearMonth.parse(initialIncome.inicioYm) }.getOrNull()
            parsed == null || parsed.isBefore(referenceMonth)
        }
    }
    var applyOnlyFromReferenceMonth by rememberSaveable(initialIncome.id, referenceMonth.toString()) {
        mutableStateOf(existedBeforeReferenceMonth)
    }
    var erroMsg by rememberSaveable(initialIncome.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.card,
        title = {
            Text(
                text = if (isNew) "Nova receita recorrente" else "Editar receita recorrente",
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
                    },
                    label = { Text("Nome da receita") },
                    placeholder = { Text("Ex.: Vale-alimentação, Aluguel, Freela") },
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

                OutlinedTextField(
                    value = diaStr,
                    onValueChange = {
                        diaStr = it.filter { ch -> ch.isDigit() }.take(2)
                        erroMsg = null
                    },
                    label = { Text("Dia previsto de recebimento (1 a 31)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Categoria", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryCatalog.incomeCategories.forEach { cat ->
                        FilterChip(
                            selected = categoria == cat,
                            onClick = { categoria = cat },
                            label = { Text(cat, fontSize = 11.sp) },
                            shape = CircleShape
                        )
                    }
                }

                Text("Forma de recebimento", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    INCOME_RECEIPT_METHODS.forEach { pm ->
                        FilterChip(
                            selected = formaRecebimento == pm,
                            onClick = { formaRecebimento = pm },
                            label = { Text(pm, fontSize = 11.sp) },
                            shape = CircleShape
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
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
                        label = { Text("Início (MM/AAAA)", maxLines = 1) },
                        placeholder = { Text("12/2026") },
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
                    verticalAlignment = Alignment.CenterVertically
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
                        label = { Text("Fim (opcional)", maxLines = 1) },
                        placeholder = { Text("Contínua") },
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
                    centsRaw != MoneyUtil.toCents(initialIncome.valor) ||
                        diaStr != initialIncome.diaRecebimento.toString() ||
                        categoria != CategoryCatalog.normalizeIncomeCategory(initialIncome.categoria) ||
                        formaRecebimento != initialIncome.formaRecebimento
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
                    val diaVal = diaStr.toIntOrNull()
                    val normalizedInicioYm = parseAndNormalizeYearMonthInput(inicioYmStr)
                    val normalizedFimYm = parseAndNormalizeYearMonthInput(fimYmStr)
                    if (nomeTrim.isEmpty()) {
                        erroMsg = "Informe o nome da receita recorrente."
                        return@Button
                    }
                    if (valorBd <= MoneyUtil.ZERO) {
                        erroMsg = "Informe um valor maior que R$ 0,00."
                        return@Button
                    }
                    if (diaVal == null || diaVal !in 1..31) {
                        erroMsg = "Dia de recebimento deve estar entre 1 e 31."
                        return@Button
                    }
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
                    val updatedIncome = initialIncome.copy(
                        nome = nomeTrim,
                        categoria = categoria,
                        valor = valorBd,
                        diaRecebimento = diaVal,
                        formaRecebimento = formaRecebimento,
                        inicioYm = normalizedInicioYm,
                        fimYm = normalizedFimYm
                    )
                    val hasFinancialChangeOnSave = !isNew && (
                        centsRaw != MoneyUtil.toCents(initialIncome.valor) ||
                            diaVal != initialIncome.diaRecebimento ||
                            categoria != CategoryCatalog.normalizeIncomeCategory(initialIncome.categoria) ||
                            formaRecebimento != initialIncome.formaRecebimento
                        )
                    if (existedBeforeReferenceMonth && hasFinancialChangeOnSave && applyOnlyFromReferenceMonth && onSaveFromReferenceMonthOnly != null) {
                        onSaveFromReferenceMonthOnly(updatedIncome)
                    } else {
                        onSave(updatedIncome)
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
