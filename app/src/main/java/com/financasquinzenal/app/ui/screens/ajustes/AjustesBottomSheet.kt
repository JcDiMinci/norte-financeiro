package com.financasquinzenal.app.ui.screens.ajustes

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.financasquinzenal.app.BuildConfig
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.CustomCategory
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.rules.BACKUP_REMINDER_INTERVAL_DAYS
import com.financasquinzenal.app.domain.rules.availableCents
import com.financasquinzenal.app.domain.rules.effectiveCreditCardsOf
import com.financasquinzenal.app.domain.rules.evaluateBackupReminderStatus
import com.financasquinzenal.app.domain.rules.formatBackupDateBr
import com.financasquinzenal.app.domain.rules.formatBackupStatusSubtitle
import com.financasquinzenal.app.domain.rules.migrateAllocationFromPercentages
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.security.BiometricLockHelper
import com.financasquinzenal.app.ui.components.BankIconBadge
import com.financasquinzenal.app.ui.components.CategoryIconBadge
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.TnumText
import com.financasquinzenal.app.ui.screens.common.calcularTetoDiarioUnificado
import com.financasquinzenal.app.ui.screens.common.calculateMonthlySnapshot
import com.financasquinzenal.app.ui.theme.AppThemeController
import com.financasquinzenal.app.ui.theme.AppThemeMode
import com.financasquinzenal.app.ui.theme.FinanceTheme
import com.financasquinzenal.app.ui.theme.financeColorsFor
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

internal fun shouldPersistAjustesOnExit(
    isDirty: Boolean,
    candidate: AppSettings,
    persisted: AppSettings
): Boolean = isDirty && candidate != persisted

