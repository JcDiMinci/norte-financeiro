import { budgetStatusOf, calcularOrcamentoMensal, percentsLargestRemainder } from './budget';
import { categoryKeyOf, getDisplayOrder } from './categories';
import { addMonths, currentYm, dateToYm, formatYm, parseDateParts, ymEquals, ymIsAfter, type YearMonth } from './date';
import { calcularResumoMensal } from './quinzena';
import {
  effectiveYearMonth,
  isInitialBalanceLedger,
  type CategoryKey,
  type FinanceUiState,
  type TransactionItem,
} from './models';

export type ReportCategoryStatus = 'FIXED_PLANNED' | 'OK' | 'NEAR_LIMIT' | 'OVER' | 'UNBUDGETED';

export interface ReportCategoryRow {
  category: string;
  categoryKey: CategoryKey;
  fixedCents: number;
  variableSpentCents: number;
  totalCents: number;
  sharePercent: number;
  variablePlannedCents: number;
  variableUsagePercent: number | null;
  status: ReportCategoryStatus;
}

export interface MonthlyEvolutionPoint {
  ym: YearMonth;
  receitasCents: number;
  despesasCents: number;
}

export interface CategoryDeltaRow {
  category: string;
  categoryKey: CategoryKey;
  currentCents: number;
  previousCents: number;
  deltaCents: number;
  deltaPercent: number | null;
}

export interface MonthComparisonReport {
  currentMonth: YearMonth;
  previousMonth: YearMonth;
  currentIncomeCents: number;
  previousIncomeCents: number;
  incomeDeltaCents: number;
  incomeDeltaPercent: number | null;
  currentExpensesCents: number;
  previousExpensesCents: number;
  expensesDeltaCents: number;
  expensesDeltaPercent: number | null;
  hasPreviousData: boolean;
  categoryDeltas: CategoryDeltaRow[];
}

export interface AnnualSummaryReport {
  year: number;
  totalIncomeCents: number;
  totalFixedCents: number;
  totalVariableCents: number;
  totalExpensesCents: number;
  netBalanceCents: number;
  totalGoalSavedCents: number;
  activeMonthsCount: number;
  averageMonthlyExpenseCents: number;
}

function computeDeltaPercent(currentCents: number, previousCents: number): number | null {
  if (previousCents <= 0) return null;
  const delta = currentCents - previousCents;
  if (delta === 0) return 0;
  return Math.round((delta * 100) / previousCents);
}

export function calcularCategoriasRelatorio(
  mesAtual: YearMonth,
  state: FinanceUiState,
  txsDoMes: TransactionItem[],
  hojeIso: string,
): ReportCategoryRow[] {
  const budgetMonth = calcularOrcamentoMensal(mesAtual, state, txsDoMes, hojeIso);
  const fixedByCat = new Map(budgetMonth.fixedLines.map((l) => [l.key, Math.max(0, l.plannedCents)]));
  const varByCat = new Map(
    [...budgetMonth.essentialLines, ...budgetMonth.flexibleLines, ...budgetMonth.unbudgeted].map((l) => [l.key, l]),
  );

  const allCats = new Set<string>([...fixedByCat.keys(), ...varByCat.keys()]);
  const order = getDisplayOrder();

  const rawRows = [...allCats]
    .map((cat) => {
      const fixed = fixedByCat.get(cat) ?? 0;
      const v = varByCat.get(cat);
      const varSpent = Math.max(0, v?.spentCents ?? 0);
      const varPlanned = Math.max(0, v?.plannedCents ?? 0);
      return {
        category: cat,
        fixedCents: fixed,
        variableSpentCents: varSpent,
        variablePlannedCents: varPlanned,
        totalCents: fixed + varSpent,
      };
    })
    .filter((r) => r.totalCents > 0)
    .sort((a, b) => {
      if (b.totalCents !== a.totalCents) return b.totalCents - a.totalCents;
      const ia = order.indexOf(a.category);
      const ib = order.indexOf(b.category);
      if (ia !== ib) return (ia >= 0 ? ia : 999) - (ib >= 0 ? ib : 999);
      return a.category.localeCompare(b.category);
    });

  if (rawRows.length === 0) return [];
  const shares = percentsLargestRemainder(rawRows.map((r) => r.totalCents));

  return rawRows.map((row, idx) => {
    const hasVarSpend = row.variableSpentCents > 0;
    const hasVarBudget = row.variablePlannedCents > 0;
    const isOnlyFixed = !hasVarSpend && row.fixedCents > 0;

    let status: ReportCategoryStatus;
    if (isOnlyFixed) status = 'FIXED_PLANNED';
    else if (hasVarBudget) {
      const s = budgetStatusOf(row.variableSpentCents, row.variablePlannedCents);
      status = s === 'over' ? 'OVER' : s === 'near_limit' ? 'NEAR_LIMIT' : 'OK';
    } else status = 'UNBUDGETED';

    let variableUsagePercent: number | null = null;
    if (hasVarBudget && hasVarSpend) {
      const pct = Math.floor((row.variableSpentCents * 100) / row.variablePlannedCents);
      variableUsagePercent = row.variableSpentCents > row.variablePlannedCents ? Math.max(101, pct) : pct;
    } else if (hasVarBudget) {
      variableUsagePercent = 0;
    }

    return {
      category: row.category,
      categoryKey: categoryKeyOf(row.category, isOnlyFixed),
      fixedCents: row.fixedCents,
      variableSpentCents: row.variableSpentCents,
      totalCents: row.totalCents,
      sharePercent: shares[idx] ?? 0,
      variablePlannedCents: row.variablePlannedCents,
      variableUsagePercent,
      status,
    };
  });
}

