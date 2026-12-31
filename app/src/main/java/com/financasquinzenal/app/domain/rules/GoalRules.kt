package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.GoalItem
import com.financasquinzenal.app.domain.model.GoalLedgerItem
import com.financasquinzenal.app.domain.model.GoalProjection
import com.financasquinzenal.app.domain.model.GoalSummary
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

private const val MAX_PROJECTION_MONTHS = 1200

/**
 * Soma líquida assinada (aportes - resgates) das movimentações da meta, calculada em centavos via BigInteger.
 */
fun saldoLiquidoMeta(
    goalId: String,
    goalLedger: List<GoalLedgerItem>
): BigDecimal {
    var netCents = BigInteger.ZERO
    for (mov in goalLedger) {
        if (mov.goalId == goalId) {
            netCents = netCents.add(BigInteger.valueOf(MoneyUtil.toCents(mov.valor)))
        }
    }
    val clamped = netCents
        .max(BigInteger.valueOf(Long.MIN_VALUE))
        .min(BigInteger.valueOf(Long.MAX_VALUE))
        .longValueExact()
    return MoneyUtil.fromCents(clamped)
}

/**
 * Consolida separadamente Total Aportado, Total Retirado e Saldo Líquido da meta (FIN-07),
 * evitando misturar conceitos ou usar aritmética em Float/Double.
 */
fun calcularResumoMeta(
    goal: GoalItem,
    goalLedger: List<GoalLedgerItem>
): GoalSummary {
    var aportadoBi = BigInteger.ZERO
    var retiradoBi = BigInteger.ZERO
    for (mov in goalLedger) {
        if (mov.goalId != goal.id) continue
        val cents = MoneyUtil.toCents(mov.valor)
        if (cents > 0L) {
            aportadoBi = aportadoBi.add(BigInteger.valueOf(cents))
        } else if (cents < 0L) {
            retiradoBi = retiradoBi.add(BigInteger.valueOf(cents).abs())
        }
    }
    val liquidoBi = aportadoBi.subtract(retiradoBi)
    val disponivelBi = liquidoBi.max(BigInteger.ZERO)

    val metaCents = MoneyUtil.toCents(goal.metaValor).coerceAtLeast(0L)
    val metaBi = BigInteger.valueOf(metaCents)
    val faltanteBi = metaBi.subtract(disponivelBi).max(BigInteger.ZERO)
    val isConcluida = metaCents > 0L && disponivelBi >= metaBi
    val pct = if (metaCents > 0L) {
        disponivelBi
            .multiply(BigInteger.valueOf(100L))
            .divide(metaBi)
            .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
            .toInt()
    } else {
        0
    }

    fun BigInteger.toBrl(): BigDecimal = MoneyUtil.fromCents(
        this.max(BigInteger.valueOf(Long.MIN_VALUE))
            .min(BigInteger.valueOf(Long.MAX_VALUE))
            .longValueExact()
    )

    return GoalSummary(
        goalId = goal.id,
        totalAportado = aportadoBi.toBrl(),
        totalRetirado = retiradoBi.toBrl(),
        saldoLiquido = liquidoBi.toBrl(),
        saldoDisponivelResgate = disponivelBi.toBrl(),
        faltante = faltanteBi.toBrl(),
        percentualConcluido = pct,
        isConcluida = isConcluida
    )
}

/**
 * Validação de resgate conforme DEC-04 (Opção A):
 * bloqueia retiradas acima do saldo líquido disponível na meta, informando o máximo resgatável.
 * Retorna `null` quando o resgate é válido, ou a mensagem de erro para exibição.
 */
fun validarResgateMeta(
    valorResgate: BigDecimal,
    saldoDisponivelResgate: BigDecimal,
    hideValues: Boolean = false
): String? {
    val valor = valorResgate.setScale(2, RoundingMode.HALF_UP)
    val disponivel = saldoDisponivelResgate.max(MoneyUtil.ZERO).setScale(2, RoundingMode.HALF_UP)
    return when {
        valor <= MoneyUtil.ZERO -> "Informe um valor maior que R$ 0,00."
        disponivel <= MoneyUtil.ZERO -> "Esta meta não possui saldo disponível para resgate."
        valor > disponivel -> "Resgate acima do saldo disponível. Máximo: ${MoneyUtil.formatBrl(disponivel, hideValues)}."
        else -> null
    }
}

