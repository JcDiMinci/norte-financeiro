package com.financasquinzenal.app.ui.screens.credito

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.rules.ActiveInstallmentGroup
import com.financasquinzenal.app.domain.rules.formatMesAbrevPtBr
import com.financasquinzenal.app.domain.rules.openTargetInvoicesForAnticipation
import com.financasquinzenal.app.domain.rules.previewAnticipateInstallments
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.BankIconBadge
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.time.LocalDate
import java.time.YearMonth

@Composable
private fun PaymentMethodChipsRow(
    selectedMethod: String,
    onSelect: (String) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("Pix", "Débito", "Dinheiro").forEach { pm ->
            FilterChip(
                selected = selectedMethod == pm,
                onClick = { onSelect(pm) },
                label = { Text(pm, fontSize = 12.sp) },
                shape = CircleShape
            )
        }
    }
}

@Composable
fun PayFullInvoiceDialog(
    titleLabel: String,
    invoiceYm: YearMonth,
    pendingAmountCents: Long,
    pendingItemsCount: Int,
    hideValues: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (paymentMethod: String) -> Unit
) {
    val colors = FinanceTheme.colors
    var paymentMethod by remember { mutableStateOf("Pix") }
    val valueText = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(pendingAmountCents)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Pagar $titleLabel?",
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "Valor que sairá do saldo hoje",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onPrimaryContainer
                        )
                        TnumText(
                            text = valueText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.onPrimaryContainer
                        )
                    }
                }
                Text(
                    text = "Todos os $pendingItemsCount itens pendentes da fatura de ${MoneyUtil.formatMesExtenso(invoiceYm)} serão quitados. Você poderá desfazer esta operação.",
                    fontSize = 13.sp,
                    color = colors.tx2
                )
                Text(
                    text = "Forma de pagamento",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.tx
                )
                PaymentMethodChipsRow(paymentMethod) { paymentMethod = it }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(paymentMethod) },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
            ) {
                Text("Confirmar pagamento", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.tx2)
            }
        }
    )
}

@Composable
fun ReopenInvoiceDialog(
    titleLabel: String,
    invoiceYm: YearMonth,
    refundBalanceCents: Long,
    hideValues: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = FinanceTheme.colors
    val valueText = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(refundBalanceCents)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Reabrir $titleLabel?",
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (refundBalanceCents > 0L) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.alertaBg,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Valor que voltará ao saldo realizado",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.alerta
                            )
                            TnumText(
                                text = valueText,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.alerta
                            )
                        }
                    }
                }
                Text(
                    text = "Os lançamentos de ${MoneyUtil.formatMesExtenso(invoiceYm)} voltarão para pendente. Se houve pagamento parcial, o saldo restante e encargos gerados na fatura seguinte também serão removidos (desde que ela ainda não tenha sido paga).",
                    fontSize = 13.sp,
                    color = colors.tx2
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
            ) {
                Text("Reabrir fatura", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.tx2)
            }
        }
    )
}

