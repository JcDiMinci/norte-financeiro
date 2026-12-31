package com.financasquinzenal.app.domain.rules

import com.financasquinzenal.app.domain.model.BudgetStatus
import com.financasquinzenal.app.domain.model.CategoryBudgetAllocation
import com.financasquinzenal.app.domain.model.CategoryBudgetProgress
import com.financasquinzenal.app.domain.model.CategoryCatalog
import com.financasquinzenal.app.domain.model.CategoryKey
import com.financasquinzenal.app.domain.model.CategoryLayer
import com.financasquinzenal.app.domain.model.FinanceUiState
import com.financasquinzenal.app.domain.model.FixedBill
import com.financasquinzenal.app.domain.model.TransactionItem
import com.financasquinzenal.app.domain.model.TransactionType
import com.financasquinzenal.app.domain.util.MoneyUtil
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

data class BudgetLine(
    val key: String,
    val label: String,
    val categoryKey: CategoryKey,
    val layer: CategoryLayer,
    val plannedCents: Long,
    val spentCents: Long,
    val floorCents: Long? = null,
    val percentOfAvailable: Int,
    val status: BudgetStatus,
    val bills: Int = 0,
    val billsPaid: Int = 0,
    val hasOverdueBill: Boolean = false,
    val creditBills: Int = 0,
    val creditBillsPaid: Int = 0
)

data class BudgetMonth(
    val incomeCents: Long,
    val fixedCents: Long,
    val availableCents: Long,
    val distributedCents: Long,
    val remainingCents: Long,
    val fixedLines: List<BudgetLine>,
    val goal: BudgetLine,
    val essentialLines: List<BudgetLine>,
    val flexibleLines: List<BudgetLine>,
    val unbudgeted: List<BudgetLine>,
    val colchaoCents: Long = 0L
)

/**
 * Regra oficial única de Renda-Base do mês (DEC-01 — Opção A):
 * - Meses passados (`mesAtual < hojeYm`): utiliza exclusivamente as receitas reais registradas no mês
 *   (evitando projetar salário atual em meses passados vazios ou reescrever histórico).
 * - Mês atual ou futuro (`mesAtual >= hojeYm` ou não informado):
 *   `max(salariosLancadosNoMes, salarioPadrao) + receitasExtrasNoMes`.
 */
fun baseIncomeCentsOf(
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    mesAtual: YearMonth? = null,
    hojeYm: YearMonth = YearMonth.now()
): Long {
    val receitas = txsDoMes.filter { it.tipo == TransactionType.INCOME }
    val recTotalCents = receitas.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val evalYm = mesAtual ?: hojeYm
    val activeFixedIncomes = activeFixedIncomesOf(evalYm, state, txsDoMes, hojeYm)

    if (mesAtual != null && mesAtual.isBefore(hojeYm)) {
        val fixedIncomeCents = activeFixedIncomes.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        return recTotalCents + fixedIncomeCents
    }

    val salarioPadraoCents = state.settings.salarioPadraoMensalCents.coerceAtLeast(0L)
    val salariosLancadosCents = receitas
        .filter { CategoryCatalog.isSalaryIncome(it) }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val fixedSalaryCents = activeFixedIncomes
        .filter { isFixedIncomeSalaryCategory(it) }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val receitasExtrasCents = receitas
        .filterNot { CategoryCatalog.isSalaryIncome(it) }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val fixedNonSalaryCents = activeFixedIncomes
        .filterNot { isFixedIncomeSalaryCategory(it) }
        .sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }

    return maxOf(salariosLancadosCents + fixedSalaryCents, salarioPadraoCents) +
        receitasExtrasCents + fixedNonSalaryCents
}

fun baseIncomeOf(
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    mesAtual: YearMonth? = null,
    hojeYm: YearMonth = YearMonth.now()
): BigDecimal = MoneyUtil.fromCents(baseIncomeCentsOf(state, txsDoMes, mesAtual, hojeYm))

