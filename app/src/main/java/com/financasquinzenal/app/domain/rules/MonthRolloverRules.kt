package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

fun rolloverTransactionId(sourceMonth: YearMonth): String = "rollover-$sourceMonth"

fun formatMesCurtoRollover(ym: YearMonth): String =
    "${formatMesAbrevPtBr(ym)}/${ym.year.toString().takeLast(2)}"

data class MonthRolloverOffer(
    val sourceMonth: YearMonth,
    val targetMonth: YearMonth,
    val realizedSurplus: BigDecimal,
    val hasPendingBillsOrExpensesInSource: Boolean,
    val isSourceMonthInProgress: Boolean = false
)

/**
 * Calcula se há sobra realizada em conta positiva no mês anterior ([targetMonth].minusMonths(1))
 * que ainda não foi tratada (transferida, guardada em meta ou ignorada).
 *
 * - Meses passados (`targetMonth < hojeYm`) ou 2+ meses à frente (`targetMonth > hojeYm.plusMonths(1)`) não exibem oferta.
 * - Déficit ou saldo zerado nunca são transferidos (retorna `null`).
 */
fun calculateMonthRolloverOffer(
    targetMonth: YearMonth,
    state: FinanceUiState,
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null,
    hoje: LocalDate = LocalDate.now()
): MonthRolloverOffer? {
    val hojeYm = YearMonth.from(hoje)
    if (targetMonth.isBefore(hojeYm)) return null
    if (targetMonth.isAfter(hojeYm.plusMonths(1))) return null

    val sourceMonth = targetMonth.minusMonths(1)
    if (state.settings.isRolloverHandled(sourceMonth)) return null
    if (state.transactions.any { it.id == rolloverTransactionId(sourceMonth) }) return null

    val txsSource = transactionsByMonth?.get(sourceMonth)
        ?: state.transactions.filter { it.effectiveYearMonth() == sourceMonth }
    val sourceYmStr = sourceMonth.toString()
    val hasActivity = txsSource.isNotEmpty() ||
        state.paidFixedKeys.any { it.startsWith("$sourceYmStr|") } ||
        state.receivedFixedIncomeKeys.any { it.startsWith("$sourceYmStr|") }
    if (!hasActivity) return null

    val advancedIds = advancedFixedBillIdsForMonth(sourceMonth, state.transactions)
    val activeFixed = state.fixedBills.filter { bill ->
        bill.id !in advancedIds &&
            isFixedBillActiveInMonth(bill, sourceMonth, state.paidFixedKeys, hojeYm, hasActivity)
    }
    val activeFixedIncomes = activeFixedIncomesOf(sourceMonth, state, txsSource, hojeYm)

    val receitasRecebidas = txsSource
        .filter { it.tipo == TransactionType.INCOME && it.status == PaymentStatus.PAID_OR_RECEIVED }
        .fold(MoneyUtil.ZERO) { acc, r -> acc + r.valor } +
        activeFixedIncomes
            .filter { state.receivedFixedIncomeKeys.contains("$sourceYmStr|${it.id}") }
            .fold(MoneyUtil.ZERO) { acc, f -> acc + f.valor }
    val saidasRealizadasCents = calculateRealizedExpensesCents(
        mesAtual = sourceMonth,
        state = state,
        txsDoMes = txsSource,
        activeFixedBills = activeFixed
    )
    val realizedSurplus = receitasRecebidas - MoneyUtil.fromCents(saidasRealizadasCents)
    if (realizedSurplus <= MoneyUtil.ZERO) return null

    val hasPending = activeFixed.any { !state.paidFixedKeys.contains("$sourceYmStr|${it.id}") } ||
        txsSource.any { it.tipo == TransactionType.EXPENSE && it.status == PaymentStatus.PENDING }

    val isSourceInProgress = !sourceMonth.isBefore(hojeYm)

    return MonthRolloverOffer(
        sourceMonth = sourceMonth,
        targetMonth = targetMonth,
        realizedSurplus = realizedSurplus,
        hasPendingBillsOrExpensesInSource = hasPending,
        isSourceMonthInProgress = isSourceInProgress
    )
}