@Composable
fun AdvanceOpenInvoiceDialog(
    cardName: String,
    invoiceYm: YearMonth,
    maxAmountCents: Long,
    hideValues: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (amountCents: Long, paymentMethod: String) -> Unit
) {
    val colors = FinanceTheme.colors
    var amountCents by remember(maxAmountCents) { mutableLongStateOf(0L) }
    var paymentMethod by remember { mutableStateOf("Pix") }
    val isInvalid = amountCents <= 0L || amountCents > maxAmountCents

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Adiantar fatura aberta",
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$cardName · ${MoneyUtil.formatMesExtenso(invoiceYm)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.tx2
                )
                Text(
                    text = if (hideValues) "Saldo pendente atual: R$ ••••" else "Saldo pendente atual: ${MoneyUtil.formatBrlCents(maxAmountCents)}",
                    fontSize = 12.5.sp,
                    color = colors.tx
                )
                CentsMaskedField(
                    centsRaw = amountCents,
                    onCentsChange = { amountCents = it },
                    label = "Valor do adiantamento (R$)",
                    isError = amountCents > maxAmountCents,
                    supportingText = if (amountCents > maxAmountCents) {
                        {
                            Text(
                                text = if (hideValues) "O adiantamento não pode passar do saldo pendente."
                                else "Não pode passar de ${MoneyUtil.formatBrlCents(maxAmountCents)}.",
                                fontSize = 11.sp
                            )
                        }
                    } else null
                )
                Text(
                    text = "Forma de pagamento",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.tx
                )
                PaymentMethodChipsRow(paymentMethod) { paymentMethod = it }
                Text(
                    text = "O valor sairá do seu saldo hoje e abaterá esta fatura sem fechá-la e sem virar receita.",
                    fontSize = 11.5.sp,
                    color = colors.tx2
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { if (!isInvalid) onConfirm(amountCents, paymentMethod) },
                enabled = !isInvalid,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
            ) {
                Text(
                    text = if (amountCents > 0L && !hideValues) "Adiantar ${MoneyUtil.formatBrlCents(amountCents)}" else "Confirmar adiantamento",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.tx2)
            }
        }
    )
}

