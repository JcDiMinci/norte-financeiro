package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CreditCard
import com.financasquinzenal.app.domain.model.CreditEntryType
import com.financasquinzenal.app.domain.model.CreditPaymentKind
import com.financasquinzenal.app.domain.model.DEFAULT_CREDIT_CARD_ID
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.PaymentStatus
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.math.BigInteger
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

/**
 * Retorna os cartões cadastrados ordenados por ativos primeiro, padrão primeiro e nome.
 * Permite lista vazia (0 cartões) — nunca fabrica um cartão fantasma.
 */
fun effectiveCreditCardsOf(state: FinanceUiState): List<CreditCard> =
    state.creditCards.sortedWith(
        compareBy<CreditCard> { it.isArchived }
            .thenByDescending { it.isDefault }
            .thenBy { it.nome.lowercase() }
    )

fun activeCreditCardsOf(state: FinanceUiState): List<CreditCard> =
    effectiveCreditCardsOf(state).filterNot { it.isArchived }

fun archivedCreditCardsOf(state: FinanceUiState): List<CreditCard> =
    effectiveCreditCardsOf(state).filter { it.isArchived }

fun defaultCreditCardOf(state: FinanceUiState): CreditCard? {
    val active = activeCreditCardsOf(state)
    return active.firstOrNull { it.isDefault } ?: active.firstOrNull()
}

fun resolveCreditCardFor(cardId: String, state: FinanceUiState): CreditCard {
    val cleanId = cardId.trim()
    val allCards = effectiveCreditCardsOf(state)
    if (cleanId.isNotEmpty()) {
        allCards.firstOrNull { it.id == cleanId }?.let { return it }
    }
    defaultCreditCardOf(state)?.let { return it }
    allCards.firstOrNull()?.let { return it }
    return CreditCard(
        id = DEFAULT_CREDIT_CARD_ID,
        nome = "Cartão Principal",
        diaFechamento = state.settings.diaFechamentoCartao.coerceIn(1, 31),
        diaVencimento = state.settings.diaVencimentoCartao.coerceIn(1, 31),
        isDefault = true
    )
}

fun canDeleteCreditCard(cardId: String, state: FinanceUiState): Boolean {
    val cleanId = cardId.trim()
    if (cleanId.isEmpty() || state.creditCards.none { it.id == cleanId }) return false
    val isOnlyCard = state.creditCards.size == 1
    val hasLinkedTx = state.transactions.any { tx ->
        tx.cardId == cleanId || (isOnlyCard && tx.isCredit() && tx.cardId.isBlank())
    }
    if (hasLinkedTx) return false
    val hasLinkedBill = state.fixedBills.any { bill ->
        bill.cardId == cleanId || (isOnlyCard && isCreditPaymentMethod(bill.formaPagamento) && bill.cardId.isBlank())
    }
    if (hasLinkedBill) return false
    val hasLinkedPayment = state.creditInvoicePayments.any { it.cardId == cleanId }
    return !hasLinkedPayment
}

data class ArchiveCardResult(
    val canArchive: Boolean,
    val reason: String? = null
)

fun evaluateArchiveCreditCard(
    cardId: String,
    state: FinanceUiState,
    today: LocalDate = LocalDate.now()
): ArchiveCardResult {
    val card = state.creditCards.firstOrNull { it.id == cardId }
        ?: return ArchiveCardResult(false, "Cartão não encontrado.")
    if (card.isArchived) {
        return ArchiveCardResult(false, "Este cartão já está arquivado.")
    }
    val hasPendingTx = state.transactions.any { tx ->
        tx.tipo == TransactionType.EXPENSE &&
            tx.isCredit() &&
            tx.status == PaymentStatus.PENDING &&
            resolveCreditCardFor(tx.cardId, state).id == cardId
    }
    if (hasPendingTx) {
        return ArchiveCardResult(
            false,
            "Este cartão ainda possui lançamentos ou parcelas pendentes. Quite ou antecipe antes de arquivar."
        )
    }
    val ymAtual = YearMonth.from(today)
    val ymStr = ymAtual.toString()
    val txsDoMes = state.transactions.filter { it.effectiveYearMonth() == ymAtual }
    val hasPendingCreditBill = activeFixedBillsOf(ymAtual, state, txsDoMes, ymAtual).any { bill ->
        isCreditPaymentMethod(bill.formaPagamento) &&
            !state.paidFixedKeys.contains("$ymStr|${bill.id}") &&
            resolveCreditCardFor(bill.cardId, state).id == cardId
    }
    if (hasPendingCreditBill) {
        return ArchiveCardResult(
            false,
            "Este cartão possui contas fixas no crédito em aberto neste mês. Encerre ou pague a fatura antes de arquivar."
        )
    }
    return ArchiveCardResult(true, null)
}

const val UNASSIGNED_CARD_FILTER_ID = "__UNASSIGNED__"

fun isUnassignedCreditCard(cardId: String, state: FinanceUiState): Boolean {
    val clean = cardId.trim()
    return clean.isEmpty() || state.creditCards.none { it.id == clean }
}

fun matchesCreditCardFilter(
    itemCardId: String,
    selectedCardId: String?,
    state: FinanceUiState
): Boolean {
    val cleanSelected = selectedCardId?.trim().orEmpty()
    if (cleanSelected.isEmpty()) return true
    if (cleanSelected == UNASSIGNED_CARD_FILTER_ID) {
        return isUnassignedCreditCard(itemCardId, state)
    }
    return itemCardId.trim() == cleanSelected
}

fun effectiveFixedBillDueDay(
    bill: FixedBill,
    state: FinanceUiState
): Int = if (isCreditPaymentMethod(bill.formaPagamento)) {
    resolveCreditCardFor(bill.cardId, state).diaVencimento.coerceIn(1, 31)
} else {
    bill.diaVencimento.coerceIn(1, 31)
}

// ============================================================================
// DATAS, MELHOR DIA E VENCIMENTO EM DIA ÚTIL (Fase 1B)
// ============================================================================

fun invoiceCloseDate(card: CreditCard, invoiceYm: YearMonth): LocalDate {
    val closeYm = if (card.diaFechamento > card.diaVencimento) invoiceYm.minusMonths(1) else invoiceYm
    return closeYm.atDay(card.diaFechamento.coerceIn(1, closeYm.lengthOfMonth()))
}

fun invoiceDueDate(card: CreditCard, invoiceYm: YearMonth): LocalDate =
    invoiceYm.atDay(card.diaVencimento.coerceIn(1, invoiceYm.lengthOfMonth()))

/**
 * Se o vencimento cair em sábado ou domingo, o próximo dia útil é a segunda-feira seguinte.
 */
fun effectiveOverdueCutoffDate(dueDate: LocalDate): LocalDate = when (dueDate.dayOfWeek) {
    DayOfWeek.SATURDAY -> dueDate.plusDays(2)
    DayOfWeek.SUNDAY -> dueDate.plusDays(1)
    else -> dueDate
}

fun openInvoiceYearMonthFor(card: CreditCard, today: LocalDate): YearMonth =
    calcularFaturaSugerida(today, card.diaFechamento, card.diaVencimento)

fun bestPurchaseDateInMonth(card: CreditCard, ym: YearMonth): LocalDate =
    ym.atDay(card.diaFechamento.coerceIn(1, ym.lengthOfMonth()))

fun nextBestPurchaseDate(card: CreditCard, today: LocalDate): LocalDate {
    val thisMonth = bestPurchaseDateInMonth(card, YearMonth.from(today))
    return if (!today.isAfter(thisMonth)) thisMonth else bestPurchaseDateInMonth(card, YearMonth.from(today).plusMonths(1))
}

/**
 * Compara a data completa (`LocalDate`), não apenas `dayOfMonth`.
 */
fun isBestPurchaseDay(card: CreditCard, today: LocalDate): Boolean =
    today == bestPurchaseDateInMonth(card, YearMonth.from(today))

// ============================================================================
// STATUS DA FATURA, SOMA ASSINADA E REALIZADO (Invariantes 1–4)
// ============================================================================

enum class InvoiceStatus {
    EMPTY,
    PAID,
    OVERDUE,
    CLOSED,
    OPEN
}

/**
 * Impacto de um lançamento na soma de gastos por categoria (Invariante 2 e 4):
 * - Valores são gravados positivos; `creditEntryType` define o sinal.
 * - Compras e encargos somam (+).
 * - Estornos subtraem (−).
 * - Adiantamentos e saldo restante (rotativo) NÃO são novos gastos (0).
 */
fun signedCategoryExpenseCents(tx: TransactionItem): Long {
    if (tx.tipo != TransactionType.EXPENSE) return 0L
    val cents = MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)
    if (!tx.isCredit()) return cents
    return when (tx.creditEntryType) {
        CreditEntryType.PURCHASE, CreditEntryType.CHARGE -> cents
        CreditEntryType.REFUND -> -cents
        CreditEntryType.ADVANCE, CreditEntryType.CARRYOVER -> 0L
    }
}

/**
 * Impacto de um lançamento de crédito no total da fatura (Invariante 3 e 4).
 */
fun signedCreditInvoiceDeltaCents(tx: TransactionItem): Long {
    if (tx.tipo != TransactionType.EXPENSE || !tx.isCredit()) return 0L
    val cents = MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)
    return when (tx.creditEntryType) {
        CreditEntryType.PURCHASE,
        CreditEntryType.CARRYOVER,
        CreditEntryType.CHARGE -> cents
        CreditEntryType.REFUND,
        CreditEntryType.ADVANCE -> -cents
    }
}

fun settledIdsByInvoicePayments(state: FinanceUiState): Pair<Set<String>, Set<String>> {
    val txIds = HashSet<String>()
    val fixedKeys = HashSet<String>()
    state.creditInvoicePayments.forEach { p ->
        txIds.addAll(p.settledTransactionIds)
        fixedKeys.addAll(p.settledFixedBillKeys)
    }
    return txIds to fixedKeys
}

/**
 * Soma real de saídas de caixa em [mesAtual] (Invariante 1):
 * - Despesas não-crédito `PAID_OR_RECEIVED` em [mesAtual].
 * - Contas fixas não-crédito pagas em [mesAtual].
 * - `CreditInvoicePayment` cuja `paymentDateIso` cai em [mesAtual] (data real do pagamento!).
 * - Apenas legado (sem registro em `CreditInvoicePayment`): itens de crédito `PAID` em [mesAtual].
 */
fun calculateRealizedExpensesCents(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    activeFixedBills: List<FixedBill>,
    dayRange: IntRange? = null
): Long {
    val ymStr = mesAtual.toString()
    val monthLen = mesAtual.lengthOfMonth()
    val (settledTxIds, settledFixedKeys) = settledIdsByInvoicePayments(state)
    var total = BigInteger.ZERO

    fun parseDayOrNull(iso: String): Int? =
        runCatching { LocalDate.parse(iso.trim().take(10)).dayOfMonth }.getOrNull()

    fun inRange(day: Int?): Boolean =
        dayRange == null || (day != null && day in dayRange)

    // 1. Despesas não-crédito pagas
    txsDoMes.forEach { tx ->
        if (tx.tipo == TransactionType.EXPENSE && !tx.isCredit() && tx.status == PaymentStatus.PAID_OR_RECEIVED) {
            if (inRange(parseDayOrNull(tx.dataIso))) {
                total = total.add(BigInteger.valueOf(MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)))
            }
        }
    }

    // 2. Contas fixas não-crédito pagas
    activeFixedBills.forEach { bill ->
        if (!isCreditPaymentMethod(bill.formaPagamento) && state.paidFixedKeys.contains("$ymStr|${bill.id}")) {
            val day = bill.diaVencimento.coerceIn(1, monthLen)
            if (inRange(day)) {
                total = total.add(BigInteger.valueOf(MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)))
            }
        }
    }

    // 3. Pagamentos reais de fatura (FULL, PARTIAL, ADVANCE) na data real paymentDateIso
    state.creditInvoicePayments.forEach { p ->
        val pDate = runCatching { LocalDate.parse(p.paymentDateIso.trim().take(10)) }.getOrNull()
        if (pDate != null && YearMonth.from(pDate) == mesAtual && inRange(pDate.dayOfMonth)) {
            total = total.add(BigInteger.valueOf(p.amountCents.coerceAtLeast(0L)))
        }
    }

    // 4. Legado: transações de crédito PAID sem CreditInvoicePayment
    txsDoMes.forEach { tx ->
        if (
            tx.tipo == TransactionType.EXPENSE &&
            tx.isCredit() &&
            tx.status == PaymentStatus.PAID_OR_RECEIVED &&
            tx.id !in settledTxIds &&
            tx.creditEntryType != CreditEntryType.ADVANCE &&
            tx.creditEntryType != CreditEntryType.CARRYOVER
        ) {
            val day = if (tx.faturaDia > 0) {
                tx.faturaDia.coerceIn(1, monthLen)
            } else {
                resolveCreditCardFor(tx.cardId, state).diaVencimento.coerceIn(1, monthLen)
            }
            if (inRange(day)) {
                total = total.add(BigInteger.valueOf(signedCategoryExpenseCents(tx)))
            }
        }
    }

    // 5. Legado: contas fixas de crédito pagas sem CreditInvoicePayment
    activeFixedBills.forEach { bill ->
        val key = "$ymStr|${bill.id}"
        if (
            isCreditPaymentMethod(bill.formaPagamento) &&
            state.paidFixedKeys.contains(key) &&
            key !in settledFixedKeys
        ) {
            val day = effectiveFixedBillDueDay(bill, state).coerceIn(1, monthLen)
            if (inRange(day)) {
                total = total.add(BigInteger.valueOf(MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)))
            }
        }
    }

    return total
        .max(BigInteger.ZERO)
        .min(BigInteger.valueOf(Long.MAX_VALUE))
        .longValueExact()
}

