package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedIncome
import com.financasquinzenal.app.domain.model.TransactionItem
import java.time.YearMonth

/** Verifica se uma receita recorrente está ativa na competência informada. */
fun isFixedIncomeActiveInMonth(
    income: FixedIncome,
    mesAtual: YearMonth,
    receivedKeys: Set<String>,
    hojeYm: YearMonth = YearMonth.now(),
    hasActivity: Boolean = false
): Boolean {
    val ymStr = mesAtual.toString()
    if (receivedKeys.contains("$ymStr|${income.id}")) return true
    if (income.fimYm.isNotBlank()) {
        val fim = runCatching { YearMonth.parse(income.fimYm) }.getOrNull()
        if (fim != null && mesAtual.isAfter(fim)) return false
    }
    if (income.inicioYm.isNotBlank()) {
        val inicio = runCatching { YearMonth.parse(income.inicioYm) }.getOrNull()
        if (inicio != null && mesAtual.isBefore(inicio)) return false
    } else if (mesAtual.isBefore(hojeYm) && !hasActivity) {
        return false
    }
    return true
}

fun activeFixedIncomesOf(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hojeYm: YearMonth = YearMonth.now()
): List<FixedIncome> {
    val ymStr = mesAtual.toString()
    val hasActivity = txsDoMes.isNotEmpty() ||
        state.paidFixedKeys.any { it.startsWith("$ymStr|") } ||
        state.receivedFixedIncomeKeys.any { it.startsWith("$ymStr|") }
    return state.fixedIncomes.filter { income ->
        isFixedIncomeActiveInMonth(income, mesAtual, state.receivedFixedIncomeKeys, hojeYm, hasActivity)
    }
}

fun isFixedIncomeSalaryCategory(income: FixedIncome): Boolean {
    val cat = income.categoria.trim()
    return cat.equals("Salário", ignoreCase = true) || cat.equals("Salario", ignoreCase = true)
}

fun isFixedIncomeInFirstQuinzena(
    income: FixedIncome,
    diaFimQ1: Int
): Boolean = income.diaRecebimento.coerceIn(1, 31) <= diaFimQ1
