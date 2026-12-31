package com.financasquinzenal.app.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.financasquinzenal.app.data.store.FinanceStore
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.activeFixedIncomesOf
import com.financasquinzenal.app.domain.rules.advancedFixedBillIdsForMonth
import com.financasquinzenal.app.domain.rules.calcularOrcamentoMensal
import com.financasquinzenal.app.domain.rules.calcularPlanoOrcamentoQuinzenal
import com.financasquinzenal.app.domain.rules.calcularProgressoOrcamentoMensal
import com.financasquinzenal.app.domain.rules.calcularResumoMensal
import com.financasquinzenal.app.domain.rules.calculateInvoiceSummary
import com.financasquinzenal.app.domain.rules.calculateRealizedExpensesCents
import com.financasquinzenal.app.domain.rules.effectiveCreditCardsOf
import com.financasquinzenal.app.domain.rules.effectiveFixedBillCashDay
import com.financasquinzenal.app.domain.rules.isCreditPaymentMethod
import com.financasquinzenal.app.domain.rules.isFixedBillActiveInMonth
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import com.financasquinzenal.app.domain.rules.signedCategoryExpenseCents
import com.financasquinzenal.app.domain.rules.signedCreditInvoiceDeltaCents
import com.financasquinzenal.app.domain.util.MoneyUtil
import com.financasquinzenal.app.ui.format.formatShortDayMonth
import com.financasquinzenal.app.ui.screens.common.calculateMonthlySnapshot
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * ViewModel principal da aplicação (MLH-24), encapsulando o acesso ao [FinanceStore]
 * e a derivação de estados de apresentação para a tela inicial.
 */
class MainAppViewModel(application: Application) : AndroidViewModel(application) {
    val store: FinanceStore = FinanceStore.getInstance(application)
    val state: StateFlow<FinanceUiState> = store.state
    val hasAutoSnapshot: StateFlow<Boolean> = store.hasAutoSnapshotState
    val persistenceErrors: SharedFlow<String> = store.persistenceErrors
}

internal fun safeParseDate(iso: String): LocalDate =
    runCatching { LocalDate.parse(iso.trim().take(10)) }.getOrElse { LocalDate.now() }

