package com.financasquinzenal.app.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Payments
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey

private fun strokeIcon(
    name: String,
    pathData: String,
    stroke: Float = 1.8f
): ImageVector = ImageVector.Builder(
    name = name,
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).addPath(
    pathData = PathParser().parsePathString(pathData).toNodes(),
    stroke = SolidColor(Color.Black),
    strokeLineWidth = stroke,
    strokeLineCap = StrokeCap.Round,
    strokeLineJoin = StrokeJoin.Round
).build()

object CategoryVectors {
    val Moradia: ImageVector = strokeIcon(
        name = "cat_moradia",
        pathData = "M3 11l9-8 9 8M5 9.5V20h14V9.5M10 20v-6h4v6",
        stroke = 1.8f
    )

    val Educacao: ImageVector = strokeIcon(
        name = "cat_educacao",
        pathData = "M4 5h6a2 2 0 0 1 2 2v13a2 2 0 0 0-2-2H4zM20 5h-6a2 2 0 0 0-2 2v13a2 2 0 0 1 2-2h6z",
        stroke = 1.8f
    )

    val Assinaturas: ImageVector = strokeIcon(
        name = "cat_assinaturas",
        pathData = "M17 3l4 4-4 4M3 11V9.5A2.5 2.5 0 0 1 5.5 7H21M7 21l-4-4 4-4M21 13v1.5a2.5 2.5 0 0 1-2.5 2.5H3",
        stroke = 1.8f
    )

    val Meta: ImageVector = strokeIcon(
        name = "cat_meta",
        pathData = "M5 21V4M5 4h12l-2.5 4L17 12H5",
        stroke = 1.8f
    )

    val Alimentacao: ImageVector = strokeIcon(
        name = "cat_alimentacao",
        pathData = "M6 3v7M3.5 3v4.5a2.5 2.5 0 0 0 5 0V3M6 10v11M17 21V3c-2.5 1.5-3.5 4.5-3.5 8H17",
        stroke = 1.8f
    )

    val Transporte: ImageVector = strokeIcon(
        name = "cat_transporte",
        pathData = "M5 4h14a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V5a1 1 0 0 1 1-1zM4 11h16M7.5 17v3M16.5 17v3M8 14h.01M16 14h.01",
        stroke = 1.8f
    )

    val Saude: ImageVector = strokeIcon(
        name = "cat_saude",
        pathData = "M9.5 3h5v6.5H21v5h-6.5V21h-5v-6.5H3v-5h6.5z",
        stroke = 1.8f
    )

    val Lazer: ImageVector = strokeIcon(
        name = "cat_lazer",
        pathData = "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9L12 17l-5.2 2.7 1-5.9-4.3-4.1 5.9-.8z",
        stroke = 1.8f
    )

    val Compras: ImageVector = strokeIcon(
        name = "cat_compras",
        pathData = "M5.5 8h13l1 12.5h-15zM9 8V7a3 3 0 0 1 6 0v1",
        stroke = 1.8f
    )

    val Outros: ImageVector = strokeIcon(
        name = "cat_outros",
        pathData = "M6 12h.01M12 12h.01M18 12h.01",
        stroke = 2.8f
    )

    val Receita: ImageVector = strokeIcon(
        name = "cat_receita",
        pathData = "M3 7h18v10H3zM12 10a2 2 0 1 0 0 4a2 2 0 1 0 0-4zM6 10v4M18 10v4",
        stroke = 1.8f
    )

    val Trabalho: ImageVector = strokeIcon(
        name = "cat_trabalho",
        pathData = "M4 8h16a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1V9a1 1 0 0 1 1-1zM9 8V6a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2M3 13h18",
        stroke = 1.8f
    )

    val Cafe: ImageVector = strokeIcon(
        name = "cat_cafe",
        pathData = "M4 9h12v5a4 4 0 0 1-4 4H8a4 4 0 0 1-4-4V9zM16 10h2a2 2 0 0 1 0 4h-2M4 20h14M8 4v2.5M12 4v2.5",
        stroke = 1.8f
    )

