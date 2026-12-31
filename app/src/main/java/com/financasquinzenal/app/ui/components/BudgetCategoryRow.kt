package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.rules.STEP_CENTS
import com.financasquinzenal.app.domain.rules.sliderFraction
import com.financasquinzenal.app.domain.rules.stepDown
import com.financasquinzenal.app.domain.rules.stepUp
import com.financasquinzenal.app.domain.rules.valueFromSlider
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.theme.BeatriceFinanceColors
import com.financasquinzenal.app.ui.theme.DarkFinanceColors
import com.financasquinzenal.app.ui.theme.FinanceColors
import com.financasquinzenal.app.ui.theme.FinanceTheme
import com.financasquinzenal.app.ui.theme.FishmansFinanceColors
import com.financasquinzenal.app.ui.theme.LarksTonguesFinanceColors
import com.financasquinzenal.app.ui.theme.LightFinanceColors
import com.financasquinzenal.app.ui.theme.LocalFinanceColors
import com.financasquinzenal.app.ui.theme.LocalFinanceTypography

@Composable
fun BudgetCategoryRow(
    key: CategoryKey,
    title: String,
    subtitle: String,
    subtitleIsAlert: Boolean = false,
    plannedCents: Long,
    availableCents: Long,
    remainingCents: Long,
    onPlannedChange: (Long) -> Unit,
    onPlannedChangeFinished: () -> Unit,
    onEditValue: () -> Unit,
    onNoRemaining: () -> Unit,
    hideValues: Boolean = false,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val accentColor = colors.categoryTint(key)
    val formattedValue = formatCents(plannedCents, hideValues)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Linha 1: Badge + Título/Subtítulo + Botão de Valor
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CategoryIconBadge(
                key = key,
                size = 36.dp,
                iconSize = 20.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = title,
                    color = colors.tx,
                    style = FinanceTheme.typography.rowTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    color = if (subtitleIsAlert) colors.alerta else colors.tx2,
                    style = FinanceTheme.typography.meta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            BudgetValueButton(
                formattedValue = formattedValue,
                title = title,
                onClick = onEditValue
            )
        }

        // Linha 2: Botão - + Slider + Botão +
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BudgetStepButton(
                isIncrement = false,
                enabled = plannedCents > 0L,
                categoryTint = accentColor,
                title = title,
                onStep = { mult ->
                    val next = stepDown(plannedCents, STEP_CENTS * mult)
                    onPlannedChange(next)
                },
                onStepFinished = onPlannedChangeFinished
            )

            BudgetSlider(
                key = key,
                title = title,
                plannedCents = plannedCents,
                availableCents = availableCents,
                remainingCents = remainingCents,
                onPlannedChange = onPlannedChange,
                onPlannedChangeFinished = onPlannedChangeFinished,
                hideValues = hideValues,
                modifier = Modifier.weight(1f)
            )

            BudgetStepButton(
                isIncrement = true,
                enabled = true, // "+" nunca desativa por falta de restante; chama onNoRemaining se <= 0
                canRepeat = remainingCents > 0L,
                categoryTint = accentColor,
                title = title,
                onStep = { mult ->
                    if (remainingCents <= 0L) {
                        onNoRemaining()
                    } else {
                        val next = stepUp(plannedCents, remainingCents, STEP_CENTS * mult)
                        onPlannedChange(next)
                    }
                },
                onStepFinished = onPlannedChangeFinished
            )
        }
    }
}

