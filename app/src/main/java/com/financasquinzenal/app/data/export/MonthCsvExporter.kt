package com.financasquinzenal.app.data.export

import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CreditEntryType
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.rules.activeFixedBillsOf
import com.financasquinzenal.app.domain.rules.activeFixedIncomesOf
import com.financasquinzenal.app.domain.rules.effectiveCreditCardsOf
import com.financasquinzenal.app.domain.rules.effectiveFixedBillDueDay
import com.financasquinzenal.app.domain.rules.isCreditPaymentMethod
import com.financasquinzenal.app.domain.rules.resolveCreditCardFor
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.time.YearMonth

private val PURE_NEGATIVE_NUMBER_REGEX = Regex("^-\\d+(?:\\.\\d{3})*(?:,\\d+)?$")
private val FORMULA_TRIGGER_CHARS = setOf('=', '+', '-', '@', '|', '\t', '\r')
private val ZERO_WIDTH_OR_IGNORABLE_CHARS = setOf(
    '\uFEFF',
    '\u200B',
    '\u200C',
    '\u200D',
    '\u2060'
)
private const val CRLF = "\r\n"

private fun Char.isIgnorablePrefixForCsv(): Boolean =
    isWhitespace() || this in ZERO_WIDTH_OR_IGNORABLE_CHARS

private fun sanitizeSingleLineFormula(line: String): String {
    if (line.isEmpty()) return line
    if (PURE_NEGATIVE_NUMBER_REGEX.matches(line)) return line
    val firstChar = line[0]
    val trimmedStart = line.trimStart { it.isIgnorablePrefixForCsv() }
    val firstMeaningful = trimmedStart.firstOrNull()
    val isDangerous = firstChar in FORMULA_TRIGGER_CHARS ||
            (firstMeaningful != null &&
                    firstMeaningful in FORMULA_TRIGGER_CHARS &&
                    !PURE_NEGATIVE_NUMBER_REGEX.matches(trimmedStart))
    return if (isDangerous) "'$line" else line
}

internal fun sanitizeCsvFormula(value: String): String {
    if (value.isEmpty()) return value
    if (!value.contains('\n') && !value.contains('\r')) {
        return sanitizeSingleLineFormula(value)
    }
    if (value.startsWith('\r') && !value.contains('\n') && value.indexOf('\r', startIndex = 1) == -1) {
        return sanitizeSingleLineFormula(value)
    }
    val sb = StringBuilder(value.length + 8)
    var segStart = 0
    var i = 0
    while (i < value.length) {
        val ch = value[i]
        if (ch == '\r' || ch == '\n') {
            sb.append(sanitizeSingleLineFormula(value.substring(segStart, i)))
            if (ch == '\r' && i + 1 < value.length && value[i + 1] == '\n') {
                sb.append("\r\n")
                i += 2
            } else {
                sb.append(ch)
                i += 1
            }
            segStart = i
        } else {
            i += 1
        }
    }
    sb.append(sanitizeSingleLineFormula(value.substring(segStart)))
    return sb.toString()
}

internal fun escapeCsvField(value: String): String {
    val safeValue = sanitizeCsvFormula(value)
    val needsQuotes = safeValue.contains(';') ||
            safeValue.contains('"') ||
            safeValue.contains('\n') ||
            safeValue.contains('\r')
    return if (needsQuotes) {
        "\"${safeValue.replace("\"", "\"\"")}\""
    } else {
        safeValue
    }
}

