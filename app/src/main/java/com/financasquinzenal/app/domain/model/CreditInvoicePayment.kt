package com.financasquinzenal.app.domain.model

enum class CreditPaymentKind(val code: String) {
    FULL("FULL"),
    PARTIAL("PARTIAL"),
    ADVANCE("ADVANCE");

    companion object {
        fun fromCode(code: String?): CreditPaymentKind {
            val clean = code?.trim().orEmpty()
            return entries.find { it.code.equals(clean, ignoreCase = true) } ?: FULL
        }
    }
}

data class CreditInvoicePayment(
    val id: String,
    val cardId: String,
    val invoiceYm: String,
    val paymentDateIso: String,
    val amountCents: Long,
    val kind: CreditPaymentKind,
    val paymentMethod: String = "Pix",
    val settledTransactionIds: List<String> = emptyList(),
    val settledFixedBillKeys: List<String> = emptyList(),
    val generatedTransactionIds: List<String> = emptyList(),
    val observacao: String = ""
)