    val Jogos: ImageVector = strokeIcon(
        name = "cat_jogos",
        pathData = "M6.5 8h11a3.5 3.5 0 0 1 3.4 4.3l-.9 4.2a2.2 2.2 0 0 1-3.7 1.1L14.5 16h-5l-1.8 1.6a2.2 2.2 0 0 1-3.7-1.1l-.9-4.2A3.5 3.5 0 0 1 6.5 8zM8 10.5v3M6.5 12h3M15.2 11.2h.01M17.2 12.8h.01",
        stroke = 1.8f
    )

    val Academia: ImageVector = strokeIcon(
        name = "cat_academia",
        pathData = "M7 12h10M5.5 7.5v9M3 9.5v5M18.5 7.5v9M21 9.5v5",
        stroke = 1.8f
    )

    val Pet: ImageVector = strokeIcon(
        name = "cat_pet",
        pathData = "M8 15.5c0-2 1.8-3.5 4-3.5s4 1.5 4 3.5c0 1.7-1.3 3-3 3h-2c-1.7 0-3-1.3-3-3zM6 9.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3zM9.8 6.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3zM14.2 6.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3zM18 9.5a1.5 1.5 0 1 0 0 3a1.5 1.5 0 1 0 0-3z",
        stroke = 1.8f
    )

    val Veiculo: ImageVector = strokeIcon(
        name = "cat_veiculo",
        pathData = "M5 11l2-5h10l2 5M4 11h16a1 1 0 0 1 1 1v5a1 1 0 0 1-1 1H4a1 1 0 0 1-1-1v-5a1 1 0 0 1 1-1zM6 18v2M18 18v2M7 14.5h.01M17 14.5h.01",
        stroke = 1.8f
    )

    val Combustivel: ImageVector = strokeIcon(
        name = "cat_combustivel",
        pathData = "M4 20V6a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v14M3 20h12M6.5 7h5v4h-5zM14 10h2a2 2 0 0 1 2 2v4.5a1.5 1.5 0 0 0 3 0V9.5L18.5 7",
        stroke = 1.8f
    )

    val Familia: ImageVector = strokeIcon(
        name = "cat_familia",
        pathData = "M12 20.5l-7.2-6.8A4.6 4.6 0 0 1 12 7.5a4.6 4.6 0 0 1 7.2 6.2L12 20.5z",
        stroke = 1.8f
    )

    val Viagem: ImageVector = strokeIcon(
        name = "cat_viagem",
        pathData = "M12 3.5v16.5M12 8.5l8 4.5v1.8l-8-2.3-8 2.3V13l8-4.5zM9.5 20l2.5-1.5L14.5 20",
        stroke = 1.8f
    )

    val Beleza: ImageVector = strokeIcon(
        name = "cat_beleza",
        pathData = "M6 17.5a2.5 2.5 0 1 0 0-5a2.5 2.5 0 1 0 0 5zM18 17.5a2.5 2.5 0 1 0 0-5a2.5 2.5 0 1 0 0 5zM7.8 13.2L16.5 4.5M16.2 13.2L7.5 4.5",
        stroke = 1.8f
    )

    val Presentes: ImageVector = strokeIcon(
        name = "cat_presentes",
        pathData = "M4 8h16v3H4zM5.5 11v9h13v-9M12 8v12M12 8H9a2 2 0 1 1 0-4c2 0 3 4 3 4zM12 8h3a2 2 0 1 0 0-4c-2 0-3 4-3 4z",
        stroke = 1.8f
    )

    val Roupas: ImageVector = strokeIcon(
        name = "cat_roupas",
        pathData = "M8.5 4.5L5 6.5 3 10.5l3 1.5 1.5-2V20h9V10l1.5 2 3-1.5-2-4-3.5-2a3.5 3.5 0 0 1-7 0z",
        stroke = 1.8f
    )

    val Tecnologia: ImageVector = strokeIcon(
        name = "cat_tecnologia",
        pathData = "M7 3h10a1.5 1.5 0 0 1 1.5 1.5v15A1.5 1.5 0 0 1 17 21H7a1.5 1.5 0 0 1-1.5-1.5v-15A1.5 1.5 0 0 1 7 3zM12 17.5h.01",
        stroke = 1.8f
    )