fun buildMonthCsv(
    anoMes: YearMonth,
    state: FinanceUiState,
    hojeYm: YearMonth = YearMonth.now()
): String {
    val ym = anoMes.toString()
    val txsDoMes = state.transactions
        .filter { it.effectiveYearMonth() == anoMes }
        .sortedWith(compareBy({ it.dataIso }, { it.nome }, { it.id }))

    val hasMultipleCards = effectiveCreditCardsOf(state).size > 1
    val hasAnyObservacao = txsDoMes.any { it.observacao.isNotBlank() }
    val activeFixedBills = activeFixedBillsOf(anoMes, state, txsDoMes, hojeYm)
        .sortedWith(compareBy({ effectiveFixedBillDueDay(it, state) }, { it.nome }, { it.id }))
    val activeFixedIncomes = activeFixedIncomesOf(anoMes, state, txsDoMes, hojeYm)
        .sortedWith(compareBy({ it.diaRecebimento }, { it.nome }, { it.id }))

    val sb = StringBuilder()
    sb.append('\uFEFF')
    if (hasAnyObservacao) {
        sb.append("Tipo;Nome;Categoria;Data/Dia;FormaPagamento;Status;ValorLiquido;Valor;Observacao").append(CRLF)
    } else {
        sb.append("Tipo;Nome;Categoria;Data/Dia;FormaPagamento;Status;ValorLiquido;Valor").append(CRLF)
    }

    activeFixedIncomes.forEach { inc ->
        val recebida = if (state.receivedFixedIncomeKeys.contains("$ym|${inc.id}")) "Recebida" else "A receber"
        val valFmt = MoneyUtil.formatNumericOnly(inc.valor)
        val cols = buildList {
            add("Receita Fixa")
            add(inc.nome)
            add(CategoryCatalog.normalizeIncomeCategory(inc.categoria))
            add("Dia ${inc.diaRecebimento}")
            add(inc.formaRecebimento)
            add(recebida)
            add(valFmt)
            add(valFmt)
            if (hasAnyObservacao) add("")
        }
        sb.append(cols.joinToString(";") { escapeCsvField(it) }).append(CRLF)
    }

    activeFixedBills.forEach { b ->
        val isCredit = isCreditPaymentMethod(b.formaPagamento)
        val isPaid = state.paidFixedKeys.contains("$ym|${b.id}")
        val statusLabel = when {
            isCredit && isPaid -> "Fatura paga"
            isCredit -> "Na fatura"
            isPaid -> "Paga"
            else -> "Pendente"
        }
        val dayLabel = if (isCredit) {
            "Fatura (dia ${effectiveFixedBillDueDay(b, state)})"
        } else {
            "Dia ${b.diaVencimento}"
        }
        val signedVal = MoneyUtil.formatNumericOnly(b.valor.negate())
        val absVal = MoneyUtil.formatNumericOnly(b.valor)
        val formaLabel = if (hasMultipleCards && isCredit) {
            "Crédito (${resolveCreditCardFor(b.cardId, state).nome})"
        } else {
            b.formaPagamento
        }
        val cols = buildList {
            add("Conta Fixa")
            add(b.nome)
            add(CategoryCatalog.normalizeCategory(b.categoria))
            add(dayLabel)
            add(formaLabel)
            add(statusLabel)
            add(signedVal)
            add(absVal)
            if (hasAnyObservacao) add("")
        }
        sb.append(cols.joinToString(";") { escapeCsvField(it) }).append(CRLF)
    }

    txsDoMes.forEach { t ->
        val refLabel = if (t.isCredit() && t.faturaYm.isNotBlank()) {
            val resolvedCardDue = resolveCreditCardFor(t.cardId, state).diaVencimento
            val resolvedDue = if (t.status == PaymentStatus.PENDING) {
                resolvedCardDue
            } else {
                t.faturaDia.takeIf { it > 0 } ?: resolvedCardDue
            }
            "${t.dataIso} [Fatura ${t.faturaYm} (venc. dia $resolvedDue)]"
        } else {
            t.dataIso
        }
        val categoriaNorm = if (t.tipo == TransactionType.EXPENSE) {
            CategoryCatalog.normalizeCategory(t.categoria)
        } else {
            t.categoria
        }
        val tipoLabel = when {
            t.tipo == TransactionType.INCOME -> t.tipo.label
            !t.isCredit() -> t.tipo.label
            t.creditEntryType == CreditEntryType.REFUND -> "Estorno Crédito"
            t.creditEntryType == CreditEntryType.ADVANCE -> "Adiantamento Fatura"
            t.creditEntryType == CreditEntryType.CARRYOVER -> "Saldo Restante Fatura"
            t.creditEntryType == CreditEntryType.CHARGE -> "Encargos Fatura"
            else -> t.tipo.label
        }
        val signedAmount = when {
            t.tipo == TransactionType.INCOME -> t.valor
            t.isCredit() && (t.creditEntryType == CreditEntryType.REFUND || t.creditEntryType == CreditEntryType.ADVANCE) -> t.valor
            else -> t.valor.negate()
        }
        val formaLabel = if (hasMultipleCards && t.isCredit()) {
            "Crédito (${resolveCreditCardFor(t.cardId, state).nome})"
        } else {
            t.formaPagamento
        }
        val cols = buildList {
            add(tipoLabel)
            add(t.nome)
            add(categoriaNorm)
            add(refLabel)
            add(formaLabel)
            add(t.status.labelFor(t.tipo))
            add(MoneyUtil.formatNumericOnly(signedAmount))
            add(MoneyUtil.formatNumericOnly(t.valor))
            if (hasAnyObservacao) add(t.observacao.trim())
        }
        sb.append(cols.joinToString(";") { escapeCsvField(it) }).append(CRLF)
    }

    return sb.toString()
}