/**
 * Soma prevista de saídas de caixa em [mesAtual] (Bug #7 — separação entre gasto por categoria e caixa):
 * - Balde 1: contas fixas NÃO-crédito em [activeFixedBills] (respeitando [dayRange]).
 * - Balde 2: despesas variáveis NÃO-crédito em [txsDoMes] (respeitando [dayRange]).
 * - Balde 3a: pagamentos reais de fatura ([CreditInvoicePayment]: FULL, PARTIAL, ADVANCE) cuja `paymentDateIso`
 *   cai em [mesAtual] (na data real do pagamento!).
 * - Balde 3b: valor **ainda pendente** de cada fatura de cartão em [mesAtual] (via [calculateInvoiceSummary],
 *   já descontando adiantamentos, estornos, crédito anterior e pagamentos parciais/totais), alocado no vencimento.
 * - Balde 3c (legado pré-v20 apenas): itens de crédito `PAID_OR_RECEIVED` sem registro em `CreditInvoicePayment`
 *   (excluindo `ADVANCE` e `CARRYOVER`), evitando descontar duas vezes ou zerar histórico antigo.
 */
fun calculateProjectedCashExpensesCents(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    activeFixedBills: List<FixedBill>,
    dayRange: IntRange? = null,
    today: LocalDate = LocalDate.now()
): Long {
    val ymStr = mesAtual.toString()
    val monthLen = mesAtual.lengthOfMonth()
    val (settledTxIds, settledFixedKeys) = settledIdsByInvoicePayments(state)
    var total = BigInteger.ZERO

    fun parseDayOrNull(iso: String): Int? =
        runCatching { LocalDate.parse(iso.trim().take(10)).dayOfMonth }.getOrNull()

    fun inRange(day: Int?): Boolean =
        dayRange == null || (day != null && day in dayRange)

    // Balde 1: contas fixas NÃO-crédito
    activeFixedBills.forEach { bill ->
        if (!isCreditPaymentMethod(bill.formaPagamento)) {
            val day = effectiveFixedBillDueDay(bill, state).coerceIn(1, monthLen)
            if (inRange(day)) {
                total = total.add(BigInteger.valueOf(MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)))
            }
        }
    }

    // Balde 2: despesas variáveis NÃO-crédito
    txsDoMes.forEach { tx ->
        if (tx.tipo == TransactionType.EXPENSE && !tx.isCredit()) {
            if (inRange(parseDayOrNull(tx.dataIso))) {
                total = total.add(BigInteger.valueOf(MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)))
            }
        }
    }

    // Balde 3a: pagamentos reais de fatura (FULL, PARTIAL, ADVANCE) na data real paymentDateIso
    state.creditInvoicePayments.forEach { p ->
        val pDate = runCatching { LocalDate.parse(p.paymentDateIso.trim().take(10)) }.getOrNull()
        if (pDate != null && YearMonth.from(pDate) == mesAtual && inRange(pDate.dayOfMonth)) {
            total = total.add(BigInteger.valueOf(p.amountCents.coerceAtLeast(0L)))
        }
    }

    // Balde 3b: saldo AINDA pendente de cada fatura de cartão neste mês (no dia de vencimento)
    val scopes = allCreditScopesForMonth(state)
    scopes.forEach { scopeId ->
        val summary = calculateInvoiceSummary(
            invoiceYm = mesAtual,
            state = state,
            selectedCardId = scopeId,
            today = today
        )
        if (summary.pendingTotalCents > 0L) {
            val cardForDates = if (scopeId == UNASSIGNED_CARD_FILTER_ID) {
                resolveCreditCardFor("", state)
            } else {
                state.creditCards.firstOrNull { it.id == scopeId } ?: resolveCreditCardFor(scopeId, state)
            }
            val dueDay = (summary.dueDate?.dayOfMonth ?: cardForDates.diaVencimento).coerceIn(1, monthLen)
            if (inRange(dueDay)) {
                total = total.add(BigInteger.valueOf(summary.pendingTotalCents))
            }
        }
    }

    // Balde 3c: legado pré-v20 sem CreditInvoicePayment
    txsDoMes.forEach { tx ->
        if (
            tx.tipo == TransactionType.EXPENSE &&
            tx.isCredit() &&
            tx.status == PaymentStatus.PAID_OR_RECEIVED &&
            tx.id !in settledTxIds &&
            tx.creditEntryType != CreditEntryType.ADVANCE &&
            tx.creditEntryType != CreditEntryType.CARRYOVER
        ) {
            val day = if (tx.faturaDia > 0) {
                tx.faturaDia.coerceIn(1, monthLen)
            } else {
                resolveCreditCardFor(tx.cardId, state).diaVencimento.coerceIn(1, monthLen)
            }
            if (inRange(day)) {
                total = total.add(BigInteger.valueOf(signedCategoryExpenseCents(tx)))
            }
        }
    }

    activeFixedBills.forEach { bill ->
        val key = "$ymStr|${bill.id}"
        if (
            isCreditPaymentMethod(bill.formaPagamento) &&
            state.paidFixedKeys.contains(key) &&
            key !in settledFixedKeys
        ) {
            val day = effectiveFixedBillDueDay(bill, state).coerceIn(1, monthLen)
            if (inRange(day)) {
                total = total.add(BigInteger.valueOf(MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)))
            }
        }
    }

    return total
        .max(BigInteger.ZERO)
        .min(BigInteger.valueOf(Long.MAX_VALUE))
        .longValueExact()
}

data class CreditInvoiceSummary(
    val cardId: String?,
    val invoiceYm: YearMonth,
    val purchasesCents: Long,
    val carryoverCents: Long,
    val chargesCents: Long,
    val refundsCents: Long,
    val advancesCents: Long,
    val previousCreditCents: Long,
    val rawNetCents: Long,
    val totalCents: Long,
    val excessCreditCents: Long,
    val pendingTotalCents: Long,
    val paidTotalCents: Long,
    val itemCount: Int,
    val pendingItemCount: Int,
    val status: InvoiceStatus,
    val closeDate: LocalDate?,
    val dueDate: LocalDate?,
    val effectiveOverdueDate: LocalDate?
)

private fun calculateSingleScopeInvoiceSummary(
    scopeCardId: String?,
    invoiceYm: YearMonth,
    state: FinanceUiState,
    today: LocalDate,
    hojeYm: YearMonth = YearMonth.from(today),
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null
): CreditInvoiceSummary {
    val allScopedTxs = state.transactions.filter { tx ->
        tx.tipo == TransactionType.EXPENSE &&
            tx.isCredit() &&
            matchesCreditCardFilter(tx.cardId, scopeCardId, state)
    }
    val earliestTxYm = allScopedTxs.minOfOrNull { it.effectiveYearMonth() }
    val startYm = if (earliestTxYm != null && earliestTxYm.isBefore(invoiceYm)) earliestTxYm else invoiceYm

    var carriedCredit = 0L
    var currentYm = startYm
    var result: CreditInvoiceSummary? = null

    val cardForDates = when {
        scopeCardId.isNullOrBlank() -> null
        scopeCardId == UNASSIGNED_CARD_FILTER_ID -> resolveCreditCardFor("", state)
        else -> state.creditCards.firstOrNull { it.id == scopeCardId } ?: resolveCreditCardFor(scopeCardId, state)
    }

    while (!currentYm.isAfter(invoiceYm)) {
        val txsInYmAll = transactionsByMonth?.get(currentYm)
            ?: state.transactions.filter { it.effectiveYearMonth() == currentYm }
        val scopedTxs = txsInYmAll.filter { tx ->
            tx.tipo == TransactionType.EXPENSE &&
                tx.isCredit() &&
                matchesCreditCardFilter(tx.cardId, scopeCardId, state)
        }
        val scopedFixed = activeFixedBillsOf(currentYm, state, txsInYmAll, hojeYm)
            .filter { bill ->
                isCreditPaymentMethod(bill.formaPagamento) &&
                    matchesCreditCardFilter(bill.cardId, scopeCardId, state)
            }
        val ymStr = currentYm.toString()

        var purchasesBi = BigInteger.ZERO
        var carryoverBi = BigInteger.ZERO
        var chargesBi = BigInteger.ZERO
        var refundsBi = BigInteger.ZERO
        var advancesBi = BigInteger.ZERO

        var pendingPosBi = BigInteger.ZERO
        var pendingNegBi = BigInteger.ZERO
        var pendingItemsCount = 0

        scopedTxs.forEach { tx ->
            val cents = MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)
            val bi = BigInteger.valueOf(cents)
            val isPending = tx.status == PaymentStatus.PENDING
            when (tx.creditEntryType) {
                CreditEntryType.PURCHASE -> {
                    purchasesBi = purchasesBi.add(bi)
                    if (isPending) {
                        pendingPosBi = pendingPosBi.add(bi)
                        pendingItemsCount += 1
                    }
                }
                CreditEntryType.CARRYOVER -> {
                    carryoverBi = carryoverBi.add(bi)
                    if (isPending) {
                        pendingPosBi = pendingPosBi.add(bi)
                        pendingItemsCount += 1
                    }
                }
                CreditEntryType.CHARGE -> {
                    chargesBi = chargesBi.add(bi)
                    if (isPending) {
                        pendingPosBi = pendingPosBi.add(bi)
                        pendingItemsCount += 1
                    }
                }
                CreditEntryType.REFUND -> {
                    refundsBi = refundsBi.add(bi)
                    if (isPending) {
                        pendingNegBi = pendingNegBi.add(bi)
                        pendingItemsCount += 1
                    }
                }
                CreditEntryType.ADVANCE -> {
                    advancesBi = advancesBi.add(bi)
                    if (isPending) {
                        pendingNegBi = pendingNegBi.add(bi)
                        pendingItemsCount += 1
                    }
                }
            }
        }

        scopedFixed.forEach { bill ->
            val bi = BigInteger.valueOf(MoneyUtil.toCents(bill.valor).coerceAtLeast(0L))
            purchasesBi = purchasesBi.add(bi)
            if (!state.paidFixedKeys.contains("$ymStr|${bill.id}")) {
                pendingPosBi = pendingPosBi.add(bi)
                pendingItemsCount += 1
            }
        }

        val prevCreditBi = BigInteger.valueOf(carriedCredit.coerceAtLeast(0L))
        val rawNetBi = purchasesBi
            .add(carryoverBi)
            .add(chargesBi)
            .subtract(refundsBi)
            .subtract(advancesBi)
            .subtract(prevCreditBi)

        val rawNet = rawNetBi
            .max(BigInteger.valueOf(Long.MIN_VALUE))
            .min(BigInteger.valueOf(Long.MAX_VALUE))
            .longValueExact()
        val totalCents = rawNet.coerceAtLeast(0L)
        val excessCreditCents = if (rawNet < 0L) -rawNet else 0L

        val pendingTotalCents = if (pendingItemsCount == 0) {
            0L
        } else {
            pendingPosBi
                .subtract(pendingNegBi)
                .subtract(prevCreditBi)
                .max(BigInteger.ZERO)
                .min(BigInteger.valueOf(Long.MAX_VALUE))
                .longValueExact()
        }
        val paidTotalCents = (totalCents - pendingTotalCents).coerceAtLeast(0L)
        val itemCount = scopedTxs.size + scopedFixed.size

        val closeDate = cardForDates?.let { invoiceCloseDate(it, currentYm) }
        val dueDate = cardForDates?.let { invoiceDueDate(it, currentYm) }
        val cutoffDate = dueDate?.let { effectiveOverdueCutoffDate(it) }

        val status = when {
            itemCount == 0 && carriedCredit == 0L -> InvoiceStatus.EMPTY
            totalCents == 0L || pendingItemsCount == 0 -> InvoiceStatus.PAID
            cutoffDate != null && today.isAfter(cutoffDate) -> InvoiceStatus.OVERDUE
            closeDate != null && !today.isBefore(closeDate) -> InvoiceStatus.CLOSED
            else -> InvoiceStatus.OPEN
        }

        if (currentYm == invoiceYm) {
            result = CreditInvoiceSummary(
                cardId = scopeCardId,
                invoiceYm = currentYm,
                purchasesCents = purchasesBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
                carryoverCents = carryoverBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
                chargesCents = chargesBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
                refundsCents = refundsBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
                advancesCents = advancesBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
                previousCreditCents = carriedCredit,
                rawNetCents = rawNet,
                totalCents = totalCents,
                excessCreditCents = excessCreditCents,
                pendingTotalCents = pendingTotalCents,
                paidTotalCents = paidTotalCents,
                itemCount = itemCount,
                pendingItemCount = pendingItemsCount,
                status = status,
                closeDate = closeDate,
                dueDate = dueDate,
                effectiveOverdueDate = cutoffDate
            )
        }

        carriedCredit = excessCreditCents
        currentYm = currentYm.plusMonths(1)
    }

    return result!!
}