internal fun buildLiveHomeState(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hoje: LocalDate = LocalDate.now()
): HomeUiState {
    val ymStr = mesAtual.toString()
    val ptBr = Locale.forLanguageTag("pt-BR")
    val mesAbrev = mesAtual.month.getDisplayName(TextStyle.SHORT, ptBr).replace(".", "").lowercase(ptBr)

    val receitas = txsDoMes.filter { it.tipo == TransactionType.INCOME }
    val despesasVar = txsDoMes.filter { it.tipo == TransactionType.EXPENSE }

    val hojeYm = YearMonth.from(hoje)
    val hasActivity = txsDoMes.isNotEmpty() ||
        state.paidFixedKeys.any { it.startsWith("$ymStr|") } ||
        state.receivedFixedIncomeKeys.any { it.startsWith("$ymStr|") }
    val advancedIds = advancedFixedBillIdsForMonth(mesAtual, state.transactions)
    val activeFixedBills = state.fixedBills.filter { bill ->
        bill.id !in advancedIds &&
            isFixedBillActiveInMonth(bill, mesAtual, state.paidFixedKeys, hojeYm, hasActivity)
    }
    val activeFixedIncomes = activeFixedIncomesOf(mesAtual, state, txsDoMes, hojeYm)

    val summary = calcularResumoMensal(
        mesAtual = mesAtual,
        state = state,
        txsPreFiltradas = txsDoMes,
        hojeYm = hojeYm,
        hoje = hoje
    )
    val recTotal = summary.recTotal
    val fixTotal = summary.fixTotal
    val despTotal = summary.cashOutflowTotal

    val hasMultipleCards = effectiveCreditCardsOf(state).size > 1
    val fixedBillsPaidCount = activeFixedBills.count { state.paidFixedKeys.contains("$ymStr|${it.id}") }
    val fixedBillsPendingTotal = activeFixedBills
        .filterNot { state.paidFixedKeys.contains("$ymStr|${it.id}") }
        .fold(MoneyUtil.ZERO) { acc, bill -> acc + bill.valor }
    val nonCreditFixedPendingCents = activeFixedBills
        .filterNot { isCreditPaymentMethod(it.formaPagamento) || state.paidFixedKeys.contains("$ymStr|${it.id}") }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val nonCreditVarPendingCents = despesasVar
        .filter { !it.isCredit() && it.status == PaymentStatus.PENDING }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val creditPendingInvoiceCents = calculateInvoiceSummary(
        invoiceYm = mesAtual,
        state = state,
        selectedCardId = null,
        today = hoje
    ).pendingTotalCents
    val pendingIncomeTotal = receitas
        .filter { it.status == PaymentStatus.PENDING }
        .fold(MoneyUtil.ZERO) { acc, r -> acc + r.valor } +
        activeFixedIncomes
            .filterNot { state.receivedFixedIncomeKeys.contains("$ymStr|${it.id}") }
            .fold(MoneyUtil.ZERO) { acc, inc -> acc + inc.valor }
    val pendingExpensesTotal = MoneyUtil.fromCents(
        (nonCreditFixedPendingCents + nonCreditVarPendingCents + creditPendingInvoiceCents).coerceAtLeast(0L)
    )

    val upcomingBills = activeFixedBills
        .sortedWith(
            compareBy<FixedBill> { bill -> state.paidFixedKeys.contains("$ymStr|${bill.id}") }
                .thenBy { bill -> effectiveFixedBillCashDay(bill, state) }
        )
        .map { bill ->
            val isCredit = isCreditPaymentMethod(bill.formaPagamento)
            val effectiveDueDay = effectiveFixedBillCashDay(bill, state)
            UpcomingBillUi(
                id = bill.id,
                name = bill.nome,
                dueDay = effectiveDueDay,
                paymentMethod = bill.formaPagamento,
                amount = bill.valor,
                daysUntilDue = calcularDiasAteVencimento(hoje, mesAtual, effectiveDueDay),
                categoryKey = CategoryCatalog.categoryKeyOf(bill.categoria, comoContaFixa = true),
                isPaid = state.paidFixedKeys.contains("$ymStr|${bill.id}"),
                isOnCreditInvoice = isCredit,
                cardName = if (isCredit && hasMultipleCards) resolveCreditCardFor(bill.cardId, state).nome else null
            )
        }

    val quinzenaPlan = calcularPlanoOrcamentoQuinzenal(
        mesAtual = mesAtual,
        state = state,
        txsPreFiltradas = txsDoMes,
        hoje = hoje
    )
    val q1Plan = quinzenaPlan.q1
    val q2Plan = quinzenaPlan.q2
    val diaFimQ1Fmt = "%02d".format(q1Plan.endDay)
    val diaInicioQ2Fmt = "%02d".format(q2Plan.startDay)
    val hasVarBudget = quinzenaPlan.monthlyVariableLimit > MoneyUtil.ZERO

    val quinzenas = listOf(
        QuinzenaUi(
            title = q1Plan.title,
            statusTag = q1Plan.statusTag,
            isCurrent = q1Plan.isCurrent,
            subtitle = "01 a $diaFimQ1Fmt $mesAbrev",
            balance = q1Plan.realizedCashBalance,
            spent = q1Plan.fixedPaid + q1Plan.variablePaid,
            totalIncome = q1Plan.incomePlanned,
            fixedPlanned = q1Plan.fixedPlanned,
            variableLimit = q1Plan.variableLimitEffective,
            variableSpent = q1Plan.variableSpent,
            variableRemaining = q1Plan.variableRemaining,
            dailyRecommended = q1Plan.dailyRecommended,
            endDay = q1Plan.endDay,
            isClosed = q1Plan.isClosed,
            hasBudgetPlan = true,
            hasVariableBudget = hasVarBudget,
            nonCreditFixedPlanned = q1Plan.nonCreditFixedPlanned,
            cashOutflowPlanned = q1Plan.cashOutflowPlanned,
            projectedCashBalance = q1Plan.cashBalanceProjected,
            incomeRealized = q1Plan.incomeRealized
        ),
        QuinzenaUi(
            title = q2Plan.title,
            statusTag = q2Plan.statusTag,
            isCurrent = q2Plan.isCurrent,
            subtitle = "$diaInicioQ2Fmt a ${q2Plan.endDay} $mesAbrev",
            balance = q2Plan.realizedCashBalance,
            spent = q2Plan.fixedPaid + q2Plan.variablePaid,
            totalIncome = q2Plan.incomePlanned,
            fixedPlanned = q2Plan.fixedPlanned,
            variableLimit = q2Plan.variableLimitEffective,
            variableSpent = q2Plan.variableSpent,
            variableRemaining = q2Plan.variableRemaining,
            dailyRecommended = q2Plan.dailyRecommended,
            endDay = q2Plan.endDay,
            isClosed = q2Plan.isClosed,
            hasBudgetPlan = true,
            hasVariableBudget = hasVarBudget,
            nonCreditFixedPlanned = q2Plan.nonCreditFixedPlanned,
            cashOutflowPlanned = q2Plan.cashOutflowPlanned,
            projectedCashBalance = q2Plan.cashBalanceProjected,
            incomeRealized = q2Plan.incomeRealized
        )
    )

    val ledgerByGoalId = state.goalLedger.groupBy { it.goalId }
    val goalsUi = state.goals.map { g ->
        val saved = ledgerByGoalId[g.id].orEmpty()
            .fold(MoneyUtil.ZERO) { acc, m -> acc + m.valor }
            .max(MoneyUtil.ZERO)
        val role = if (g.isDivida) GoalBarRole.PRIMARY else GoalBarRole.INFO
        GoalUi(
            id = g.id,
            name = g.nome,
            savedAmount = saved,
            targetAmount = g.metaValor,
            barRole = role,
            isDebt = g.isDivida
        )
    }

    val recentEntries = txsDoMes
        .sortedByDescending { tx -> tx.dataIso }
        .take(5)
        .map { tx ->
            val isInc = tx.tipo == TransactionType.INCOME
            val dataLabel = when (safeParseDate(tx.dataIso)) {
                hoje -> "Hoje"
                hoje.minusDays(1) -> "Ontem"
                else -> formatShortDayMonth(tx.dataIso)
            }
            val entryCategoryKey = if (isInc) {
                CategoryKey.RECEITA
            } else {
                CategoryCatalog.categoryKeyOf(tx.categoria, comoContaFixa = false)
            }
            val statusBadge = if (tx.status == PaymentStatus.PENDING) {
                when {
                    isInc -> "A receber"
                    tx.isCredit() -> "Na fatura"
                    else -> "Pendente"
                }
            } else {
                null
            }
            RecentEntryUi(
                id = tx.id,
                title = tx.nome,
                meta = "${if (isInc) tx.categoria.ifBlank { "Receita" } else tx.categoria} · ${tx.formaPagamento} · $dataLabel",
                amount = tx.valor,
                isIncome = isInc,
                categoryKey = entryCategoryKey,
                statusBadge = statusBadge
            )
        }

    return HomeUiState(
        yearMonth = mesAtual,
        referenceDate = hoje,
        hideValues = state.settings.ocultarSaldos,
        isMensalUnico = state.settings.mensalUnico,
        totalIncome = recTotal,
        totalExpenses = despTotal,
        fixedBillsCount = activeFixedBills.size,
        fixedBillsPaidCount = fixedBillsPaidCount,
        fixedBillsTotal = fixTotal,
        fixedBillsPendingTotal = fixedBillsPendingTotal,
        pendingIncomeTotal = pendingIncomeTotal,
        pendingExpensesTotal = pendingExpensesTotal,
        upcomingBills = upcomingBills,
        quinzenas = quinzenas,
        goals = goalsUi,
        recentEntries = recentEntries,
        budgetAllocation = state.settings.budgetAllocation
    )
}

