package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

data class QuinzenaPeriodBudget(
    val index: Int,
    val title: String,
    val startDay: Int,
    val endDay: Int,
    val totalDays: Int,
    val remainingDays: Int,
    val isCurrent: Boolean,
    val isClosed: Boolean,
    val statusTag: String,
    val incomePlanned: BigDecimal,
    val incomeRealized: BigDecimal,
    val fixedPlanned: BigDecimal,
    val fixedPaid: BigDecimal,
    val cashAfterFixed: BigDecimal,
    val variableLimitBase: BigDecimal,
    val variableLimitEffective: BigDecimal,
    val carryOverFromQ1: BigDecimal,
    val variableSpent: BigDecimal,
    val variablePaid: BigDecimal,
    val variableRemaining: BigDecimal,
    val dailyRecommended: BigDecimal,
    val goalAndColchaoSuggested: BigDecimal,
    val realizedCashBalance: BigDecimal,
    val nonCreditFixedPlanned: BigDecimal = fixedPlanned,
    val cashOutflowPlanned: BigDecimal = fixedPlanned + variableSpent,
    val cashBalanceProjected: BigDecimal = incomePlanned - cashOutflowPlanned
)

data class QuinzenaMonthlyBudgetPlan(
    val mesAtual: YearMonth,
    val isQuinzenalActive: Boolean,
    val splitDayQ2: Int,
    val q1: QuinzenaPeriodBudget,
    val q2: QuinzenaPeriodBudget,
    val activeQuinzena: QuinzenaPeriodBudget,
    val monthlyVariableLimit: BigDecimal,
    val monthlyGoalAndColchao: BigDecimal,
    val cashShortfallQ1: BigDecimal,
    val reserveFromQ1ForQ2Fixed: BigDecimal
)

private val PT_BR_LOCALE: Locale = Locale.forLanguageTag("pt-BR")

private fun safeParseLocalDate(iso: String, fallback: LocalDate): LocalDate =
    runCatching { LocalDate.parse(iso.trim().take(10)) }.getOrElse { fallback }

/**
 * Identifica se uma receita pertence à 1ª quinzena (`01..diaFimQ1`) ou à 2ª (`diaInicioQ2..fim`).
 */
fun isIncomeInFirstQuinzena(
    tx: TransactionItem,
    ymStr: String,
    diaFimQ1: Int,
    fallbackDate: LocalDate
): Boolean {
    val nomeNorm = tx.nome.lowercase(PT_BR_LOCALE)
    return when {
        tx.id == "sal-$ymStr-01" || nomeNorm.contains("1ª quinzena") || nomeNorm.contains("1a quinzena") -> true
        tx.id == "sal-$ymStr-15" || nomeNorm.contains("2ª quinzena") || nomeNorm.contains("2a quinzena") -> false
        else -> safeParseLocalDate(tx.dataIso, fallbackDate).dayOfMonth <= diaFimQ1
    }
}

/**
 * Dia efetivo em que uma despesa variável impacta o caixa da quinzena:
 * - À vista (Pix/Débito/Dinheiro/Boleto): dia da transação (`dataIso`).
 * - Cartão de Crédito: dia de vencimento da fatura (`faturaDia` ou `diaVencimentoCartao`).
 */
fun effectiveExpenseCashDay(
    tx: TransactionItem,
    settings: AppSettings,
    fallbackDate: LocalDate
): Int {
    val diaVencPadrao = settings.diaVencimentoCartao.coerceIn(1, 31)
    return if (tx.isCredit()) {
        if (tx.faturaDia > 0) tx.faturaDia.coerceIn(1, 31) else diaVencPadrao
    } else {
        safeParseLocalDate(tx.dataIso, fallbackDate).dayOfMonth
    }
}

private fun effectiveExpenseCashDayForState(
    tx: TransactionItem,
    state: FinanceUiState,
    fallbackDate: LocalDate
): Int = if (tx.isCredit()) {
    if (tx.faturaDia > 0) tx.faturaDia.coerceIn(1, 31)
    else resolveCreditCardFor(tx.cardId, state).diaVencimento.coerceIn(1, 31)
} else {
    safeParseLocalDate(tx.dataIso, fallbackDate).dayOfMonth
}

