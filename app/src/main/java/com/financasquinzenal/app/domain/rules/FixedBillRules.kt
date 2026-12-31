package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.TransactionItem
import java.time.YearMonth

/** Verifica se uma conta fixa está ativa na competência informada. */
fun isFixedBillActiveInMonth(
    bill: FixedBill,
    mesAtual: YearMonth,
    paidFixedKeys: Set<String>,
    hojeYm: YearMonth = YearMonth.now(),
    hasActivity: Boolean = false
): Boolean {
    val ymStr = mesAtual.toString()
    if (paidFixedKeys.contains("$ymStr|${bill.id}")) return true
    if (bill.fimYm.isNotBlank()) {
        val fim = runCatching { YearMonth.parse(bill.fimYm) }.getOrNull()
        if (fim != null && mesAtual.isAfter(fim)) return false
    }
    if (bill.inicioYm.isNotBlank()) {
        val inicio = runCatching { YearMonth.parse(bill.inicioYm) }.getOrNull()
        if (inicio != null && mesAtual.isBefore(inicio)) return false
    } else if (mesAtual.isBefore(hojeYm) && !hasActivity) {
        return false
    }
    return true
}

private const val ADVANCE_FIXED_PREFIX = "adv-fixed-"
private const val ADVANCE_FIXED_SEP = "--"

fun advanceFixedTransactionId(targetMonth: YearMonth, billId: String): String =
    "$ADVANCE_FIXED_PREFIX$targetMonth$ADVANCE_FIXED_SEP$billId"

fun parseAdvanceFixedTransactionId(txId: String): Pair<YearMonth, String>? {
    if (!txId.startsWith(ADVANCE_FIXED_PREFIX)) return null
    val rest = txId.removePrefix(ADVANCE_FIXED_PREFIX)
    val sep = rest.indexOf(ADVANCE_FIXED_SEP)
    if (sep <= 0 || sep + ADVANCE_FIXED_SEP.length >= rest.length) return null
    val ym = runCatching { YearMonth.parse(rest.substring(0, sep)) }.getOrNull() ?: return null
    val billId = rest.substring(sep + ADVANCE_FIXED_SEP.length)
    return if (billId.isNotBlank()) ym to billId else null
}

fun advancedFixedTransactionsForMonth(
    targetMonth: YearMonth,
    transactions: List<TransactionItem>
): Map<String, TransactionItem> {
    val prefix = "$ADVANCE_FIXED_PREFIX$targetMonth$ADVANCE_FIXED_SEP"
    val result = linkedMapOf<String, TransactionItem>()
    transactions.forEach { tx ->
        if (tx.id.startsWith(prefix)) {
            val billId = tx.id.removePrefix(prefix)
            if (billId.isNotBlank()) result[billId] = tx
        }
    }
    return result
}

fun advancedFixedBillIdsForMonth(
    targetMonth: YearMonth,
    transactions: List<TransactionItem>
): Set<String> = advancedFixedTransactionsForMonth(targetMonth, transactions).keys
