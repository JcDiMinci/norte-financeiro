package com.financasquinzenal.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.MonthRolloverOffer
import com.financasquinzenal.app.domain.rules.buildBalanceAdjustmentTransaction
import com.financasquinzenal.app.domain.rules.calculateMonthRolloverOffer
import com.financasquinzenal.app.domain.rules.effectiveCreditCardsOf
import com.financasquinzenal.app.domain.rules.evaluateBackupReminderStatus
import com.financasquinzenal.app.domain.rules.formatMesCurtoRollover
import com.financasquinzenal.app.domain.rules.resolveCreditFabTargetCardId
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.notifications.ReminderScheduler
import com.financasquinzenal.app.security.BiometricLockHelper
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.home.FinanceBottomBar
import com.financasquinzenal.app.ui.home.FinanceFab
import com.financasquinzenal.app.ui.home.HomeScreen
import com.financasquinzenal.app.ui.home.HomeTopBar
import com.financasquinzenal.app.ui.home.MainAppViewModel
import com.financasquinzenal.app.ui.home.buildLiveBudgetUi
import com.financasquinzenal.app.ui.home.buildLiveHomeState
import com.financasquinzenal.app.ui.home.calculateRealizedBalance
import com.financasquinzenal.app.ui.screens.ajustes.AjustesBottomSheet
import com.financasquinzenal.app.ui.screens.common.calculateMonthlySnapshot
import com.financasquinzenal.app.ui.screens.credito.CreditCardEditorSheet
import com.financasquinzenal.app.ui.screens.credito.CreditoScreen
import com.financasquinzenal.app.ui.screens.lancamentos.FixedBillEditorDialog
import com.financasquinzenal.app.ui.screens.lancamentos.LancamentoBottomSheet
import com.financasquinzenal.app.ui.screens.lancamentos.LancamentosScreen
import com.financasquinzenal.app.ui.screens.metas.MetasScreen
import com.financasquinzenal.app.ui.screens.orcamento.BudgetEditorScreen
import com.financasquinzenal.app.ui.screens.orcamento.EditorEntry
import com.financasquinzenal.app.ui.screens.relatorios.RelatoriosScreen
import com.financasquinzenal.app.ui.theme.AppThemeController
import com.financasquinzenal.app.ui.theme.AppThemeMode
import com.financasquinzenal.app.ui.theme.FinancasQuinzenalDesignTheme
import com.financasquinzenal.app.ui.theme.FinanceTheme
import com.financasquinzenal.app.ui.theme.resolveActiveThemeMode
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_QUICK_LAUNCH = "com.financasquinzenal.app.ACTION_QUICK_LAUNCH"

        internal fun isQuickLaunchIntent(intent: Intent?): Boolean {
            if (intent == null) return false
            return intent.action == ACTION_QUICK_LAUNCH ||
                intent.getBooleanExtra(FinanceWidgetProvider.EXTRA_OPEN_LAUNCH, false)
        }
    }

    private var quickLaunchTrigger by mutableIntStateOf(0)

    private fun consumeQuickLaunchIntent(targetIntent: Intent?) {
        if (isQuickLaunchIntent(targetIntent)) {
            quickLaunchTrigger += 1
            if (targetIntent?.action == ACTION_QUICK_LAUNCH) {
                targetIntent.action = null
            }
            targetIntent?.removeExtra(FinanceWidgetProvider.EXTRA_OPEN_LAUNCH)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        consumeQuickLaunchIntent(intent)
        setContent {
            val context = LocalContext.current
            val lifecycleOwner = LocalLifecycleOwner.current
            val appViewModel: MainAppViewModel = viewModel()
            val store = appViewModel.store
            val persistedState by appViewModel.state.collectAsState()
            val systemDark = isSystemInDarkTheme()

            val persistedThemeMode = remember(persistedState.settings.themeMode) {
                AppThemeMode.fromCode(persistedState.settings.themeMode)
            }
            LaunchedEffect(persistedThemeMode) {
                if (AppThemeController.mode != persistedThemeMode) {
                    AppThemeController.selectMode(persistedThemeMode)
                }
            }

            val resolvedMode = resolveActiveThemeMode(
                selectedMode = persistedThemeMode,
                isSystemDark = systemDark
            )
            val isDarkTheme = resolvedMode == AppThemeMode.ESCURO

            var initialLockEvaluated by rememberSaveable { mutableStateOf(false) }
            var isAppUnlocked by rememberSaveable { mutableStateOf(false) }
            var promptLaunchedForCurrentLock by rememberSaveable { mutableStateOf(false) }
            var awaitingDeviceCredentialFallback by rememberSaveable { mutableStateOf(false) }
            var awaitingExternalSystemFlow by rememberSaveable { mutableStateOf(false) }
            var lockErrorMessage by rememberSaveable { mutableStateOf<String?>(null) }
            var openBudgetEditorAfterOnboarding by rememberSaveable { mutableStateOf(false) }
            val activeBiometricSignalRef = remember { object { var signal: CancellationSignal? = null } }

            // Estado de navegação e feedback elevado acima do bloqueio biométrico para sobreviver a ON_STOP e DocumentsUI (SAF)
            var selectedTab by rememberSaveable { mutableIntStateOf(0) }
            var lancamentosSubTab by rememberSaveable { mutableIntStateOf(0) }
            var mesAtual by rememberSaveable(stateSaver = YearMonthSaver) { mutableStateOf(YearMonth.now()) }
            var showBudgetEditor by rememberSaveable { mutableStateOf(false) }
            val activityScope = rememberCoroutineScope()
            val snackbarHostState = remember { SnackbarHostState() }
            val haptic = LocalHapticFeedback.current

            val exportBackupLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("application/json")
            ) { uri: Uri? ->
                awaitingExternalSystemFlow = false
                if (uri != null) {
                    val exportDate = LocalDate.now()
                    activityScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                store.awaitLoaded()
                                val json = store.exportBackupJson(overrideLastBackupIso = exportDate.toString())
                                openTruncatedOutputStream(context, uri)?.use { out ->
                                    out.write(json.toByteArray(Charsets.UTF_8))
                                } ?: error("Falha ao abrir destino.")
                            }
                        }
                        if (result.isSuccess) {
                            store.recordBackupCompleted(exportDate)
                            snackbarHostState.showSnackbar("Backup JSON salvo com sucesso.")
                        } else {
                            snackbarHostState.showSnackbar("Não foi possível salvar o backup.")
                        }
                    }
                }
            }

            val restoreBackupLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.OpenDocument()
            ) { uri: Uri? ->
                awaitingExternalSystemFlow = false
                if (uri != null) {
                    activityScope.launch {
                        val restored = runCatching {
                            val content = withContext(Dispatchers.IO) {
                                store.awaitLoaded()
                                readBoundedUtf8Text(context, uri, maxChars = MAX_SAFE_BACKUP_READ_CHARS)
                            } ?: return@runCatching false
                            store.restoreBackupJsonSuspending(content)
                        }.getOrDefault(false)

                        if (restored) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            snackbarHostState.showSnackbar("Backup restaurado com sucesso!")
                        } else {
                            snackbarHostState.showSnackbar("Arquivo inválido, acima do limite ou falha ao restaurar backup .json.")
                        }
                    }
                }
            }

            val exportCsvLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.CreateDocument("text/csv")
            ) { uri: Uri? ->
                awaitingExternalSystemFlow = false
                if (uri != null) {
                    val targetMonth = mesAtual
                    activityScope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                store.awaitLoaded()
                                val csv = store.exportMonthCsv(targetMonth)
                                openTruncatedOutputStream(context, uri)?.use { out ->
                                    out.write(csv.toByteArray(Charsets.UTF_8))
                                } ?: error("Falha ao abrir destino.")
                            }
                        }
                        if (result.isSuccess) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            snackbarHostState.showSnackbar(
                                "Planilha CSV de ${MoneyUtil.formatMesExtenso(targetMonth)} salva com sucesso."
                            )
                        } else {
                            snackbarHostState.showSnackbar("Não foi possível salvar o arquivo CSV.")
                        }
                    }
                }
            }

            val deviceCredentialLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { result ->
                awaitingDeviceCredentialFallback = false
                promptLaunchedForCurrentLock = false
                if (result.resultCode == Activity.RESULT_OK) {
                    isAppUnlocked = true
                    lockErrorMessage = null
                } else {
                    isAppUnlocked = false
                }
            }

            val triggerUnlockPrompt = remember(context, deviceCredentialLauncher) {
                {
                    val activityContext = context as? ComponentActivity
                    if (activityContext != null) {
                        if (!BiometricLockHelper.isDeviceSecure(activityContext)) {
                            isAppUnlocked = false
                            promptLaunchedForCurrentLock = false
                            lockErrorMessage = "Nenhum PIN, senha ou biometria está configurado no Android. Configure uma tela de bloqueio nas configurações do aparelho para desbloquear."
                        } else {
                            lockErrorMessage = null
                            activeBiometricSignalRef.signal?.cancel()
                            activeBiometricSignalRef.signal = BiometricLockHelper.authenticate(
                                activity = activityContext,
                                onSuccess = {
                                    activeBiometricSignalRef.signal = null
                                    isAppUnlocked = true
                                    promptLaunchedForCurrentLock = false
                                    lockErrorMessage = null
                                },
                                onErrorOrCancel = {
                                    activeBiometricSignalRef.signal = null
                                    isAppUnlocked = false
                                    promptLaunchedForCurrentLock = false
                                },
                                onLaunchFallbackIntent = { fallbackIntent ->
                                    activeBiometricSignalRef.signal = null
                                    awaitingDeviceCredentialFallback = true
                                    deviceCredentialLauncher.launch(fallbackIntent)
                                },
                                onErrorMessage = { errMsg ->
                                    lockErrorMessage = errMsg
                                }
                            )
                        }
                    } else {
                        isAppUnlocked = false
                        promptLaunchedForCurrentLock = false
                    }
                }
            }

            LaunchedEffect(persistedState.isLoading, persistedState.settings.biometricLockEnabled) {
                if (persistedState.isLoading) return@LaunchedEffect
                if (!persistedState.settings.biometricLockEnabled) {
                    initialLockEvaluated = true
                    isAppUnlocked = true
                    promptLaunchedForCurrentLock = false
                    awaitingDeviceCredentialFallback = false
                    lockErrorMessage = null
                } else if (!initialLockEvaluated) {
                    initialLockEvaluated = true
                    isAppUnlocked = false
                    if (!promptLaunchedForCurrentLock) {
                        promptLaunchedForCurrentLock = true
                        triggerUnlockPrompt()
                    }
                }
            }

            DisposableEffect(lifecycleOwner, persistedState.isLoading, persistedState.settings.biometricLockEnabled) {
                val observer = LifecycleEventObserver { _, event ->
                    if (persistedState.isLoading) return@LifecycleEventObserver
                    when (event) {
                        Lifecycle.Event.ON_STOP -> {
                            activeBiometricSignalRef.signal?.cancel()
                            activeBiometricSignalRef.signal = null
                            val isConfigChange = (context as? Activity)?.isChangingConfigurations == true
                            if (persistedState.settings.biometricLockEnabled &&
                                !awaitingDeviceCredentialFallback &&
                                !awaitingExternalSystemFlow &&
                                !isConfigChange
                            ) {
                                isAppUnlocked = false
                                promptLaunchedForCurrentLock = false
                            }
                        }
                        Lifecycle.Event.ON_START -> {
                            if (persistedState.settings.biometricLockEnabled &&
                                !awaitingDeviceCredentialFallback &&
                                !awaitingExternalSystemFlow &&
                                !isAppUnlocked &&
                                !promptLaunchedForCurrentLock
                            ) {
                                promptLaunchedForCurrentLock = true
                                triggerUnlockPrompt()
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    activeBiometricSignalRef.signal?.cancel()
                    activeBiometricSignalRef.signal = null
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            SideEffect {
                val window = (context as? Activity)?.window
                if (window != null) {
                    if (persistedState.settings.biometricLockEnabled || persistedState.settings.ocultarSaldos) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }
            }

            FinancasQuinzenalDesignTheme(
                darkTheme = isDarkTheme,
                themeMode = persistedThemeMode
            ) {
                val designColors = FinanceTheme.colors
                SystemBarsEffect(backgroundColor = designColors.bg)
                when {
                    persistedState.isLoading -> {
                        NorteSplashScreen(
                            iconResId = R.drawable.ic_norte_financeiro,
                            backgroundResId = R.drawable.bg_norte_splash
                        )
                    }
                    persistedState.settings.biometricLockEnabled && (!initialLockEvaluated || !isAppUnlocked) -> {
                        BiometricLockScreen(
                            onUnlockClick = triggerUnlockPrompt,
                            errorMessage = lockErrorMessage
                        )
                    }
                    !persistedState.settings.onboardingCompleted -> {
                        OnboardingScreen(
                            initialSettings = persistedState.settings,
                            onRestoreBackup = {
                                awaitingExternalSystemFlow = true
                                runCatching {
                                    restoreBackupLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
                                }.onFailure { awaitingExternalSystemFlow = false }
                            },
                            onFinish = { newSettings, bills, goalsWithInitialSaved, lancarSalarioMesAtual, diaPagamentoUnico, defaultCardName, createDefaultCard ->
                                // FIX-04: só abre Editor de Orçamento automaticamente quando o usuário informou renda (> 0)
                                openBudgetEditorAfterOnboarding = newSettings.salarioPadraoMensalCents > 0L
                                store.completeOnboarding(
                                    newSettings = newSettings,
                                    bills = bills,
                                    goalsWithInitialSaved = goalsWithInitialSaved,
                                    lancarSalarioMesAtual = lancarSalarioMesAtual,
                                    diaPagamentoUnico = diaPagamentoUnico,
                                    defaultCardName = defaultCardName,
                                    createDefaultCard = createDefaultCard
                                )
                            }
                        )
                    }
                    else -> {
                        FinancasAppRoot(
                            quickLaunchTrigger = quickLaunchTrigger,
                            onConsumedQuickLaunch = { quickLaunchTrigger = 0 },
                            openBudgetEditorOnStart = openBudgetEditorAfterOnboarding,
                            onConsumedBudgetEditorOnStart = { openBudgetEditorAfterOnboarding = false },
                            selectedTab = selectedTab,
                            onSelectedTabChange = { selectedTab = it },
                            lancamentosSubTab = lancamentosSubTab,
                            onLancamentosSubTabChange = { lancamentosSubTab = it },
                            mesAtual = mesAtual,
                            onMesAtualChange = { mesAtual = it },
                            showBudgetEditor = showBudgetEditor,
                            onShowBudgetEditorChange = { showBudgetEditor = it },
                            snackbarHostState = snackbarHostState,
                            onRequestExportBackupJson = { fileName ->
                                awaitingExternalSystemFlow = true
                                runCatching { exportBackupLauncher.launch(fileName) }
                                    .onFailure { awaitingExternalSystemFlow = false }
                            },
                            onRequestRestoreBackupJson = { mimeTypes ->
                                awaitingExternalSystemFlow = true
                                runCatching { restoreBackupLauncher.launch(mimeTypes) }
                                    .onFailure { awaitingExternalSystemFlow = false }
                            },
                            onRequestExportCsv = { fileName ->
                                awaitingExternalSystemFlow = true
                                runCatching { exportCsvLauncher.launch(fileName) }
                                    .onFailure { awaitingExternalSystemFlow = false }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeQuickLaunchIntent(intent)
    }
}

private const val LIGHT_BACKGROUND_LUMINANCE_THRESHOLD = 0.179f

private fun isLightBackground(color: Color): Boolean =
    color.luminance() > LIGHT_BACKGROUND_LUMINANCE_THRESHOLD

@Composable
private fun SystemBarsEffect(backgroundColor: Color) {
    val context = LocalContext.current
    val isLightBg = isLightBackground(backgroundColor)

    DisposableEffect(context, isLightBg) {
        val activity = context as? ComponentActivity
        if (activity != null) {
            // Sincroniza barras transparentes com a luminância real do tema ativo, e não com o uiMode do sistema
            val barStyle = SystemBarStyle.auto(
                lightScrim = android.graphics.Color.TRANSPARENT,
                darkScrim = android.graphics.Color.TRANSPARENT
            ) { !isLightBg }
            activity.enableEdgeToEdge(
                statusBarStyle = barStyle,
                navigationBarStyle = barStyle
            )
        }
        onDispose {}
    }
}

@Composable
private fun BiometricLockScreen(
    onUnlockClick: () -> Unit,
    errorMessage: String? = null
) {
    val colors = FinanceTheme.colors
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = colors.bg
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(colors.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Fingerprint,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(38.dp)
                )
            }
            Spacer(Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.lock_title),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = colors.tx
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.lock_subtitle),
                fontSize = 14.sp,
                color = colors.tx2,
                textAlign = TextAlign.Center
            )
            if (!errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(16.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.alertaBg,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        fontSize = 13.sp,
                        color = colors.alerta,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onUnlockClick,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
            ) {
                Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.lock_unlock_button),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun NorteSplashScreen(
    iconResId: Int,
    backgroundResId: Int
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding(),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = backgroundResId),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        Image(
            painter = painterResource(id = iconResId),
            contentDescription = "Norte Financeiro",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(132.dp)
                .clip(RoundedCornerShape(30.dp))
        )
    }
}

private const val MAX_SAFE_BACKUP_READ_CHARS = 10_000_001

private fun openTruncatedOutputStream(context: Context, uri: Uri): java.io.OutputStream? =
    runCatching { context.contentResolver.openOutputStream(uri, "wt") }.getOrNull()
        ?: context.contentResolver.openOutputStream(uri)

private fun readBoundedUtf8Text(context: Context, uri: Uri, maxChars: Int): String? {
    return context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { reader ->
        val sb = StringBuilder()
        val buf = CharArray(8192)
        while (true) {
            val read = reader.read(buf)
            if (read == -1) break
            if (sb.length + read > maxChars) {
                return null
            }
            sb.append(buf, 0, read)
        }
        sb.toString()
    }
}

private val YearMonthSaver: Saver<YearMonth, String> = Saver(
    save = { ym -> ym.toString() },
    restore = { saved -> runCatching { YearMonth.parse(saved) }.getOrElse { YearMonth.now() } }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinancasAppRoot(
    quickLaunchTrigger: Int = 0,
    onConsumedQuickLaunch: () -> Unit = {},
    openBudgetEditorOnStart: Boolean = false,
    onConsumedBudgetEditorOnStart: () -> Unit = {},
    selectedTab: Int? = null,
    onSelectedTabChange: ((Int) -> Unit)? = null,
    lancamentosSubTab: Int? = null,
    onLancamentosSubTabChange: ((Int) -> Unit)? = null,
    mesAtual: YearMonth? = null,
    onMesAtualChange: ((YearMonth) -> Unit)? = null,
    showBudgetEditor: Boolean? = null,
    onShowBudgetEditorChange: ((Boolean) -> Unit)? = null,
    snackbarHostState: SnackbarHostState? = null,
    onRequestExportBackupJson: ((String) -> Unit)? = null,
    onRequestRestoreBackupJson: ((Array<String>) -> Unit)? = null,
    onRequestExportCsv: ((String) -> Unit)? = null
) {
    val context = LocalContext.current
    val appViewModel: MainAppViewModel = viewModel()
    val store = appViewModel.store
    val state by appViewModel.state.collectAsState()
    val hasAutoSnapshot by appViewModel.hasAutoSnapshot.collectAsState()
    val designColors = FinanceTheme.colors
    val scope = rememberCoroutineScope()
    val effectiveSnackbarHostState = snackbarHostState ?: remember { SnackbarHostState() }
    val haptic = LocalHapticFeedback.current

    val lifecycleOwner = LocalLifecycleOwner.current
    var referenceDate by remember { mutableStateOf(LocalDate.now()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val today = LocalDate.now()
                if (today != referenceDate) {
                    referenceDate = today
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(referenceDate) {
        val now = java.time.LocalDateTime.now()
        val nextMidnight = referenceDate.plusDays(1).atStartOfDay()
        val delayMs = java.time.Duration.between(now, nextMidnight).toMillis().coerceAtLeast(1_000L)
        kotlinx.coroutines.delay(delayMs)
        val today = LocalDate.now()
        if (today != referenceDate) {
            referenceDate = today
        }
    }
    var activeBeatricePlayer by remember { mutableStateOf<MediaPlayer?>(null) }

    val playBeatriceThemeAudio = remember(context) {
        {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val ringerNormal = audioManager == null || audioManager.ringerMode == AudioManager.RINGER_MODE_NORMAL
            if (ringerNormal) {
                runCatching {
                    if (activeBeatricePlayer?.isPlaying == true) {
                        activeBeatricePlayer?.stop()
                    }
                    activeBeatricePlayer?.release()
                }
                activeBeatricePlayer = runCatching {
                    MediaPlayer.create(context.applicationContext, R.raw.beatrice)?.apply {
                        setOnCompletionListener { mp ->
                            mp.release()
                            if (activeBeatricePlayer === mp) {
                                activeBeatricePlayer = null
                            }
                        }
                        setOnErrorListener { mp, _, _ ->
                            mp.release()
                            if (activeBeatricePlayer === mp) {
                                activeBeatricePlayer = null
                            }
                            true
                        }
                        start()
                    }
                }.getOrNull()
            }
        }
    }

    DisposableEffect(Unit) {
        ReminderScheduler.scheduleDaily(context, state.settings)

        onDispose {
            runCatching {
                if (activeBeatricePlayer?.isPlaying == true) {
                    activeBeatricePlayer?.stop()
                }
                activeBeatricePlayer?.release()
            }
            activeBeatricePlayer = null
        }
    }

    var localSelectedTab by rememberSaveable { mutableIntStateOf(0) }
    var localLancamentosSubTab by rememberSaveable { mutableIntStateOf(0) }
    var pendingLancamentosCategoryFilter by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingLancamentosCategoryToken by rememberSaveable { mutableIntStateOf(0) }
    var localMesAtual by rememberSaveable(stateSaver = YearMonthSaver) { mutableStateOf(YearMonth.now()) }
    var localShowBudgetEditor by rememberSaveable { mutableStateOf(openBudgetEditorOnStart) }

    val activeTab = selectedTab ?: localSelectedTab
    val setActiveTab: (Int) -> Unit = { next ->
        if (onSelectedTabChange != null) onSelectedTabChange(next) else localSelectedTab = next
    }
    val activeSubTab = lancamentosSubTab ?: localLancamentosSubTab
    val setActiveSubTab: (Int) -> Unit = { next ->
        if (onLancamentosSubTabChange != null) onLancamentosSubTabChange(next) else localLancamentosSubTab = next
    }
    val activeMonth = mesAtual ?: localMesAtual
    val setActiveMonth: (YearMonth) -> Unit = { next ->
        if (onMesAtualChange != null) onMesAtualChange(next) else localMesAtual = next
    }
    val activeShowBudgetEditor = showBudgetEditor ?: localShowBudgetEditor
    val setActiveShowBudgetEditor: (Boolean) -> Unit = { next ->
        if (onShowBudgetEditorChange != null) onShowBudgetEditorChange(next) else localShowBudgetEditor = next
    }

    var showLaunchSheet by rememberSaveable { mutableStateOf(false) }
    var launchInitialTypeName by rememberSaveable { mutableStateOf(TransactionType.EXPENSE.code) }
    val launchInitialType = TransactionType.fromCode(launchInitialTypeName)
    var launchInitialPaymentMethod by rememberSaveable { mutableStateOf("Pix") }
    var launchInitialCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingTxId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingTx = remember(editingTxId, state.transactions) {
        editingTxId?.let { id -> state.transactions.firstOrNull { it.id == id } }
    }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var budgetEditorInitialAction by remember { mutableStateOf<EditorEntry?>(null) }
    var selectedCreditCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var showCreditCardSheet by rememberSaveable { mutableStateOf(false) }
    var editingCreditCardId by rememberSaveable { mutableStateOf<String?>(null) }
    var isNewCreditCard by rememberSaveable { mutableStateOf(false) }
    var editingCreditFixedBillId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(openBudgetEditorOnStart) {
        if (openBudgetEditorOnStart) {
            budgetEditorInitialAction = null
            setActiveShowBudgetEditor(true)
            onConsumedBudgetEditorOnStart()
        }
    }

    BackHandler(enabled = activeShowBudgetEditor) {
        setActiveShowBudgetEditor(false)
        budgetEditorInitialAction = null
    }

    LaunchedEffect(quickLaunchTrigger) {
        if (quickLaunchTrigger > 0) {
            editingTxId = null
            launchInitialTypeName = TransactionType.EXPENSE.code
            launchInitialPaymentMethod = "Pix"
            showLaunchSheet = true
            onConsumedQuickLaunch()
        }
    }

    LaunchedEffect(store) {
        store.persistenceErrors.collect { errMsg ->
            effectiveSnackbarHostState.showSnackbar(errMsg)
        }
    }

    val fallbackExportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            val exportDate = referenceDate
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val json = store.exportBackupJson(overrideLastBackupIso = exportDate.toString())
                        openTruncatedOutputStream(context, uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: error("Falha ao abrir destino.")
                    }
                }
                if (result.isSuccess) {
                    store.recordBackupCompleted(exportDate)
                    effectiveSnackbarHostState.showSnackbar("Backup JSON salvo com sucesso.")
                } else {
                    effectiveSnackbarHostState.showSnackbar("Não foi possível salvar o backup.")
                }
            }
        }
    }

    val fallbackRestoreBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val restored = runCatching {
                    val content = withContext(Dispatchers.IO) {
                        readBoundedUtf8Text(context, uri, maxChars = MAX_SAFE_BACKUP_READ_CHARS)
                    } ?: return@runCatching false
                    store.restoreBackupJsonSuspending(content)
                }.getOrDefault(false)

                if (restored) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    effectiveSnackbarHostState.showSnackbar("Backup restaurado com sucesso!")
                } else {
                    effectiveSnackbarHostState.showSnackbar("Arquivo inválido, acima do limite ou falha ao restaurar backup .json.")
                }
            }
        }
    }

    val fallbackExportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri != null) {
            val targetMonth = activeMonth
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val csv = store.exportMonthCsv(targetMonth)
                        openTruncatedOutputStream(context, uri)?.use { out ->
                            out.write(csv.toByteArray(Charsets.UTF_8))
                        } ?: error("Falha ao abrir destino.")
                    }
                }
                if (result.isSuccess) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    effectiveSnackbarHostState.showSnackbar(
                        "Planilha CSV de ${MoneyUtil.formatMesExtenso(targetMonth)} salva com sucesso."
                    )
                } else {
                    effectiveSnackbarHostState.showSnackbar("Não foi possível salvar o arquivo CSV.")
                }
            }
        }
    }

    val transactionsByMonth = remember(state.transactions) {
        state.transactions.groupBy { tx -> tx.effectiveYearMonth() }
    }
    val transactionsByInstallmentGroup = remember(state.transactions) {
        state.transactions
            .asSequence()
            .filter { tx -> tx.installmentGroupId.isNotBlank() }
            .groupBy { tx -> tx.installmentGroupId }
    }
    val txsDoMes = remember(transactionsByMonth, activeMonth) {
        (transactionsByMonth[activeMonth] ?: emptyList())
            .map { tx ->
                if (tx.tipo == TransactionType.EXPENSE) {
                    tx.copy(categoria = CategoryCatalog.normalizeCategory(tx.categoria))
                } else {
                    tx
                }
            }
    }
    val liveHomeState = remember(activeMonth, state, txsDoMes, referenceDate) {
        buildLiveHomeState(activeMonth, state, txsDoMes, referenceDate)
    }
    val liveRealizedBalance = remember(activeMonth, state, txsDoMes, referenceDate) {
        calculateRealizedBalance(activeMonth, state, txsDoMes, referenceDate)
    }
    val liveBudgetUi = remember(activeMonth, state, txsDoMes, referenceDate) {
        buildLiveBudgetUi(activeMonth, state, txsDoMes, referenceDate)
    }
    val liveRolloverOffer = remember(activeMonth, state, transactionsByMonth, referenceDate) {
        calculateMonthRolloverOffer(
            targetMonth = activeMonth,
            state = state,
            transactionsByMonth = transactionsByMonth,
            hoje = referenceDate
        )
    }
    val liveBackupReminderStatus = remember(state, referenceDate) {
        evaluateBackupReminderStatus(state, hoje = referenceDate)
    }
    val triggerExportBackupJson: () -> Unit = {
        val fileName = "financas_backup_${referenceDate}.json"
        if (onRequestExportBackupJson != null) {
            onRequestExportBackupJson(fileName)
        } else {
            fallbackExportBackupLauncher.launch(fileName)
        }
    }
    var rolloverOfferForGoal by remember { mutableStateOf<MonthRolloverOffer?>(null) }
    var showReconcileBalanceDialog by rememberSaveable { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (activeShowBudgetEditor) {
            BudgetEditorScreen(
                mesAtual = activeMonth,
                state = state,
                initialAction = budgetEditorInitialAction,
                onSaveSettings = { updatedSettings ->
                    val mudouParaBeatrice =
                        !state.settings.themeMode.equals("BEATRICE", ignoreCase = true) &&
                                updatedSettings.themeMode.equals("BEATRICE", ignoreCase = true)
                    store.updateSettings(updatedSettings)
                    if (mudouParaBeatrice) {
                        playBeatriceThemeAudio()
                    }
                },
                onManageFixedBills = {
                    setActiveShowBudgetEditor(false)
                    budgetEditorInitialAction = null
                    setActiveSubTab(0)
                    setActiveTab(1)
                },
                onBack = {
                    setActiveShowBudgetEditor(false)
                    budgetEditorInitialAction = null
                },
                onAcknowledgeNotice = {
                    store.acknowledgeBudgetNotice()
                },
                onLaunchDefaultSalary = {
                    store.lancarSalarioPadraoDoMes(activeMonth)
                    scope.launch {
                        effectiveSnackbarHostState.showSnackbar("Salário do mês lançado.")
                    }
                }
            )
        } else {
            val homeListState = rememberLazyListState()
            val lancamentosListState = rememberLazyListState()
            val creditoListState = rememberLazyListState()
            val isFabExpanded by remember(activeTab, homeListState, lancamentosListState, creditoListState) {
                derivedStateOf {
                    val activeListState = when (activeTab) {
                        0 -> homeListState
                        2 -> creditoListState
                        else -> lancamentosListState
                    }
                    activeListState.firstVisibleItemIndex == 0 && activeListState.firstVisibleItemScrollOffset < 40
                }
            }
            Scaffold(
                containerColor = designColors.bg,
                contentWindowInsets = WindowInsets.statusBars,
                topBar = {
                    HomeTopBar(
                        monthTitle = MoneyUtil.formatMesExtenso(activeMonth),
                        monthKey = activeMonth,
                        hideValues = state.settings.ocultarSaldos,
                        onPreviousMonth = { setActiveMonth(activeMonth.minusMonths(1)) },
                        onNextMonth = { setActiveMonth(activeMonth.plusMonths(1)) },
                        onToggleHideValues = { store.toggleOcultarSaldos() },
                        onSettingsClick = { showSettingsSheet = true },
                        showJumpToToday = activeMonth != YearMonth.from(referenceDate),
                        onJumpToToday = { setActiveMonth(YearMonth.from(referenceDate)) }
                    )
                },
                floatingActionButton = {
                    if (activeTab in 0..2) {
                        FinanceFab(
                            expanded = isFabExpanded,
                            onClick = {
                                if (activeTab == 2) {
                                    val targetCardId = resolveCreditFabTargetCardId(selectedCreditCardId, state)
                                    if (targetCardId == null) {
                                        isNewCreditCard = true
                                        editingCreditCardId = null
                                        showCreditCardSheet = true
                                    } else {
                                        editingTxId = null
                                        launchInitialTypeName = TransactionType.EXPENSE.code
                                        launchInitialPaymentMethod = "Crédito"
                                        launchInitialCardId = targetCardId
                                        showLaunchSheet = true
                                    }
                                } else {
                                    editingTxId = null
                                    launchInitialTypeName = TransactionType.EXPENSE.code
                                    launchInitialPaymentMethod = "Pix"
                                    launchInitialCardId = null
                                    showLaunchSheet = true
                                }
                            }
                        )
                    }
                },
                bottomBar = {
                    FinanceBottomBar(
                        selectedIndex = activeTab,
                        onTabSelected = { tabIndex -> setActiveTab(tabIndex) }
                    )
                }
            ) { innerPadding ->
                if (activeTab == 0) {
                    HomeScreen(
                        state = liveHomeState,
                        budgetInfo = liveBudgetUi,
                        realizedBalance = liveRealizedBalance,
                        onPreviousMonth = { setActiveMonth(activeMonth.minusMonths(1)) },
                        onNextMonth = { setActiveMonth(activeMonth.plusMonths(1)) },
                        onToggleHideValues = { store.toggleOcultarSaldos() },
                        onSettingsClick = { showSettingsSheet = true },
                        onAcknowledgeBudgetNotice = { store.acknowledgeBudgetNotice() },
                        onConfigureBudgetClick = {
                            budgetEditorInitialAction = null
                            setActiveShowBudgetEditor(true)
                        },
                        onMoveFromCategoryClick = {
                            budgetEditorInitialAction = EditorEntry.MoveFromCategory
                            setActiveShowBudgetEditor(true)
                        },
                        onBudgetCategoryClick = { categoria ->
                            budgetEditorInitialAction = EditorEntry.EditCategory(categoria)
                            setActiveShowBudgetEditor(true)
                        },
                        rolloverOffer = liveRolloverOffer,
                        onTransferRolloverToMonth = { offer ->
                            val created = store.transferMonthSurplusToNextMonth(
                                sourceMonth = offer.sourceMonth,
                                targetMonth = offer.targetMonth,
                                amount = offer.realizedSurplus
                            )
                            if (created != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    val srcShort = formatMesCurtoRollover(offer.sourceMonth)
                                    val tgtShort = formatMesCurtoRollover(offer.targetMonth)
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "Sobra de $srcShort levada para $tgtShort.",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.undoTransferMonthSurplus(offer.sourceMonth, created.id)
                                    }
                                }
                            }
                        },
                        onSaveRolloverToGoal = { offer ->
                            if (state.goals.isEmpty()) {
                                setActiveTab(3)
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar("Crie uma meta primeiro para guardar a sobra.")
                                }
                            } else {
                                rolloverOfferForGoal = offer
                            }
                        },
                        onDismissRollover = { offer ->
                            store.dismissMonthRollover(offer.sourceMonth)
                            scope.launch {
                                val srcShort = formatMesCurtoRollover(offer.sourceMonth)
                                val res = effectiveSnackbarHostState.showSnackbar(
                                    message = "Sobra de $srcShort ignorada.",
                                    actionLabel = "Desfazer",
                                    duration = SnackbarDuration.Short
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    store.unmarkMonthRollover(offer.sourceMonth)
                                }
                            }
                        },
                        onToggleBillPaid = { billId ->
                            val targetMonth = activeMonth
                            val key = "$targetMonth|$billId"
                            val wasPaid = state.paidFixedKeys.contains(key)
                            val billName = state.fixedBills.firstOrNull { it.id == billId }?.nome ?: "Conta"
                            store.toggleFixedBillPaid(targetMonth, billId)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch {
                                val statusMsg = if (wasPaid) "pendente" else "paga"
                                val res = effectiveSnackbarHostState.showSnackbar(
                                    message = "$billName marcada como $statusMsg.",
                                    actionLabel = "Desfazer",
                                    duration = SnackbarDuration.Short
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    store.toggleFixedBillPaid(targetMonth, billId)
                                }
                            }
                        },
                        onCreditBillClick = { _ ->
                            setActiveTab(2)
                        },
                        onEditRecentEntryClick = { txId ->
                            editingTxId = txId
                            showLaunchSheet = true
                        },
                        onSeePendingClick = {
                            setActiveSubTab(3)
                            setActiveTab(1)
                        },
                        onJumpToToday = {
                            setActiveMonth(YearMonth.from(referenceDate))
                        },
                        onNewEntryClick = {
                            editingTxId = null
                            launchInitialTypeName = TransactionType.EXPENSE.code
                            launchInitialPaymentMethod = "Pix"
                            showLaunchSheet = true
                        },
                        onRegisterSalaryClick = {
                            if (state.settings.salarioPadraoMensalCents > 0L) {
                                val lancados = store.lancarSalarioPadraoDoMes(activeMonth)
                                if (lancados.isNotEmpty()) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val msgSalario = if (state.settings.mensalUnico) {
                                        "Salário padrão de ${MoneyUtil.formatMesExtenso(activeMonth)} lançado."
                                    } else {
                                        "Salários quinzenais de ${MoneyUtil.formatMesExtenso(activeMonth)} lançados."
                                    }
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = msgSalario,
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.deleteTransactionsByIds(lancados.map { it.id })
                                        }
                                    }
                                } else {
                                    editingTxId = null
                                    launchInitialTypeName = TransactionType.INCOME.code
                                    launchInitialPaymentMethod = "Pix"
                                    showLaunchSheet = true
                                }
                            } else {
                                editingTxId = null
                                launchInitialTypeName = TransactionType.INCOME.code
                                launchInitialPaymentMethod = "Pix"
                                showLaunchSheet = true
                            }
                        },
                        onSeeBudgetClick = {
                            setActiveSubTab(1)
                            setActiveTab(1)
                        },
                        onSeeAllBillsClick = {
                            setActiveSubTab(0)
                            setActiveTab(1)
                        },
                        onSeeAllGoalsClick = { setActiveTab(3) },
                        onSeeAllEntriesClick = {
                            setActiveSubTab(3)
                            setActiveTab(1)
                        },
                        onTabSelected = { tabIndex -> setActiveTab(tabIndex) },
                        onReconcileBalanceClick = { showReconcileBalanceDialog = true },
                        backupReminderStatus = liveBackupReminderStatus.takeIf {
                            it.shouldShowBanner && activeMonth == YearMonth.from(referenceDate)
                        },
                        onBackupNowClick = triggerExportBackupJson,
                        onSnoozeBackupReminderClick = {
                            val prevSnooze = state.settings.backupReminderSnoozedUntilIso
                            store.snoozeBackupReminder(hoje = referenceDate)
                            scope.launch {
                                val res = effectiveSnackbarHostState.showSnackbar(
                                    message = "Lembrete de backup adiado por 7 dias.",
                                    actionLabel = "Desfazer",
                                    duration = SnackbarDuration.Short
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    store.setBackupReminderSnoozedUntil(prevSnooze)
                                }
                            }
                        },
                        listState = homeListState,
                        useEmbeddedScaffold = false,
                        externalContentPadding = innerPadding
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .padding(innerPadding)
                            .fillMaxSize()
                    ) {
                        when (activeTab) {
                            1 -> LancamentosScreen(
                            mesAtual = activeMonth,
                            state = state,
                            txsDoMes = txsDoMes,
                            transactionsByMonth = transactionsByMonth,
                            transactionsByInstallmentGroup = transactionsByInstallmentGroup,
                            selectedFilter = activeSubTab,
                            onFilterSelected = { filterIndex -> setActiveSubTab(filterIndex) },
                            referenceDate = referenceDate,
                            onCreditFixedClick = { _ ->
                                setActiveTab(2)
                            },
                            onOpenCreditoTab = {
                                setActiveTab(2)
                            },
                            listState = lancamentosListState,
                            requestedCategoryFilter = pendingLancamentosCategoryFilter,
                            requestedCategoryFilterToken = pendingLancamentosCategoryToken,
                            onConsumedCategoryFilter = { pendingLancamentosCategoryFilter = null },
                            onToggleFixedPaid = { billId ->
                                val targetMonth = activeMonth
                                val key = "$targetMonth|$billId"
                                val wasPaid = state.paidFixedKeys.contains(key)
                                val billName = state.fixedBills.firstOrNull { it.id == billId }?.nome ?: "Conta"
                                store.toggleFixedBillPaid(targetMonth, billId)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch {
                                    val statusMsg = if (wasPaid) "pendente" else "paga"
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "$billName marcada como $statusMsg.",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.toggleFixedBillPaid(targetMonth, billId)
                                    }
                                }
                            },
                            onUpsertFixed = { bill ->
                                store.upsertFixedBill(bill)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar("Despesa fixa '${bill.nome}' salva.")
                                }
                            },
                            onSplitFixedFromMonth = { existingId, updatedFromMonth, fromYm ->
                                store.splitFixedBillFromMonth(existingId, updatedFromMonth, fromYm)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar(
                                        "Despesa fixa '${updatedFromMonth.nome}' atualizada de ${MoneyUtil.formatMesExtenso(fromYm)} em diante."
                                    )
                                }
                            },
                            onEndFixedFromMonth = { billId, stopFromYm ->
                                val previousBill = state.fixedBills.firstOrNull { it.id == billId }
                                store.endFixedBillFromMonth(billId, stopFromYm)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "Conta fixa encerrada a partir de ${MoneyUtil.formatMesExtenso(stopFromYm)}",
                                        actionLabel = if (previousBill != null) "Desfazer" else null,
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed && previousBill != null) {
                                        store.upsertFixedBill(previousBill)
                                    }
                                }
                            },
                            onDeleteFixed = { bill ->
                                store.deleteFixedBill(bill.id)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "Despesa fixa '${bill.nome}' removida",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.upsertFixedBill(bill)
                                    }
                                }
                            },
                            onToggleTxStatus = { tx ->
                                val wasPaid = tx.status == PaymentStatus.PAID_OR_RECEIVED
                                store.toggleTransactionStatus(tx)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val statusMsg = if (tx.tipo == TransactionType.INCOME) {
                                    if (wasPaid) "a receber" else "recebida"
                                } else {
                                    if (wasPaid) "pendente" else "paga"
                                }
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "${tx.nome} marcada como $statusMsg.",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.upsertTransaction(tx)
                                    }
                                }
                            },
                            onToggleFixedIncomeReceived = { incomeId ->
                                val targetMonth = activeMonth
                                val key = "$targetMonth|$incomeId"
                                val wasReceived = state.receivedFixedIncomeKeys.contains(key)
                                val incName = state.fixedIncomes.firstOrNull { it.id == incomeId }?.nome ?: "Receita"
                                store.toggleFixedIncomeReceived(targetMonth, incomeId)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch {
                                    val statusMsg = if (wasReceived) "a receber" else "recebida"
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "$incName marcada como $statusMsg.",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.toggleFixedIncomeReceived(targetMonth, incomeId)
                                    }
                                }
                            },
                            onUpsertFixedIncome = { income ->
                                store.upsertFixedIncome(income)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar("Receita recorrente '${income.nome}' salva.")
                                }
                            },
                            onSplitFixedIncomeFromMonth = { existingId, updatedFromMonth, fromYm ->
                                store.splitFixedIncomeFromMonth(existingId, updatedFromMonth, fromYm)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar(
                                        "Receita recorrente '${updatedFromMonth.nome}' atualizada de ${MoneyUtil.formatMesExtenso(fromYm)} em diante."
                                    )
                                }
                            },
                            onEndFixedIncomeFromMonth = { incomeId, stopFromYm ->
                                val previousIncome = state.fixedIncomes.firstOrNull { it.id == incomeId }
                                store.endFixedIncomeFromMonth(incomeId, stopFromYm)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "Receita recorrente encerrada a partir de ${MoneyUtil.formatMesExtenso(stopFromYm)}",
                                        actionLabel = if (previousIncome != null) "Desfazer" else null,
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed && previousIncome != null) {
                                        store.upsertFixedIncome(previousIncome)
                                    }
                                }
                            },
                            onDeleteFixedIncome = { income ->
                                store.deleteFixedIncome(income.id)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "Receita recorrente '${income.nome}' removida",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.upsertFixedIncome(income)
                                    }
                                }
                            },
                            onAdvanceFixedBill = { bill, targetMonth, valor, formaPgto ->
                                val created = store.advanceFixedBillPayment(
                                    bill = bill,
                                    targetMonth = targetMonth,
                                    amount = valor,
                                    paymentMethod = formaPgto,
                                    paymentDate = referenceDate
                                )
                                if (created != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val tgtShort = formatMesCurtoRollover(targetMonth)
                                        val srcShort = formatMesCurtoRollover(YearMonth.from(referenceDate))
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "${bill.nome} de $tgtShort antecipada no saldo de $srcShort.",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.deleteTransaction(created.id)
                                        }
                                    }
                                }
                            },
                            onUndoAdvanceFixedBill = { advTx ->
                                store.deleteTransaction(advTx.id)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "Antecipação desfeita.",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.upsertTransaction(advTx)
                                    }
                                }
                            },
                            onAdvanceCreditTx = { tx, payNowWithCash, valor, cashMethod ->
                                val updated = store.advanceCreditTransaction(
                                    original = tx,
                                    payNowWithCash = payNowWithCash,
                                    amount = valor,
                                    cashPaymentMethod = cashMethod,
                                    targetMonthNow = YearMonth.from(referenceDate),
                                    paymentDate = referenceDate
                                )
                                if (updated != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val srcShort = formatMesCurtoRollover(YearMonth.from(referenceDate))
                                        val msg = if (payNowWithCash) {
                                            "${tx.nome} paga no saldo de $srcShort."
                                        } else {
                                            "${tx.nome} trazida para a fatura de $srcShort."
                                        }
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = msg,
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.upsertTransaction(tx)
                                        }
                                    }
                                }
                            },
                            onEditTx = { tx ->
                                editingTxId = tx.id
                                launchInitialTypeName = tx.tipo.code
                                launchInitialPaymentMethod = tx.formaPagamento
                                showLaunchSheet = true
                            },
                            onDeleteTx = { tx ->
                                store.deleteTransaction(tx.id)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "${tx.tipo.label} '${tx.nome}' excluída",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.upsertTransaction(tx)
                                    }
                                }
                            },
                            onDeleteTxBatch = { txsBatch ->
                                if (txsBatch.isNotEmpty()) {
                                    store.deleteTransactionsByIds(txsBatch.map { item -> item.id })
                                    val nomeBase = txsBatch.first().nome
                                        .replace(Regex("""\s*\(\d+/\d+\)\s*$"""), "")
                                        .trim()
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "${txsBatch.size} parcelas de '$nomeBase' excluídas",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.upsertTransactionsBatch(txsBatch)
                                        }
                                    }
                                }
                            },
                            onLancarSalarioPadrao = {
                                if (state.settings.salarioPadraoMensalCents <= 0L) {
                                    editingTxId = null
                                    launchInitialTypeName = TransactionType.INCOME.code
                                    launchInitialPaymentMethod = "Pix"
                                    launchInitialCardId = null
                                    showLaunchSheet = true
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar("Configure seu salário padrão em Configurações ou lance manualmente.")
                                    }
                                } else {
                                    val targetMonth = activeMonth
                                    val lancados = store.lancarSalarioPadraoDoMes(targetMonth)
                                    if (lancados.isNotEmpty()) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val msgSalario = if (state.settings.mensalUnico) {
                                            "Salário padrão de ${MoneyUtil.formatMesExtenso(targetMonth)} lançado."
                                        } else {
                                            "Salários quinzenais de ${MoneyUtil.formatMesExtenso(targetMonth)} lançados."
                                        }
                                        scope.launch {
                                            val res = effectiveSnackbarHostState.showSnackbar(
                                                message = msgSalario,
                                                actionLabel = "Desfazer",
                                                duration = SnackbarDuration.Short
                                            )
                                            if (res == SnackbarResult.ActionPerformed) {
                                                store.deleteTransactionsByIds(lancados.map { it.id })
                                            }
                                        }
                                    } else {
                                        scope.launch {
                                            effectiveSnackbarHostState.showSnackbar(
                                                "Salário padrão de ${MoneyUtil.formatMesExtenso(targetMonth)} já foi lançado."
                                            )
                                        }
                                    }
                                }
                            },
                            onOpenNewTx = { tipo ->
                                editingTxId = null
                                launchInitialTypeName = tipo.code
                                launchInitialPaymentMethod = "Pix"
                                launchInitialCardId = null
                                showLaunchSheet = true
                            },
                            onOpenNewCredit = {
                                editingTxId = null
                                launchInitialTypeName = TransactionType.EXPENSE.code
                                launchInitialPaymentMethod = "Crédito"
                                launchInitialCardId = null
                                showLaunchSheet = true
                            },
                            onOpenNewCreditForCard = { cardId ->
                                editingTxId = null
                                launchInitialTypeName = TransactionType.EXPENSE.code
                                launchInitialPaymentMethod = "Crédito"
                                launchInitialCardId = cardId
                                showLaunchSheet = true
                            },
                            onSelectMonth = { targetYm ->
                                setActiveMonth(targetYm)
                            },
                            onPayCreditInvoice = { targetYm ->
                                val result = store.payCreditInvoiceDetailed(targetYm, paymentDate = referenceDate)
                                if (result.isNotEmpty) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val itensLabel = if (result.totalCount == 1) "1 item" else "${result.totalCount} itens"
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "Fatura de ${MoneyUtil.formatMesExtenso(targetYm)} paga ($itensLabel)",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.restoreCreditInvoiceAction(
                                                previousTransactions = result.previousTransactions,
                                                fixedBillKeys = result.affectedFixedBillKeys,
                                                markFixedPaid = false,
                                                paymentIdToRemove = result.createdPaymentId
                                            )
                                        }
                                    }
                                }
                            },
                            onReopenCreditInvoice = { targetYm ->
                                val result = store.reopenCreditInvoice(targetYm, today = referenceDate)
                                if (!result.success) {
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar(
                                            result.blockedReason ?: "Não foi possível reabrir esta fatura."
                                        )
                                    }
                                } else if (result.isNotEmpty) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val itensLabel = if (result.totalCount == 1) "1 item" else "${result.totalCount} itens"
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "Fatura de ${MoneyUtil.formatMesExtenso(targetYm)} reaberta ($itensLabel)",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.undoReopenCreditInvoice(result)
                                        }
                                    }
                                }
                            },
                            onPayCreditInvoiceForCard = { targetYm, cardId ->
                                val cardLabel = cardId?.let { id ->
                                    effectiveCreditCardsOf(state).firstOrNull { it.id == id }?.nome
                                }
                                val result = store.payCreditInvoiceDetailed(targetYm, cardId, paymentDate = referenceDate)
                                if (result.isNotEmpty) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val itensLabel = if (result.totalCount == 1) "1 item" else "${result.totalCount} itens"
                                        val prefix = if (cardLabel != null) "Fatura $cardLabel" else "Fatura"
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "$prefix de ${MoneyUtil.formatMesExtenso(targetYm)} paga ($itensLabel)",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.restoreCreditInvoiceAction(
                                                previousTransactions = result.previousTransactions,
                                                fixedBillKeys = result.affectedFixedBillKeys,
                                                markFixedPaid = false,
                                                paymentIdToRemove = result.createdPaymentId
                                            )
                                        }
                                    }
                                }
                            },
                            onReopenCreditInvoiceForCard = { targetYm, cardId ->
                                val cardLabel = cardId?.let { id ->
                                    effectiveCreditCardsOf(state).firstOrNull { it.id == id }?.nome
                                }
                                val result = store.reopenCreditInvoice(targetYm, cardId, today = referenceDate)
                                if (!result.success) {
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar(
                                            result.blockedReason ?: "Não foi possível reabrir esta fatura."
                                        )
                                    }
                                } else if (result.isNotEmpty) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val itensLabel = if (result.totalCount == 1) "1 item" else "${result.totalCount} itens"
                                        val prefix = if (cardLabel != null) "Fatura $cardLabel" else "Fatura"
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "$prefix de ${MoneyUtil.formatMesExtenso(targetYm)} reaberta ($itensLabel)",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.undoReopenCreditInvoice(result)
                                        }
                                    }
                                }
                            }
                        )

                        2 -> CreditoScreen(
                            mesAtual = activeMonth,
                            state = state,
                            transactionsByMonth = transactionsByMonth,
                            referenceDate = referenceDate,
                            selectedCardId = selectedCreditCardId,
                            onSelectCard = { nextId -> selectedCreditCardId = nextId },
                            onSelectMonth = { targetYm -> setActiveMonth(targetYm) },
                            onPreviousMonth = { setActiveMonth(activeMonth.minusMonths(1)) },
                            onNextMonth = { setActiveMonth(activeMonth.plusMonths(1)) },
                            onAddCardClick = {
                                isNewCreditCard = true
                                editingCreditCardId = null
                                showCreditCardSheet = true
                            },
                            onEditCardClick = { card ->
                                isNewCreditCard = false
                                editingCreditCardId = card.id
                                showCreditCardSheet = true
                            },
                            onUnarchiveCard = { cardId ->
                                val ok = store.unarchiveCreditCard(cardId)
                                if (ok) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar("Cartão restaurado.")
                                    }
                                }
                            },
                            onPayInvoiceFull = { targetYm, cardId, method ->
                                val cardLabel = cardId?.let { id ->
                                    effectiveCreditCardsOf(state).firstOrNull { it.id == id }?.nome
                                }
                                val result = store.payCreditInvoiceFull(
                                    anoMes = targetYm,
                                    cardId = cardId,
                                    paymentDate = referenceDate,
                                    paymentMethod = method,
                                    today = referenceDate
                                )
                                if (result.isNotEmpty) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val prefix = if (cardLabel != null) "Fatura $cardLabel" else "Fatura"
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "$prefix de ${MoneyUtil.formatMesExtenso(targetYm)} paga.",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.restoreCreditInvoiceAction(
                                                previousTransactions = result.previousTransactions,
                                                fixedBillKeys = result.affectedFixedBillKeys,
                                                markFixedPaid = false,
                                                paymentIdToRemove = result.createdPaymentId
                                            )
                                        }
                                    }
                                }
                            },
                            onReopenInvoice = { targetYm, cardId ->
                                val result = store.reopenCreditInvoice(targetYm, cardId, today = referenceDate)
                                if (!result.success) {
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar(
                                            result.blockedReason ?: "Não foi possível reabrir esta fatura."
                                        )
                                    }
                                } else if (result.isNotEmpty) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "Fatura de ${MoneyUtil.formatMesExtenso(targetYm)} reaberta.",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.undoReopenCreditInvoice(result)
                                        }
                                    }
                                }
                            },
                            onAdvanceOpenInvoice = { targetYm, cardId, amountCents, method ->
                                val adv = store.advanceOpenCreditInvoice(
                                    anoMes = targetYm,
                                    cardId = cardId,
                                    amountCents = amountCents,
                                    paymentDate = referenceDate,
                                    paymentMethod = method,
                                    today = referenceDate
                                )
                                if (!adv.success) {
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar(
                                            adv.errorReason ?: "Não foi possível adiantar a fatura."
                                        )
                                    }
                                } else {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    val payId = adv.payment?.id
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "Adiantamento de ${MoneyUtil.formatBrlCents(amountCents, state.settings.ocultarSaldos)} registrado.",
                                            actionLabel = if (payId != null) "Desfazer" else null,
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed && payId != null) {
                                            store.undoAdvanceOpenInvoice(payId)
                                        }
                                    }
                                }
                            },
                            onPayInvoicePartial = { targetYm, cardId, paidCents, chargesCents, method ->
                                val partial = store.payCreditInvoicePartial(
                                    anoMes = targetYm,
                                    cardId = cardId,
                                    paidAmountCents = paidCents,
                                    chargesCents = chargesCents,
                                    paymentDate = referenceDate,
                                    paymentMethod = method,
                                    today = referenceDate
                                )
                                if (!partial.success) {
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar(
                                            partial.errorReason ?: "Não foi possível registrar o pagamento parcial."
                                        )
                                    }
                                } else {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "Pagamento parcial de ${MoneyUtil.formatBrlCents(paidCents, state.settings.ocultarSaldos)} registrado.",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.reopenCreditInvoice(targetYm, cardId, today = referenceDate)
                                        }
                                    }
                                }
                            },
                            onRecordRefund = { cardId, targetYm, nome, valorCents, categoria ->
                                val created = store.recordCreditRefund(
                                    cardId = cardId,
                                    invoiceYm = targetYm,
                                    nome = nome,
                                    valorCents = valorCents,
                                    categoria = categoria,
                                    dataIso = referenceDate.toString()
                                )
                                if (created != null) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "Estorno de ${MoneyUtil.formatBrlCents(valorCents, state.settings.ocultarSaldos)} registrado.",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.deleteTransaction(created.id)
                                        }
                                    }
                                }
                            },
                            onAnticipateInstallments = { groupId, count, fromEnd, targetYm, discountCents ->
                                val ant = store.anticipateInstallments(
                                    installmentGroupId = groupId,
                                    count = count,
                                    fromEnd = fromEnd,
                                    targetOpenInvoiceYm = targetYm,
                                    discountCents = discountCents,
                                    today = referenceDate
                                )
                                if (!ant.success) {
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar(
                                            ant.errorReason ?: "Não foi possível antecipar as parcelas."
                                        )
                                    }
                                } else {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "${ant.updatedItems.size} parcela(s) antecipada(s).",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.undoAnticipateInstallments(ant.previousItems)
                                        }
                                    }
                                }
                            },
                            onEditTx = { tx ->
                                editingTxId = tx.id
                                showLaunchSheet = true
                            },
                            onDeleteTx = { tx ->
                                store.deleteTransaction(tx.id)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "'${tx.nome}' excluído.",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.upsertTransaction(tx)
                                    }
                                }
                            },
                            onDeleteTxBatch = { items ->
                                store.deleteTransactionsByIds(items.map { it.id })
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "${items.size} parcela(s) excluída(s).",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.upsertTransactionsBatch(items)
                                    }
                                }
                            },
                            onEditFixedBill = { bill ->
                                editingCreditFixedBillId = bill.id
                            },
                            onDeleteFixedBill = { bill ->
                                store.deleteFixedBill(bill.id)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "Conta fixa '${bill.nome}' removida.",
                                        actionLabel = "Desfazer",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        store.upsertFixedBill(bill)
                                    }
                                }
                            },
                            listState = creditoListState
                        )

                        3 -> MetasScreen(
                            mesAtual = activeMonth,
                            state = state,
                            txsDoMes = txsDoMes,
                            referenceDate = referenceDate,
                            onUpsertGoal = { goal ->
                                store.upsertGoal(goal)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar(
                                        "${if (goal.isDivida) "Acordo" else "Meta"} '${goal.nome}' salva."
                                    )
                                }
                            },
                            onUpsertGoalWithInitial = { goal, initialSaved ->
                                store.upsertGoal(goal)
                                if (initialSaved > MoneyUtil.ZERO) {
                                    store.addGoalMovementReturning(
                                        goalId = goal.id,
                                        valorSigned = initialSaved,
                                        obs = "Saldo inicial",
                                        dataIso = referenceDate.toString()
                                    )
                                }
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar(
                                        "${if (goal.isDivida) "Acordo" else "Meta"} '${goal.nome}' salva."
                                    )
                                }
                            },
                            onDeleteGoal = { goalId ->
                                val goalBackup = state.goals.firstOrNull { it.id == goalId }
                                val movsBackup = state.goalLedger.filter { it.goalId == goalId }
                                store.deleteGoal(goalId)
                                scope.launch {
                                    val res = effectiveSnackbarHostState.showSnackbar(
                                        message = "Meta '${goalBackup?.nome ?: "selecionada"}' excluída",
                                        actionLabel = if (goalBackup != null) "Desfazer" else null,
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed && goalBackup != null) {
                                        store.restoreGoalWithMovements(goalBackup, movsBackup)
                                    }
                                }
                            },
                            onAddMovement = { goalId, valor, obs ->
                                val created = store.addGoalMovementReturning(
                                    goalId = goalId,
                                    valorSigned = valor,
                                    obs = obs,
                                    dataIso = referenceDate.toString()
                                )
                                if (created != null) {
                                    val isDebt = state.goals.firstOrNull { it.id == goalId }?.isDivida == true
                                    val msg = when {
                                        valor < MoneyUtil.ZERO -> "Resgate registrado."
                                        isDebt -> "Pagamento registrado."
                                        else -> "Aporte registrado."
                                    }
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = msg,
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.deleteGoalMovement(created.id)
                                        }
                                    }
                                } else {
                                    scope.launch {
                                        effectiveSnackbarHostState.showSnackbar("Valor inválido, saldo insuficiente ou resgate não permitido.")
                                    }
                                }
                            },
                            onDeleteMovement = { mov ->
                                val deleted = store.deleteGoalMovement(mov.id)
                                if (deleted) {
                                    scope.launch {
                                        val res = effectiveSnackbarHostState.showSnackbar(
                                            message = "Movimentação removida",
                                            actionLabel = "Desfazer",
                                            duration = SnackbarDuration.Short
                                        )
                                        if (res == SnackbarResult.ActionPerformed) {
                                            store.restoreGoalMovement(mov)
                                        }
                                    }
                                }
                            }
                        )

                        4 -> RelatoriosScreen(
                            mesAtual = activeMonth,
                            state = state,
                            transactionsByMonth = transactionsByMonth,
                            referenceDate = referenceDate,
                            onOpenCategoryEntries = { category ->
                                pendingLancamentosCategoryFilter = category
                                pendingLancamentosCategoryToken += 1
                                setActiveSubTab(0)
                                setActiveTab(1)
                            },
                            onExportCsv = {
                                val fileName = "norte-financeiro-$activeMonth.csv"
                                if (onRequestExportCsv != null) {
                                    onRequestExportCsv(fileName)
                                } else {
                                    fallbackExportCsvLauncher.launch(fileName)
                                }
                            }
                        )
                        }
                    }
                }
            }
        }

        val fabVisible = !activeShowBudgetEditor && (activeTab in 0..2)
        SnackbarHost(
            hostState = effectiveSnackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (fabVisible) 168.dp else 96.dp)
        )

        if (showLaunchSheet) {
            val launchSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = {
                    showLaunchSheet = false
                    editingTxId = null
                },
                sheetState = launchSheetState,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = designColors.card
            ) {
                LancamentoBottomSheet(
                    mesAtual = activeMonth,
                    initialType = launchInitialType,
                    editingItem = editingTx,
                    settings = state.settings,
                    initialPaymentMethod = launchInitialPaymentMethod,
                    initialCardId = launchInitialCardId,
                    existingTransactions = state.transactions,
                    creditCards = effectiveCreditCardsOf(state),
                    customCategories = state.customCategories,
                    financeState = state,
                    referenceDate = referenceDate,
                    onDismiss = {
                        showLaunchSheet = false
                        editingTxId = null
                        launchInitialCardId = null
                    },
                    onSave = { savedItem ->
                        val anterior = editingTx
                        store.upsertTransaction(savedItem)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showLaunchSheet = false
                        editingTxId = null
                        scope.launch {
                            val msg = if (anterior == null) {
                                "${savedItem.tipo.label} de ${MoneyUtil.formatBrl(savedItem.valor, state.settings.ocultarSaldos)} salva"
                            } else {
                                "${savedItem.tipo.label} atualizada"
                            }
                            val res = effectiveSnackbarHostState.showSnackbar(
                                message = msg,
                                actionLabel = "Desfazer",
                                duration = SnackbarDuration.Short
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                if (anterior == null) {
                                    store.deleteTransaction(savedItem.id)
                                } else {
                                    store.upsertTransaction(anterior)
                                }
                            }
                        }
                    },
                    onSaveBatch = { batchItems ->
                        val wasEditingGroup = editingTx != null
                        val previousGroupItems = if (wasEditingGroup) {
                            val ids = batchItems.mapTo(HashSet()) { it.id }
                            state.transactions.filter { it.id in ids }
                        } else {
                            emptyList()
                        }
                        store.upsertTransactionsBatch(batchItems)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showLaunchSheet = false
                        editingTxId = null
                        scope.launch {
                            val msg = if (wasEditingGroup) {
                                "${batchItems.size} parcelas atualizadas"
                            } else {
                                "Compra parcelada em ${batchItems.size}x salva"
                            }
                            val res = effectiveSnackbarHostState.showSnackbar(
                                message = msg,
                                actionLabel = "Desfazer",
                                duration = SnackbarDuration.Short
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                if (wasEditingGroup && previousGroupItems.isNotEmpty()) {
                                    store.upsertTransactionsBatch(previousGroupItems)
                                } else {
                                    store.deleteTransactionsByIds(batchItems.map { item -> item.id })
                                }
                            }
                        }
                    },
                    onSaveFixed = { savedFixed: FixedBill ->
                        store.upsertFixedBill(savedFixed)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        showLaunchSheet = false
                        editingTxId = null
                        scope.launch {
                            val res = effectiveSnackbarHostState.showSnackbar(
                                message = "Despesa fixa '${savedFixed.nome}' salva",
                                actionLabel = "Desfazer",
                                duration = SnackbarDuration.Short
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                store.deleteFixedBill(savedFixed.id)
                            }
                        }
                    }
                )
            }
        }

        if (showReconcileBalanceDialog) {
            val isFutureMonth = activeMonth.isAfter(YearMonth.from(referenceDate))
            ReconcileBalanceDialog(
                currentRealizedBalance = liveRealizedBalance,
                mesAtual = activeMonth,
                isFutureMonth = isFutureMonth,
                hideValues = state.settings.ocultarSaldos,
                onDismiss = { showReconcileBalanceDialog = false },
                onConfirm = { targetBalance, note ->
                    showReconcileBalanceDialog = false
                    val tx = buildBalanceAdjustmentTransaction(
                        currentRealizedBalance = liveRealizedBalance,
                        targetBankBalance = targetBalance,
                        mesAtual = activeMonth,
                        referenceDate = referenceDate,
                        note = note
                    )
                    if (tx != null) {
                        store.upsertTransaction(tx)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            val res = effectiveSnackbarHostState.showSnackbar(
                                message = "Saldo ajustado para ${MoneyUtil.formatBrl(targetBalance, state.settings.ocultarSaldos)}.",
                                actionLabel = "Desfazer",
                                duration = SnackbarDuration.Short
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                store.deleteTransaction(tx.id)
                            }
                        }
                    }
                }
            )
        }

        rolloverOfferForGoal?.let { offer ->
            RolloverToGoalDialog(
                offer = offer,
                goals = state.goals,
                hideValues = state.settings.ocultarSaldos,
                onDismiss = { rolloverOfferForGoal = null },
                onConfirm = { goal, valor ->
                    rolloverOfferForGoal = null
                    val obs = "Sobra de ${formatMesCurtoRollover(offer.sourceMonth)}"
                    val createdMov = store.saveMonthSurplusToGoal(
                        sourceMonth = offer.sourceMonth,
                        goalId = goal.id,
                        amount = valor,
                        obs = obs
                    )
                    if (createdMov != null) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            val res = effectiveSnackbarHostState.showSnackbar(
                                message = "${MoneyUtil.formatBrl(valor, state.settings.ocultarSaldos)} guardado em ${goal.nome}.",
                                actionLabel = "Desfazer",
                                duration = SnackbarDuration.Short
                            )
                            if (res == SnackbarResult.ActionPerformed) {
                                store.undoSaveMonthSurplusToGoal(offer.sourceMonth, createdMov.id)
                            }
                        }
                    }
                }
            )
        }

        editingCreditFixedBillId?.let { billId ->
            val billToEdit = state.fixedBills.firstOrNull { it.id == billId }
            if (billToEdit != null) {
                FixedBillEditorDialog(
                    initialBill = billToEdit,
                    isNew = false,
                    referenceMonth = activeMonth,
                    creditCards = effectiveCreditCardsOf(state),
                    customCategories = state.customCategories,
                    onDismiss = { editingCreditFixedBillId = null },
                    onSave = { updated ->
                        store.upsertFixedBill(updated)
                        editingCreditFixedBillId = null
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            effectiveSnackbarHostState.showSnackbar("Despesa fixa '${updated.nome}' salva.")
                        }
                    },
                    onSaveFromReferenceMonthOnly = { updatedFromMonth ->
                        store.splitFixedBillFromMonth(billToEdit.id, updatedFromMonth, activeMonth)
                        editingCreditFixedBillId = null
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        scope.launch {
                            effectiveSnackbarHostState.showSnackbar(
                                "Despesa fixa '${updatedFromMonth.nome}' atualizada de ${MoneyUtil.formatMesExtenso(activeMonth)} em diante."
                            )
                        }
                    }
                )
            } else {
                editingCreditFixedBillId = null
            }
        }

        if (showCreditCardSheet) {
            val cardSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            val cardToEdit = remember(isNewCreditCard, editingCreditCardId, state.creditCards) {
                if (isNewCreditCard) {
                    CreditCard(
                        id = UUID.randomUUID().toString(),
                        nome = "",
                        diaFechamento = 8,
                        diaVencimento = 15,
                        isDefault = state.creditCards.none { !it.isArchived },
                        bankPresetId = "CUSTOM"
                    )
                } else {
                    state.creditCards.firstOrNull { it.id == editingCreditCardId }
                }
            }
            if (cardToEdit != null) {
                ModalBottomSheet(
                    onDismissRequest = {
                        showCreditCardSheet = false
                        editingCreditCardId = null
                    },
                    sheetState = cardSheetState,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    containerColor = designColors.card
                ) {
                    CreditCardEditorSheet(
                        initialCard = cardToEdit,
                        isNew = isNewCreditCard,
                        appState = state,
                        referenceDate = referenceDate,
                        onDismiss = {
                            showCreditCardSheet = false
                            editingCreditCardId = null
                        },
                        onSave = { savedCard ->
                            store.upsertCreditCard(savedCard)
                            selectedCreditCardId = savedCard.id
                            showCreditCardSheet = false
                            editingCreditCardId = null
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            scope.launch {
                                effectiveSnackbarHostState.showSnackbar("Cartão '${savedCard.nome}' salvo.")
                            }
                        },
                        onArchive = { cardId ->
                            val res = store.archiveCreditCard(cardId, referenceDate)
                            showCreditCardSheet = false
                            editingCreditCardId = null
                            if (res.canArchive) {
                                if (selectedCreditCardId == cardId) selectedCreditCardId = null
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar("Cartão arquivado.")
                                }
                            } else {
                                scope.launch {
                                    effectiveSnackbarHostState.showSnackbar(
                                        res.reason ?: "Não foi possível arquivar este cartão."
                                    )
                                }
                            }
                        },
                        onDelete = { cardId ->
                            val ok = store.deleteCreditCard(cardId)
                            showCreditCardSheet = false
                            editingCreditCardId = null
                            if (ok && selectedCreditCardId == cardId) selectedCreditCardId = null
                            scope.launch {
                                effectiveSnackbarHostState.showSnackbar(
                                    if (ok) "Cartão excluído."
                                    else "Não é possível excluir um cartão com lançamentos vinculados."
                                )
                            }
                        }
                    )
                }
            }
        }

        if (showSettingsSheet) {
            val settingsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showSettingsSheet = false },
                sheetState = settingsSheetState,
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = designColors.card
            ) {
                AjustesBottomSheet(
                    mesAtual = activeMonth,
                    state = state,
                    referenceDate = referenceDate,
                    onSaveSettings = { updatedSettings ->
                        val mudouParaBeatrice =
                            !state.settings.themeMode.equals("BEATRICE", ignoreCase = true) &&
                                    updatedSettings.themeMode.equals("BEATRICE", ignoreCase = true)
                        store.updateSettings(updatedSettings)
                        if (mudouParaBeatrice) {
                            playBeatriceThemeAudio()
                        }
                    },
                    onUpsertGoal = { goal -> store.upsertGoal(goal) },
                    onDeleteGoal = { goalId -> store.deleteGoal(goalId) },
                    onUpsertCreditCard = { card ->
                        store.upsertCreditCard(card)
                        scope.launch {
                            effectiveSnackbarHostState.showSnackbar("Cartão '${card.nome}' salvo.")
                        }
                    },
                    onDeleteCreditCard = { cardId ->
                        val ok = store.deleteCreditCard(cardId)
                        scope.launch {
                            effectiveSnackbarHostState.showSnackbar(
                                if (ok) "Cartão removido."
                                else "Não é possível excluir um cartão com lançamentos vinculados. Arquive-o quando a fatura estiver zerada."
                            )
                        }
                    },
                    onUpsertCustomCategory = { cat ->
                        val ok = store.upsertCustomCategory(cat)
                        if (ok) {
                            scope.launch {
                                effectiveSnackbarHostState.showSnackbar("Categoria '${cat.nome}' salva.")
                            }
                        }
                        ok
                    },
                    onDeleteCustomCategory = { catId ->
                        val ok = store.deleteCustomCategory(catId)
                        if (ok) {
                            scope.launch {
                                effectiveSnackbarHostState.showSnackbar("Categoria removida. Itens movidos para 'Outros'.")
                            }
                        }
                    },
                    onExportBackupJson = triggerExportBackupJson,
                    onRestoreBackupJson = {
                        val mimeTypes = arrayOf("application/json", "text/plain", "*/*")
                        if (onRequestRestoreBackupJson != null) {
                            onRequestRestoreBackupJson(mimeTypes)
                        } else {
                            fallbackRestoreBackupLauncher.launch(mimeTypes)
                        }
                    },
                    hasAutoSnapshot = hasAutoSnapshot,
                    onRestoreAutoSnapshot = {
                        scope.launch {
                            val ok = store.restoreLastAutoSnapshotSuspending()
                            if (ok) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                effectiveSnackbarHostState.showSnackbar("Estado anterior restaurado com sucesso!")
                            } else {
                                effectiveSnackbarHostState.showSnackbar("Nenhum snapshot automático encontrado.")
                            }
                        }
                    },
                    onExportCsv = {
                        val fileName = "financas_${activeMonth}.csv"
                        if (onRequestExportCsv != null) {
                            onRequestExportCsv(fileName)
                        } else {
                            fallbackExportCsvLauncher.launch(fileName)
                        }
                    },
                    onTestReminder = {
                        scope.launch {
                            val sent = withContext(Dispatchers.IO) {
                                ReminderScheduler.sendNotificationIfNeeded(context, isTest = true)
                            }
                            effectiveSnackbarHostState.showSnackbar(
                                if (sent) "Notificação de teste enviada."
                                else "Permissão de notificação desativada no aparelho."
                            )
                        }
                    },
                    onClose = { showSettingsSheet = false },
                    onOpenBudgetEditor = {
                        showSettingsSheet = false
                        budgetEditorInitialAction = null
                        setActiveShowBudgetEditor(true)
                    }
                )
            }
        }
    }
}

