package com.financasquinzenal.app.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.BudgetStatus
import com.financasquinzenal.app.domain.model.BudgetStatusLevel
import com.financasquinzenal.app.domain.model.CategoryBudgetProgress
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.rules.BackupReminderStatus
import com.financasquinzenal.app.domain.rules.BudgetLine
import com.financasquinzenal.app.domain.rules.BudgetMonth
import com.financasquinzenal.app.domain.rules.MonthRolloverOffer
import com.financasquinzenal.app.domain.rules.NEAR_LIMIT_PERCENT
import com.financasquinzenal.app.domain.rules.QuinzenaMonthlyBudgetPlan
import com.financasquinzenal.app.domain.rules.belowFloor
import com.financasquinzenal.app.domain.rules.formatBackupBannerBody
import com.financasquinzenal.app.domain.rules.formatBackupBannerTitle
import com.financasquinzenal.app.domain.rules.formatMesCurtoRollover
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.BudgetStatusIcons
import com.financasquinzenal.app.ui.components.CategoryIconBadge
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.EditorialPillBadge
import com.financasquinzenal.app.ui.components.EditorialProgressBar
import com.financasquinzenal.app.ui.components.EditorialSegmentedTabs
import com.financasquinzenal.app.ui.components.TnumText
import androidx.compose.ui.graphics.Path
import com.financasquinzenal.app.ui.theme.AppThemeMode
import com.financasquinzenal.app.ui.theme.FinancasQuinzenalDesignTheme
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

data class MonthlyBudgetUi(
    val baseIncome: BigDecimal,
    val fixedAmount: BigDecimal,
    val dailyLimit: BigDecimal,
    val dailySpent: BigDecimal,
    val goalAllocation: BigDecimal,
    val colchaoAmount: BigDecimal = MoneyUtil.ZERO,
    val dailyAllowanceRemaining: BigDecimal = MoneyUtil.ZERO,
    val categoryProgressList: List<CategoryBudgetProgress> = emptyList(),
    val budgetMonth: BudgetMonth? = null,
    val budgetNotice: BudgetNotice? = null,
    val quinzenaPlan: QuinzenaMonthlyBudgetPlan? = null
)

@Composable
fun HomeScreen(
    state: HomeUiState,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleHideValues: () -> Unit,
    onSettingsClick: () -> Unit,
    onToggleBillPaid: (String) -> Unit,
    onNewEntryClick: () -> Unit,
    onRegisterSalaryClick: () -> Unit,
    onSeeAllBillsClick: () -> Unit,
    onSeeAllGoalsClick: () -> Unit,
    onSeeAllEntriesClick: () -> Unit,
    onTabSelected: (Int) -> Unit,
    budgetInfo: MonthlyBudgetUi? = null,
    onSeeBudgetClick: () -> Unit = {},
    realizedBalance: BigDecimal? = null,
    hideValuesOverride: Boolean? = null,
    yearMonthOverride: YearMonth? = null,
    onAcknowledgeBudgetNotice: () -> Unit = {},
    onConfigureBudgetClick: () -> Unit = onSettingsClick,
    onMoveFromCategoryClick: () -> Unit = {},
    onBudgetCategoryClick: (String) -> Unit = {},
    rolloverOffer: MonthRolloverOffer? = null,
    onTransferRolloverToMonth: (MonthRolloverOffer) -> Unit = {},
    onSaveRolloverToGoal: (MonthRolloverOffer) -> Unit = {},
    onDismissRollover: (MonthRolloverOffer) -> Unit = {},
    onReconcileBalanceClick: (() -> Unit)? = null,
    backupReminderStatus: BackupReminderStatus? = null,
    onBackupNowClick: () -> Unit = {},
    onSnoozeBackupReminderClick: () -> Unit = {},
    onCreditBillClick: (String) -> Unit = { onSeeAllBillsClick() },
    onEditRecentEntryClick: (String) -> Unit = { onSeeAllEntriesClick() },
    onSeePendingClick: () -> Unit = onSeeAllEntriesClick,
    onJumpToToday: (() -> Unit)? = null,
    listState: LazyListState = rememberLazyListState(),
    useEmbeddedScaffold: Boolean = true,
    externalContentPadding: PaddingValues? = null
) {
    val colors = FinanceTheme.colors
    val effectiveHideValues = hideValuesOverride ?: state.hideValues
    val effectiveYearMonth = yearMonthOverride ?: state.yearMonth
    val effectiveMensalUnico = state.isMensalUnico
    val effectiveNotice = budgetInfo?.budgetNotice ?: state.activeBudgetNotice
    val qPlan = budgetInfo?.quinzenaPlan?.takeIf { it.isQuinzenalActive }
    var selectedBudgetScopeIdx by remember(qPlan?.mesAtual, qPlan?.activeQuinzena?.index) {
        mutableStateOf(
            when (qPlan?.activeQuinzena?.index) {
                2 -> 1
                1 -> 0
                else -> 2
            }
        )
    }

    val renderContent: @Composable (PaddingValues) -> Unit = { innerPadding ->
        val isEmpty = state.totalIncome <= MoneyUtil.ZERO &&
                state.totalExpenses <= MoneyUtil.ZERO &&
                state.upcomingBills.isEmpty() &&
                state.recentEntries.isEmpty()

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 148.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                HeroBalanceCard(
                    totalIncome = state.totalIncome,
                    totalExpenses = state.totalExpenses,
                    realizedBalance = realizedBalance,
                    hideValues = effectiveHideValues,
                    onReconcileBalanceClick = onReconcileBalanceClick
                )
            }

            if (rolloverOffer != null) {
                item(key = "month-rollover-${rolloverOffer.sourceMonth}") {
                    MonthRolloverCard(
                        offer = rolloverOffer,
                        hideValues = effectiveHideValues,
                        onTransferToMonth = { onTransferRolloverToMonth(rolloverOffer) },
                        onSaveToGoal = { onSaveRolloverToGoal(rolloverOffer) },
                        onDismiss = { onDismissRollover(rolloverOffer) }
                    )
                }
            }

            if (backupReminderStatus != null && backupReminderStatus.shouldShowBanner) {
                item(key = "backup-reminder-banner") {
                    BackupReminderCard(
                        status = backupReminderStatus,
                        onBackupNow = onBackupNowClick,
                        onSnooze = onSnoozeBackupReminderClick
                    )
                }
            }

            if (isEmpty) {
                item {
                    EmptyHomeCard(
                        isMensalUnico = effectiveMensalUnico,
                        onRegisterSalaryClick = onRegisterSalaryClick,
                        onNewEntryClick = onNewEntryClick
                    )
                }
                if (state.goals.isNotEmpty()) {
                    item {
                        GoalsCard(
                            goals = state.goals,
                            hideValues = effectiveHideValues,
                            onSeeAllClick = onSeeAllGoalsClick
                        )
                    }
                }
            } else {
                if (state.totalIncome <= MoneyUtil.ZERO) {
                    item {
                        SalaryShortcutCard(
                            isMensalUnico = effectiveMensalUnico,
                            onRegisterSalaryClick = onRegisterSalaryClick
                        )
                    }
                }

                if (!effectiveMensalUnico && state.quinzenas.isNotEmpty()) {
                    item {
                        QuinzenasSection(
                            quinzenas = state.quinzenas,
                            hideValues = effectiveHideValues,
                            selectedIndex = if (qPlan != null) selectedBudgetScopeIdx else null,
                            onQuinzenaClick = { idx ->
                                if (qPlan != null) {
                                    selectedBudgetScopeIdx = idx
                                }
                            }
                        )
                    }
                } else if (effectiveMensalUnico) {
                    item {
                        MonthlyCycleSummaryCard(
                            pendingIncome = state.pendingIncomeTotal,
                            pendingExpenses = state.pendingExpensesTotal,
                            hideValues = effectiveHideValues,
                            onSeePendingClick = onSeePendingClick
                        )
                    }
                }

                if (budgetInfo != null) {
                    item {
                        MonthlyBudgetCard(
                            budget = budgetInfo,
                            yearMonth = effectiveYearMonth,
                            hideValues = effectiveHideValues,
                            notice = effectiveNotice,
                            selectedScopeIdx = selectedBudgetScopeIdx,
                            onSelectScopeIdx = { selectedBudgetScopeIdx = it },
                            onAcknowledgeNotice = onAcknowledgeBudgetNotice,
                            onMoveFromCategoryClick = onMoveFromCategoryClick,
                            onBudgetCategoryClick = onBudgetCategoryClick,
                            onSeeBudgetClick = onSeeBudgetClick,
                            onEditAllocationClick = onConfigureBudgetClick
                        )
                    }
                }

                item {
                    UpcomingBillsCard(
                        bills = state.upcomingBills,
                        totalCount = state.fixedBillsCount,
                        paidCount = state.fixedBillsPaidCount,
                        totalAmount = state.fixedBillsTotal,
                        pendingTotal = state.fixedBillsPendingTotal,
                        hideValues = effectiveHideValues,
                        onTogglePaid = onToggleBillPaid,
                        onCreditBillClick = onCreditBillClick,
                        onSeeAllClick = onSeeAllBillsClick
                    )
                }

                if (state.goals.isNotEmpty()) {
                    item {
                        GoalsCard(
                            goals = state.goals,
                            hideValues = effectiveHideValues,
                            onSeeAllClick = onSeeAllGoalsClick
                        )
                    }
                }

                item {
                    RecentEntriesCard(
                        entries = state.recentEntries,
                        hideValues = effectiveHideValues,
                        onEntryClick = onEditRecentEntryClick,
                        onSeeAllClick = onSeeAllEntriesClick
                    )
                }
            }
        }
    }

    if (useEmbeddedScaffold) {
        val isFabExpanded by remember(listState) {
            derivedStateOf {
                listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 40
            }
        }
        Scaffold(
            containerColor = colors.bg,
            contentWindowInsets = WindowInsets.statusBars,
            topBar = {
                HomeTopBar(
                    monthTitle = MoneyUtil.formatMesExtenso(effectiveYearMonth),
                    monthKey = effectiveYearMonth,
                    hideValues = effectiveHideValues,
                    onPreviousMonth = onPreviousMonth,
                    onNextMonth = onNextMonth,
                    onToggleHideValues = onToggleHideValues,
                    onSettingsClick = onSettingsClick,
                    showJumpToToday = effectiveYearMonth != YearMonth.from(state.referenceDate),
                    onJumpToToday = onJumpToToday
                )
            },
            floatingActionButton = {
                FinanceFab(
                    onClick = onNewEntryClick,
                    expanded = isFabExpanded
                )
            },
            bottomBar = {
                FinanceBottomBar(
                    selectedIndex = 0,
                    onTabSelected = onTabSelected
                )
            }
        ) { innerPadding ->
            renderContent(innerPadding)
        }
    } else {
        renderContent(externalContentPadding ?: PaddingValues())
    }
}