@Composable
fun BudgetValueButton(
    formattedValue: String,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors

    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 104.dp)
            .clip(CircleShape)
            .background(colors.card2)
            .clickable(
                onClick = onClick,
                role = Role.Button,
                onClickLabel = "Editar valor de $title"
            )
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = "Editar valor de $title, $formattedValue"
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = formattedValue,
                style = FinanceTheme.typography.listValue,
                color = colors.tx,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Icon(
                imageVector = Icons.Default.Edit,
                contentDescription = null,
                tint = colors.tx2,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
fun BudgetStepButton(
    isIncrement: Boolean,
    enabled: Boolean,
    categoryTint: androidx.compose.ui.graphics.Color,
    title: String,
    onStep: (multiplier: Int) -> Unit,
    onStepFinished: () -> Unit,
    modifier: Modifier = Modifier,
    canRepeat: Boolean = true
) {
    val colors = FinanceTheme.colors
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }

    val actionDescription = if (isIncrement) {
        "Aumentar $title em R$ 10,00"
    } else {
        "Diminuir $title em R$ 10,00"
    }

    val iconColor = if (!enabled) {
        colors.ctl
    } else if (isIncrement) {
        categoryTint
    } else {
        colors.tx
    }

    val currentEnabled by rememberUpdatedState(enabled)
    val currentCanRepeat by rememberUpdatedState(canRepeat)
    val currentOnStep by rememberUpdatedState(onStep)
    val currentOnStepFinished by rememberUpdatedState(onStepFinished)

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .indication(interactionSource, ripple(bounded = true))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = true)
                    if (!currentEnabled) return@awaitEachGesture

                    val press = PressInteraction.Press(down.position)
                    interactionSource.tryEmit(press)

                    var didStep = false
                    var releasedNormally = false
                    try {
                        // Aguarda janela inicial: se soltar antes (tap simples) sem ser consumido por scroll, aplica 1 passo
                        val initialWait = withTimeoutOrNull(350L) {
                            waitForUpOrCancellation()
                        }
                        if (initialWait != null) {
                            releasedNormally = true
                            if (!initialWait.isConsumed && currentEnabled) {
                                currentOnStep(1)
                                didStep = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                        } else if (!down.isConsumed && currentEnabled) {
                            // Long-press iniciado: aplica primeiro passo e entra em repetição (acelerando 5x após 1500ms)
                            currentOnStep(1)
                            didStep = true
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                            var accumulatedTime = 350L
                            while (currentEnabled && currentCanRepeat) {
                                val upOrCancel = withTimeoutOrNull(120L) {
                                    waitForUpOrCancellation()
                                }
                                if (upOrCancel == null) {
                                    accumulatedTime += 120L
                                    if (currentEnabled && currentCanRepeat) {
                                        val multiplier = if (accumulatedTime >= 1500L) 5 else 1
                                        currentOnStep(multiplier)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                } else {
                                    releasedNormally = true
                                    break
                                }
                            }
                        }
                    } finally {
                        interactionSource.tryEmit(
                            if (releasedNormally) PressInteraction.Release(press)
                            else PressInteraction.Cancel(press)
                        )
                        if (didStep) {
                            currentOnStepFinished()
                        }
                    }
                }
            }
            .semantics(mergeDescendants = true) {
                contentDescription = actionDescription
                role = Role.Button
                if (!enabled) {
                    disabled()
                } else {
                    onClick(label = actionDescription) {
                        currentOnStep(1)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnStepFinished()
                        true
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isIncrement) Icons.Default.Add else Icons.Default.Remove,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(24.dp)
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BudgetSlider(
    key: CategoryKey,
    plannedCents: Long,
    availableCents: Long,
    remainingCents: Long,
    onPlannedChange: (Long) -> Unit,
    onPlannedChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = "",
    hideValues: Boolean = false
) {
    val colors = FinanceTheme.colors
    val categoryTint = colors.categoryTint(key)
    val fraction = sliderFraction(plannedCents, availableCents)

    val formattedValue = formatCents(plannedCents, hideValues)
    val percentText = if (hideValues) {
        "••%"
    } else if (availableCents > 0L) {
        "${(fraction * 100).toInt()}%"
    } else {
        "0%"
    }

    Slider(
        value = fraction,
        onValueChange = { f ->
            val newValue = valueFromSlider(f, availableCents, plannedCents, remainingCents, STEP_CENTS)
            onPlannedChange(newValue)
        },
        onValueChangeFinished = onPlannedChangeFinished,
        enabled = availableCents > 0L,
        valueRange = 0f..1f,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics {
                if (title.isNotBlank()) {
                    contentDescription = "Orçamento de $title"
                }
                stateDescription = "$formattedValue, $percentText do disponível"
            },
        thumb = {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(colors.card)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(if (availableCents > 0L) categoryTint else colors.ctl)
            )
        },
        track = { sliderState ->
            val trackFraction = sliderState.value
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape)
                    .background(colors.card2)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(trackFraction)
                        .clip(CircleShape)
                        .background(if (availableCents > 0L) categoryTint else colors.ctl)
                )
            }
        }
    )
}

private fun formatCents(cents: Long, hideValues: Boolean = false): String =
    MoneyUtil.formatBrlCents(cents, hideValues)

// ============================================================================
// PREVIEWS NAS 5 PALETAS DO APP
// ============================================================================

