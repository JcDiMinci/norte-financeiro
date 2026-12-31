package com.financasquinzenal.app.domain.model

import java.text.Normalizer
import java.util.Locale

enum class CategoryLayer(val code: String) {
    FIXED("fixed"),
    ESSENTIAL("essential"),
    FLEXIBLE("flexible");

    companion object {
        fun fromCode(code: String?): CategoryLayer =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: FLEXIBLE
    }
}

enum class CategoryKey(val code: String) {
    MORADIA("moradia"),
    EDUCACAO("educacao"),
    ASSINATURAS_FIXAS("assinaturas_fixas"),
    ALIMENTACAO("alimentacao"),
    TRANSPORTE("transporte"),
    SAUDE("saude"),
    ACADEMIA("academia"),
    TRABALHO("trabalho"),
    LAZER("lazer"),
    CAFE("cafe"),
    JOGOS("jogos"),
    COMPRAS("compras"),
    PET("pet"),
    VEICULO("veiculo"),
    COMBUSTIVEL("combustivel"),
    FAMILIA("familia"),
    VIAGEM("viagem"),
    BELEZA("beleza"),
    PRESENTES("presentes"),
    ROUPAS("roupas"),
    TECNOLOGIA("tecnologia"),
    IMPOSTOS("impostos"),
    MANUTENCAO("manutencao"),
    OUTROS("outros"),
    META("meta"),
    RECEITA("receita");

    companion object {
        fun fromCode(code: String?): CategoryKey =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: OUTROS
    }
}

object CategoryCatalog {
    private val PT_BR: Locale = Locale.forLanguageTag("pt-BR")
    private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    private fun stripAccentsLower(raw: String): String =
        Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
            .replace(COMBINING_MARKS_REGEX, "")
            .lowercase(PT_BR)

    private fun buildWholeTermRegex(terms: List<String>): Regex {
        val joined = terms
            .sortedByDescending { it.length }
            .joinToString("|") { Regex.escape(it) }
        return Regex("(?:^|[^\\p{L}\\p{N}])(?:$joined)(?:$|[^\\p{L}\\p{N}])")
    }

    val selectableCustomIconKeys: List<CategoryKey> = listOf(
        CategoryKey.ALIMENTACAO,
        CategoryKey.CAFE,
        CategoryKey.TRANSPORTE,
        CategoryKey.VEICULO,
        CategoryKey.COMBUSTIVEL,
        CategoryKey.SAUDE,
        CategoryKey.ACADEMIA,
        CategoryKey.TRABALHO,
        CategoryKey.EDUCACAO,
        CategoryKey.MORADIA,
        CategoryKey.MANUTENCAO,
        CategoryKey.FAMILIA,
        CategoryKey.PET,
        CategoryKey.LAZER,
        CategoryKey.JOGOS,
        CategoryKey.ASSINATURAS_FIXAS,
        CategoryKey.COMPRAS,
        CategoryKey.ROUPAS,
        CategoryKey.BELEZA,
        CategoryKey.PRESENTES,
        CategoryKey.VIAGEM,
        CategoryKey.TECNOLOGIA,
        CategoryKey.IMPOSTOS,
        CategoryKey.OUTROS
    )