internal fun calculateRealizedBalance(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hoje: LocalDate = LocalDate.now()
): BigDecimal {
    val ymStr = mesAtual.toString()
    val hojeYm = YearMonth.from(hoje)
    val hasActivity = txsDoMes.isNotEmpty() ||
        state.paidFixedKeys.any { it.startsWith("$ymStr|") } ||
        state.receivedFixedIncomeKeys.any { it.startsWith("$ymStr|") }
    val advancedIds = advancedFixedBillIdsForMonth(mesAtual, state.transactions)
    val activeFixedBills = state.fixedBills.filter { bill ->
        bill.id !in advancedIds &&
            isFixedBillActiveInMonth(bill, mesAtual, state.paidFixedKeys, hojeYm, hasActivity)
    }
    val activeFixedIncomes = activeFixedIncomesOf(mesAtual, state, txsDoMes, hojeYm)
    val receitasRecebidas = txsDoMes
        .filter { r -> r.tipo == TransactionType.INCOME && r.status == PaymentStatus.PAID_OR_RECEIVED }
        .fold(MoneyUtil.ZERO) { acc, r -> acc + r.valor } +
        activeFixedIncomes
            .filter { inc -> state.receivedFixedIncomeKeys.contains("$ymStr|${inc.id}") }
            .fold(MoneyUtil.ZERO) { acc, inc -> acc + inc.valor }
    val saidasPagasCents = calculateRealizedExpensesCents(
        mesAtual = mesAtual,
        state = state,
        txsDoMes = txsDoMes,
        activeFixedBills = activeFixedBills
    )
    return receitasRecebidas - MoneyUtil.fromCents(saidasPagasCents)
}