/**
 * Dia efetivo em que uma conta fixa impacta o caixa da quinzena:
 * - Cartão de Crédito: dia de vencimento da fatura (`diaVencimentoCartao`).
 * - Demais formas (Pix/Débito/Boleto/Dinheiro): `diaVencimento` da própria conta.
 */
fun effectiveFixedBillCashDay(
    bill: FixedBill,
    settings: AppSettings
): Int {
    return if (isCreditPaymentMethod(bill.formaPagamento)) {
        settings.diaVencimentoCartao.coerceIn(1, 31)
    } else {
        bill.diaVencimento.coerceIn(1, 31)
    }
}

fun effectiveFixedBillCashDay(
    bill: FixedBill,
    state: FinanceUiState
): Int = effectiveFixedBillDueDay(bill, state)

/**
 * Calcula o orçamento vivo das duas quinzenas (`01..diaFimQ1` e `diaInicioQ2..fimDoMes`)
 * ancorado no dinheiro real que entra e nas contas fixas que vencem em cada metade do mês,
 * sem exigir que o usuário configure duas tabelas de categorias.
 */
fun calcularPlanoOrcamentoQuinzenal(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsPreFiltradas: List<TransactionItem>? = null,
    hoje: LocalDate = LocalDate.now(),
    overrideSal01Cents: Long? = null,
    overrideSal15Cents: Long? = null,
    overrideVariableLimitCents: Long? = null,
    overrideGoalAndColchaoCents: Long? = null
): QuinzenaMonthlyBudgetPlan {
    val settings = state.settings
    val hojeYm = YearMonth.from(hoje)
    val ymStr = mesAtual.toString()
    val lengthOfMonth = mesAtual.lengthOfMonth()
    val fallbackDate = mesAtual.atDay(1)

    val diaInicioQ2 = settings.diaPagamentoQ2.coerceIn(2, lengthOfMonth)
    val diaFimQ1 = (diaInicioQ2 - 1).coerceAtLeast(1)
    val daysQ1 = diaFimQ1
    val daysQ2 = (lengthOfMonth - diaInicioQ2 + 1).coerceAtLeast(1)

    val txsDoMes = txsPreFiltradas ?: state.transactions.filter { it.effectiveYearMonth() == mesAtual }
    val summary = calcularResumoMensal(
        mesAtual = mesAtual,
        state = state,
        txsPreFiltradas = txsDoMes,
        hojeYm = hojeYm
    )

    val receitas = summary.receitas
    val despesasVar = summary.despesasVar
    val activeFixed = summary.activeFixedBills
    val activeFixedIncomes = summary.activeFixedIncomes

    val receitasQ1 = receitas.filter { isIncomeInFirstQuinzena(it, ymStr, diaFimQ1, fallbackDate) }
    val receitasQ2 = receitas.filterNot { isIncomeInFirstQuinzena(it, ymStr, diaFimQ1, fallbackDate) }
    val fixedIncomesQ1 = activeFixedIncomes.filter { isFixedIncomeInFirstQuinzena(it, diaFimQ1) }
    val fixedIncomesQ2 = activeFixedIncomes.filterNot { isFixedIncomeInFirstQuinzena(it, diaFimQ1) }

    val salPadraoQ1Cents = (overrideSal01Cents ?: MoneyUtil.toCents(settings.salarioDia01)).coerceAtLeast(0L)
    val salPadraoQ2Cents = if (settings.mensalUnico) {
        0L
    } else {
        (overrideSal15Cents ?: MoneyUtil.toCents(settings.salarioDia15)).coerceAtLeast(0L)
    }

    val isPastMonth = mesAtual.isBefore(hojeYm)
    val incomePlannedQ1Cents = if (isPastMonth) {
        receitasQ1.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) } +
            fixedIncomesQ1.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    } else {
        val salariosLancadosQ1 = receitasQ1
            .filter { CategoryCatalog.isSalaryIncome(it) }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        val fixedSalaryQ1 = fixedIncomesQ1
            .filter { isFixedIncomeSalaryCategory(it) }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        val extrasQ1 = receitasQ1
            .filterNot { CategoryCatalog.isSalaryIncome(it) }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        val fixedNonSalaryQ1 = fixedIncomesQ1
            .filterNot { isFixedIncomeSalaryCategory(it) }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        maxOf(salariosLancadosQ1 + fixedSalaryQ1, salPadraoQ1Cents) + extrasQ1 + fixedNonSalaryQ1
    }

    val incomePlannedQ2Cents = if (isPastMonth) {
        receitasQ2.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) } +
            fixedIncomesQ2.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    } else {
        val salariosLancadosQ2 = receitasQ2
            .filter { CategoryCatalog.isSalaryIncome(it) }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        val fixedSalaryQ2 = fixedIncomesQ2
            .filter { isFixedIncomeSalaryCategory(it) }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        val extrasQ2 = receitasQ2
            .filterNot { CategoryCatalog.isSalaryIncome(it) }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        val fixedNonSalaryQ2 = fixedIncomesQ2
            .filterNot { isFixedIncomeSalaryCategory(it) }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        maxOf(salariosLancadosQ2 + fixedSalaryQ2, salPadraoQ2Cents) + extrasQ2 + fixedNonSalaryQ2
    }

    val incomeRealizedQ1Cents = receitasQ1
        .filter { it.status == PaymentStatus.PAID_OR_RECEIVED }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) } +
        fixedIncomesQ1
            .filter { state.receivedFixedIncomeKeys.contains("$ymStr|${it.id}") }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val incomeRealizedQ2Cents = receitasQ2
        .filter { it.status == PaymentStatus.PAID_OR_RECEIVED }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) } +
        fixedIncomesQ2
            .filter { state.receivedFixedIncomeKeys.contains("$ymStr|${it.id}") }
            .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }

    val fixedBillsQ1: List<FixedBill> = activeFixed.filter { effectiveFixedBillCashDay(it, state) <= diaFimQ1 }
    val fixedBillsQ2: List<FixedBill> = activeFixed.filter { effectiveFixedBillCashDay(it, state) >= diaInicioQ2 }

    val fixedPlannedQ1Cents = fixedBillsQ1.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val fixedPlannedQ2Cents = fixedBillsQ2.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }

    val fixedPaidQ1Cents = fixedBillsQ1
        .filter { state.paidFixedKeys.contains("$ymStr|${it.id}") }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val fixedPaidQ2Cents = fixedBillsQ2
        .filter { state.paidFixedKeys.contains("$ymStr|${it.id}") }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }

    val cashAfterFixedQ1Cents = incomePlannedQ1Cents - fixedPlannedQ1Cents
    val cashAfterFixedQ2Cents = incomePlannedQ2Cents - fixedPlannedQ2Cents

    val shortfallQ1Cents = (-cashAfterFixedQ1Cents).coerceAtLeast(0L)
    val reserveFromQ1ForQ2FixedCents = (-cashAfterFixedQ2Cents).coerceAtLeast(0L)
        .coerceAtMost(cashAfterFixedQ1Cents.coerceAtLeast(0L))

    val maxSafeVarCashQ1Cents = (cashAfterFixedQ1Cents - (-cashAfterFixedQ2Cents).coerceAtLeast(0L)).coerceAtLeast(0L)
    val maxSafeVarCashQ2Cents = (cashAfterFixedQ2Cents - shortfallQ1Cents).coerceAtLeast(0L)

    val monthlyVarLimitCents = (overrideVariableLimitCents ?: MoneyUtil.toCents(summary.tetoDiarioAtivo))
        .coerceAtLeast(0L)
    val monthlyGoalAndColchaoCents = (
        overrideGoalAndColchaoCents
            ?: MoneyUtil.toCents(summary.dist.aportePrincipal + summary.dist.colchaoPosFerias)
        ).coerceAtLeast(0L)

    val idealByDaysQ1Cents = if (lengthOfMonth > 0) {
        ((monthlyVarLimitCents * daysQ1.toLong()) + (lengthOfMonth / 2L)) / lengthOfMonth.toLong()
    } else {
        monthlyVarLimitCents / 2L
    }
    val minNeededInQ1Cents = (monthlyVarLimitCents - maxSafeVarCashQ2Cents).coerceAtLeast(0L)

    val baseVarLimitQ1Cents = idealByDaysQ1Cents
        .coerceAtLeast(minNeededInQ1Cents)
        .coerceAtMost(minOf(monthlyVarLimitCents, maxSafeVarCashQ1Cents))
    val baseVarLimitQ2Cents = (monthlyVarLimitCents - baseVarLimitQ1Cents).coerceAtLeast(0L)

    val despesasVarQ1 = despesasVar.filter { effectiveExpenseCashDayForState(it, state, fallbackDate) <= diaFimQ1 }
    val despesasVarQ2 = despesasVar.filter { effectiveExpenseCashDayForState(it, state, fallbackDate) >= diaInicioQ2 }

    val varSpentQ1Cents = despesasVarQ1.sumOf { signedCategoryExpenseCents(it) }.coerceAtLeast(0L)
    val varSpentQ2Cents = despesasVarQ2.sumOf { signedCategoryExpenseCents(it) }.coerceAtLeast(0L)

    val varPaidQ1Cents = despesasVarQ1
        .filter { it.status == PaymentStatus.PAID_OR_RECEIVED }
        .sumOf { signedCategoryExpenseCents(it) }
        .coerceAtLeast(0L)
    val varPaidQ2Cents = despesasVarQ2
        .filter { it.status == PaymentStatus.PAID_OR_RECEIVED }
        .sumOf { signedCategoryExpenseCents(it) }
        .coerceAtLeast(0L)

    val realizedExpensesQ1Cents = calculateRealizedExpensesCents(
        mesAtual = mesAtual,
        state = state,
        txsDoMes = txsDoMes,
        activeFixedBills = activeFixed,
        dayRange = 1..diaFimQ1
    )
    val realizedExpensesQ2Cents = calculateRealizedExpensesCents(
        mesAtual = mesAtual,
        state = state,
        txsDoMes = txsDoMes,
        activeFixedBills = activeFixed,
        dayRange = diaInicioQ2..lengthOfMonth
    )
    val nonCreditFixedQ1Cents = fixedBillsQ1
        .filterNot { isCreditPaymentMethod(it.formaPagamento) }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val nonCreditFixedQ2Cents = fixedBillsQ2
        .filterNot { isCreditPaymentMethod(it.formaPagamento) }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val cashOutflowQ1Cents = calculateProjectedCashExpensesCents(
        mesAtual = mesAtual,
        state = state,
        txsDoMes = txsDoMes,
        activeFixedBills = activeFixed,
        dayRange = 1..diaFimQ1,
        today = hoje
    )
    val cashOutflowQ2Cents = calculateProjectedCashExpensesCents(
        mesAtual = mesAtual,
        state = state,
        txsDoMes = txsDoMes,
        activeFixedBills = activeFixed,
        dayRange = diaInicioQ2..lengthOfMonth,
        today = hoje
    )

    val isCurrentMonth = hojeYm == mesAtual
    val q1IsCurrent = isCurrentMonth && hoje.dayOfMonth <= diaFimQ1
    val q2IsCurrent = isCurrentMonth && hoje.dayOfMonth >= diaInicioQ2
    val q1IsClosed = isPastMonth || (isCurrentMonth && hoje.dayOfMonth >= diaInicioQ2)
    val q2IsClosed = isPastMonth

    val q1StatusTag = when {
        q1IsCurrent -> "Atual"
        q1IsClosed -> "Encerrada"
        else -> "Futura"
    }
    val q2StatusTag = when {
        q2IsCurrent -> "Atual"
        q2IsClosed -> "Encerrada"
        isCurrentMonth -> "Próxima"
        else -> "Futura"
    }

    // Na 2ª quinzena (ou se Q1 já estourou seu teto base), o teto efetivo de Q2 reflete o saldo real restante do mês
    val effectiveVarLimitQ1Cents = baseVarLimitQ1Cents
    val effectiveVarLimitQ2Cents = when {
        q1IsClosed -> (monthlyVarLimitCents - varSpentQ1Cents).coerceAtLeast(0L)
        varSpentQ1Cents > baseVarLimitQ1Cents -> (monthlyVarLimitCents - varSpentQ1Cents).coerceAtLeast(0L)
        else -> baseVarLimitQ2Cents
    }
    val carryOverToQ2Cents = effectiveVarLimitQ2Cents - baseVarLimitQ2Cents

    val remainingDaysQ1 = when {
        q1IsCurrent -> (diaFimQ1 - hoje.dayOfMonth + 1).coerceAtLeast(1)
        q1IsClosed -> 1
        else -> daysQ1.coerceAtLeast(1)
    }
    val remainingDaysQ2 = when {
        q2IsCurrent -> (lengthOfMonth - hoje.dayOfMonth + 1).coerceAtLeast(1)
        q2IsClosed -> 1
        else -> daysQ2.coerceAtLeast(1)
    }

    val varRemainingQ1Cents = effectiveVarLimitQ1Cents - varSpentQ1Cents
    val varRemainingQ2Cents = effectiveVarLimitQ2Cents - varSpentQ2Cents

    val dailyQ1 = if (varRemainingQ1Cents > 0L && !q1IsClosed) {
        MoneyUtil.fromCents(varRemainingQ1Cents)
            .divide(BigDecimal.valueOf(remainingDaysQ1.toLong()), 2, RoundingMode.HALF_UP)
    } else {
        MoneyUtil.ZERO
    }
    val dailyQ2 = if (varRemainingQ2Cents > 0L && !q2IsClosed) {
        MoneyUtil.fromCents(varRemainingQ2Cents)
            .divide(BigDecimal.valueOf(remainingDaysQ2.toLong()), 2, RoundingMode.HALF_UP)
    } else {
        MoneyUtil.ZERO
    }

    // Sugestão de metas/colchão respeitando o caixa líquido real de cada quinzena
    // (descontando fixas e o maior entre o teto e o gasto variável realizado — ou o gasto real se a quinzena já encerrou)
    val committedVarQ1Cents = if (q1IsClosed) varSpentQ1Cents else maxOf(effectiveVarLimitQ1Cents, varSpentQ1Cents)
    val committedVarQ2Cents = if (q2IsClosed) varSpentQ2Cents else maxOf(effectiveVarLimitQ2Cents, varSpentQ2Cents)
    val netAfterVarQ1Cents = cashAfterFixedQ1Cents - committedVarQ1Cents
    val netAfterVarQ2Cents = cashAfterFixedQ2Cents - committedVarQ2Cents
    val safeGoalCashQ1Cents = (netAfterVarQ1Cents - (-netAfterVarQ2Cents).coerceAtLeast(0L)).coerceAtLeast(0L)
    val goalSuggestedQ1Cents = minOf(monthlyGoalAndColchaoCents, safeGoalCashQ1Cents)
    val goalSuggestedQ2Cents = (monthlyGoalAndColchaoCents - goalSuggestedQ1Cents).coerceAtLeast(0L)

    val q1Budget = QuinzenaPeriodBudget(
        index = 1,
        title = "1ª Quinzena",
        startDay = 1,
        endDay = diaFimQ1,
        totalDays = daysQ1,
        remainingDays = remainingDaysQ1,
        isCurrent = q1IsCurrent,
        isClosed = q1IsClosed,
        statusTag = q1StatusTag,
        incomePlanned = MoneyUtil.fromCents(incomePlannedQ1Cents),
        incomeRealized = MoneyUtil.fromCents(incomeRealizedQ1Cents),
        fixedPlanned = MoneyUtil.fromCents(fixedPlannedQ1Cents),
        fixedPaid = MoneyUtil.fromCents(fixedPaidQ1Cents),
        cashAfterFixed = MoneyUtil.fromCents(cashAfterFixedQ1Cents),
        variableLimitBase = MoneyUtil.fromCents(baseVarLimitQ1Cents),
        variableLimitEffective = MoneyUtil.fromCents(effectiveVarLimitQ1Cents),
        carryOverFromQ1 = MoneyUtil.ZERO,
        variableSpent = MoneyUtil.fromCents(varSpentQ1Cents),
        variablePaid = MoneyUtil.fromCents(varPaidQ1Cents),
        variableRemaining = MoneyUtil.fromCents(varRemainingQ1Cents),
        dailyRecommended = dailyQ1,
        goalAndColchaoSuggested = MoneyUtil.fromCents(goalSuggestedQ1Cents),
        realizedCashBalance = MoneyUtil.fromCents(incomeRealizedQ1Cents - realizedExpensesQ1Cents),
        nonCreditFixedPlanned = MoneyUtil.fromCents(nonCreditFixedQ1Cents),
        cashOutflowPlanned = MoneyUtil.fromCents(cashOutflowQ1Cents),
        cashBalanceProjected = MoneyUtil.fromCents(incomePlannedQ1Cents - cashOutflowQ1Cents)
    )

    val q2Budget = QuinzenaPeriodBudget(
        index = 2,
        title = "2ª Quinzena",
        startDay = diaInicioQ2,
        endDay = lengthOfMonth,
        totalDays = daysQ2,
        remainingDays = remainingDaysQ2,
        isCurrent = q2IsCurrent,
        isClosed = q2IsClosed,
        statusTag = q2StatusTag,
        incomePlanned = MoneyUtil.fromCents(incomePlannedQ2Cents),
        incomeRealized = MoneyUtil.fromCents(incomeRealizedQ2Cents),
        fixedPlanned = MoneyUtil.fromCents(fixedPlannedQ2Cents),
        fixedPaid = MoneyUtil.fromCents(fixedPaidQ2Cents),
        cashAfterFixed = MoneyUtil.fromCents(cashAfterFixedQ2Cents),
        variableLimitBase = MoneyUtil.fromCents(baseVarLimitQ2Cents),
        variableLimitEffective = MoneyUtil.fromCents(effectiveVarLimitQ2Cents),
        carryOverFromQ1 = MoneyUtil.fromCents(carryOverToQ2Cents),
        variableSpent = MoneyUtil.fromCents(varSpentQ2Cents),
        variablePaid = MoneyUtil.fromCents(varPaidQ2Cents),
        variableRemaining = MoneyUtil.fromCents(varRemainingQ2Cents),
        dailyRecommended = dailyQ2,
        goalAndColchaoSuggested = MoneyUtil.fromCents(goalSuggestedQ2Cents),
        realizedCashBalance = MoneyUtil.fromCents(incomeRealizedQ2Cents - realizedExpensesQ2Cents),
        nonCreditFixedPlanned = MoneyUtil.fromCents(nonCreditFixedQ2Cents),
        cashOutflowPlanned = MoneyUtil.fromCents(cashOutflowQ2Cents),
        cashBalanceProjected = MoneyUtil.fromCents(incomePlannedQ2Cents - cashOutflowQ2Cents)
    )

    val activePeriod = if (q2IsCurrent) q2Budget else q1Budget

    return QuinzenaMonthlyBudgetPlan(
        mesAtual = mesAtual,
        isQuinzenalActive = !settings.mensalUnico,
        splitDayQ2 = diaInicioQ2,
        q1 = q1Budget,
        q2 = q2Budget,
        activeQuinzena = activePeriod,
        monthlyVariableLimit = MoneyUtil.fromCents(monthlyVarLimitCents),
        monthlyGoalAndColchao = MoneyUtil.fromCents(monthlyGoalAndColchaoCents),
        cashShortfallQ1 = MoneyUtil.fromCents(shortfallQ1Cents),
        reserveFromQ1ForQ2Fixed = MoneyUtil.fromCents(reserveFromQ1ForQ2FixedCents)
    )
}

