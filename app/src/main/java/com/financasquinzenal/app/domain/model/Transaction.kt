package com.financasquinzenal.app.domain.model

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

enum class TransactionType(val code: String, val label: String) {
    EXPENSE("EXPENSE", "Despesa"),
    INCOME("INCOME", "Receita");

    companion object {
        fun fromCode(code: String): TransactionType =
            entries.find { it.code == code } ?: EXPENSE
    }
}

enum class PaymentStatus(val code: String, val label: String) {
    PAID_OR_RECEIVED("PAID", "Pago"),
    PENDING("PENDING", "Pendente");

    fun labelFor(type: TransactionType): String = when {
        this == PAID_OR_RECEIVED && type == TransactionType.INCOME -> "Recebido"
        this == PAID_OR_RECEIVED -> "Paga"
        else -> "Pendente"
    }

    companion object {
        fun fromCode(code: String): PaymentStatus =
            entries.find { it.code == code } ?: PAID_OR_RECEIVED
    }
}

enum class CreditEntryType(val code: String) {
    PURCHASE("PURCHASE"),
    REFUND("REFUND"),
    ADVANCE("ADVANCE"),
    CARRYOVER("CARRYOVER"),
    CHARGE("CHARGE");

    companion object {
        fun fromCode(code: String?): CreditEntryType {
            val clean = code?.trim().orEmpty()
            return entries.find { it.code.equals(clean, ignoreCase = true) } ?: PURCHASE
        }
    }
}

data class TransactionItem(
    val id: String,
    val tipo: TransactionType,
    val nome: String,
    val valor: BigDecimal,
    val categoria: String,
    val dataIso: String,
    val formaPagamento: String,
    val status: PaymentStatus,
    val faturaYm: String = "",
    val faturaDia: Int = 0,
    val installmentGroupId: String = "",
    val cardId: String = "",
    val observacao: String = "",
    val creditEntryType: CreditEntryType = CreditEntryType.PURCHASE,
    val originInvoiceYm: String = ""
) {
    fun isCredit(): Boolean {
        val clean = formaPagamento.trim()
        return clean.equals("Crédito", ignoreCase = true) || clean.equals("Credito", ignoreCase = true)
    }

    fun effectiveYearMonthOrNull(): YearMonth? {
        if (isCredit() && faturaYm.isNotBlank()) {
            runCatching { YearMonth.parse(faturaYm) }.getOrNull()?.let { return it }
        }
        val datePrefix = if (dataIso.length >= 10) dataIso.substring(0, 10) else dataIso
        return runCatching { YearMonth.from(LocalDate.parse(datePrefix)) }.getOrNull()
    }

    fun effectiveYearMonth(): YearMonth = effectiveYearMonthOrNull() ?: YearMonth.now()
}