internal fun buildLiveBudgetUi(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hoje: LocalDate = LocalDate.now()
): MonthlyBudgetUi {
    val snapshot = calculateMonthlySnapshot(mesAtual, state, txsDoMes, hojeYm = YearMonth.from(hoje))
    val fixTotal = snapshot.fixTotal
    val varTotal = snapshot.varTotal
    val dist = snapshot.dist
    val tetoAtivo = snapshot.tetoDiarioAtivo
    val livre = (tetoAtivo - varTotal).max(MoneyUtil.ZERO)

    val hojeYm = YearMonth.from(hoje)
    val mediaDiaria = when {
        mesAtual.isBefore(hojeYm) -> MoneyUtil.ZERO
        mesAtual == hojeYm -> {
            val diasRestantes = (mesAtual.lengthOfMonth() - hoje.dayOfMonth + 1).coerceAtLeast(1)
            livre.divide(BigDecimal(diasRestantes), 2, RoundingMode.HALF_UP)
        }
        else -> {
            livre.divide(BigDecimal(mesAtual.lengthOfMonth().coerceAtLeast(1)), 2, RoundingMode.HALF_UP)
        }
    }

    val budgetMonth = calcularOrcamentoMensal(mesAtual, state, txsDoMes, hoje)
    val (_, progressList) = calcularProgressoOrcamentoMensal(budgetMonth)
    val quinzenaPlan = calcularPlanoOrcamentoQuinzenal(
        mesAtual = mesAtual,
        state = state,
        txsPreFiltradas = txsDoMes,
        hoje = hoje
    )

    return MonthlyBudgetUi(
        baseIncome = snapshot.baseRenda,
        fixedAmount = fixTotal,
        dailyLimit = tetoAtivo,
        dailySpent = varTotal,
        goalAllocation = dist.aportePrincipal,
        colchaoAmount = dist.colchaoPosFerias,
        dailyAllowanceRemaining = mediaDiaria,
        categoryProgressList = progressList,
        budgetMonth = budgetMonth,
        budgetNotice = state.settings.budgetAllocation.notice?.takeIf { !it.acknowledged },
        quinzenaPlan = quinzenaPlan
    )
}