internal fun validateAjustesPaymentDays(
    mensalUnico: Boolean,
    diaUnicoStr: String,
    diaQ1Str: String,
    diaQ2Str: String
): String? {
    return if (mensalUnico) {
        val dia = diaUnicoStr.toIntOrNull()
        if (dia == null || dia !in 1..31) {
            "Informe o dia do pagamento entre 1 e 31."
        } else null
    } else {
        val q1 = diaQ1Str.toIntOrNull()
        val q2 = diaQ2Str.toIntOrNull()
        when {
            q1 == null || q1 !in 1..31 || q2 == null || q2 !in 1..31 ->
                "Informe os dias das duas parcelas entre 1 e 31."
            q2 < 2 ->
                "O dia da 2ª parcela deve ser a partir do dia 2."
            q1 >= q2 ->
                "O dia da 1ª parcela deve ser menor que o dia da 2ª parcela."
            else -> null
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AjustesBottomSheet(
    mesAtual: YearMonth,
    state: FinanceUiState,
    onSaveSettings: (AppSettings) -> Unit,
    onUpsertGoal: (GoalItem) -> Unit = {},
    onDeleteGoal: (String) -> Unit = {},
    onExportBackupJson: () -> Unit,
    onRestoreBackupJson: () -> Unit,
    onRestoreAutoSnapshot: () -> Unit = {},
    hasAutoSnapshot: Boolean = false,
    onExportCsv: () -> Unit = {},
    onClose: () -> Unit,
    onTestReminder: () -> Unit = {},
    onOpenBudgetEditor: () -> Unit = {},
    onUpsertCreditCard: (CreditCard) -> Unit = {},
    onDeleteCreditCard: (String) -> Unit = {},
    onUpsertCustomCategory: (CustomCategory) -> Boolean = { true },
    onDeleteCustomCategory: (String) -> Unit = {},
    referenceDate: LocalDate = LocalDate.now()
) {
    val colors = FinanceTheme.colors
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val s = state.settings
    val ocultar = s.ocultarSaldos
    val snapshot = remember(mesAtual, state, referenceDate) {
        calculateMonthlySnapshot(mesAtual, state, hojeYm = YearMonth.from(referenceDate))
    }

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Finanças | 1 = Sistema

    // Estados locais preservados em rotação e sincronizados com `s` apenas quando não há edição ativa (MLH-18)
    var isDirty by rememberSaveable { mutableStateOf(false) }
    var mensalUnico by rememberSaveable { mutableStateOf(s.mensalUnico) }
    var sal01Cents by rememberSaveable { mutableLongStateOf(MoneyUtil.toCents(s.salarioDia01)) }
    var sal15Cents by rememberSaveable { mutableLongStateOf(MoneyUtil.toCents(s.salarioDia15)) }
    var diaPagUnicoStr by rememberSaveable { mutableStateOf(s.diaPagamentoUnico.toString()) }
    var diaPagQ1Str by rememberSaveable { mutableStateOf(s.diaPagamentoQ1.toString()) }
    var diaPagQ2Str by rememberSaveable { mutableStateOf(s.diaPagamentoQ2.toString()) }

    var lembretesAtivos by rememberSaveable { mutableStateOf(s.lembretesAtivos) }
    var lembreteHora by rememberSaveable { mutableIntStateOf(s.lembreteHora) }
    var lembreteDiasAntecedencia by rememberSaveable { mutableIntStateOf(s.lembreteDiasAntecedencia) }

    var biometricLockEnabled by rememberSaveable { mutableStateOf(s.biometricLockEnabled) }
    var biometricErrorMsg by rememberSaveable { mutableStateOf<String?>(null) }
    var deviceHasSecurity by remember { mutableStateOf(BiometricLockHelper.isDeviceSecure(context)) }
    var pendingTestReminderAfterPermission by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                deviceHasSecurity = BiometricLockHelper.isDeviceSecure(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedThemeName by rememberSaveable { mutableStateOf(s.themeMode) }
    val selectedThemeMode = remember(selectedThemeName) {
        AppThemeMode.fromCode(selectedThemeName)
    }
    var showConfirmRestoreSnapshotDialog by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(s) {
        if (!isDirty) {
            mensalUnico = s.mensalUnico
            sal01Cents = MoneyUtil.toCents(s.salarioDia01)
            sal15Cents = MoneyUtil.toCents(s.salarioDia15)
            diaPagUnicoStr = s.diaPagamentoUnico.toString()
            diaPagQ1Str = s.diaPagamentoQ1.toString()
            diaPagQ2Str = s.diaPagamentoQ2.toString()
            lembretesAtivos = s.lembretesAtivos
            lembreteHora = s.lembreteHora
            lembreteDiasAntecedencia = s.lembreteDiasAntecedencia
            biometricLockEnabled = s.biometricLockEnabled
            selectedThemeName = s.themeMode
        }
    }

    val paymentDaysError = remember(mensalUnico, diaPagUnicoStr, diaPagQ1Str, diaPagQ2Str) {
        validateAjustesPaymentDays(mensalUnico, diaPagUnicoStr, diaPagQ1Str, diaPagQ2Str)
    }
    val diaPagamentoInvalido = paymentDaysError != null
    val hasValidationError = diaPagamentoInvalido

    val receitaPreview = remember(sal01Cents, sal15Cents, mensalUnico, snapshot.receitas, mesAtual, state) {
        val previewSettings = s.copy(
            salarioDia01 = MoneyUtil.fromCents(sal01Cents),
            salarioDia15 = if (mensalUnico) MoneyUtil.ZERO else MoneyUtil.fromCents(sal15Cents),
            mensalUnico = mensalUnico
        )
        com.financasquinzenal.app.domain.rules.baseIncomeOf(
            state = state.copy(settings = previewSettings),
            txsDoMes = snapshot.receitas,
            mesAtual = mesAtual
        )
    }

    val receitaCents = MoneyUtil.toCents(receitaPreview).coerceAtLeast(0L)
    val fixCents = MoneyUtil.toCents(snapshot.fixTotal).coerceAtLeast(0L)
    val disponivelCents = availableCents(receitaCents, fixCents).coerceAtLeast(0L)

    val savedAllocation = remember(s.budgetAllocation, receitaCents) {
        if (s.budgetAllocation.isLegacy) {
            migrateAllocationFromPercentages(
                legacyPercentages = s.budgetAllocation.legacyPercentages ?: emptyMap(),
                legacyGoalsPercentage = s.budgetAllocation.legacyGoalsPercentage,
                incomeCents = receitaCents
            )
        } else {
            s.budgetAllocation
        }
    }

    val savedDistributedCents = remember(savedAllocation) {
        val categoriasCents = CategoryCatalog.displayOrder
            .sumOf { savedAllocation.plannedCentsFor(it) }
        savedAllocation.goalCents.coerceAtLeast(0L) + categoriasCents
    }
    val hasSavedBudget = !savedAllocation.isEmpty && savedDistributedCents > 0L
    val distributedPercent = remember(savedDistributedCents, disponivelCents) {
        if (disponivelCents <= 0L) 0
        else ((savedDistributedCents * 100.0) / disponivelCents.toDouble()).roundToInt().coerceAtLeast(0)
    }

    fun buildSettingsSnapshot(
        overrideBiometric: Boolean = biometricLockEnabled,
        overrideThemeMode: String = selectedThemeMode.code
    ): AppSettings {
        val diaUnicoFinal = diaPagUnicoStr.toIntOrNull()?.coerceIn(1, 31) ?: s.diaPagamentoUnico
        val diaQ1Final = diaPagQ1Str.toIntOrNull()?.coerceIn(1, 31) ?: s.diaPagamentoQ1
        val diaQ2Final = diaPagQ2Str.toIntOrNull()?.coerceIn(1, 31) ?: s.diaPagamentoQ2
        val tetoUnificado = calcularTetoDiarioUnificado(
            baseRenda = receitaPreview,
            fixTotal = snapshot.fixTotal,
            allocation = s.budgetAllocation
        )
        return s.copy(
            salarioDia01 = MoneyUtil.fromCents(sal01Cents),
            salarioDia15 = if (mensalUnico) MoneyUtil.ZERO else MoneyUtil.fromCents(sal15Cents),
            tetoVariavel = tetoUnificado,
            lembretesAtivos = lembretesAtivos,
            lembreteHora = lembreteHora,
            lembreteMinuto = s.lembreteMinuto,
            lembreteDiasAntecedencia = lembreteDiasAntecedencia,
            budgetAllocation = s.budgetAllocation,
            biometricLockEnabled = overrideBiometric,
            themeMode = overrideThemeMode,
            mensalUnico = mensalUnico,
            diaPagamentoUnico = diaUnicoFinal,
            diaPagamentoQ1 = diaQ1Final,
            diaPagamentoQ2 = diaQ2Final
        )
    }

    fun saveUnifiedSettings(
        overrideBiometric: Boolean = biometricLockEnabled,
        overrideThemeMode: String = selectedThemeMode.code,
        allowSystemOnlyFallback: Boolean = false
    ) {
        if (hasValidationError) {
            if (allowSystemOnlyFallback) {
                val systemOnly = s.copy(
                    biometricLockEnabled = overrideBiometric,
                    themeMode = overrideThemeMode
                )
                if (systemOnly != s) {
                    onSaveSettings(systemOnly)
                }
            }
            return
        }
        val updated = buildSettingsSnapshot(
            overrideBiometric = overrideBiometric,
            overrideThemeMode = overrideThemeMode
        )
        isDirty = false
        if (updated != s) {
            onSaveSettings(updated)
        }
    }

    val latestSettingsState = rememberUpdatedState(s)
    val latestSnapshotState = rememberUpdatedState(
        remember(
            sal01Cents, sal15Cents, mensalUnico, diaPagUnicoStr, diaPagQ1Str, diaPagQ2Str,
            lembretesAtivos, lembreteHora,
            lembreteDiasAntecedencia, biometricLockEnabled, selectedThemeMode,
            receitaPreview, snapshot.fixTotal, s
        ) { buildSettingsSnapshot() }
    )
    val latestIsDirtyState = rememberUpdatedState(isDirty)
    val latestHasValidationError = rememberUpdatedState(hasValidationError)

    LaunchedEffect(
        isDirty,
        hasValidationError,
        sal01Cents,
        sal15Cents,
        mensalUnico,
        diaPagUnicoStr,
        diaPagQ1Str,
        diaPagQ2Str,
        lembretesAtivos,
        lembreteHora,
        lembreteDiasAntecedencia,
        biometricLockEnabled,
        selectedThemeMode
    ) {
        if (!hasValidationError && shouldPersistAjustesOnExit(latestIsDirtyState.value, latestSnapshotState.value, latestSettingsState.value)) {
            delay(450L)
            if (!latestHasValidationError.value && shouldPersistAjustesOnExit(latestIsDirtyState.value, latestSnapshotState.value, latestSettingsState.value)) {
                isDirty = false
                onSaveSettings(latestSnapshotState.value)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val candidate = latestSnapshotState.value
            if (!latestHasValidationError.value && shouldPersistAjustesOnExit(latestIsDirtyState.value, candidate, latestSettingsState.value)) {
                onSaveSettings(candidate)
            }
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val runTest = pendingTestReminderAfterPermission
        pendingTestReminderAfterPermission = false
        lembretesAtivos = granted
        isDirty = true
        if (granted && runTest) {
            onTestReminder()
        }
    }

    var editingCard by remember { mutableStateOf<CreditCard?>(null) }
    var isNewCard by remember { mutableStateOf(false) }
    var cardPendingDelete by remember { mutableStateOf<CreditCard?>(null) }
    var editingCategory by remember { mutableStateOf<CustomCategory?>(null) }
    var isNewCategory by remember { mutableStateOf(false) }
    var categoryPendingDelete by remember { mutableStateOf<CustomCategory?>(null) }
    val creditCards = remember(state.creditCards, s.diaFechamentoCartao, s.diaVencimentoCartao) {
        effectiveCreditCardsOf(state)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 20.dp)
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // CABEÇALHO + ABAS (FINANÇAS | SISTEMA)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Configurações",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.4).sp,
                            color = colors.textPrimary
                        )
                        Text(
                            text = if (selectedTab == 0) {
                                "Orçamento, salários, cartões e categorias"
                            } else {
                                "Tema visual, biometria, lembretes e backup dos dados"
                            },
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    }
                    Surface(
                        onClick = onClose,
                        shape = CircleShape,
                        color = colors.cardSecondary,
                        border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.7f))
                    ) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Fechar",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = CircleShape,
                    color = colors.cardSecondary,
                    border = BorderStroke(1.dp, colors.cardBorder.copy(alpha = 0.7f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup()
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val tabs = listOf(
                            Triple(0, "Finanças", Icons.Filled.AccountBalanceWallet),
                            Triple(1, "Sistema", Icons.Filled.Tune)
                        )
                        tabs.forEach { (idx, label, icon) ->
                            val isSel = selectedTab == idx
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .clip(CircleShape)
                                    .background(if (isSel) colors.primary else Color.Transparent)
                                    .selectable(
                                        selected = isSel,
                                        role = Role.Tab,
                                        onClick = { selectedTab = idx }
                                    )
                                    .padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (isSel) colors.onPrimary else colors.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold,
                                    color = if (isSel) colors.onPrimary else colors.textSecondary
                                )
                            }
                        }
                    }
                }
            }
        }

        if (selectedTab == 0) {
            // ================================================================
            // ABA 0: FINANÇAS
            // ================================================================

            // 1. RESUMO DO ORÇAMENTO DO MÊS
            item {
                CleanCard {
                    Text(
                        text = "Orçamento do mês",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textPrimary
                    )
                    Spacer(Modifier.height(8.dp))

                    if (hasSavedBudget) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(colors.cardSecondary)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Disponível",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                                TnumText(
                                    text = MoneyUtil.formatBrl(MoneyUtil.fromCents(disponivelCents), ocultar),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = if (ocultar) "Distribuído •••" else "Distribuído $distributedPercent%",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                                TnumText(
                                    text = MoneyUtil.formatBrl(MoneyUtil.fromCents(savedDistributedCents), ocultar),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors.primary
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        FilledTonalButton(
                            onClick = onOpenBudgetEditor,
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.cardSecondary,
                                contentColor = colors.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Editar orçamento",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    } else {
                        Text(
                            text = "Você ainda não distribuiu o orçamento.",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = onOpenBudgetEditor,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = "Distribuir orçamento",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // 2. SALÁRIOS
            item {
                CleanCard {
                    Text("Salários", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(colors.cardSecondary)
                            .toggleable(
                                value = mensalUnico,
                                role = Role.Switch,
                                onValueChange = { checked ->
                                    mensalUnico = checked
                                    if (checked) sal15Cents = 0L
                                    isDirty = true
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Modo mensal único",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Oculta divisão por quinzenas e usa salário único no mês",
                                fontSize = 11.sp,
                                color = colors.textSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = mensalUnico,
                            onCheckedChange = null
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    CentsMaskedField(
                        centsRaw = sal01Cents,
                        onCentsChange = {
                            sal01Cents = it
                            isDirty = true
                        },
                        label = if (mensalUnico) "Salário Mensal" else "Salário 1ª Quinzena"
                    )
                    if (mensalUnico) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = diaPagUnicoStr,
                            onValueChange = {
                                diaPagUnicoStr = it.filter { ch -> ch.isDigit() }.take(2)
                                isDirty = true
                            },
                            label = { Text("Dia do pagamento (1 a 31)") },
                            isError = diaPagamentoInvalido,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Spacer(Modifier.height(8.dp))
                        CentsMaskedField(
                            centsRaw = sal15Cents,
                            onCentsChange = {
                                sal15Cents = it
                                isDirty = true
                            },
                            label = "Salário 2ª Quinzena"
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = diaPagQ1Str,
                                onValueChange = {
                                    diaPagQ1Str = it.filter { ch -> ch.isDigit() }.take(2)
                                    isDirty = true
                                },
                                label = { Text("Dia 1ª parcela") },
                                isError = diaPagamentoInvalido,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = diaPagQ2Str,
                                onValueChange = {
                                    diaPagQ2Str = it.filter { ch -> ch.isDigit() }.take(2)
                                    isDirty = true
                                },
                                label = { Text("Dia 2ª parcela") },
                                isError = diaPagamentoInvalido,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (paymentDaysError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = paymentDaysError,
                            fontSize = 11.sp,
                            color = colors.expense,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // 3. CARTÃO DE CRÉDITO
            item {
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Cartões de crédito (${creditCards.size})",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            isNewCard = true
                            editingCard = CreditCard(
                                id = UUID.randomUUID().toString(),
                                nome = "",
                                diaFechamento = 8,
                                diaVencimento = 15,
                                isDefault = false
                            )
                        }) {
                            Text("+ Novo cartão", color = colors.primary)
                        }
                    }
                    Text(
                        text = "Compras feitas a partir do dia de fechamento entram automaticamente na fatura seguinte.",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    if (creditCards.isEmpty()) {
                        Text(
                            text = "Nenhum cartão cadastrado. Toque em '+ Novo cartão' para adicionar.",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                    }
                    creditCards.forEachIndexed { idx, card ->
                        if (idx > 0) {
                            HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.cardBorder.copy(alpha = 0.6f))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            BankIconBadge(card = card, size = 32.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = card.nome,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary
                                    )
                                    if (card.isDefault) {
                                        Surface(
                                            shape = CircleShape,
                                            color = colors.primary.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = "Padrão",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.primary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (card.isArchived) {
                                        Surface(
                                            shape = CircleShape,
                                            color = colors.cardSecondary
                                        ) {
                                            Text(
                                                text = "Arquivado",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.textSecondary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = if (card.limite > MoneyUtil.ZERO) {
                                        "Fecha dia ${card.diaFechamento} · Vence dia ${card.diaVencimento} · Limite ${MoneyUtil.formatBrl(card.limite, state.settings.ocultarSaldos)}"
                                    } else {
                                        "Fecha dia ${card.diaFechamento} · Vence dia ${card.diaVencimento}"
                                    },
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                            IconButton(onClick = {
                                isNewCard = false
                                editingCard = card
                            }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Editar cartão ${card.nome}", tint = colors.textSecondary)
                            }
                            IconButton(onClick = { cardPendingDelete = card }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Excluir cartão ${card.nome}", tint = colors.expense)
                            }
                        }
                    }
                }
            }

            // 4.5 CATEGORIAS PERSONALIZADAS
            item {
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Categorias personalizadas (${state.customCategories.size})",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            isNewCategory = true
                            editingCategory = CustomCategory(
                                id = UUID.randomUUID().toString(),
                                nome = "",
                                layer = CategoryLayer.FLEXIBLE,
                                iconKey = CategoryKey.OUTROS
                            )
                        }) {
                            Text("+ Nova", color = colors.primary)
                        }
                    }
                    if (state.customCategories.isEmpty()) {
                        Text(
                            text = "Crie categorias próprias (ex.: Pets, Viagem) para usar no orçamento, lançamentos e relatórios.",
                            fontSize = 12.sp,
                            color = colors.textSecondary
                        )
                    } else {
                        state.customCategories.forEachIndexed { idx, cat ->
                            if (idx > 0) {
                                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = colors.cardBorder.copy(alpha = 0.6f))
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CategoryIconBadge(key = cat.iconKey)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cat.nome,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = if (cat.layer == CategoryLayer.ESSENTIAL) "Essencial" else "Flexível",
                                        fontSize = 12.sp,
                                        color = colors.textSecondary
                                    )
                                }
                                IconButton(onClick = {
                                    isNewCategory = false
                                    editingCategory = cat
                                }) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Editar categoria ${cat.nome}", tint = colors.textSecondary)
                                }
                                IconButton(onClick = { categoryPendingDelete = cat }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Excluir categoria ${cat.nome}", tint = colors.expense)
                                }
                            }
                        }
                    }
                }
            }

            // BOTÃO DE SALVAMENTO DA ABA FINANÇAS
            item {
                Button(
                    onClick = {
                        if (!hasValidationError) {
                            if (isDirty) saveUnifiedSettings()
                            onClose()
                        }
                    },
                    enabled = !hasValidationError,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Concluir (salvo automaticamente)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        } else {
            // ================================================================
            // ABA 1: SISTEMA
            // ================================================================

            // 1. APARÊNCIA E TEMA DO APLICATIVO
            item {
                val selectedTheme = selectedThemeMode
                CleanCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Aparência e tema",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Escolha entre seguir o Android, Claro, Escuro ou temas especiais",
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.Palette,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(Modifier.height(10.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppThemeMode.entries.forEach { modeOption ->
                            val isSelected = selectedTheme == modeOption
                            val previewPalette = when (modeOption) {
                                AppThemeMode.SISTEMA -> null
                                else -> financeColorsFor(modeOption)
                            }

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .selectable(
                                        selected = isSelected,
                                        role = Role.RadioButton,
                                        onClick = {
                                            selectedThemeName = modeOption.code
                                            AppThemeController.selectMode(modeOption)
                                            saveUnifiedSettings(
                                                overrideThemeMode = modeOption.code,
                                                allowSystemOnlyFallback = true
                                            )
                                        }
                                    ),
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) colors.primary.copy(alpha = 0.12f) else colors.cardSecondary,
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) colors.primary else colors.cardBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    if (previewPalette != null) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            listOf(
                                                previewPalette.hero,
                                                previewPalette.bg,
                                                previewPalette.primary,
                                                previewPalette.receita
                                            ).forEach { swatch ->
                                                Box(
                                                    modifier = Modifier
                                                        .size(15.dp)
                                                        .clip(CircleShape)
                                                        .background(swatch)
                                                        .border(1.dp, colors.cardBorder.copy(alpha = 0.7f), CircleShape)
                                                )
                                            }
                                        }
                                    } else {
                                        Icon(
                                            imageVector = Icons.Filled.BrightnessAuto,
                                            contentDescription = null,
                                            tint = if (isSelected) colors.primary else colors.textSecondary,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = modeOption.label,
                                            fontSize = 14.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                            color = if (isSelected) colors.primary else colors.textPrimary
                                        )
                                        Text(
                                            text = modeOption.subtitle,
                                            fontSize = 11.sp,
                                            color = colors.textSecondary
                                        )
                                    }

                                    Icon(
                                        imageVector = if (isSelected) Icons.Filled.RadioButtonChecked else Icons.Filled.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isSelected) colors.primary else colors.textSecondary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 2. SEGURANÇA E BIOMETRIA
            item {
                CleanCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .toggleable(
                                value = biometricLockEnabled,
                                role = Role.Switch,
                                onValueChange = { wantEnable ->
                                    if (wantEnable && !deviceHasSecurity) {
                                        biometricLockEnabled = false
                                        biometricErrorMsg = "Configure um PIN, senha ou biometria nas configurações do Android primeiro."
                                    } else {
                                        biometricErrorMsg = null
                                        biometricLockEnabled = wantEnable
                                        saveUnifiedSettings(
                                            overrideBiometric = wantEnable,
                                            allowSystemOnlyFallback = true
                                        )
                                    }
                                }
                            )
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (biometricLockEnabled) colors.primary.copy(alpha = 0.14f)
                                        else colors.cardSecondary
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Fingerprint,
                                    contentDescription = null,
                                    tint = if (biometricLockEnabled) colors.primary else colors.textSecondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Bloqueio por biometria",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "Exigir digital, rosto ou senha ao abrir o app (também oculta valores no widget e notificações)",
                                    fontSize = 12.sp,
                                    color = colors.textSecondary
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = biometricLockEnabled,
                            onCheckedChange = null
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    !deviceHasSecurity -> colors.alertContainer
                                    biometricLockEnabled -> colors.income.copy(alpha = 0.14f)
                                    else -> colors.cardSecondary
                                }
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                !deviceHasSecurity -> Icons.Filled.Warning
                                biometricLockEnabled -> Icons.Filled.Lock
                                else -> Icons.Filled.LockOpen
                            },
                            contentDescription = null,
                            tint = when {
                                !deviceHasSecurity -> colors.alert
                                biometricLockEnabled -> colors.income
                                else -> colors.textSecondary
                            },
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = when {
                                !deviceHasSecurity -> "Nenhuma senha ou biometria cadastrada no sistema Android"
                                biometricLockEnabled -> "Proteção ativa e salva automaticamente"
                                else -> "Bloqueio desativado"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = when {
                                !deviceHasSecurity -> colors.alert
                                biometricLockEnabled -> colors.income
                                else -> colors.textSecondary
                            }
                        )
                    }

                    if (biometricErrorMsg != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = biometricErrorMsg!!,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = colors.expense
                        )
                    }
                }
            }

            // 3. NOTIFICAÇÕES E LEMBRETES
            item {
                CleanCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .toggleable(
                                value = lembretesAtivos,
                                role = Role.Switch,
                                onValueChange = { wantEnable ->
                                    if (wantEnable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val granted = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                                                PackageManager.PERMISSION_GRANTED
                                        if (granted) {
                                            lembretesAtivos = true
                                            isDirty = true
                                        } else {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    } else {
                                        lembretesAtivos = wantEnable
                                        isDirty = true
                                    }
                                }
                            )
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Lembretes de vencimento",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "Notificação diária para contas fixas e fatura pendentes",
                                fontSize = 12.sp,
                                color = colors.textSecondary
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = lembretesAtivos,
                            onCheckedChange = null
                        )
                    }

                    AnimatedVisibility(visible = lembretesAtivos) {
                        Column {
                            Spacer(Modifier.height(8.dp))
                            Text("Antecedência do aviso", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    Pair(0, "No dia"),
                                    Pair(1, "1 dia antes"),
                                    Pair(2, "2 dias antes"),
                                    Pair(3, "3 dias antes")
                                ).forEach { (dias, labelDias) ->
                                    FilterChip(
                                        selected = lembreteDiasAntecedencia == dias,
                                        onClick = {
                                            lembreteDiasAntecedencia = dias
                                            isDirty = true
                                        },
                                        label = { Text(labelDias, fontSize = 11.sp) },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                }
                            }

                            Spacer(Modifier.height(8.dp))
                            Text("Horário diário", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                            Spacer(Modifier.height(4.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(8, 9, 12, 18).forEach { h ->
                                    FilterChip(
                                        selected = lembreteHora == h,
                                        onClick = {
                                            lembreteHora = h
                                            isDirty = true
                                        },
                                        label = { Text(String.format("%02d:00", h), fontSize = 11.sp) },
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (!lembretesAtivos) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Ative os lembretes acima para escolher a antecedência e o horário.",
                            fontSize = 11.sp,
                            color = colors.textSecondary
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                            ) {
                                pendingTestReminderAfterPermission = true
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onTestReminder()
                            }
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Testar aviso", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // 4. BACKUP E EXPORTAÇÃO
            item {
                val backupStatus = remember(state, referenceDate) {
                    evaluateBackupReminderStatus(state, hoje = referenceDate)
                }
                val isRecent = backupStatus.lastBackupDate != null &&
                    (backupStatus.daysSinceLastBackup ?: Long.MAX_VALUE) < BACKUP_REMINDER_INTERVAL_DAYS
                val isOverdue = (backupStatus.lastBackupDate != null && !isRecent) || backupStatus.shouldShowBanner
                val statusSubtitle = buildString {
                    append(formatBackupStatusSubtitle(backupStatus))
                    if (backupStatus.isSnoozed && backupStatus.snoozedUntil != null) {
                        append(" · adiado até ")
                        append(formatBackupDateBr(backupStatus.snoozedUntil))
                    }
                }
                CleanCard {
                    Text("Backup dos dados", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.textPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Salve um arquivo .json antes de reinstalar ou atualizar o APK para manter todos os seus lançamentos, metas e contas. O lembrete automático aparece após $BACKUP_REMINDER_INTERVAL_DAYS dias sem backup.",
                        fontSize = 12.sp,
                        color = colors.textSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                when {
                                    isRecent -> colors.income.copy(alpha = 0.14f)
                                    isOverdue -> colors.alertContainer
                                    else -> colors.cardSecondary
                                }
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = when {
                                isRecent -> Icons.Filled.CheckCircle
                                isOverdue -> Icons.Filled.Warning
                                else -> Icons.Filled.Info
                            },
                            contentDescription = null,
                            tint = when {
                                isRecent -> colors.income
                                isOverdue -> colors.alert
                                else -> colors.textSecondary
                            },
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = statusSubtitle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = when {
                                isRecent -> colors.income
                                isOverdue -> colors.alert
                                else -> colors.textSecondary
                            }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = onExportBackupJson,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Salvar backup completo (.json)", fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            isDirty = false
                            onRestoreBackupJson()
                        },
                        shape = CircleShape,
                        border = BorderStroke(1.dp, colors.primary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Filled.Restore, contentDescription = null, tint = colors.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Restaurar backup (.json)", color = colors.primary, fontWeight = FontWeight.SemiBold)
                    }
                    if (hasAutoSnapshot) {
                        Spacer(Modifier.height(8.dp))
                        FilledTonalButton(
                            onClick = { showConfirmRestoreSnapshotDialog = true },
                            shape = CircleShape,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.cardSecondary,
                                contentColor = colors.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                        ) {
                            Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Restaurar último ponto de segurança", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            item {
                Button(
                    onClick = {
                        if (!hasValidationError) {
                            if (isDirty) saveUnifiedSettings()
                            onClose()
                        }
                    },
                    enabled = !hasValidationError,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 50.dp)
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Concluir (salvo automaticamente)",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp, bottom = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Norte Financeiro · v${BuildConfig.VERSION_NAME}",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "Nomes e cores de instituições financeiras são usados apenas para identificação visual. Este aplicativo não possui vínculo, parceria ou afiliação com nenhum banco ou emissora de cartão.",
                        fontSize = 10.5.sp,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    if (showConfirmRestoreSnapshotDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmRestoreSnapshotDialog = false },
            containerColor = colors.card,
            title = {
                Text(
                    text = "Restaurar último ponto de segurança?",
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "Isso restaurará todos os dados para o último ponto automático salvo (antes da última importação ou quitação de fatura). Alterações feitas após esse momento serão substituídas — um backup automático atual será salvo antes. Se quiser apenas reabrir uma fatura paga, use o botão 'Reabrir' em Lançamentos → Crédito.",
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmRestoreSnapshotDialog = false
                        isDirty = false
                        onRestoreAutoSnapshot()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    )
                ) {
                    Text("Restaurar ponto", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmRestoreSnapshotDialog = false }) {
                    Text("Cancelar", color = colors.textSecondary)
                }
            }
        )
    }

    cardPendingDelete?.let { cDel ->
        AlertDialog(
            onDismissRequest = { cardPendingDelete = null },
            containerColor = colors.card,
            title = {
                Text(
                    text = "Excluir cartão?",
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "Deseja excluir '${cDel.nome}'? Só é possível excluir cartões sem lançamentos, contas fixas ou pagamentos vinculados.",
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCreditCard(cDel.id)
                        cardPendingDelete = null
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
                TextButton(onClick = { cardPendingDelete = null }) {
                    Text("Cancelar", color = colors.textSecondary)
                }
            }
        )
    }

    editingCard?.let { c ->
        CreditCardEditorDialog(
            initialCard = c,
            isNew = isNewCard,
            canToggleDefault = !isNewCard && !c.isDefault || (isNewCard && creditCards.isNotEmpty()),
            existingCards = creditCards,
            onDismiss = { editingCard = null },
            onSave = { updated ->
                onUpsertCreditCard(updated)
                editingCard = null
            }
        )
    }

    categoryPendingDelete?.let { catDel ->
        AlertDialog(
            onDismissRequest = { categoryPendingDelete = null },
            containerColor = colors.card,
            title = {
                Text(
                    text = "Excluir categoria?",
                    fontWeight = FontWeight.SemiBold,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "Deseja excluir '${catDel.nome}'? Lançamentos e contas fixas vinculados a ela serão movidos para 'Outros'.",
                    fontSize = 14.sp,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteCustomCategory(catDel.id)
                        categoryPendingDelete = null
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
                TextButton(onClick = { categoryPendingDelete = null }) {
                    Text("Cancelar", color = colors.textSecondary)
                }
            }
        )
    }

    editingCategory?.let { cat ->
        CustomCategoryEditorDialog(
            initialCategory = cat,
            isNew = isNewCategory,
            existingCategories = state.customCategories,
            onDismiss = { editingCategory = null },
            onSave = { updated ->
                val ok = onUpsertCustomCategory(updated)
                if (ok) editingCategory = null
                ok
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CustomCategoryEditorDialog(
    initialCategory: CustomCategory,
    isNew: Boolean,
    existingCategories: List<CustomCategory>,
    onDismiss: () -> Unit,
    onSave: (CustomCategory) -> Boolean
) {
    val colors = FinanceTheme.colors
    val iconOptions = CategoryCatalog.selectableCustomIconKeys
    var nome by rememberSaveable(initialCategory.id) { mutableStateOf(initialCategory.nome) }
    var layerCode by rememberSaveable(initialCategory.id) { mutableStateOf(initialCategory.layer.code) }
    var iconCode by rememberSaveable(initialCategory.id) { mutableStateOf(initialCategory.iconKey.code) }
    var erroMsg by rememberSaveable(initialCategory.id) { mutableStateOf<String?>(null) }

    val selectedLayer = CategoryLayer.fromCode(layerCode)
    val selectedIconKey = CategoryKey.fromCode(iconCode)

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.card,
        title = {
            Text(
                text = if (isNew) "Nova categoria" else "Editar categoria",
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = nome,
                    onValueChange = {
                        nome = it.take(32)
                        erroMsg = null
                    },
                    label = { Text("Nome da categoria") },
                    placeholder = { Text("Ex.: Pets, Veículo, Viagem, Família") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Grupo no orçamento", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = selectedLayer == CategoryLayer.ESSENTIAL,
                        onClick = { layerCode = CategoryLayer.ESSENTIAL.code },
                        label = { Text("Essencial", fontSize = 12.sp) },
                        shape = CircleShape
                    )
                    FilterChip(
                        selected = selectedLayer == CategoryLayer.FLEXIBLE,
                        onClick = { layerCode = CategoryLayer.FLEXIBLE.code },
                        label = { Text("Flexível", fontSize = 12.sp) },
                        shape = CircleShape
                    )
                }
                Text("Ícone e cor", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = colors.textSecondary)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    iconOptions.forEach { key ->
                        val isSel = selectedIconKey == key
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = if (isSel) 2.dp else 1.dp,
                                    color = if (isSel) colors.primary else colors.cardBorder,
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { iconCode = key.code }
                                .padding(4.dp)
                        ) {
                            CategoryIconBadge(key = key)
                        }
                    }
                }
                if (erroMsg != null) {
                    Text(
                        text = erroMsg!!,
                        fontSize = 12.sp,
                        color = colors.expense,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val nomeTrim = nome.trim()
                    if (nomeTrim.isEmpty()) {
                        erroMsg = "Informe o nome da categoria."
                        return@Button
                    }
                    if (CategoryCatalog.isBuiltInExpenseCategory(nomeTrim)) {
                        erroMsg = "Já existe uma categoria padrão com esse nome."
                        return@Button
                    }
                    val duplicate = existingCategories.any {
                        it.id != initialCategory.id && it.nome.equals(nomeTrim, ignoreCase = true)
                    }
                    if (duplicate) {
                        erroMsg = "Já existe uma categoria personalizada com esse nome."
                        return@Button
                    }
                    val ok = onSave(
                        initialCategory.copy(
                            nome = nomeTrim,
                            layer = selectedLayer,
                            iconKey = selectedIconKey
                        )
                    )
                    if (!ok) {
                        erroMsg = "Não foi possível salvar esta categoria."
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text("Salvar", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.textSecondary)
            }
        }
    )
}

@Composable
private fun CreditCardEditorDialog(
    initialCard: CreditCard,
    isNew: Boolean,
    canToggleDefault: Boolean,
    existingCards: List<CreditCard> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (CreditCard) -> Unit
) {
    val colors = FinanceTheme.colors
    var nome by rememberSaveable(initialCard.id) { mutableStateOf(initialCard.nome) }
    var fechamentoStr by rememberSaveable(initialCard.id) { mutableStateOf(initialCard.diaFechamento.toString()) }
    var vencimentoStr by rememberSaveable(initialCard.id) { mutableStateOf(initialCard.diaVencimento.toString()) }
    var limiteCents by rememberSaveable(initialCard.id) { mutableLongStateOf(MoneyUtil.toCents(initialCard.limite).coerceAtLeast(0L)) }
    var isDefault by rememberSaveable(initialCard.id) { mutableStateOf(initialCard.isDefault) }
    var erroMsg by rememberSaveable(initialCard.id) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        containerColor = colors.card,
        title = {
            Text(
                text = if (isNew) "Novo cartão de crédito" else "Editar cartão",
                fontWeight = FontWeight.Bold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nome,
                    onValueChange = {
                        nome = it
                        erroMsg = null
                    },
                    label = { Text("Nome do cartão") },
                    placeholder = { Text("Ex.: Nubank, Inter, Itaú") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = fechamentoStr,
                        onValueChange = {
                            fechamentoStr = it.filter { ch -> ch.isDigit() }.take(2)
                            erroMsg = null
                        },
                        label = { Text("Fechamento") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = vencimentoStr,
                        onValueChange = {
                            vencimentoStr = it.filter { ch -> ch.isDigit() }.take(2)
                            erroMsg = null
                        },
                        label = { Text("Vencimento") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f)
                    )
                }
                CentsMaskedField(
                    centsRaw = limiteCents,
                    onCentsChange = { limiteCents = it.coerceAtLeast(0L) },
                    label = "Limite do cartão (opcional)"
                )
                Text(
                    text = "Deixe R$ 0,00 se não quiser acompanhar o limite.",
                    fontSize = 11.sp,
                    color = colors.textSecondary
                )
                if (canToggleDefault) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .toggleable(
                                value = isDefault,
                                role = Role.Switch,
                                onValueChange = { isDefault = it }
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Definir como cartão padrão",
                            fontSize = 13.sp,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = isDefault, onCheckedChange = null)
                    }
                }
                if (erroMsg != null) {
                    Text(
                        text = erroMsg!!,
                        fontSize = 12.sp,
                        color = colors.expense,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val nomeTrim = nome.trim()
                    val fech = fechamentoStr.toIntOrNull()
                    val venc = vencimentoStr.toIntOrNull()
                    if (nomeTrim.isEmpty()) {
                        erroMsg = "Informe o nome do cartão."
                        return@Button
                    }
                    if (fech == null || fech !in 1..31 || venc == null || venc !in 1..31) {
                        erroMsg = "Fechamento e vencimento devem estar entre 1 e 31."
                        return@Button
                    }
                    val duplicate = existingCards.any {
                        it.id != initialCard.id && it.nome.equals(nomeTrim, ignoreCase = true)
                    }
                    if (duplicate) {
                        erroMsg = "Já existe um cartão cadastrado com esse nome."
                        return@Button
                    }
                    onSave(
                        initialCard.copy(
                            nome = nomeTrim,
                            diaFechamento = fech,
                            diaVencimento = venc,
                            isDefault = isDefault,
                            limite = MoneyUtil.fromCents(limiteCents)
                        )
                    )
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text("Salvar", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.textSecondary)
            }
        }
    )
}