    val Impostos: ImageVector = strokeIcon(
        name = "cat_impostos",
        pathData = "M6 3h8l4 4v14H6V3zM14 3v4h4M9 11h6M9 15h6M9 18h3.5",
        stroke = 1.8f
    )

    val Manutencao: ImageVector = strokeIcon(
        name = "cat_manutencao",
        pathData = "M14.7 6.3a4 4 0 0 0-5.2 5.2l-5 5a1.8 1.8 0 0 0 2.5 2.5l5-5a4 4 0 0 0 5.2-5.2l-2.3 2.3-2.5-2.5 2.3-2.3z",
        stroke = 1.8f
    )
}

object BudgetStatusIcons {
    val Pago: ImageVector = strokeIcon(
        name = "status_pago",
        pathData = "M5 12.5l4.5 4.5L19 7.5",
        stroke = 2.2f
    )

    val NoLimite: ImageVector = strokeIcon(
        name = "status_limite",
        pathData = "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0zM12 8v5M12 16h.01",
        stroke = 2.0f
    )

    val Acima: ImageVector = strokeIcon(
        name = "status_acima",
        pathData = "M12 4l9 16H3zM12 10v4M12 17h.01",
        stroke = 2.0f
    )

    val Info: ImageVector = strokeIcon(
        name = "status_info",
        pathData = "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0zM12 11v5M12 8h.01",
        stroke = 1.8f
    )

    // Aliases de compatibilidade para telas existentes
    val StatusPago: ImageVector get() = Pago
    val StatusLimite: ImageVector get() = NoLimite
    val StatusAcima: ImageVector get() = Acima
}

val StatusPago: ImageVector get() = BudgetStatusIcons.Pago
val StatusLimite: ImageVector get() = BudgetStatusIcons.NoLimite
val StatusAcima: ImageVector get() = BudgetStatusIcons.Acima

fun categoryIcon(key: CategoryKey): ImageVector = when (key) {
    CategoryKey.MORADIA -> CategoryVectors.Moradia
    CategoryKey.EDUCACAO -> CategoryVectors.Educacao
    CategoryKey.ASSINATURAS_FIXAS -> CategoryVectors.Assinaturas
    CategoryKey.ALIMENTACAO -> CategoryVectors.Alimentacao
    CategoryKey.TRANSPORTE -> CategoryVectors.Transporte
    CategoryKey.SAUDE -> CategoryVectors.Saude
    CategoryKey.ACADEMIA -> CategoryVectors.Academia
    CategoryKey.TRABALHO -> CategoryVectors.Trabalho
    CategoryKey.LAZER -> CategoryVectors.Lazer
    CategoryKey.CAFE -> CategoryVectors.Cafe
    CategoryKey.JOGOS -> CategoryVectors.Jogos
    CategoryKey.COMPRAS -> CategoryVectors.Compras
    CategoryKey.PET -> CategoryVectors.Pet
    CategoryKey.VEICULO -> CategoryVectors.Veiculo
    CategoryKey.COMBUSTIVEL -> CategoryVectors.Combustivel
    CategoryKey.FAMILIA -> CategoryVectors.Familia
    CategoryKey.VIAGEM -> CategoryVectors.Viagem
    CategoryKey.BELEZA -> CategoryVectors.Beleza
    CategoryKey.PRESENTES -> CategoryVectors.Presentes
    CategoryKey.ROUPAS -> CategoryVectors.Roupas
    CategoryKey.TECNOLOGIA -> CategoryVectors.Tecnologia
    CategoryKey.IMPOSTOS -> CategoryVectors.Impostos
    CategoryKey.MANUTENCAO -> CategoryVectors.Manutencao
    CategoryKey.OUTROS -> CategoryVectors.Outros
    CategoryKey.META -> CategoryVectors.Meta
    CategoryKey.RECEITA -> CategoryVectors.Receita
}

fun categoryIcon(
    categoria: String,
    comoContaFixa: Boolean = false
): ImageVector = categoryIcon(CategoryCatalog.categoryKeyOf(categoria, comoContaFixa))