fun activeFixedBillsOf(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hojeYm: YearMonth = YearMonth.now()
): List<FixedBill> {
    val ymStr = mesAtual.toString()
    val hasActivity = txsDoMes.isNotEmpty() ||
        state.paidFixedKeys.any { it.startsWith("$ymStr|") } ||
        state.receivedFixedIncomeKeys.any { it.startsWith("$ymStr|") }
    val advancedIds = advancedFixedBillIdsForMonth(mesAtual, state.transactions)
    return state.fixedBills.filter { bill ->
        bill.id !in advancedIds &&
            isFixedBillActiveInMonth(bill, mesAtual, state.paidFixedKeys, hojeYm, hasActivity)
    }
}

fun calcularOrcamentoMensal(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hoje: LocalDate = LocalDate.now()
): BudgetMonth {
    val ymStr = mesAtual.toString()
    val hojeYm = YearMonth.from(hoje)
    val incomeCents = baseIncomeCentsOf(state, txsDoMes, mesAtual, hojeYm).coerceAtLeast(0L)

    val activeFixedBills = activeFixedBillsOf(mesAtual, state, txsDoMes, hojeYm)
    val fixedCents = activeFixedBills.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
    val available = availableCents(incomeCents, fixedCents)

    val salarioPadraoCents = state.settings.salarioPadraoMensalCents.coerceAtLeast(0L)

    val rawAllocation = state.settings.budgetAllocation
    val allocation: CategoryBudgetAllocation = if (rawAllocation.isLegacy) {
        migrateAllocationFromPercentages(
            legacyPercentages = rawAllocation.legacyPercentages ?: emptyMap(),
            legacyGoalsPercentage = rawAllocation.legacyGoalsPercentage,
            incomeCents = if (salarioPadraoCents > 0L) salarioPadraoCents else incomeCents
        )
    } else {
        rawAllocation
    }

    // 1. Compromissos fixos agrupados por categoria normalizada (contagem única)
    val billsByCat = activeFixedBills.groupBy { CategoryCatalog.normalizeCategory(it.categoria) }
    val fixedCategoriesOrdered = buildList {
        CategoryCatalog.displayOrder.forEach { cat ->
            if (billsByCat.containsKey(cat)) add(cat)
        }
        billsByCat.keys.forEach { cat ->
            if (cat !in this) add(cat)
        }
    }

    val fixedLines = fixedCategoriesOrdered.map { cat ->
        val catBills = billsByCat[cat].orEmpty()
        val planned = catBills.sumOf { MoneyUtil.toCents(it.valor).coerceAtLeast(0L) }
        var paidCents = 0L
        var paidCount = 0
        var hasOverdue = false
        var creditCount = 0
        var creditPaidCount = 0

        catBills.forEach { bill ->
            val isCredit = isCreditPaymentMethod(bill.formaPagamento)
            if (isCredit) creditCount += 1
            val isPaid = state.paidFixedKeys.contains("$ymStr|${bill.id}")
            if (isPaid) {
                paidCents += MoneyUtil.toCents(bill.valor).coerceAtLeast(0L)
                paidCount += 1
                if (isCredit) creditPaidCount += 1
            } else if (!isCredit) {
                val diaValido = bill.diaVencimento.coerceIn(1, mesAtual.lengthOfMonth())
                val dueDate = mesAtual.atDay(diaValido)
                if (hoje.isAfter(dueDate)) {
                    hasOverdue = true
                }
            }
        }

        val catKey = CategoryCatalog.categoryKeyOf(cat, comoContaFixa = true)
        val displayLabel = if (catKey == CategoryKey.ASSINATURAS_FIXAS) "Assinaturas" else cat

        BudgetLine(
            key = cat,
            label = displayLabel,
            categoryKey = catKey,
            layer = CategoryLayer.FIXED,
            plannedCents = planned,
            spentCents = paidCents,
            floorCents = null,
            percentOfAvailable = 0,
            status = BudgetStatus.OK,
            bills = catBills.size,
            billsPaid = paidCount,
            hasOverdueBill = hasOverdue,
            creditBills = creditCount,
            creditBillsPaid = creditPaidCount
        )
    }

    // 2. Gastos variáveis (apenas despesas avulsas/cartão, sem contas fixas; estornos abatem e adiantamento/saldo restante = 0)
    val variableExpenseCentsByCat = linkedMapOf<String, Long>()
    txsDoMes.filter { it.tipo == TransactionType.EXPENSE }.forEach { tx ->
        val catNorm = CategoryCatalog.normalizeCategory(tx.categoria)
        val delta = signedCategoryExpenseCents(tx)
        if (delta != 0L) {
            variableExpenseCentsByCat[catNorm] = (variableExpenseCentsByCat[catNorm] ?: 0L) + delta
        }
    }
    variableExpenseCentsByCat.keys.toList().forEach { cat ->
        val clamped = (variableExpenseCentsByCat[cat] ?: 0L).coerceAtLeast(0L)
        variableExpenseCentsByCat[cat] = clamped
    }

    // 3. Metas (exclui "Saldo inicial" do Onboarding para não marcar a meta mensal como batida sem aporte do mês)
    val aportesMetasCents = MoneyUtil.toCents(
        state.goalLedger
            .filter { item ->
                !item.isInitialBalance() &&
                        runCatching { YearMonth.from(LocalDate.parse(item.dataIso.trim().take(10))) == mesAtual }
                            .getOrDefault(false)
            }
            .fold(MoneyUtil.ZERO) { acc, m -> acc + m.valor }
            .max(MoneyUtil.ZERO)
    ).coerceAtLeast(0L)

    // 4. Coletar linhas variáveis na ordem fixa
    data class RawVarLine(
        val cat: String,
        val displayLabel: String,
        val layer: CategoryLayer,
        val plannedCents: Long,
        val spentCents: Long,
        val floorCents: Long?
    )

    val activeVarLines = mutableListOf<RawVarLine>()
    val unbudgetedLines = mutableListOf<BudgetLine>()

    CategoryCatalog.displayOrder.forEach { cat ->
        val layer = CategoryCatalog.layerOf(cat)
        val spent = variableExpenseCentsByCat[cat] ?: 0L
        val planned = allocation.plannedCentsFor(cat)
        val floor = allocation.floorCentsFor(cat)
        if (planned > 0L) {
            val effectiveLayer = if (layer == CategoryLayer.FIXED) CategoryLayer.ESSENTIAL else layer
            val displayLabel = if (layer == CategoryLayer.FIXED && billsByCat.containsKey(cat)) {
                "$cat (avulsos)"
            } else {
                cat
            }
            activeVarLines.add(
                RawVarLine(
                    cat = cat,
                    displayLabel = displayLabel,
                    layer = effectiveLayer,
                    plannedCents = planned,
                    spentCents = spent,
                    floorCents = floor
                )
            )
        } else if (spent > 0L) {
            unbudgetedLines.add(
                BudgetLine(
                    key = cat,
                    label = cat,
                    categoryKey = CategoryCatalog.categoryKeyOf(cat, comoContaFixa = false),
                    layer = layer,
                    plannedCents = 0L,
                    spentCents = spent,
                    floorCents = null,
                    percentOfAvailable = 0,
                    status = BudgetStatus.OVER
                )
            )
        }
    }

    val varPlannedTotal = activeVarLines.sumOf { it.plannedCents }
    val activeColchaoCents = if (state.settings.isMesColchao(mesAtual) && incomeCents > 0L) {
        MoneyUtil.toCents(state.settings.colchaoValor.max(MoneyUtil.ZERO))
            .coerceIn(0L, (available - varPlannedTotal).coerceAtLeast(0L))
    } else {
        0L
    }
    val rawGoalPlannedCents = allocation.goalCents.coerceAtLeast(0L)
    val goalPlannedCents = if (activeColchaoCents > 0L) {
        minOf(rawGoalPlannedCents, (available - varPlannedTotal - activeColchaoCents).coerceAtLeast(0L))
    } else {
        rawGoalPlannedCents
    }
    val distributed = goalPlannedCents + activeColchaoCents + varPlannedTotal
    val remaining = remainingCents(available, distributed)

    val allocatedForPercents = buildList {
        add(goalPlannedCents)
        activeVarLines.forEach { add(it.plannedCents) }
    }
    val percents = percentsOfAvailable(allocatedForPercents, available)

    val goalLine = BudgetLine(
        key = "Metas e Acordos",
        label = "Metas e Acordos",
        categoryKey = CategoryKey.META,
        layer = CategoryLayer.FLEXIBLE,
        plannedCents = goalPlannedCents,
        spentCents = aportesMetasCents,
        floorCents = null,
        percentOfAvailable = percents[0],
        status = BudgetStatus.OK
    )

    val essentialLines = mutableListOf<BudgetLine>()
    val flexibleLines = mutableListOf<BudgetLine>()

    activeVarLines.forEachIndexed { idx, raw ->
        val line = BudgetLine(
            key = raw.cat,
            label = raw.displayLabel,
            categoryKey = CategoryCatalog.categoryKeyOf(raw.cat, comoContaFixa = false),
            layer = raw.layer,
            plannedCents = raw.plannedCents,
            spentCents = raw.spentCents,
            floorCents = raw.floorCents,
            percentOfAvailable = percents[idx + 1],
            status = budgetStatusOf(raw.spentCents, raw.plannedCents)
        )
        if (raw.layer == CategoryLayer.ESSENTIAL) {
            essentialLines.add(line)
        } else {
            flexibleLines.add(line)
        }
    }

    return BudgetMonth(
        incomeCents = incomeCents,
        fixedCents = fixedCents,
        availableCents = available,
        distributedCents = distributed,
        remainingCents = remaining,
        fixedLines = fixedLines,
        goal = goalLine,
        essentialLines = essentialLines,
        flexibleLines = flexibleLines,
        unbudgeted = unbudgetedLines,
        colchaoCents = activeColchaoCents
    )
}

