package com.financasquinzenal.app.ui.screens.orcamento

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.BudgetNotice
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.BudgetDraft
import com.financasquinzenal.app.domain.rules.BudgetEditorLogic
import com.financasquinzenal.app.domain.rules.BudgetPercents
import com.financasquinzenal.app.domain.rules.DistributionPreset
import com.financasquinzenal.app.domain.rules.FloorCross
import com.financasquinzenal.app.domain.rules.STEP_CENTS
import com.financasquinzenal.app.domain.rules.SUGGESTED_MIN_MONTHS
import com.financasquinzenal.app.domain.rules.SuggestedBudgetProfile
import com.financasquinzenal.app.domain.rules.availableCents
import com.financasquinzenal.app.domain.rules.buildSpendHistory
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.calcularResumoMeta
import com.financasquinzenal.app.domain.rules.describeSuggestedPresetReason
import com.financasquinzenal.app.domain.rules.migrateAllocationFromPercentages
import com.financasquinzenal.app.domain.rules.moveCents
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.AvailableCard
import com.financasquinzenal.app.ui.components.BudgetBarSegment
import com.financasquinzenal.app.ui.components.BudgetCategoryRow
import com.financasquinzenal.app.ui.components.BudgetValueDialog
import com.financasquinzenal.app.ui.components.CategoryIconBadge
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.FloorCrossDialog
import com.financasquinzenal.app.ui.components.MoveFromCategoryDialog
import com.financasquinzenal.app.ui.components.MoveSource
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.screens.common.calculateMonthlySnapshot
import com.financasquinzenal.app.ui.screens.common.calcularTetoDiarioUnificado
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal
import java.time.YearMonth
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface EditorEntry {
    object MoveFromCategory : EditorEntry
    data class EditCategory(val category: String) : EditorEntry
}

private sealed interface ValueDialogTarget {
    object Goal : ValueDialogTarget
    data class Category(val name: String) : ValueDialogTarget
}

private data class FixedBillCategoryGroup(
    val normalizedCategory: String,
    val displayName: String,
    val iconKey: CategoryKey,
    val count: Int,
    val total: BigDecimal
)

private val BudgetDraftSaver: Saver<BudgetDraft, String> = Saver(
    save = { draft -> BudgetEditorLogic.toAllocation(draft).toJsonString() },
    restore = { json -> BudgetEditorLogic.fromAllocation(CategoryBudgetAllocation.fromJsonString(json)) }
)

