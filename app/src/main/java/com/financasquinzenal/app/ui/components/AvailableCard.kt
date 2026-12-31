package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.rules.availableCents
import com.financasquinzenal.app.domain.rules.percentsOfAvailable
import com.financasquinzenal.app.domain.rules.remainingCents
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.theme.*

/**
 * Formata valores em centavos no padrão monetário brasileiro (ex: R$ 3.250,55).
 */
private fun formatCents(cents: Long, hideValues: Boolean = false): String =
    MoneyUtil.formatBrlCents(cents, hideValues)

@Composable
fun AvailableCard(
    incomeCents: Long,
    fixedCents: Long,
    segments: List<BudgetBarSegment>,   // do P06: Metas + categorias, em ordem
    hideValues: Boolean = false,
    onReduceGoals: (() -> Unit)? = null,
    onAllocateRemainingToGoals: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors

    val availableCents = availableCents(incomeCents, fixedCents)
    val distributedCents = segments.sumOf { it.cents }
    val remainingCents = remainingCents(availableCents, distributedCents)

    // Cálculo da porcentagem distribuída sobre o Disponível (honesto > 100% quando há excesso)
    val percents = percentsOfAvailable(segments.map { it.cents }, availableCents)
    val distributedPct = if (availableCents <= 0L) {
        0
    } else if (remainingCents >= 0L) {
        100 - (percents.lastOrNull() ?: 0)
    } else {
        percents.dropLast(1).sum()
    }

    // Texto de acessibilidade resumido do cartão
    val accessibleText = if (hideValues) {
        "Disponível: valores ocultos no modo privacidade."
    } else {
        buildString {
            append("Disponível ${formatCents(availableCents)}. ")
            if (availableCents > 0L) {
                append("Distribuído $distributedPct%. ")
                if (remainingCents == 0L) {
                    append("Restante R$ 0,00.")
                } else if (remainingCents > 0L) {
                    append("Falta distribuir ${formatCents(remainingCents)}.")
                } else {
                    append("Passou ${formatCents(-remainingCents)}.")
                }
            } else {
                append("Sem valor disponível: as contas fixas passam da receita.")
            }
        }
    }

    val zeroOrNegativeMessage = when {
        incomeCents <= 0L -> "Defina sua renda para distribuir o orçamento"
        availableCents == 0L -> "Sem valor disponível: as contas fixas consomem toda a receita"
        else -> "Sem valor disponível: as contas fixas passam da receita"
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = colors.card),
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics(mergeDescendants = true) {
                        contentDescription = accessibleText
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // 1. Linha de cima: "Disponível"
                Text(
                    text = "Disponível",
                    style = FinanceTheme.typography.labelMedium,
                    color = colors.tx2
                )

                // 2. Valor grande (tabular numerals em Inter com auto-resize para fontScale grande)
                val formattedAvailable = formatCents(availableCents, hideValues)
                val fontScale = LocalDensity.current.fontScale
                var availableFontSize by remember(formattedAvailable, fontScale) { mutableStateOf(32.sp) }
                Text(
                    text = formattedAvailable,
                    style = FinanceTheme.typography.heroNumber.copy(
                        fontSize = availableFontSize,
                        lineHeight = (availableFontSize.value * 1.18f).sp
                    ),
                    color = if (!hideValues && availableCents < 0L) colors.despesa else colors.tx,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        if (result.hasVisualOverflow && availableFontSize.value > 18.5f) {
                            availableFontSize = (availableFontSize.value * 0.88f).coerceAtLeast(18f).sp
                        }
                    }
                )

                // 3. Conta: "Receita R$ X − Compromissos fixos R$ Y"
                Text(
                    text = "Receita ${formatCents(incomeCents, hideValues)} − Compromissos fixos ${formatCents(fixedCents, hideValues)}",
                    style = FinanceTheme.typography.labelMedium,
                    color = colors.tx2
                )
            }

            // 4. StackedBudgetBar com legenda
            StackedBudgetBar(
                segments = segments,
                remainingCents = remainingCents,
                hideValues = hideValues,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(4.dp))

            // 5. Linha de status (alto mínimo 48 dp)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                when {
                    availableCents <= 0L -> {
                        // disponível <= 0: "Sem valor disponível: as contas fixas passam da receita"
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(colors.alertaBg, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = colors.alerta,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = zeroOrNegativeMessage,
                                style = FinanceTheme.typography.meta.copy(fontWeight = FontWeight.Medium),
                                color = colors.alerta,
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { liveRegion = LiveRegionMode.Polite }
                            )
                        }
                    }

                    remainingCents == 0L -> {
                        // restante = 0 e disponível > 0: "Distribuído 100%" e "Restante R$ 0,00"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = colors.receita,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = if (hideValues) "Distribuído ••%" else "Distribuído 100%",
                                    fontSize = 14.sp,
                                    color = colors.receita,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Restante ${formatCents(0L, hideValues)}",
                                fontSize = 14.sp,
                                color = colors.receita,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                        }
                    }

                    remainingCents > 0L -> {
                        // restante > 0: "Distribuído N%" e "Falta distribuir R$ X"
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.alertaBg, RoundedCornerShape(14.dp))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Info,
                                        contentDescription = null,
                                        tint = colors.alerta,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = if (hideValues) "Distribuído ••%" else "Distribuído $distributedPct%",
                                        fontSize = 13.sp,
                                        color = colors.alerta,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(
                                    text = "Falta distribuir ${formatCents(remainingCents, hideValues)}",
                                    fontSize = 13.sp,
                                    color = colors.alerta,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                )
                            }
                            if (onAllocateRemainingToGoals != null) {
                                OutlinedButton(
                                    onClick = onAllocateRemainingToGoals,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp),
                                    shape = androidx.compose.foundation.shape.CircleShape,
                                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary)
                                ) {
                                    Text(
                                        text = "Mandar p/ Metas",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        // restante < 0: "Passou R$ X" e, se onReduceGoals != null, botão "Reduzir metas"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Warning,
                                    contentDescription = null,
                                    tint = colors.despesa,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Passou ${formatCents(-remainingCents, hideValues)}",
                                    fontSize = 14.sp,
                                    color = colors.despesa,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                                )
                            }
                            if (onReduceGoals != null) {
                                Button(
                                    onClick = onReduceGoals,
                                    modifier = Modifier.heightIn(min = 48.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.despesa,
                                        contentColor = colors.onDespesa
                                    ),
                                    shape = androidx.compose.foundation.shape.CircleShape,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = "Reduzir metas",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// Previews para as 5 paletas × 4 estados (zerado, parcial, passou, sem disponível)

@Composable
private fun AvailableCardThemePreview(
    themeName: String,
    colors: FinanceColors
) {
    CompositionLocalProvider(LocalFinanceColors provides colors) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.bg)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = themeName,
                style = MaterialTheme.typography.titleMedium,
                color = colors.tx,
                fontWeight = FontWeight.Bold
            )

            // 1. Zerado (restante = 0, disponível > 0)
            AvailableCard(
                incomeCents = 3000_00L,
                fixedCents = 1000_00L,
                segments = listOf(
                    BudgetBarSegment(CategoryKey.META, "Metas", 400_00L),
                    BudgetBarSegment(CategoryKey.ALIMENTACAO, "Alimentação", 700_00L),
                    BudgetBarSegment(CategoryKey.TRANSPORTE, "Transporte", 300_00L),
                    BudgetBarSegment(CategoryKey.SAUDE, "Saúde", 200_00L),
                    BudgetBarSegment(CategoryKey.LAZER, "Lazer e Assinaturas", 200_00L),
                    BudgetBarSegment(CategoryKey.COMPRAS, "Compras e Pessoal", 100_00L),
                    BudgetBarSegment(CategoryKey.OUTROS, "Outros", 100_00L)
                ),
                onReduceGoals = {}
            )

            // 2. Parcial (restante > 0)
            AvailableCard(
                incomeCents = 3000_00L,
                fixedCents = 1000_00L,
                segments = listOf(
                    BudgetBarSegment(CategoryKey.META, "Metas", 400_00L),
                    BudgetBarSegment(CategoryKey.ALIMENTACAO, "Alimentação", 600_00L),
                    BudgetBarSegment(CategoryKey.TRANSPORTE, "Transporte", 200_00L),
                    BudgetBarSegment(CategoryKey.SAUDE, "Saúde", 100_00L)
                ),
                onReduceGoals = {}
            )

            // 3. Passou (restante < 0)
            AvailableCard(
                incomeCents = 3000_00L,
                fixedCents = 1000_00L,
                segments = listOf(
                    BudgetBarSegment(CategoryKey.META, "Metas", 600_00L),
                    BudgetBarSegment(CategoryKey.ALIMENTACAO, "Alimentação", 800_00L),
                    BudgetBarSegment(CategoryKey.TRANSPORTE, "Transporte", 300_00L),
                    BudgetBarSegment(CategoryKey.SAUDE, "Saúde", 200_00L),
                    BudgetBarSegment(CategoryKey.LAZER, "Lazer e Assinaturas", 200_00L),
                    BudgetBarSegment(CategoryKey.COMPRAS, "Compras e Pessoal", 100_00L),
                    BudgetBarSegment(CategoryKey.OUTROS, "Outros", 100_00L)
                ),
                onReduceGoals = {}
            )

            // 4. Sem disponível (disponível <= 0)
            AvailableCard(
                incomeCents = 2500_00L,
                fixedCents = 3000_00L,
                segments = emptyList(),
                onReduceGoals = {}
            )
        }
    }
}

@Preview(showBackground = true, name = "Escuro")
@Composable
fun AvailableCardPreviewEscuro() {
    AvailableCardThemePreview("Tema Escuro", DarkFinanceColors)
}

@Preview(showBackground = true, name = "Claro")
@Composable
fun AvailableCardPreviewClaro() {
    AvailableCardThemePreview("Tema Claro", LightFinanceColors)
}

@Preview(showBackground = true, name = "Fishmans")
@Composable
fun AvailableCardPreviewFishmans() {
    AvailableCardThemePreview("Tema Fishmans", FishmansFinanceColors)
}

@Preview(showBackground = true, name = "Lark's Tongues")
@Composable
fun AvailableCardPreviewLarksTongues() {
    AvailableCardThemePreview("Tema Lark's Tongues in Aspic", LarksTonguesFinanceColors)
}

@Preview(showBackground = true, name = "Beatrice")
@Composable
fun AvailableCardPreviewBeatrice() {
    AvailableCardThemePreview("Tema Beatrice", BeatriceFinanceColors)
}