fun calcularProgressoOrcamentoMensal(
    mesAtual: YearMonth,
    state: FinanceUiState,
    txsDoMes: List<TransactionItem>,
    hoje: LocalDate = LocalDate.now()
): Pair<BigDecimal, List<CategoryBudgetProgress>> =
    calcularProgressoOrcamentoMensal(calcularOrcamentoMensal(mesAtual, state, txsDoMes, hoje))

fun calcularProgressoOrcamentoMensal(
    month: BudgetMonth
): Pair<BigDecimal, List<CategoryBudgetProgress>> {
    val items = mutableListOf<CategoryBudgetProgress>()

    month.fixedLines.forEach { line ->
        items.add(
            CategoryBudgetProgress(
                label = line.label,
                isGoal = false,
                percentageAllocated = line.percentOfAvailable,
                plannedAmount = MoneyUtil.fromCents(line.plannedCents),
                spentOrSavedAmount = MoneyUtil.fromCents(line.spentCents),
                layer = line.layer,
                categoryKey = line.categoryKey,
                billsCount = line.bills,
                billsPaidCount = line.billsPaid
            )
        )
    }

    if (month.goal.plannedCents > 0L || month.goal.spentCents > 0L) {
        items.add(
            CategoryBudgetProgress(
                label = "Metas e Acordos",
                isGoal = true,
                percentageAllocated = month.goal.percentOfAvailable,
                plannedAmount = MoneyUtil.fromCents(month.goal.plannedCents),
                spentOrSavedAmount = MoneyUtil.fromCents(month.goal.spentCents),
                layer = CategoryLayer.FLEXIBLE,
                categoryKey = CategoryKey.META
            )
        )
    }

    (month.essentialLines + month.flexibleLines + month.unbudgeted).forEach { line ->
        items.add(
            CategoryBudgetProgress(
                label = line.label,
                isGoal = false,
                percentageAllocated = line.percentOfAvailable,
                plannedAmount = MoneyUtil.fromCents(line.plannedCents),
                spentOrSavedAmount = MoneyUtil.fromCents(line.spentCents),
                layer = line.layer,
                categoryKey = line.categoryKey
            )
        )
    }

    return Pair(MoneyUtil.fromCents(month.availableCents.coerceAtLeast(0L)), items)
}