private val PinnedCategoriesSaver: Saver<Set<String>, ArrayList<String>> = Saver(
    save = { pinned -> ArrayList(pinned) },
    restore = { list -> list.toSet() }
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BudgetEditorScreen(
    mesAtual: YearMonth,
    state: FinanceUiState,
    onSaveSettings: (AppSettings) -> Unit,
    onManageFixedBills: () -> Unit,
    onBack: () -> Unit,
    onAcknowledgeNotice: () -> Unit = {},
    onLaunchDefaultSalary: () -> Unit = {},
    initialAction: EditorEntry? = null
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val hideValues = state.settings.ocultarSaldos
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val snapshot = remember(mesAtual, state) {
        calculateMonthlySnapshot(mesAtual, state)
    }

    val initialAllocation = remember(state.settings.budgetAllocation, snapshot.baseRenda) {
        val raw = state.settings.budgetAllocation
        if (raw.isLegacy) {
            val legacyIncomeCents = MoneyUtil.toCents(snapshot.baseRenda).coerceAtLeast(0L)
            migrateAllocationFromPercentages(
                legacyPercentages = raw.legacyPercentages ?: emptyMap(),
                legacyGoalsPercentage = raw.legacyGoalsPercentage,
                incomeCents = legacyIncomeCents
            )
        } else {
            raw
        }
    }

    val isFirstUse = remember(initialAllocation) {
        val initialDraft = BudgetEditorLogic.fromAllocation(initialAllocation)
        initialDraft.goalCents <= 0L && initialDraft.items.isEmpty()
    }

    val baselineSal01Cents = remember(state.settings.salarioDia01) {
        MoneyUtil.toCents(state.settings.salarioDia01).coerceAtLeast(0L)
    }
    val baselineSal15Cents = remember(state.settings.salarioDia15, state.settings.mensalUnico) {
        if (state.settings.mensalUnico) 0L
        else MoneyUtil.toCents(state.settings.salarioDia15).coerceAtLeast(0L)
    }

    var sal01Cents by rememberSaveable(state.settings.salarioDia01) {
        mutableLongStateOf(baselineSal01Cents)
    }
    var sal15Cents by rememberSaveable(state.settings.salarioDia15, state.settings.mensalUnico) {
        mutableLongStateOf(baselineSal15Cents)
    }

    val typedSalaryCents = if (state.settings.mensalUnico) {
        sal01Cents.coerceAtLeast(0L)
    } else {
        (sal01Cents + sal15Cents).coerceAtLeast(0L)
    }
    val incomeCents = if (isFirstUse) {
        val previewSettings = state.settings.copy(
            salarioDia01 = MoneyUtil.fromCents(sal01Cents.coerceAtLeast(0L)),
            salarioDia15 = if (state.settings.mensalUnico) {
                MoneyUtil.ZERO
            } else {
                MoneyUtil.fromCents(sal15Cents.coerceAtLeast(0L))
            }
        )
        com.financasquinzenal.app.domain.rules.baseIncomeCentsOf(
            state = state.copy(settings = previewSettings),
            txsDoMes = snapshot.receitas,
            mesAtual = mesAtual
        ).coerceAtLeast(0L)
    } else {
        MoneyUtil.toCents(snapshot.baseRenda).coerceAtLeast(0L)
    }
    val fixedCents = MoneyUtil.toCents(snapshot.fixTotal).coerceAtLeast(0L)
    val available = availableCents(incomeCents, fixedCents)
    val daysInMonth = mesAtual.lengthOfMonth()

    val baselineAllocation = remember(initialAllocation) {
        BudgetEditorLogic.toAllocation(BudgetEditorLogic.fromAllocation(initialAllocation))
    }

    var draft by rememberSaveable(state.settings.budgetAllocation, stateSaver = BudgetDraftSaver) {
        mutableStateOf(BudgetEditorLogic.fromAllocation(initialAllocation))
    }

    val initialPinned = remember(initialAllocation) {
        val initialDraft = BudgetEditorLogic.fromAllocation(initialAllocation)
        (
                BudgetEditorLogic.visibleCategories(initialDraft, CategoryLayer.ESSENTIAL, emptySet()) +
                        BudgetEditorLogic.visibleCategories(initialDraft, CategoryLayer.FLEXIBLE, emptySet())
                ).toSet()
    }

    var pinned by rememberSaveable(state.settings.budgetAllocation, stateSaver = PinnedCategoriesSaver) {
        mutableStateOf(initialPinned)
    }

    var activePreset by rememberSaveable { mutableStateOf<DistributionPreset?>(null) }
    var suggestedFeedback by rememberSaveable { mutableStateOf<String?>(null) }
    var showDiscardDialog by rememberSaveable { mutableStateOf(false) }

    var valueDialogTarget by remember { mutableStateOf<ValueDialogTarget?>(null) }
    var addCategorySheetLayer by remember { mutableStateOf<CategoryLayer?>(null) }
    var showFirstUseCategorySheet by remember { mutableStateOf(false) }
    var pendingFloorCross by remember { mutableStateOf<FloorCross?>(null) }
    var activeFloorDrag by remember { mutableStateOf<FloorCross?>(null) }
    var isSliderDragging by remember { mutableStateOf(false) }
    val floorDialogDebounceRef = remember { object { var job: Job? = null } }
    var showMoveFromCategoryDialog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            floorDialogDebounceRef.job?.cancel()
            floorDialogDebounceRef.job = null
        }
    }

    LaunchedEffect(Unit) {
        when (val action = initialAction) {
            EditorEntry.MoveFromCategory -> {
                if (draft.notice != null) {
                    showMoveFromCategoryDialog = true
                }
            }
            is EditorEntry.EditCategory -> {
                val raw = action.category.trim()
                if (
                    raw.equals("Metas", ignoreCase = true) ||
                    raw.equals("Metas e acordos", ignoreCase = true) ||
                    raw.equals("META", ignoreCase = true)
                ) {
                    valueDialogTarget = ValueDialogTarget.Goal
                } else {
                    val normalized = CategoryCatalog.normalizeCategory(raw)
                    pinned = pinned + normalized
                    valueDialogTarget = ValueDialogTarget.Category(normalized)
                }
            }
            null -> Unit
        }
    }

    val hasUnsavedChanges = remember(
        draft,
        baselineAllocation,
        isFirstUse,
        sal01Cents,
        sal15Cents,
        baselineSal01Cents,
        baselineSal15Cents
    ) {
        val current = BudgetEditorLogic.toAllocation(draft)
        val allocationChanged = current.copy(notice = null) != baselineAllocation.copy(notice = null)
        val salaryChanged = isFirstUse && (
                sal01Cents != baselineSal01Cents || sal15Cents != baselineSal15Cents
                )
        allocationChanged || salaryChanged
    }

    val handleBack: () -> Unit = {
        if (hasUnsavedChanges) {
            showDiscardDialog = true
        } else {
            onBack()
        }
    }

    BackHandler(enabled = hasUnsavedChanges) {
        showDiscardDialog = true
    }

    val remaining = BudgetEditorLogic.remaining(available, draft)
    val percents = remember(available, draft) {
        BudgetEditorLogic.percents(available, draft)
    }

    val spentByCategory = remember(mesAtual, state.transactions) {
        val map = mutableMapOf<String, Long>()
        state.transactions
            .asSequence()
            .filter { it.effectiveYearMonth() == mesAtual && it.tipo == TransactionType.EXPENSE }
            .forEach { tx ->
                val norm = CategoryCatalog.normalizeCategory(tx.categoria)
                val cents = MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)
                if (cents > 0L) {
                    map[norm] = (map[norm] ?: 0L) + cents
                }
            }
        map.toMap()
    }

    val hasActiveGoals = remember(state.goals, state.goalLedger) {
        val ledgerByGoal = state.goalLedger.groupBy { it.goalId }
        state.goals.any { goal ->
            goal.metaValor > MoneyUtil.ZERO &&
                !calcularResumoMeta(goal, ledgerByGoal[goal.id].orEmpty()).isConcluida
        }
    }

    val unbudgetedByCategory = remember(draft, spentByCategory, state.customCategories) {
        BudgetEditorLogic.unbudgetedSpend(
            d = draft,
            spentByCategory = spentByCategory,
            includeFixedLayerVariable = true
        )
    }

    val unbudgetedEssential = remember(unbudgetedByCategory, state.customCategories) {
        unbudgetedByCategory.filterKeys {
            val layer = CategoryCatalog.layerOf(it)
            layer == CategoryLayer.ESSENTIAL || layer == CategoryLayer.FIXED
        }
    }

    val unbudgetedFlexible = remember(unbudgetedByCategory) {
        unbudgetedByCategory.filterKeys { CategoryCatalog.layerOf(it) == CategoryLayer.FLEXIBLE }
    }

    val segments = remember(draft) {
        buildList {
            add(
                BudgetBarSegment(
                    key = CategoryKey.META,
                    label = "Metas",
                    cents = draft.goalCents.coerceAtLeast(0L)
                )
            )
            CategoryCatalog.displayOrder
                .filter { cat ->
                    CategoryCatalog.layerOf(cat) != CategoryLayer.FIXED ||
                            (draft.items[cat]?.plannedCents ?: 0L) > 0L
                }
                .forEach { category ->
                    add(
                        BudgetBarSegment(
                            key = CategoryCatalog.categoryKeyOf(category, comoContaFixa = false),
                            label = category,
                            cents = draft.items[category]?.plannedCents?.coerceAtLeast(0L) ?: 0L
                        )
                    )
                }
        }
    }

    val onNoRemaining: () -> Unit = {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar("Sem valor restante. Reduza outra categoria.")
        }
    }

    val visibleFixedVariableCategories = remember(draft, pinned) {
        CategoryCatalog.displayOrder.filter { cat ->
            CategoryCatalog.layerOf(cat) == CategoryLayer.FIXED &&
                    ((draft.items[cat]?.plannedCents ?: 0L) > 0L ||
                            (draft.items[cat]?.floorCents ?: 0L) > 0L ||
                            cat in pinned)
        }
    }
    val hiddenFixedVariableCategories = remember(draft, pinned) {
        CategoryCatalog.displayOrder.filter { cat ->
            CategoryCatalog.layerOf(cat) == CategoryLayer.FIXED &&
                    cat !in visibleFixedVariableCategories
        }
    }

    val visibleEssentialCategories = remember(draft, pinned, visibleFixedVariableCategories, state.customCategories) {
        visibleFixedVariableCategories + BudgetEditorLogic.visibleCategories(draft, CategoryLayer.ESSENTIAL, pinned)
    }
    val hiddenEssentialCategories = remember(draft, pinned, hiddenFixedVariableCategories, state.customCategories) {
        BudgetEditorLogic.hiddenCategories(draft, CategoryLayer.ESSENTIAL, pinned) + hiddenFixedVariableCategories
    }

    val visibleFlexibleCategories = remember(draft, pinned, state.customCategories) {
        BudgetEditorLogic.visibleCategories(draft, CategoryLayer.FLEXIBLE, pinned)
    }
    val hiddenFlexibleCategories = remember(draft, pinned, state.customCategories) {
        BudgetEditorLogic.hiddenCategories(draft, CategoryLayer.FLEXIBLE, pinned)
    }
    val allHiddenVariableCategories = remember(hiddenEssentialCategories, hiddenFlexibleCategories, state.customCategories) {
        val hiddenSet = (hiddenEssentialCategories + hiddenFlexibleCategories).toSet()
        CategoryCatalog.displayOrder.filter { it in hiddenSet }
    }

    val flexibleCategories = remember(state.customCategories) {
        CategoryCatalog.displayOrder.filter { CategoryCatalog.layerOf(it) == CategoryLayer.FLEXIBLE }
    }

    val clearActivePreset: () -> Unit = {
        activePreset = null
        suggestedFeedback = null
    }

    val applyBulkDraftChange: (
        message: String,
        nextDraft: BudgetDraft,
        nextPreset: DistributionPreset?,
        nextFeedback: String?
    ) -> Unit = { message, nextDraft, nextPreset, nextFeedback ->
        val prevDraft = draft
        val prevPreset = activePreset
        val prevFeedback = suggestedFeedback
        val prevPinned = pinned

        draft = nextDraft.copy(notice = nextDraft.notice?.copy(acknowledged = true))
        activePreset = nextPreset
        suggestedFeedback = nextFeedback

        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            val res = snackbarHostState.showSnackbar(
                message = message,
                actionLabel = "Desfazer",
                duration = SnackbarDuration.Short
            )
            if (res == SnackbarResult.ActionPerformed) {
                draft = prevDraft
                activePreset = prevPreset
                suggestedFeedback = prevFeedback
                pinned = prevPinned
            }
        }
    }

    val handleCategoryPlannedChange: (String, Long) -> Unit = { category, newCents ->
        val norm = CategoryCatalog.normalizeCategory(category)
        pinned = pinned + norm
        clearActivePreset()
        val safeTarget = newCents.coerceAtLeast(0L)
        val currentDrag = activeFloorDrag

        if (currentDrag != null && currentDrag.category == norm) {
            isSliderDragging = true
            floorDialogDebounceRef.job?.cancel()

            if (safeTarget >= currentDrag.floorCents) {
                activeFloorDrag = null
                draft = BudgetEditorLogic.forcePlanned(draft, norm, safeTarget)
            } else {
                activeFloorDrag = currentDrag.copy(targetCents = safeTarget)
                draft = BudgetEditorLogic.forcePlanned(draft, norm, currentDrag.floorCents)
            }
        } else {
            if (currentDrag != null) {
                activeFloorDrag = null
                isSliderDragging = false
                floorDialogDebounceRef.job?.cancel()
            }

            val result = BudgetEditorLogic.setPlanned(draft, norm, safeTarget)
            val cross = result.floorCross
            if (cross != null) {
                draft = BudgetEditorLogic.forcePlanned(draft, norm, cross.floorCents)
                activeFloorDrag = cross

                val couldBeStepButton = (cross.oldCents - safeTarget == STEP_CENTS) ||
                        (cross.oldCents < STEP_CENTS && safeTarget == 0L)

                if (couldBeStepButton && !isSliderDragging) {
                    floorDialogDebounceRef.job?.cancel()
                    floorDialogDebounceRef.job = scope.launch {
                        delay(220L)
                        val pending = activeFloorDrag
                        if (pending != null && pending.category == norm) {
                            activeFloorDrag = null
                            isSliderDragging = false
                            pendingFloorCross = pending
                        }
                    }
                } else {
                    isSliderDragging = true
                }
            } else {
                draft = result.draft
            }
        }
    }

    val handleCategoryPlannedChangeFinished: (String) -> Unit = { category ->
        val norm = CategoryCatalog.normalizeCategory(category)
        pinned = pinned + norm
        floorDialogDebounceRef.job?.cancel()
        floorDialogDebounceRef.job = null
        isSliderDragging = false
        val pending = activeFloorDrag
        if (pending != null && pending.category == norm) {
            activeFloorDrag = null
            pendingFloorCross = pending
        }
    }

    val openCategoryValueDialog: (String) -> Unit = { category ->
        val norm = CategoryCatalog.normalizeCategory(category)
        pinned = pinned + norm
        valueDialogTarget = ValueDialogTarget.Category(norm)
    }

    valueDialogTarget?.let { target ->
        when (target) {
            ValueDialogTarget.Goal -> {
                val currentGoal = draft.goalCents.coerceAtLeast(0L)
                val maxGoal = currentGoal + maxOf(remaining, 0L)
                BudgetValueDialog(
                    title = "Metas e acordos",
                    initialCents = currentGoal,
                    maxWithoutExceedingCents = maxGoal,
                    showFloorField = false,
                    initialFloorCents = null,
                    hideValues = hideValues,
                    onConfirm = { newCents, _ ->
                        clearActivePreset()
                        draft = BudgetEditorLogic.setGoal(draft, newCents)
                        valueDialogTarget = null
                    },
                    onDismiss = { valueDialogTarget = null }
                )
            }
            is ValueDialogTarget.Category -> {
                val category = target.name
                val plan = draft.items[category]
                val currentCents = plan?.plannedCents?.coerceAtLeast(0L) ?: 0L
                val maxCategory = currentCents + maxOf(remaining, 0L)
                val isEssential = CategoryCatalog.layerOf(category) == CategoryLayer.ESSENTIAL
                BudgetValueDialog(
                    title = category,
                    initialCents = currentCents,
                    maxWithoutExceedingCents = maxCategory,
                    showFloorField = isEssential,
                    initialFloorCents = if (isEssential) plan?.floorCents else null,
                    hideValues = hideValues,
                    onConfirm = { newCents, newFloorCents ->
                        clearActivePreset()
                        val withFloor = if (isEssential) {
                            BudgetEditorLogic.setFloor(draft, category, newFloorCents)
                        } else {
                            draft
                        }
                        draft = BudgetEditorLogic.forcePlanned(withFloor, category, newCents)
                        valueDialogTarget = null
                    },
                    onDismiss = { valueDialogTarget = null }
                )
            }
        }
    }

    addCategorySheetLayer?.let { layer ->
        val hiddenForLayer = when (layer) {
            CategoryLayer.ESSENTIAL -> hiddenEssentialCategories
            CategoryLayer.FLEXIBLE -> hiddenFlexibleCategories
            CategoryLayer.FIXED -> emptyList()
        }
        if (hiddenForLayer.isEmpty()) {
            addCategorySheetLayer = null
        } else {
            val layerTitle = when (layer) {
                CategoryLayer.ESSENTIAL -> "Essenciais"
                CategoryLayer.FLEXIBLE -> "Flexíveis"
                CategoryLayer.FIXED -> "Fixos"
            }
            AddCategoryBottomSheet(
                layerTitle = layerTitle,
                hiddenCategories = hiddenForLayer,
                spentByCategory = spentByCategory,
                hideValues = hideValues,
                onSelectCategory = { selectedCategory ->
                    val norm = CategoryCatalog.normalizeCategory(selectedCategory)
                    pinned = pinned + norm
                    addCategorySheetLayer = null
                    valueDialogTarget = ValueDialogTarget.Category(norm)
                },
                onDismiss = { addCategorySheetLayer = null }
            )
        }
    }

    if (showFirstUseCategorySheet) {
        if (allHiddenVariableCategories.isEmpty()) {
            showFirstUseCategorySheet = false
        } else {
            AddCategoryBottomSheet(
                layerTitle = "Gastos do dia a dia",
                hiddenCategories = allHiddenVariableCategories,
                spentByCategory = spentByCategory,
                hideValues = hideValues,
                onSelectCategory = { selectedCategory ->
                    val norm = CategoryCatalog.normalizeCategory(selectedCategory)
                    pinned = pinned + norm
                    showFirstUseCategorySheet = false
                    valueDialogTarget = ValueDialogTarget.Category(norm)
                },
                onDismiss = { showFirstUseCategorySheet = false }
            )
        }
    }

    pendingFloorCross?.let { cross ->
        FloorCrossDialog(
            category = cross.category,
            floorCents = cross.floorCents,
            hideValues = hideValues,
            onReduce = {
                draft = BudgetEditorLogic.forcePlanned(draft, cross.category, cross.targetCents)
                pendingFloorCross = null
            },
            onKeep = {
                draft = BudgetEditorLogic.forcePlanned(draft, cross.category, cross.floorCents)
                pendingFloorCross = null
            }
        )
    }

    val activeNotice = draft.notice
    if (showMoveFromCategoryDialog && activeNotice != null) {
        val transferableSources = remember(draft) {
            CategoryCatalog.displayOrder.mapNotNull { category ->
                val planned = draft.items[category]?.plannedCents?.coerceAtLeast(0L) ?: 0L
                if (planned > 0L) {
                    MoveSource(
                        category = category,
                        key = CategoryCatalog.categoryKeyOf(category, comoContaFixa = false),
                        plannedCents = planned
                    )
                } else {
                    null
                }
            }
        }

        MoveFromCategoryDialog(
            notice = activeNotice,
            sources = transferableSources,
            hideValues = hideValues,
            onConfirm = { category, cents ->
                clearActivePreset()
                val updatedAllocation = moveCents(
                    allocation = BudgetEditorLogic.toAllocation(draft),
                    fromCategory = category,
                    toGoal = true,
                    cents = cents
                )
                val updatedDraft = BudgetEditorLogic.fromAllocation(updatedAllocation)
                draft = updatedDraft.copy(notice = updatedDraft.notice?.copy(acknowledged = true))
                onAcknowledgeNotice()
                showMoveFromCategoryDialog = false
            },
            onDismiss = {
                showMoveFromCategoryDialog = false
            }
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            containerColor = colors.card,
            titleContentColor = colors.tx,
            textContentColor = colors.tx2,
            title = {
                Text(
                    text = "Descartar alterações?",
                    style = typography.sectionTitle
                )
            },
            text = {
                Text(
                    text = "Você fez alterações no orçamento que ainda não foram salvas.",
                    style = typography.meta
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onBack()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Descartar",
                        color = colors.despesa,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDiscardDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = "Continuar editando",
                        color = colors.tx,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        )
    }

    Scaffold(
        containerColor = colors.bg,
        contentWindowInsets = WindowInsets.statusBars,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = colors.card2,
                    contentColor = colors.tx
                )
            }
        },
        topBar = {
            BudgetEditorTopBar(
                monthTitle = MoneyUtil.formatMesExtenso(mesAtual),
                onBack = handleBack
            )
        },
        bottomBar = {
            BudgetEditorBottomBar(
                canSave = BudgetEditorLogic.canSave(
                    incomeCents = incomeCents,
                    availableCents = available,
                    d = draft
                ),
                incomeCents = incomeCents,
                availableCents = available,
                remainingCents = remaining,
                hideValues = hideValues,
                onSaveClick = {
                    val finalAllocation = BudgetEditorLogic.toAllocation(draft)
                    val newTeto = calcularTetoDiarioUnificado(
                        baseRenda = MoneyUtil.fromCents(incomeCents),
                        fixTotal = snapshot.fixTotal,
                        allocation = finalAllocation
                    )
                    val updatedSettings = if (isFirstUse) {
                        state.settings.copy(
                            salarioDia01 = MoneyUtil.fromCents(sal01Cents.coerceAtLeast(0L)),
                            salarioDia15 = if (state.settings.mensalUnico) {
                                MoneyUtil.ZERO
                            } else {
                                MoneyUtil.fromCents(sal15Cents.coerceAtLeast(0L))
                            },
                            budgetAllocation = finalAllocation,
                            tetoVariavel = newTeto
                        )
                    } else {
                        state.settings.copy(
                            budgetAllocation = finalAllocation,
                            tetoVariavel = newTeto
                        )
                    }
                    onSaveSettings(updatedSettings)
                    onBack()
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 0. Cartão Receita do mês (estado de primeiro uso)
            if (isFirstUse) {
                item {
                    val ymStr = mesAtual.toString()
                    val salaryAlreadyLaunched = remember(
                        state.transactions,
                        ymStr,
                        state.settings.mensalUnico,
                        sal01Cents,
                        sal15Cents
                    ) {
                        val existingIds = state.transactions.mapTo(HashSet()) { it.id }
                        val needs01 = sal01Cents > 0L
                        val needs15 = !state.settings.mensalUnico && sal15Cents > 0L
                        (needs01 || needs15) &&
                            (!needs01 || "sal-$ymStr-01" in existingIds) &&
                            (!needs15 || "sal-$ymStr-15" in existingIds)
                    }
                    FirstUseIncomeCard(
                        mensalUnico = state.settings.mensalUnico,
                        diaQ1 = state.settings.diaPagamentoQ1.coerceIn(1, 28),
                        diaQ2 = state.settings.diaPagamentoQ2.coerceIn(2, 31),
                        sal01Cents = sal01Cents,
                        sal15Cents = sal15Cents,
                        onSal01Change = { sal01Cents = it.coerceAtLeast(0L) },
                        onSal15Change = { sal15Cents = it.coerceAtLeast(0L) },
                        canLaunchSalary = typedSalaryCents > 0L,
                        salaryAlreadyLaunched = salaryAlreadyLaunched,
                        onLaunchDefaultSalaryClick = {
                            if (sal01Cents != baselineSal01Cents || sal15Cents != baselineSal15Cents) {
                                onSaveSettings(
                                    state.settings.copy(
                                        salarioDia01 = MoneyUtil.fromCents(sal01Cents.coerceAtLeast(0L)),
                                        salarioDia15 = if (state.settings.mensalUnico) {
                                            MoneyUtil.ZERO
                                        } else {
                                            MoneyUtil.fromCents(sal15Cents.coerceAtLeast(0L))
                                        }
                                    )
                                )
                            }
                            onLaunchDefaultSalary()
                        }
                    )
                }
            }

            // 1. Cartão Disponível
            item {
                AvailableCard(
                    incomeCents = incomeCents,
                    fixedCents = fixedCents,
                    segments = segments,
                    hideValues = hideValues,
                    onReduceGoals = if (remaining < 0L && draft.goalCents > 0L) {
                        {
                            clearActivePreset()
                            draft = BudgetEditorLogic.reduceGoalsBy(draft, -remaining)
                        }
                    } else {
                        null
                    },
                    onAllocateRemainingToGoals = if (remaining > 0L) {
                        {
                            clearActivePreset()
                            draft = BudgetEditorLogic.setGoal(draft, draft.goalCents + remaining)
                        }
                    } else {
                        null
                    }
                )
            }

            // 1a. Prévia automática do orçamento dividido entre 1ª e 2ª quinzena (sem exigir duas tabelas)
            if (!state.settings.mensalUnico && incomeCents > 0L) {
                item {
                    val draftVarCents = remember(draft) {
                        draft.items.values.sumOf { it.plannedCents.coerceAtLeast(0L) }
                    }
                    val draftGoalPlusColchaoCents = remember(draft, state.settings.colchaoValor, state.settings.colchaoMeses, mesAtual) {
                        val colchaoC = if (state.settings.isMesColchao(mesAtual)) {
                            MoneyUtil.toCents(state.settings.colchaoValor.max(MoneyUtil.ZERO))
                        } else 0L
                        draft.goalCents.coerceAtLeast(0L) + colchaoC
                    }
                    val liveQuinzenaPreview = remember(
                        mesAtual,
                        state,
                        sal01Cents,
                        sal15Cents,
                        isFirstUse,
                        draftVarCents,
                        draftGoalPlusColchaoCents
                    ) {
                        calcularPlanoOrcamentoQuinzenal(
                            mesAtual = mesAtual,
                            state = state,
                            overrideSal01Cents = if (isFirstUse) sal01Cents else null,
                            overrideSal15Cents = if (isFirstUse) sal15Cents else null,
                            overrideVariableLimitCents = draftVarCents,
                            overrideGoalAndColchaoCents = draftGoalPlusColchaoCents
                        )
                    }

                    CleanCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "Divisão automática por quinzena",
                                style = typography.sectionTitle,
                                color = colors.tx
                            )
                            Text(
                                text = "Suas categorias valem para o mês todo, mas o teto de gastos respeita o dinheiro real que sobra em cada quinzena:",
                                style = typography.labelMedium,
                                color = colors.tx2
                            )

                            listOf(liveQuinzenaPreview.q1, liveQuinzenaPreview.q2).forEach { q ->
                                val startFmt = "%02d".format(q.startDay)
                                val endFmt = "%02d".format(q.endDay)
                                val perDay = if (q.totalDays > 0 && q.variableLimitBase > MoneyUtil.ZERO) {
                                    q.variableLimitBase.divide(
                                        BigDecimal.valueOf(q.totalDays.toLong()),
                                        2,
                                        java.math.RoundingMode.HALF_UP
                                    )
                                } else MoneyUtil.ZERO

                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.card2,
                                    border = BorderStroke(1.dp, colors.line.copy(alpha = 0.7f))
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${q.title} ($startFmt a $endFmt)",
                                                style = typography.labelSemiBold,
                                                color = colors.tx
                                            )
                                            TnumText(
                                                text = "Teto: ${MoneyUtil.formatBrl(q.variableLimitBase, hideValues)}",
                                                fontWeight = FontWeight.Bold,
                                                color = colors.primary,
                                                softWrap = false
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val formula = buildString {
                                                append("Renda ${MoneyUtil.formatBrl(q.incomePlanned, hideValues)} − Fixas ${MoneyUtil.formatBrl(q.fixedPlanned, hideValues)}")
                                                if (q.goalAndColchaoSuggested > MoneyUtil.ZERO) {
                                                    append(" − Metas ${MoneyUtil.formatBrl(q.goalAndColchaoSuggested, hideValues)}")
                                                }
                                            }
                                            Text(
                                                text = formula,
                                                style = typography.labelMedium,
                                                color = colors.tx2,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (perDay > MoneyUtil.ZERO) {
                                                TnumText(
                                                    text = "${MoneyUtil.formatBrl(perDay, hideValues)}/dia",
                                                    fontSize = 12.sp,
                                                    color = colors.tx2,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            if (liveQuinzenaPreview.cashShortfallQ1 > MoneyUtil.ZERO) {
                                Text(
                                    text = "Atenção: as contas fixas da 1ª quinzena superam a renda em ${MoneyUtil.formatBrl(liveQuinzenaPreview.cashShortfallQ1, hideValues)}.",
                                    style = typography.labelMedium,
                                    color = colors.alerta
                                )
                            }
                            if (liveQuinzenaPreview.reserveFromQ1ForQ2Fixed > MoneyUtil.ZERO) {
                                Text(
                                    text = "Atenção: reserve ${MoneyUtil.formatBrl(liveQuinzenaPreview.reserveFromQ1ForQ2Fixed, hideValues)} na 1ª quinzena para cobrir as contas fixas da 2ª.",
                                    style = typography.labelMedium,
                                    color = colors.alerta
                                )
                            }
                        }
                    }
                }
            }

            // 1b. Aviso de metas reduzidas
            if (activeNotice != null && !activeNotice.acknowledged) {
                item {
                    ReducedGoalsNoticeBanner(
                        notice = activeNotice,
                        hideValues = hideValues,
                        onAcknowledge = {
                            draft = draft.copy(notice = activeNotice.copy(acknowledged = true))
                            onAcknowledgeNotice()
                        },
                        onMoveFromCategory = {
                            showMoveFromCategoryDialog = true
                        }
                    )
                }
            }

            // 2. Modelos de distribuição
            item {
                val presetsEnabled = available > 0L
                val hasAnyDistributed = draft.goalCents > 0L || draft.items.isNotEmpty()
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isFirstUse) "Comece por um modelo" else "Começar de um modelo",
                        style = typography.meta,
                        color = colors.tx2
                    )

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        PresetChip(
                            label = "Sugerido para você",
                            selected = activePreset == DistributionPreset.SUGGESTED,
                            enabled = presetsEnabled,
                            isSecondary = false,
                            highlighted = isFirstUse,
                            onClick = {
                                val history = buildSpendHistory(state.transactions, mesAtual)
                                val profile = SuggestedBudgetProfile(
                                    hasActiveGoals = hasActiveGoals,
                                    currentMonthSpendByCategory = spentByCategory
                                )
                                val nextDraft = BudgetEditorLogic.applyPreset(
                                    preset = DistributionPreset.SUGGESTED,
                                    incomeCents = incomeCents,
                                    fixedCents = fixedCents,
                                    history = history,
                                    previous = draft,
                                    profile = profile
                                )
                                val feedback = describeSuggestedPresetReason(
                                    incomeCents = incomeCents,
                                    fixedCents = fixedCents,
                                    history = history,
                                    profile = profile
                                )
                                applyBulkDraftChange(
                                    "Modelo \"Sugerido para você\" aplicado.",
                                    nextDraft,
                                    DistributionPreset.SUGGESTED,
                                    feedback
                                )
                            }
                        )

                        PresetChip(
                            label = "50/30/20",
                            selected = activePreset == DistributionPreset.RULE_50_30_20,
                            enabled = presetsEnabled,
                            isSecondary = false,
                            highlighted = isFirstUse,
                            onClick = {
                                val history = buildSpendHistory(state.transactions, mesAtual)
                                val nextDraft = BudgetEditorLogic.applyPreset(
                                    preset = DistributionPreset.RULE_50_30_20,
                                    incomeCents = incomeCents,
                                    fixedCents = fixedCents,
                                    history = history,
                                    previous = draft
                                )
                                applyBulkDraftChange(
                                    "Modelo \"50/30/20\" aplicado.",
                                    nextDraft,
                                    DistributionPreset.RULE_50_30_20,
                                    null
                                )
                            }
                        )

                        PresetChip(
                            label = "Essenciais pesados",
                            selected = activePreset == DistributionPreset.ESSENTIAL_HEAVY,
                            enabled = presetsEnabled,
                            isSecondary = false,
                            highlighted = isFirstUse,
                            onClick = {
                                val history = buildSpendHistory(state.transactions, mesAtual)
                                val nextDraft = BudgetEditorLogic.applyPreset(
                                    preset = DistributionPreset.ESSENTIAL_HEAVY,
                                    incomeCents = incomeCents,
                                    fixedCents = fixedCents,
                                    history = history,
                                    previous = draft
                                )
                                applyBulkDraftChange(
                                    "Modelo \"Essenciais pesados\" aplicado.",
                                    nextDraft,
                                    DistributionPreset.ESSENTIAL_HEAVY,
                                    null
                                )
                            }
                        )

                        if (!isFirstUse || hasAnyDistributed) {
                            PresetChip(
                                label = "Zerar",
                                selected = false,
                                enabled = presetsEnabled,
                                isSecondary = true,
                                highlighted = false,
                                onClick = {
                                    applyBulkDraftChange(
                                        "Orçamento zerado.",
                                        BudgetEditorLogic.zero(draft),
                                        null,
                                        null
                                    )
                                }
                            )
                        }
                    }

                    suggestedFeedback?.let { feedback ->
                        Text(
                            text = feedback,
                            style = typography.meta,
                            color = colors.tx2
                        )
                    }
                }
            }

            // 2b. Compromissos fixos (somente leitura)
            item {
                FixedCommitmentsCard(
                    fixTotal = snapshot.fixTotal,
                    activeFixedBills = snapshot.activeFixedBills,
                    isFirstUseEmpty = isFirstUse && snapshot.activeFixedBills.isEmpty(),
                    hideValues = hideValues,
                    onManageFixedBills = onManageFixedBills
                )
            }

            // 3. Metas e acordos
            item {
                if (isFirstUse && draft.goalCents <= 0L) {
                    FirstUseEmptyGoalsCard(
                        onDefineGoalClick = {
                            valueDialogTarget = ValueDialogTarget.Goal
                        }
                    )
                } else {
                    val metaSubtitle = BudgetEditorLogic.subtitle(
                        key = CategoryKey.META,
                        plannedCents = draft.goalCents,
                        percent = percents.goal,
                        floorCents = null,
                        daysInMonth = daysInMonth
                    )

                    CleanCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
                        BudgetCategoryRow(
                            key = CategoryKey.META,
                            title = "Metas e acordos",
                            subtitle = if (hideValues) "••% do disponível" else metaSubtitle.text,
                            subtitleIsAlert = !hideValues && metaSubtitle.isAlert,
                            plannedCents = draft.goalCents,
                            availableCents = available.coerceAtLeast(0L),
                            remainingCents = remaining,
                            hideValues = hideValues,
                            onPlannedChange = { newCents ->
                                clearActivePreset()
                                draft = BudgetEditorLogic.setGoal(draft, newCents)
                            },
                            onPlannedChangeFinished = {},
                            onEditValue = {
                                valueDialogTarget = ValueDialogTarget.Goal
                            },
                            onNoRemaining = onNoRemaining
                        )
                    }
                }
            }

            // 4. Gastos do dia a dia (estado vazio no primeiro uso vs. Essenciais e Flexíveis)
            if (isFirstUse && visibleEssentialCategories.isEmpty() && visibleFlexibleCategories.isEmpty()) {
                item {
                    FirstUseEmptyDailyExpensesCard(
                        onAddCategoryClick = {
                            showFirstUseCategorySheet = true
                        }
                    )
                }
            } else {
                // 4a. Essenciais
                item {
                    BudgetLayerSectionCard(
                        title = "Essenciais",
                        visibleCategories = visibleEssentialCategories,
                        hasHiddenCategories = hiddenEssentialCategories.isNotEmpty(),
                        unbudgetedByCategory = unbudgetedEssential,
                        spentByCategory = spentByCategory,
                        draft = draft,
                        percents = percents,
                        availableCents = available.coerceAtLeast(0L),
                        remainingCents = remaining,
                        daysInMonth = daysInMonth,
                        hideValues = hideValues,
                        onPlannedChange = handleCategoryPlannedChange,
                        onPlannedChangeFinished = handleCategoryPlannedChangeFinished,
                        onEditValue = openCategoryValueDialog,
                        onAddCategoryClick = {
                            addCategorySheetLayer = CategoryLayer.ESSENTIAL
                        },
                        onBudgetUnbudgetedCategory = openCategoryValueDialog,
                        onNoRemaining = onNoRemaining
                    )
                }

                // 4b. Flexíveis
                item {
                    BudgetLayerSectionCard(
                        title = "Flexíveis",
                        visibleCategories = visibleFlexibleCategories,
                        hasHiddenCategories = hiddenFlexibleCategories.isNotEmpty(),
                        unbudgetedByCategory = unbudgetedFlexible,
                        spentByCategory = spentByCategory,
                        draft = draft,
                        percents = percents,
                        availableCents = available.coerceAtLeast(0L),
                        remainingCents = remaining,
                        daysInMonth = daysInMonth,
                        hideValues = hideValues,
                        onPlannedChange = handleCategoryPlannedChange,
                        onPlannedChangeFinished = handleCategoryPlannedChangeFinished,
                        onEditValue = openCategoryValueDialog,
                        onAddCategoryClick = {
                            addCategorySheetLayer = CategoryLayer.FLEXIBLE
                        },
                        onBudgetUnbudgetedCategory = openCategoryValueDialog,
                        onNoRemaining = onNoRemaining
                    )
                }
            }
        }
    }
}