    private val suggestionRules: List<Pair<String, Regex>> = listOf(
        // Compostos/especificos primeiro para evitar falsos positivos (ex.: "agua de coco", "show ao vivo")
        "Café" to buildWholeTermRegex(
            listOf("cafe", "cafeteria", "espresso", "cappuccino", "starbucks", "coffee")
        ),
        "Alimentação" to buildWholeTermRegex(
            listOf(
                "agua de coco", "supermercado", "mercado", "atacadao", "assai", "feira", "hortifruti",
                "acougue", "almoco", "jantar", "lanche", "ifood", "padaria", "pizza", "burger",
                "marmita", "restaurante", "pizzaria", "hamburgueria", "sushi",
                "churrascaria", "bar", "bistro"
            )
        ),
        "Transporte" to buildWholeTermRegex(
            listOf(
                "gasolina", "combustivel", "uber", "99pop", "99 pop", "99 taxi", "corrida 99",
                "onibus", "posto", "estacionamento", "passagem", "metro", "pedagio"
            )
        ),
        "Jogos" to buildWholeTermRegex(
            listOf(
                "jogo", "jogos", "steam", "psn", "playstation", "xbox", "nintendo",
                "epic games", "valorant", "riot", "game"
            )
        ),
        "Lazer e Assinaturas" to buildWholeTermRegex(
            listOf(
                "ao vivo", "spotify", "youtube", "netflix", "prime", "icloud", "google", "disney",
                "max", "chatgpt", "gemini", "cinema", "show", "ingresso",
                "teatro", "parque", "viagem"
            )
        ),
        "Moradia" to buildWholeTermRegex(
            listOf(
                "internet", "luz", "energia", "agua", "aluguel", "gas", "botijao", "tim", "claro",
                "vivo", "condominio", "iptu"
            )
        ),
        "Academia" to buildWholeTermRegex(
            listOf(
                "academia", "smartfit", "smart fit", "bluefit", "crossfit", "pilates",
                "natacao", "musculacao", "whey", "suplemento", "personal"
            )
        ),
        "Saúde" to buildWholeTermRegex(
            listOf(
                "farmacia", "remedio", "consulta", "exame", "dentista", "medico", "hospital"
            )
        ),
        "Educação" to buildWholeTermRegex(
            listOf(
                "faculdade", "curso", "livro", "mensalidade", "apostila", "udemy", "alura", "escola"
            )
        ),
        "Compras e Pessoal" to buildWholeTermRegex(
            listOf(
                "barbearia", "cabelo", "corte", "perfume", "hidratante", "shampoo", "cosmetico",
                "unha", "presente", "aniversario", "doacao", "igreja", "dizimo", "roupa", "tenis",
                "camisa", "calca", "sapato", "monitor", "mochila", "loja", "shopping"
            )
        ),
        "Trabalho" to buildWholeTermRegex(
            listOf(
                "escritorio", "coworking", "papelaria", "impressao", "xerox", "cartucho",
                "cracha", "trabalho"
            )
        ),
        "Transporte" to buildWholeTermRegex(listOf("99"))
    )
    val builtInExpenseCategories = listOf(
        "Moradia",
        "Alimentação",
        "Transporte",
        "Saúde",
        "Academia",
        "Trabalho",
        "Educação",
        "Lazer e Assinaturas",
        "Café",
        "Jogos",
        "Compras e Pessoal",
        "Outros"
    )

    val builtInDisplayOrder = listOf(
        "Moradia",
        "Educação",
        "Alimentação",
        "Transporte",
        "Saúde",
        "Academia",
        "Trabalho",
        "Lazer e Assinaturas",
        "Café",
        "Jogos",
        "Compras e Pessoal",
        "Outros"
    )

    @Volatile
    private var customCategoriesSnapshot: List<CustomCategory> = emptyList()

    fun setCustomCategories(categories: List<CustomCategory>) {
        customCategoriesSnapshot = categories
            .filter { it.nome.trim().isNotEmpty() && !isBuiltInExpenseCategory(it.nome) }
            .distinctBy { it.nome.trim().lowercase(PT_BR) }
    }

    fun customCategories(): List<CustomCategory> = customCategoriesSnapshot

    fun isBuiltInExpenseCategory(raw: String): Boolean {
        val clean = raw.trim()
        return builtInExpenseCategories.any { it.equals(clean, ignoreCase = true) }
    }

    val expenseCategories: List<String>
        get() = builtInExpenseCategories + customCategoriesSnapshot.map { it.nome }

    val displayOrder: List<String>
        get() = builtInDisplayOrder + customCategoriesSnapshot.map { it.nome }

    val paymentMethods = listOf("Pix", "Crédito", "Débito", "Dinheiro")

    val incomeCategories = listOf(
        "Salário",
        "Benefício",
        "Renda Extra",
        "Freelance",
        "Bônus",
        "Reembolso",
        "Outros"
    )

    fun normalizeIncomeCategory(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "Salário"
        return when (clean.lowercase(PT_BR)) {
            "salário", "salario" -> "Salário"
            "benefício", "beneficio", "vale", "va", "vr", "vale-alimentação", "vale-refeição", "vale-alimentacao", "vale-refeicao" -> "Benefício"
            "renda extra", "extra" -> "Renda Extra"
            "freelance", "freela" -> "Freelance"
            "bônus", "bonus", "13º", "13o", "décimo terceiro", "decimo terceiro" -> "Bônus"
            "reembolso" -> "Reembolso"
            "outros", "outras" -> "Outros"
            else -> incomeCategories.firstOrNull { it.equals(clean, ignoreCase = true) } ?: clean
        }
    }

