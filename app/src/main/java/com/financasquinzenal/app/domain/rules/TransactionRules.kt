package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CreditEntryType
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.math.BigInteger
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import java.util.UUID

/**
 * Calcula o mês de competência da fatura de cartão de crédito (DEC-02 — Opções 1A e 2A):
 * - Opção 1A: em meses mais curtos, ajusta o dia de fechamento para o último dia válido do mês
 *   (`minOf(diaFechamento, ymCompra.lengthOfMonth())`). Compras no dia do fechamento ou após
 *   transitam para o ciclo seguinte.
 * - Opção 2A: quando [diaVencimento] é informado e `diaFechamento > diaVencimento`
 *   (ex.: fecha dia 25, vence dia 05 do mês seguinte), retorna o mês de **vencimento**
 *   (`ymFechamento.plusMonths(1)`).
 */
fun calcularFaturaSugerida(
    dataCompra: LocalDate,
    diaFechamento: Int,
    diaVencimento: Int? = null
): YearMonth {
    val fechamentoRaw = diaFechamento.coerceIn(1, 31)
    val ymCompra = YearMonth.from(dataCompra)
    val fechamentoEfetivo = fechamentoRaw.coerceAtMost(ymCompra.lengthOfMonth())
    val ymFechamento = if (dataCompra.dayOfMonth >= fechamentoEfetivo) {
        ymCompra.plusMonths(1)
    } else {
        ymCompra
    }
    val vencimentoRaw = diaVencimento?.coerceIn(1, 31)
    return if (vencimentoRaw != null && fechamentoRaw > vencimentoRaw) {
        ymFechamento.plusMonths(1)
    } else {
        ymFechamento
    }
}

/**
 * Normaliza forma de pagamento removendo acentos apenas para detecção de crédito.
 */
fun isCreditPaymentMethod(formaPagamento: String): Boolean {
    val clean = formaPagamento.trim()
    return clean.equals("Crédito", ignoreCase = true) || clean.equals("Credito", ignoreCase = true)
}

/**
 * Status inicial padrão de um novo lançamento (FIN-06):
 * - Novas despesas no Crédito iniciam como [PaymentStatus.PENDING] ("Na fatura"),
 *   evitando abater o saldo realizado antes do pagamento da fatura.
 * - Demais lançamentos (Pix, Débito, Dinheiro, Receitas) iniciam como [PaymentStatus.PAID_OR_RECEIVED].
 */
fun defaultPaymentStatusFor(
    tipo: TransactionType,
    formaPagamento: String
): PaymentStatus = if (
    tipo == TransactionType.EXPENSE &&
    isCreditPaymentMethod(formaPagamento)
) {
    PaymentStatus.PENDING
} else {
    PaymentStatus.PAID_OR_RECEIVED
}

data class InstallmentPlan(
    val totalParcelas: Int,
    val baseValor: BigDecimal,
    val lastValor: BigDecimal,
    val hasDifferentLastInstallment: Boolean,
    val valores: List<BigDecimal>
)

/**
 * Multiplica o valor de cada parcela pela quantidade de parcelas usando [BigInteger] para evitar overflow de [Long].
 */
fun calculateInstallmentTotalCentsSafe(
    perInstallmentCents: Long,
    totalParcelas: Int
): Long {
    val safeCents = perInstallmentCents.coerceAtLeast(0L)
    val safeCount = totalParcelas.coerceAtLeast(1)
    return BigInteger.valueOf(safeCents)
        .multiply(BigInteger.valueOf(safeCount.toLong()))
        .min(BigInteger.valueOf(Long.MAX_VALUE))
        .longValueExact()
}

/**
 * Divide [valorTotal] em [totalParcelas] parcelas exatas em centavos (base truncada + resto na última parcela),
 * garantindo que a soma das parcelas seja exatamente igual a [valorTotal].
 */
fun calcularPlanoParcelamento(
    valorTotal: BigDecimal,
    totalParcelas: Int
): InstallmentPlan {
    val n = totalParcelas.coerceAtLeast(1)
    val totalCents = MoneyUtil.toCents(valorTotal).coerceAtLeast(0L)
    val baseCents = totalCents / n
    val remainderCents = totalCents - (baseCents * n)
    val lastCents = baseCents + remainderCents
    val baseBd = MoneyUtil.fromCents(baseCents)
    val lastBd = MoneyUtil.fromCents(lastCents)
    val valores = List(n) { idx -> if (idx == n - 1) lastBd else baseBd }
    return InstallmentPlan(
        totalParcelas = n,
        baseValor = baseBd,
        lastValor = lastBd,
        hasDifferentLastInstallment = n > 1 && lastCents != baseCents,
        valores = valores
    )
}

fun formatarResumoParcelamento(
    valorTotal: BigDecimal,
    totalParcelas: Int,
    primeiraFatura: YearMonth
): String {
    val plan = calcularPlanoParcelamento(valorTotal, totalParcelas)
    val inicioStr = MoneyUtil.formatMesExtenso(primeiraFatura)
    return if (plan.hasDifferentLastInstallment) {
        "${plan.totalParcelas - 1}x de ${MoneyUtil.formatBrl(plan.baseValor)} + 1x de ${MoneyUtil.formatBrl(plan.lastValor)} a partir de $inicioStr"
    } else {
        "${plan.totalParcelas}x de ${MoneyUtil.formatBrl(plan.baseValor)} a partir de $inicioStr"
    }
}

