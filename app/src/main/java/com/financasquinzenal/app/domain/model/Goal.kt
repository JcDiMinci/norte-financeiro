package com.financasquinzenal.app.domain.model

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class GoalItem(
    val id: String,
    val nome: String,
    val metaValor: BigDecimal,
    val isDivida: Boolean
)

data class GoalLedgerItem(
    val id: String,
    val goalId: String,
    val valor: BigDecimal, // positivo = aporte, negativo = resgate
    val dataIso: String,
    val observacao: String
) {
    fun isInitialBalance(): Boolean =
        observacao.trim().equals("Saldo inicial", ignoreCase = true)
}

data class GoalSummary(
    val goalId: String,
    val totalAportado: BigDecimal,
    val totalRetirado: BigDecimal,
    val saldoLiquido: BigDecimal,
    val saldoDisponivelResgate: BigDecimal,
    val faltante: BigDecimal,
    val percentualConcluido: Int,
    val isConcluida: Boolean
)

data class GoalProjection(
    val goalId: String,
    val guardado: BigDecimal,
    val faltante: BigDecimal,
    val ritmoMensalEstimado: BigDecimal,
    val mesesRestantes: Int?,
    val dataEstimadaYm: YearMonth?,
    val isConcluida: Boolean,
    val baseadoEmHistorico: Boolean,
    val isPrazoTruncado: Boolean = false
) {
    fun formatResumo(hoje: LocalDate = LocalDate.now(), isDivida: Boolean = false): String {
        if (isConcluida) return if (isDivida) "Acordo quitado" else "Meta concluída"
        val meses = mesesRestantes ?: return if (faltante.compareTo(BigDecimal.ZERO) <= 0) {
            "Defina um valor-alvo para a meta"
        } else {
            "Sem ritmo de aporte definido"
        }
        if (isPrazoTruncado) {
            return "Previsão: acima de 100 anos (ritmo atual muito baixo)"
        }
        val ym = dataEstimadaYm ?: YearMonth.from(hoje).plusMonths(meses.toLong())
        val ptBr = Locale.forLanguageTag("pt-BR")
        val mesNome = ym.month.getDisplayName(TextStyle.SHORT, ptBr)
            .replace(".", "")
            .replaceFirstChar { it.uppercase(ptBr) }
        val prazoTxt = if (meses == 1) "1 mês" else "$meses meses"
        return "Previsão: $mesNome/${ym.year} (~$prazoTxt)"
    }
}
