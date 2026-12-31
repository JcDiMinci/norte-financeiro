package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.rules.suggestMoveToGoalCents
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.theme.FinanceTheme

data class MoveSource(val category: String, val key: CategoryKey, val plannedCents: Long)

@Composable
fun MoveFromCategoryDialog(
    notice: BudgetNotice,
    sources: List<MoveSource>,
    hideValues: Boolean = false,
    onConfirm: (category: String, cents: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FinanceTheme.colors
    val validSources = remember(sources) {
        sources.filter { it.plannedCents > 0L }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.card,
            border = BorderStroke(1.dp, colors.line)
        ) {
            if (validSources.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = "Tirar de outra categoria",
                        color = colors.tx,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Nenhuma categoria com valor planejado para transferir.",
                        color = colors.tx2,
                        fontSize = 14.sp
                    )
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        )
                    ) {
                        Text(
                            text = "Fechar",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                var selectedCategory by rememberSaveable {
                    mutableStateOf(validSources.first().category)
                }
                val selectedSource = validSources.firstOrNull { it.category == selectedCategory }
                    ?: validSources.first()

                var amountCents by rememberSaveable(notice.previousCents, notice.newCents) {
                    mutableLongStateOf(suggestMoveToGoalCents(notice, selectedSource.plannedCents))
                }

                val exceedsSource = amountCents > selectedSource.plannedCents
                val previousFormatted = remember(notice.previousCents, hideValues) {
                    MoneyUtil.formatBrlCents(notice.previousCents.coerceAtLeast(0L), hideValues)
                }
                val newFormatted = remember(notice.newCents, hideValues) {
                    MoneyUtil.formatBrlCents(notice.newCents.coerceAtLeast(0L), hideValues)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Tirar de outra categoria",
                        color = colors.tx,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = "As metas passaram de $previousFormatted para $newFormatted. De qual categoria você quer devolver valor?",
                        color = colors.tx2,
                        fontSize = 14.sp
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        validSources.forEach { source ->
                            val isSelected = source.category == selectedSource.category
                            val rowShape = RoundedCornerShape(14.dp)
                            val plannedFormatted = remember(source.plannedCents, hideValues) {
                                MoneyUtil.formatBrlCents(source.plannedCents.coerceAtLeast(0L), hideValues)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clip(rowShape)
                                    .background(if (isSelected) colors.card2 else colors.card)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) colors.primary else colors.line,
                                        shape = rowShape
                                    )
                                    .selectable(
                                        selected = isSelected,
                                        onClick = {
                                            selectedCategory = source.category
                                            amountCents = suggestMoveToGoalCents(notice, source.plannedCents)
                                        },
                                        role = Role.RadioButton
                                    )
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                RadioButton(
                                    selected = isSelected,
                                    onClick = null,
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = colors.primary,
                                        unselectedColor = colors.tx2
                                    )
                                )
                                CategoryIconBadge(
                                    key = source.key,
                                    size = 28.dp,
                                    iconSize = 16.dp
                                )
                                Text(
                                    text = source.category,
                                    color = colors.tx,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = plannedFormatted,
                                    color = colors.tx2,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                            }
                        }
                    }

                    CentsMaskedField(
                        centsRaw = amountCents,
                        onCentsChange = { amountCents = it },
                        label = "Valor para devolver"
                    )

                    if (exceedsSource) {
                        val maxFormatted = MoneyUtil.formatBrlCents(selectedSource.plannedCents.coerceAtLeast(0L), hideValues)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.alertaBg)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "O valor digitado passa do planejado em ${selectedSource.category} ($maxFormatted) e será limitado ao confirmar.",
                                color = colors.alerta,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, colors.line),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = colors.tx
                            )
                        ) {
                            Text(
                                text = "Cancelar",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        Button(
                            onClick = {
                                val cappedCents = amountCents.coerceIn(0L, selectedSource.plannedCents)
                                if (cappedCents > 0L) {
                                    onConfirm(selectedSource.category, cappedCents)
                                }
                            },
                            enabled = amountCents > 0L,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary,
                                disabledContainerColor = colors.card2,
                                disabledContentColor = colors.tx.copy(alpha = 0.38f)
                            )
                        ) {
                            Text(
                                text = "Mover para metas",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatPtBrAmount(cents: Long): String =
    MoneyUtil.formatNumericCents(cents.coerceAtLeast(0L))