@Composable
private fun PreviewPaletteContainer(
    title: String,
    colors: FinanceColors,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(
        LocalFinanceColors provides colors,
        LocalFinanceTypography provides com.financasquinzenal.app.ui.theme.DefaultFinanceTypography
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bg)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = title,
                color = colors.tx,
                style = FinanceTheme.typography.sectionTitle,
                fontSize = 14.sp,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            content()
        }
    }
}

@Composable
private fun RowPreviewScenarios() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Cenário 1: Normal - Alimentação
        BudgetCategoryRow(
            key = CategoryKey.ALIMENTACAO,
            title = "Alimentação",
            subtitle = "29% • R$ 14,52/dia",
            subtitleIsAlert = false,
            plannedCents = 45_000L,
            availableCents = 153_000L,
            remainingCents = 25_000L,
            onPlannedChange = {},
            onPlannedChangeFinished = {},
            onEditValue = {},
            onNoRemaining = {}
        )

        // Cenário 2: Valor no piso (subtítulo em alerta) - Saúde
        BudgetCategoryRow(
            key = CategoryKey.SAUDE,
            title = "Saúde",
            subtitle = "Piso mínimo de R$ 90,00 atingido",
            subtitleIsAlert = true,
            plannedCents = 9_000L,
            availableCents = 153_000L,
            remainingCents = 10_000L,
            onPlannedChange = {},
            onPlannedChangeFinished = {},
            onEditValue = {},
            onNoRemaining = {}
        )

        // Cenário 3: Valor zero (botão - desativado) - Lazer e Assinaturas
        BudgetCategoryRow(
            key = CategoryKey.LAZER,
            title = "Lazer e Assinaturas",
            subtitle = "Nenhum valor planejado",
            subtitleIsAlert = false,
            plannedCents = 0L,
            availableCents = 153_000L,
            remainingCents = 40_000L,
            onPlannedChange = {},
            onPlannedChangeFinished = {},
            onEditValue = {},
            onNoRemaining = {}
        )

        // Cenário 4: "+" sem restante (dispara aviso) - Compras e Pessoal
        BudgetCategoryRow(
            key = CategoryKey.COMPRAS,
            title = "Compras e Pessoal",
            subtitle = "13% do disponível",
            subtitleIsAlert = false,
            plannedCents = 20_000L,
            availableCents = 153_000L,
            remainingCents = 0L,
            onPlannedChange = {},
            onPlannedChangeFinished = {},
            onEditValue = {},
            onNoRemaining = {}
        )

        // Cenário 5: Restante negativo / Metas e acordos
        BudgetCategoryRow(
            key = CategoryKey.META,
            title = "Metas e acordos",
            subtitle = "Falta distribuir: -R$ 50,00",
            subtitleIsAlert = true,
            plannedCents = 30_000L,
            availableCents = 153_000L,
            remainingCents = -5_000L,
            onPlannedChange = {},
            onPlannedChangeFinished = {},
            onEditValue = {},
            onNoRemaining = {}
        )
    }
}

@Preview(name = "Tema Escuro", showBackground = true)
@Composable
private fun BudgetCategoryRowDarkPreview() {
    PreviewPaletteContainer("TEMA ESCURO", DarkFinanceColors) {
        RowPreviewScenarios()
    }
}

@Preview(name = "Tema Claro", showBackground = true)
@Composable
private fun BudgetCategoryRowLightPreview() {
    PreviewPaletteContainer("TEMA CLARO", LightFinanceColors) {
        RowPreviewScenarios()
    }
}

@Preview(name = "Tema Fishmans", showBackground = true)
@Composable
private fun BudgetCategoryRowFishmansPreview() {
    PreviewPaletteContainer("TEMA FISHMANS", FishmansFinanceColors) {
        RowPreviewScenarios()
    }
}

@Preview(name = "Tema Lark's Tongues", showBackground = true)
@Composable
private fun BudgetCategoryRowLarksTonguesPreview() {
    PreviewPaletteContainer("TEMA LARK'S TONGUES IN ASPIC", LarksTonguesFinanceColors) {
        RowPreviewScenarios()
    }
}

@Preview(name = "Tema Beatrice", showBackground = true)
@Composable
private fun BudgetCategoryRowBeatricePreview() {
    PreviewPaletteContainer("TEMA BEATRICE", BeatriceFinanceColors) {
        RowPreviewScenarios()
    }
}