/**
 * Divide [aportePrincipal] entre a 1ª e a 2ª quinzena na mesma proporção do caixa real
 * calculado em [plan], preservando soma exata em centavos.
 */
fun splitGoalAporteByQuinzena(
    aportePrincipal: BigDecimal,
    plan: QuinzenaMonthlyBudgetPlan
): Pair<BigDecimal, BigDecimal> {
    val aporteCents = MoneyUtil.toCents(aportePrincipal).coerceAtLeast(0L)
    if (aporteCents == 0L) return MoneyUtil.ZERO to MoneyUtil.ZERO
    val totalPlanCents = MoneyUtil.toCents(plan.monthlyGoalAndColchao).coerceAtLeast(0L)
    if (totalPlanCents <= 0L) {
        val half = (aporteCents + 1L) / 2L
        return MoneyUtil.fromCents(half) to MoneyUtil.fromCents(aporteCents - half)
    }
    val q1PlanCents = MoneyUtil.toCents(plan.q1.goalAndColchaoSuggested).coerceAtLeast(0L)
    val q1Cents = BigInteger.valueOf(q1PlanCents)
        .multiply(BigInteger.valueOf(aporteCents))
        .add(BigInteger.valueOf(totalPlanCents / 2L))
        .divide(BigInteger.valueOf(totalPlanCents))
        .longValueExact()
        .coerceIn(0L, aporteCents)
    val q2Cents = (aporteCents - q1Cents).coerceAtLeast(0L)
    return MoneyUtil.fromCents(q1Cents) to MoneyUtil.fromCents(q2Cents)
}