fun calculateInvoiceSummary(
    invoiceYm: YearMonth,
    state: FinanceUiState,
    selectedCardId: String? = null,
    today: LocalDate = LocalDate.now(),
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null
): CreditInvoiceSummary {
    val cleanSelected = selectedCardId?.trim().orEmpty()
    val hojeYm = YearMonth.from(today)
    if (cleanSelected.isNotEmpty()) {
        return calculateSingleScopeInvoiceSummary(
            scopeCardId = cleanSelected,
            invoiceYm = invoiceYm,
            state = state,
            today = today,
            hojeYm = hojeYm,
            transactionsByMonth = transactionsByMonth
        )
    }

    // Consolidado: soma todos os cartões cadastrados + bucket de itens sem cartão/órfãos
    val scopes = buildList {
        state.creditCards.forEach { add(it.id) }
        val hasUnassigned = state.transactions.any {
            it.tipo == TransactionType.EXPENSE && it.isCredit() && isUnassignedCreditCard(it.cardId, state)
        } || state.fixedBills.any {
            isCreditPaymentMethod(it.formaPagamento) && isUnassignedCreditCard(it.cardId, state)
        }
        if (hasUnassigned) add(UNASSIGNED_CARD_FILTER_ID)
    }
    if (scopes.isEmpty()) {
        return CreditInvoiceSummary(
            cardId = null,
            invoiceYm = invoiceYm,
            purchasesCents = 0L,
            carryoverCents = 0L,
            chargesCents = 0L,
            refundsCents = 0L,
            advancesCents = 0L,
            previousCreditCents = 0L,
            rawNetCents = 0L,
            totalCents = 0L,
            excessCreditCents = 0L,
            pendingTotalCents = 0L,
            paidTotalCents = 0L,
            itemCount = 0,
            pendingItemCount = 0,
            status = InvoiceStatus.EMPTY,
            closeDate = null,
            dueDate = null,
            effectiveOverdueDate = null
        )
    }

    val summaries = scopes.map { scopeId ->
        calculateSingleScopeInvoiceSummary(scopeId, invoiceYm, state, today, hojeYm, transactionsByMonth)
    }

    val purchases = summaries.sumOf { it.purchasesCents }
    val carryover = summaries.sumOf { it.carryoverCents }
    val charges = summaries.sumOf { it.chargesCents }
    val refunds = summaries.sumOf { it.refundsCents }
    val advances = summaries.sumOf { it.advancesCents }
    val prevCredit = summaries.sumOf { it.previousCreditCents }
    val total = summaries.sumOf { it.totalCents }
    val excessCredit = summaries.sumOf { it.excessCreditCents }
    val pendingTotal = summaries.sumOf { it.pendingTotalCents }
    val paidTotal = summaries.sumOf { it.paidTotalCents }
    val itemCount = summaries.sumOf { it.itemCount }
    val pendingItemCount = summaries.sumOf { it.pendingItemCount }
    val rawNet = purchases + carryover + charges - refunds - advances - prevCredit

    val status = when {
        summaries.all { it.status == InvoiceStatus.EMPTY } -> InvoiceStatus.EMPTY
        total == 0L || pendingItemCount == 0 -> InvoiceStatus.PAID
        summaries.any { it.status == InvoiceStatus.OVERDUE } -> InvoiceStatus.OVERDUE
        summaries.any { it.status == InvoiceStatus.CLOSED } -> InvoiceStatus.CLOSED
        else -> InvoiceStatus.OPEN
    }

    return CreditInvoiceSummary(
        cardId = null,
        invoiceYm = invoiceYm,
        purchasesCents = purchases,
        carryoverCents = carryover,
        chargesCents = charges,
        refundsCents = refunds,
        advancesCents = advances,
        previousCreditCents = prevCredit,
        rawNetCents = rawNet,
        totalCents = total,
        excessCreditCents = excessCredit,
        pendingTotalCents = pendingTotal,
        paidTotalCents = paidTotal,
        itemCount = itemCount,
        pendingItemCount = pendingItemCount,
        status = status,
        closeDate = null,
        dueDate = null,
        effectiveOverdueDate = null
    )
}

// ============================================================================
// STATUS DO CICLO (mantido para compatibilidade com LancamentosScreen atual)
// ============================================================================

data class CreditCardCycleStatus(
    val label: String,
    val isOpen: Boolean,
    val isOverdue: Boolean
)

fun describeCreditCardCycleStatus(
    card: CreditCard,
    mesAtual: YearMonth,
    hasPendingItems: Boolean,
    today: LocalDate = LocalDate.now()
): CreditCardCycleStatus {
    val closeDate = invoiceCloseDate(card, mesAtual)
    val dueDate = invoiceDueDate(card, mesAtual)
    val cutoffDate = effectiveOverdueCutoffDate(dueDate)

    return when {
        today.isBefore(closeDate) -> {
            val days = ChronoUnit.DAYS.between(today, closeDate).toInt()
            if (days > 31) {
                CreditCardCycleStatus(
                    label = "Fatura futura · fecha dia ${card.diaFechamento}",
                    isOpen = true,
                    isOverdue = false
                )
            } else {
                CreditCardCycleStatus(
                    label = "Fatura aberta · fecha em $days ${if (days == 1) "dia" else "dias"}",
                    isOpen = true,
                    isOverdue = false
                )
            }
        }
        !today.isAfter(cutoffDate) -> {
            if (today == dueDate) {
                CreditCardCycleStatus(
                    label = "Fatura fechada · vence hoje",
                    isOpen = false,
                    isOverdue = false
                )
            } else if (today.isAfter(dueDate)) {
                CreditCardCycleStatus(
                    label = "Fatura fechada · vence no próximo dia útil",
                    isOpen = false,
                    isOverdue = false
                )
            } else {
                val days = ChronoUnit.DAYS.between(today, dueDate).toInt()
                CreditCardCycleStatus(
                    label = "Fatura fechada · vence em $days ${if (days == 1) "dia" else "dias"}",
                    isOpen = false,
                    isOverdue = false
                )
            }
        }
        hasPendingItems -> CreditCardCycleStatus(
            label = "Vencida · venceu dia ${card.diaVencimento}",
            isOpen = false,
            isOverdue = true
        )
        else -> CreditCardCycleStatus(
            label = "Ciclo encerrado · venc. dia ${card.diaVencimento}",
            isOpen = false,
            isOverdue = false
        )
    }
}

// ============================================================================
// PARCELAMENTOS ATIVOS E FUTUROS
// ============================================================================

data class FutureInstallmentsSummary(
    val total: BigDecimal,
    val count: Int,
    val lastMonth: YearMonth?
)

fun calculateFutureInstallmentsCommitment(
    mesAtual: YearMonth,
    state: FinanceUiState,
    selectedCardId: String? = null
): FutureInstallmentsSummary {
    val futuras = state.transactions.filter { tx ->
        tx.tipo == TransactionType.EXPENSE &&
            tx.isCredit() &&
            tx.creditEntryType == CreditEntryType.PURCHASE &&
            tx.status == PaymentStatus.PENDING &&
            tx.installmentGroupId.isNotBlank() &&
            tx.effectiveYearMonth() > mesAtual &&
            matchesCreditCardFilter(tx.cardId, selectedCardId, state)
    }
    return FutureInstallmentsSummary(
        total = futuras.fold(MoneyUtil.ZERO) { acc, tx -> acc + tx.valor },
        count = futuras.size,
        lastMonth = futuras.maxOfOrNull { it.effectiveYearMonth() }
    )
}

private val INSTALLMENT_SUFFIX_REGEX = Regex("""\s*\((\d+)/(\d+)\)\s*$""")

data class ActiveInstallmentGroup(
    val groupId: String,
    val title: String,
    val categoria: String,
    val cardId: String,
    val cardName: String,
    val currentInstallment: Int,
    val totalInstallments: Int,
    val remainingCount: Int,
    val installmentAmountCents: Long,
    val remainingTotalCents: Long,
    val lastYearMonth: YearMonth,
    val pendingInstallments: List<TransactionItem>
)

fun calculateActiveInstallmentGroups(
    state: FinanceUiState,
    selectedCardId: String? = null
): List<ActiveInstallmentGroup> {
    val grouped = state.transactions
        .filter { tx ->
            tx.tipo == TransactionType.EXPENSE &&
                tx.isCredit() &&
                tx.creditEntryType == CreditEntryType.PURCHASE &&
                tx.installmentGroupId.isNotBlank() &&
                matchesCreditCardFilter(tx.cardId, selectedCardId, state)
        }
        .groupBy { it.installmentGroupId }

    return grouped.mapNotNull { (groupId, items) ->
        val pending = items
            .filter { it.status == PaymentStatus.PENDING }
            .sortedBy { it.effectiveYearMonth() }
        if (pending.isEmpty()) return@mapNotNull null

        val sortedAll = items.sortedBy { it.effectiveYearMonth() }
        val firstPending = pending.first()
        val match = INSTALLMENT_SUFFIX_REGEX.find(firstPending.nome)
        val parsedTotal = match?.groupValues?.getOrNull(2)?.toIntOrNull()
        val parsedCurrent = match?.groupValues?.getOrNull(1)?.toIntOrNull()

        val totalInstallments = maxOf(parsedTotal ?: 0, sortedAll.size).coerceAtLeast(1)
        val currentInstallment = (parsedCurrent ?: (sortedAll.indexOfFirst { it.id == firstPending.id } + 1))
            .coerceIn(1, totalInstallments)
        val title = firstPending.nome.replace(INSTALLMENT_SUFFIX_REGEX, "").trim()
            .ifEmpty { firstPending.nome }

        val cardId = firstPending.cardId
        val cardName = if (isUnassignedCreditCard(cardId, state)) {
            "Sem cartão"
        } else {
            state.creditCards.firstOrNull { it.id == cardId }?.nome ?: "Sem cartão"
        }
        val remainingTotal = pending
            .fold(BigInteger.ZERO) { acc, tx -> acc.add(BigInteger.valueOf(MoneyUtil.toCents(tx.valor).coerceAtLeast(0L))) }
            .min(BigInteger.valueOf(Long.MAX_VALUE))
            .longValueExact()

        ActiveInstallmentGroup(
            groupId = groupId,
            title = title,
            categoria = firstPending.categoria,
            cardId = cardId,
            cardName = cardName,
            currentInstallment = currentInstallment,
            totalInstallments = totalInstallments,
            remainingCount = pending.size,
            installmentAmountCents = MoneyUtil.toCents(firstPending.valor).coerceAtLeast(0L),
            remainingTotalCents = remainingTotal,
            lastYearMonth = pending.last().effectiveYearMonth(),
            pendingInstallments = pending
        )
    }.sortedWith(
        compareBy<ActiveInstallmentGroup> { it.lastYearMonth }
            .thenBy { it.title.lowercase() }
    )
}

// ============================================================================
// LIMITE (com estornos/adiantamentos e fixas SÓ até a fatura aberta)
// ============================================================================

data class CreditLimitSummary(
    val limitCents: Long,
    val usedLimitCents: Long,
    val availableLimitCents: Long,
    val overLimitCents: Long,
    val percentUsed: Int,
    val isExceeded: Boolean,
    val configuredCardsCount: Int,
    val totalCardsCount: Int,
    val rawUsedLimitCents: Long = usedLimitCents,
    val excessCreditCents: Long = 0L
)