    fun isSalaryIncome(tx: TransactionItem): Boolean {
        if (tx.tipo != TransactionType.INCOME) return false
        if (tx.id.startsWith("sal-")) return true
        val cat = tx.categoria.trim()
        return cat.equals("Salário", ignoreCase = true) || cat.equals("Salario", ignoreCase = true)
    }

    fun normalizeCategory(raw: String): String {
        val clean = raw.trim()
        if (clean.isEmpty()) return "Outros"
        return when (clean.lowercase(PT_BR)) {
            "moradia", "moradia & casa" -> "Moradia"
            "alimentação", "alimentacao", "supermercado", "restaurantes & cafés", "restaurantes & cafes" -> "Alimentação"
            "transporte" -> "Transporte"
            "saúde", "saude", "saúde & farmácia", "saude & farmacia" -> "Saúde"
            "academia" -> "Academia"
            "trabalho" -> "Trabalho"
            "educação", "educacao" -> "Educação"
            "lazer e assinaturas", "assinaturas", "lazer & entretenimento" -> "Lazer e Assinaturas"
            "café", "cafe", "cafeteria" -> "Café"
            "jogos", "jogo", "games", "game" -> "Jogos"
            "compras e pessoal", "compras & vestuário", "compras & vestuario", "compras & lazer", "cuidados pessoais", "presentes & doações", "presentes & doacoes" -> "Compras e Pessoal"
            "outros", "outras" -> "Outros"
            else -> builtInExpenseCategories.firstOrNull { it.equals(clean, ignoreCase = true) }
                ?: customCategoriesSnapshot.firstOrNull { it.nome.equals(clean, ignoreCase = true) }?.nome
                ?: "Outros"
        }
    }

    fun layerOf(categoria: String): CategoryLayer {
        val clean = categoria.trim()
        customCategoriesSnapshot.firstOrNull { it.nome.equals(clean, ignoreCase = true) }?.let { custom ->
            return if (custom.layer == CategoryLayer.ESSENTIAL) CategoryLayer.ESSENTIAL else CategoryLayer.FLEXIBLE
        }
        return when (normalizeCategory(categoria)) {
            "Moradia", "Educação" -> CategoryLayer.FIXED
            "Alimentação", "Transporte", "Saúde", "Academia", "Trabalho" -> CategoryLayer.ESSENTIAL
            else -> CategoryLayer.FLEXIBLE
        }
    }

    fun categoryKeyOf(categoria: String, comoContaFixa: Boolean = false): CategoryKey {
        val clean = categoria.trim()
        customCategoriesSnapshot.firstOrNull { it.nome.equals(clean, ignoreCase = true) }?.let { custom ->
            return custom.iconKey
        }
        if (clean.equals("Metas e Acordos", ignoreCase = true) || clean.equals("Meta", ignoreCase = true)) {
            return CategoryKey.META
        }
        if (clean.equals("Receita", ignoreCase = true) ||
            clean.equals("Salário", ignoreCase = true) ||
            clean.equals("Salario", ignoreCase = true) ||
            clean.equals("Benefício", ignoreCase = true) ||
            clean.equals("Beneficio", ignoreCase = true) ||
            clean.equals("Renda Extra", ignoreCase = true) ||
            clean.equals("Freelance", ignoreCase = true) ||
            clean.equals("Bônus", ignoreCase = true) ||
            clean.equals("Reembolso", ignoreCase = true)
        ) {
            return CategoryKey.RECEITA
        }
        val norm = normalizeCategory(clean)
        if (comoContaFixa && norm == "Lazer e Assinaturas") {
            return CategoryKey.ASSINATURAS_FIXAS
        }
        return when (norm) {
            "Moradia" -> CategoryKey.MORADIA
            "Alimentação" -> CategoryKey.ALIMENTACAO
            "Transporte" -> CategoryKey.TRANSPORTE
            "Saúde" -> CategoryKey.SAUDE
            "Academia" -> CategoryKey.ACADEMIA
            "Trabalho" -> CategoryKey.TRABALHO
            "Educação" -> CategoryKey.EDUCACAO
            "Lazer e Assinaturas" -> CategoryKey.LAZER
            "Café" -> CategoryKey.CAFE
            "Jogos" -> CategoryKey.JOGOS
            "Compras e Pessoal" -> CategoryKey.COMPRAS
            else -> CategoryKey.OUTROS
        }
    }

    fun suggestCategory(nome: String): String? {
        val normalized = stripAccentsLower(nome)
        if (normalized.isEmpty()) return null
        return suggestionRules.firstOrNull { (_, regex) -> regex.containsMatchIn(normalized) }?.first
    }
}