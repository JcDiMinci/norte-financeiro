package com.financasquinzenal.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.rules.isCreditPaymentMethod
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.components.CentsMaskedField
import com.financasquinzenal.app.ui.components.CleanCard
import com.financasquinzenal.app.ui.components.EditorialPillBadge
import com.financasquinzenal.app.ui.components.EditorialProgressBar
import com.financasquinzenal.app.ui.components.EditorialSegmentedTabs
import com.financasquinzenal.app.ui.theme.FinanceTheme
import java.math.BigDecimal
import java.time.YearMonth
import java.util.UUID

internal fun isValidDayOfMonth(raw: String): Boolean {
    val day = raw.toIntOrNull() ?: return false
    return day in 1..31
}

internal fun validateOnboardingFixedBill(
    nome: String,
    valorCents: Long,
    diaRaw: String,
    formaPagamento: String
): String? = when {
    nome.isBlank() -> "Informe o nome da conta fixa."
    valorCents <= 0L -> "Informe um valor maior que zero."
    !isCreditPaymentMethod(formaPagamento) && !isValidDayOfMonth(diaRaw) ->
        "Informe um dia de vencimento válido entre 1 e 31."
    else -> null
}

internal fun validateOnboardingGoalAmounts(
    nome: String,
    targetCents: Long,
    savedCents: Long,
    isDivida: Boolean
): String? = when {
    nome.isBlank() -> "Informe o nome da meta ou acordo."
    targetCents <= 0L -> if (isDivida) {
        "Informe um valor total maior que zero."
    } else {
        "Informe um valor alvo maior que zero."
    }
    savedCents > targetCents -> if (isDivida) {
        "O valor já pago não pode ser maior que o total da dívida."
    } else {
        "O valor já guardado não pode ser maior que o valor alvo."
    }
    else -> null
}

private data class OnboardingBillPreset(
    val nome: String,
    val categoria: String
)

private data class OnboardingGoalPreset(
    val nome: String,
    val isDivida: Boolean
)

private val onboardingBillPresets = listOf(
    OnboardingBillPreset("Aluguel", "Moradia"),
    OnboardingBillPreset("Internet", "Moradia"),
    OnboardingBillPreset("Energia", "Moradia"),
    OnboardingBillPreset("Água", "Moradia"),
    OnboardingBillPreset("Academia", "Saúde"),
    OnboardingBillPreset("Streaming", "Lazer e Assinaturas")
)

private val onboardingGoalPresets = listOf(
    OnboardingGoalPreset("Reserva de emergência", false),
    OnboardingGoalPreset("Viagem", false),
    OnboardingGoalPreset("Quitar dívida", true)
)

private data class DraftFixedBill(
    val id: String = UUID.randomUUID().toString(),
    val nome: String,
    val categoria: String,
    val valor: BigDecimal,
    val diaVencimento: Int,
    val formaPagamento: String
)

private data class DraftGoal(
    val id: String = UUID.randomUUID().toString(),
    val nome: String,
    val metaValor: BigDecimal,
    val savedInicial: BigDecimal,
    val isDivida: Boolean
)

private val DraftBillsSaver = listSaver<List<DraftFixedBill>, List<String>>(
    save = { list ->
        list.map { listOf(it.id, it.nome, it.categoria, it.valor.toPlainString(), it.diaVencimento.toString(), it.formaPagamento) }
    },
    restore = { saved ->
        saved.mapNotNull { row ->
            if (row.size < 6) null else DraftFixedBill(
                id = row[0],
                nome = row[1],
                categoria = row[2],
                valor = row[3].toBigDecimalOrNull() ?: MoneyUtil.ZERO,
                diaVencimento = row[4].toIntOrNull()?.coerceIn(1, 31) ?: 10,
                formaPagamento = row[5]
            )
        }
    }
)