fun calculateCreditLimitSummary(
    state: FinanceUiState,
    selectedCardId: String? = null,
    today: LocalDate = LocalDate.now()
): CreditLimitSummary? {
    val activeCards = activeCreditCardsOf(state)
    val cleanSelected = selectedCardId?.trim().orEmpty()
    val scopedCards = if (cleanSelected.isNotEmpty()) {
        if (cleanSelected == UNASSIGNED_CARD_FILTER_ID) emptyList()
        else state.creditCards.filter { it.id == cleanSelected }
    } else {
        activeCards
    }
    val configuredCards = scopedCards.filter { it.limite > MoneyUtil.ZERO }
    if (configuredCards.isEmpty()) return null

    val hojeYm = YearMonth.from(today)

    val limitBi = configuredCards.fold(BigInteger.ZERO) { acc, c ->
        acc.add(BigInteger.valueOf(MoneyUtil.toCents(c.limite).coerceAtLeast(0L)))
    }

    // Calcula o saldo líquido pendente de cada cartão mês a mês para propagar corretamente
    // créditos excedentes (adiantamento/estorno maior que a fatura) sem ressuscitar créditos
    // já consumidos em faturas pagas e mantendo fixas no crédito SOMENTE até a fatura aberta.
    var rawUsedBi = BigInteger.ZERO
    configuredCards.forEach { card ->
        val openYm = openInvoiceYearMonthFor(card, today)
        val earliestAllowedBillYm = openYm.minusMonths(12)
        val cardTxs = state.transactions.filter { tx ->
            tx.tipo == TransactionType.EXPENSE &&
                tx.isCredit() &&
                tx.cardId.trim() == card.id
        }
        val cardBills = state.fixedBills.filter { bill ->
            isCreditPaymentMethod(bill.formaPagamento) && bill.cardId.trim() == card.id
        }

        val minTxYm = cardTxs.minOfOrNull { it.effectiveYearMonth() }
        val maxTxYm = cardTxs.maxOfOrNull { it.effectiveYearMonth() }
        val minBillYm = cardBills.mapNotNull { bill ->
            val parsedStart = bill.inicioYm.takeIf { it.isNotBlank() }
                ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
            val startYm = when {
                parsedStart == null -> if (hojeYm.isBefore(openYm)) hojeYm else openYm
                parsedStart.isBefore(earliestAllowedBillYm) -> earliestAllowedBillYm
                else -> parsedStart
            }
            val parsedEnd = bill.fimYm.takeIf { it.isNotBlank() }
                ?.let { runCatching { YearMonth.parse(it) }.getOrNull() }
            val endYm = if (parsedEnd != null && parsedEnd.isBefore(openYm)) parsedEnd else openYm
            if (!startYm.isAfter(endYm)) startYm else null
        }.minOrNull()

        val startYm: YearMonth? = listOfNotNull(minTxYm, minBillYm).minOrNull()
        val endYm: YearMonth? = listOfNotNull(maxTxYm, if (cardBills.isNotEmpty()) openYm else null).maxOrNull()

        if (startYm != null && endYm != null && !startYm.isAfter(endYm)) {
            var carriedCreditBi = BigInteger.ZERO
            var cardPendingBi = BigInteger.ZERO
            var ym: YearMonth = startYm
            val lastYm: YearMonth = endYm
            while (!ym.isAfter(lastYm)) {
                val ymStr = ym.toString()
                val txsInYm = cardTxs.filter { it.effectiveYearMonth() == ym }
                var posBi = BigInteger.ZERO
                var negBi = BigInteger.ZERO
                var pendingPosBi = BigInteger.ZERO
                var pendingNegBi = BigInteger.ZERO
                var pendingCount = 0

                txsInYm.forEach { tx ->
                    val bi = BigInteger.valueOf(MoneyUtil.toCents(tx.valor).coerceAtLeast(0L))
                    val isPending = tx.status == PaymentStatus.PENDING
                    when (tx.creditEntryType) {
                        CreditEntryType.PURCHASE,
                        CreditEntryType.CARRYOVER,
                        CreditEntryType.CHARGE -> {
                            posBi = posBi.add(bi)
                            if (isPending) {
                                pendingPosBi = pendingPosBi.add(bi)
                                pendingCount += 1
                            }
                        }
                        CreditEntryType.REFUND,
                        CreditEntryType.ADVANCE -> {
                            negBi = negBi.add(bi)
                            if (isPending) {
                                pendingNegBi = pendingNegBi.add(bi)
                                pendingCount += 1
                            }
                        }
                    }
                }

                // Contas fixas no crédito SOMENTE até a fatura aberta do cartão
                if (!ym.isAfter(openYm)) {
                    val advancedIds = advancedFixedBillIdsForMonth(ym, state.transactions)
                    cardBills.forEach { bill ->
                        if (
                            bill.id !in advancedIds &&
                            isFixedBillActiveInMonth(bill, ym, state.paidFixedKeys, hojeYm, hasActivity = true)
                        ) {
                            val bi = BigInteger.valueOf(MoneyUtil.toCents(bill.valor).coerceAtLeast(0L))
                            posBi = posBi.add(bi)
                            if (!state.paidFixedKeys.contains("$ymStr|${bill.id}")) {
                                pendingPosBi = pendingPosBi.add(bi)
                                pendingCount += 1
                            }
                        }
                    }
                }

                val prevCreditBi = carriedCreditBi
                val rawNetBi = posBi.subtract(negBi).subtract(prevCreditBi)
                val excessCreditBi = if (rawNetBi < BigInteger.ZERO) rawNetBi.negate() else BigInteger.ZERO

                if (pendingCount > 0) {
                    val monthPendingBi = pendingPosBi
                        .subtract(pendingNegBi)
                        .subtract(prevCreditBi)
                        .max(BigInteger.ZERO)
                    cardPendingBi = cardPendingBi.add(monthPendingBi)
                }

                carriedCreditBi = excessCreditBi
                ym = ym.plusMonths(1)
            }
            rawUsedBi = rawUsedBi.add(cardPendingBi).subtract(carriedCreditBi)
        }
    }

    val clampedUsedBi = rawUsedBi.max(BigInteger.ZERO)
    val excessCreditBi = rawUsedBi.negate().max(BigInteger.ZERO)
    val availableBi = limitBi.subtract(clampedUsedBi).max(BigInteger.ZERO)
    val overBi = clampedUsedBi.subtract(limitBi).max(BigInteger.ZERO)
    val pct = if (limitBi > BigInteger.ZERO) {
        clampedUsedBi.multiply(BigInteger.valueOf(100L)).divide(limitBi)
            .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
            .toInt()
    } else 0

    return CreditLimitSummary(
        limitCents = limitBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        usedLimitCents = clampedUsedBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        availableLimitCents = availableBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        overLimitCents = overBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        percentUsed = pct,
        isExceeded = overBi > BigInteger.ZERO,
        configuredCardsCount = configuredCards.size,
        totalCardsCount = scopedCards.size,
        rawUsedLimitCents = rawUsedBi
            .max(BigInteger.valueOf(Long.MIN_VALUE))
            .min(BigInteger.valueOf(Long.MAX_VALUE))
            .longValueExact(),
        excessCreditCents = excessCreditBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact()
    )
}

data class CreditLimitUsage(
    val limitTotal: BigDecimal,
    val used: BigDecimal,
    val available: BigDecimal,
    val exceededBy: BigDecimal,
    val percentUsed: Int,
    val isExceeded: Boolean,
    val configuredCardsCount: Int,
    val totalCardsCount: Int
)

fun calculateCreditLimitUsage(
    mesAtual: YearMonth,
    state: FinanceUiState,
    selectedCardId: String? = null
): CreditLimitUsage? {
    val allCards = effectiveCreditCardsOf(state)
    val scopedCards = if (!selectedCardId.isNullOrBlank()) {
        allCards.filter { it.id == selectedCardId }
    } else {
        allCards.filterNot { it.isArchived }
    }
    val configuredCards = scopedCards.filter { it.limite > MoneyUtil.ZERO }
    if (configuredCards.isEmpty()) return null

    val configuredIds = configuredCards.map { it.id }.toSet()
    val limitBi = configuredCards.fold(BigInteger.ZERO) { acc, c ->
        acc.add(BigInteger.valueOf(MoneyUtil.toCents(c.limite).coerceAtLeast(0L)))
    }
    var usedBi = BigInteger.ZERO
    state.transactions.forEach { tx ->
        if (
            tx.tipo == TransactionType.EXPENSE &&
            tx.isCredit() &&
            tx.status == PaymentStatus.PENDING &&
            resolveCreditCardFor(tx.cardId, state).id in configuredIds
        ) {
            usedBi = usedBi.add(BigInteger.valueOf(signedCreditInvoiceDeltaCents(tx)))
        }
    }

    val ymStr = mesAtual.toString()
    val txsDoMes = state.transactions.filter { it.effectiveYearMonth() == mesAtual }
    activeFixedBillsOf(mesAtual, state, txsDoMes)
        .filter { bill ->
            isCreditPaymentMethod(bill.formaPagamento) &&
                !state.paidFixedKeys.contains("$ymStr|${bill.id}") &&
                resolveCreditCardFor(bill.cardId, state).id in configuredIds
        }
        .forEach { bill ->
            usedBi = usedBi.add(BigInteger.valueOf(MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)))
        }

    val clampedUsedBi = usedBi.max(BigInteger.ZERO)
    val availableBi = limitBi.subtract(clampedUsedBi).max(BigInteger.ZERO)
    val overBi = clampedUsedBi.subtract(limitBi).max(BigInteger.ZERO)
    val pct = if (limitBi > BigInteger.ZERO) {
        clampedUsedBi.multiply(BigInteger.valueOf(100L)).divide(limitBi)
            .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
            .toInt()
    } else 0

    return CreditLimitUsage(
        limitTotal = MoneyUtil.fromCents(limitBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact()),
        used = MoneyUtil.fromCents(clampedUsedBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact()),
        available = MoneyUtil.fromCents(availableBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact()),
        exceededBy = MoneyUtil.fromCents(overBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact()),
        percentUsed = pct,
        isExceeded = overBi > BigInteger.ZERO,
        configuredCardsCount = configuredCards.size,
        totalCardsCount = scopedCards.size
    )
}

// ============================================================================
// COMPROMETIMENTO DA RENDA (comparação exata em inteiros)
// ============================================================================

enum class IncomeCommitmentLevel {
    SAFE,
    WARNING,
    CRITICAL
}

data class CreditIncomeCommitment(
    val invoicesTotalCents: Long,
    val baseIncomeCents: Long,
    val percentInt: Int,
    val level: IncomeCommitmentLevel
)

fun calculateCreditIncomeCommitment(
    mesAtual: YearMonth,
    state: FinanceUiState,
    selectedCardId: String? = null,
    today: LocalDate = LocalDate.now(),
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null
): CreditIncomeCommitment {
    val summary = calculateInvoiceSummary(
        invoiceYm = mesAtual,
        state = state,
        selectedCardId = selectedCardId,
        today = today,
        transactionsByMonth = transactionsByMonth
    )
    val txsDoMes = transactionsByMonth?.get(mesAtual)
        ?: state.transactions.filter { it.effectiveYearMonth() == mesAtual }
    val baseIncomeCents = baseIncomeCentsOf(state, txsDoMes, mesAtual = mesAtual, hojeYm = YearMonth.from(today))
    val invBi = BigInteger.valueOf(summary.totalCents.coerceAtLeast(0L))
    val incBi = BigInteger.valueOf(baseIncomeCents.coerceAtLeast(0L))

    val level = when {
        summary.totalCents <= 0L -> IncomeCommitmentLevel.SAFE
        baseIncomeCents <= 0L -> IncomeCommitmentLevel.CRITICAL
        invBi.multiply(BigInteger.valueOf(100L)) < incBi.multiply(BigInteger.valueOf(30L)) -> IncomeCommitmentLevel.SAFE
        invBi.multiply(BigInteger.valueOf(100L)) < incBi.multiply(BigInteger.valueOf(50L)) -> IncomeCommitmentLevel.WARNING
        else -> IncomeCommitmentLevel.CRITICAL
    }

    val percentInt = when {
        summary.totalCents <= 0L -> 0
        baseIncomeCents <= 0L -> 100
        else -> invBi.multiply(BigInteger.valueOf(100L))
            .divide(incBi)
            .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
            .toInt()
    }

    return CreditIncomeCommitment(
        invoicesTotalCents = summary.totalCents,
        baseIncomeCents = baseIncomeCents,
        percentInt = percentInt,
        level = level
    )
}

// ============================================================================
// PROJEÇÃO 6m / 12m (inclui contas fixas futuras e destaca vencidas não pagas)
// ============================================================================

data class CreditProjectionMonth(
    val ym: YearMonth,
    val totalCents: Long,
    val pendingTotalCents: Long,
    val status: InvoiceStatus,
    val overduePriorUnpaidCents: Long = 0L
)

data class CreditProjectionResult(
    val months: List<CreditProjectionMonth>,
    val overdueUnpaidTotalCents: Long,
    val overdueInvoices: List<CreditInvoiceSummary>
)

