package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.rules.belowFloor
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.theme.DarkFinanceColors
import com.financasquinzenal.app.ui.theme.DarkM3ColorScheme
import com.financasquinzenal.app.ui.theme.LarksTonguesFinanceColors
import com.financasquinzenal.app.ui.theme.LarksTonguesM3ColorScheme
import com.financasquinzenal.app.ui.theme.FinanceTheme
import com.financasquinzenal.app.ui.theme.LocalFinanceColors

private fun formatCentsPtBr(cents: Long, hideValues: Boolean = false): String =
    MoneyUtil.formatBrlCents(cents.coerceAtLeast(0L), hideValues)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetValueDialog(
    title: String,
    initialCents: Long,
    maxWithoutExceedingCents: Long,
    showFloorField: Boolean,
    initialFloorCents: Long?,
    hideValues: Boolean = false,
    onConfirm: (valueCents: Long, floorCents: Long?) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FinanceTheme.colors
    val safeMaxCents = maxWithoutExceedingCents.coerceAtLeast(0L)

    var valueCents by rememberSaveable(initialCents) {
        mutableLongStateOf(initialCents.coerceAtLeast(0L))
    }
    var floorCents by rememberSaveable(initialFloorCents, showFloorField) {
        mutableLongStateOf(if (showFloorField) (initialFloorCents ?: 0L).coerceAtLeast(0L) else 0L)
    }

    val excessCents = (valueCents - safeMaxCents).coerceAtLeast(0L)
    val effectiveFloorCents = if (showFloorField) floorCents.takeIf { it > 0L } else null
    val isFloorAboveValue = belowFloor(plannedCents = valueCents, floorCents = effectiveFloorCents)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.card,
        titleContentColor = colors.tx,
        textContentColor = colors.tx,
        title = {
            Text(
                text = "Valor planejado: $title",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.tx
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CentsMaskedField(
                    centsRaw = valueCents,
                    onCentsChange = { valueCents = it.coerceAtLeast(0L) },
                    label = "Valor mensal (R$)",
                    imeAction = if (showFloorField) ImeAction.Next else ImeAction.Done
                )

                Text(
                    text = "Máximo sem passar do disponível: ${formatCentsPtBr(safeMaxCents, hideValues)}",
                    fontSize = 13.sp,
                    color = colors.tx2
                )

                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = { valueCents = safeMaxCents },
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = colors.primary)
                    ) {
                        Text(
                            text = "Usar máximo",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    if (valueCents > 0L) {
                        TextButton(
                            onClick = { valueCents = 0L },
                            modifier = Modifier.heightIn(min = 48.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.tx2)
                        ) {
                            Text(
                                text = "Zerar",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (excessCents > 0L) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { liveRegion = LiveRegionMode.Polite },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = null,
                            tint = colors.despesa,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Passa ${formatCentsPtBr(excessCents, hideValues)} do disponível",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.despesa
                        )
                    }
                }

                if (showFloorField) {
                    Spacer(modifier = Modifier.height(4.dp))

                    CentsMaskedField(
                        centsRaw = floorCents,
                        onCentsChange = { floorCents = it.coerceAtLeast(0L) },
                        label = "Piso (aviso)"
                    )

                    Text(
                        text = "Avisa quando o valor ficar abaixo disso. Não bloqueia.",
                        fontSize = 12.sp,
                        color = colors.tx2
                    )

                    if (floorCents > 0L) {
                        TextButton(
                            onClick = { floorCents = 0L },
                            modifier = Modifier.heightIn(min = 48.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = colors.tx2)
                        ) {
                            Text(
                                text = "Remover piso",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    if (isFloorAboveValue) {
                        Text(
                            text = "O piso está acima do valor",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.alerta
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(valueCents, effectiveFloorCents) },
                modifier = Modifier.heightIn(min = 48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text(
                    text = "Aplicar",
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.tx2)
            ) {
                Text(
                    text = "Cancelar",
                    fontWeight = FontWeight.Medium
                )
            }
        }
    )
}

@Composable
fun FloorCrossDialog(
    category: String,
    floorCents: Long,
    hideValues: Boolean = false,
    onReduce: () -> Unit,
    onKeep: () -> Unit
) {
    val colors = FinanceTheme.colors
    val formattedFloor = formatCentsPtBr(floorCents.coerceAtLeast(0L), hideValues)

    AlertDialog(
        onDismissRequest = onKeep,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.card,
        titleContentColor = colors.tx,
        textContentColor = colors.tx,
        title = {
            Text(
                text = "$category abaixo do piso",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.tx
            )
        },
        text = {
            Text(
                text = "$category abaixo do piso de $formattedFloor. Reduzir mesmo assim?",
                fontSize = 14.sp,
                color = colors.tx2
            )
        },
        confirmButton = {
            Button(
                onClick = onReduce,
                modifier = Modifier.heightIn(min = 48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text(
                    text = "Reduzir",
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = onKeep,
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = colors.tx2)
            ) {
                Text(
                    text = "Manter",
                    fontWeight = FontWeight.Medium
                )
            }
        }
    )
}

@Composable
private fun DialogPreviewWrapper(
    darkTheme: Boolean,
    content: @Composable () -> Unit
) {
    val financeColors = if (darkTheme) DarkFinanceColors else LarksTonguesFinanceColors
    val m3Scheme = if (darkTheme) DarkM3ColorScheme else LarksTonguesM3ColorScheme

    MaterialTheme(colorScheme = m3Scheme) {
        CompositionLocalProvider(LocalFinanceColors provides financeColors) {
            Surface(color = financeColors.bg) {
                content()
            }
        }
    }
}

@Preview(name = "Valor Exato - Sem Piso (Escuro)")
@Composable
private fun PreviewBudgetValueDialogNoFloorDark() {
    DialogPreviewWrapper(darkTheme = true) {
        BudgetValueDialog(
            title = "Lazer e Assinaturas",
            initialCents = 25_000L,
            maxWithoutExceedingCents = 40_000L,
            showFloorField = false,
            initialFloorCents = null,
            onConfirm = { _, _ -> },
            onDismiss = {}
        )
    }
}

@Preview(name = "Valor Exato - Com Piso e Avisos (Escuro)")
@Composable
private fun PreviewBudgetValueDialogFloorAndWarningsDark() {
    DialogPreviewWrapper(darkTheme = true) {
        BudgetValueDialog(
            title = "Alimentação",
            initialCents = 55_000L,
            maxWithoutExceedingCents = 45_000L,
            showFloorField = true,
            initialFloorCents = 60_000L,
            onConfirm = { _, _ -> },
            onDismiss = {}
        )
    }
}

@Preview(name = "Valor Exato - Sem Piso Acima do Máximo (Lark's Tongues)")
@Composable
private fun PreviewBudgetValueDialogOverMaxLarks() {
    DialogPreviewWrapper(darkTheme = false) {
        BudgetValueDialog(
            title = "Compras e Pessoal",
            initialCents = 50_000L,
            maxWithoutExceedingCents = 32_000L,
            showFloorField = false,
            initialFloorCents = null,
            onConfirm = { _, _ -> },
            onDismiss = {}
        )
    }
}

@Preview(name = "Valor Exato - Piso Acima do Valor (Lark's Tongues)")
@Composable
private fun PreviewBudgetValueDialogFloorAboveValueLarks() {
    DialogPreviewWrapper(darkTheme = false) {
        BudgetValueDialog(
            title = "Saúde",
            initialCents = 20_000L,
            maxWithoutExceedingCents = 45_000L,
            showFloorField = true,
            initialFloorCents = 30_000L,
            onConfirm = { _, _ -> },
            onDismiss = {}
        )
    }
}

@Preview(name = "Piso Cruzado (Escuro)")
@Composable
private fun PreviewFloorCrossDialogDark() {
    DialogPreviewWrapper(darkTheme = true) {
        FloorCrossDialog(
            category = "Alimentação",
            floorCents = 30_000L,
            onReduce = {},
            onKeep = {}
        )
    }
}

@Preview(name = "Piso Cruzado (Lark's Tongues)")
@Composable
private fun PreviewFloorCrossDialogLarks() {
    DialogPreviewWrapper(darkTheme = false) {
        FloorCrossDialog(
            category = "Alimentação",
            floorCents = 30_000L,
            onReduce = {},
            onKeep = {}
        )
    }
}