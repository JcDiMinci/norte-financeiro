package com.financasquinzenal.app.ui.screens.relatorios

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.AnnualSummaryReport
import com.financasquinzenal.app.domain.rules.MonthComparisonReport
import com.financasquinzenal.app.domain.rules.MonthlyEvolutionPoint
import com.financasquinzenal.app.domain.rules.ReportCategoryRow
import com.financasquinzenal.app.domain.rules.ReportCategoryStatus
import com.financasquinzenal.app.domain.rules.calcularCategoriasRelatorio
import com.financasquinzenal.app.domain.rules.calcularComparativoMesAnterior
import com.financasquinzenal.app.domain.rules.calcularEvolucao6Meses
import com.financasquinzenal.app.domain.rules.calcularResumoAnual
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.domain.rules.effectiveCreditCardsOf
import com.financasquinzenal.app.domain.rules.formatMesAbrevPtBr
import com.financasquinzenal.app.domain.rules.isCreditPaymentMethod
import com.financasquinzenal.app.domain.rules.percentsLargestRemainder
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import com.financasquinzenal.app.domain.rules.signedCategoryExpenseCents
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.CategoryIconBadge
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.DistributionRow
import com.financasquinzenal.app.ui.components.EditorialPillBadge
import com.financasquinzenal.app.ui.components.EditorialProgressBar
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.home.calculateRealizedBalance
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth

@Composable
fun RelatoriosScreen(
    mesAtual: YearMonth,
    state: FinanceUiState,
    transactionsByMonth: Map<YearMonth, List<TransactionItem>> = emptyMap(),
    onExportCsv: (() -> Unit)? = null,
    referenceDate: LocalDate = LocalDate.now(),
    onOpenCategoryEntries: ((String) -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    val ocultar = state.settings.ocultarSaldos
    val hojeYm = YearMonth.from(referenceDate)
    var selectedCategoryName by remember(mesAtual) { mutableStateOf<String?>(null) }
    val txsMes = remember(transactionsByMonth, state.transactions, mesAtual) {
        transactionsByMonth[mesAtual] ?: state.transactions.filter { it.effectiveYearMonth() == mesAtual }
    }
    val resumoMes = remember(
        mesAtual,
        hojeYm,
        txsMes,
        state.transactions,
        state.fixedBills,
        state.paidFixedKeys,
        state.fixedIncomes,
        state.receivedFixedIncomeKeys,
        state.customCategories,
        state.settings.salarioDia01,
        state.settings.salarioDia15,
        state.settings.mensalUnico,
        state.settings.tetoVariavel,
        state.settings.colchaoValor,
        state.settings.colchaoMeses,
        state.settings.budgetAllocation
    ) {
        calcularResumoMensal(mesAtual = mesAtual, state = state, txsPreFiltradas = txsMes, hojeYm = hojeYm)
    }

    val activeFixed = resumoMes.activeFixedBills
    val receitasTotal = resumoMes.recTotal
    val fixasTotal = resumoMes.fixTotal
    val variaveisTotal = resumoMes.varTotal
    val despesasTotal = fixasTotal + variaveisTotal
    val saldoLiquido = resumoMes.saldoPrevisto
    val saldoRealizado = remember(mesAtual, state, txsMes, referenceDate) {
        calculateRealizedBalance(mesAtual, state, txsMes, referenceDate)
    }

    val categoriasRelatorio = remember(
        mesAtual,
        referenceDate,
        txsMes,
        state.transactions,
        state.fixedBills,
        state.paidFixedKeys,
        state.fixedIncomes,
        state.receivedFixedIncomeKeys,
        state.customCategories,
        state.settings.salarioDia01,
        state.settings.salarioDia15,
        state.settings.mensalUnico,
        state.settings.budgetAllocation
    ) {
        calcularCategoriasRelatorio(mesAtual = mesAtual, state = state, txsDoMes = txsMes, hoje = referenceDate)
    }

    val effectiveCards = remember(
        state.creditCards,
        state.settings.diaFechamentoCartao,
        state.settings.diaVencimentoCartao
    ) {
        effectiveCreditCardsOf(state)
    }

    val porFormaPgto = remember(activeFixed, txsMes) {
        val map = linkedMapOf<String, Long>()
        activeFixed.forEach { f ->
            map[f.formaPagamento] = (map[f.formaPagamento] ?: 0L) + MoneyUtil.toCents(f.valor).coerceAtLeast(0L)
        }
        txsMes.filter { it.tipo == TransactionType.EXPENSE }.forEach { d ->
            val delta = signedCategoryExpenseCents(d)
            if (delta != 0L) {
                map[d.formaPagamento] = (map[d.formaPagamento] ?: 0L) + delta
            }
        }
        map.entries
            .mapNotNull { (k, v) -> if (v > 0L) k to MoneyUtil.fromCents(v) else null }
            .sortedByDescending { it.second }
            .associate { it.first to it.second }
            .entries
            .toList()
    }

    val creditBreakdownByCard = remember(effectiveCards, activeFixed, txsMes, state) {
        if (effectiveCards.size <= 1) emptyList()
        else {
            val map = linkedMapOf<String, Long>()
            activeFixed.filter { isCreditPaymentMethod(it.formaPagamento) }.forEach { f ->
                val cardName = if (f.cardId.isBlank()) "Sem cartão" else resolveCreditCardFor(f.cardId, state).nome
                map[cardName] = (map[cardName] ?: 0L) + MoneyUtil.toCents(f.valor).coerceAtLeast(0L)
            }
            txsMes.filter { it.tipo == TransactionType.EXPENSE && it.isCredit() }.forEach { d ->
                val delta = signedCategoryExpenseCents(d)
                if (delta != 0L) {
                    val cardName = if (d.cardId.isBlank()) "Sem cartão" else resolveCreditCardFor(d.cardId, state).nome
                    map[cardName] = (map[cardName] ?: 0L) + delta
                }
            }
            map.entries
                .mapNotNull { (k, v) -> if (v > 0L) k to MoneyUtil.fromCents(v) else null }
                .sortedByDescending { it.second }
                .associate { it.first to it.second }
                .entries
                .toList()
        }
    }

    val historico6Meses = remember(
        transactionsByMonth,
        mesAtual,
        hojeYm,
        state.transactions,
        state.fixedBills,
        state.paidFixedKeys,
        state.fixedIncomes,
        state.receivedFixedIncomeKeys,
        state.customCategories,
        state.settings.salarioDia01,
        state.settings.salarioDia15,
        state.settings.mensalUnico,
        state.settings.tetoVariavel,
        state.settings.colchaoValor,
        state.settings.colchaoMeses,
        state.settings.budgetAllocation
    ) {
        calcularEvolucao6Meses(
            mesAtual = mesAtual,
            state = state,
            transactionsByMonth = transactionsByMonth,
            hojeYm = hojeYm
        )
    }

    val comparativoMesAnterior = remember(
        transactionsByMonth,
        mesAtual,
        referenceDate,
        state.transactions,
        state.fixedBills,
        state.paidFixedKeys,
        state.fixedIncomes,
        state.receivedFixedIncomeKeys,
        state.customCategories,
        state.settings.salarioDia01,
        state.settings.salarioDia15,
        state.settings.mensalUnico,
        state.settings.tetoVariavel,
        state.settings.colchaoValor,
        state.settings.colchaoMeses,
        state.settings.budgetAllocation
    ) {
        calcularComparativoMesAnterior(
            mesAtual = mesAtual,
            state = state,
            transactionsByMonth = transactionsByMonth,
            hoje = referenceDate
        )
    }

    val resumoAnual = remember(
        transactionsByMonth,
        mesAtual.year,
        referenceDate,
        state.transactions,
        state.fixedBills,
        state.paidFixedKeys,
        state.fixedIncomes,
        state.receivedFixedIncomeKeys,
        state.customCategories,
        state.goalLedger,
        state.settings.salarioDia01,
        state.settings.salarioDia15,
        state.settings.mensalUnico,
        state.settings.tetoVariavel,
        state.settings.colchaoValor,
        state.settings.colchaoMeses,
        state.settings.budgetAllocation
    ) {
        calcularResumoAnual(
            year = mesAtual.year,
            state = state,
            transactionsByMonth = transactionsByMonth,
            hoje = referenceDate
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            CleanCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Resumo de ${MoneyUtil.formatMesExtenso(mesAtual)}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (onExportCsv != null) {
                        Surface(
                            onClick = onExportCsv,
                            shape = CircleShape,
                            color = colors.cardSecondary,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Share,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "CSV",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primary
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                DistributionRow("Receitas previstas/realizadas", receitasTotal, ocultar)
                DistributionRow("Contas fixas", fixasTotal, ocultar)
                DistributionRow("Despesas variáveis / crédito", variaveisTotal, ocultar)
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.cardBorder)
                DistributionRow(
                    label = "Saldo líquido do mês",
                    valor = saldoLiquido,
                    ocultar = ocultar,
                    highlight = true
                )
                DistributionRow("Em conta (realizado)", saldoRealizado, ocultar)
                if (receitasTotal > MoneyUtil.ZERO) {
                    Spacer(Modifier.height(6.dp))
                    if (saldoLiquido >= MoneyUtil.ZERO) {
                        val recCents = MoneyUtil.toCents(receitasTotal)
                        val saldoCents = MoneyUtil.toCents(saldoLiquido).coerceAtLeast(0L)
                        val savingPct = BigInteger.valueOf(saldoCents)
                            .multiply(BigInteger.valueOf(100L))
                            .add(BigInteger.valueOf(recCents / 2L))
                            .divide(BigInteger.valueOf(recCents))
                            .toInt()
                            .coerceIn(0, 100)
                        EditorialPillBadge(
                            text = if (ocultar) "Taxa de economia: ••%" else "Taxa de economia: $savingPct% da renda",
                            containerColor = colors.income.copy(alpha = 0.14f),
                            contentColor = colors.income
                        )
                    } else {
                        EditorialPillBadge(
                            text = "Gastos acima da renda neste mês",
                            containerColor = colors.expense.copy(alpha = 0.14f),
                            contentColor = colors.expense
                        )
                    }
                }
            }
        }

        item {
            MonthComparisonCard(
                report = comparativoMesAnterior,
                ocultar = ocultar
            )
        }

        item {
            CleanCard {
                Text(
                    text = "Gastos por categoria",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
                Spacer(Modifier.height(10.dp))
                if (categoriasRelatorio.isEmpty() || despesasTotal <= MoneyUtil.ZERO) {
                    Text(
                        text = "Sem despesas registradas para gerar gráfico neste mês.",
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                } else {
                    DonutCategoryChart(
                        rows = categoriasRelatorio,
                        total = despesasTotal,
                        ocultar = ocultar,
                        selectedCategory = selectedCategoryName
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Toque em uma categoria abaixo para destacar no gráfico e ver os lançamentos.",
                        fontSize = 11.sp,
                        color = colors.textSecondary
                    )
                    Spacer(Modifier.height(8.dp))

                    categoriasRelatorio.forEach { row ->
                        val isCatSelected = selectedCategoryName == row.category
                        val dotColor = colors.categoryChartColor(row.categoryKey)
                        val tetoVariavel = row.variablePlannedAmount
                        val usoPct = row.variableUsagePercent ?: 0
                        val hasMixedSpend = row.fixedAmount > MoneyUtil.ZERO && row.variableSpentAmount > MoneyUtil.ZERO

                        val statusBadge = when (row.status) {
                            ReportCategoryStatus.FIXED_PLANNED -> Pair("Fixo previsto", colors.info)
                            ReportCategoryStatus.OVER -> Pair("Estourado ($usoPct%)", colors.expense)
                            ReportCategoryStatus.NEAR_LIMIT -> Pair("Alerta ($usoPct%)", colors.alert)
                            ReportCategoryStatus.UNBUDGETED -> Pair("Sem teto", colors.alert)
                            ReportCategoryStatus.OK -> null
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCatSelected) colors.cardSecondary else colors.card)
                                .clickable {
                                    selectedCategoryName = if (isCatSelected) null else row.category
                                }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CategoryIconBadge(
                                    key = row.categoryKey,
                                    size = 28.dp,
                                    iconSize = 15.dp
                                )
                                Text(
                                    text = row.category,
                                    fontSize = 14.sp,
                                    color = colors.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                TnumText(
                                    text = if (ocultar) "••%" else "${row.sharePercent}%",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    softWrap = false
                                )
                                TnumText(
                                    text = MoneyUtil.formatBrl(row.totalAmount, ocultar),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    softWrap = false
                                )
                            }

                            if (statusBadge != null && !ocultar) {
                                Spacer(Modifier.height(4.dp))
                                EditorialPillBadge(
                                    text = statusBadge.first,
                                    containerColor = statusBadge.second.copy(alpha = 0.14f),
                                    contentColor = statusBadge.second,
                                    modifier = Modifier.padding(start = 36.dp)
                                )
                            }

                            if (hasMixedSpend && !ocultar) {
                                Spacer(Modifier.height(2.dp))
                                TnumText(
                                    text = "Fixas: ${MoneyUtil.formatBrl(row.fixedAmount)} · Variáveis: ${MoneyUtil.formatBrl(row.variableSpentAmount)}",
                                    fontSize = 11.sp,
                                    color = colors.textSecondary,
                                    maxLines = 2,
                                    modifier = Modifier.padding(start = 36.dp)
                                )
                            }

                            if (tetoVariavel > MoneyUtil.ZERO && !ocultar) {
                                Spacer(Modifier.height(5.dp))
                                val barFraction = (usoPct / 100f).coerceIn(0f, 1f)
                                val rowFillColor = when (row.status) {
                                    ReportCategoryStatus.FIXED_PLANNED -> colors.info
                                    ReportCategoryStatus.OVER -> colors.expense
                                    ReportCategoryStatus.NEAR_LIMIT -> colors.alert
                                    else -> dotColor
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 36.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    EditorialProgressBar(
                                        progress = barFraction,
                                        fillColor = rowFillColor,
                                        trackColor = colors.cardSecondary,
                                        height = 6.dp,
                                        modifier = Modifier
                                            .weight(1f)
                                            .semantics {
                                                contentDescription = "Categoria ${row.category}: variável ${MoneyUtil.formatBrl(row.variableSpentAmount, ocultar)} de ${MoneyUtil.formatBrl(tetoVariavel, ocultar)} ($usoPct%)"
                                            }
                                    )
                                    TnumText(
                                        text = "Teto var.: ${MoneyUtil.formatBrl(tetoVariavel, ocultar)}",
                                        fontSize = 11.sp,
                                        color = colors.textSecondary,
                                        softWrap = false
                                    )
                                }
                            }

                            if (isCatSelected && onOpenCategoryEntries != null) {
                                Spacer(Modifier.height(6.dp))
                                Box(
                                    modifier = Modifier
                                        .padding(start = 36.dp)
                                        .heightIn(min = 36.dp)
                                        .clip(CircleShape)
                                        .background(colors.primary.copy(alpha = 0.12f))
                                        .clickable { onOpenCategoryEntries(row.category) }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Ver lançamentos →",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            val hasAnyHistory = remember(historico6Meses) {
                historico6Meses.any { it.receitas > MoneyUtil.ZERO || it.despesas > MoneyUtil.ZERO }
            }
            CleanCard {
                Text(
                    text = "Evolução de 6 meses",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
                if (!hasAnyHistory) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Sem movimentações nos últimos 6 meses para exibir evolução.",
                        fontSize = 13.sp,
                        color = colors.textSecondary
                    )
                } else {
                    Spacer(Modifier.height(4.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(colors.income))
                            Text("Receitas", fontSize = 12.sp, color = colors.textSecondary)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(colors.expense))
                            Text("Despesas", fontSize = 12.sp, color = colors.textSecondary)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SixMonthsBarChart(points = historico6Meses, ocultar = ocultar)
                }
            }
        }

        item {
            AnnualSummaryCard(
                report = resumoAnual,
                ocultar = ocultar
            )
        }

        if (porFormaPgto.isNotEmpty() && despesasTotal > MoneyUtil.ZERO) {
            item {
                val paymentPercents = remember(porFormaPgto) {
                    percentsLargestRemainder(porFormaPgto.map { MoneyUtil.toCents(it.value) })
                }
                CleanCard {
                    Text(
                        text = "Por forma de pagamento",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    Spacer(Modifier.height(10.dp))
                    porFormaPgto.forEachIndexed { idx, (forma, valor) ->
                        val pct = paymentPercents.getOrElse(idx) { 0 }
                        val ratio = (valor.toFloat() / despesasTotal.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = forma,
                                    fontSize = 14.sp,
                                    color = colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                                TnumText(
                                    text = if (ocultar) "••%" else "$pct%",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary,
                                    softWrap = false
                                )
                                TnumText(
                                    text = MoneyUtil.formatBrl(valor, ocultar),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary,
                                    softWrap = false
                                )
                            }
                            EditorialProgressBar(
                                progress = ratio,
                                fillColor = colors.primary,
                                trackColor = colors.cardSecondary,
                                height = 5.dp
                            )
                            if (isCreditPaymentMethod(forma) && creditBreakdownByCard.isNotEmpty()) {
                                val breakdownText = creditBreakdownByCard.joinToString(" · ") { (cardName, cardTotal) ->
                                    "$cardName: ${MoneyUtil.formatBrl(cardTotal, ocultar)}"
                                }
                                Text(
                                    text = "↳ $breakdownText",
                                    fontSize = 11.sp,
                                    color = colors.textSecondary,
                                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DonutCategoryChart(
    rows: List<ReportCategoryRow>,
    total: BigDecimal,
    ocultar: Boolean,
    selectedCategory: String? = null
) {
    val colors = FinanceTheme.colors
    val totalFloat = total.toFloat().coerceAtLeast(1f)
    val selectedRow = remember(rows, selectedCategory) {
        selectedCategory?.let { name -> rows.firstOrNull { it.category == name } }
    }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(rows, total) { started = true }
    val animFactor by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
        label = "donut_sweep"
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(204.dp),
        contentAlignment = Alignment.Center
    ) {
        val donutDesc = if (ocultar) {
            "Gráfico de rosca por categoria com ${rows.size} categorias; valores ocultos"
        } else {
            val topResumo = rows.take(3).joinToString(", ") { row ->
                "${row.category} ${row.sharePercent}%"
            }
            "Gráfico de rosca por categoria. Total ${MoneyUtil.formatBrl(total)}: $topResumo"
        }
        val activeRows = remember(rows, totalFloat) {
            rows.filter { (it.totalAmount.toFloat() / totalFloat) * 360f > 0.6f }
        }
        val gapDeg = if (activeRows.size > 1) 2.2f else 0f

        Canvas(
            modifier = Modifier
                .size(188.dp)
                .semantics { contentDescription = donutDesc }
        ) {
            val strokeWidth = 22.dp.toPx()
            val inset = strokeWidth / 2f
            val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
            var startAngle = -90f

            drawArc(
                color = colors.cardSecondary,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
            )

            activeRows.forEach { row ->
                val rawSweep = (row.totalAmount.toFloat() / totalFloat) * 360f * animFactor
                val visibleSweep = (rawSweep - gapDeg).coerceAtLeast(0.8f)
                val baseColor = colors.categoryChartColor(row.categoryKey)
                val segColor = if (selectedRow != null && selectedRow.category != row.category) {
                    baseColor.copy(alpha = 0.28f)
                } else {
                    baseColor
                }
                drawArc(
                    color = segColor,
                    startAngle = startAngle + (gapDeg / 2f),
                    sweepAngle = visibleSweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                )
                startAngle += rawSweep
            }
        }

        Column(
            modifier = Modifier
                .widthIn(max = 124.dp)
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = selectedRow?.category ?: "Total gasto",
                fontSize = 11.sp,
                color = colors.textSecondary,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            TnumText(
                text = MoneyUtil.formatBrl(selectedRow?.totalAmount ?: total, ocultar),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary,
                autoResizeMinFontSize = 10.sp
            )
            if (selectedRow != null) {
                TnumText(
                    text = if (ocultar) "••%" else "${selectedRow.sharePercent}%",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.categoryChartColor(selectedRow.categoryKey),
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun SixMonthsBarChart(
    points: List<MonthlyEvolutionPoint>,
    ocultar: Boolean
) {
    val colors = FinanceTheme.colors
    val maxVal = points.maxOfOrNull { maxOf(it.receitas.toFloat(), it.despesas.toFloat()) }
        ?.coerceAtLeast(1f) ?: 1f
    var selectedIndex by remember(points) { mutableIntStateOf(points.lastIndex.coerceAtLeast(0)) }
    val safeSelectedIdx = selectedIndex.coerceIn(0, (points.size - 1).coerceAtLeast(0))
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(points) { started = true }
    val animFactor by animateFloatAsState(
        targetValue = if (started) 1f else 0f,
        animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing),
        label = "bars_grow"
    )

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val sixMonthsDesc = "Gráfico de evolução de 6 meses comparando receitas e despesas de ${points.size} meses"
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .semantics { contentDescription = sixMonthsDesc }
        ) {
            if (points.isEmpty()) return@Canvas
            val groupWidth = size.width / points.size
            val barWidth = (groupWidth * 0.26f).coerceAtLeast(8.dp.toPx())
            val gap = (barWidth * 0.36f).coerceAtLeast(3.dp.toPx())
            val bottomY = size.height - 6.dp.toPx()
            val usableH = (bottomY - 10.dp.toPx()).coerceAtLeast(10f)
            val gridColor = colors.cardBorder.copy(alpha = 0.55f)

            listOf(0f, 0.33f, 0.66f, 1f).forEach { frac ->
                val y = bottomY - usableH * frac
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx()
                )
            }

            points.forEachIndexed { idx, pt ->
                val isSelected = idx == safeSelectedIdx
                val barAlpha = if (isSelected) 1f else 0.55f
                val centerX = groupWidth * idx + groupWidth / 2f
                val recH = (pt.receitas.toFloat() / maxVal) * usableH * animFactor
                val despH = (pt.despesas.toFloat() / maxVal) * usableH * animFactor
                val corner = CornerRadius(barWidth / 2f, barWidth / 2f)

                if (recH > 0f) {
                    drawRoundRect(
                        color = colors.income.copy(alpha = barAlpha),
                        topLeft = Offset(centerX - barWidth - gap / 2f, bottomY - recH),
                        size = Size(barWidth, recH.coerceAtLeast(4.dp.toPx())),
                        cornerRadius = corner
                    )
                }
                if (despH > 0f) {
                    drawRoundRect(
                        color = colors.expense.copy(alpha = barAlpha),
                        topLeft = Offset(centerX + gap / 2f, bottomY - despH),
                        size = Size(barWidth, despH.coerceAtLeast(4.dp.toPx())),
                        cornerRadius = corner
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            points.forEachIndexed { idx, pt ->
                val labelMes = formatMesAbrevPtBr(pt.ym)
                val isSelectedCol = idx == safeSelectedIdx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { selectedIndex = idx },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = if (isSelectedCol) {
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.primaryContainer)
                                .padding(horizontal = 6.dp, vertical = 3.dp)
                        } else {
                            Modifier.padding(vertical = 3.dp)
                        }
                    ) {
                        Text(
                            text = labelMes,
                            fontSize = 11.sp,
                            fontWeight = if (isSelectedCol) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelectedCol) colors.onPrimaryContainer else colors.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        if (points.isNotEmpty()) {
            val pt = points[safeSelectedIdx]
            val saldoPt = pt.receitas - pt.despesas
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = colors.cardSecondary,
                border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.7f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${formatMesAbrevPtBr(pt.ym)}/${pt.ym.year}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Receitas", fontSize = 10.5.sp, color = colors.textSecondary)
                            TnumText(
                                text = MoneyUtil.formatBrl(pt.receitas, ocultar),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.income,
                                autoResizeMinFontSize = 10.sp
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Despesas", fontSize = 10.5.sp, color = colors.textSecondary)
                            TnumText(
                                text = MoneyUtil.formatBrl(pt.despesas, ocultar),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.expense,
                                autoResizeMinFontSize = 10.sp
                            )
                        }
                        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                            Text("Saldo", fontSize = 10.5.sp, color = colors.textSecondary)
                            TnumText(
                                text = MoneyUtil.formatBrl(saldoPt, ocultar),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (saldoPt >= MoneyUtil.ZERO) colors.income else colors.expense,
                                autoResizeMinFontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthComparisonCard(
    report: MonthComparisonReport,
    ocultar: Boolean
) {
    val colors = FinanceTheme.colors
    val prevShort = "${formatMesAbrevPtBr(report.previousMonth)}/${report.previousMonth.year.toString().takeLast(2)}"

    CleanCard {
        Text(
            text = "Comparativo com $prevShort",
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.textPrimary
        )
        Spacer(Modifier.height(8.dp))

        if (!report.hasPreviousData) {
            Text(
                text = "Sem dados em ${MoneyUtil.formatMesExtenso(report.previousMonth)} para comparar.",
                fontSize = 13.sp,
                color = colors.textSecondary
            )
            return@CleanCard
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ComparisonDeltaMiniCard(
                label = "Entradas",
                delta = report.incomeDelta,
                deltaPercent = report.incomeDeltaPercent,
                isGood = report.incomeDelta >= MoneyUtil.ZERO,
                ocultar = ocultar,
                modifier = Modifier.weight(1f)
            )
            ComparisonDeltaMiniCard(
                label = "Despesas",
                delta = report.expensesDelta,
                deltaPercent = report.expensesDeltaPercent,
                isGood = report.expensesDelta <= MoneyUtil.ZERO,
                ocultar = ocultar,
                modifier = Modifier.weight(1f)
            )
        }

        if (report.categoryDeltas.isNotEmpty()) {
            var showAllDeltas by remember(report.currentMonth) { mutableStateOf(false) }
            val visibleDeltas = if (showAllDeltas) report.categoryDeltas else report.categoryDeltas.take(4)
            HorizontalDivider(Modifier.padding(vertical = 10.dp), color = colors.cardBorder)
            Text(
                text = "Maiores variações por categoria",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textSecondary
            )
            Spacer(Modifier.height(6.dp))
            visibleDeltas.forEachIndexed { idx, row ->
                if (idx > 0) {
                    Spacer(Modifier.height(6.dp))
                }
                val isIncrease = row.deltaAmount > MoneyUtil.ZERO
                val deltaColor = if (isIncrease) colors.expense else colors.income
                val deltaText = formatSignedBrl(row.deltaAmount, ocultar)
                val pctBadgeText = when {
                    ocultar -> "••%"
                    row.deltaPercent == null -> "Novo"
                    row.deltaPercent > 0 -> "+${row.deltaPercent}%"
                    else -> "${row.deltaPercent}%"
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CategoryIconBadge(
                        key = row.categoryKey,
                        size = 26.dp,
                        iconSize = 14.dp
                    )
                    Text(
                        text = row.category,
                        fontSize = 13.sp,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TnumText(
                        text = deltaText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = deltaColor,
                        softWrap = false
                    )
                    EditorialPillBadge(
                        text = pctBadgeText,
                        containerColor = deltaColor.copy(alpha = 0.14f),
                        contentColor = deltaColor
                    )
                }
            }
            if (report.categoryDeltas.size > 4) {
                TextButton(
                    onClick = { showAllDeltas = !showAllDeltas },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Text(
                        text = if (showAllDeltas) "Mostrar menos" else "Ver todas (${report.categoryDeltas.size})",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun ComparisonDeltaMiniCard(
    label: String,
    delta: BigDecimal,
    deltaPercent: Int?,
    isGood: Boolean,
    ocultar: Boolean,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val tint = if (delta.compareTo(MoneyUtil.ZERO) == 0) colors.textSecondary else if (isGood) colors.income else colors.expense
    val badgeText = when {
        ocultar -> "••%"
        delta.compareTo(MoneyUtil.ZERO) == 0 -> "0%"
        deltaPercent == null -> "Novo"
        deltaPercent > 0 -> "+$deltaPercent%"
        else -> "$deltaPercent%"
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = colors.cardSecondary,
        border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = colors.textSecondary,
                    maxLines = 1,
                    softWrap = false
                )
                EditorialPillBadge(
                    text = badgeText,
                    containerColor = tint.copy(alpha = 0.14f),
                    contentColor = tint
                )
            }
            TnumText(
                text = if (delta.compareTo(MoneyUtil.ZERO) == 0 && !ocultar) "Sem alteração" else formatSignedBrl(delta, ocultar),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = tint,
                autoResizeMinFontSize = 10.sp
            )
        }
    }
}

@Composable
private fun AnnualSummaryCard(
    report: AnnualSummaryReport,
    ocultar: Boolean
) {
    val colors = FinanceTheme.colors
    val badgeText = when (report.activeMonthsCount) {
        0 -> "Sem dados"
        1 -> "1 mês"
        else -> "${report.activeMonthsCount} meses"
    }

    CleanCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Resumo anual (${report.year})",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            EditorialPillBadge(
                text = badgeText,
                containerColor = colors.cardSecondary,
                contentColor = colors.textSecondary
            )
        }
        Spacer(Modifier.height(10.dp))

        if (report.activeMonthsCount == 0 && report.totalGoalSaved.compareTo(MoneyUtil.ZERO) == 0) {
            Text(
                text = "Sem movimentações registradas em ${report.year}.",
                fontSize = 13.sp,
                color = colors.textSecondary
            )
        } else {
            DistributionRow("Total de entradas", report.totalIncome, ocultar)
            DistributionRow("Total de saídas", report.totalExpenses, ocultar)
            if (report.totalExpenses > MoneyUtil.ZERO) {
                Text(
                    text = "Fixas: ${MoneyUtil.formatBrl(report.totalFixedExpenses, ocultar)} · Variáveis: ${MoneyUtil.formatBrl(report.totalVariableExpenses, ocultar)}",
                    fontSize = 11.5.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
            }
            DistributionRow("Média mensal de gastos", report.averageMonthlyExpense, ocultar)
            if (report.totalGoalSaved.compareTo(MoneyUtil.ZERO) != 0) {
                DistributionRow(
                    label = if (report.totalGoalSaved > MoneyUtil.ZERO) {
                        "Guardado em metas no ano"
                    } else {
                        "Saldo líquido em metas no ano"
                    },
                    valor = report.totalGoalSaved,
                    ocultar = ocultar
                )
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = colors.cardBorder)
            DistributionRow(
                label = "Saldo acumulado no ano",
                valor = report.netBalance,
                ocultar = ocultar,
                highlight = true
            )
        }
    }
}

private fun formatSignedBrl(amount: BigDecimal, ocultar: Boolean): String {
    if (ocultar) return MoneyUtil.formatBrl(amount, ocultar = true)
    return when {
        amount > MoneyUtil.ZERO -> "+${MoneyUtil.formatBrl(amount)}"
        amount < MoneyUtil.ZERO -> "−${MoneyUtil.formatBrl(amount.abs())}"
        else -> MoneyUtil.formatBrl(MoneyUtil.ZERO)
    }
}