fun calculateCreditProjection(
    startMonth: YearMonth,
    monthsCount: Int,
    state: FinanceUiState,
    selectedCardId: String? = null,
    today: LocalDate = LocalDate.now(),
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null
): CreditProjectionResult {
    val safeCount = monthsCount.coerceIn(1, 24)

    // Detecta faturas vencidas e não pagas em meses anteriores a startMonth (ou no próprio startMonth)
    val priorMonths = buildSet {
        state.transactions
            .filter {
                it.tipo == TransactionType.EXPENSE &&
                    it.isCredit() &&
                    it.status == PaymentStatus.PENDING &&
                    matchesCreditCardFilter(it.cardId, selectedCardId, state)
            }
            .forEach { tx ->
                val ym = tx.effectiveYearMonth()
                if (ym.isBefore(startMonth)) add(ym)
            }
    }.sorted()

    val overdueInvoices = buildList {
        priorMonths.forEach { ym ->
            val sum = calculateInvoiceSummary(ym, state, selectedCardId, today, transactionsByMonth)
            if (sum.status == InvoiceStatus.OVERDUE && sum.pendingTotalCents > 0L) {
                add(sum)
            }
        }
        val currentSum = calculateInvoiceSummary(startMonth, state, selectedCardId, today, transactionsByMonth)
        if (currentSum.status == InvoiceStatus.OVERDUE && currentSum.pendingTotalCents > 0L) {
            add(currentSum)
        }
    }
    val overduePriorTotalCents = overdueInvoices
        .filter { it.invoiceYm.isBefore(startMonth) }
        .sumOf { it.pendingTotalCents }
    val overdueAllTotalCents = overdueInvoices.sumOf { it.pendingTotalCents }

    val months = (0 until safeCount).map { offset ->
        val ym = startMonth.plusMonths(offset.toLong())
        val sum = calculateInvoiceSummary(ym, state, selectedCardId, today, transactionsByMonth)
        CreditProjectionMonth(
            ym = ym,
            totalCents = sum.totalCents,
            pendingTotalCents = sum.pendingTotalCents,
            status = sum.status,
            overduePriorUnpaidCents = if (offset == 0) overduePriorTotalCents else 0L
        )
    }

    return CreditProjectionResult(
        months = months,
        overdueUnpaidTotalCents = overdueAllTotalCents,
        overdueInvoices = overdueInvoices
    )
}

fun hasUnassignedCreditEntries(state: FinanceUiState): Boolean =
    state.transactions.any {
        it.tipo == TransactionType.EXPENSE &&
            it.isCredit() &&
            isUnassignedCreditCard(it.cardId, state)
    } || state.fixedBills.any {
        isCreditPaymentMethod(it.formaPagamento) &&
            isUnassignedCreditCard(it.cardId, state)
    }

/**
 * Resolve qual cartão deve ser pré-selecionado pelo FAB `+ Lançar` na aba `Crédito`.
 * - Retorna `null` quando não há nenhum cartão ativo (abre o cadastro de cartão).
 * - Se um cartão ativo está selecionado, retorna ele.
 * - Em `Todos` (ou `UNASSIGNED_CARD_FILTER_ID`), usa o cartão ativo do lançamento de crédito mais recente
 *   ou, na ausência dele, o cartão padrão.
 */
fun resolveCreditFabTargetCardId(
    selectedCardId: String?,
    state: FinanceUiState
): String? {
    val activeCards = activeCreditCardsOf(state)
    if (activeCards.isEmpty()) return null

    val activeIds = activeCards.map { it.id }.toSet()
    val cleanSelected = selectedCardId?.trim().orEmpty()
    if (cleanSelected.isNotEmpty() && cleanSelected != UNASSIGNED_CARD_FILTER_ID && cleanSelected in activeIds) {
        return cleanSelected
    }

    val lastUsedActiveCardId = state.transactions
        .asSequence()
        .filter { it.tipo == TransactionType.EXPENSE && it.isCredit() && it.cardId.trim() in activeIds }
        .maxByOrNull { it.dataIso }
        ?.cardId
        ?.trim()

    return lastUsedActiveCardId
        ?: defaultCreditCardOf(state)?.id
        ?: activeCards.first().id
}

// ============================================================================
// HELPERS PUROS DO PAINEL DA FATURA, REABERTURA E ANTECIPAÇÃO (Fase 2B)
// ============================================================================

enum class InvoiceFilter {
    ALL,
    ONE_SHOT,
    INSTALLMENTS,
    REFUNDS
}

data class InvoiceItemsBundle(
    val transactions: List<TransactionItem>,
    val fixedBills: List<FixedBill>
) {
    val totalCount: Int get() = transactions.size + fixedBills.size
}

fun resolveInvoiceItems(
    invoiceYm: YearMonth,
    state: FinanceUiState,
    selectedCardId: String?,
    filter: InvoiceFilter = InvoiceFilter.ALL,
    today: LocalDate = LocalDate.now(),
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null
): InvoiceItemsBundle {
    val txsInYm = transactionsByMonth?.get(invoiceYm)
        ?: state.transactions.filter { it.effectiveYearMonth() == invoiceYm }
    val scopedTxs = txsInYm
        .filter { tx ->
            tx.tipo == TransactionType.EXPENSE &&
                tx.isCredit() &&
                matchesCreditCardFilter(tx.cardId, selectedCardId, state)
        }
        .sortedWith(compareByDescending<TransactionItem> { it.dataIso }.thenByDescending { it.valor })

    val scopedFixed = activeFixedBillsOf(invoiceYm, state, txsInYm, YearMonth.from(today))
        .filter { bill ->
            isCreditPaymentMethod(bill.formaPagamento) &&
                matchesCreditCardFilter(bill.cardId, selectedCardId, state)
        }
        .sortedBy { it.nome.lowercase() }

    return when (filter) {
        InvoiceFilter.ALL -> InvoiceItemsBundle(scopedTxs, scopedFixed)
        InvoiceFilter.ONE_SHOT -> InvoiceItemsBundle(
            transactions = scopedTxs.filter { tx ->
                tx.creditEntryType in setOf(
                    CreditEntryType.PURCHASE,
                    CreditEntryType.CARRYOVER,
                    CreditEntryType.CHARGE
                ) && tx.installmentGroupId.isBlank()
            },
            fixedBills = scopedFixed
        )
        InvoiceFilter.INSTALLMENTS -> InvoiceItemsBundle(
            transactions = scopedTxs.filter { tx ->
                tx.creditEntryType == CreditEntryType.PURCHASE &&
                    tx.installmentGroupId.isNotBlank()
            },
            fixedBills = emptyList()
        )
        InvoiceFilter.REFUNDS -> InvoiceItemsBundle(
            transactions = scopedTxs.filter { tx ->
                tx.creditEntryType == CreditEntryType.REFUND ||
                    tx.creditEntryType == CreditEntryType.ADVANCE
            },
            fixedBills = emptyList()
        )
    }
}

data class InvoiceCategoryBreakdownItem(
    val category: String,
    val amountCents: Long,
    val percentInt: Int
)

fun calculateInvoiceCategoryBreakdown(
    invoiceYm: YearMonth,
    state: FinanceUiState,
    selectedCardId: String?,
    today: LocalDate = LocalDate.now(),
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null
): List<InvoiceCategoryBreakdownItem> {
    val bundle = resolveInvoiceItems(
        invoiceYm = invoiceYm,
        state = state,
        selectedCardId = selectedCardId,
        filter = InvoiceFilter.ALL,
        today = today,
        transactionsByMonth = transactionsByMonth
    )
    val catMap = linkedMapOf<String, Long>()
    bundle.transactions.forEach { tx ->
        val delta = signedCategoryExpenseCents(tx)
        if (delta != 0L) {
            val cat = CategoryCatalog.normalizeCategory(tx.categoria)
            catMap[cat] = (catMap[cat] ?: 0L) + delta
        }
    }
    bundle.fixedBills.forEach { bill ->
        val cat = CategoryCatalog.normalizeCategory(bill.categoria)
        catMap[cat] = (catMap[cat] ?: 0L) + MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)
    }
    val positiveEntries = catMap.entries
        .filter { it.value > 0L }
        .sortedByDescending { it.value }
    if (positiveEntries.isEmpty()) return emptyList()
    val percents = percentsLargestRemainder(positiveEntries.map { it.value })
    return positiveEntries.mapIndexed { idx, entry ->
        InvoiceCategoryBreakdownItem(
            category = entry.key,
            amountCents = entry.value,
            percentInt = percents.getOrElse(idx) { 0 }
        )
    }
}

fun canReopenInvoiceScope(
    invoiceYm: YearMonth,
    state: FinanceUiState,
    selectedCardId: String?,
    today: LocalDate = LocalDate.now()
): Boolean {
    val ymStr = invoiceYm.toString()
    val hasPayment = state.creditInvoicePayments.any { p ->
        p.invoiceYm == ymStr &&
            (p.kind == CreditPaymentKind.FULL || p.kind == CreditPaymentKind.PARTIAL) &&
            matchesCreditCardFilter(p.cardId, selectedCardId, state)
    }
    if (hasPayment) return true

    val txsInYm = state.transactions.filter { it.effectiveYearMonth() == invoiceYm }
    val hasPaidTx = txsInYm.any { tx ->
        tx.tipo == TransactionType.EXPENSE &&
            tx.isCredit() &&
            tx.status == PaymentStatus.PAID_OR_RECEIVED &&
            matchesCreditCardFilter(tx.cardId, selectedCardId, state)
    }
    if (hasPaidTx) return true

    return activeFixedBillsOf(invoiceYm, state, txsInYm, YearMonth.from(today)).any { bill ->
        isCreditPaymentMethod(bill.formaPagamento) &&
            state.paidFixedKeys.contains("$ymStr|${bill.id}") &&
            matchesCreditCardFilter(bill.cardId, selectedCardId, state)
    }
}

fun reopenRefundBalanceCents(
    invoiceYm: YearMonth,
    state: FinanceUiState,
    selectedCardId: String?,
    today: LocalDate = LocalDate.now()
): Long {
    val ymStr = invoiceYm.toString()
    val matchingPayments = state.creditInvoicePayments.filter { p ->
        p.invoiceYm == ymStr &&
            (p.kind == CreditPaymentKind.FULL || p.kind == CreditPaymentKind.PARTIAL) &&
            matchesCreditCardFilter(p.cardId, selectedCardId, state)
    }
    if (matchingPayments.isNotEmpty()) {
        return matchingPayments
            .fold(BigInteger.ZERO) { acc, p -> acc.add(BigInteger.valueOf(p.amountCents.coerceAtLeast(0L))) }
            .min(BigInteger.valueOf(Long.MAX_VALUE))
            .longValueExact()
    }
    return calculateInvoiceSummary(invoiceYm, state, selectedCardId, today).paidTotalCents
}

fun openTargetInvoicesForAnticipation(
    group: ActiveInstallmentGroup,
    state: FinanceUiState,
    today: LocalDate = LocalDate.now()
): List<YearMonth> {
    val card = resolveCreditCardFor(group.cardId, state)
    val startYm = openInvoiceYearMonthFor(card, today)
    return buildList {
        var ym = startYm
        var attempts = 0
        while (size < 3 && attempts < 6) {
            val isOpen = today.isBefore(invoiceCloseDate(card, ym))
            val hasLaterPending = group.pendingInstallments.any { it.effectiveYearMonth().isAfter(ym) }
            if (isOpen && hasLaterPending) {
                add(ym)
            }
            ym = ym.plusMonths(1)
            attempts += 1
        }
    }
}

data class AnticipatePreview(
    val availableCount: Int,
    val selectedItems: List<TransactionItem>,
    val originalSumCents: Long,
    val finalSumCents: Long
)

fun previewAnticipateInstallments(
    group: ActiveInstallmentGroup,
    count: Int,
    fromEnd: Boolean,
    targetOpenInvoiceYm: YearMonth,
    discountCents: Long
): AnticipatePreview {
    val futurePending = group.pendingInstallments
        .filter { it.effectiveYearMonth().isAfter(targetOpenInvoiceYm) }
        .sortedBy { it.effectiveYearMonth() }
    val safeCount = count.coerceIn(0, futurePending.size)
    val selected = if (safeCount == 0) {
        emptyList()
    } else if (fromEnd) {
        futurePending.takeLast(safeCount)
    } else {
        futurePending.take(safeCount)
    }
    val originalSum = selected.fold(BigInteger.ZERO) { acc, tx ->
        acc.add(BigInteger.valueOf(MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)))
    }.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact()
    val safeDiscount = discountCents.coerceIn(0L, originalSum)
    return AnticipatePreview(
        availableCount = futurePending.size,
        selectedItems = selected,
        originalSumCents = originalSum,
        finalSumCents = (originalSum - safeDiscount).coerceAtLeast(0L)
    )
}

// ============================================================================
// FASE 4: Prévia de Fatura, Simulador "Posso parcelar?" e Fatura por Quinzena
// ============================================================================

enum class TargetInvoiceCycleWarning {
    NONE,
    CLOSED,
    PAID
}

/**
 * Remove o lançamento em edição (e opcionalmente todas as parcelas irmãs) antes de simular
 * o impacto no limite e nas faturas, evitando contagem dupla durante a edição.
 */
internal fun stateWithoutEditedScope(
    state: FinanceUiState,
    editingItem: TransactionItem? = null,
    excludeInstallmentGroup: Boolean = false,
    propagateCardChangeToCardId: String? = null
): FinanceUiState {
    if (editingItem == null) return state
    val gid = editingItem.installmentGroupId.trim()
    val filteredTxs = when {
        excludeInstallmentGroup && gid.isNotBlank() ->
            state.transactions.filterNot { it.installmentGroupId.trim() == gid }
        propagateCardChangeToCardId != null && gid.isNotBlank() ->
            state.transactions.mapNotNull { tx ->
                when {
                    tx.id == editingItem.id -> null
                    tx.installmentGroupId.trim() == gid -> tx.copy(cardId = propagateCardChangeToCardId)
                    else -> tx
                }
            }
        else ->
            state.transactions.filterNot { it.id == editingItem.id }
    }
    return state.copy(transactions = filteredTxs)
}

