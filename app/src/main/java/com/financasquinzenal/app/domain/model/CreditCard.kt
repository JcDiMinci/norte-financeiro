package com.financasquinzenal.app.domain.model

import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal

const val DEFAULT_CREDIT_CARD_ID = "default-card"

data class CreditCard(
    val id: String = DEFAULT_CREDIT_CARD_ID,
    val nome: String = "Cartão Principal",
    val diaFechamento: Int = 8,
    val diaVencimento: Int = 15,
    val isDefault: Boolean = false,
    val limite: BigDecimal = MoneyUtil.ZERO,
    val bankPresetId: String = "CUSTOM",
    val colorHex: String = "",
    val cardBrand: String = "",
    val isArchived: Boolean = false,
    val customInitials: String = "",
    val lastDigits: String = ""
)