@Composable
private fun FirstUseIncomeCard(
    mensalUnico: Boolean,
    diaQ1: Int = 1,
    diaQ2: Int = 15,
    sal01Cents: Long,
    sal15Cents: Long,
    onSal01Change: (Long) -> Unit,
    onSal15Change: (Long) -> Unit,
    canLaunchSalary: Boolean,
    salaryAlreadyLaunched: Boolean,
    onLaunchDefaultSalaryClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    CleanCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Receita do mês",
                style = typography.sectionTitle,
                color = colors.tx
            )

            if (mensalUnico) {
                CentsMaskedField(
                    centsRaw = sal01Cents,
                    onCentsChange = onSal01Change,
                    label = "Receita do mês"
                )
            } else {
                CentsMaskedField(
                    centsRaw = sal01Cents,
                    onCentsChange = onSal01Change,
                    label = "Salário dia ${"%02d".format(diaQ1)}"
                )
                CentsMaskedField(
                    centsRaw = sal15Cents,
                    onCentsChange = onSal15Change,
                    label = "Salário dia ${"%02d".format(diaQ2)}"
                )
            }

            Text(
                text = "É a base do orçamento. Você também pode registrar o salário na tela Início.",
                style = typography.meta,
                color = colors.tx2
            )

            val buttonEnabled = canLaunchSalary && !salaryAlreadyLaunched
            OutlinedButton(
                onClick = onLaunchDefaultSalaryClick,
                enabled = buttonEnabled,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = CircleShape,
                border = BorderStroke(
                    1.dp,
                    when {
                        salaryAlreadyLaunched -> colors.receita.copy(alpha = 0.5f)
                        buttonEnabled -> colors.primary
                        else -> colors.ctl
                    }
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = colors.primary,
                    disabledContentColor = if (salaryAlreadyLaunched) colors.receita else colors.ctl
                )
            ) {
                Icon(
                    imageVector = if (salaryAlreadyLaunched) Icons.Rounded.Check else Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (salaryAlreadyLaunched) "Salário do mês já lançado" else "Lançar salário do mês",
                    style = typography.meta,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun FirstUseEmptyGoalsCard(
    onDefineGoalClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    CleanCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CategoryIconBadge(
                    key = CategoryKey.META,
                    size = 36.dp,
                    iconSize = 20.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Metas e acordos",
                        style = typography.sectionTitle,
                        color = colors.tx
                    )
                    Text(
                        text = "Poupança dentro do disponível",
                        style = typography.meta,
                        color = colors.tx2
                    )
                }
            }

            Text(
                text = "Nenhuma meta ainda. Defina quanto quer reservar por mês.",
                style = typography.meta,
                color = colors.tx2
            )

            DashedActionButton(
                label = "Definir meta",
                onClick = onDefineGoalClick
            )
        }
    }
}