@Composable
fun PartialPaymentInvoiceDialog(
    cardName: String,
    invoiceYm: YearMonth,
    pendingAmountCents: Long,
    hideValues: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (paidAmountCents: Long, chargesCents: Long, paymentMethod: String) -> Unit
) {
    val colors = FinanceTheme.colors
    var paidCents by remember(pendingAmountCents) { mutableLongStateOf(0L) }
    var chargesCents by remember { mutableLongStateOf(0L) }
    var paymentMethod by remember { mutableStateOf("Pix") }
    val remainingCents = (pendingAmountCents - paidCents).coerceAtLeast(0L)
    val isInvalid = paidCents <= 0L || paidCents >= pendingAmountCents

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Pagamento parcial",
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFFECACA))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Warning,
                        contentDescription = null,
                        tint = Color(0xFF7F1D1D),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Atenção ao rotativo: juros de cartão costumam ser muito altos. O saldo restante irá para a próxima fatura.",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF7F1D1D)
                    )
                }

                Text(
                    text = if (hideValues) "$cardName · Fatura pendente: R$ ••••" else "$cardName · Fatura pendente: ${MoneyUtil.formatBrlCents(pendingAmountCents)}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.tx2
                )

                CentsMaskedField(
                    centsRaw = paidCents,
                    onCentsChange = { paidCents = it },
                    label = "Valor que vai pagar hoje (R$)",
                    isError = paidCents >= pendingAmountCents && paidCents > 0L,
                    supportingText = if (paidCents >= pendingAmountCents && paidCents > 0L) {
                        { Text("Para quitar o valor total, use 'Pagar fatura'.", fontSize = 11.sp) }
                    } else null
                )

                CentsMaskedField(
                    centsRaw = chargesCents,
                    onCentsChange = { chargesCents = it },
                    label = "Juros e encargos na próxima fatura (opcional)"
                )

                Text(
                    text = "Forma de pagamento",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.tx
                )
                PaymentMethodChipsRow(paymentMethod) { paymentMethod = it }

                if (paidCents in 1L until pendingAmountCents) {
                    val nextLabel = formatMesAbrevPtBr(invoiceYm.plusMonths(1))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFFDE68A),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TnumText(
                                text = if (hideValues) "Sai do saldo hoje: R$ ••••" else "Sai do saldo hoje: ${MoneyUtil.formatBrlCents(paidCents)}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF78350F)
                            )
                            TnumText(
                                text = if (hideValues) {
                                    "Vai para $nextLabel: R$ ••••"
                                } else {
                                    val extra = if (chargesCents > 0L) " + ${MoneyUtil.formatBrlCents(chargesCents)} juros" else ""
                                    "Saldo restante em $nextLabel: ${MoneyUtil.formatBrlCents(remainingCents)}$extra"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF78350F)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (!isInvalid) onConfirm(paidCents, chargesCents, paymentMethod) },
                enabled = !isInvalid,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
            ) {
                Text("Confirmar parcial", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.tx2)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecordRefundDialog(
    activeCards: List<CreditCard>,
    initialCardId: String,
    invoiceYm: YearMonth,
    onDismiss: () -> Unit,
    onConfirm: (cardId: String, nome: String, valorCents: Long, categoria: String) -> Unit
) {
    val colors = FinanceTheme.colors
    var selectedCardId by remember(initialCardId) { mutableStateOf(initialCardId) }
    var nome by remember { mutableStateOf("") }
    var valorCents by remember { mutableLongStateOf(0L) }
    var categoria by remember { mutableStateOf("Outros") }
    val isInvalid = valorCents <= 0L

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Registrar estorno",
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Fatura de ${MoneyUtil.formatMesExtenso(invoiceYm)}. O estorno reduz a fatura e o gasto da categoria sem inflar receitas.",
                    fontSize = 12.sp,
                    color = colors.tx2
                )
                if (activeCards.size > 1) {
                    Text("Cartão", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.tx)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activeCards.forEach { card ->
                            FilterChip(
                                selected = selectedCardId == card.id,
                                onClick = { selectedCardId = card.id },
                                leadingIcon = { BankIconBadge(card = card, size = 18.dp, borderWidth = 1.dp) },
                                label = { Text(card.nome, fontSize = 11.5.sp) },
                                shape = CircleShape
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = nome,
                    onValueChange = { nome = it.take(48) },
                    label = { Text("Descrição") },
                    placeholder = { Text("Ex.: Devolução compra, crédito loja") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                CentsMaskedField(
                    centsRaw = valorCents,
                    onCentsChange = { valorCents = it },
                    label = "Valor do estorno (R$)"
                )
                Text("Categoria", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.tx)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CategoryCatalog.expenseCategories.forEach { cat ->
                        FilterChip(
                            selected = categoria == cat,
                            onClick = { categoria = cat },
                            label = { Text(cat, fontSize = 11.sp) },
                            shape = CircleShape
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!isInvalid) {
                        onConfirm(selectedCardId, nome.trim().ifEmpty { "Estorno" }, valorCents, categoria)
                    }
                },
                enabled = !isInvalid,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
            ) {
                Text("Salvar estorno", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.tx2)
            }
        }
    )
}

@Composable
fun AnticipateInstallmentsDialog(
    group: ActiveInstallmentGroup,
    state: FinanceUiState,
    referenceDate: LocalDate,
    hideValues: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (count: Int, fromEnd: Boolean, targetYm: YearMonth, discountCents: Long) -> Unit
) {
    val colors = FinanceTheme.colors
    val targetOptions = remember(group, state, referenceDate) {
        openTargetInvoicesForAnticipation(group, state, referenceDate)
    }
    var selectedTargetYm by remember(targetOptions) { mutableStateOf(targetOptions.firstOrNull()) }
    var fromEnd by remember { mutableStateOf(true) }
    var count by remember(selectedTargetYm) { mutableIntStateOf(1) }
    var discountCents by remember { mutableLongStateOf(0L) }

    val targetYm = selectedTargetYm
    val preview = remember(group, count, fromEnd, targetYm, discountCents) {
        if (targetYm != null) {
            previewAnticipateInstallments(group, count, fromEnd, targetYm, discountCents)
        } else null
    }
    val maxCount = preview?.availableCount ?: 0
    val safeCount = count.coerceIn(1, maxCount.coerceAtLeast(1))
    val discountInvalid = preview != null && discountCents > preview.originalSumCents

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Antecipar parcelas",
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = group.title,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.tx
                )
                if (targetOptions.isEmpty() || targetYm == null || preview == null || maxCount == 0) {
                    Text(
                        text = "Não há parcelas futuras pendentes após uma fatura aberta neste cartão.",
                        fontSize = 13.sp,
                        color = colors.tx2
                    )
                } else {
                    Text("Trazer para qual fatura aberta?", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.tx)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        targetOptions.forEach { ymOpt ->
                            val lbl = "${formatMesAbrevPtBr(ymOpt)}/${ymOpt.year.toString().takeLast(2)}"
                            FilterChip(
                                selected = targetYm == ymOpt,
                                onClick = { selectedTargetYm = ymOpt },
                                label = { Text(lbl, fontSize = 12.sp) },
                                shape = CircleShape
                            )
                        }
                    }

                    Text("Quais parcelas antecipar?", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = colors.tx)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = fromEnd,
                            onClick = { fromEnd = true },
                            label = { Text("Últimas", fontSize = 12.sp) },
                            shape = CircleShape
                        )
                        FilterChip(
                            selected = !fromEnd,
                            onClick = { fromEnd = false },
                            label = { Text("Próximas", fontSize = 12.sp) },
                            shape = CircleShape
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Quantidade (máx. $maxCount):",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.tx,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = { count = (safeCount - 1).coerceAtLeast(1) },
                            enabled = safeCount > 1,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text("−", fontWeight = FontWeight.Bold) }
                        TnumText(
                            text = "${safeCount}x",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.tx
                        )
                        OutlinedButton(
                            onClick = { count = (safeCount + 1).coerceAtMost(maxCount) },
                            enabled = safeCount < maxCount,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) { Text("+", fontWeight = FontWeight.Bold) }
                    }

                    CentsMaskedField(
                        centsRaw = discountCents,
                        onCentsChange = { discountCents = it },
                        label = "Desconto da antecipação (opcional)",
                        isError = discountInvalid,
                        supportingText = if (discountInvalid) {
                            {
                                Text(
                                    text = if (hideValues) "O desconto não pode ser maior que o valor antecipado."
                                    else "Não pode ser maior que ${MoneyUtil.formatBrlCents(preview.originalSumCents)}.",
                                    fontSize = 11.sp
                                )
                            }
                        } else null
                    )

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val lblDest = "${formatMesAbrevPtBr(targetYm)}/${targetYm.year.toString().takeLast(2)}"
                            Text(
                                text = "Resumo (${safeCount}x → $lblDest)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onPrimaryContainer
                            )
                            TnumText(
                                text = if (hideValues) "Total antecipado: R$ ••••" else "Total antecipado: ${MoneyUtil.formatBrlCents(preview.finalSumCents)}",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.onPrimaryContainer
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (targetOptions.isNotEmpty() && targetYm != null && maxCount > 0) {
                Button(
                    onClick = { if (!discountInvalid) onConfirm(safeCount, fromEnd, targetYm, discountCents) },
                    enabled = !discountInvalid,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
                ) {
                    Text("Antecipar", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Fechar", color = colors.tx2)
            }
        }
    )
}