@Composable
private fun BackupReminderCard(
    status: BackupReminderStatus,
    onBackupNow: () -> Unit,
    onSnooze: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    CleanCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Save,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = formatBackupBannerTitle(status),
                        style = typography.sectionTitle,
                        color = colors.tx,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = formatBackupBannerBody(status),
                        style = typography.labelMedium,
                        color = colors.tx2
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onBackupNow,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Text(
                        text = "Fazer backup",
                        style = typography.actionLink
                    )
                }
                TextButton(
                    onClick = onSnooze,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Text(
                        text = "Depois",
                        style = typography.actionLink,
                        color = colors.tx2
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthRolloverCard(
    offer: MonthRolloverOffer,
    hideValues: Boolean,
    onTransferToMonth: () -> Unit,
    onSaveToGoal: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val sourceShort = formatMesCurtoRollover(offer.sourceMonth)
    val targetShort = formatMesCurtoRollover(offer.targetMonth)

    CleanCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colors.receitaTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                        contentDescription = null,
                        tint = colors.receita,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = "Sobra de $sourceShort",
                        style = typography.sectionTitle,
                        color = colors.tx,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Saldo realizado em conta no mês anterior",
                        style = typography.labelMedium,
                        color = colors.tx2
                    )
                }
                TnumText(
                    text = MoneyUtil.formatBrl(offer.realizedSurplus, hideValues),
                    fontSize = typography.listValue.fontSize,
                    fontWeight = FontWeight.Bold,
                    color = colors.receita,
                    softWrap = false
                )
            }

            if (offer.isSourceMonthInProgress) {
                Text(
                    text = "Nota: $sourceShort ainda está em andamento — a sobra final pode mudar até o fim do mês.",
                    style = typography.labelMedium,
                    color = colors.alerta
                )
            }

            if (offer.hasPendingBillsOrExpensesInSource) {
                Text(
                    text = "Atenção: ainda há contas ou gastos pendentes em $sourceShort.",
                    style = typography.labelMedium,
                    color = colors.alerta
                )
            }

            Button(
                onClick = onTransferToMonth,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
            ) {
                Text(
                    text = "Levar para $targetShort",
                    style = typography.actionLink
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSaveToGoal,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, colors.line),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.tx),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                ) {
                    Text(
                        text = "Guardar em meta",
                        style = typography.actionLink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 44.dp)
                ) {
                    Text(
                        text = "Ignorar",
                        style = typography.actionLink,
                        color = colors.tx2
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthlyCycleSummaryCard(
    pendingIncome: BigDecimal,
    pendingExpenses: BigDecimal,
    hideValues: Boolean,
    onSeePendingClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val hasPending = pendingIncome > MoneyUtil.ZERO || pendingExpenses > MoneyUtil.ZERO

    CleanCard(
        modifier = Modifier
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onSeePendingClick),
        cornerRadius = 22.dp,
        contentPadding = 16.dp
    ) {
        if (!hasPending) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.receitaTint),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = colors.receita,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Mês 100% realizado",
                        style = typography.sectionTitle,
                        color = colors.tx
                    )
                    Text(
                        text = "Todas as entradas e saídas deste mês já estão em conta.",
                        style = typography.labelMedium,
                        color = colors.tx2
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pendências do mês",
                            style = typography.sectionTitle,
                            color = colors.tx
                        )
                        Text(
                            text = "Diferença entre previsto e em conta",
                            style = typography.labelMedium,
                            color = colors.tx2
                        )
                    }
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = "Ver lançamentos",
                        tint = colors.tx2,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.card2,
                        border = BorderStroke(1.dp, colors.line.copy(alpha = 0.6f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "A receber",
                                style = typography.labelMedium,
                                color = colors.tx2
                            )
                            TnumText(
                                text = MoneyUtil.formatBrl(pendingIncome, hideValues),
                                fontSize = typography.listValue.fontSize,
                                fontWeight = FontWeight.Bold,
                                color = if (pendingIncome > MoneyUtil.ZERO) colors.receita else colors.tx2,
                                autoResizeMinFontSize = 11.sp
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.card2,
                        border = BorderStroke(1.dp, colors.line.copy(alpha = 0.6f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "A pagar",
                                style = typography.labelMedium,
                                color = colors.tx2
                            )
                            TnumText(
                                text = MoneyUtil.formatBrl(pendingExpenses, hideValues),
                                fontSize = typography.listValue.fontSize,
                                fontWeight = FontWeight.Bold,
                                color = if (pendingExpenses > MoneyUtil.ZERO) colors.alerta else colors.tx2,
                                autoResizeMinFontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonthlyBudgetCard(
    budget: MonthlyBudgetUi,
    yearMonth: YearMonth,
    hideValues: Boolean,
    notice: BudgetNotice? = null,
    selectedScopeIdx: Int = 2,
    onSelectScopeIdx: (Int) -> Unit = {},
    onAcknowledgeNotice: () -> Unit = {},
    onMoveFromCategoryClick: () -> Unit = {},
    onBudgetCategoryClick: (String) -> Unit = {},
    onSeeBudgetClick: () -> Unit,
    onEditAllocationClick: () -> Unit = {}
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val bm = budget.budgetMonth
    val incomeDisplay = if (bm != null) MoneyUtil.fromCents(bm.incomeCents) else budget.baseIncome
    val hasConfiguredAllocation = when {
        bm != null -> bm.distributedCents > 0L
        budget.categoryProgressList.isNotEmpty() -> true
        else -> budget.dailyLimit > MoneyUtil.ZERO || budget.goalAllocation > MoneyUtil.ZERO
    }

    val limit = budget.dailyLimit.max(MoneyUtil.ZERO)
    val spent = budget.dailySpent.max(MoneyUtil.ZERO)
    val remaining = (limit - spent).max(MoneyUtil.ZERO)
    val exceeded = spent > limit
    val (ratio, pctOrNull) = computeCommittedProgress(totalIncome = limit, totalExpenses = spent)
    val pct = pctOrNull ?: 0
    val pctLabel = when {
        hideValues -> "••%"
        limit <= MoneyUtil.ZERO && spent > MoneyUtil.ZERO -> "Sem teto"
        else -> "$pct% usado"
    }
    val alertThreshold = NEAR_LIMIT_PERCENT / 100f
    val barColor = when {
        exceeded -> colors.despesa
        ratio >= alertThreshold -> colors.alerta
        else -> colors.primary
    }

    val isDeficit = bm != null && bm.availableCents < 0L
    val subtitleText = if (bm != null) {
        if (bm.availableCents < 0L) {
            val deficitFormatted = MoneyUtil.formatBrlCents(bm.availableCents, hideValues)
            "Base: ${MoneyUtil.formatBrl(incomeDisplay, hideValues)} · Déficit: $deficitFormatted"
        } else {
            val availFormatted = MoneyUtil.formatBrlCents(bm.availableCents, hideValues)
            "Base: ${MoneyUtil.formatBrl(incomeDisplay, hideValues)} · Disponível: $availFormatted"
        }
    } else {
        "Base dos ganhos: ${MoneyUtil.formatBrl(incomeDisplay, hideValues)}"
    }

    CleanCard(cornerRadius = 22.dp, contentPadding = 18.dp) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Orçamento do mês",
                        style = typography.sectionTitle,
                        color = colors.tx
                    )
                    Text(
                        text = subtitleText,
                        style = typography.labelMedium,
                        color = if (isDeficit) colors.despesa else colors.tx2
                    )
                }
                Surface(
                    onClick = onEditAllocationClick,
                    shape = CircleShape,
                    color = colors.primaryContainer.copy(alpha = if (colors.isDark) 0.65f else 0.85f),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = if (hasConfiguredAllocation) "Configurar" else "Definir",
                            style = typography.actionLink,
                            color = colors.onPrimaryContainer
                        )
                    }
                }
            }

            if (notice != null && !notice.acknowledged) {
                BudgetNoticeBanner(
                    notice = notice,
                    hideValues = hideValues,
                    onAcknowledge = onAcknowledgeNotice,
                    onMoveFromCategory = onMoveFromCategoryClick
                )
            }

            if (bm != null && bm.availableCents < 0L) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.despesa.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, colors.despesa.copy(alpha = 0.35f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Orçamento em déficit",
                            style = typography.labelSemiBold,
                            color = colors.despesa
                        )
                        Text(
                            text = "Compromissos fixos superam a base em ${MoneyUtil.formatBrlCents(-bm.availableCents, hideValues)}. Revise contas fixas ou receitas.",
                            style = typography.labelMedium,
                            color = colors.tx
                        )
                    }
                }
            }

            if (bm != null && !hasConfiguredAllocation && bm.availableCents > 0L) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = colors.card2,
                    border = BorderStroke(1.dp, colors.line.copy(alpha = 0.65f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Nenhum teto definido por categoria",
                            style = typography.labelSemiBold,
                            color = colors.tx
                        )
                        Text(
                            text = "Distribua os ${MoneyUtil.formatBrl(MoneyUtil.fromCents(bm.availableCents), hideValues)} disponíveis entre metas, essenciais e flexíveis.",
                            style = typography.labelMedium,
                            color = colors.tx2
                        )
                        Button(
                            onClick = onEditAllocationClick,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Text(
                                text = "Distribuir orçamento",
                                style = typography.actionLink
                            )
                        }
                    }
                }
            } else {
                val qPlan = budget.quinzenaPlan?.takeIf { it.isQuinzenalActive }
                val activePeriod = when {
                    qPlan == null -> null
                    selectedScopeIdx == 0 -> qPlan.q1
                    selectedScopeIdx == 1 -> qPlan.q2
                    else -> null
                }

                val hasVariableBudget = (qPlan?.monthlyVariableLimit ?: limit) > MoneyUtil.ZERO
                val scopeLimit = activePeriod?.variableLimitEffective ?: limit
                val scopeSpent = activePeriod?.variableSpent ?: spent
                val scopeRemaining = (scopeLimit - scopeSpent).max(MoneyUtil.ZERO)
                val scopeExceeded = hasVariableBudget && scopeSpent > scopeLimit
                val (scopeRatio, scopePctOrNull) = computeCommittedProgress(
                    totalIncome = scopeLimit,
                    totalExpenses = scopeSpent
                )
                val effectiveScopeRatio = if (hasVariableBudget) scopeRatio else 0f
                val scopePct = scopePctOrNull ?: 0
                val scopePctLabel = when {
                    hideValues -> "••%"
                    !hasVariableBudget -> "Sem teto"
                    scopeLimit <= MoneyUtil.ZERO && scopeSpent > MoneyUtil.ZERO -> "Sem teto"
                    else -> "$scopePct% usado"
                }
                val scopeBarColor = when {
                    !hasVariableBudget -> colors.tx2
                    scopeExceeded -> colors.despesa
                    effectiveScopeRatio >= alertThreshold -> colors.alerta
                    else -> colors.primary
                }
                val scopeDailyAllowance = activePeriod?.dailyRecommended ?: budget.dailyAllowanceRemaining

                if (qPlan != null && qPlan.cashShortfallQ1 > MoneyUtil.ZERO) {
                    val diaFimQ1Fmt = "%02d".format(qPlan.q1.endDay)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.alertaBg,
                        border = BorderStroke(1.dp, colors.alerta.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(13.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Atenção ao caixa da 1ª quinzena",
                                style = typography.labelSemiBold,
                                color = colors.alerta
                            )
                            Text(
                                text = "As contas fixas de 01 a $diaFimQ1Fmt superam o salário da 1ª quinzena em ${MoneyUtil.formatBrl(qPlan.cashShortfallQ1, hideValues)}. Reserve esse valor na quinzena anterior.",
                                style = typography.labelMedium,
                                color = colors.tx
                            )
                        }
                    }
                }

                if (qPlan != null && qPlan.reserveFromQ1ForQ2Fixed > MoneyUtil.ZERO) {
                    val diaInicioQ2Fmt = "%02d".format(qPlan.splitDayQ2)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = colors.alertaBg,
                        border = BorderStroke(1.dp, colors.alerta.copy(alpha = 0.35f))
                    ) {
                        Column(
                            modifier = Modifier.padding(13.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "Reserve na 1ª quinzena para a 2ª",
                                style = typography.labelSemiBold,
                                color = colors.alerta
                            )
                            Text(
                                text = "As contas fixas a partir do dia $diaInicioQ2Fmt superam a renda da 2ª quinzena em ${MoneyUtil.formatBrl(qPlan.reserveFromQ1ForQ2Fixed, hideValues)}. Guarde esse valor na 1ª quinzena.",
                                style = typography.labelMedium,
                                color = colors.tx
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSeeBudgetClick() },
                    shape = RoundedCornerShape(18.dp),
                    color = colors.card2,
                    border = BorderStroke(1.dp, colors.line.copy(alpha = 0.65f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (qPlan != null) {
                            val endQ1Fmt = "%02d".format(qPlan.q1.endDay)
                            val startQ2Fmt = "%02d".format(qPlan.q2.startDay)
                            EditorialSegmentedTabs(
                                options = listOf(
                                    "1ª (01–$endQ1Fmt)",
                                    "2ª ($startQ2Fmt–${qPlan.q2.endDay})",
                                    "Mês todo"
                                ),
                                selectedIndex = selectedScopeIdx,
                                onSelected = onSelectScopeIdx
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = when (activePeriod?.index) {
                                    1 -> "Orçamento da 1ª Quinzena"
                                    2 -> "Orçamento da 2ª Quinzena"
                                    else -> "Teto de despesas diárias (${yearMonth.lengthOfMonth()} dias)"
                                },
                                style = typography.labelSemiBold,
                                color = colors.tx,
                                modifier = Modifier.weight(1f)
                            )
                            EditorialPillBadge(
                                text = scopePctLabel,
                                containerColor = scopeBarColor.copy(alpha = 0.14f),
                                contentColor = scopeBarColor
                            )
                        }

                        EditorialProgressBar(
                            progress = effectiveScopeRatio,
                            fillColor = scopeBarColor,
                            trackColor = colors.card,
                            height = 8.dp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Gasto", style = typography.labelMedium, color = colors.tx2)
                                Text(
                                    text = MoneyUtil.formatBrl(scopeSpent, hideValues),
                                    style = typography.listValue,
                                    color = colors.tx
                                )
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = if (activePeriod != null) "Teto da quinzena" else "Teto mensal",
                                    style = typography.labelMedium,
                                    color = colors.tx2
                                )
                                Text(
                                    text = if (hasVariableBudget) MoneyUtil.formatBrl(scopeLimit, hideValues) else "Não definido",
                                    style = typography.listValue,
                                    color = if (hasVariableBudget) colors.tx else colors.tx2
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = when {
                                        !hasVariableBudget -> "Status"
                                        scopeExceeded -> "Excedido"
                                        else -> "Livre"
                                    },
                                    style = typography.labelMedium,
                                    color = colors.tx2
                                )
                                Text(
                                    text = when {
                                        !hasVariableBudget -> "Sem teto"
                                        scopeExceeded -> MoneyUtil.formatBrl(scopeSpent - scopeLimit, hideValues)
                                        else -> MoneyUtil.formatBrl(scopeRemaining, hideValues)
                                    },
                                    style = typography.listValue,
                                    color = when {
                                        !hasVariableBudget -> colors.tx2
                                        scopeExceeded -> colors.despesa
                                        else -> colors.receita
                                    }
                                )
                            }
                        }

                        if (activePeriod != null) {
                            val baseFormula = buildString {
                                append("Dinheiro da quinzena: renda ${MoneyUtil.formatBrl(activePeriod.incomePlanned, hideValues)}")
                                append(" − fixas ${MoneyUtil.formatBrl(activePeriod.fixedPlanned, hideValues)}")
                                if (activePeriod.goalAndColchaoSuggested > MoneyUtil.ZERO) {
                                    append(" − metas ${MoneyUtil.formatBrl(activePeriod.goalAndColchaoSuggested, hideValues)}")
                                }
                            }
                            Text(
                                text = baseFormula,
                                style = typography.labelMedium,
                                color = colors.tx2
                            )

                            if (activePeriod.index == 2 && activePeriod.carryOverFromQ1.compareTo(MoneyUtil.ZERO) != 0) {
                                val isBonus = activePeriod.carryOverFromQ1 > MoneyUtil.ZERO
                                Text(
                                    text = if (isBonus) {
                                        "Inclui +${MoneyUtil.formatBrl(activePeriod.carryOverFromQ1, hideValues)} economizados na 1ª quinzena."
                                    } else {
                                        "Ajustado em −${MoneyUtil.formatBrl(activePeriod.carryOverFromQ1.abs(), hideValues)} pelo excesso da 1ª quinzena."
                                    },
                                    style = typography.labelMedium,
                                    color = if (isBonus) colors.receita else colors.alerta
                                )
                            }
                        }

                        if (!scopeExceeded && scopeDailyAllowance > MoneyUtil.ZERO) {
                            val horizonLabel = when (activePeriod?.index) {
                                1 -> "até dia ${"%02d".format(activePeriod.endDay)} (próximo salário dia ${"%02d".format(qPlan?.splitDayQ2 ?: 15)})"
                                2 -> "até dia ${activePeriod.endDay}"
                                else -> "até o fim do mês"
                            }
                            Text(
                                text = "Média segura: ${MoneyUtil.formatBrl(scopeDailyAllowance, hideValues)}/dia $horizonLabel",
                                style = typography.labelMedium,
                                color = colors.primary
                            )
                        }

                        if (bm != null && bm.remainingCents > 0L && bm.distributedCents > 0L) {
                            Text(
                                text = "Sem destino no orçamento mensal: ${MoneyUtil.formatBrl(MoneyUtil.fromCents(bm.remainingCents), hideValues)}",
                                style = typography.labelMedium,
                                color = colors.tx2
                            )
                        }
                    }
                }
            }

            if (bm != null) {
                if (bm.fixedLines.isNotEmpty()) {
                    BudgetLayerSection(
                        title = "Compromissos fixos",
                        totalCents = bm.fixedCents,
                        lines = bm.fixedLines,
                        hideValues = hideValues
                    )
                }
                if (bm.goal.plannedCents > 0L || bm.goal.spentCents > 0L) {
                    HorizontalDivider(color = colors.line.copy(alpha = 0.65f))
                    BudgetCategoryProgressLine(
                        line = bm.goal,
                        isGoal = true,
                        hideValues = hideValues
                    )
                }
                if (bm.colchaoCents > 0L) {
                    HorizontalDivider(color = colors.line.copy(alpha = 0.65f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            CategoryIconBadge(key = CategoryKey.META)
                            Column {
                                Text(
                                    text = "Reserva sazonal (Colchão)",
                                    style = typography.rowTitle,
                                    color = colors.tx
                                )
                                Text(
                                    text = "Separado automaticamente neste mês",
                                    style = typography.labelMedium,
                                    color = colors.tx2
                                )
                            }
                        }
                        Text(
                            text = MoneyUtil.formatBrl(MoneyUtil.fromCents(bm.colchaoCents), hideValues),
                            style = typography.rowTitle,
                            color = colors.info
                        )
                    }
                }
                if (bm.essentialLines.isNotEmpty()) {
                    BudgetLayerSection(
                        title = "Essenciais",
                        totalCents = bm.essentialLines.sumOf { it.plannedCents },
                        lines = bm.essentialLines,
                        hideValues = hideValues
                    )
                }
                if (bm.flexibleLines.isNotEmpty()) {
                    BudgetLayerSection(
                        title = "Flexíveis",
                        totalCents = bm.flexibleLines.sumOf { it.plannedCents },
                        lines = bm.flexibleLines,
                        hideValues = hideValues
                    )
                }
                if (bm.unbudgeted.isNotEmpty()) {
                    BudgetLayerSection(
                        title = "Gastos sem orçamento",
                        totalCents = bm.unbudgeted.sumOf { it.spentCents },
                        lines = bm.unbudgeted,
                        hideValues = hideValues,
                        onBudgetCategoryClick = onBudgetCategoryClick
                    )
                }
            } else if (budget.categoryProgressList.isNotEmpty()) {
                HorizontalDivider(color = colors.line.copy(alpha = 0.65f))
                Text(
                    text = "Planejado vs. gasto por categoria",
                    style = typography.labelSemiBold,
                    color = colors.tx
                )

                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    budget.categoryProgressList.forEachIndexed { idx, item ->
                        if (idx > 0) {
                            HorizontalDivider(color = colors.line.copy(alpha = 0.55f))
                        }
                        LegacyCategoryProgressLine(
                            item = item,
                            hideValues = hideValues
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetNoticeBanner(
    notice: BudgetNotice,
    hideValues: Boolean,
    onAcknowledge: () -> Unit,
    onMoveFromCategory: () -> Unit = {}
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val deltaStr = MoneyUtil.formatBrl(MoneyUtil.fromCents(notice.deltaCents), hideValues)
    val prevStr = MoneyUtil.formatBrl(MoneyUtil.fromCents(notice.previousCents), hideValues)
    val newStr = MoneyUtil.formatBrl(MoneyUtil.fromCents(notice.newCents), hideValues)
    val causeText = if (notice.reasonCode == "income_down") {
        "Sua renda base reduziu $deltaStr"
    } else {
        "Suas contas fixas subiram $deltaStr"
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.alertaBg,
        border = BorderStroke(1.dp, colors.alerta.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = BudgetStatusIcons.Info,
                    contentDescription = null,
                    tint = colors.alerta,
                    modifier = Modifier
                        .size(18.dp)
                        .padding(top = 2.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Aporte em Metas ajustado automaticamente",
                        style = typography.labelSemiBold,
                        color = colors.tx
                    )
                    Text(
                        text = "$causeText e o valor reservado para Metas mudou de $prevStr para $newStr.",
                        style = typography.labelMedium,
                        color = colors.tx2
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onAcknowledge,
                    modifier = Modifier.heightIn(min = 48.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Entendi",
                        style = typography.actionLink,
                        color = colors.alerta
                    )
                }

                OutlinedButton(
                    onClick = onMoveFromCategory,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, colors.alerta.copy(alpha = 0.5f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = colors.tx
                    )
                ) {
                    Text(
                        text = "Tirar de outra categoria",
                        style = typography.actionLink,
                        color = colors.tx
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetLayerSection(
    title: String,
    totalCents: Long,
    lines: List<BudgetLine>,
    hideValues: Boolean,
    onBudgetCategoryClick: ((String) -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    HorizontalDivider(color = colors.line)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = typography.labelSemiBold,
            color = colors.tx
        )
        Text(
            text = MoneyUtil.formatBrl(MoneyUtil.fromCents(totalCents), hideValues),
            style = typography.labelMedium,
            color = colors.tx2
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        lines.forEachIndexed { idx, line ->
            if (idx > 0) {
                HorizontalDivider(color = colors.line)
            }
            BudgetCategoryProgressLine(
                line = line,
                isGoal = false,
                hideValues = hideValues,
                onBudgetCategoryClick = onBudgetCategoryClick
            )
        }
    }
}

@Composable
private fun BudgetCategoryProgressLine(
    line: BudgetLine,
    isGoal: Boolean,
    hideValues: Boolean,
    onBudgetCategoryClick: ((String) -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    val isFixed = line.layer == CategoryLayer.FIXED && line.bills > 0
    val isPaidFixed = isFixed && line.billsPaid >= line.bills
    val isAllCreditFixed = isFixed && line.creditBills == line.bills
    val pendingNonCreditFixed = (line.bills - line.creditBills) - (line.billsPaid - line.creditBillsPaid)
    val pendingCreditFixed = line.creditBills - line.creditBillsPaid
    val isPendingOnlyOnInvoice = isFixed && !isPaidFixed && pendingNonCreditFixed <= 0 && pendingCreditFixed > 0
    val isUnbudgeted = !isGoal && !isFixed && line.plannedCents <= 0L
    val isGoalAchieved = isGoal && line.plannedCents > 0L && line.spentCents >= line.plannedCents
    val isBelowFloor = !isGoal && !isFixed && !isUnbudgeted && belowFloor(line.plannedCents, line.floorCents)

    val ratio = when {
        line.plannedCents > 0L -> (line.spentCents.toDouble() / line.plannedCents.toDouble()).toFloat().coerceIn(0f, 1f)
        !isGoal && line.spentCents > 0L -> 1f
        else -> 0f
    }
    val pct = when {
        line.plannedCents > 0L -> {
            java.math.BigInteger.valueOf(line.spentCents.coerceAtLeast(0L))
                .multiply(java.math.BigInteger.valueOf(100L))
                .divide(java.math.BigInteger.valueOf(line.plannedCents))
                .min(java.math.BigInteger.valueOf(Int.MAX_VALUE.toLong()))
                .toInt()
        }
        isGoal -> 0
        else -> 100
    }

    val stateTint = when {
        isPaidFixed -> colors.tx2
        isFixed && line.hasOverdueBill -> colors.despesa
        isFixed -> colors.tx2
        isUnbudgeted -> colors.alerta
        isGoalAchieved -> colors.receita
        isGoal -> colors.info
        line.status == BudgetStatus.OVER -> colors.despesa
        line.status == BudgetStatus.NEAR_LIMIT -> colors.alerta
        else -> colors.primary
    }

    val barFillColor = when {
        isPaidFixed -> colors.ctl
        isFixed && line.hasOverdueBill -> colors.despesa
        isFixed -> colors.primary
        else -> stateTint
    }

    val statusText = when {
        isPaidFixed && isAllCreditFixed -> "Fatura paga"
        isPaidFixed -> "Pago"
        isFixed && line.hasOverdueBill -> "Atrasada"
        isPendingOnlyOnInvoice -> "Na fatura"
        isFixed && line.bills > 1 -> "${line.billsPaid} de ${line.bills} pagas"
        isFixed -> "A pagar"
        isUnbudgeted -> "Sem teto"
        isGoalAchieved -> "Meta batida!"
        isGoal && line.plannedCents <= 0L -> "Sem meta mensal"
        isGoal -> "$pct% aportado"
        line.status == BudgetStatus.OVER -> {
            val diff = MoneyUtil.fromCents((line.spentCents - line.plannedCents).coerceAtLeast(0L))
            "+${MoneyUtil.formatBrl(diff, hideValues)} acima"
        }
        line.status == BudgetStatus.NEAR_LIMIT -> "No limite"
        else -> "$pct% usado"
    }

    val displayStatusText = if (
        hideValues &&
        !isPaidFixed &&
        !isGoalAchieved &&
        !isFixed &&
        !isUnbudgeted &&
        line.status != BudgetStatus.NEAR_LIMIT
    ) {
        "••%"
    } else {
        statusText
    }

    val statusIcon = when {
        isPaidFixed || isGoalAchieved -> BudgetStatusIcons.Pago
        isFixed && line.hasOverdueBill -> BudgetStatusIcons.Acima
        isFixed || isGoal -> null
        isUnbudgeted -> BudgetStatusIcons.Info
        line.status == BudgetStatus.OVER -> BudgetStatusIcons.Acima
        line.status == BudgetStatus.NEAR_LIMIT -> BudgetStatusIcons.NoLimite
        else -> null
    }

    val spentFormatted = MoneyUtil.formatBrl(MoneyUtil.fromCents(line.spentCents), hideValues)
    val plannedFormatted = MoneyUtil.formatBrl(MoneyUtil.fromCents(line.plannedCents), hideValues)
    val leftLabel = when {
        isGoal -> "Aportado: $spentFormatted"
        !isFixed && !isUnbudgeted && line.status == BudgetStatus.NEAR_LIMIT && !hideValues -> "Gasto: $spentFormatted ($pct%)"
        else -> "Gasto: $spentFormatted"
    }
    val rightLabel = when {
        isUnbudgeted -> "Sem teto definido"
        isBelowFloor && line.floorCents != null -> {
            val floorStr = MoneyUtil.formatBrl(MoneyUtil.fromCents(line.floorCents), hideValues)
            "Previsto: $plannedFormatted (piso $floorStr)"
        }
        else -> "Previsto: $plannedFormatted"
    }

    val showOrcarAction = isUnbudgeted && line.spentCents > 0L && onBudgetCategoryClick != null
    val a11ySummary = "${line.label}: $displayStatusText, $leftLabel, $rightLabel"

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = a11ySummary
            },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryIconBadge(key = line.categoryKey)

            Text(
                text = line.label,
                style = typography.rowTitle,
                color = colors.tx,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (statusIcon != null) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = stateTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = displayStatusText,
                    style = typography.labelSemiBold,
                    color = stateTint
                )
            }
        }

        EditorialProgressBar(
            progress = ratio,
            fillColor = barFillColor,
            trackColor = colors.card2,
            height = 7.dp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = leftLabel,
                style = typography.labelMedium,
                color = colors.tx2
            )
            if (showOrcarAction) {
                TextButton(
                    onClick = { onBudgetCategoryClick(line.label) },
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Orçar",
                        style = typography.actionLink,
                        color = colors.alerta
                    )
                }
            } else {
                Text(
                    text = rightLabel,
                    style = typography.labelMedium,
                    color = if (isBelowFloor) colors.alerta else colors.tx2
                )
            }
        }
    }
}

@Composable
private fun LegacyCategoryProgressLine(
    item: CategoryBudgetProgress,
    hideValues: Boolean
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    val isFixed = item.layer == CategoryLayer.FIXED && item.billsCount > 0
    val isPaidFixed = isFixed && item.billsPaidCount >= item.billsCount
    val isGoalAchieved = item.isGoal && item.statusLevel == BudgetStatusLevel.GOAL_ACHIEVED

    val stateTint = when {
        isPaidFixed -> colors.tx2
        isGoalAchieved -> colors.receita
        item.isGoal -> colors.info
        item.statusLevel == BudgetStatusLevel.EXCEEDED -> colors.despesa
        item.statusLevel == BudgetStatusLevel.WARNING -> colors.alerta
        else -> colors.primary
    }

    val barFillColor = if (isPaidFixed) colors.ctl else stateTint

    val statusText = when {
        isPaidFixed -> "Pago"
        isFixed && item.billsCount > 1 -> "${item.billsPaidCount} de ${item.billsCount} pagas"
        isFixed -> "A pagar"
        isGoalAchieved -> "Meta batida!"
        item.isGoal -> "${item.usagePercentInt}% aportado"
        item.statusLevel == BudgetStatusLevel.EXCEEDED -> "+${MoneyUtil.formatBrl(item.exceededAmount, hideValues)} acima"
        item.statusLevel == BudgetStatusLevel.WARNING -> "No limite"
        else -> "${item.usagePercentInt}% usado"
    }

    val displayStatusText = if (
        hideValues &&
        !isPaidFixed &&
        !isGoalAchieved &&
        !isFixed &&
        item.statusLevel != BudgetStatusLevel.WARNING
    ) {
        "••%"
    } else {
        statusText
    }

    val statusIcon = when {
        isPaidFixed || isGoalAchieved -> BudgetStatusIcons.Pago
        isFixed || item.isGoal -> null
        item.statusLevel == BudgetStatusLevel.EXCEEDED -> BudgetStatusIcons.Acima
        item.statusLevel == BudgetStatusLevel.WARNING -> BudgetStatusIcons.NoLimite
        else -> null
    }

    val spentFormatted = MoneyUtil.formatBrl(item.spentOrSavedAmount, hideValues)
    val plannedFormatted = MoneyUtil.formatBrl(item.plannedAmount, hideValues)
    val leftLabel = when {
        item.isGoal -> "Aportado: $spentFormatted"
        !isFixed && item.statusLevel == BudgetStatusLevel.WARNING && !hideValues -> "Gasto: $spentFormatted (${item.usagePercentInt}%)"
        else -> "Gasto: $spentFormatted"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "${item.label}: $displayStatusText, $leftLabel de $plannedFormatted"
            },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryIconBadge(key = item.categoryKey)

            Text(
                text = item.label,
                style = typography.rowTitle,
                color = colors.tx,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (statusIcon != null) {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = null,
                        tint = stateTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = displayStatusText,
                    style = typography.labelSemiBold,
                    color = stateTint
                )
            }
        }

        EditorialProgressBar(
            progress = item.ratio,
            fillColor = barFillColor,
            trackColor = colors.card2,
            height = 7.dp
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = leftLabel,
                style = typography.labelMedium,
                color = colors.tx2
            )
            Text(
                text = "Previsto: $plannedFormatted",
                style = typography.labelMedium,
                color = colors.tx2
            )
        }
    }
}

