package com.financasquinzenal.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.rules.percentsLargestRemainder
import com.financasquinzenal.app.ui.theme.*
import kotlin.math.max

data class BudgetBarSegment(val key: CategoryKey, val label: String, val cents: Long)

private data class LegendItem(val key: CategoryKey?, val label: String, val percentage: Int)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StackedBudgetBar(
    segments: List<BudgetBarSegment>,   // já na ordem: Metas, depois as categorias em displayOrder (sem as FIXED)
    remainingCents: Long,               // negativo conta como 0 no desenho
    modifier: Modifier = Modifier,
    showLegend: Boolean = true,
    hideValues: Boolean = false
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val activeSegments = segments.filter { it.cents > 0L }
    val isOverBudget = remainingCents < 0L
    val remainingCentsSafe = max(remainingCents, 0L)
    val hasRemaining = remainingCentsSafe > 0L
    val totalCents = activeSegments.sumOf { it.cents } + remainingCentsSafe

    // Cálculo das porcentagens exatas somando 100 via percentsLargestRemainder
    val amountsForPercent = segments.map { it.cents } + remainingCentsSafe
    val percents = percentsLargestRemainder(amountsForPercent)

    // Construção dos itens da legenda (filtra Restante 0% com a mesma regra das categorias)
    val legendItems = mutableListOf<LegendItem>()
    segments.forEachIndexed { index, seg ->
        val pct = percents[index]
        if (pct > 0) {
            legendItems.add(LegendItem(key = seg.key, label = seg.label, percentage = pct))
        }
    }
    val restPct = percents.last()
    if (hasRemaining && restPct > 0) {
        legendItems.add(
            LegendItem(
                key = null,
                label = "Restante",
                percentage = restPct
            )
        )
    }

    // Texto de acessibilidade único para a barra inteira
    val accessibleParts = mutableListOf<String>()
    segments.forEachIndexed { index, seg ->
        val pct = percents[index]
        if (pct > 0) {
            accessibleParts.add("${seg.label} $pct%")
        }
    }
    if ((hasRemaining && restPct > 0) || accessibleParts.isEmpty()) {
        accessibleParts.add("Restante $restPct%")
    }
    val statusSuffix = if (!hideValues && isOverBudget) " (orçamento excedido)" else ""
    val accessibilityText = if (hideValues) {
        "Distribuição do disponível oculta no modo privacidade"
    } else {
        "Distribuição do disponível$statusSuffix: " + accessibleParts.joinToString(", ")
    }

    val remainingColor = colors.ctl.copy(alpha = 0.58f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = false) {
                contentDescription = accessibilityText
            },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Barra empilhada desenhada em Canvas garantindo largura mínima real (2dp) e borda de estouro
        if (totalCents <= 0L) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(remainingColor)
            )
        } else {
            val drawEntries = buildList {
                activeSegments.forEach { seg ->
                    add(seg.cents to colors.categoryChartColor(seg.key))
                }
                if (hasRemaining) {
                    add(remainingCentsSafe to remainingColor)
                }
            }
            val barShape = CircleShape
            val borderMod = if (!hideValues && isOverBudget) {
                Modifier.border(1.5.dp, colors.despesa, barShape)
            } else {
                Modifier
            }
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(barShape)
                    .then(borderMod)
            ) {
                val n = drawEntries.size
                if (n == 0 || size.width <= 0f) return@Canvas
                val gapPx = 2.dp.toPx()
                val totalGapPx = gapPx * (n - 1).coerceAtLeast(0)
                val usableWidth = (size.width - totalGapPx).coerceAtLeast(0f)
                val minSegPx = minOf(2.dp.toPx(), usableWidth / n)
                val extraWidth = (usableWidth - minSegPx * n).coerceAtLeast(0f)
                val totalSum = drawEntries.sumOf { it.first }.toFloat().coerceAtLeast(1f)

                var x = 0f
                drawEntries.forEachIndexed { idx, (cents, segColor) ->
                    val w = if (idx == n - 1) {
                        (size.width - x).coerceAtLeast(0f)
                    } else {
                        minSegPx + extraWidth * (cents.toFloat() / totalSum)
                    }
                    drawRect(
                        color = segColor,
                        topLeft = Offset(x, 0f),
                        size = Size(w, size.height)
                    )
                    x += w + gapPx
                }
            }
        }

        // Legenda em FlowRow (com clearAndSetSemantics para evitar leitura duplicada)
        if (showLegend && legendItems.isNotEmpty()) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                legendItems.forEach { item ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val dotColor = if (item.key != null) {
                            colors.categoryChartColor(item.key)
                        } else {
                            remainingColor
                        }
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            text = if (hideValues) "${item.label} ••%" else "${item.label} ${item.percentage}%",
                            style = typography.labelMedium,
                            color = colors.tx2
                        )
                    }
                }
            }
        }
    }
}