fun calcularProjecaoMeta(
    goal: GoalItem,
    goalLedger: List<GoalLedgerItem>,
    aporteMensalPlanejadoFallback: BigDecimal,
    aporteExtraSimulado: BigDecimal = MoneyUtil.ZERO,
    hoje: LocalDate = LocalDate.now()
): GoalProjection {
    val resumo = calcularResumoMeta(goal, goalLedger)
    val guardadoBase = resumo.saldoDisponivelResgate
    val guardadoComSimulacao = (guardadoBase + aporteExtraSimulado.max(MoneyUtil.ZERO))
        .max(MoneyUtil.ZERO)
        .setScale(2, RoundingMode.HALF_UP)
    val metaAlvo = goal.metaValor.max(MoneyUtil.ZERO).setScale(2, RoundingMode.HALF_UP)

    if (metaAlvo <= MoneyUtil.ZERO) {
        return GoalProjection(
            goalId = goal.id,
            guardado = guardadoComSimulacao,
            faltante = MoneyUtil.ZERO,
            ritmoMensalEstimado = MoneyUtil.ZERO,
            mesesRestantes = null,
            dataEstimadaYm = null,
            isConcluida = false,
            baseadoEmHistorico = false
        )
    }

    val faltante = (metaAlvo - guardadoComSimulacao).max(MoneyUtil.ZERO).setScale(2, RoundingMode.HALF_UP)

    if (faltante <= MoneyUtil.ZERO) {
        return GoalProjection(
            goalId = goal.id,
            guardado = guardadoComSimulacao,
            faltante = MoneyUtil.ZERO,
            ritmoMensalEstimado = MoneyUtil.ZERO,
            mesesRestantes = 0,
            dataEstimadaYm = YearMonth.from(hoje),
            isConcluida = true,
            baseadoEmHistorico = true
        )
    }

    val movsGoal = goalLedger.filter { it.goalId == goal.id && !it.isInitialBalance() }
    val limiteJanela = hoje.minusDays(90)
    // Ignora saldo inicial prévio, lançamentos anteriores à janela de 90 dias e datas futuras (> hoje)
    val movsRecentes = movsGoal.filter { mov ->
        runCatching { LocalDate.parse(mov.dataIso.trim().take(10)) }
            .getOrNull()
            ?.let { !it.isBefore(limiteJanela) && !it.isAfter(hoje) } == true
    }
    val somaLiquidaRecente = movsRecentes
        .fold(MoneyUtil.ZERO) { acc, m -> acc + m.valor }
        .setScale(2, RoundingMode.HALF_UP)

    val fallbackRitmo = aporteMensalPlanejadoFallback.max(MoneyUtil.ZERO).setScale(2, RoundingMode.HALF_UP)
    val (ritmoMensal, usaHistorico) = if (somaLiquidaRecente > MoneyUtil.ZERO) {
        val datasValidas = movsRecentes
            .mapNotNull { runCatching { LocalDate.parse(it.dataIso.trim().take(10)) }.getOrNull() }
        val primeiraData = datasValidas.minOrNull() ?: hoje
        val mesesDistintosComAporte = movsRecentes
            .filter { it.valor > MoneyUtil.ZERO }
            .mapNotNull { runCatching { YearMonth.from(LocalDate.parse(it.dataIso.trim().take(10))) }.getOrNull() }
            .distinct()
            .size
        val diasBrutos = ChronoUnit.DAYS.between(primeiraData, hoje)
        val diasPorCiclos = if (mesesDistintosComAporte >= 2) mesesDistintosComAporte * 30L else 30L
        val diasEfetivos = maxOf(diasBrutos, diasPorCiclos).coerceIn(30L, 90L)
        val mesesJanela = BigDecimal.valueOf(diasEfetivos)
            .divide(BigDecimal.valueOf(30L), 6, RoundingMode.HALF_UP)
        val media = somaLiquidaRecente.divide(mesesJanela, 2, RoundingMode.HALF_UP)
        if (media > MoneyUtil.ZERO) {
            Pair(media, true)
        } else if (fallbackRitmo > MoneyUtil.ZERO) {
            Pair(fallbackRitmo, false)
        } else {
            Pair(MoneyUtil.ZERO, true)
        }
    } else {
        Pair(fallbackRitmo, false)
    }

    if (ritmoMensal <= MoneyUtil.ZERO) {
        return GoalProjection(
            goalId = goal.id,
            guardado = guardadoComSimulacao,
            faltante = faltante,
            ritmoMensalEstimado = MoneyUtil.ZERO,
            mesesRestantes = null,
            dataEstimadaYm = null,
            isConcluida = false,
            baseadoEmHistorico = usaHistorico
        )
    }

    val maxMonthsBd = BigDecimal.valueOf(MAX_PROJECTION_MONTHS.toLong())
    val mesesBruto = faltante.divide(ritmoMensal, 0, RoundingMode.CEILING)
    val isTruncado = mesesBruto > maxMonthsBd
    val mesesNecessarios = mesesBruto
        .min(maxMonthsBd)
        .toInt()
        .coerceAtLeast(1)
    val ymEstimado = YearMonth.from(hoje).plusMonths(mesesNecessarios.toLong())

    return GoalProjection(
        goalId = goal.id,
        guardado = guardadoComSimulacao,
        faltante = faltante,
        ritmoMensalEstimado = ritmoMensal,
        mesesRestantes = mesesNecessarios,
        dataEstimadaYm = ymEstimado,
        isConcluida = false,
        baseadoEmHistorico = usaHistorico,
        isPrazoTruncado = isTruncado
    )
}