private val DraftGoalsSaver = listSaver<List<DraftGoal>, List<String>>(
    save = { list ->
        list.map { listOf(it.id, it.nome, it.metaValor.toPlainString(), it.savedInicial.toPlainString(), it.isDivida.toString()) }
    },
    restore = { saved ->
        saved.mapNotNull { row ->
            if (row.size < 5) null else DraftGoal(
                id = row[0],
                nome = row[1],
                metaValor = row[2].toBigDecimalOrNull() ?: MoneyUtil.ZERO,
                savedInicial = row[3].toBigDecimalOrNull() ?: MoneyUtil.ZERO,
                isDivida = row[4].toBooleanStrictOrNull() ?: false
            )
        }
    }
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnboardingScreen(
    initialSettings: AppSettings = AppSettings(),
    onRestoreBackup: (() -> Unit)? = null,
    onFinish: (
        newSettings: AppSettings,
        bills: List<FixedBill>,
        goalsWithInitialSaved: List<Pair<GoalItem, BigDecimal>>,
        lancarSalarioMesAtual: Boolean,
        diaPagamentoUnico: Int,
        defaultCardName: String,
        createDefaultCard: Boolean
    ) -> Unit
) {
    val colors = FinanceTheme.colors
    var step by rememberSaveable { mutableIntStateOf(0) }
    var showSkipConfirmDialog by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = step > 0) {
        step -= 1
    }

    // Etapa 1 (step == 1): Recebimento e Cartão
    val initialIncomeMode = when {
        initialSettings.salarioDia01 > MoneyUtil.ZERO || initialSettings.salarioDia15 > MoneyUtil.ZERO ->
            if (initialSettings.mensalUnico) "unico" else "quinzenal"
        else -> null
    }
    var modoRecebimento by rememberSaveable { mutableStateOf<String?>(initialIncomeMode) }
    val modoQuinzenal = modoRecebimento == "quinzenal"
    var sal01Cents by rememberSaveable {
        mutableLongStateOf(MoneyUtil.toCents(initialSettings.salarioDia01).coerceAtLeast(0L))
    }
    var sal15Cents by rememberSaveable {
        mutableLongStateOf(MoneyUtil.toCents(initialSettings.salarioDia15).coerceAtLeast(0L))
    }
    var diaUnicoText by rememberSaveable {
        mutableStateOf(initialSettings.diaPagamentoUnico.coerceIn(1, 31).toString())
    }
    var diaPagQ1Text by rememberSaveable {
        mutableStateOf(initialSettings.diaPagamentoQ1.coerceIn(1, 31).toString())
    }
    var diaPagQ2Text by rememberSaveable {
        mutableStateOf(initialSettings.diaPagamentoQ2.coerceIn(1, 31).toString())
    }
    var fechamentoText by rememberSaveable { mutableStateOf(initialSettings.diaFechamentoCartao.toString()) }
    var vencimentoText by rememberSaveable { mutableStateOf(initialSettings.diaVencimentoCartao.toString()) }
    var usaCartaoCredito by rememberSaveable { mutableStateOf(true) }
    var cardNome by rememberSaveable { mutableStateOf("") }
    var step1ErrorMsg by rememberSaveable { mutableStateOf<String?>(null) }
    var lancarMesAtual by rememberSaveable { mutableStateOf(true) }
    val hasSalario = when (modoRecebimento) {
        "quinzenal" -> sal01Cents > 0L || sal15Cents > 0L
        "unico" -> sal01Cents > 0L
        else -> false
    }
    val effectiveCardDueDay = if (usaCartaoCredito) {
        (vencimentoText.toIntOrNull() ?: initialSettings.diaVencimentoCartao).coerceIn(1, 31)
    } else {
        initialSettings.diaVencimentoCartao.coerceIn(1, 31)
    }

    // Etapa 2 (step == 2): Contas Fixas
    var draftBills by rememberSaveable(stateSaver = DraftBillsSaver) { mutableStateOf(listOf()) }
    var editingBillId by rememberSaveable { mutableStateOf<String?>(null) }
    var billNome by rememberSaveable { mutableStateOf("") }
    var billValorCents by rememberSaveable { mutableLongStateOf(0L) }
    var billDiaText by rememberSaveable { mutableStateOf("10") }
    var billCategoria by rememberSaveable { mutableStateOf(CategoryCatalog.expenseCategories.first()) }
    var billForma by rememberSaveable { mutableStateOf(CategoryCatalog.paymentMethods.first()) }
    var catMenuExpanded by remember { mutableStateOf(false) }
    var billErrorMsg by rememberSaveable { mutableStateOf<String?>(null) }
    val billIsCredit = isCreditPaymentMethod(billForma)

    // Etapa 3 (step == 3): Metas e Acordos
    var draftGoals by rememberSaveable(stateSaver = DraftGoalsSaver) { mutableStateOf(listOf()) }
    var editingGoalId by rememberSaveable { mutableStateOf<String?>(null) }
    var goalNome by rememberSaveable { mutableStateOf("") }
    var goalTargetCents by rememberSaveable { mutableLongStateOf(0L) }
    var goalSavedCents by rememberSaveable { mutableLongStateOf(0L) }
    var goalIsDivida by rememberSaveable { mutableStateOf(false) }
    var goalErrorMsg by rememberSaveable { mutableStateOf<String?>(null) }

    val salario01 = MoneyUtil.fromCents(sal01Cents.coerceAtLeast(0L))
    val salario15 = MoneyUtil.fromCents(sal15Cents.coerceAtLeast(0L))
    val diaUnico = (diaUnicoText.toIntOrNull() ?: initialSettings.diaPagamentoUnico).coerceIn(1, 31)
    val diaPagQ1 = (diaPagQ1Text.toIntOrNull() ?: 1).coerceIn(1, 31)
    val diaPagQ2 = (diaPagQ2Text.toIntOrNull() ?: 15).coerceIn(1, 31)

    if (showSkipConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showSkipConfirmDialog = false },
            shape = RoundedCornerShape(24.dp),
            containerColor = colors.card,
            title = {
                Text(
                    text = "Pular configuração inicial?",
                    fontWeight = FontWeight.Bold,
                    color = colors.tx
                )
            },
            text = {
                Text(
                    text = "Você entrará no aplicativo sem salário, contas fixas ou metas cadastradas. Tudo poderá ser configurado depois em Configurações.",
                    fontSize = 14.sp,
                    color = colors.tx2
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSkipConfirmDialog = false
                        onFinish(
                            initialSettings.copy(
                                salarioDia01 = MoneyUtil.ZERO,
                                salarioDia15 = MoneyUtil.ZERO,
                                tetoVariavel = MoneyUtil.ZERO,
                                budgetAllocation = CategoryBudgetAllocation()
                            ),
                            emptyList(),
                            emptyList(),
                            false,
                            initialSettings.diaPagamentoUnico.coerceIn(1, 31),
                            "",
                            false
                        )
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary
                    )
                ) {
                    Text("Pular mesmo assim", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSkipConfirmDialog = false }) {
                    Text("Configurar agora", color = colors.tx2)
                }
            }
        )
    }

    Scaffold(
        containerColor = colors.bg,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            Surface(
                color = colors.card,
                tonalElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    HorizontalDivider(color = colors.line)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (step > 0) {
                            OutlinedButton(
                                onClick = { step -= 1 },
                                shape = CircleShape,
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Voltar")
                            }
                        } else {
                            TextButton(
                                onClick = { showSkipConfirmDialog = true },
                                modifier = Modifier.height(48.dp)
                            ) {
                                Text("Pular")
                            }
                        }

                        Button(
                            onClick = {
                                if (step == 1) {
                                    val payDaysValid = when (modoRecebimento) {
                                        "quinzenal" -> isValidDayOfMonth(diaPagQ1Text) && isValidDayOfMonth(diaPagQ2Text)
                                        "unico" -> isValidDayOfMonth(diaUnicoText)
                                        else -> true
                                    }
                                    if (!payDaysValid) {
                                        step1ErrorMsg = "Informe um dia de pagamento válido entre 1 e 31."
                                        return@Button
                                    }
                                    if (usaCartaoCredito && (!isValidDayOfMonth(fechamentoText) || !isValidDayOfMonth(vencimentoText))) {
                                        step1ErrorMsg = "Informe dias de fechamento e vencimento do cartão entre 1 e 31."
                                        return@Button
                                    }
                                    step1ErrorMsg = null
                                }
                                var effectiveDraftBills = draftBills
                                if (step == 2 && (billNome.isNotBlank() || billValorCents > 0L)) {
                                    val validationErr = validateOnboardingFixedBill(
                                        nome = billNome,
                                        valorCents = billValorCents,
                                        diaRaw = billDiaText,
                                        formaPagamento = billForma
                                    )
                                    if (validationErr == null) {
                                        val updatedBill = DraftFixedBill(
                                            id = editingBillId ?: UUID.randomUUID().toString(),
                                            nome = billNome.trim(),
                                            categoria = billCategoria,
                                            valor = MoneyUtil.fromCents(billValorCents),
                                            diaVencimento = if (isCreditPaymentMethod(billForma)) {
                                                effectiveCardDueDay
                                            } else {
                                                (billDiaText.toIntOrNull() ?: 10).coerceIn(1, 31)
                                            },
                                            formaPagamento = billForma
                                        )
                                        effectiveDraftBills = if (editingBillId != null) {
                                            draftBills.map { if (it.id == editingBillId) updatedBill else it }
                                        } else {
                                            draftBills + updatedBill
                                        }
                                        draftBills = effectiveDraftBills
                                        editingBillId = null
                                        billNome = ""
                                        billValorCents = 0L
                                        billErrorMsg = null
                                    } else {
                                        billErrorMsg = if (billNome.isNotBlank() && billValorCents > 0L) {
                                            validationErr
                                        } else {
                                            "Complete ou limpe os campos da conta antes de continuar."
                                        }
                                        return@Button
                                    }
                                }
                                var effectiveDraftGoals = draftGoals
                                if (step == 3 && (goalNome.isNotBlank() || goalTargetCents > 0L || goalSavedCents > 0L)) {
                                    val validationErr = validateOnboardingGoalAmounts(
                                        nome = goalNome,
                                        targetCents = goalTargetCents,
                                        savedCents = goalSavedCents,
                                        isDivida = goalIsDivida
                                    )
                                    if (validationErr == null) {
                                        val updatedGoal = DraftGoal(
                                            id = editingGoalId ?: UUID.randomUUID().toString(),
                                            nome = goalNome.trim(),
                                            metaValor = MoneyUtil.fromCents(goalTargetCents),
                                            savedInicial = MoneyUtil.fromCents(goalSavedCents),
                                            isDivida = goalIsDivida
                                        )
                                        effectiveDraftGoals = if (editingGoalId != null) {
                                            draftGoals.map { if (it.id == editingGoalId) updatedGoal else it }
                                        } else {
                                            draftGoals + updatedGoal
                                        }
                                        draftGoals = effectiveDraftGoals
                                        editingGoalId = null
                                        goalNome = ""
                                        goalTargetCents = 0L
                                        goalSavedCents = 0L
                                        goalErrorMsg = null
                                    } else {
                                        goalErrorMsg = if (goalNome.isNotBlank() && goalTargetCents > 0L && goalSavedCents > goalTargetCents) {
                                            validationErr
                                        } else {
                                            "Complete ou limpe os campos da meta antes de continuar."
                                        }
                                        return@Button
                                    }
                                }
                                if (step < 3) {
                                    step += 1
                                } else {
                                    val fixedDomain = effectiveDraftBills.map { d ->
                                        FixedBill(
                                            id = d.id,
                                            nome = d.nome.trim(),
                                            categoria = d.categoria,
                                            valor = d.valor,
                                            diaVencimento = if (isCreditPaymentMethod(d.formaPagamento)) {
                                                effectiveCardDueDay
                                            } else {
                                                d.diaVencimento
                                            },
                                            formaPagamento = d.formaPagamento,
                                            inicioYm = YearMonth.now().toString()
                                        )
                                    }
                                    val goalsDomain = effectiveDraftGoals.map { g ->
                                        GoalItem(
                                            id = g.id,
                                            nome = g.nome.trim(),
                                            metaValor = g.metaValor,
                                            isDivida = g.isDivida
                                        ) to g.savedInicial
                                    }

                                    val finalSettings = initialSettings.copy(
                                        salarioDia01 = if (modoRecebimento != null) salario01 else MoneyUtil.ZERO,
                                        salarioDia15 = if (modoQuinzenal) salario15 else MoneyUtil.ZERO,
                                        tetoVariavel = MoneyUtil.ZERO,
                                        diaFechamentoCartao = if (usaCartaoCredito) {
                                            (fechamentoText.toIntOrNull() ?: initialSettings.diaFechamentoCartao).coerceIn(1, 31)
                                        } else {
                                            initialSettings.diaFechamentoCartao
                                        },
                                        diaVencimentoCartao = if (usaCartaoCredito) {
                                            (vencimentoText.toIntOrNull() ?: initialSettings.diaVencimentoCartao).coerceIn(1, 31)
                                        } else {
                                            initialSettings.diaVencimentoCartao
                                        },
                                        budgetAllocation = CategoryBudgetAllocation(),
                                        mensalUnico = !modoQuinzenal,
                                        diaPagamentoUnico = diaUnico,
                                        diaPagamentoQ1 = diaPagQ1,
                                        diaPagamentoQ2 = diaPagQ2
                                    )
                                    onFinish(
                                        finalSettings,
                                        fixedDomain,
                                        goalsDomain,
                                        lancarMesAtual && hasSalario,
                                        if (modoQuinzenal) 1 else diaUnico,
                                        if (usaCartaoCredito) cardNome.trim().take(32) else "",
                                        usaCartaoCredito
                                    )
                                }
                            },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.primary,
                                contentColor = colors.onPrimary
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            val primaryButtonLabel = when (step) {
                                2 -> if (draftBills.isEmpty() && billNome.isBlank() && billValorCents == 0L) {
                                    "Pular esta etapa"
                                } else {
                                    "Continuar"
                                }
                                3 -> when {
                                    hasSalario -> "Continuar para o orçamento"
                                    draftGoals.isEmpty() && goalNome.isBlank() && goalTargetCents == 0L && goalSavedCents == 0L ->
                                        "Pular e entrar"
                                    else -> "Concluir e entrar"
                                }
                                else -> "Continuar"
                            }
                            Text(
                                text = primaryButtonLabel,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                repeat(4) { idx ->
                    EditorialProgressBar(
                        progress = if (idx <= step) 1f else 0f,
                        fillColor = colors.primary,
                        trackColor = colors.card2,
                        height = 6.dp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            val stepLabel = when (step) {
                0 -> "Etapa 1 de 4 · Boas-vindas"
                1 -> "Etapa 2 de 4 · Renda e cartão"
                2 -> "Etapa 3 de 4 · Contas fixas"
                else -> "Etapa 4 de 4 · Metas"
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                EditorialPillBadge(
                    text = stepLabel,
                    containerColor = colors.primaryContainer,
                    contentColor = colors.onPrimaryContainer
                )
                Text(
                    text = "Norte Financeiro",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.tx2
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                when (step) {
                    0 -> {
                        item {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(24.dp),
                                color = colors.hero
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.linearGradient(
                                                colors = listOf(colors.heroGradientStart, colors.heroGradientEnd)
                                            )
                                        )
                                        .padding(22.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Image(
                                                painter = painterResource(id = R.drawable.ic_norte_financeiro),
                                                contentDescription = "Norte Financeiro",
                                                contentScale = ContentScale.Fit,
                                                modifier = Modifier
                                                    .size(52.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                            )
                                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Text(
                                                    text = "Norte Financeiro",
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = colors.onHero
                                                )
                                                Surface(
                                                    shape = CircleShape,
                                                    color = colors.heroCellBg
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Filled.Lock,
                                                            contentDescription = null,
                                                            tint = colors.onHero,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                        Text(
                                                            text = "100% offline e privado",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = colors.onHero
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        Text(
                                            text = "Seu controle financeiro, no seu ritmo",
                                            fontSize = 23.sp,
                                            lineHeight = 29.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = (-0.5).sp,
                                            color = colors.onHero
                                        )
                                        Text(
                                            text = "Acompanhe o que entrou, suas contas fixas, limites por categoria e metas em um só lugar — para salário único, quinzenal ou renda variável.",
                                            fontSize = 14.sp,
                                            lineHeight = 20.sp,
                                            color = colors.onHero2
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = colors.heroCellBg,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Info,
                                                    contentDescription = null,
                                                    tint = colors.onHero,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = "Sem conta e sem nuvem — quando quiser, salve um backup .json em Configurações.",
                                                    fontSize = 12.sp,
                                                    lineHeight = 17.sp,
                                                    color = colors.onHero2
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item {
                            CleanCard {
                                Text("O que vamos configurar agora:", fontWeight = FontWeight.SemiBold, color = colors.tx)
                                Spacer(Modifier.height(8.dp))
                                listOf(
                                    "Frequência e valor do seu salário + datas do cartão",
                                    "Contas fixas recorrentes (aluguel, internet, mensalidades)",
                                    "Metas, reservas ou acordos que você queira acompanhar"
                                ).forEach { itemTxt ->
                                    Row(
                                        modifier = Modifier.padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.CheckCircle,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(itemTxt, fontSize = 13.sp, color = colors.tx)
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Tudo é opcional e pode ser ajustado depois em Configurações.",
                                    fontSize = 12.sp,
                                    color = colors.tx2
                                )
                            }
                        }
                        if (onRestoreBackup != null) {
                            item {
                                CleanCard {
                                    Text(
                                        text = "Reinstalou o aplicativo ou trocou de aparelho?",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.tx
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = "Importe seu arquivo de backup (.json) e recupere lançamentos, contas fixas, orçamento e metas imediatamente.",
                                        fontSize = 12.sp,
                                        color = colors.tx2
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedButton(
                                        onClick = onRestoreBackup,
                                        shape = CircleShape,
                                        border = BorderStroke(1.dp, colors.primary),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Restore,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = "Já tenho backup — Restaurar (.json)",
                                            color = colors.primary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    1 -> {
                        item {
                            CleanCard {
                                Text("Como você recebe seu salário?", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.tx)
                                Spacer(Modifier.height(12.dp))
                                EditorialSegmentedTabs(
                                    options = listOf("Único (1x)", "Quinzenal (2x)"),
                                    selectedIndex = when (modoRecebimento) {
                                        "unico" -> 0
                                        "quinzenal" -> 1
                                        else -> -1
                                    },
                                    onSelected = { idx ->
                                        modoRecebimento = if (idx == 0) "unico" else "quinzenal"
                                        step1ErrorMsg = null
                                    }
                                )

                                Spacer(Modifier.height(10.dp))

                                when (modoRecebimento) {
                                    null -> {
                                        Surface(
                                            shape = RoundedCornerShape(14.dp),
                                            color = colors.card2,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text(
                                                    text = "Escolha como prefere acompanhar seu mês:",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = colors.tx
                                                )
                                                Text(
                                                    text = "• Único (1x): mostra o mês inteiro unificado, sem divisão por quinzenas.",
                                                    fontSize = 12.sp,
                                                    lineHeight = 17.sp,
                                                    color = colors.tx2
                                                )
                                                Text(
                                                    text = "• Quinzenal (2x): divide o mês em 1ª e 2ª quinzena (ideal para adiantamento + pagamento).",
                                                    fontSize = 12.sp,
                                                    lineHeight = 17.sp,
                                                    color = colors.tx2
                                                )
                                            }
                                        }
                                    }

                                    "quinzenal" -> {
                                        Text(
                                            text = "Divide o mês em 1ª e 2ª quinzena para acompanhar o saldo de cada metade.",
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = colors.tx2
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        CentsMaskedField(
                                            centsRaw = sal01Cents,
                                            onCentsChange = { sal01Cents = it.coerceAtLeast(0L) },
                                            label = "Valor 1ª Quinzena"
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        CentsMaskedField(
                                            centsRaw = sal15Cents,
                                            onCentsChange = { sal15Cents = it.coerceAtLeast(0L) },
                                            label = "Valor 2ª Quinzena"
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedTextField(
                                                value = diaPagQ1Text,
                                                onValueChange = {
                                                    diaPagQ1Text = it.filter { ch -> ch.isDigit() }.take(2)
                                                    step1ErrorMsg = null
                                                },
                                                label = { Text("Dia 1ª parcela") },
                                                isError = (diaPagQ1Text.isNotEmpty() && !isValidDayOfMonth(diaPagQ1Text)) ||
                                                    (step1ErrorMsg != null && !isValidDayOfMonth(diaPagQ1Text)),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                singleLine = true,
                                                shape = RoundedCornerShape(16.dp),
                                                modifier = Modifier.weight(1f)
                                            )
                                            OutlinedTextField(
                                                value = diaPagQ2Text,
                                                onValueChange = {
                                                    diaPagQ2Text = it.filter { ch -> ch.isDigit() }.take(2)
                                                    step1ErrorMsg = null
                                                },
                                                label = { Text("Dia 2ª parcela") },
                                                isError = (diaPagQ2Text.isNotEmpty() && !isValidDayOfMonth(diaPagQ2Text)) ||
                                                    (step1ErrorMsg != null && !isValidDayOfMonth(diaPagQ2Text)),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                singleLine = true,
                                                shape = RoundedCornerShape(16.dp),
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Nos meses seguintes, você registra os salários quinzenais com 1 toque na tela Início.",
                                            fontSize = 12.sp,
                                            color = colors.tx2
                                        )
                                    }

                                    else -> {
                                        Text(
                                            text = "Mês inteiro unificado, sem divisão por quinzenas.",
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = colors.tx2
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        CentsMaskedField(
                                            centsRaw = sal01Cents,
                                            onCentsChange = { sal01Cents = it.coerceAtLeast(0L) },
                                            label = "Salário mensal total"
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedTextField(
                                            value = diaUnicoText,
                                            onValueChange = {
                                                diaUnicoText = it.filter { ch -> ch.isDigit() }.take(2)
                                                step1ErrorMsg = null
                                            },
                                            label = { Text("Dia do pagamento (1 a 31)") },
                                            isError = (diaUnicoText.isNotEmpty() && !isValidDayOfMonth(diaUnicoText)) ||
                                                (step1ErrorMsg != null && !isValidDayOfMonth(diaUnicoText)),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Nos meses seguintes, você registra o salário do mês com 1 toque na tela Início.",
                                            fontSize = 12.sp,
                                            color = colors.tx2
                                        )
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.card2,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Info,
                                            contentDescription = null,
                                            tint = colors.tx2,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Tem renda variável ou é autônomo? Pode avançar sem escolher salário agora e lançar cada entrada quando receber — ou cadastrar receitas recorrentes depois.",
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = colors.tx2
                                        )
                                    }
                                }

                                if (hasSalario) {
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .toggleable(
                                                value = lancarMesAtual,
                                                role = Role.Switch,
                                                onValueChange = { lancarMesAtual = it }
                                            )
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Lançar salário no mês atual agora",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = colors.tx
                                            )
                                            Text(
                                                text = "Registra seu salário automaticamente neste mês (se o dia ainda não chegou, entra como A receber).",
                                                fontSize = 11.sp,
                                                lineHeight = 15.sp,
                                                color = colors.tx2
                                            )
                                        }
                                        Switch(
                                            checked = lancarMesAtual,
                                            onCheckedChange = null
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            CleanCard {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .toggleable(
                                            value = usaCartaoCredito,
                                            role = Role.Switch,
                                            onValueChange = {
                                                usaCartaoCredito = it
                                                step1ErrorMsg = null
                                            }
                                        )
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Uso cartão de crédito",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = colors.tx
                                        )
                                        Text(
                                            text = if (usaCartaoCredito) {
                                                "Organize compras parceladas e datas de fatura"
                                            } else {
                                                "Você pode ativar ou cadastrar cartões depois em Configurações"
                                            },
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = colors.tx2
                                        )
                                    }
                                    Switch(
                                        checked = usaCartaoCredito,
                                        onCheckedChange = null
                                    )
                                }

                                if (usaCartaoCredito) {
                                    Spacer(Modifier.height(10.dp))
                                    OutlinedTextField(
                                        value = cardNome,
                                        onValueChange = { cardNome = it.take(32) },
                                        label = { Text("Nome do cartão principal (opcional)") },
                                        placeholder = { Text("Ex.: Nubank, Inter, Itaú") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        OutlinedTextField(
                                            value = fechamentoText,
                                            onValueChange = {
                                                fechamentoText = it.filter { ch -> ch.isDigit() }.take(2)
                                                step1ErrorMsg = null
                                            },
                                            label = { Text("Fechamento (dia)") },
                                            isError = (fechamentoText.isNotEmpty() && !isValidDayOfMonth(fechamentoText)) ||
                                                (step1ErrorMsg != null && !isValidDayOfMonth(fechamentoText)),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = vencimentoText,
                                            onValueChange = {
                                                vencimentoText = it.filter { ch -> ch.isDigit() }.take(2)
                                                step1ErrorMsg = null
                                            },
                                            label = { Text("Vencimento (dia)") },
                                            isError = (vencimentoText.isNotEmpty() && !isValidDayOfMonth(vencimentoText)) ||
                                                (step1ErrorMsg != null && !isValidDayOfMonth(vencimentoText)),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Fechamento: compras a partir desse dia vão para a fatura seguinte. Vencimento: dia limite para pagar a fatura. Outros cartões podem ser adicionados depois em Configurações.",
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        color = colors.tx2
                                    )
                                }
                            }
                        }

                        if (step1ErrorMsg != null) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = colors.despesa.copy(alpha = 0.12f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = step1ErrorMsg!!,
                                        color = colors.despesa,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }

                    2 -> {
                        item {
                            CleanCard {
                                Text("Contas fixas mensais", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.tx)
                                Text(
                                    text = "Despesas que se repetem todo mês. Elas aparecem automaticamente para você marcar como pagas e já são reservadas no seu orçamento.",
                                    fontSize = 13.sp,
                                    color = colors.tx2
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Sugestões rápidas",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.tx2
                                )
                                Spacer(Modifier.height(4.dp))
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    onboardingBillPresets.forEach { preset ->
                                        SuggestionChip(
                                            onClick = {
                                                billNome = preset.nome
                                                billCategoria = preset.categoria
                                                billErrorMsg = null
                                            },
                                            label = { Text(preset.nome, fontSize = 12.sp) },
                                            shape = CircleShape
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = billNome,
                                    onValueChange = { typed ->
                                        billNome = typed
                                        billErrorMsg = null
                                        CategoryCatalog.suggestCategory(typed)?.let { billCategoria = it }
                                    },
                                    label = { Text("Nome da conta") },
                                    placeholder = { Text("Ex.: Internet, Aluguel") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    CentsMaskedField(
                                        centsRaw = billValorCents,
                                        onCentsChange = {
                                            billValorCents = it.coerceAtLeast(0L)
                                            billErrorMsg = null
                                        },
                                        label = "Valor mensal",
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (billIsCredit) {
                                        OutlinedTextField(
                                            value = "Dia $effectiveCardDueDay",
                                            onValueChange = {},
                                            enabled = false,
                                            readOnly = true,
                                            label = { Text("Na fatura") },
                                            isError = false,
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.weight(0.62f)
                                        )
                                    } else {
                                        OutlinedTextField(
                                            value = billDiaText,
                                            onValueChange = {
                                                billDiaText = it.filter { ch -> ch.isDigit() }.take(2)
                                                billErrorMsg = null
                                            },
                                            label = { Text("Dia venc.") },
                                            isError = (billDiaText.isNotEmpty() && !isValidDayOfMonth(billDiaText)) ||
                                                (billErrorMsg != null && !isValidDayOfMonth(billDiaText)),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.weight(0.62f)
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                ExposedDropdownMenuBox(
                                    expanded = catMenuExpanded,
                                    onExpandedChange = { catMenuExpanded = !catMenuExpanded }
                                ) {
                                    @Suppress("DEPRECATION")
                                    OutlinedTextField(
                                        value = billCategoria,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("Categoria") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = catMenuExpanded) },
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .menuAnchor()
                                            .fillMaxWidth()
                                    )
                                    ExposedDropdownMenu(
                                        expanded = catMenuExpanded,
                                        onDismissRequest = { catMenuExpanded = false }
                                    ) {
                                        CategoryCatalog.expenseCategories.forEach { cat ->
                                            DropdownMenuItem(
                                                text = { Text(cat) },
                                                onClick = {
                                                    billCategoria = cat
                                                    catMenuExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Forma de pagamento",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.tx2
                                )
                                Text(
                                    text = "Pix, Débito e Dinheiro vencem no dia informado; Crédito entra na fatura do cartão.",
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = colors.tx2
                                )
                                Spacer(Modifier.height(4.dp))
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    CategoryCatalog.paymentMethods.forEach { pm ->
                                        FilterChip(
                                            selected = billForma == pm,
                                            onClick = {
                                                billForma = pm
                                                billErrorMsg = null
                                            },
                                            label = { Text(pm, fontSize = 12.sp) },
                                            shape = CircleShape
                                        )
                                    }
                                }
                                if (billIsCredit) {
                                    Spacer(Modifier.height(6.dp))
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = colors.card2,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Info,
                                                contentDescription = null,
                                                tint = colors.tx2,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = if (usaCartaoCredito) {
                                                    "Contas no Crédito acompanham automaticamente o vencimento da fatura (dia $effectiveCardDueDay)."
                                                } else {
                                                    "Contas no Crédito acompanham o vencimento da fatura (dia $effectiveCardDueDay). Você pode ajustar o cartão depois em Configurações."
                                                },
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                color = colors.tx2
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                if (billErrorMsg != null) {
                                    Text(
                                        text = billErrorMsg!!,
                                        color = colors.despesa,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (editingBillId != null) {
                                        TextButton(
                                            onClick = {
                                                editingBillId = null
                                                billNome = ""
                                                billValorCents = 0L
                                                billErrorMsg = null
                                            },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Text("Cancelar")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val validationErr = validateOnboardingFixedBill(
                                                nome = billNome,
                                                valorCents = billValorCents,
                                                diaRaw = billDiaText,
                                                formaPagamento = billForma
                                            )
                                            if (validationErr != null) {
                                                billErrorMsg = validationErr
                                            } else {
                                                billErrorMsg = null
                                                val nextBill = DraftFixedBill(
                                                    id = editingBillId ?: UUID.randomUUID().toString(),
                                                    nome = billNome.trim(),
                                                    categoria = billCategoria,
                                                    valor = MoneyUtil.fromCents(billValorCents),
                                                    diaVencimento = if (billIsCredit) {
                                                        effectiveCardDueDay
                                                    } else {
                                                        (billDiaText.toIntOrNull() ?: 10).coerceIn(1, 31)
                                                    },
                                                    formaPagamento = billForma
                                                )
                                                draftBills = if (editingBillId != null) {
                                                    draftBills.map { if (it.id == editingBillId) nextBill else it }
                                                } else {
                                                    draftBills + nextBill
                                                }
                                                editingBillId = null
                                                billNome = ""
                                                billValorCents = 0L
                                            }
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (editingBillId != null) Icons.Filled.Check else Icons.Filled.Add,
                                            contentDescription = null
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(if (editingBillId != null) "Salvar conta fixa" else "Adicionar conta fixa")
                                    }
                                }
                            }
                        }

                        items(draftBills, key = { it.id }) { b ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.card,
                                border = BorderStroke(1.dp, if (editingBillId == b.id) colors.primary else colors.line)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        val isCreditDraft = isCreditPaymentMethod(b.formaPagamento)
                                        val displayDueDay = if (isCreditDraft) effectiveCardDueDay else b.diaVencimento
                                        Text(b.nome, fontWeight = FontWeight.SemiBold, color = colors.tx)
                                        Text(
                                            text = if (isCreditDraft) {
                                                "${b.categoria} · Fatura (dia $displayDueDay) · ${b.formaPagamento}"
                                            } else {
                                                "${b.categoria} · Dia $displayDueDay · ${b.formaPagamento}"
                                            },
                                            fontSize = 12.sp,
                                            color = colors.tx2
                                        )
                                    }
                                    Text(
                                        MoneyUtil.formatBrl(b.valor),
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.tx,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    IconButton(
                                        onClick = {
                                            editingBillId = b.id
                                            billNome = b.nome
                                            billValorCents = MoneyUtil.toCents(b.valor)
                                            billDiaText = b.diaVencimento.toString()
                                            billCategoria = b.categoria
                                            billForma = b.formaPagamento
                                            billErrorMsg = null
                                        }
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Editar conta", tint = colors.tx2)
                                    }
                                    IconButton(
                                        onClick = {
                                            if (editingBillId == b.id) {
                                                editingBillId = null
                                                billNome = ""
                                                billValorCents = 0L
                                            }
                                            draftBills = draftBills.filterNot { it.id == b.id }
                                        }
                                    ) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remover conta", tint = colors.despesa)
                                    }
                                }
                            }
                        }
                    }

                    3 -> {
                        item {
                            CleanCard {
                                Text("Metas, reservas ou acordos", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = colors.tx)
                                Text(
                                    text = "Opcional: cadastre objetivos ou dívidas que você quer acompanhar desde o início.",
                                    fontSize = 13.sp,
                                    color = colors.tx2
                                )
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Sugestões rápidas",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = colors.tx2
                                )
                                Spacer(Modifier.height(4.dp))
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    onboardingGoalPresets.forEach { preset ->
                                        SuggestionChip(
                                            onClick = {
                                                goalNome = preset.nome
                                                goalIsDivida = preset.isDivida
                                                goalErrorMsg = null
                                            },
                                            label = { Text(preset.nome, fontSize = 12.sp) },
                                            shape = CircleShape
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(colors.card2)
                                        .toggleable(
                                            value = goalIsDivida,
                                            role = Role.Switch,
                                            onValueChange = {
                                                goalIsDivida = it
                                                goalErrorMsg = null
                                            }
                                        )
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Marcar como acordo / dívida",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = colors.tx
                                        )
                                        Text(
                                            text = if (goalIsDivida) {
                                                "Acompanha quanto falta quitar de uma dívida (registra pagamentos, sem saques)"
                                            } else {
                                                "Meta ou reserva para guardar dinheiro"
                                            },
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            color = colors.tx2
                                        )
                                    }
                                    Switch(
                                        checked = goalIsDivida,
                                        onCheckedChange = null
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = goalNome,
                                    onValueChange = {
                                        goalNome = it
                                        goalErrorMsg = null
                                    },
                                    label = {
                                        Text(if (goalIsDivida) "Nome do acordo" else "Nome da meta")
                                    },
                                    placeholder = {
                                        Text(
                                            if (goalIsDivida) "Ex.: Renegociação do cartão"
                                            else "Ex.: Reserva de emergência"
                                        )
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CentsMaskedField(
                                        centsRaw = goalTargetCents,
                                        onCentsChange = {
                                            goalTargetCents = it.coerceAtLeast(0L)
                                            goalErrorMsg = null
                                        },
                                        label = if (goalIsDivida) "Total da dívida" else "Valor alvo",
                                        modifier = Modifier.weight(1f)
                                    )
                                    CentsMaskedField(
                                        centsRaw = goalSavedCents,
                                        onCentsChange = {
                                            goalSavedCents = it.coerceAtLeast(0L)
                                            goalErrorMsg = null
                                        },
                                        label = if (goalIsDivida) "Já pago" else "Já guardado",
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = if (goalIsDivida) {
                                        "“Já pago” é opcional (deixe R$ 0,00 se ainda não pagou nada) e não desconta do saldo do mês atual."
                                    } else {
                                        "“Já guardado” é opcional (deixe R$ 0,00 se estiver começando agora) e não desconta do saldo do mês atual."
                                    },
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = colors.tx2
                                )
                                Spacer(Modifier.height(8.dp))
                                if (goalErrorMsg != null) {
                                    Text(
                                        text = goalErrorMsg!!,
                                        color = colors.despesa,
                                        fontSize = 12.sp
                                    )
                                    Spacer(Modifier.height(6.dp))
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (editingGoalId != null) {
                                        TextButton(
                                            onClick = {
                                                editingGoalId = null
                                                goalNome = ""
                                                goalTargetCents = 0L
                                                goalSavedCents = 0L
                                                goalIsDivida = false
                                                goalErrorMsg = null
                                            },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Text("Cancelar")
                                        }
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val validationErr = validateOnboardingGoalAmounts(
                                                nome = goalNome,
                                                targetCents = goalTargetCents,
                                                savedCents = goalSavedCents,
                                                isDivida = goalIsDivida
                                            )
                                            if (validationErr != null) {
                                                goalErrorMsg = validationErr
                                            } else {
                                                goalErrorMsg = null
                                                val nextGoal = DraftGoal(
                                                    id = editingGoalId ?: UUID.randomUUID().toString(),
                                                    nome = goalNome.trim(),
                                                    metaValor = MoneyUtil.fromCents(goalTargetCents),
                                                    savedInicial = MoneyUtil.fromCents(goalSavedCents),
                                                    isDivida = goalIsDivida
                                                )
                                                draftGoals = if (editingGoalId != null) {
                                                    draftGoals.map { if (it.id == editingGoalId) nextGoal else it }
                                                } else {
                                                    draftGoals + nextGoal
                                                }
                                                editingGoalId = null
                                                goalNome = ""
                                                goalTargetCents = 0L
                                                goalSavedCents = 0L
                                                goalIsDivida = false
                                            }
                                        },
                                        shape = CircleShape,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (editingGoalId != null) Icons.Filled.Check else Icons.Filled.Add,
                                            contentDescription = null
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            when {
                                                editingGoalId != null && goalIsDivida -> "Salvar acordo"
                                                editingGoalId != null -> "Salvar meta"
                                                goalIsDivida -> "Adicionar acordo"
                                                else -> "Adicionar meta"
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        items(draftGoals, key = { it.id }) { g ->
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.card,
                                border = BorderStroke(1.dp, if (editingGoalId == g.id) colors.primary else colors.line)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(g.nome, fontWeight = FontWeight.SemiBold, color = colors.tx)
                                            if (g.isDivida) {
                                                EditorialPillBadge(
                                                    text = "Acordo",
                                                    containerColor = colors.alertaBg,
                                                    contentColor = colors.alerta
                                                )
                                            }
                                        }
                                        Text(
                                            text = if (g.isDivida) {
                                                "Quitado: ${MoneyUtil.formatBrl(g.savedInicial)} · Total: ${MoneyUtil.formatBrl(g.metaValor)}"
                                            } else {
                                                "Guardado: ${MoneyUtil.formatBrl(g.savedInicial)} · Alvo: ${MoneyUtil.formatBrl(g.metaValor)}"
                                            },
                                            fontSize = 12.sp,
                                            color = colors.tx2
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            editingGoalId = g.id
                                            goalNome = g.nome
                                            goalTargetCents = MoneyUtil.toCents(g.metaValor)
                                            goalSavedCents = MoneyUtil.toCents(g.savedInicial)
                                            goalIsDivida = g.isDivida
                                            goalErrorMsg = null
                                        }
                                    ) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Editar", tint = colors.tx2)
                                    }
                                    IconButton(
                                        onClick = {
                                            if (editingGoalId == g.id) {
                                                editingGoalId = null
                                                goalNome = ""
                                                goalTargetCents = 0L
                                                goalSavedCents = 0L
                                            }
                                            draftGoals = draftGoals.filterNot { it.id == g.id }
                                        }
                                    ) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remover", tint = colors.despesa)
                                    }
                                }
                            }
                        }

                        item {
                            if (hasSalario) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.card2,
                                    border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.25f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Tune,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(
                                                text = "Próximo passo: seu orçamento do mês",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = colors.tx
                                            )
                                            Text(
                                                text = "Ao continuar, abriremos o Editor de Orçamento com uma sugestão pronta baseada na sua renda e contas fixas. Você poderá ajustar os limites ou pular se preferir.",
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                color = colors.tx2
                                            )
                                        }
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.card2,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Info,
                                            contentDescription = null,
                                            tint = colors.tx2,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Você entrará direto na tela Início e poderá lançar suas entradas e configurar o orçamento quando quiser.",
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = colors.tx2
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
}
