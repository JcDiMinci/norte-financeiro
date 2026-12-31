package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.AppSettings
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.DistribuicaoMes
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.YearMonth

fun calcularDistribuicaoMensal(
    anoMes: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hojeYm: YearMonth = YearMonth.now()
): DistribuicaoMes {
    val rendaTotal = baseIncomeOf(state, txsDoMes, mesAtual = anoMes, hojeYm = hojeYm)
    val contasFixas = activeFixedBillsOf(anoMes, state, txsDoMes, hojeYm)
        .fold(MoneyUtil.ZERO) { acc, bill -> acc + bill.valor }
    val despesasVariaveisRealizadas = MoneyUtil.fromCents(
        txsDoMes
            .filter { it.tipo == TransactionType.EXPENSE }
            .sumOf { signedCategoryExpenseCents(it) }
            .coerceAtLeast(0L)
    )
    return calcularDistribuicaoMensal(
        anoMes = anoMes,
        rendaTotal = rendaTotal,
        contasFixas = contasFixas,
        settings = state.settings,
        budgetAllocation = state.settings.budgetAllocation,
        despesasVariaveisRealizadas = despesasVariaveisRealizadas
    )
}

fun calcularDistribuicaoMensal(
    anoMes: YearMonth,
    rendaTotal: BigDecimal,
    contasFixas: BigDecimal,
    settings: AppSettings,
    budgetAllocation: CategoryBudgetAllocation? = settings.budgetAllocation,
    despesasVariaveisRealizadas: BigDecimal = MoneyUtil.ZERO
): DistribuicaoMes {
    val incomeCents = MoneyUtil.toCents(rendaTotal).coerceAtLeast(0L)
    val fixedCents = MoneyUtil.toCents(contasFixas).coerceAtLeast(0L)
    val disponivelCents = availableCents(incomeCents, fixedCents).coerceAtLeast(0L)
    val disponivel = MoneyUtil.fromCents(disponivelCents)

    val effectiveAllocation = when {
        budgetAllocation == null -> null
        budgetAllocation.isLegacy -> migrateAllocationFromPercentages(
            legacyPercentages = budgetAllocation.legacyPercentages ?: emptyMap(),
            legacyGoalsPercentage = budgetAllocation.legacyGoalsPercentage,
            incomeCents = incomeCents
        )
        else -> budgetAllocation
    }

    val variavel = when {
        rendaTotal.compareTo(MoneyUtil.ZERO) <= 0 -> MoneyUtil.ZERO
        effectiveAllocation != null && !effectiveAllocation.isEmpty -> {
            val variablePlannedCents = effectiveAllocation.items
                .values
                .sumOf { it.plannedCents.coerceAtLeast(0L) }
            MoneyUtil.fromCents(variablePlannedCents).min(disponivel)
        }
        else -> settings.tetoVariavel.max(MoneyUtil.ZERO).min(disponivel)
    }

    val variavelComprometida = if (rendaTotal.compareTo(MoneyUtil.ZERO) <= 0) {
        MoneyUtil.ZERO
    } else {
        variavel.max(despesasVariaveisRealizadas.max(MoneyUtil.ZERO)).min(disponivel)
    }

    val restanteAposVariavel = (disponivel - variavelComprometida).max(MoneyUtil.ZERO)
    val colchao = if (settings.isMesColchao(anoMes) && rendaTotal > MoneyUtil.ZERO) {
        settings.colchaoValor.max(MoneyUtil.ZERO).min(restanteAposVariavel)
    } else {
        MoneyUtil.ZERO
    }

    val restanteAposVariavelEColchao = (restanteAposVariavel - colchao).max(MoneyUtil.ZERO)
    val aporte = when {
        rendaTotal.compareTo(MoneyUtil.ZERO) <= 0 -> MoneyUtil.ZERO
        effectiveAllocation != null && !effectiveAllocation.isEmpty -> {
            MoneyUtil.fromCents(effectiveAllocation.goalCents.coerceAtLeast(0L))
                .min(restanteAposVariavelEColchao)
        }
        else -> restanteAposVariavelEColchao
    }
    val sugestao01 = if (settings.mensalUnico) {
        aporte.setScale(2, RoundingMode.HALF_UP)
    } else {
        aporte.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP)
    }
    val sugestao15 = if (settings.mensalUnico) {
        MoneyUtil.ZERO
    } else {
        aporte - sugestao01
    }

    return DistribuicaoMes(
        contasFixas = contasFixas.max(MoneyUtil.ZERO).setScale(2, RoundingMode.HALF_UP),
        orcamentoVariavel = variavel.setScale(2, RoundingMode.HALF_UP),
        colchaoPosFerias = colchao.setScale(2, RoundingMode.HALF_UP),
        aportePrincipal = aporte.setScale(2, RoundingMode.HALF_UP),
        sugestaoDia01 = sugestao01,
        sugestaoDia15 = sugestao15
    )
}