@Composable
private fun RolloverToGoalDialog(
    offer: MonthRolloverOffer,
    goals: List<GoalItem>,
    hideValues: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (GoalItem, BigDecimal) -> Unit
) {
    val colors = FinanceTheme.colors
    val maxCents = remember(offer.realizedSurplus) { MoneyUtil.toCents(offer.realizedSurplus).coerceAtLeast(0L) }
    var centsRaw by remember(offer.sourceMonth, maxCents) { mutableStateOf(maxCents) }
    var selectedGoalId by remember(offer.sourceMonth, goals) { mutableStateOf(goals.firstOrNull()?.id.orEmpty()) }
    val valor = MoneyUtil.fromCents(centsRaw)
    val isInvalid = centsRaw <= 0L || centsRaw > maxCents
    val selectedGoal = goals.firstOrNull { it.id == selectedGoalId }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Guardar sobra em uma meta",
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Disponível de ${formatMesCurtoRollover(offer.sourceMonth)}: ${MoneyUtil.formatBrl(offer.realizedSurplus, hideValues)}",
                    fontSize = 13.sp,
                    color = colors.textSecondary
                )
                CentsMaskedField(
                    centsRaw = centsRaw,
                    onCentsChange = { centsRaw = it },
                    label = "Valor do aporte (R$)",
                    isError = isInvalid,
                    supportingText = if (isInvalid) {
                        {
                            Text(
                                text = if (centsRaw <= 0L) "Informe um valor maior que zero."
                                else "O valor não pode passar de ${MoneyUtil.formatBrl(offer.realizedSurplus, hideValues)}.",
                                fontSize = 11.sp
                            )
                        }
                    } else null
                )
                if (centsRaw in 1L until maxCents) {
                    val remainingStr = MoneyUtil.formatBrl(MoneyUtil.fromCents(maxCents - centsRaw), hideValues)
                    Text(
                        text = "O restante ($remainingStr) não será levado automaticamente para o próximo mês.",
                        fontSize = 11.5.sp,
                        color = colors.textSecondary
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Escolha a meta",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.textSecondary
                    )
                    goals.forEach { goal ->
                        val isSel = goal.id == selectedGoalId
                        Surface(
                            onClick = { selectedGoalId = goal.id },
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSel) colors.primaryContainer else colors.cardSecondary,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                RadioButton(
                                    selected = isSel,
                                    onClick = { selectedGoalId = goal.id }
                                )
                                Text(
                                    text = goal.nome,
                                    fontSize = 14.sp,
                                    color = if (isSel) colors.onPrimaryContainer else colors.textPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (!isInvalid && selectedGoal != null) {
                        onConfirm(selectedGoal, valor)
                    }
                },
                enabled = !isInvalid && selectedGoal != null,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text("Confirmar aporte", fontWeight = FontWeight.SemiBold)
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
private fun ReconcileBalanceDialog(
    currentRealizedBalance: BigDecimal,
    mesAtual: YearMonth,
    isFutureMonth: Boolean,
    hideValues: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (BigDecimal, String) -> Unit
) {
    val colors = FinanceTheme.colors
    var targetCentsRaw by remember(currentRealizedBalance) {
        mutableLongStateOf(MoneyUtil.toCents(currentRealizedBalance.abs()).coerceAtLeast(0L))
    }
    var isNegative by remember(currentRealizedBalance) {
        mutableStateOf(currentRealizedBalance.compareTo(MoneyUtil.ZERO) < 0)
    }
    var note by remember { mutableStateOf("") }

    val targetAbs = MoneyUtil.fromCents(targetCentsRaw)
    val targetSigned = if (isNegative && targetCentsRaw > 0L) -targetAbs else targetAbs
    val delta = targetSigned - currentRealizedBalance
    val hasDelta = delta.compareTo(MoneyUtil.ZERO) != 0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.card,
        title = {
            Text(
                text = "Ajustar saldo em conta",
                fontWeight = FontWeight.SemiBold,
                color = colors.textPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Referente a ${MoneyUtil.formatMesExtenso(mesAtual)}",
                    fontSize = 12.sp,
                    color = colors.textSecondary
                )

                if (isFutureMonth) {
                    Text(
                        text = "Atenção: este é um mês futuro. Normalmente a conciliação é feita no mês atual.",
                        fontSize = 12.sp,
                        color = colors.alerta
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.cardSecondary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Saldo atual no app",
                            fontSize = 13.sp,
                            color = colors.textSecondary
                        )
                        Text(
                            text = MoneyUtil.formatBrl(currentRealizedBalance, hideValues),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !isNegative,
                        onClick = { isNegative = false },
                        label = { Text("Positivo", fontSize = 12.sp) },
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = isNegative,
                        onClick = { isNegative = true },
                        label = { Text("Negativo", fontSize = 12.sp) },
                        shape = CircleShape,
                        modifier = Modifier.weight(1f)
                    )
                }

                CentsMaskedField(
                    centsRaw = targetCentsRaw,
                    onCentsChange = { targetCentsRaw = it },
                    label = "Saldo real no banco (R$)"
                )

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Motivo (opcional)") },
                    placeholder = { Text("Ex.: pequenos gastos, troco") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = when {
                        !hasDelta -> "O saldo informado já coincide com o do app."
                        delta > MoneyUtil.ZERO -> "Será lançada uma receita de ajuste de +${MoneyUtil.formatBrl(delta, hideValues)}."
                        else -> "Será lançada uma despesa de ajuste de −${MoneyUtil.formatBrl(delta.abs(), hideValues)} (Outros)."
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = when {
                        !hasDelta -> colors.textSecondary
                        delta > MoneyUtil.ZERO -> colors.income
                        else -> colors.expense
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (hasDelta) {
                        onConfirm(targetSigned, note)
                    }
                },
                enabled = hasDelta,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary
                )
            ) {
                Text("Confirmar ajuste", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = colors.textSecondary)
            }
        }
    )
}