private fun hasPaidInvoiceRecord(
    cardId: String,
    targetYm: YearMonth,
    state: FinanceUiState
): Boolean {
    val ymStr = targetYm.toString()
    val cleanCardId = cardId.trim()
    return state.creditInvoicePayments.any { pay ->
        pay.invoiceYm == ymStr &&
            (pay.kind == CreditPaymentKind.FULL || pay.kind == CreditPaymentKind.PARTIAL) &&
            matchesCreditCardFilter(pay.cardId, cleanCardId.ifEmpty { UNASSIGNED_CARD_FILTER_ID }, state)
    }
}

/**
 * Verifica se a fatura de destino já está PAGA ou FECHADA (inclusive vencida) na data de referência.
 */
fun evaluateTargetInvoiceCycleWarning(
    card: CreditCard,
    targetYm: YearMonth,
    state: FinanceUiState,
    today: LocalDate = LocalDate.now()
): TargetInvoiceCycleWarning {
    val scopeId = if (state.creditCards.any { it.id == card.id }) card.id else UNASSIGNED_CARD_FILTER_ID
    val summary = calculateInvoiceSummary(
        invoiceYm = targetYm,
        state = state,
        selectedCardId = scopeId,
        today = today
    )
    val closeDate = invoiceCloseDate(card, targetYm)
    val isClosedOrPast = !today.isBefore(closeDate)
    val ymStr = targetYm.toString()
    val hasLegacyPaidItem = state.transactions.any { tx ->
        tx.tipo == TransactionType.EXPENSE &&
            tx.isCredit() &&
            tx.effectiveYearMonth() == targetYm &&
            tx.status == PaymentStatus.PAID_OR_RECEIVED &&
            matchesCreditCardFilter(tx.cardId, scopeId, state)
    } || state.fixedBills.any { bill ->
        isCreditPaymentMethod(bill.formaPagamento) &&
            state.paidFixedKeys.contains("$ymStr|${bill.id}") &&
            matchesCreditCardFilter(bill.cardId, scopeId, state)
    }
    val isActuallyPaid = hasPaidInvoiceRecord(card.id, targetYm, state) ||
        (hasLegacyPaidItem && summary.pendingItemCount == 0) ||
        (isClosedOrPast && summary.status == InvoiceStatus.PAID)
    if (isActuallyPaid) {
        return TargetInvoiceCycleWarning.PAID
    }
    if (
        summary.status == InvoiceStatus.CLOSED ||
        summary.status == InvoiceStatus.OVERDUE ||
        isClosedOrPast
    ) {
        return TargetInvoiceCycleWarning.CLOSED
    }
    return TargetInvoiceCycleWarning.NONE
}

data class CreditPurchaseInvoicePreview(
    val cardId: String,
    val cardName: String,
    val hasConfiguredCard: Boolean,
    val suggestedYm: YearMonth,
    val targetYm: YearMonth,
    val isManuallyAdjusted: Boolean,
    val isOnOrAfterClosingDay: Boolean,
    val closeDate: LocalDate,
    val dueDate: LocalDate,
    val effectiveOverdueDate: LocalDate,
    val cycleWarning: TargetInvoiceCycleWarning,
    val installmentsCount: Int,
    val totalPurchaseCents: Long,
    val firstInstallmentCents: Long,
    val lastInvoiceYm: YearMonth,
    val targetInvoiceBeforeCents: Long,
    val targetInvoiceAfterCents: Long,
    val hasLimitConfigured: Boolean,
    val limitCents: Long,
    val availableLimitBeforeCents: Long,
    val availableLimitAfterCents: Long,
    val overLimitAfterCents: Long,
    val exceedsLimitAfter: Boolean
)

/**
 * Prévia em tempo real de "Vai cair em qual fatura?" (Item 1 da Fase 4).
 * Remove o lançamento sendo editado (e parcelas irmãs quando aplicável) antes de calcular
 * a fatura de destino e o limite restante.
 */
fun previewCreditPurchaseImpact(
    state: FinanceUiState,
    card: CreditCard,
    purchaseDate: LocalDate,
    targetYm: YearMonth,
    totalPurchaseCents: Long,
    installmentsCount: Int = 1,
    draftStatus: PaymentStatus = PaymentStatus.PENDING,
    editingItem: TransactionItem? = null,
    excludeInstallmentGroup: Boolean = false,
    propagateCardChangeToSiblings: Boolean = false,
    today: LocalDate = LocalDate.now()
): CreditPurchaseInvoicePreview {
    val safeTotalCents = totalPurchaseCents.coerceAtLeast(0L)
    val safeInstallments = installmentsCount.coerceAtLeast(1)
    val hasConfiguredCard = state.creditCards.any { it.id == card.id }
    val cleanState = stateWithoutEditedScope(
        state = state,
        editingItem = editingItem,
        excludeInstallmentGroup = excludeInstallmentGroup,
        propagateCardChangeToCardId = if (propagateCardChangeToSiblings && hasConfiguredCard) card.id else null
    )

    val suggestedYm = calcularFaturaSugerida(purchaseDate, card.diaFechamento, card.diaVencimento)
    val purchaseYm = YearMonth.from(purchaseDate)
    val purchaseCloseDate = invoiceCloseDate(card, purchaseYm)
    val isOnOrAfterClosingDay = !purchaseDate.isBefore(purchaseCloseDate)

    val closeDate = invoiceCloseDate(card, targetYm)
    val dueDate = invoiceDueDate(card, targetYm)
    val effectiveOverdueDate = effectiveOverdueCutoffDate(dueDate)
    val cycleWarning = evaluateTargetInvoiceCycleWarning(card, targetYm, cleanState, today)

    val firstInstallmentCents = if (safeTotalCents <= 0L) {
        0L
    } else if (safeInstallments == 1) {
        safeTotalCents
    } else {
        val plan = calcularPlanoParcelamento(MoneyUtil.fromCents(safeTotalCents), safeInstallments)
        MoneyUtil.toCents(plan.valores.first()).coerceAtLeast(0L)
    }

    val scopeId = if (hasConfiguredCard) card.id else UNASSIGNED_CARD_FILTER_ID
    val targetSummaryBefore = calculateInvoiceSummary(
        invoiceYm = targetYm,
        state = cleanState,
        selectedCardId = scopeId,
        today = today
    )
    val targetInvoiceAfterCents = BigInteger.valueOf(targetSummaryBefore.rawNetCents)
        .add(BigInteger.valueOf(firstInstallmentCents))
        .max(BigInteger.ZERO)
        .min(BigInteger.valueOf(Long.MAX_VALUE))
        .longValueExact()

    val limitBefore = if (hasConfiguredCard) {
        calculateCreditLimitSummary(cleanState, card.id, today)
    } else null

    val hasLimitConfigured = limitBefore != null && limitBefore.limitCents > 0L
    val limitCents = limitBefore?.limitCents ?: 0L
    val availableBefore = limitBefore?.availableLimitCents ?: 0L
    val rawUsedBeforeBi = BigInteger.valueOf(limitBefore?.rawUsedLimitCents ?: 0L)
    val addedUsedBi = if (draftStatus == PaymentStatus.PENDING) {
        BigInteger.valueOf(safeTotalCents)
    } else {
        BigInteger.ZERO
    }
    val usedAfterBi = rawUsedBeforeBi.add(addedUsedBi).max(BigInteger.ZERO)
    val limitBi = BigInteger.valueOf(limitCents)
    val availableAfterBi = if (hasLimitConfigured) limitBi.subtract(usedAfterBi).max(BigInteger.ZERO) else BigInteger.ZERO
    val overAfterBi = if (hasLimitConfigured) usedAfterBi.subtract(limitBi).max(BigInteger.ZERO) else BigInteger.ZERO

    return CreditPurchaseInvoicePreview(
        cardId = if (hasConfiguredCard) card.id else "",
        cardName = card.nome,
        hasConfiguredCard = hasConfiguredCard,
        suggestedYm = suggestedYm,
        targetYm = targetYm,
        isManuallyAdjusted = targetYm != suggestedYm,
        isOnOrAfterClosingDay = isOnOrAfterClosingDay,
        closeDate = closeDate,
        dueDate = dueDate,
        effectiveOverdueDate = effectiveOverdueDate,
        cycleWarning = cycleWarning,
        installmentsCount = safeInstallments,
        totalPurchaseCents = safeTotalCents,
        firstInstallmentCents = firstInstallmentCents,
        lastInvoiceYm = targetYm.plusMonths((safeInstallments - 1).toLong()),
        targetInvoiceBeforeCents = targetSummaryBefore.totalCents,
        targetInvoiceAfterCents = targetInvoiceAfterCents,
        hasLimitConfigured = hasLimitConfigured,
        limitCents = limitCents,
        availableLimitBeforeCents = availableBefore,
        availableLimitAfterCents = availableAfterBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        overLimitAfterCents = overAfterBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        exceedsLimitAfter = overAfterBi > BigInteger.ZERO
    )
}

data class SimulatedInstallmentMonthImpact(
    val invoiceYm: YearMonth,
    val installmentIndex: Int,
    val installmentAmountCents: Long,
    val currentCardInvoiceCents: Long,
    val newCardInvoiceCents: Long,
    val currentAllInvoicesCents: Long,
    val newAllInvoicesCents: Long,
    val baseIncomeCents: Long,
    val commitmentBefore: CreditIncomeCommitment,
    val commitmentAfter: CreditIncomeCommitment,
    val cycleWarning: TargetInvoiceCycleWarning
)

data class InstallmentSimulationResult(
    val cardId: String,
    val cardName: String,
    val hasConfiguredCard: Boolean,
    val totalPurchaseCents: Long,
    val installmentsCount: Int,
    val baseInstallmentCents: Long,
    val lastInstallmentCents: Long,
    val hasDifferentLastInstallment: Boolean,
    val firstInvoiceYm: YearMonth,
    val lastInvoiceYm: YearMonth,
    val firstInvoiceDueDate: LocalDate,
    val firstInvoiceWarning: TargetInvoiceCycleWarning,
    val hasAnyClosedOrPaidInvoice: Boolean,
    val hasLimitConfigured: Boolean,
    val limitCents: Long,
    val usedLimitBeforeCents: Long,
    val usedLimitAfterCents: Long,
    val availableLimitBeforeCents: Long,
    val availableLimitAfterCents: Long,
    val overLimitAfterCents: Long,
    val exceedsLimitAfter: Boolean,
    val monthImpacts: List<SimulatedInstallmentMonthImpact>,
    val worstMonthImpact: SimulatedInstallmentMonthImpact?
)

private fun buildIncomeCommitmentForTotals(
    invoicesTotalCents: Long,
    baseIncomeCents: Long
): CreditIncomeCommitment {
    val safeInvoices = invoicesTotalCents.coerceAtLeast(0L)
    val safeIncome = baseIncomeCents.coerceAtLeast(0L)
    val invBi = BigInteger.valueOf(safeInvoices)
    val incBi = BigInteger.valueOf(safeIncome)
    val level = when {
        safeInvoices <= 0L -> IncomeCommitmentLevel.SAFE
        safeIncome <= 0L -> IncomeCommitmentLevel.CRITICAL
        invBi.multiply(BigInteger.valueOf(100L)) < incBi.multiply(BigInteger.valueOf(30L)) -> IncomeCommitmentLevel.SAFE
        invBi.multiply(BigInteger.valueOf(100L)) < incBi.multiply(BigInteger.valueOf(50L)) -> IncomeCommitmentLevel.WARNING
        else -> IncomeCommitmentLevel.CRITICAL
    }
    val pct = when {
        safeInvoices <= 0L -> 0
        safeIncome <= 0L -> 100
        else -> invBi.multiply(BigInteger.valueOf(100L))
            .divide(incBi)
            .min(BigInteger.valueOf(Int.MAX_VALUE.toLong()))
            .toInt()
    }
    return CreditIncomeCommitment(
        invoicesTotalCents = safeInvoices,
        baseIncomeCents = safeIncome,
        percentInt = pct,
        level = level
    )
}

/**
 * Simulador "Posso parcelar?" (Item 2 da Fase 4). Somente leitura — nunca persiste nada.
 * Quando [editingItem] é informado, remove seu valor antigo (e as parcelas irmãs se
 * [excludeInstallmentGroup] == true) antes de calcular limite e faturas projetadas.
 */