@Composable
private fun FirstUseEmptyDailyExpensesCard(
    onAddCategoryClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    CleanCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Gastos do dia a dia",
                    style = typography.sectionTitle,
                    color = colors.tx
                )
                Text(
                    text = "Essenciais e flexíveis",
                    style = typography.meta,
                    color = colors.tx2
                )
            }

            Text(
                text = "Só aparecem categorias com valor. As zeradas ficam escondidas até você adicionar.",
                style = typography.meta,
                color = colors.tx2
            )

            DashedActionButton(
                label = "Adicionar categoria",
                onClick = onAddCategoryClick
            )
        }
    }
}

@Composable
private fun FixedCommitmentsCard(
    fixTotal: BigDecimal,
    activeFixedBills: List<FixedBill>,
    isFirstUseEmpty: Boolean = false,
    hideValues: Boolean = false,
    onManageFixedBills: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    val groupedFixedBills = remember(activeFixedBills) {
        val byCategory = activeFixedBills.groupBy { bill ->
            CategoryCatalog.normalizeCategory(bill.categoria)
        }
        CategoryCatalog.displayOrder.mapNotNull { normalizedCategory ->
            val bills = byCategory[normalizedCategory].orEmpty()
            if (bills.isEmpty()) {
                null
            } else {
                val total = bills.fold(BigDecimal.ZERO) { acc, bill -> acc.add(bill.valor) }
                FixedBillCategoryGroup(
                    normalizedCategory = normalizedCategory,
                    displayName = if (normalizedCategory == "Lazer e Assinaturas") {
                        "Assinaturas"
                    } else {
                        normalizedCategory
                    },
                    iconKey = CategoryCatalog.categoryKeyOf(
                        categoria = normalizedCategory,
                        comoContaFixa = true
                    ),
                    count = bills.size,
                    total = total
                )
            }
        }
    }

    CleanCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Compromissos fixos",
                    style = typography.sectionTitle,
                    color = colors.tx,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                )
                TnumText(
                    text = MoneyUtil.formatBrl(fixTotal, hideValues),
                    fontSize = typography.sectionTitle.fontSize,
                    fontWeight = typography.sectionTitle.fontWeight ?: FontWeight.Bold,
                    color = colors.tx,
                    maxLines = 1
                )
            }

            Text(
                text = "Já descontado do disponível",
                style = typography.meta,
                color = colors.tx2
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (groupedFixedBills.isEmpty()) {
            Text(
                text = if (isFirstUseEmpty) "Nenhuma conta fixa ainda." else "Nenhuma conta fixa cadastrada.",
                style = typography.meta,
                color = colors.tx2
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                groupedFixedBills.forEach { group ->
                    val countLabel = if (group.count == 1) "1 conta" else "${group.count} contas"
                    val formattedTotal = MoneyUtil.formatBrl(group.total, hideValues)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clearAndSetSemantics {
                                contentDescription = "${group.displayName}: $countLabel, $formattedTotal"
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CategoryIconBadge(
                            key = group.iconKey,
                            size = 36.dp,
                            iconSize = 20.dp
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = group.displayName,
                                style = typography.rowTitle,
                                color = colors.tx,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = countLabel,
                                style = typography.meta,
                                color = colors.tx2,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        TnumText(
                            text = formattedTotal,
                            fontSize = typography.rowTitle.fontSize,
                            fontWeight = typography.rowTitle.fontWeight ?: FontWeight.SemiBold,
                            color = colors.tx,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (isFirstUseEmpty) {
            DashedActionButton(
                label = "Cadastrar contas fixas",
                onClick = onManageFixedBills
            )
        } else {
            OutlinedButton(
                onClick = onManageFixedBills,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = CircleShape,
                border = BorderStroke(1.dp, colors.line),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = colors.tx
                )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.List,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Gerenciar contas fixas",
                    style = typography.meta,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReducedGoalsNoticeBanner(
    notice: BudgetNotice,
    hideValues: Boolean = false,
    onAcknowledge: () -> Unit,
    onMoveFromCategory: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    val previousFormatted = remember(notice.previousCents, hideValues) {
        MoneyUtil.formatBrl(MoneyUtil.fromCents(notice.previousCents), hideValues)
    }
    val newFormatted = remember(notice.newCents, hideValues) {
        MoneyUtil.formatBrl(MoneyUtil.fromCents(notice.newCents), hideValues)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.alertaBg,
        border = BorderStroke(1.dp, colors.alerta.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = colors.alerta,
                    modifier = Modifier
                        .size(20.dp)
                        .padding(top = 2.dp)
                )
                Text(
                    text = "Metas ajustadas de $previousFormatted para $newFormatted para caber no Disponível.",
                    style = typography.meta,
                    color = colors.tx,
                    modifier = Modifier.weight(1f)
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAcknowledge,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    )
                ) {
                    Text(
                        text = "Entendi",
                        style = typography.meta,
                        fontWeight = FontWeight.Bold
                    )
                }

                OutlinedButton(
                    onClick = onMoveFromCategory,
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, colors.line),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = colors.tx
                    )
                ) {
                    Text(
                        text = "Tirar de outra categoria",
                        style = typography.meta,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    isSecondary: Boolean,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    val containerColor = when {
        !enabled -> colors.card2
        isSecondary -> colors.bg
        highlighted -> colors.primaryContainer
        selected -> colors.primary.copy(alpha = 0.14f)
        else -> colors.card
    }

    val borderColor = when {
        !enabled -> colors.ctl
        isSecondary -> colors.ctl
        highlighted -> if (selected) colors.primary else colors.primary.copy(alpha = 0.35f)
        selected -> colors.primary
        else -> colors.line
    }

    val textColor = when {
        !enabled -> colors.ctl
        isSecondary -> colors.tx2
        highlighted -> colors.onPrimaryContainer
        selected -> colors.primary
        else -> colors.tx
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.heightIn(min = 48.dp),
        shape = CircleShape,
        color = containerColor,
        border = BorderStroke(if (highlighted && selected) 1.5.dp else 1.dp, borderColor)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = typography.meta,
                fontWeight = if (selected || highlighted) FontWeight.Bold else FontWeight.SemiBold,
                color = textColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun BudgetLayerSectionCard(
    title: String,
    visibleCategories: List<String>,
    hasHiddenCategories: Boolean,
    unbudgetedByCategory: Map<String, Long>,
    spentByCategory: Map<String, Long> = emptyMap(),
    draft: BudgetDraft,
    percents: BudgetPercents,
    availableCents: Long,
    remainingCents: Long,
    daysInMonth: Int,
    hideValues: Boolean = false,
    onPlannedChange: (category: String, newCents: Long) -> Unit,
    onPlannedChangeFinished: (category: String) -> Unit,
    onEditValue: (category: String) -> Unit,
    onAddCategoryClick: () -> Unit,
    onBudgetUnbudgetedCategory: (category: String) -> Unit,
    onNoRemaining: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    val subtotalCents = remember(visibleCategories, draft) {
        visibleCategories.sumOf { cat -> draft.items[cat]?.plannedCents?.coerceAtLeast(0L) ?: 0L }
    }

    CleanCard(cornerRadius = 22.dp, contentPadding = 16.dp) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = title,
                    style = typography.sectionTitle,
                    color = colors.tx,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = MoneyUtil.formatBrl(MoneyUtil.fromCents(subtotalCents), hideValues),
                    style = typography.sectionTitle,
                    color = colors.tx2,
                    maxLines = 1
                )
            }

            if (unbudgetedByCategory.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    unbudgetedByCategory.forEach { (category, spentCents) ->
                        UnbudgetedSpendBanner(
                            category = category,
                            spentCents = spentCents,
                            hideValues = hideValues,
                            onBudgetClick = { onBudgetUnbudgetedCategory(category) }
                        )
                    }
                }
            }

            if (visibleCategories.isEmpty()) {
                Text(
                    text = "Nenhuma categoria ainda. Adicione uma abaixo.",
                    style = typography.meta,
                    color = colors.tx2,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                visibleCategories.forEachIndexed { index, category ->
                    if (index > 0) {
                        HorizontalDivider(
                            thickness = 1.dp,
                            color = colors.line.copy(alpha = 0.6f)
                        )
                    }

                    val key = CategoryCatalog.categoryKeyOf(category, comoContaFixa = false)
                    val plan = draft.items[category]
                    val plannedCents = plan?.plannedCents?.coerceAtLeast(0L) ?: 0L
                    val floorCents = plan?.floorCents
                    val percent = percents.byCategory[category] ?: 0
                    val rowSubtitle = BudgetEditorLogic.subtitle(
                        key = key,
                        plannedCents = plannedCents,
                        percent = percent,
                        floorCents = floorCents,
                        daysInMonth = daysInMonth,
                        categoryName = category,
                        layer = CategoryCatalog.layerOf(category),
                        spentCents = spentByCategory[category] ?: 0L
                    )

                    BudgetCategoryRow(
                        key = key,
                        title = category,
                        subtitle = if (hideValues) "••% do disponível" else rowSubtitle.text,
                        subtitleIsAlert = !hideValues && rowSubtitle.isAlert,
                        plannedCents = plannedCents,
                        availableCents = availableCents,
                        remainingCents = remainingCents,
                        hideValues = hideValues,
                        onPlannedChange = { newCents -> onPlannedChange(category, newCents) },
                        onPlannedChangeFinished = { onPlannedChangeFinished(category) },
                        onEditValue = { onEditValue(category) },
                        onNoRemaining = onNoRemaining
                    )
                }
            }

            if (hasHiddenCategories) {
                Spacer(modifier = Modifier.height(12.dp))
                DashedAddCategoryButton(onClick = onAddCategoryClick)
            }
        }
    }
}

@Composable
private fun UnbudgetedSpendBanner(
    category: String,
    spentCents: Long,
    hideValues: Boolean = false,
    onBudgetClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val formattedSpent = remember(spentCents, hideValues) {
        MoneyUtil.formatBrl(MoneyUtil.fromCents(spentCents), hideValues)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shape = RoundedCornerShape(14.dp),
        color = colors.alertaBg,
        border = BorderStroke(1.dp, colors.alerta.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = colors.alerta,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Você gastou $formattedSpent em $category este mês e não há valor planejado.",
                style = typography.meta,
                color = colors.tx,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onBudgetClick,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = "Orçar",
                    style = typography.meta,
                    fontWeight = FontWeight.Bold,
                    color = colors.alerta,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun DashedAddCategoryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    DashedActionButton(
        label = "Adicionar categoria",
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
private fun DashedActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val borderColor = colors.ctl
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeWidthPx = 1.5.dp.toPx()
            val halfStroke = strokeWidthPx / 2f
            val cornerRadiusPx = 14.dp.toPx()
            val dashOnPx = 6.dp.toPx()
            val dashOffPx = 4.dp.toPx()
            drawRoundRect(
                color = borderColor,
                topLeft = Offset(halfStroke, halfStroke),
                size = Size(
                    width = (size.width - strokeWidthPx).coerceAtLeast(0f),
                    height = (size.height - strokeWidthPx).coerceAtLeast(0f)
                ),
                cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                style = Stroke(
                    width = strokeWidthPx,
                    pathEffect = PathEffect.dashPathEffect(
                        intervals = floatArrayOf(dashOnPx, dashOffPx),
                        phase = 0f
                    )
                )
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = null,
                tint = colors.tx2,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = typography.meta,
                fontWeight = FontWeight.SemiBold,
                color = colors.tx2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCategoryBottomSheet(
    layerTitle: String,
    hiddenCategories: List<String>,
    spentByCategory: Map<String, Long>,
    hideValues: Boolean = false,
    onSelectCategory: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.card,
        contentColor = colors.tx
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Adicionar em $layerTitle",
                style = typography.sectionTitle,
                color = colors.tx,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            hiddenCategories.forEach { category ->
                val norm = CategoryCatalog.normalizeCategory(category)
                val key = CategoryCatalog.categoryKeyOf(norm, comoContaFixa = false)
                val spentCents = spentByCategory[norm] ?: 0L

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectCategory(norm) }
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CategoryIconBadge(
                        key = key,
                        size = 36.dp,
                        iconSize = 20.dp
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = category,
                            style = typography.rowTitle,
                            color = colors.tx,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (spentCents > 0L) {
                            val formattedSpent = MoneyUtil.formatBrl(MoneyUtil.fromCents(spentCents), hideValues)
                            Text(
                                text = "gasto este mês $formattedSpent",
                                style = typography.meta,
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
}

@Composable
private fun BudgetEditorBottomBar(
    canSave: Boolean,
    incomeCents: Long,
    availableCents: Long,
    remainingCents: Long,
    hideValues: Boolean = false,
    onSaveClick: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    val disabledReasonText = when {
        canSave -> null
        incomeCents <= 0L -> "Informe sua renda do mês para salvar"
        availableCents < 0L -> "Déficit de ${MoneyUtil.formatBrlCents(-availableCents, hideValues)}: ajuste receitas ou contas fixas"
        availableCents == 0L -> "Sem valor disponível após contas fixas"
        remainingCents < 0L -> "Reduza ${MoneyUtil.formatBrlCents(-remainingCents, hideValues)} para salvar"
        else -> null
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (disabledReasonText != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = colors.despesa,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = disabledReasonText,
                        style = typography.meta,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.despesa
                    )
                }
            }

            Button(
                onClick = onSaveClick,
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                    disabledContainerColor = colors.card2,
                    disabledContentColor = colors.tx2
                )
            ) {
                Text(
                    text = "Salvar orçamento",
                    style = typography.rowTitle,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun BudgetEditorTopBar(
    monthTitle: String,
    onBack: () -> Unit
) {
    val colors = FinanceTheme.colors
    val typography = FinanceTheme.typography

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.bg
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.ChevronLeft,
                    contentDescription = "Voltar",
                    tint = colors.tx
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Orçamento",
                    style = typography.screenTitle,
                    color = colors.tx,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = monthTitle,
                    style = typography.meta,
                    color = colors.tx2,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
