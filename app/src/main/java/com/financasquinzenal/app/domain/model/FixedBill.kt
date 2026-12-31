package com.financasquinzenal.app.domain.model

import java.math.BigDecimal

data class FixedBill(
    val id: String,
    val nome: String,
    val categoria: String,
    val valor: BigDecimal,
    val diaVencimento: Int,
    val formaPagamento: String,
    val inicioYm: String = "",
    val fimYm: String = "",
    val cardId: String = ""
)