@Composable
fun DeleteInstallmentChoiceDialog(
    title: String,
    thisItem: TransactionItem,
    thisAndFutureItems: List<TransactionItem>,
    hideValues: Boolean,
    onDismiss: () -> Unit,
    onDeleteOnlyThis: () -> Unit,
    onDeleteThisAndFuture: () -> Unit
) {
    val colors = FinanceTheme.colors
    val futureSumCents = remember(thisAndFutureItems) {
        thisAndFutureItems.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Excluir parcelamento",
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "$title possui ${thisAndFutureItems.size} parcela(s) a partir desta.",
                    fontSize = 13.sp,
                    color = colors.tx2
                )
                OutlinedButton(
                    onClick = onDeleteOnlyThis,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, colors.cardBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val v = if (hideValues) "R$ ••••" else MoneyUtil.formatBrl(thisItem.valor)
                    Text("Excluir só esta ($v)", color = colors.tx, fontWeight = FontWeight.SemiBold)
                }
                if (thisAndFutureItems.size > 1) {
                    Button(
                        onClick = onDeleteThisAndFuture,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.despesa, contentColor = colors.onDespesa),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val v = if (hideValues) "R$ ••••" else MoneyUtil.formatBrlCents(futureSumCents)
                        Text("Excluir esta e futuras (${thisAndFutureItems.size}x · $v)", fontWeight = FontWeight.Bold)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.tx2)
            }
        }
    )
}
