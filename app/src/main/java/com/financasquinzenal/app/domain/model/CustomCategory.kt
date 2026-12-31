package com.financasquinzenal.app.domain.model

data class CustomCategory(
    val id: String,
    val nome: String,
    val layer: CategoryLayer = CategoryLayer.FLEXIBLE,
    val iconKey: CategoryKey = CategoryKey.OUTROS
)