export function calcularEvolucao6Meses(
  mesAtual: YearMonth,
  state: FinanceUiState,
  hojeIso: string,
): MonthlyEvolutionPoint[] {
  const pts: MonthlyEvolutionPoint[] = [];
  for (let offset = -5; offset <= 0; offset++) {
    const ym = addMonths(mesAtual, offset);
    const resumo = calcularResumoMensal(ym, state, hojeIso);
    pts.push({
      ym,
      receitasCents: resumo.recTotalCents,
      despesasCents: resumo.fixTotalCents + resumo.varTotalCents,
    });
  }
  return pts;
}

export function calcularComparativoMesAnterior(
  mesAtual: YearMonth,
  state: FinanceUiState,
  hojeIso: string,
): MonthComparisonReport {
  const prevYm = addMonths(mesAtual, -1);
  const txsAtual = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), mesAtual));
  const txsPrev = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), prevYm));

  const resAtual = calcularResumoMensal(mesAtual, state, hojeIso, txsAtual);
  const resPrev = calcularResumoMensal(prevYm, state, hojeIso, txsPrev);

  const curExp = resAtual.fixTotalCents + resAtual.varTotalCents;
  const prevExp = resPrev.fixTotalCents + resPrev.varTotalCents;
  const catsAtual = new Map(calcularCategoriasRelatorio(mesAtual, state, txsAtual, hojeIso).map((r) => [r.category, r]));
  const catsPrev = new Map(calcularCategoriasRelatorio(prevYm, state, txsPrev, hojeIso).map((r) => [r.category, r]));

  const allCats = new Set([...catsAtual.keys(), ...catsPrev.keys()]);
  const categoryDeltas: CategoryDeltaRow[] = [];
  for (const cat of allCats) {
    const cur = catsAtual.get(cat)?.totalCents ?? 0;
    const prev = catsPrev.get(cat)?.totalCents ?? 0;
    const delta = cur - prev;
    if (delta === 0) continue;
    categoryDeltas.push({
      category: cat,
      categoryKey: catsAtual.get(cat)?.categoryKey ?? catsPrev.get(cat)?.categoryKey ?? categoryKeyOf(cat, false),
      currentCents: cur,
      previousCents: prev,
      deltaCents: delta,
      deltaPercent: computeDeltaPercent(cur, prev),
    });
  }
  categoryDeltas.sort((a, b) => Math.abs(b.deltaCents) - Math.abs(a.deltaCents) || a.category.localeCompare(b.category));

  return {
    currentMonth: mesAtual,
    previousMonth: prevYm,
    currentIncomeCents: resAtual.recTotalCents,
    previousIncomeCents: resPrev.recTotalCents,
    incomeDeltaCents: resAtual.recTotalCents - resPrev.recTotalCents,
    incomeDeltaPercent: computeDeltaPercent(resAtual.recTotalCents, resPrev.recTotalCents),
    currentExpensesCents: curExp,
    previousExpensesCents: prevExp,
    expensesDeltaCents: curExp - prevExp,
    expensesDeltaPercent: computeDeltaPercent(curExp, prevExp),
    hasPreviousData: resPrev.recTotalCents > 0 || prevExp > 0,
    categoryDeltas,
  };
}

export function calcularResumoAnual(
  year: number,
  state: FinanceUiState,
  hojeIso: string,
): AnnualSummaryReport {
  const hojeYm = dateToYm(hojeIso) ?? currentYm();
  let totalIncome = 0;
  let totalFixed = 0;
  let totalVar = 0;
  let activeMonths = 0;

  for (let m = 1; m <= 12; m++) {
    const ym: YearMonth = { year, month: m };
    const ymPrefix = `${formatYm(ym)}|`;
    const txsM = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), ym));
    const hasPaid = state.paidFixedKeys.some((k) => k.startsWith(ymPrefix));
    const hasRec = state.receivedFixedIncomeKeys.some((k) => k.startsWith(ymPrefix));
    if (ymIsAfter(ym, hojeYm) && txsM.length === 0 && !hasPaid && !hasRec) continue;

    const resumo = calcularResumoMensal(ym, state, hojeIso, txsM);
    totalIncome += resumo.recTotalCents;
    totalFixed += resumo.fixTotalCents;
    totalVar += resumo.varTotalCents;
    if (resumo.recTotalCents > 0 || resumo.fixTotalCents + resumo.varTotalCents > 0) {
      activeMonths += 1;
    }
  }

  const totalGoalSaved = state.goalLedger
    .filter((item) => !isInitialBalanceLedger(item) && parseDateParts(item.dataIso)?.year === year)
    .reduce((a, m) => a + m.valorCents, 0);

  const totalExpenses = totalFixed + totalVar;
  return {
    year,
    totalIncomeCents: totalIncome,
    totalFixedCents: totalFixed,
    totalVariableCents: totalVar,
    totalExpensesCents: totalExpenses,
    netBalanceCents: totalIncome - totalExpenses,
    totalGoalSavedCents: totalGoalSaved,
    activeMonthsCount: activeMonths,
    averageMonthlyExpenseCents: activeMonths > 0 ? Math.round(totalExpenses / activeMonths) : 0,
  };
}