fun gerarParcelasCredito(
    nome: String,
    valorTotal: BigDecimal,
    categoria: String,
    dataCompra: LocalDate,
    formaPagamento: String,
    primeiraParcelaStatus: PaymentStatus,
    primeiraFatura: YearMonth,
    faturaDia: Int,
    totalParcelas: Int,
    groupId: String = UUID.randomUUID().toString(),
    idProvider: (Int) -> String = { UUID.randomUUID().toString() },
    cardId: String = "",
    observacao: String = ""
): List<TransactionItem> {
    val nomeTrim = nome.trim()
    val plan = calcularPlanoParcelamento(valorTotal, totalParcelas)
    return plan.valores.mapIndexed { idx, parcelValor ->
        val ymParc = primeiraFatura.plusMonths(idx.toLong())
        TransactionItem(
            id = idProvider(idx),
            tipo = TransactionType.EXPENSE,
            nome = "$nomeTrim (${idx + 1}/${plan.totalParcelas})",
            valor = parcelValor,
            categoria = categoria,
            dataIso = dataCompra.toString(),
            formaPagamento = formaPagamento,
            status = if (idx == 0) primeiraParcelaStatus else PaymentStatus.PENDING,
            faturaYm = ymParc.toString(),
            faturaDia = faturaDia,
            installmentGroupId = groupId,
            cardId = cardId,
            observacao = observacao.trim()
        )
    }
}

const val BALANCE_ADJUSTMENT_ID_PREFIX = "adj-bal-"

data class QuickLaunchTemplate(
    val nome: String,
    val categoria: String,
    val formaPagamento: String,
    val tipo: TransactionType,
    val count: Int,
    val lastDateIso: String,
    val cardId: String = ""
)

fun suggestFrequentTemplates(
    transactions: List<TransactionItem>,
    tipo: TransactionType,
    limit: Int = 5
): List<QuickLaunchTemplate> {
    if (limit <= 0) return emptyList()
    val ptBr = Locale.forLanguageTag("pt-BR")

    return transactions
        .asSequence()
        .filter { tx ->
            tx.tipo == tipo &&
                tx.nome.trim().isNotEmpty() &&
                tx.installmentGroupId.isBlank() &&
                !tx.id.startsWith("sal-") &&
                !tx.id.startsWith("rollover-") &&
                !tx.id.startsWith("adv-fixed-") &&
                !tx.id.startsWith(BALANCE_ADJUSTMENT_ID_PREFIX) &&
                (!tx.isCredit() || tx.creditEntryType == CreditEntryType.PURCHASE)
        }
        .groupBy { tx -> tx.nome.trim().lowercase(ptBr) }
        .values
        .map { items ->
            val latest = items.maxWith(compareBy<TransactionItem> { it.dataIso }.thenBy { it.id })
            val normalizedCategory = if (tipo == TransactionType.INCOME) {
                CategoryCatalog.normalizeIncomeCategory(latest.categoria)
            } else {
                CategoryCatalog.normalizeCategory(latest.categoria)
            }
            val safePayment = if (tipo == TransactionType.INCOME && isCreditPaymentMethod(latest.formaPagamento)) {
                "Pix"
            } else {
                latest.formaPagamento.ifBlank { "Pix" }
            }
            QuickLaunchTemplate(
                nome = latest.nome.trim(),
                categoria = normalizedCategory,
                formaPagamento = safePayment,
                tipo = tipo,
                count = items.size,
                lastDateIso = latest.dataIso,
                cardId = if (isCreditPaymentMethod(safePayment)) latest.cardId else ""
            )
        }
        .sortedWith(
            compareByDescending<QuickLaunchTemplate> { it.count }
                .thenByDescending { it.lastDateIso }
                .thenBy { it.nome.lowercase(ptBr) }
        )
        .take(limit)
}

fun resolveAdjustmentDate(
    mesAtual: YearMonth,
    referenceDate: LocalDate = LocalDate.now()
): LocalDate {
    val refYm = YearMonth.from(referenceDate)
    return when {
        refYm == mesAtual -> referenceDate
        mesAtual.isBefore(refYm) -> mesAtual.atEndOfMonth()
        else -> mesAtual.atDay(1)
    }
}

fun buildBalanceAdjustmentTransaction(
    currentRealizedBalance: BigDecimal,
    targetBankBalance: BigDecimal,
    mesAtual: YearMonth,
    referenceDate: LocalDate = LocalDate.now(),
    note: String = "",
    idProvider: () -> String = { "$BALANCE_ADJUSTMENT_ID_PREFIX${UUID.randomUUID()}" }
): TransactionItem? {
    val deltaCents = MoneyUtil.toCents(targetBankBalance) - MoneyUtil.toCents(currentRealizedBalance)
    if (deltaCents == 0L) return null

    val isPositiveDelta = deltaCents > 0L
    val amount = MoneyUtil.fromCents(kotlin.math.abs(deltaCents))
    val cleanNote = note.trim()
    val nome = if (cleanNote.isNotEmpty()) "Ajuste de saldo · $cleanNote" else "Ajuste de saldo"
    val dataIso = resolveAdjustmentDate(mesAtual, referenceDate).toString()

    return TransactionItem(
        id = idProvider(),
        tipo = if (isPositiveDelta) TransactionType.INCOME else TransactionType.EXPENSE,
        nome = nome,
        valor = amount,
        categoria = if (isPositiveDelta) "Extra" else "Outros",
        dataIso = dataIso,
        formaPagamento = "Pix",
        status = PaymentStatus.PAID_OR_RECEIVED,
        observacao = cleanNote
    )
}