@Composable
fun HomeTopBar(
    monthTitle: String,
    hideValues: Boolean,
    onPreviousMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onToggleHideValues: () -> Unit,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
    monthKey: YearMonth? = null,
    showJumpToToday: Boolean = false,
    onJumpToToday: (() -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val pillShadow = if (!colors.isDark) {
        Modifier.shadow(
            elevation = 4.dp,
            shape = CircleShape,
            ambientColor = colors.cardShadowTint.copy(alpha = 0.08f),
            spotColor = colors.cardShadowTint.copy(alpha = 0.08f)
        )
    } else {
        Modifier
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colors.bg
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .then(pillShadow),
                shape = CircleShape,
                color = colors.card,
                border = BorderStroke(1.dp, colors.line.copy(alpha = 0.9f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 2.dp, vertical = 1.dp)
                ) {
                    IconButton(
                        onClick = onPreviousMonth,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronLeft,
                            contentDescription = "Mês anterior",
                            tint = colors.tx2,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    val canJumpToToday = showJumpToToday && onJumpToToday != null
                    val monthClickMod = if (canJumpToToday) {
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onJumpToToday() }
                            .semantics {
                                contentDescription = "$monthTitle. Toque para voltar ao mês atual"
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    } else {
                        Modifier.padding(horizontal = 2.dp)
                    }
                    AnimatedContent(
                        targetState = monthKey to monthTitle,
                        transitionSpec = {
                            val prevYm = initialState.first
                            val nextYm = targetState.first
                            val anim = when {
                                prevYm != null && nextYm != null && nextYm.isAfter(prevYm) ->
                                    (slideInHorizontally(tween(200)) { it / 3 } + fadeIn(tween(180))) togetherWith
                                        (slideOutHorizontally(tween(160)) { -it / 3 } + fadeOut(tween(140)))
                                prevYm != null && nextYm != null && nextYm.isBefore(prevYm) ->
                                    (slideInHorizontally(tween(200)) { -it / 3 } + fadeIn(tween(180))) togetherWith
                                        (slideOutHorizontally(tween(160)) { it / 3 } + fadeOut(tween(140)))
                                else ->
                                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                            }
                            anim.using(SizeTransform(clip = true))
                        },
                        label = "home_top_bar_month"
                    ) { (_, title) ->
                        Column(
                            modifier = monthClickMod,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = title,
                                style = typography.screenTitle.copy(fontSize = 15.sp),
                                color = colors.tx,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (canJumpToToday) {
                                Text(
                                    text = "Toque p/ hoje",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = onNextMonth,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = "Próximo mês",
                            tint = colors.tx2,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.width(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    modifier = pillShadow,
                    shape = CircleShape,
                    color = if (hideValues) colors.primaryContainer else colors.card,
                    border = BorderStroke(
                        1.dp,
                        if (hideValues) colors.primary.copy(alpha = 0.35f) else colors.line.copy(alpha = 0.9f)
                    )
                ) {
                    IconButton(
                        onClick = onToggleHideValues,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = if (hideValues) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                            contentDescription = if (hideValues) "Mostrar valores" else "Ocultar valores",
                            tint = if (hideValues) colors.onPrimaryContainer else colors.tx2,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Surface(
                    modifier = pillShadow,
                    shape = CircleShape,
                    color = colors.card,
                    border = BorderStroke(1.dp, colors.line.copy(alpha = 0.9f))
                ) {
                    IconButton(
                        onClick = onSettingsClick,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Settings,
                            contentDescription = "Configurações",
                            tint = colors.tx2,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

internal fun formatHeroCurrencyParts(amount: BigDecimal): Pair<String, String> {
    val isNegative = amount.compareTo(MoneyUtil.ZERO) < 0
    val prefix = if (isNegative) "-R$ " else "R$ "
    val numeric = MoneyUtil.formatNumericOnly(amount.abs())
    return prefix to numeric
}

internal fun computeCommittedProgress(
    totalIncome: BigDecimal,
    totalExpenses: BigDecimal
): Pair<Float, Int?> {
    val incomeCents = MoneyUtil.toCents(totalIncome).coerceAtLeast(0L)
    val expenseCents = MoneyUtil.toCents(totalExpenses).coerceAtLeast(0L)
    if (incomeCents <= 0L) {
        return if (expenseCents > 0L) 1f to null else 0f to 0
    }
    val pct = java.math.BigInteger.valueOf(expenseCents)
        .multiply(java.math.BigInteger.valueOf(100L))
        .add(java.math.BigInteger.valueOf(incomeCents / 2L))
        .divide(java.math.BigInteger.valueOf(incomeCents))
        .toInt()
        .coerceAtLeast(0)
    val barRatio = (expenseCents.toDouble() / incomeCents.toDouble()).toFloat().coerceIn(0f, 1f)
    return barRatio to pct
}

@Composable
private fun HeroBalanceCard(
    totalIncome: BigDecimal,
    totalExpenses: BigDecimal,
    realizedBalance: BigDecimal?,
    hideValues: Boolean,
    onReconcileBalanceClick: (() -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val saldoPrevisto = totalIncome - totalExpenses

    val (committedRatio, committedPct) = computeCommittedProgress(totalIncome, totalExpenses)
    val isOverIncome = (committedPct != null && committedPct > 100) || (committedPct == null && totalExpenses > MoneyUtil.ZERO)
    // FIX-05: garante contraste >= 3:1 sobre colors.hero em todos os 5 temas (claro, escuro e especiais)
    val heroIsDark = colors.hero.luminance() < 0.35f
    val heroAlertColor = if (heroIsDark) Color(0xFFF6C75A) else colors.alerta
    val heroDangerColor = if (heroIsDark) Color(0xFFFF8AA0) else colors.despesa
    val heroGoodColor = if (heroIsDark) Color(0xFF6AE8B0) else colors.receita
    val isDeficit = saldoPrevisto.compareTo(MoneyUtil.ZERO) < 0
    val targetHeroStart = if (isDeficit) {
        if (heroIsDark) lerp(colors.heroGradientStart, Color(0xFF1E1B20), 0.50f)
        else lerp(colors.heroGradientStart, Color(0xFFE7D4D8), 0.22f)
    } else {
        colors.heroGradientStart
    }
    val targetHeroEnd = if (isDeficit) {
        if (heroIsDark) lerp(colors.heroGradientEnd, Color(0xFF2E1E24), 0.58f)
        else lerp(colors.heroGradientEnd, Color(0xFFDDC5CA), 0.22f)
    } else {
        colors.heroGradientEnd
    }
    val targetHeroGlow = if (isDeficit) {
        if (heroIsDark) heroDangerColor.copy(alpha = 0.16f)
        else colors.despesa.copy(alpha = 0.12f)
    } else {
        colors.heroGlow
    }
    val animatedHeroStart by animateColorAsState(targetHeroStart, tween(320), label = "hero_grad_start")
    val animatedHeroEnd by animateColorAsState(targetHeroEnd, tween(320), label = "hero_grad_end")
    val animatedHeroGlow by animateColorAsState(targetHeroGlow, tween(320), label = "hero_glow")
    val alertThreshold = NEAR_LIMIT_PERCENT / 100f
    val heroProgressColor = when {
        isOverIncome -> heroDangerColor
        committedRatio >= alertThreshold -> heroAlertColor
        else -> colors.onHero
    }
    val heroShape = RoundedCornerShape(26.dp)
    val heroShadow = Modifier.shadow(
        elevation = if (colors.isDark) 10.dp else 14.dp,
        shape = heroShape,
        ambientColor = colors.hero.copy(alpha = if (colors.isDark) 0.45f else 0.25f),
        spotColor = colors.hero.copy(alpha = if (colors.isDark) 0.45f else 0.25f)
    )

    val statusBadgeText = when {
        hideValues -> "Privado"
        totalIncome <= MoneyUtil.ZERO && totalExpenses <= MoneyUtil.ZERO -> "Novo ciclo"
        totalIncome <= MoneyUtil.ZERO && totalExpenses > MoneyUtil.ZERO -> "Sem receita lançada"
        isOverIncome -> "Acima da renda"
        committedRatio >= alertThreshold -> "Atenção ao limite"
        else -> "Em equilíbrio"
    }
    val statusBadgeColor = when {
        hideValues -> colors.onHero2
        totalIncome <= MoneyUtil.ZERO && totalExpenses <= MoneyUtil.ZERO -> colors.onHero2
        totalIncome <= MoneyUtil.ZERO && totalExpenses > MoneyUtil.ZERO -> heroAlertColor
        isOverIncome -> heroDangerColor
        committedRatio >= alertThreshold -> heroAlertColor
        else -> heroGoodColor
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .then(heroShadow),
        shape = heroShape,
        color = colors.hero,
        border = BorderStroke(
            width = 1.dp,
            color = if (heroIsDark) Color.White.copy(alpha = 0.12f) else colors.onHero.copy(alpha = 0.12f)
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(animatedHeroStart, animatedHeroEnd),
                        start = Offset.Zero,
                        end = Offset(900f, 650f)
                    )
                )
        ) {
            // Brilho radial editorial + emblema geométrico sutil da bússola "Norte"
            Canvas(modifier = Modifier.matchParentSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(animatedHeroGlow, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.15f),
                        radius = size.width * 0.62f
                    ),
                    radius = size.width * 0.62f,
                    center = Offset(size.width * 0.88f, size.height * 0.15f)
                )

                val cx = size.width - 52.dp.toPx()
                val cy = (size.height * 0.43f).coerceAtLeast(78.dp.toPx())
                val rOuter = 34.dp.toPx()
                val rInner = 7.5.dp.toPx()
                val emblemTint = colors.onHero.copy(alpha = 0.08f)

                drawCircle(
                    color = emblemTint,
                    radius = rOuter,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.2.dp.toPx())
                )
                drawCircle(
                    color = emblemTint,
                    radius = rOuter * 0.58f,
                    center = Offset(cx, cy),
                    style = Stroke(width = 0.9.dp.toPx())
                )
                val northStar = Path().apply {
                    moveTo(cx, cy - rOuter * 0.92f)
                    lineTo(cx + rInner, cy - rInner)
                    lineTo(cx + rOuter * 0.92f, cy)
                    lineTo(cx + rInner, cy + rInner)
                    lineTo(cx, cy + rOuter * 0.92f)
                    lineTo(cx - rInner, cy + rInner)
                    lineTo(cx - rOuter * 0.92f, cy)
                    lineTo(cx - rInner, cy - rInner)
                    close()
                }
                drawPath(path = northStar, color = emblemTint)
            }

            Column(
                modifier = Modifier.padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Saldo previsto do mês",
                            style = typography.meta.copy(fontWeight = FontWeight.Medium),
                            color = colors.onHero2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = CircleShape,
                            color = colors.heroCellBg,
                            border = BorderStroke(
                                1.dp,
                                if (heroIsDark) Color.White.copy(alpha = 0.12f) else colors.onHero.copy(alpha = 0.10f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(statusBadgeColor)
                                )
                                Text(
                                    text = statusBadgeText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onHero,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = hideValues to saldoPrevisto,
                        contentKey = { (hidden, amount) ->
                            if (hidden) "hidden" else MoneyUtil.toCents(amount)
                        },
                        transitionSpec = {
                            (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 5 }) togetherWith
                                (fadeOut(tween(140)) + slideOutVertically(tween(140)) { -it / 5 })
                        },
                        label = "hero_balance_value"
                    ) { (hidden, amount) ->
                        if (hidden) {
                            Text(
                                text = "R$ •••••",
                                style = typography.heroNumber,
                                color = colors.onHero,
                                maxLines = 1,
                                softWrap = false
                            )
                        } else {
                            val (rawPrefix, numericPart) = formatHeroCurrencyParts(amount)
                            val isNeg = rawPrefix.startsWith("-")
                            val fontScale = LocalDensity.current.fontScale
                            val baseHeroSize = typography.heroNumber.fontSize
                            val minHeroSize = 20.sp
                            var heroFontSize by remember(numericPart, fontScale, baseHeroSize) {
                                mutableStateOf(baseHeroSize)
                            }
                            val ratio = (heroFontSize.value / baseHeroSize.value.coerceAtLeast(1f)).coerceIn(0.5f, 1f)
                            val prefixFontSize = (typography.heroCurrency.fontSize.value * ratio).sp
                            val prefixBottomPad = (7f * ratio).dp

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Bottom
                            ) {
                                if (isNeg) {
                                    Text(
                                        text = "−",
                                        style = typography.heroNumber.copy(
                                            fontSize = (heroFontSize.value * 0.78f).sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = heroDangerColor,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(end = 5.dp, bottom = (3f * ratio).dp)
                                    )
                                    Text(
                                        text = "R$ ",
                                        style = typography.heroCurrency.copy(fontSize = prefixFontSize),
                                        color = colors.onHero2,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(bottom = prefixBottomPad)
                                    )
                                } else {
                                    Text(
                                        text = rawPrefix,
                                        style = typography.heroCurrency.copy(fontSize = prefixFontSize),
                                        color = colors.onHero2,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.padding(bottom = prefixBottomPad)
                                    )
                                }
                                Text(
                                    text = numericPart,
                                    style = typography.heroNumber.copy(
                                        fontSize = heroFontSize,
                                        lineHeight = (heroFontSize.value * 1.08f).sp
                                    ),
                                    color = colors.onHero,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                    onTextLayout = { result ->
                                        if (result.hasVisualOverflow && heroFontSize.value > minHeroSize.value + 0.5f) {
                                            val nextVal = (heroFontSize.value * 0.88f).coerceAtLeast(minHeroSize.value)
                                            if (nextVal < heroFontSize.value) {
                                                heroFontSize = nextVal.sp
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    if (realizedBalance != null) {
                        val realizedTint = if (realizedBalance >= MoneyUtil.ZERO) heroGoodColor else heroAlertColor
                        val pillBorder = BorderStroke(
                            1.dp,
                            if (heroIsDark) Color.White.copy(alpha = 0.10f) else colors.onHero.copy(alpha = 0.08f)
                        )
                        val pillContent: @Composable () -> Unit = {
                            Row(
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AccountBalanceWallet,
                                    contentDescription = null,
                                    tint = realizedTint,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Em conta (realizado): ${MoneyUtil.formatBrl(realizedBalance, hideValues)}",
                                    style = typography.labelSemiBold,
                                    color = colors.onHero,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (onReconcileBalanceClick != null) {
                                    Icon(
                                        imageVector = Icons.Filled.Edit,
                                        contentDescription = "Ajustar saldo em conta",
                                        tint = colors.onHero2,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                        if (onReconcileBalanceClick != null) {
                            Surface(
                                onClick = onReconcileBalanceClick,
                                shape = CircleShape,
                                color = colors.heroCellBg,
                                border = pillBorder,
                                content = pillContent
                            )
                        } else {
                            Surface(
                                shape = CircleShape,
                                color = colors.heroCellBg,
                                border = pillBorder,
                                content = pillContent
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Comprometido da renda",
                            style = typography.labelMedium,
                            color = colors.onHero2
                        )
                        Text(
                            text = when {
                                hideValues -> "••%"
                                committedPct == null -> "Sem receita"
                                else -> "$committedPct%"
                            },
                            style = typography.labelSemiBold,
                            color = colors.onHero
                        )
                    }
                    EditorialProgressBar(
                        progress = committedRatio,
                        fillColor = heroProgressColor,
                        trackColor = colors.heroTrack,
                        height = 8.dp
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val cellBorder = BorderStroke(
                        1.dp,
                        if (heroIsDark) Color.White.copy(alpha = 0.09f) else colors.onHero.copy(alpha = 0.08f)
                    )
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(18.dp),
                        color = colors.heroCellBg,
                        border = cellBorder
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(heroGoodColor.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowDownward,
                                    contentDescription = null,
                                    tint = heroGoodColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "Entradas",
                                    style = typography.labelMedium,
                                    color = colors.onHero2,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                TnumText(
                                    text = MoneyUtil.formatBrl(totalIncome, hideValues),
                                    fontSize = typography.heroCellValue.fontSize,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onHero,
                                    autoResizeMinFontSize = 11.sp
                                )
                            }
                        }
                    }

                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(18.dp),
                        color = colors.heroCellBg,
                        border = cellBorder
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(heroDangerColor.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ArrowUpward,
                                    contentDescription = null,
                                    tint = heroDangerColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "Saídas",
                                    style = typography.labelMedium,
                                    color = colors.onHero2,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                TnumText(
                                    text = MoneyUtil.formatBrl(totalExpenses, hideValues),
                                    fontSize = typography.heroCellValue.fontSize,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.onHero,
                                    autoResizeMinFontSize = 11.sp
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
private fun EmptyHomeCard(
    isMensalUnico: Boolean,
    onRegisterSalaryClick: () -> Unit,
    onNewEntryClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    CleanCard(cornerRadius = 22.dp, contentPadding = 20.dp) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(colors.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Explore,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = "Nenhum lançamento neste mês",
                    style = typography.emptyTitle,
                    color = colors.tx
                )
            }
            Text(
                text = if (isMensalUnico) {
                    "Registre seu salário mensal ou adicione seu primeiro gasto para acompanhar o saldo previsto."
                } else {
                    "Registre seu salário quinzenal ou adicione seu primeiro gasto para acompanhar o saldo previsto."
                },
                style = typography.meta,
                color = colors.tx2
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRegisterSalaryClick,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Registrar salário", style = typography.actionLink)
                }
                OutlinedButton(
                    onClick = onNewEntryClick,
                    shape = CircleShape,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Novo gasto", style = typography.actionLink, color = colors.tx)
                }
            }
        }
    }
}

@Composable
private fun SalaryShortcutCard(
    isMensalUnico: Boolean,
    onRegisterSalaryClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val shape = RoundedCornerShape(22.dp)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        color = colors.card,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CategoryIconBadge(key = CategoryKey.RECEITA)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Nenhuma receita registrada",
                        style = typography.rowTitle,
                        color = colors.tx
                    )
                    Text(
                        text = if (isMensalUnico) {
                            "Registre seu salário mensal para acompanhar o saldo livre."
                        } else {
                            "Registre seu salário quinzenal para acompanhar o saldo livre."
                        },
                        style = typography.meta,
                        color = colors.tx2
                    )
                }
            }

            Button(
                onClick = onRegisterSalaryClick,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Registrar salário", style = typography.actionLink)
            }
        }
    }
}

@Composable
private fun QuinzenasSection(
    quinzenas: List<QuinzenaUi>,
    hideValues: Boolean,
    selectedIndex: Int? = null,
    onQuinzenaClick: ((Int) -> Unit)? = null
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    val fontScale = LocalDensity.current.fontScale
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        quinzenas.forEachIndexed { idx, q ->
            val shape = RoundedCornerShape(22.dp)
            val isHighlighted = selectedIndex == idx || (selectedIndex == null && q.isCurrent)
            val cardShadow = if (!colors.isDark) {
                Modifier.shadow(
                    elevation = if (isHighlighted) 8.dp else 4.dp,
                    shape = shape,
                    ambientColor = colors.cardShadowTint.copy(alpha = if (isHighlighted) 0.12f else 0.06f),
                    spotColor = colors.cardShadowTint.copy(alpha = if (isHighlighted) 0.12f else 0.06f)
                )
            } else {
                Modifier
            }
            val clickMod = if (onQuinzenaClick != null) {
                Modifier
                    .clip(shape)
                    .clickable { onQuinzenaClick(idx) }
            } else {
                Modifier
            }
            var qTitleSize by remember(q.title, fontScale) { mutableStateOf(typography.quinzenaTitle.fontSize) }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(cardShadow)
                    .then(clickMod),
                shape = shape,
                color = colors.card,
                border = BorderStroke(
                    width = if (isHighlighted) 1.5.dp else 1.dp,
                    color = if (isHighlighted) colors.primary.copy(alpha = 0.75f) else colors.line.copy(alpha = 0.85f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = q.title,
                            style = typography.quinzenaTitle.copy(fontSize = qTitleSize),
                            color = colors.tx,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                            onTextLayout = { res ->
                                if (res.hasVisualOverflow && qTitleSize.value > 11.2f) {
                                    qTitleSize = (qTitleSize.value * 0.90f).coerceAtLeast(11f).sp
                                }
                            }
                        )
                        EditorialPillBadge(
                            text = q.statusTag,
                            containerColor = if (q.isCurrent) colors.primaryContainer else colors.card2,
                            contentColor = if (q.isCurrent) colors.onPrimaryContainer else colors.tx2
                        )
                    }

                    Text(
                        text = q.subtitle,
                        style = typography.labelMedium,
                        color = colors.tx2,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (q.hasBudgetPlan && q.hasVariableBudget && (q.variableLimit > MoneyUtil.ZERO || q.variableSpent > MoneyUtil.ZERO)) {
                        val isOverQuinz = q.variableRemaining < MoneyUtil.ZERO
                        val quinzAlertThreshold = NEAR_LIMIT_PERCENT / 100f
                        val quinzBarColor = when {
                            isOverQuinz -> colors.despesa
                            q.progress >= quinzAlertThreshold -> colors.alerta
                            else -> colors.primary
                        }
                        val headlineLabel = when {
                            isOverQuinz -> "Excedido"
                            q.isClosed && q.variableRemaining > MoneyUtil.ZERO -> "Economizado"
                            q.isClosed -> "No limite"
                            else -> "Livre p/ gastar"
                        }
                        val headlineValueText = when {
                            isOverQuinz -> MoneyUtil.formatBrl(q.variableRemaining.abs(), hideValues)
                            q.isClosed && q.variableRemaining > MoneyUtil.ZERO && !hideValues ->
                                "+${MoneyUtil.formatBrl(q.variableRemaining, false)}"
                            else -> MoneyUtil.formatBrl(q.variableRemaining, hideValues)
                        }
                        val headlineColor = when {
                            isOverQuinz -> colors.despesa
                            q.isClosed && q.variableRemaining > MoneyUtil.ZERO -> colors.receita
                            else -> colors.tx
                        }

                        Text(
                            text = headlineLabel,
                            style = typography.labelMedium,
                            color = if (isOverQuinz) colors.despesa else colors.tx2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        TnumText(
                            text = headlineValueText,
                            fontSize = typography.quinzenaValue.fontSize,
                            fontWeight = FontWeight.Bold,
                            color = headlineColor,
                            autoResizeMinFontSize = 14.sp
                        )
                        EditorialProgressBar(
                            progress = q.progress,
                            fillColor = quinzBarColor,
                            trackColor = colors.card2,
                            height = 6.dp
                        )
                        TnumText(
                            text = "${MoneyUtil.formatBrl(q.variableSpent, hideValues)} / ${MoneyUtil.formatBrl(q.variableLimit, hideValues)}",
                            fontSize = 11.5.sp,
                            color = colors.tx2,
                            autoResizeMinFontSize = 9.sp
                        )
                        val footerText = when {
                            q.isClosed && q.variableRemaining > MoneyUtil.ZERO -> "Somado à 2ª quinz."
                            q.isClosed && isOverQuinz -> "Abatido da 2ª quinz."
                            q.isClosed -> "Quinzena concluída"
                            q.isCurrent && !isOverQuinz && q.dailyRecommended > MoneyUtil.ZERO ->
                                "Até ${MoneyUtil.formatBrl(q.dailyRecommended, hideValues)}/dia"
                            isOverQuinz -> "Acima do teto"
                            else -> "Fixas: ${MoneyUtil.formatBrl(q.fixedPlanned, hideValues)}"
                        }
                        val footerColor = when {
                            q.isClosed && q.variableRemaining > MoneyUtil.ZERO -> colors.receita
                            isOverQuinz -> colors.despesa
                            q.isCurrent && q.dailyRecommended > MoneyUtil.ZERO -> colors.primary
                            else -> colors.tx2
                        }
                        TnumText(
                            text = footerText,
                            fontSize = 11.5.sp,
                            fontWeight = if (q.isCurrent || q.isClosed) FontWeight.SemiBold else FontWeight.Medium,
                            color = footerColor,
                            autoResizeMinFontSize = 9.sp
                        )
                    } else if (q.hasBudgetPlan) {
                        val netCash = q.projectedCashBalance
                        val nonFixedOutflow = (q.cashOutflowPlanned - q.nonCreditFixedPlanned).max(MoneyUtil.ZERO)
                        val usesConfiguredSalaryFallback = q.incomeRealized <= MoneyUtil.ZERO && q.totalIncome > MoneyUtil.ZERO
                        Text(
                            text = when {
                                nonFixedOutflow > MoneyUtil.ZERO && usesConfiguredSalaryFallback -> "Previsto c/ salário"
                                nonFixedOutflow > MoneyUtil.ZERO -> "Saldo previsto"
                                usesConfiguredSalaryFallback -> "Salário previsto"
                                else -> "Após contas fixas"
                            },
                            style = typography.labelMedium,
                            color = colors.tx2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = MoneyUtil.formatBrl(netCash, hideValues),
                            style = typography.quinzenaValue,
                            color = if (netCash >= MoneyUtil.ZERO) colors.tx else colors.despesa,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Fixas: ${MoneyUtil.formatBrl(q.nonCreditFixedPlanned, hideValues)}",
                            style = typography.labelMedium,
                            color = colors.tx2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (nonFixedOutflow > MoneyUtil.ZERO) {
                            Text(
                                text = "Saídas: ${MoneyUtil.formatBrl(nonFixedOutflow, hideValues)}",
                                style = typography.labelMedium,
                                color = colors.tx2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Text(
                            text = MoneyUtil.formatBrl(q.balance, hideValues),
                            style = typography.quinzenaValue,
                            color = if (q.balance >= MoneyUtil.ZERO) colors.tx else colors.despesa,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = "Gastos: ${MoneyUtil.formatBrl(q.spent, hideValues)}",
                            style = typography.labelMedium,
                            color = colors.tx2,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UpcomingBillsCard(
    bills: List<UpcomingBillUi>,
    totalCount: Int,
    totalAmount: BigDecimal,
    hideValues: Boolean,
    onTogglePaid: (String) -> Unit,
    onSeeAllClick: () -> Unit,
    paidCount: Int = 0,
    pendingTotal: BigDecimal = totalAmount,
    onCreditBillClick: (String) -> Unit = { onSeeAllClick() }
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val headerSubtitle = when {
        totalCount > 0 && paidCount >= totalCount ->
            "Todas as $totalCount pagas · Total ${MoneyUtil.formatBrl(totalAmount, hideValues)}"
        totalCount > 0 ->
            "$paidCount de $totalCount pagas · Faltam ${MoneyUtil.formatBrl(pendingTotal, hideValues)}"
        else ->
            "Total mensal: ${MoneyUtil.formatBrl(totalAmount, hideValues)}"
    }

    CleanCard(cornerRadius = 22.dp, contentPadding = 18.dp) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Contas fixas ($totalCount)",
                        style = typography.sectionTitle,
                        color = colors.tx
                    )
                    Text(
                        text = headerSubtitle,
                        style = typography.labelMedium,
                        color = colors.tx2
                    )
                }
                Surface(
                    onClick = onSeeAllClick,
                    shape = CircleShape,
                    color = colors.card2,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Gerenciar",
                            style = typography.actionLink,
                            color = colors.primary
                        )
                    }
                }
            }

            if (bills.isEmpty()) {
                Text(
                    text = "Nenhuma conta fixa cadastrada.",
                    style = typography.meta,
                    color = colors.tx2
                )
            } else {
                val visibleBills = bills.take(5)
                visibleBills.forEachIndexed { idx, bill ->
                    if (idx > 0) {
                        HorizontalDivider(color = colors.line.copy(alpha = 0.6f))
                    }
                    val rowAction: () -> Unit = if (bill.isOnCreditInvoice) {
                        { onCreditBillClick(bill.id) }
                    } else {
                        { onTogglePaid(bill.id) }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = rowAction),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CategoryIconBadge(key = bill.categoryKey)
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = bill.name,
                                style = typography.rowTitle,
                                color = colors.tx,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = when {
                                        bill.isOnCreditInvoice && !bill.cardName.isNullOrBlank() ->
                                            "Fat. ${bill.cardName} (dia ${bill.dueDay})"
                                        bill.isOnCreditInvoice ->
                                            "Fat. dia ${bill.dueDay}"
                                        else ->
                                            "Dia ${bill.dueDay} · ${bill.paymentMethod}"
                                    },
                                    style = typography.labelMedium,
                                    color = colors.tx2,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                                val statusText = when {
                                    bill.isOnCreditInvoice && bill.isPaid -> "Fatura paga"
                                    bill.isOnCreditInvoice -> "Na fatura"
                                    bill.isPaid -> "Pago"
                                    bill.daysUntilDue < 0 -> "Atrasada"
                                    bill.daysUntilDue == 0 -> "Hoje"
                                    else -> "Em ${bill.daysUntilDue}d"
                                }
                                val statusBg = when {
                                    bill.isPaid -> colors.receitaTint
                                    bill.isOnCreditInvoice -> colors.alertaBg
                                    bill.daysUntilDue < 0 -> colors.despesa.copy(alpha = 0.14f)
                                    else -> colors.alertaBg
                                }
                                val statusFg = when {
                                    bill.isPaid -> colors.receita
                                    bill.isOnCreditInvoice -> colors.alerta
                                    bill.daysUntilDue < 0 -> colors.despesa
                                    else -> colors.alerta
                                }
                                EditorialPillBadge(
                                    text = statusText,
                                    containerColor = statusBg,
                                    contentColor = statusFg,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                            }
                        }

                        Text(
                            text = MoneyUtil.formatBrl(bill.amount, hideValues),
                            style = typography.listValue,
                            color = colors.tx,
                            maxLines = 1,
                            softWrap = false
                        )

                        if (bill.isOnCreditInvoice) {
                            IconButton(
                                onClick = { onCreditBillClick(bill.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (bill.isPaid) Icons.Filled.CheckCircle else Icons.Filled.CreditCard,
                                    contentDescription = "Abrir fatura do cartão",
                                    tint = if (bill.isPaid) colors.receita else colors.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else {
                            IconButton(
                                onClick = { onTogglePaid(bill.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    imageVector = if (bill.isPaid) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                                    contentDescription = "Alternar pagamento",
                                    tint = if (bill.isPaid) colors.receita else colors.ctl,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }
                if (bills.size > 5) {
                    HorizontalDivider(color = colors.line.copy(alpha = 0.6f))
                    TextButton(
                        onClick = onSeeAllClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Ver todas as $totalCount contas fixas",
                            style = typography.actionLink,
                            color = colors.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GoalsCard(
    goals: List<GoalUi>,
    hideValues: Boolean,
    onSeeAllClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    CleanCard(cornerRadius = 22.dp, contentPadding = 18.dp) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Metas e acordos",
                    style = typography.sectionTitle,
                    color = colors.tx
                )
                Surface(
                    onClick = onSeeAllClick,
                    shape = CircleShape,
                    color = colors.card2,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Ver todas",
                            style = typography.actionLink,
                            color = colors.primary
                        )
                    }
                }
            }

            goals.forEachIndexed { idx, goal ->
                if (idx > 0) {
                    HorizontalDivider(color = colors.line.copy(alpha = 0.55f))
                }
                val pct = if (goal.targetAmount > MoneyUtil.ZERO) {
                    (goal.savedAmount.toFloat() / goal.targetAmount.toFloat()).coerceIn(0f, 1f)
                } else 0f
                val barColor = when (goal.barRole) {
                    GoalBarRole.PRIMARY -> colors.primary
                    GoalBarRole.INFO -> colors.info
                    GoalBarRole.ALERTA -> colors.alerta
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSeeAllClick() }
                        .padding(vertical = 2.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = goal.name,
                            style = typography.rowTitle,
                            color = colors.tx,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        EditorialPillBadge(
                            text = if (hideValues) "••%" else "${goal.percentageInt}%",
                            containerColor = barColor.copy(alpha = 0.14f),
                            contentColor = barColor
                        )
                    }
                    EditorialProgressBar(
                        progress = pct,
                        fillColor = barColor,
                        trackColor = colors.card2,
                        height = 7.dp
                    )
                    Text(
                        text = "${MoneyUtil.formatBrl(goal.savedAmount, hideValues)} ${if (goal.isDebt) "quitados" else "guardados"} de ${MoneyUtil.formatBrl(goal.targetAmount, hideValues)}",
                        style = typography.labelMedium,
                        color = colors.tx2
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecentEntriesCard(
    entries: List<RecentEntryUi>,
    hideValues: Boolean,
    onSeeAllClick: () -> Unit,
    onEntryClick: (String) -> Unit = { onSeeAllClick() }
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    CleanCard(cornerRadius = 22.dp, contentPadding = 18.dp) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Últimos lançamentos",
                    style = typography.sectionTitle,
                    color = colors.tx
                )
                Surface(
                    onClick = onSeeAllClick,
                    shape = CircleShape,
                    color = colors.card2,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = "Ver todos",
                            style = typography.actionLink,
                            color = colors.primary
                        )
                    }
                }
            }

            if (entries.isEmpty()) {
                Text(
                    text = "Nenhum lançamento recente neste mês.",
                    style = typography.meta,
                    color = colors.tx2
                )
            } else {
                entries.forEachIndexed { idx, entry ->
                    if (idx > 0) {
                        HorizontalDivider(color = colors.line.copy(alpha = 0.6f))
                    }
                    val prefix = if (entry.isIncome) "+ " else "- "

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onEntryClick(entry.id) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CategoryIconBadge(
                            key = if (entry.isIncome) CategoryKey.RECEITA else entry.categoryKey
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = entry.title,
                                style = typography.rowTitle,
                                color = colors.tx,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            FlowRow(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = entry.meta,
                                    style = typography.labelMedium,
                                    color = colors.tx2,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                )
                                if (!entry.statusBadge.isNullOrBlank()) {
                                    EditorialPillBadge(
                                        text = entry.statusBadge,
                                        containerColor = colors.alertaBg,
                                        contentColor = colors.alerta,
                                        modifier = Modifier.align(Alignment.CenterVertically)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "$prefix${MoneyUtil.formatBrl(entry.amount, hideValues)}",
                            style = typography.listValue,
                            color = if (entry.isIncome) colors.receita else colors.despesa
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FinanceBottomBar(
    selectedIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current
    val fontScale = density.fontScale
    val compactNavLabel = configuration.screenWidthDp <= 380 || fontScale >= 1.15f
    var forceShortLancamentos by remember(configuration.screenWidthDp, fontScale) { mutableStateOf(false) }
    val lancamentosLabel = if (compactNavLabel || forceShortLancamentos) "Extrato" else "Lançamentos"

    val items = listOf(
        Triple("Início", Icons.Filled.Home, Icons.Outlined.Home),
        Triple(lancamentosLabel, Icons.AutoMirrored.Filled.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
        Triple("Crédito", Icons.Filled.CreditCard, Icons.Filled.CreditCard),
        Triple("Metas", Icons.Filled.Flag, Icons.Outlined.Flag),
        Triple("Relatórios", Icons.Filled.BarChart, Icons.Outlined.BarChart)
    )
    val dockShape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        colors.bg.copy(alpha = 0f),
                        colors.bg.copy(alpha = 0.88f),
                        colors.bg
                    )
                )
            )
            .navigationBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .shadow(
                    elevation = if (colors.isDark) 12.dp else 14.dp,
                    shape = dockShape,
                    ambientColor = colors.cardShadowTint.copy(alpha = if (colors.isDark) 0.45f else 0.14f),
                    spotColor = colors.cardShadowTint.copy(alpha = if (colors.isDark) 0.45f else 0.14f)
                ),
            shape = dockShape,
            color = colors.card,
            border = BorderStroke(
                width = 1.dp,
                color = if (colors.isDark) Color.White.copy(alpha = 0.09f) else colors.line.copy(alpha = 0.9f)
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, (label, filledIcon, outlinedIcon) ->
                    val selected = selectedIndex == index
                    val pillBg by animateColorAsState(
                        targetValue = if (selected) colors.primaryContainer else Color.Transparent,
                        animationSpec = tween(220),
                        label = "dock_bg_$index"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) colors.onPrimaryContainer else colors.tx2,
                        animationSpec = tween(220),
                        label = "dock_icon_$index"
                    )
                    val textColor by animateColorAsState(
                        targetValue = if (selected) colors.onPrimaryContainer else colors.tx2,
                        animationSpec = tween(220),
                        label = "dock_tx_$index"
                    )
                    var navLabelSize by remember(label, fontScale) {
                        mutableStateOf(if (fontScale >= 1.2f) 9.5.sp else 10.sp)
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(pillBg)
                            .selectable(
                                selected = selected,
                                role = Role.Tab,
                                onClick = { onTabSelected(index) }
                            )
                            .padding(horizontal = 2.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = if (selected) filledIcon else outlinedIcon,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = label,
                                fontSize = navLabelSize,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = textColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                onTextLayout = { result ->
                                    if (result.hasVisualOverflow) {
                                        if (index == 1 && label == "Lançamentos") {
                                            forceShortLancamentos = true
                                        } else if (navLabelSize.value > 7.8f) {
                                            navLabelSize = (navLabelSize.value * 0.90f).coerceAtLeast(7.6f).sp
                                        }
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FinanceFab(
    onClick: () -> Unit,
    expanded: Boolean = true,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val horizontalPad by animateDpAsState(
        targetValue = if (expanded) 20.dp else 17.dp,
        animationSpec = tween(220),
        label = "fab_h_pad"
    )
    Surface(
        onClick = onClick,
        modifier = modifier
            .padding(bottom = 2.dp)
            .shadow(
                elevation = 12.dp,
                shape = CircleShape,
                ambientColor = colors.primary.copy(alpha = 0.35f),
                spotColor = colors.primary.copy(alpha = 0.35f)
            ),
        shape = CircleShape,
        color = colors.primary,
        contentColor = colors.onPrimary,
        border = BorderStroke(1.dp, Color.White.copy(alpha = if (colors.isDark) 0.22f else 0.18f))
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 54.dp)
                .widthIn(min = 54.dp)
                .padding(horizontal = horizontalPad, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = if (expanded) null else "Lançar",
                modifier = Modifier.size(20.dp)
            )
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(tween(180)) + expandHorizontally(tween(220)),
                exit = fadeOut(tween(130)) + shrinkHorizontally(tween(200))
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Lançar",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.1).sp,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

private fun samplePreviewHomeState(): HomeUiState = HomeUiState(
    yearMonth = YearMonth.of(2026, 12),
    referenceDate = LocalDate.of(2026, 12, 18),
    hideValues = false,
    totalIncome = BigDecimal("4800.00"),
    totalExpenses = BigDecimal("2640.50"),
    fixedBillsCount = 4,
    fixedBillsTotal = BigDecimal("1850.00"),
    quinzenas = listOf(
        QuinzenaUi(
            title = "1ª Quinzena",
            statusTag = "Concluída",
            isCurrent = false,
            subtitle = "01 a 14 Dez",
            balance = BigDecimal("620.00"),
            spent = BigDecimal("1780.00"),
            totalIncome = BigDecimal("2400.00")
        ),
        QuinzenaUi(
            title = "2ª Quinzena",
            statusTag = "Atual",
            isCurrent = true,
            subtitle = "15 a 31 Dez",
            balance = BigDecimal("1539.50"),
            spent = BigDecimal("860.50"),
            totalIncome = BigDecimal("2400.00")
        )
    ),
    upcomingBills = listOf(
        UpcomingBillUi(
            id = "1",
            name = "Aluguel & Condomínio",
            dueDay = 10,
            paymentMethod = "Pix",
            amount = BigDecimal("1450.00"),
            daysUntilDue = -8,
            categoria = "Moradia",
            isPaid = true
        ),
        UpcomingBillUi(
            id = "2",
            name = "Internet Fibra",
            dueDay = 20,
            paymentMethod = "Boleto",
            amount = BigDecimal("129.90"),
            daysUntilDue = 2,
            categoria = "Assinaturas / Fixas",
            isPaid = false
        )
    ),
    goals = listOf(
        GoalUi(
            id = "g1",
            name = "Reserva de Emergência",
            savedAmount = BigDecimal("7200.00"),
            targetAmount = BigDecimal("10000.00"),
            barRole = GoalBarRole.PRIMARY
        ),
        GoalUi(
            id = "g2",
            name = "Viagem 2027",
            savedAmount = BigDecimal("2400.00"),
            targetAmount = BigDecimal("5000.00"),
            barRole = GoalBarRole.INFO
        )
    ),
    recentEntries = listOf(
        RecentEntryUi(
            id = "e1",
            title = "Supermercado",
            meta = "18 Dez • Alimentação • Pix",
            amount = BigDecimal("284.60"),
            isIncome = false,
            categoria = "Alimentação"
        ),
        RecentEntryUi(
            id = "e2",
            title = "Salário 2ª Quinzena",
            meta = "15 Dez • Salário • Pix",
            amount = BigDecimal("2400.00"),
            isIncome = true,
            categoria = "Salário"
        )
    )
)

private fun samplePreviewBudgetUi(): MonthlyBudgetUi = MonthlyBudgetUi(
    baseIncome = BigDecimal("4800.00"),
    fixedAmount = BigDecimal("1850.00"),
    dailyLimit = BigDecimal("1500.00"),
    dailySpent = BigDecimal("790.50"),
    goalAllocation = BigDecimal("800.00"),
    dailyAllowanceRemaining = BigDecimal("54.57")
)

@Preview(name = "1. Home - Escuro (Obsidian Midnight)", showBackground = true, widthDp = 412, heightDp = 1280)
@Composable
private fun HomeDarkPreview() {
    FinancasQuinzenalDesignTheme(darkTheme = true, themeMode = AppThemeMode.ESCURO) {
        HomeScreen(
            state = samplePreviewHomeState(),
            budgetInfo = samplePreviewBudgetUi(),
            realizedBalance = BigDecimal("2289.40"),
            onPreviousMonth = {},
            onNextMonth = {},
            onToggleHideValues = {},
            onSettingsClick = {},
            onToggleBillPaid = {},
            onNewEntryClick = {},
            onRegisterSalaryClick = {},
            onSeeAllBillsClick = {},
            onSeeAllGoalsClick = {},
            onSeeAllEntriesClick = {},
            onTabSelected = {}
        )
    }
}

@Preview(name = "2. Home - Claro (Alabaster & Deep Pine)", showBackground = true, widthDp = 412, heightDp = 1280)
@Composable
private fun HomeLightPreview() {
    FinancasQuinzenalDesignTheme(darkTheme = false, themeMode = AppThemeMode.CLARO) {
        HomeScreen(
            state = samplePreviewHomeState(),
            budgetInfo = samplePreviewBudgetUi(),
            realizedBalance = BigDecimal("2289.40"),
            onPreviousMonth = {},
            onNextMonth = {},
            onToggleHideValues = {},
            onSettingsClick = {},
            onToggleBillPaid = {},
            onNewEntryClick = {},
            onRegisterSalaryClick = {},
            onSeeAllBillsClick = {},
            onSeeAllGoalsClick = {},
            onSeeAllEntriesClick = {},
            onTabSelected = {}
        )
    }
}

@Preview(name = "3. Home - Fishmans", showBackground = true, widthDp = 412, heightDp = 960)
@Composable
private fun HomeFishmansPreview() {
    FinancasQuinzenalDesignTheme(darkTheme = false, themeMode = AppThemeMode.FISHMANS) {
        HomeScreen(
            state = samplePreviewHomeState(),
            budgetInfo = samplePreviewBudgetUi(),
            realizedBalance = BigDecimal("2289.40"),
            onPreviousMonth = {},
            onNextMonth = {},
            onToggleHideValues = {},
            onSettingsClick = {},
            onToggleBillPaid = {},
            onNewEntryClick = {},
            onRegisterSalaryClick = {},
            onSeeAllBillsClick = {},
            onSeeAllGoalsClick = {},
            onSeeAllEntriesClick = {},
            onTabSelected = {}
        )
    }
}

@Preview(name = "4. Home - Lark's Tongues", showBackground = true, widthDp = 412, heightDp = 960)
@Composable
private fun HomeLarksPreview() {
    FinancasQuinzenalDesignTheme(darkTheme = false, themeMode = AppThemeMode.LARKS_TONGUES) {
        HomeScreen(
            state = samplePreviewHomeState(),
            budgetInfo = samplePreviewBudgetUi(),
            realizedBalance = BigDecimal("2289.40"),
            onPreviousMonth = {},
            onNextMonth = {},
            onToggleHideValues = {},
            onSettingsClick = {},
            onToggleBillPaid = {},
            onNewEntryClick = {},
            onRegisterSalaryClick = {},
            onSeeAllBillsClick = {},
            onSeeAllGoalsClick = {},
            onSeeAllEntriesClick = {},
            onTabSelected = {}
        )
    }
}

@Preview(name = "5. Home - Beatrice", showBackground = true, widthDp = 412, heightDp = 960)
@Composable
private fun HomeBeatricePreview() {
    FinancasQuinzenalDesignTheme(darkTheme = false, themeMode = AppThemeMode.BEATRICE) {
        HomeScreen(
            state = samplePreviewHomeState(),
            budgetInfo = samplePreviewBudgetUi(),
            realizedBalance = BigDecimal("2289.40"),
            onPreviousMonth = {},
            onNextMonth = {},
            onToggleHideValues = {},
            onSettingsClick = {},
            onToggleBillPaid = {},
            onNewEntryClick = {},
            onRegisterSalaryClick = {},
            onSeeAllBillsClick = {},
            onSeeAllGoalsClick = {},
            onSeeAllEntriesClick = {},
            onTabSelected = {}
        )
    }
}
