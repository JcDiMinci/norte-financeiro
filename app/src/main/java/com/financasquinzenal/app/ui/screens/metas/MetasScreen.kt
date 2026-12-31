package com.financasquinzenal.app.ui.screens.metas

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.GoalLedgerItem
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.calcularProjecaoMeta
import com.financasquinzenal.app.domain.rules.calcularResumoMeta
import com.financasquinzenal.app.domain.rules.formatMesCurtoRollover
import com.financasquinzenal.app.domain.rules.splitGoalAporteByQuinzena
import com.financasquinzenal.app.domain.rules.validarResgateMeta
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.CardOverflowMenu
import com.financasquinzenal.app.ui.components.CategoryIconBadge
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.DistributionRow
import com.financasquinzenal.app.ui.components.EditorialPillBadge
import com.financasquinzenal.app.ui.components.EditorialProgressBar
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.format.formatShortDayMonth
import com.financasquinzenal.app.ui.screens.common.calculateMonthlySnapshot
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MetasScreen(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    onUpsertGoal: (GoalItem) -> Unit,
    onDeleteGoal: (String) -> Unit,
    onAddMovement: (String, BigDecimal, String) -> Unit,
    onDeleteMovement: (GoalLedgerItem) -> Unit,
    referenceDate: LocalDate = LocalDate.now(),
    onUpsertGoalWithInitial: ((GoalItem, BigDecimal) -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    val ocultar = state.settings.ocultarSaldos
    val hojeYm = YearMonth.from(referenceDate)
    val snapshot = remember(
        mesAtual,
        hojeYm,
        txsDoMes,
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
        calculateMonthlySnapshot(mesAtual, state, txsDoMes, hojeYm = hojeYm)
    }
    val dist = snapshot.dist
    val baseRenda = snapshot.baseRenda

    var editingGoal by remember { mutableStateOf<GoalItem?>(null) }
    var isNewGoal by remember { mutableStateOf(false) }
    var movementGoal by remember { mutableStateOf<GoalItem?>(null) }
    var isWithdrawMode by remember { mutableStateOf(false) }
    var goalPendingDelete by remember { mutableStateOf<GoalItem?>(null) }
    var movementPendingDelete by remember { mutableStateOf<GoalLedgerItem?>(null) }
    var showFullHistory by remember { mutableStateOf(false) }
    var selectedHistoryGoalId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(state.goals) {
        if (selectedHistoryGoalId != null && state.goals.none { it.id == selectedHistoryGoalId }) {
            selectedHistoryGoalId = null
        }
    }

    val goalById = remember(state.goals) {
        state.goals.associateBy { it.id }
    }
    val goalNameById = remember(state.goals) {
        state.goals.associate { it.id to it.nome }
    }

    val ledgerByGoalId = remember(state.goalLedger) {
        state.goalLedger.groupBy { it.goalId }
    }
    val resumosPorMeta = remember(state.goals, ledgerByGoalId) {
        state.goals.associate { g ->
            g.id to calcularResumoMeta(g, ledgerByGoalId[g.id].orEmpty())
        }
    }
    val reserveGoals = remember(state.goals) { state.goals.filterNot { it.isDivida } }
    val debtGoals = remember(state.goals) { state.goals.filter { it.isDivida } }
    val totalReservasMeta = remember(reserveGoals) {
        reserveGoals.fold(MoneyUtil.ZERO) { acc, g -> acc + g.metaValor.max(MoneyUtil.ZERO) }
    }
    val totalReservasGuardado = remember(reserveGoals, resumosPorMeta) {
        reserveGoals.fold(MoneyUtil.ZERO) { acc, g -> acc + (resumosPorMeta[g.id]?.saldoDisponivelResgate ?: MoneyUtil.ZERO) }
    }
    val totalDividasMeta = remember(debtGoals) {
        debtGoals.fold(MoneyUtil.ZERO) { acc, g -> acc + g.metaValor.max(MoneyUtil.ZERO) }
    }
    val totalDividasQuitado = remember(debtGoals, resumosPorMeta) {
        debtGoals.fold(MoneyUtil.ZERO) { acc, g -> acc + (resumosPorMeta[g.id]?.saldoDisponivelResgate ?: MoneyUtil.ZERO) }
    }
    val totalMetas = totalReservasMeta + totalDividasMeta
    val totalGuardado = totalReservasGuardado + totalDividasQuitado
    val totalAportadoGeral = remember(resumosPorMeta) {
        resumosPorMeta.values.fold(MoneyUtil.ZERO) { acc, r -> acc + r.totalAportado }
    }
    val totalRetiradoGeral = remember(resumosPorMeta) {
        resumosPorMeta.values.fold(MoneyUtil.ZERO) { acc, r -> acc + r.totalRetirado }
    }
    val aportadoNoMes = remember(state.goalLedger, mesAtual) {
        state.goalLedger
            .filter { mov ->
                !mov.isInitialBalance() &&
                    runCatching { YearMonth.from(LocalDate.parse(mov.dataIso.trim().take(10))) == mesAtual }
                        .getOrDefault(false)
            }
            .fold(MoneyUtil.ZERO) { acc, m -> acc + m.valor }
            .max(MoneyUtil.ZERO)
    }

    val metasAtivasCount = remember(state.goals, resumosPorMeta) {
        state.goals.count { g ->
            val resumo = resumosPorMeta[g.id]
            g.metaValor > MoneyUtil.ZERO && resumo != null && !resumo.isConcluida
        }.coerceAtLeast(1)
    }
    val aportePlanejadoPorMeta = remember(dist.aportePrincipal, metasAtivasCount) {
        if (dist.aportePrincipal > MoneyUtil.ZERO) {
            dist.aportePrincipal.divide(BigDecimal(metasAtivasCount), 2, RoundingMode.HALF_UP)
        } else {
            MoneyUtil.ZERO
        }
    }
    val projecoesPorMeta = remember(state.goals, state.goalLedger, aportePlanejadoPorMeta, referenceDate) {
        state.goals.associate { g ->
            g.id to calcularProjecaoMeta(
                goal = g,
                goalLedger = state.goalLedger,
                aporteMensalPlanejadoFallback = aportePlanejadoPorMeta,
                hoje = referenceDate
            )
        }
    }
    val ultimaPrevisaoYm = remember(projecoesPorMeta) {
        projecoesPorMeta.values
            .filter { !it.isConcluida }
            .mapNotNull { it.dataEstimadaYm }
            .maxOrNull()
    }
    val filteredLedger = remember(state.goalLedger, selectedHistoryGoalId) {
        val sel = selectedHistoryGoalId
        if (sel == null) state.goalLedger else state.goalLedger.filter { it.goalId == sel }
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
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CategoryIconBadge(
                            key = CategoryKey.META,
                            size = 38.dp,
                            iconSize = 20.dp
                        )
                        Text(
                            text = "Metas e acordos",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            isNewGoal = true
                            editingGoal = GoalItem(
                                id = UUID.randomUUID().toString(),
                                nome = "",
                                metaValor = MoneyUtil.ZERO,
                                isDivida = false
                            )
                        },
                        shape = CircleShape,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.cardSecondary,
                            contentColor = colors.primary
                        )
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Nova meta", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                when {
                    reserveGoals.isNotEmpty() && debtGoals.isNotEmpty() -> {
                        TnumText(
                            text = "Reservas: ${MoneyUtil.formatBrl(totalReservasGuardado, ocultar)} de ${MoneyUtil.formatBrl(totalReservasMeta, ocultar)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary,
                            maxLines = 2
                        )
                        Spacer(Modifier.height(2.dp))
                        TnumText(
                            text = "Acordos: ${MoneyUtil.formatBrl(totalDividasQuitado, ocultar)} de ${MoneyUtil.formatBrl(totalDividasMeta, ocultar)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary,
                            maxLines = 2
                        )
                    }
                    debtGoals.isNotEmpty() -> {
                        TnumText(
                            text = "Total quitado: ${MoneyUtil.formatBrl(totalDividasQuitado, ocultar)} de ${MoneyUtil.formatBrl(totalDividasMeta, ocultar)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary,
                            maxLines = 2
                        )
                    }
                    else -> {
                        TnumText(
                            text = "Saldo líquido: ${MoneyUtil.formatBrl(totalGuardado, ocultar)} de ${MoneyUtil.formatBrl(totalMetas, ocultar)}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary,
                            maxLines = 2
                        )
                    }
                }
                if (totalMetas > MoneyUtil.ZERO) {
                    val globalRatio = (totalGuardado.toFloat() / totalMetas.toFloat()).coerceIn(0f, 1f)
                    Spacer(Modifier.height(8.dp))
                    EditorialProgressBar(
                        progress = globalRatio,
                        fillColor = colors.primary,
                        trackColor = colors.cardSecondary,
                        height = 7.dp
                    )
                }
                if (totalRetiradoGeral > MoneyUtil.ZERO) {
                    Spacer(Modifier.height(6.dp))
                    TnumText(
                        text = "Aportado: ${MoneyUtil.formatBrl(totalAportadoGeral, ocultar)} · Retirado: ${MoneyUtil.formatBrl(totalRetiradoGeral, ocultar)}",
                        fontSize = 11.sp,
                        color = colors.textSecondary,
                        maxLines = 2
                    )
                }

                if (baseRenda > MoneyUtil.ZERO) {
                    val quinzenaGoalPlan = remember(mesAtual, state, txsDoMes, referenceDate) {
                        if (!state.settings.mensalUnico) {
                            calcularPlanoOrcamentoQuinzenal(
                                mesAtual = mesAtual,
                                state = state,
                                txsPreFiltradas = txsDoMes,
                                hoje = referenceDate
                            )
                        } else null
                    }
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = colors.cardBorder)
                    Spacer(Modifier.height(8.dp))
                    DistributionRow("Aporte sugerido no mês", dist.aportePrincipal, ocultar, highlight = true)
                    if (dist.aportePrincipal > MoneyUtil.ZERO) {
                        val metPlan = aportadoNoMes >= dist.aportePrincipal
                        TnumText(
                            text = "Aportado em ${formatMesCurtoRollover(mesAtual)}: ${MoneyUtil.formatBrl(aportadoNoMes, ocultar)} de ${MoneyUtil.formatBrl(dist.aportePrincipal, ocultar)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (metPlan) colors.income else colors.textSecondary
                        )
                        Spacer(Modifier.height(2.dp))
                    } else if (aportadoNoMes > MoneyUtil.ZERO) {
                        TnumText(
                            text = "Aportado em ${formatMesCurtoRollover(mesAtual)}: ${MoneyUtil.formatBrl(aportadoNoMes, ocultar)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.income
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    val sugestaoQuinzenalText = when {
                        dist.aportePrincipal <= MoneyUtil.ZERO ->
                            "Sem sobra disponível para aporte neste mês."
                        state.settings.mensalUnico ->
                            "Sugestão de aporte mensal: ${MoneyUtil.formatBrl(dist.sugestaoDia01, ocultar)} (recebimento único)."
                        quinzenaGoalPlan != null -> {
                            val (sugQ1, sugQ2) = splitGoalAporteByQuinzena(dist.aportePrincipal, quinzenaGoalPlan)
                            val d1Fmt = "%02d".format(state.settings.diaPagamentoQ1.coerceIn(1, 31))
                            val d2Fmt = "%02d".format(state.settings.diaPagamentoQ2.coerceIn(1, 31))
                            if (sugQ1 <= MoneyUtil.ZERO && sugQ2 > MoneyUtil.ZERO) {
                                "Sugestão quinzenal: concentrar ${MoneyUtil.formatBrl(sugQ2, ocultar)} na 2ª quinzena (dia $d2Fmt), preservando o caixa da 1ª quinzena."
                            } else if (sugQ2 <= MoneyUtil.ZERO && sugQ1 > MoneyUtil.ZERO) {
                                "Sugestão quinzenal: concentrar ${MoneyUtil.formatBrl(sugQ1, ocultar)} na 1ª quinzena (dia $d1Fmt)."
                            } else {
                                "Sugestão quinzenal pelo caixa real: ${MoneyUtil.formatBrl(sugQ1, ocultar)} (dia $d1Fmt) + ${MoneyUtil.formatBrl(sugQ2, ocultar)} (dia $d2Fmt)."
                            }
                        }
                        else ->
                            "Sugestão quinzenal: ${MoneyUtil.formatBrl(dist.sugestaoDia01, ocultar)} (Dia 01) + ${MoneyUtil.formatBrl(dist.sugestaoDia15, ocultar)} (Dia 15)."
                    }
                    Text(
                        text = sugestaoQuinzenalText,
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    if (ultimaPrevisaoYm != null && !ocultar) {
                        val ptBr = Locale.forLanguageTag("pt-BR")
                        val mesNome = ultimaPrevisaoYm.month.getDisplayName(java.time.format.TextStyle.SHORT, ptBr)
                            .replace(".", "")
                            .replaceFirstChar { it.uppercase() }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Previsão geral de conclusão: $mesNome/${ultimaPrevisaoYm.year}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.primary
                        )
                    }
                }
            }
        }

        if (state.goals.isEmpty()) {
            item {
                CleanCard {
                    Text(
                        text = "Nenhuma meta cadastrada ainda. Toque em + Nova meta para criar sua primeira reserva ou acordo.",
                        fontSize = 14.sp,
                        color = colors.textSecondary
                    )
                }
            }
        } else {
            items(state.goals, key = { it.id }) { goal ->
                val resumo = resumosPorMeta[goal.id] ?: calcularResumoMeta(goal, ledgerByGoalId[goal.id].orEmpty())
                val guardado = resumo.saldoDisponivelResgate
                val faltante = resumo.faltante
                val pct = resumo.percentualConcluido
                val ratio = if (goal.metaValor > MoneyUtil.ZERO) {
                    (pct / 100f).coerceIn(0f, 1f)
                } else 0f
                val baseBarColor = if (goal.isDivida) colors.primary else colors.info
                val barColor = if (resumo.isConcluida) colors.income else baseBarColor
                val badgeText = when {
                    ocultar -> "••%"
                    resumo.isConcluida && goal.isDivida -> "Quitado"
                    resumo.isConcluida -> "Concluída"
                    else -> "$pct%"
                }

                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CategoryIconBadge(
                                key = CategoryKey.META,
                                size = 34.dp,
                                iconSize = 18.dp,
                                tintOverride = barColor
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = goal.nome,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = if (goal.isDivida) "Acordo / Parcelamento" else "Meta / Reserva",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            EditorialPillBadge(
                                text = badgeText,
                                containerColor = barColor.copy(alpha = 0.14f),
                                contentColor = barColor
                            )
                            CardOverflowMenu(
                                contentDescription = "Opções da meta ${goal.nome}",
                                onEdit = {
                                    isNewGoal = false
                                    editingGoal = goal
                                },
                                onDelete = { goalPendingDelete = goal }
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    EditorialProgressBar(
                        progress = ratio,
                        fillColor = barColor,
                        trackColor = colors.cardSecondary,
                        height = 8.dp
                    )
                    Spacer(Modifier.height(12.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = if (goal.isDivida) "Total quitado" else "Saldo líquido",
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                            TnumText(
                                text = MoneyUtil.formatBrl(guardado, ocultar),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Faltam", fontSize = 12.sp, color = colors.textSecondary)
                            TnumText(
                                text = MoneyUtil.formatBrl(faltante, ocultar),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = barColor
                            )
                        }
                    }

                    if (resumo.totalRetirado > MoneyUtil.ZERO) {
                        Spacer(Modifier.height(6.dp))
                        TnumText(
                            text = "Aportado: ${MoneyUtil.formatBrl(resumo.totalAportado, ocultar)} · Retirado: ${MoneyUtil.formatBrl(resumo.totalRetirado, ocultar)}",
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }

                    val projecao = projecoesPorMeta[goal.id]
                    if (projecao != null) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = colors.cardSecondary,
                            border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.65f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (ocultar) "Previsão: •••" else projecao.formatResumo(referenceDate, goal.isDivida),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (projecao.isConcluida) colors.income else colors.textPrimary
                                )
                                if (!projecao.isConcluida && projecao.ritmoMensalEstimado > MoneyUtil.ZERO) {
                                    TnumText(
                                        text = "${MoneyUtil.formatBrl(projecao.ritmoMensalEstimado, ocultar)}/mês",
                                        fontSize = 11.sp,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                movementGoal = goal
                                isWithdrawMode = false
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (goal.isDivida) "Pagar parcela" else "Aportar",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (!goal.isDivida) {
                            OutlinedButton(
                                onClick = {
                                    movementGoal = goal
                                    isWithdrawMode = true
                                },
                                enabled = resumo.saldoDisponivelResgate > MoneyUtil.ZERO,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                border = BorderStroke(1.dp, colors.cardBorder),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Resgatar",
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    color = if (resumo.saldoDisponivelResgate > MoneyUtil.ZERO) {
                                        colors.textPrimary
                                    } else {
                                        colors.textSecondary
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        if (state.goalLedger.isNotEmpty()) {
            val visibleLedger = if (showFullHistory) filteredLedger else filteredLedger.take(15)
            item(key = "goal_ledger_header", contentType = "section_header") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Histórico de movimentações (${filteredLedger.size})",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                    )
                    if (state.goals.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedHistoryGoalId == null,
                                onClick = { selectedHistoryGoalId = null },
                                label = { Text("Todas", fontSize = 11.sp) },
                                shape = CircleShape
                            )
                            state.goals.forEach { g ->
                                FilterChip(
                                    selected = selectedHistoryGoalId == g.id,
                                    onClick = { selectedHistoryGoalId = g.id },
                                    label = { Text(g.nome, fontSize = 11.sp, maxLines = 1) },
                                    shape = CircleShape
                                )
                            }
                        }
                    }
                }
            }
            if (filteredLedger.isEmpty()) {
                item(key = "goal_ledger_empty_filter") {
                    CleanCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                        Text(
                            text = "Nenhuma movimentação registrada para esta meta.",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    }
                }
            }
            items(
                items = visibleLedger,
                key = { mov -> mov.id },
                contentType = { "goal_ledger_row" }
            ) { mov ->
                val goalNome = goalNameById[mov.goalId] ?: "Meta"
                val isDebtGoal = goalById[mov.goalId]?.isDivida == true
                val isAporte = mov.valor >= MoneyUtil.ZERO
                val movTipoLabel = when {
                    !isAporte -> "Resgate"
                    isDebtGoal -> "Pagamento"
                    else -> "Aporte"
                }
                CleanCard(cornerRadius = 18.dp, contentPadding = 14.dp) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isAporte) colors.income.copy(alpha = 0.14f)
                                    else colors.expense.copy(alpha = 0.14f)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isAporte) Icons.Filled.Add else Icons.Filled.Remove,
                                contentDescription = null,
                                tint = if (isAporte) colors.income else colors.expense,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = goalNome,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            Text(
                                text = "$movTipoLabel · ${formatShortDayMonth(mov.dataIso)}${if (mov.observacao.isNotBlank()) " · ${mov.observacao}" else ""}",
                                fontSize = 12.sp,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                        TnumText(
                            text = "${if (isAporte) "+" else "-"} ${MoneyUtil.formatBrl(mov.valor.abs(), ocultar)}",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isAporte) colors.income else colors.expense,
                            softWrap = false,
                            autoResizeMinFontSize = 11.sp
                        )
                        IconButton(onClick = { movementPendingDelete = mov }) {
                            Icon(Icons.Filled.Delete, contentDescription = "Excluir movimentação de $goalNome", tint = colors.textSecondary)
                        }
                    }
                }
            }
            if (filteredLedger.size > 15) {
                item(key = "goal_ledger_toggle", contentType = "toggle_button") {
                    TextButton(
                        onClick = { showFullHistory = !showFullHistory },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (showFullHistory) {
                                "Mostrar apenas as 15 mais recentes"
                            } else {
                                "Ver histórico completo (${filteredLedger.size} movimentações)"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.primary
                        )
                    }
                }
            }
        }
    }

    editingGoal?.let { g ->
        GoalEditorDialog(
            initialGoal = g,
            isNew = isNewGoal,
            onDismiss = { editingGoal = null },
            onSave = { updated ->
                onUpsertGoal(updated)
                editingGoal = null
            },
            onSaveWithInitial = if (isNewGoal && onUpsertGoalWithInitial != null) {
                { updated, initialSaved ->
                    onUpsertGoalWithInitial(updated, initialSaved)
                    editingGoal = null
                }
            } else null
        )
    }

    movementGoal?.let { g ->
        GoalMovementDialog(
            goal = g,
            isWithdraw = isWithdrawMode,
            ocultar = ocultar,
            goalLedger = state.goalLedger,
            aportePlanejadoFallback = aportePlanejadoPorMeta,
            referenceDate = referenceDate,
            onDismiss = { movementGoal = null },
            onConfirm = { valorSigned, obs ->
                onAddMovement(g.id, valorSigned, obs)
                movementGoal = null
            }
        )
    }

    goalPendingDelete?.let { gDel ->
        AlertDialog(
            onDismissRequest = { goalPendingDelete = null },
            containerColor = colors.card,
            title = {
                Text(
                    text = "Excluir meta?",
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "Deseja excluir '${gDel.nome}' e todo o histórico de aportes/resgates vinculado a ela?",
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteGoal(gDel.id)
                        goalPendingDelete = null
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.expense,
                        contentColor = colors.onExpense
                    )
                ) {
                    Text("Excluir", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { goalPendingDelete = null }) {
                    Text("Cancelar", color = colors.textSecondary)
                }
            }
        )
    }

    movementPendingDelete?.let { mDel ->
        val goalNomeDel = state.goals.find { it.id == mDel.goalId }?.nome ?: "Meta"
        val tipoMovDel = if (mDel.valor >= MoneyUtil.ZERO) "aporte" else "resgate"
        AlertDialog(
            onDismissRequest = { movementPendingDelete = null },
            containerColor = colors.card,
            title = {
                Text(
                    text = "Excluir movimentação?",
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "Deseja remover este $tipoMovDel de ${MoneyUtil.formatBrl(mDel.valor.abs(), ocultar)} em '$goalNomeDel'?",
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteMovement(mDel)
                        movementPendingDelete = null
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.expense,
                        contentColor = colors.onExpense
                    )
                ) {
                    Text("Excluir", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { movementPendingDelete = null }) {
                    Text("Cancelar", color = colors.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GoalMovementDialog(
    goal: GoalItem,
    isWithdraw: Boolean,
    ocultar: Boolean = false,
    goalLedger: List<GoalLedgerItem> = emptyList(),
    aportePlanejadoFallback: BigDecimal = MoneyUtil.ZERO,
    referenceDate: LocalDate = LocalDate.now(),
    onDismiss: () -> Unit,
    onConfirm: (BigDecimal, String) -> Unit
) {
    val colors = FinanceTheme.colors
    var centsRaw by remember { mutableLongStateOf(0L) }
    var obs by remember { mutableStateOf("") }
    var erroMsg by remember { mutableStateOf<String?>(null) }

    val resumoAtual = remember(goal, goalLedger) {
        calcularResumoMeta(goal, goalLedger)
    }
    val saldoDisponivelResgate = resumoAtual.saldoDisponivelResgate
    val valorDigitado = MoneyUtil.fromCents(centsRaw)
    val projecaoSimulada = remember(goal, goalLedger, aportePlanejadoFallback, valorDigitado, isWithdraw, referenceDate) {
        if (!isWithdraw && valorDigitado > MoneyUtil.ZERO) {
            calcularProjecaoMeta(
                goal = goal,
                goalLedger = goalLedger,
                aporteMensalPlanejadoFallback = aportePlanejadoFallback,
                aporteExtraSimulado = valorDigitado,
                hoje = referenceDate
            )
        } else null
    }
    val actionNoun = if (goal.isDivida) "pagamento" else "aporte"
    val dialogTitle = when {
        isWithdraw -> "Resgatar de ${goal.nome}"
        goal.isDivida -> "Registrar pagamento em ${goal.nome}"
        else -> "Aportar em ${goal.nome}"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.card,
        title = {
            Text(
                text = dialogTitle,
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isWithdraw) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TnumText(
                            text = "Disponível: ${MoneyUtil.formatBrl(saldoDisponivelResgate, ocultar)}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.textSecondary
                        )
                        if (saldoDisponivelResgate > MoneyUtil.ZERO) {
                            TextButton(
                                onClick = {
                                    centsRaw = MoneyUtil.toCents(saldoDisponivelResgate)
                                    erroMsg = null
                                },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("Usar máximo", fontSize = 12.sp, color = colors.primary)
                            }
                        }
                    }
                } else if (aportePlanejadoFallback > MoneyUtil.ZERO || resumoAtual.faltante > MoneyUtil.ZERO) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (aportePlanejadoFallback > MoneyUtil.ZERO) {
                            FilterChip(
                                selected = valorDigitado.compareTo(aportePlanejadoFallback) == 0,
                                onClick = {
                                    centsRaw = MoneyUtil.toCents(aportePlanejadoFallback)
                                    erroMsg = null
                                },
                                label = {
                                    Text(
                                        text = "Sugerido (${MoneyUtil.formatBrl(aportePlanejadoFallback, ocultar)})",
                                        fontSize = 11.sp
                                    )
                                },
                                shape = CircleShape
                            )
                        }
                        if (resumoAtual.faltante > MoneyUtil.ZERO) {
                            FilterChip(
                                selected = valorDigitado.compareTo(resumoAtual.faltante) == 0,
                                onClick = {
                                    centsRaw = MoneyUtil.toCents(resumoAtual.faltante)
                                    erroMsg = null
                                },
                                label = {
                                    Text(
                                        text = if (goal.isDivida) {
                                            "Quitar restante (${MoneyUtil.formatBrl(resumoAtual.faltante, ocultar)})"
                                        } else {
                                            "Completar meta (${MoneyUtil.formatBrl(resumoAtual.faltante, ocultar)})"
                                        },
                                        fontSize = 11.sp
                                    )
                                },
                                shape = CircleShape
                            )
                        }
                    }
                }
                CentsMaskedField(
                    centsRaw = centsRaw,
                    onCentsChange = {
                        centsRaw = it
                        erroMsg = null
                    },
                    label = "Valor (R$)"
                )
                if (projecaoSimulada != null) {
                    Text(
                        text = if (ocultar) {
                            "Com este $actionNoun: previsão oculta"
                        } else {
                            "Com este $actionNoun: ${projecaoSimulada.formatResumo(referenceDate, goal.isDivida)}"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.primary
                    )
                }
                OutlinedTextField(
                    value = obs,
                    onValueChange = { obs = it },
                    label = { Text("Observação (opcional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (erroMsg != null) {
                    Text(erroMsg!!, fontSize = 12.sp, color = colors.expense)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val absVal = MoneyUtil.fromCents(centsRaw)
                    if (isWithdraw) {
                        val validationErr = validarResgateMeta(absVal, saldoDisponivelResgate, hideValues = ocultar)
                        if (validationErr != null) {
                            erroMsg = validationErr
                            return@Button
                        }
                    } else if (absVal <= MoneyUtil.ZERO) {
                        erroMsg = "Informe um valor maior que R$ 0,00."
                        return@Button
                    }
                    val signed = if (isWithdraw) absVal.negate() else absVal
                    onConfirm(signed, obs.trim())
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary)
            ) {
                Text("Confirmar", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.textSecondary)
            }
        }
    )
}