fun simulateInstallmentPurchase(
    state: FinanceUiState,
    card: CreditCard,
    totalPurchaseCents: Long,
    installmentsCount: Int,
    purchaseDate: LocalDate,
    editingItem: TransactionItem? = null,
    excludeInstallmentGroup: Boolean = false,
    today: LocalDate = LocalDate.now()
): InstallmentSimulationResult {
    val safeTotalCents = totalPurchaseCents.coerceAtLeast(0L)
    val safeInstallments = installmentsCount.coerceIn(1, 48)
    val hasConfiguredCard = state.creditCards.any { it.id == card.id }
    val cleanState = stateWithoutEditedScope(
        state = state,
        editingItem = editingItem,
        excludeInstallmentGroup = excludeInstallmentGroup
    )
    val scopeId = if (hasConfiguredCard) card.id else UNASSIGNED_CARD_FILTER_ID
    val firstInvoiceYm = calcularFaturaSugerida(purchaseDate, card.diaFechamento, card.diaVencimento)
    val lastInvoiceYm = firstInvoiceYm.plusMonths((safeInstallments - 1).toLong())
    val firstDueDate = invoiceDueDate(card, firstInvoiceYm)

    val plan = calcularPlanoParcelamento(MoneyUtil.fromCents(safeTotalCents), safeInstallments)
    val limitBefore = if (hasConfiguredCard) {
        calculateCreditLimitSummary(cleanState, card.id, today)
    } else null
    val hasLimitConfigured = limitBefore != null && limitBefore.limitCents > 0L
    val limitCents = limitBefore?.limitCents ?: 0L
    val rawUsedBeforeBi = BigInteger.valueOf(limitBefore?.rawUsedLimitCents ?: 0L)
    val usedAfterBi = rawUsedBeforeBi.add(BigInteger.valueOf(safeTotalCents)).max(BigInteger.ZERO)
    val limitBi = BigInteger.valueOf(limitCents)
    val availAfterBi = if (hasLimitConfigured) limitBi.subtract(usedAfterBi).max(BigInteger.ZERO) else BigInteger.ZERO
    val overAfterBi = if (hasLimitConfigured) usedAfterBi.subtract(limitBi).max(BigInteger.ZERO) else BigInteger.ZERO

    val hojeYm = YearMonth.from(today)
    val impacts = plan.valores.mapIndexed { idx, installmentBd ->
        val ym = firstInvoiceYm.plusMonths(idx.toLong())
        val installmentCents = MoneyUtil.toCents(installmentBd).coerceAtLeast(0L)
        val cardSummary = calculateInvoiceSummary(ym, cleanState, scopeId, today)
        val allSummary = calculateInvoiceSummary(ym, cleanState, null, today)
        val newCardCents = BigInteger.valueOf(cardSummary.rawNetCents)
            .add(BigInteger.valueOf(installmentCents))
            .max(BigInteger.ZERO)
            .min(BigInteger.valueOf(Long.MAX_VALUE))
            .longValueExact()
        val deltaCardCents = (newCardCents - cardSummary.totalCents).coerceAtLeast(0L)
        val newAllCents = BigInteger.valueOf(allSummary.totalCents)
            .add(BigInteger.valueOf(deltaCardCents))
            .min(BigInteger.valueOf(Long.MAX_VALUE))
            .longValueExact()

        val txsDoMes = cleanState.transactions.filter { it.effectiveYearMonth() == ym }
        val baseIncomeCents = baseIncomeCentsOf(cleanState, txsDoMes, mesAtual = ym, hojeYm = hojeYm)
        val beforeCommit = buildIncomeCommitmentForTotals(allSummary.totalCents, baseIncomeCents)
        val afterCommit = buildIncomeCommitmentForTotals(newAllCents, baseIncomeCents)
        val warning = evaluateTargetInvoiceCycleWarning(card, ym, cleanState, today)

        SimulatedInstallmentMonthImpact(
            invoiceYm = ym,
            installmentIndex = idx + 1,
            installmentAmountCents = installmentCents,
            currentCardInvoiceCents = cardSummary.totalCents,
            newCardInvoiceCents = newCardCents,
            currentAllInvoicesCents = allSummary.totalCents,
            newAllInvoicesCents = newAllCents,
            baseIncomeCents = baseIncomeCents,
            commitmentBefore = beforeCommit,
            commitmentAfter = afterCommit,
            cycleWarning = warning
        )
    }

    val worstMonth = impacts.maxWithOrNull(
        compareBy<SimulatedInstallmentMonthImpact> { it.commitmentAfter.level.ordinal }
            .thenBy { it.commitmentAfter.percentInt }
            .thenBy { it.newAllInvoicesCents }
            .thenByDescending { -it.invoiceYm.toEpochDayStart() }
    )

    return InstallmentSimulationResult(
        cardId = if (hasConfiguredCard) card.id else "",
        cardName = card.nome,
        hasConfiguredCard = hasConfiguredCard,
        totalPurchaseCents = safeTotalCents,
        installmentsCount = safeInstallments,
        baseInstallmentCents = MoneyUtil.toCents(plan.baseValor).coerceAtLeast(0L),
        lastInstallmentCents = MoneyUtil.toCents(plan.lastValor).coerceAtLeast(0L),
        hasDifferentLastInstallment = plan.hasDifferentLastInstallment,
        firstInvoiceYm = firstInvoiceYm,
        lastInvoiceYm = lastInvoiceYm,
        firstInvoiceDueDate = firstDueDate,
        firstInvoiceWarning = impacts.firstOrNull()?.cycleWarning ?: TargetInvoiceCycleWarning.NONE,
        hasAnyClosedOrPaidInvoice = impacts.any { it.cycleWarning != TargetInvoiceCycleWarning.NONE },
        hasLimitConfigured = hasLimitConfigured,
        limitCents = limitCents,
        usedLimitBeforeCents = limitBefore?.usedLimitCents ?: 0L,
        usedLimitAfterCents = usedAfterBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        availableLimitBeforeCents = limitBefore?.availableLimitCents ?: 0L,
        availableLimitAfterCents = availAfterBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        overLimitAfterCents = overAfterBi.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(),
        exceedsLimitAfter = overAfterBi > BigInteger.ZERO,
        monthImpacts = impacts,
        worstMonthImpact = worstMonth
    )
}

private fun YearMonth.toEpochDayStart(): Long = atDay(1).toEpochDay()

// ============================================================================
// Item 3 da Fase 4: Fatura por Quinzena (sem dupla contagem e reserva realista)
// ============================================================================

enum class InvoiceCoverageMode {
    EMPTY,
    PAID,
    NO_INCOME,
    MONTHLY_SINGLE,
    QUINZENAL
}

enum class QuinzenaReserveStatus {
    NOT_NEEDED,
    FULL_RESERVE_POSSIBLE,
    PARTIAL_RESERVE_ONLY,
    NO_SURPLUS,
    PREVIOUS_PASSED
}

data class QuinzenaInvoiceCoverageBucket(
    val quinzenaIndex: Int, // 1 ou 2 (0 em modo mensal único)
    val label: String,
    val dueDate: LocalDate?,
    val selectedInvoiceCents: Long,
    val allInvoicesInQuinzenaCents: Long,
    val cardsCountInQuinzena: Int,
    val plannedIncomeCents: Long,
    val otherExpensesCents: Long,
    val surplusAfterAllCents: Long,
    val isCovered: Boolean,
    val shortfallCents: Long,
    val previousPeriodLabel: String,
    val previousPeriodSurplusCents: Long,
    val suggestedReserveCents: Long,
    val uncoveredShortfallCents: Long,
    val reserveStatus: QuinzenaReserveStatus
)

data class CreditInvoiceQuinzenaCoverage(
    val mode: InvoiceCoverageMode,
    val invoiceYm: YearMonth,
    val paidDate: LocalDate? = null,
    val paidQuinzenaIndex: Int? = null,
    val buckets: List<QuinzenaInvoiceCoverageBucket> = emptyList()
)

private data class QuinzenaCashSnapshot(
    val mes: YearMonth,
    val diaInicioQ2: Int,
    val diaFimQ1: Int,
    val q1IsClosed: Boolean,
    val q2IsClosed: Boolean,
    val incomeQ1Cents: Long,
    val incomeQ2Cents: Long,
    val nonCreditOutflowQ1Cents: Long,
    val nonCreditOutflowQ2Cents: Long,
    val creditOutflowQ1Cents: Long,
    val creditOutflowQ2Cents: Long,
    val totalInvoicesInQ1Cents: Long,
    val totalInvoicesInQ2Cents: Long,
    val scopesInQ1: Set<String>,
    val scopesInQ2: Set<String>,
    val invoiceCentsByScope: Map<String, Pair<Int, Long>>
) {
    val totalOutflowQ1Cents: Long get() = nonCreditOutflowQ1Cents + creditOutflowQ1Cents
    val totalOutflowQ2Cents: Long get() = nonCreditOutflowQ2Cents + creditOutflowQ2Cents
    val surplusQ1Cents: Long get() = incomeQ1Cents - totalOutflowQ1Cents
    val surplusQ2Cents: Long get() = incomeQ2Cents - totalOutflowQ2Cents
    val totalIncomeMonthCents: Long get() = incomeQ1Cents + incomeQ2Cents
    val totalOutflowMonthCents: Long get() = totalOutflowQ1Cents + totalOutflowQ2Cents
}

private fun allCreditScopesForMonth(state: FinanceUiState): List<String> = buildList {
    state.creditCards.forEach { add(it.id) }
    val hasUnassigned = state.transactions.any {
        it.tipo == TransactionType.EXPENSE && it.isCredit() && isUnassignedCreditCard(it.cardId, state)
    } || state.fixedBills.any {
        isCreditPaymentMethod(it.formaPagamento) && isUnassignedCreditCard(it.cardId, state)
    }
    if (hasUnassigned) add(UNASSIGNED_CARD_FILTER_ID)
}

/**
 * Calcula entradas e saídas previstas por quinzena com 3 baldes mutuamente exclusivos:
 * 1) Contas fixas NÃO-crédito;
 * 2) Despesas variáveis NÃO-crédito;
 * 3) Todas as faturas de crédito (TODOS os cartões + sem cartão) e pagamentos de fatura com data no mês.
 * Garante que nenhuma fatura e nenhuma conta fixa no crédito seja descontada duas vezes.
 */
