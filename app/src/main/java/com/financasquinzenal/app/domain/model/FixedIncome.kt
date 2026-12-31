package com.financasquinzenal.app.domain.model

import java.math.BigDecimal

data class FixedIncome(
    val id: String,
    val nome: String,
    val categoria: String,
    val valor: BigDecimal,
    val diaRecebimento: Int,
    val formaRecebimento: String = "Pix",
    val inicioYm: String = "",
    val fimYm: String = ""
)