// Previews nas 5 paletas com os 4 cenários

@Composable
private fun BudgetBarPreviewScenario(
    title: String,
    segments: List<BudgetBarSegment>,
    remainingCents: Long,
    colors: FinanceColors
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = title,
            fontSize = 11.sp,
            color = colors.tx2,
            fontWeight = FontWeight.SemiBold
        )
        StackedBudgetBar(
            segments = segments,
            remainingCents = remainingCents
        )
    }
}

@Composable
private fun ThemePreviewWrapper(
    themeName: String,
    colors: FinanceColors
) {
    CompositionLocalProvider(LocalFinanceColors provides colors) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            colors = CardDefaults.cardColors(containerColor = colors.card),
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.line)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = themeName,
                    fontSize = 14.sp,
                    color = colors.tx,
                    fontWeight = FontWeight.Bold
                )

                BudgetBarPreviewScenario(
                    title = "Tudo distribuído (100%)",
                    segments = listOf(
                        BudgetBarSegment(CategoryKey.META, "Metas", 300_00L),
                        BudgetBarSegment(CategoryKey.ALIMENTACAO, "Alimentação", 450_00L),
                        BudgetBarSegment(CategoryKey.TRANSPORTE, "Transporte", 150_00L),
                        BudgetBarSegment(CategoryKey.SAUDE, "Saúde", 90_00L),
                        BudgetBarSegment(CategoryKey.LAZER, "Lazer e Assinaturas", 180_00L),
                        BudgetBarSegment(CategoryKey.COMPRAS, "Compras e Pessoal", 200_00L),
                        BudgetBarSegment(CategoryKey.OUTROS, "Outros", 160_00L)
                    ),
                    remainingCents = 0L,
                    colors = colors
                )

                BudgetBarPreviewScenario(
                    title = "Com restante",
                    segments = listOf(
                        BudgetBarSegment(CategoryKey.META, "Metas", 300_00L),
                        BudgetBarSegment(CategoryKey.ALIMENTACAO, "Alimentação", 450_00L),
                        BudgetBarSegment(CategoryKey.TRANSPORTE, "Transporte", 150_00L),
                        BudgetBarSegment(CategoryKey.SAUDE, "Saúde", 90_00L),
                        BudgetBarSegment(CategoryKey.LAZER, "Lazer e Assinaturas", 180_00L)
                    ),
                    remainingCents = 360_00L,
                    colors = colors
                )

                BudgetBarPreviewScenario(
                    title = "Só metas",
                    segments = listOf(
                        BudgetBarSegment(CategoryKey.META, "Metas", 300_00L)
                    ),
                    remainingCents = 1230_00L,
                    colors = colors
                )

                BudgetBarPreviewScenario(
                    title = "Vazio (0%)",
                    segments = emptyList(),
                    remainingCents = 0L,
                    colors = colors
                )
            }
        }
    }
}

@Preview(showBackground = true, name = "Escuro")
@Composable
fun StackedBudgetBarPreviewEscuro() {
    ThemePreviewWrapper("Tema Escuro", DarkFinanceColors)
}

@Preview(showBackground = true, name = "Claro")
@Composable
fun StackedBudgetBarPreviewClaro() {
    ThemePreviewWrapper("Tema Claro", LightFinanceColors)
}

@Preview(showBackground = true, name = "Fishmans")
@Composable
fun StackedBudgetBarPreviewFishmans() {
    ThemePreviewWrapper("Tema Fishmans", FishmansFinanceColors)
}

@Preview(showBackground = true, name = "Lark's Tongues")
@Composable
fun StackedBudgetBarPreviewLarksTongues() {
    ThemePreviewWrapper("Tema Lark's Tongues in Aspic", LarksTonguesFinanceColors)
}

@Preview(showBackground = true, name = "Beatrice")
@Composable
fun StackedBudgetBarPreviewBeatrice() {
    ThemePreviewWrapper("Tema Beatrice", BeatriceFinanceColors)
}