private fun computeQuinzenaCashSnapshot(
    ym: YearMonth,
    state: FinanceUiState,
    today: LocalDate,
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null
): QuinzenaCashSnapshot {
    val hojeYm = YearMonth.from(today)
    val lengthOfMonth = ym.lengthOfMonth()
    val fallbackDate = ym.atDay(1)
    val txsDoMes = transactionsByMonth?.get(ym)
        ?: state.transactions.filter { it.effectiveYearMonth() == ym }
    val plan = calcularPlanoOrcamentoQuinzenal(
        mesAtual = ym,
        state = state,
        txsPreFiltradas = txsDoMes,
        hoje = today
    )
    val diaInicioQ2 = plan.splitDayQ2.coerceIn(2, lengthOfMonth)
    val diaFimQ1 = (diaInicioQ2 - 1).coerceAtLeast(1)

    // Balde 1: fixas NÃO-crédito
    val nonCreditFixed = activeFixedBillsOf(ym, state, txsDoMes, hojeYm)
        .filterNot { isCreditPaymentMethod(it.formaPagamento) }
    var nonCreditOutflowQ1 = 0L
    var nonCreditOutflowQ2 = 0L
    nonCreditFixed.forEach { bill ->
        val day = effectiveFixedBillCashDay(bill, state).coerceIn(1, lengthOfMonth)
        val cents = MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)
        if (day <= diaFimQ1) nonCreditOutflowQ1 += cents else nonCreditOutflowQ2 += cents
    }

    // Balde 2: despesas variáveis NÃO-crédito
    txsDoMes.forEach { tx ->
        if (tx.tipo == TransactionType.EXPENSE && !tx.isCredit()) {
            val day = runCatching { LocalDate.parse(tx.dataIso.trim().take(10)).dayOfMonth }
                .getOrElse { fallbackDate.dayOfMonth }
                .coerceIn(1, lengthOfMonth)
            val cents = MoneyUtil.toCents(tx.valor).coerceAtLeast(0L)
            if (day <= diaFimQ1) nonCreditOutflowQ1 += cents else nonCreditOutflowQ2 += cents
        }
    }

    // Balde 3: pagamentos reais de fatura cuja data cai neste mês (uma única vez!)
    var creditOutflowQ1 = 0L
    var creditOutflowQ2 = 0L
    val ymStr = ym.toString()
    val scopesInQ1 = linkedSetOf<String>()
    val scopesInQ2 = linkedSetOf<String>()
    var totalInvoicesInQ1 = 0L
    var totalInvoicesInQ2 = 0L

    state.creditInvoicePayments.forEach { pay ->
        val payDate = runCatching { LocalDate.parse(pay.paymentDateIso.trim().take(10)) }.getOrNull()
        if (payDate != null && YearMonth.from(payDate) == ym && pay.amountCents > 0L) {
            if (payDate.dayOfMonth <= diaFimQ1) creditOutflowQ1 += pay.amountCents
            else creditOutflowQ2 += pay.amountCents
        }
    }

    val invoiceCentsByScope = linkedMapOf<String, Pair<Int, Long>>()
    val scopes = allCreditScopesForMonth(state)
    scopes.forEach { scopeId ->
        val summary = calculateInvoiceSummary(ym, state, scopeId, today, transactionsByMonth)
        val cardForDates = if (scopeId == UNASSIGNED_CARD_FILTER_ID) {
            resolveCreditCardFor("", state)
        } else {
            state.creditCards.firstOrNull { it.id == scopeId } ?: resolveCreditCardFor(scopeId, state)
        }
        val dueDay = (summary.dueDate?.dayOfMonth ?: cardForDates.diaVencimento).coerceIn(1, lengthOfMonth)
        val qIdx = if (dueDay <= diaFimQ1) 1 else 2

        val paymentsForScopeAndYm = state.creditInvoicePayments.filter { pay ->
            pay.invoiceYm == ymStr &&
                matchesCreditCardFilter(pay.cardId, scopeId, state)
        }
        val hasFullOrPartialPaymentRecord = paymentsForScopeAndYm.any {
            it.kind == CreditPaymentKind.FULL || it.kind == CreditPaymentKind.PARTIAL
        }
        val paidInSameMonthCents = paymentsForScopeAndYm.sumOf { pay ->
            val pDate = runCatching { LocalDate.parse(pay.paymentDateIso.trim().take(10)) }.getOrNull()
            if (pDate != null && YearMonth.from(pDate) == ym) pay.amountCents.coerceAtLeast(0L) else 0L
        }

        // Valor da fatura que cai nesta quinzena (pendente + já pago neste mês, ou total legado se paga sem registro)
        val invoiceAmountForQuinzena = when {
            summary.pendingTotalCents > 0L -> {
                if (qIdx == 1) creditOutflowQ1 += summary.pendingTotalCents
                else creditOutflowQ2 += summary.pendingTotalCents
                summary.pendingTotalCents + paidInSameMonthCents
            }
            summary.status == InvoiceStatus.PAID && !hasFullOrPartialPaymentRecord && summary.totalCents > 0L -> {
                if (qIdx == 1) creditOutflowQ1 += summary.totalCents
                else creditOutflowQ2 += summary.totalCents
                summary.totalCents
            }
            paidInSameMonthCents > 0L -> paidInSameMonthCents
            else -> 0L
        }

        if (invoiceAmountForQuinzena > 0L) {
            invoiceCentsByScope[scopeId] = qIdx to invoiceAmountForQuinzena
            if (qIdx == 1) {
                totalInvoicesInQ1 += invoiceAmountForQuinzena
                scopesInQ1.add(scopeId)
            } else {
                totalInvoicesInQ2 += invoiceAmountForQuinzena
                scopesInQ2.add(scopeId)
            }
        }
    }

    return QuinzenaCashSnapshot(
        mes = ym,
        diaInicioQ2 = diaInicioQ2,
        diaFimQ1 = diaFimQ1,
        q1IsClosed = plan.q1.isClosed,
        q2IsClosed = plan.q2.isClosed,
        incomeQ1Cents = MoneyUtil.toCents(plan.q1.incomePlanned).coerceAtLeast(0L),
        incomeQ2Cents = MoneyUtil.toCents(plan.q2.incomePlanned).coerceAtLeast(0L),
        nonCreditOutflowQ1Cents = nonCreditOutflowQ1,
        nonCreditOutflowQ2Cents = nonCreditOutflowQ2,
        creditOutflowQ1Cents = creditOutflowQ1,
        creditOutflowQ2Cents = creditOutflowQ2,
        totalInvoicesInQ1Cents = totalInvoicesInQ1,
        totalInvoicesInQ2Cents = totalInvoicesInQ2,
        scopesInQ1 = scopesInQ1,
        scopesInQ2 = scopesInQ2,
        invoiceCentsByScope = invoiceCentsByScope
    )
}

private fun formatMesCurtoLower(ym: YearMonth): String {
    val nome = ym.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.forLanguageTag("pt-BR"))
        .replace(".", "")
        .replaceFirstChar { it.uppercase(java.util.Locale.forLanguageTag("pt-BR")) }
    return "$nome/${ym.year.toString().takeLast(2)}"
}

/**
 * Calcula a cobertura da fatura pela quinzena (Item 3 da Fase 4), respeitando:
 * - Soma TODAS as faturas de TODOS os cartões na mesma quinzena, mesmo com um só cartão selecionado;
 * - Nunca desconta a mesma fatura nem contas fixas no crédito duas vezes;
 * - Sugere reserva na quinzena anterior limitada exatamente à sobra real dela (ou omite sugestão
 *   se ela não tiver sobra suficiente ou já tiver encerrado).
 */
fun calculateCreditInvoiceQuinzenaCoverage(
    invoiceYm: YearMonth,
    state: FinanceUiState,
    selectedCardId: String? = null,
    today: LocalDate = LocalDate.now(),
    transactionsByMonth: Map<YearMonth, List<TransactionItem>>? = null
): CreditInvoiceQuinzenaCoverage {
    val cleanSelected = selectedCardId?.trim().orEmpty().takeIf { it.isNotEmpty() }
    val scopeSummary = calculateInvoiceSummary(
        invoiceYm = invoiceYm,
        state = state,
        selectedCardId = cleanSelected,
        today = today,
        transactionsByMonth = transactionsByMonth
    )

    if (scopeSummary.status == InvoiceStatus.EMPTY) {
        return CreditInvoiceQuinzenaCoverage(mode = InvoiceCoverageMode.EMPTY, invoiceYm = invoiceYm)
    }

    val snap = computeQuinzenaCashSnapshot(invoiceYm, state, today, transactionsByMonth)
    val ymStr = invoiceYm.toString()

    if (scopeSummary.status == InvoiceStatus.PAID) {
        val lastPayDate = state.creditInvoicePayments
            .filter { pay ->
                pay.invoiceYm == ymStr &&
                    (pay.kind == CreditPaymentKind.FULL || pay.kind == CreditPaymentKind.PARTIAL) &&
                    (cleanSelected == null || matchesCreditCardFilter(pay.cardId, cleanSelected, state))
            }
            .mapNotNull { runCatching { LocalDate.parse(it.paymentDateIso.trim().take(10)) }.getOrNull() }
            .maxOrNull()
        val paidQ = lastPayDate?.let { d ->
            val pSnap = if (YearMonth.from(d) == invoiceYm) snap else computeQuinzenaCashSnapshot(YearMonth.from(d), state, today, transactionsByMonth)
            if (d.dayOfMonth <= pSnap.diaFimQ1) 1 else 2
        }
        return CreditInvoiceQuinzenaCoverage(
            mode = InvoiceCoverageMode.PAID,
            invoiceYm = invoiceYm,
            paidDate = lastPayDate,
            paidQuinzenaIndex = paidQ
        )
    }

    if (snap.totalIncomeMonthCents <= 0L) {
        return CreditInvoiceQuinzenaCoverage(mode = InvoiceCoverageMode.NO_INCOME, invoiceYm = invoiceYm)
    }

    if (state.settings.mensalUnico) {
        val totalInvMonth = snap.totalInvoicesInQ1Cents + snap.totalInvoicesInQ2Cents
        val cardsCount = (snap.scopesInQ1 + snap.scopesInQ2).size
        val surplus = snap.totalIncomeMonthCents - snap.totalOutflowMonthCents
        val shortfall = (-surplus).coerceAtLeast(0L)
        val bucket = QuinzenaInvoiceCoverageBucket(
            quinzenaIndex = 0,
            label = "Mês",
            dueDate = scopeSummary.dueDate,
            selectedInvoiceCents = scopeSummary.pendingTotalCents,
            allInvoicesInQuinzenaCents = totalInvMonth,
            cardsCountInQuinzena = cardsCount,
            plannedIncomeCents = snap.totalIncomeMonthCents,
            otherExpensesCents = (snap.totalOutflowMonthCents - totalInvMonth).coerceAtLeast(0L),
            surplusAfterAllCents = surplus,
            isCovered = shortfall == 0L,
            shortfallCents = shortfall,
            previousPeriodLabel = "",
            previousPeriodSurplusCents = 0L,
            suggestedReserveCents = 0L,
            uncoveredShortfallCents = shortfall,
            reserveStatus = if (shortfall == 0L) QuinzenaReserveStatus.NOT_NEEDED else QuinzenaReserveStatus.NO_SURPLUS
        )
        return CreditInvoiceQuinzenaCoverage(
            mode = InvoiceCoverageMode.MONTHLY_SINGLE,
            invoiceYm = invoiceYm,
            buckets = listOf(bucket)
        )
    }

    fun buildQuinzenaBucket(qIdx: Int, selectedCents: Long, dueDate: LocalDate?): QuinzenaInvoiceCoverageBucket {
        val income = if (qIdx == 1) snap.incomeQ1Cents else snap.incomeQ2Cents
        val totalOut = if (qIdx == 1) snap.totalOutflowQ1Cents else snap.totalOutflowQ2Cents
        val allInv = if (qIdx == 1) snap.totalInvoicesInQ1Cents else snap.totalInvoicesInQ2Cents
        val cardsCount = if (qIdx == 1) snap.scopesInQ1.size else snap.scopesInQ2.size
        val surplus = income - totalOut
        val shortfall = (-surplus).coerceAtLeast(0L)

        var prevLabel = ""
        var prevSurplus = 0L
        var suggestedReserve = 0L
        var uncovered = shortfall
        var reserveStatus = QuinzenaReserveStatus.NOT_NEEDED

        if (shortfall > 0L) {
            val prevClosed: Boolean
            if (qIdx == 2) {
                prevLabel = "1ª quinzena"
                prevClosed = snap.q1IsClosed
                prevSurplus = snap.surplusQ1Cents.coerceAtLeast(0L)
            } else {
                val prevYm = invoiceYm.minusMonths(1)
                val prevSnap = computeQuinzenaCashSnapshot(prevYm, state, today, transactionsByMonth)
                prevLabel = "2ª quinzena de ${formatMesCurtoLower(prevYm)}"
                prevClosed = prevSnap.q2IsClosed
                prevSurplus = prevSnap.surplusQ2Cents.coerceAtLeast(0L)
            }
            when {
                prevClosed -> {
                    reserveStatus = QuinzenaReserveStatus.PREVIOUS_PASSED
                    suggestedReserve = 0L
                    uncovered = shortfall
                }
                prevSurplus <= 0L -> {
                    reserveStatus = QuinzenaReserveStatus.NO_SURPLUS
                    suggestedReserve = 0L
                    uncovered = shortfall
                }
                prevSurplus >= shortfall -> {
                    reserveStatus = QuinzenaReserveStatus.FULL_RESERVE_POSSIBLE
                    suggestedReserve = shortfall
                    uncovered = 0L
                }
                else -> {
                    reserveStatus = QuinzenaReserveStatus.PARTIAL_RESERVE_ONLY
                    suggestedReserve = prevSurplus
                    uncovered = shortfall - prevSurplus
                }
            }
        }

        return QuinzenaInvoiceCoverageBucket(
            quinzenaIndex = qIdx,
            label = if (qIdx == 1) "1ª quinzena" else "2ª quinzena",
            dueDate = dueDate,
            selectedInvoiceCents = selectedCents,
            allInvoicesInQuinzenaCents = allInv,
            cardsCountInQuinzena = cardsCount,
            plannedIncomeCents = income,
            otherExpensesCents = (totalOut - allInv).coerceAtLeast(0L),
            surplusAfterAllCents = surplus,
            isCovered = shortfall == 0L,
            shortfallCents = shortfall,
            previousPeriodLabel = prevLabel,
            previousPeriodSurplusCents = prevSurplus,
            suggestedReserveCents = suggestedReserve,
            uncoveredShortfallCents = uncovered,
            reserveStatus = reserveStatus
        )
    }

    val buckets = if (cleanSelected != null) {
        val cardForDates = if (cleanSelected == UNASSIGNED_CARD_FILTER_ID) {
            resolveCreditCardFor("", state)
        } else {
            state.creditCards.firstOrNull { it.id == cleanSelected } ?: resolveCreditCardFor(cleanSelected, state)
        }
        val dueDate = scopeSummary.dueDate ?: invoiceDueDate(cardForDates, invoiceYm)
        val qIdx = if (dueDate.dayOfMonth <= snap.diaFimQ1) 1 else 2
        listOf(buildQuinzenaBucket(qIdx, scopeSummary.pendingTotalCents, dueDate))
    } else {
        buildList {
            if (snap.scopesInQ1.isNotEmpty()) {
                add(buildQuinzenaBucket(1, snap.totalInvoicesInQ1Cents, null))
            }
            if (snap.scopesInQ2.isNotEmpty()) {
                add(buildQuinzenaBucket(2, snap.totalInvoicesInQ2Cents, null))
            }
        }
    }

    return CreditInvoiceQuinzenaCoverage(
        mode = InvoiceCoverageMode.QUINZENAL,
        invoiceYm = invoiceYm,
        buckets = buckets
    )
}
