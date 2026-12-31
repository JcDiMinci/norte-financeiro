import {
  categoryKeyOf,
  getCustomCategoriesSnapshot,
  getDisplayOrder,
  getExpenseCategories,
  isSalaryIncome,
  layerOfCategory,
  normalizeCategory,
} from './categories';
import {
  addMonths,
  compareIsoDate,
  currentYm,
  dateToYm,
  daysInMonth,
  formatYm,
  parseYm,
  ymAtDay,
  ymEquals,
  ymIsAfter,
  ymIsBefore,
  type YearMonth,
} from './date';
import {
  effectiveYearMonthOrNull,
  isCreditPaymentMethod,
  isInitialBalanceLedger,
  isMesColchao,
  isTxCredit,
  salarioPadraoMensalCents,
  type AppSettings,
  type BudgetItemPlan,
  type BudgetNotice,
  type BudgetStatus,
  type CategoryBudgetAllocation,
  type CategoryKey,
  type CategoryLayer,
  type FinanceUiState,
  type FixedBill,
  type FixedIncome,
  type TransactionItem,
} from './models';

export const NEAR_LIMIT_PERCENT = 90;
export const STEP_CENTS = 1_000;
export const SUGGESTED_HISTORY_MONTHS = 3;
export const SUGGESTED_MIN_MONTHS = 2;

const ESSENTIAL_CATEGORIES = ['Alimentação', 'Transporte', 'Saúde'];
const ESSENTIAL_WEIGHTS = [15, 5, 3];
const FLEXIBLE_CATEGORIES = ['Lazer e Assinaturas', 'Compras e Pessoal', 'Outros'];
const FLEXIBLE_WEIGHTS = [9, 10, 8];
const VARIABLE_CATEGORIES = [...ESSENTIAL_CATEGORIES, ...FLEXIBLE_CATEGORIES];

export type DistributionPreset = 'suggested' | '50_30_20' | 'essential_heavy';

export interface SpendHistory {
  byCategory: Record<string, number>;
  monthsWithData: number;
}

export interface SuggestedBudgetProfile {
  hasActiveGoals?: boolean;
  currentMonthSpendByCategory?: Record<string, number>;
}

export interface BudgetLine {
  key: string;
  label: string;
  categoryKey: CategoryKey;
  layer: CategoryLayer;
  plannedCents: number;
  spentCents: number;
  floorCents: number | null;
  percentOfAvailable: number;
  status: BudgetStatus;
  bills: number;
  billsPaid: number;
  hasOverdueBill: boolean;
  creditBills: number;
  creditBillsPaid: number;
}

export interface BudgetMonth {
  incomeCents: number;
  fixedCents: number;
  availableCents: number;
  distributedCents: number;
  remainingCents: number;
  fixedLines: BudgetLine[];
  goal: BudgetLine;
  essentialLines: BudgetLine[];
  flexibleLines: BudgetLine[];
  unbudgeted: BudgetLine[];
  colchaoCents: number;
}

export interface DistribuicaoMes {
  contasFixasCents: number;
  orcamentoVariavelCents: number;
  colchaoPosFeriasCents: number;
  aportePrincipalCents: number;
  sugestaoDia01Cents: number;
  sugestaoDia15Cents: number;
}

export function signedCategoryExpenseCentsBasic(tx: TransactionItem): number {
  if (tx.tipo !== 'EXPENSE') return 0;
  const cents = Math.max(0, Math.round(tx.valorCents));
  if (!isTxCredit(tx)) return cents;
  switch (tx.creditEntryType) {
    case 'PURCHASE':
    case 'CHARGE':
      return cents;
    case 'REFUND':
      return -cents;
    case 'ADVANCE':
    case 'CARRYOVER':
      return 0;
  }
}

export function isAllocationLegacy(alloc: CategoryBudgetAllocation): boolean {
  return alloc.legacyPercentages !== null;
}

export function isAllocationEmpty(alloc: CategoryBudgetAllocation): boolean {
  if (isAllocationLegacy(alloc)) return false;
  if (alloc.goalCents > 0) return false;
  return !Object.values(alloc.items).some((p) => p.plannedCents > 0);
}

export function allocationPlannedTotalCents(alloc: CategoryBudgetAllocation): number {
  let total = Math.max(0, alloc.goalCents);
  for (const plan of Object.values(alloc.items)) {
    total += Math.max(0, plan.plannedCents);
  }
  return total;
}

export function plannedCentsFor(alloc: CategoryBudgetAllocation, category: string): number {
  const norm = normalizeCategory(category);
  return Math.max(0, alloc.items[norm]?.plannedCents ?? 0);
}

export function floorCentsFor(alloc: CategoryBudgetAllocation, category: string): number | null {
  const norm = normalizeCategory(category);
  const f = alloc.items[norm]?.floorCents ?? null;
  return f !== null && f > 0 ? f : null;
}

export function defaultCategoryPercentages(): Record<string, number> {
  return {
    Moradia: 15,
    Alimentação: 21,
    Transporte: 5,
    Saúde: 3,
    Educação: 25,
    'Lazer e Assinaturas': 5,
    'Compras e Pessoal': 5,
    Outros: 1,
  };
}

export function allocationToJsonString(alloc: CategoryBudgetAllocation): string {
  const itemsObj: Record<string, { cents: number; floorCents?: number }> = {};
  const written = new Set<string>();
  const order = getDisplayOrder();

  const writeEntry = (cat: string, plan: BudgetItemPlan) => {
    const cents = Math.max(0, Math.round(plan.plannedCents));
    const floor = plan.floorCents !== null && plan.floorCents > 0 ? Math.round(plan.floorCents) : undefined;
    if (cents > 0 || floor !== undefined) {
      itemsObj[cat] = floor !== undefined ? { cents, floorCents: floor } : { cents };
      written.add(cat);
    }
  };

  for (const cat of order) {
    const plan = alloc.items[cat];
    if (plan) writeEntry(cat, plan);
  }
  for (const [cat, plan] of Object.entries(alloc.items)) {
    if (!written.has(cat)) writeEntry(cat, plan);
  }

  const out: Record<string, unknown> = {
    v: 2,
    goalCents: Math.max(0, Math.round(alloc.goalCents)),
    items: itemsObj,
  };

  if (alloc.notice) {
    out.notice = {
      kind: alloc.notice.kindCode,
      previousCents: Math.max(0, Math.round(alloc.notice.previousCents)),
      newCents: Math.max(0, Math.round(alloc.notice.newCents)),
      deltaCents: Math.max(0, Math.round(alloc.notice.deltaCents)),
      reason: alloc.notice.reasonCode,
      acknowledged: alloc.notice.acknowledged,
    };
  }

  return JSON.stringify(out);
}

export function allocationFromJsonStringOrNull(raw: string | null | undefined): CategoryBudgetAllocation | null {
  if (!raw || !raw.trim()) {
    return {
      goalCents: 0,
      items: {},
      notice: null,
      legacyPercentages: defaultCategoryPercentages(),
      legacyGoalsPercentage: 20,
    };
  }
  try {
    const obj = JSON.parse(raw) as Record<string, unknown>;
    if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return null;
    const version = typeof obj.v === 'number' ? obj.v : 1;

    if (version >= 2) {
      const goalCents = Math.max(0, Math.round(Number(obj.goalCents ?? 0) || 0));
      const itemsRaw = (obj.items && typeof obj.items === 'object' ? obj.items : {}) as Record<string, unknown>;
      const parsedItems: Record<string, BudgetItemPlan> = {};

      for (const [rawKey, entry] of Object.entries(itemsRaw)) {
        const norm = normalizeCategory(rawKey);
        if (entry && typeof entry === 'object' && !Array.isArray(entry)) {
          const e = entry as Record<string, unknown>;
          const cents = Math.max(0, Math.round(Number(e.cents ?? 0) || 0));
          const floor = 'floorCents' in e && Number(e.floorCents) > 0
            ? Math.round(Number(e.floorCents))
            : null;
          if (cents > 0 || floor !== null) {
            const existing = parsedItems[norm];
            const mergedFloor =
              floor !== null && existing?.floorCents != null
                ? existing.floorCents + floor
                : floor ?? existing?.floorCents ?? null;
            parsedItems[norm] = {
              plannedCents: (existing?.plannedCents ?? 0) + cents,
              floorCents: mergedFloor,
            };
          }
        } else if (typeof entry === 'number' && entry > 0) {
          const existing = parsedItems[norm];
          parsedItems[norm] = {
            plannedCents: (existing?.plannedCents ?? 0) + Math.round(entry),
            floorCents: existing?.floorCents ?? null,
          };
        }
      }

      let notice: BudgetNotice | null = null;
      if (obj.notice && typeof obj.notice === 'object' && !Array.isArray(obj.notice)) {
        const n = obj.notice as Record<string, unknown>;
        notice = {
          kindCode: String(n.kind ?? 'goal_reduced'),
          previousCents: Math.max(0, Math.round(Number(n.previousCents ?? 0) || 0)),
          newCents: Math.max(0, Math.round(Number(n.newCents ?? 0) || 0)),
          deltaCents: Math.max(0, Math.round(Number(n.deltaCents ?? 0) || 0)),
          reasonCode: String(n.reason ?? 'fixed_up'),
          acknowledged: Boolean(n.acknowledged),
        };
      }

      return {
        goalCents,
        items: parsedItems,
        notice,
        legacyPercentages: null,
        legacyGoalsPercentage: 0,
      };
    }

    const keys = Object.keys(obj);
    if (keys.length > 0 && !('categories' in obj) && !('goalsPct' in obj)) {
      return null;
    }
    const catsRaw = (obj.categories && typeof obj.categories === 'object' ? obj.categories : {}) as Record<string, unknown>;
    const hasExplicitKeys = Object.keys(catsRaw).length > 0;
    let map: Record<string, number>;
    if (!hasExplicitKeys) {
      map = defaultCategoryPercentages();
    } else {
      map = {};
      for (const cat of getExpenseCategories()) map[cat] = 0;
      for (const [rawKey, rawVal] of Object.entries(catsRaw)) {
        const v = Math.max(0, Math.min(100, Math.round(Number(rawVal) || 0)));
        if (v > 0) {
          if (rawKey.toLowerCase() === 'compras & lazer') {
            const half = Math.floor(v / 2);
            map['Compras e Pessoal'] = (map['Compras e Pessoal'] ?? 0) + half;
            map['Lazer e Assinaturas'] = (map['Lazer e Assinaturas'] ?? 0) + (v - half);
          } else {
            const norm = normalizeCategory(rawKey);
            map[norm] = (map[norm] ?? 0) + v;
          }
        }
      }
      for (const cat of getExpenseCategories()) {
        map[cat] = Math.max(0, Math.min(100, map[cat] ?? 0));
      }
    }
    const goalsPct = Math.max(0, Math.min(100, Math.round(Number(obj.goalsPct ?? 20) || 0)));
    return {
      goalCents: 0,
      items: {},
      notice: null,
      legacyPercentages: map,
      legacyGoalsPercentage: goalsPct,
    };
  } catch {
    return null;
  }
}

export function allocationFromJsonString(raw: string | null | undefined): CategoryBudgetAllocation {
  return allocationFromJsonStringOrNull(raw) ?? {
    goalCents: 0,
    items: {},
    notice: null,
    legacyPercentages: null,
    legacyGoalsPercentage: 0,
  };
}

export function availableCents(incomeCents: number, fixedCents: number): number {
  return incomeCents - fixedCents;
}

export function remainingCents(availCents: number, distributedCents: number): number {
  return availCents - distributedCents;
}

export function percentsLargestRemainder(amountsCents: number[]): number[] {
  const sanitized = amountsCents.map((v) => Math.max(0, Math.round(v)));
  const total = sanitized.reduce((a, b) => a + b, 0);
  if (total <= 0) return sanitized.map(() => 0);

  const floors = sanitized.map((v) => Math.floor((v * 100) / total));
  const remainders = sanitized.map((v, idx) => ({ idx, rem: (v * 100) % total }));
  const floorSum = floors.reduce((a, b) => a + b, 0);
  const missing = 100 - floorSum;

  remainders
    .sort((a, b) => b.rem - a.rem || a.idx - b.idx)
    .slice(0, missing)
    .forEach(({ idx }) => {
      floors[idx] += 1;
    });

  return floors;
}

export function percentsOfAvailable(allocatedAmountsCents: number[], availCents: number): number[] {
  if (availCents <= 0) return new Array(allocatedAmountsCents.length + 1).fill(0);
  const sanitized = allocatedAmountsCents.map((v) => Math.max(0, Math.round(v)));
  const distributed = sanitized.reduce((a, b) => a + b, 0);
  if (distributed <= availCents) {
    return percentsLargestRemainder([...sanitized, availCents - distributed]);
  }
  const result = sanitized.map((v) => Math.round((v * 100) / availCents));
  result.push(0);
  return result;
}

export function distributeCents(totalCents: number, weights: number[]): number[] {
  const sanitizedWeights = weights.map((w) => Math.max(0, Math.round(w)));
  const weightSum = sanitizedWeights.reduce((a, b) => a + b, 0);
  if (totalCents <= 0 || weightSum <= 0) return sanitizedWeights.map(() => 0);

  const base = sanitizedWeights.map((w) => Math.floor((totalCents * w) / weightSum));
  const remainders = sanitizedWeights.map((w, idx) => ({ idx, rem: (totalCents * w) % weightSum }));
  const baseSum = base.reduce((a, b) => a + b, 0);
  const missing = totalCents - baseSum;

  remainders
    .sort((a, b) => b.rem - a.rem || a.idx - b.idx)
    .slice(0, missing)
    .forEach(({ idx }) => {
      base[idx] += 1;
    });

  return base;
}

export function budgetStatusOf(spentCents: number, plannedCents: number): BudgetStatus {
  if (spentCents > plannedCents) return 'over';
  if (plannedCents > 0 && spentCents * 100 >= plannedCents * NEAR_LIMIT_PERCENT) {
    return 'near_limit';
  }
  return 'ok';
}

export function snapToStep(cents: number, step = STEP_CENTS): number {
  if (step <= 0) return Math.max(0, Math.round(cents));
  const safe = Math.max(0, cents);
  return Math.round(safe / step) * step;
}

export function migrateAllocationFromPercentages(
  legacyPercentages: Record<string, number>,
  legacyGoalsPercentage: number,
  incomeCents: number,
): CategoryBudgetAllocation {
  if (incomeCents <= 0) {
    return { goalCents: 0, items: {}, notice: null, legacyPercentages: null, legacyGoalsPercentage: 0 };
  }
  const centsOf = (pct: number) => Math.round((incomeCents * Math.max(0, Math.min(100, pct))) / 100);
  const items: Record<string, BudgetItemPlan> = {};
  for (const cat of getExpenseCategories()) {
    if (layerOfCategory(cat) === 'fixed') continue;
    const pct = legacyPercentages[cat] ?? 0;
    if (pct > 0) {
      items[cat] = { plannedCents: centsOf(pct), floorCents: null };
    }
  }
  return {
    goalCents: centsOf(legacyGoalsPercentage),
    items,
    notice: null,
    legacyPercentages: null,
    legacyGoalsPercentage: 0,
  };
}

export function fixedSharePercent(incomeCents: number, fixedCents: number): number {
  if (incomeCents <= 0) return 0;
  return Math.min(100, Math.max(0, Math.round((Math.max(0, fixedCents) * 100) / incomeCents)));
}

function resolveSuggestedGroupWeights(incomeCents: number, fixedCents: number, hasActiveGoals: boolean): number[] {
  const fixedPct = fixedSharePercent(incomeCents, fixedCents);
  if (fixedPct < 35) return hasActiveGoals ? [25, 45, 30] : [20, 45, 35];
  if (fixedPct < 55) return hasActiveGoals ? [20, 50, 30] : [15, 50, 35];
  return hasActiveGoals ? [15, 60, 25] : [10, 60, 30];
}

function effectiveSuggestedCategories(history: SpendHistory, profile: SuggestedBudgetProfile): string[] {
  const result = [...VARIABLE_CATEGORIES];
  const seen = new Set(VARIABLE_CATEGORIES);
  const tryAdd = (raw: string) => {
    const norm = normalizeCategory(raw);
    if (seen.has(norm) || layerOfCategory(norm) === 'fixed') return;
    result.push(norm);
    seen.add(norm);
  };
  for (const cat of getCustomCategoriesSnapshot()) tryAdd(cat.nome);
  for (const [cat, cents] of Object.entries(history.byCategory)) {
    if (cents > 0) tryAdd(cat);
  }
  for (const [cat, cents] of Object.entries(profile.currentMonthSpendByCategory ?? {})) {
    if (cents > 0) tryAdd(cat);
  }
  return result;
}

export function describeSuggestedPresetReason(
  incomeCents: number,
  fixedCents: number,
  history: SpendHistory,
  profile: SuggestedBudgetProfile,
): string {
  const fixedPct = fixedSharePercent(incomeCents, fixedCents);
  const effectiveCats = effectiveSuggestedCategories(history, profile);
  const hasHistory =
    history.monthsWithData >= SUGGESTED_MIN_MONTHS &&
    effectiveCats.some((c) => (history.byCategory[c] ?? 0) > 0);
  const hasCurrent = effectiveCats.some((c) => (profile.currentMonthSpendByCategory?.[c] ?? 0) > 0);
  if (hasHistory) {
    const metas = profile.hasActiveGoals ? ' e metas ativas' : '';
    return `Baseado nos últimos ${history.monthsWithData} meses, contas fixas (${fixedPct}%)${metas}.`;
  }
  if (hasCurrent) {
    const metas = profile.hasActiveGoals ? 'metas ativas e ' : '';
    return `Adaptado às suas contas fixas (${fixedPct}%), ${metas}gastos deste mês.`;
  }
  const metas = profile.hasActiveGoals ? ' e metas ativas' : '';
  return `Adaptado às suas contas fixas (${fixedPct}%)${metas}.`;
}

export function buildSpendHistory(
  transactions: TransactionItem[],
  referenceMonth: YearMonth,
  monthsBack = SUGGESTED_HISTORY_MONTHS,
): SpendHistory {
  const totals: Record<string, number> = {};
  for (const cat of VARIABLE_CATEGORIES) totals[cat] = 0;
  if (monthsBack <= 0) return { byCategory: totals, monthsWithData: 0 };

  const windowSet = new Set<string>();
  for (let i = 1; i <= monthsBack; i++) {
    windowSet.add(formatYm(addMonths(referenceMonth, -i)));
  }
  const activeMonths = new Set<string>();

  for (const tx of transactions) {
    if (tx.tipo !== 'EXPENSE') continue;
    const ym = effectiveYearMonthOrNull(tx);
    if (!ym) continue;
    const key = formatYm(ym);
    if (!windowSet.has(key)) continue;
    const norm = normalizeCategory(tx.categoria);
    if (layerOfCategory(norm) === 'fixed') continue;
    const cents = Math.max(0, tx.valorCents);
    if (cents <= 0) continue;
    totals[norm] = (totals[norm] ?? 0) + cents;
    activeMonths.add(key);
  }

  return { byCategory: totals, monthsWithData: activeMonths.size };
}

function finalizeWithFloors(goalBudget: number, rawAmounts: Record<string, number>): CategoryBudgetAllocation {
  const items: Record<string, BudgetItemPlan> = {};
  for (const [cat, cents] of Object.entries(rawAmounts)) {
    if (cents <= 0) continue;
    const floor = cat === 'Alimentação' ? Math.floor((cents * 2) / 3) : cat === 'Saúde' ? cents : null;
    items[cat] = { plannedCents: cents, floorCents: floor };
  }
  return {
    goalCents: Math.max(0, goalBudget),
    items,
    notice: null,
    legacyPercentages: null,
    legacyGoalsPercentage: 0,
  };
}

function buildFromGroupBudgets(
  goalBudget: number,
  essentialBudget: number,
  flexibleBudget: number,
): CategoryBudgetAllocation {
  const essentialAmounts = distributeCents(essentialBudget, ESSENTIAL_WEIGHTS);
  const flexibleAmounts = distributeCents(flexibleBudget, FLEXIBLE_WEIGHTS);
  const raw: Record<string, number> = {};
  ESSENTIAL_CATEGORIES.forEach((c, i) => {
    if (essentialAmounts[i] > 0) raw[c] = essentialAmounts[i];
  });
  FLEXIBLE_CATEGORIES.forEach((c, i) => {
    if (flexibleAmounts[i] > 0) raw[c] = flexibleAmounts[i];
  });
  return finalizeWithFloors(goalBudget, raw);
}

export function applyDistributionPreset(
  preset: DistributionPreset,
  incomeCents: number,
  fixedCents: number,
  history: SpendHistory = { byCategory: {}, monthsWithData: 0 },
  profile: SuggestedBudgetProfile = {},
): CategoryBudgetAllocation {
  const avail = availableCents(incomeCents, fixedCents);
  if (avail <= 0) {
    return { goalCents: 0, items: {}, notice: null, legacyPercentages: null, legacyGoalsPercentage: 0 };
  }

  if (preset === 'essential_heavy') {
    const [goalBudget, essentialBudget, flexibleBudget] = distributeCents(avail, [15, 55, 30]);
    return buildFromGroupBudgets(goalBudget, essentialBudget, flexibleBudget);
  }

  if (preset === '50_30_20') {
    const targetNeeds = Math.round((Math.max(0, incomeCents) * 50) / 100);
    const essentialBudget = Math.max(0, Math.min(avail, targetNeeds - Math.max(0, fixedCents)));
    const rest = avail - essentialBudget;
    const [flexibleBudget, goalBudget] = distributeCents(rest, [30, 20]);
    return buildFromGroupBudgets(goalBudget, essentialBudget, flexibleBudget);
  }

  const groupWeights = resolveSuggestedGroupWeights(incomeCents, fixedCents, Boolean(profile.hasActiveGoals));
  const [goalBudget, essentialBudget, flexibleBudget] = distributeCents(avail, groupWeights);
  const nativeBaseWeights = [
    ...distributeCents(essentialBudget, ESSENTIAL_WEIGHTS),
    ...distributeCents(flexibleBudget, FLEXIBLE_WEIGHTS),
  ];
  const variableBudget = avail - goalBudget;
  const effectiveCats = effectiveSuggestedCategories(history, profile);
  const baseWeights = effectiveCats.map((_, idx) => (idx < nativeBaseWeights.length ? nativeBaseWeights[idx] : 0));
  const historyWeights = effectiveCats.map((cat) => Math.max(0, history.byCategory[cat] ?? 0));
  const currentWeights = effectiveCats.map((cat) => Math.max(0, profile.currentMonthSpendByCategory?.[cat] ?? 0));

  let finalAmounts: number[];
  if (history.monthsWithData >= SUGGESTED_MIN_MONTHS && historyWeights.reduce((a, b) => a + b, 0) > 0) {
    const historyShare = distributeCents(variableBudget, historyWeights);
    finalAmounts = distributeCents(variableBudget, effectiveCats.map((_, i) => historyShare[i] + baseWeights[i]));
  } else if (currentWeights.reduce((a, b) => a + b, 0) > 0) {
    const currentShare = distributeCents(variableBudget, currentWeights);
    finalAmounts = distributeCents(variableBudget, effectiveCats.map((_, i) => currentShare[i] + baseWeights[i] * 3));
  } else {
    finalAmounts = baseWeights;
  }

  const raw: Record<string, number> = {};
  effectiveCats.forEach((cat, idx) => {
    if (finalAmounts[idx] > 0) raw[cat] = finalAmounts[idx];
  });
  return finalizeWithFloors(goalBudget, raw);
}

export function moveBudgetCents(
  allocation: CategoryBudgetAllocation,
  fromCategory: string,
  toGoal: boolean,
  cents: number,
  toCategory?: string,
): CategoryBudgetAllocation {
  if (cents <= 0) return allocation;
  const normFrom = normalizeCategory(fromCategory);
  const sourcePlan = allocation.items[normFrom];
  if (!sourcePlan) return allocation;
  const moved = Math.min(cents, sourcePlan.plannedCents);
  if (moved <= 0) return allocation;

  const updatedItems: Record<string, BudgetItemPlan> = { ...allocation.items };
  const remainingSource = Math.max(0, sourcePlan.plannedCents - moved);
  const preservedFloor = sourcePlan.floorCents !== null && sourcePlan.floorCents > 0 ? sourcePlan.floorCents : null;
  if (remainingSource <= 0 && preservedFloor === null) {
    delete updatedItems[normFrom];
  } else {
    updatedItems[normFrom] = { plannedCents: remainingSource, floorCents: preservedFloor };
  }

  if (toGoal) {
    return { ...allocation, goalCents: allocation.goalCents + moved, items: updatedItems };
  }

  if (!toCategory) return allocation;
  const normTo = normalizeCategory(toCategory);
  if (normTo === normFrom || layerOfCategory(normTo) === 'fixed') return allocation;
  const existingTarget = updatedItems[normTo];
  updatedItems[normTo] = {
    plannedCents: (existingTarget?.plannedCents ?? 0) + moved,
    floorCents: existingTarget?.floorCents ?? null,
  };
  return { ...allocation, items: updatedItems };
}

export function compensateGoalIfOver(
  allocation: CategoryBudgetAllocation,
  availCents: number,
  reasonCode: string,
  deltaCents: number,
): CategoryBudgetAllocation {
  const over = allocationPlannedTotalCents(allocation) - availCents;
  if (over <= 0 || allocation.goalCents <= 0) return allocation;
  const cut = Math.min(over, allocation.goalCents);
  const activeNotice = allocation.notice && !allocation.notice.acknowledged ? allocation.notice : null;
  const previous = activeNotice?.previousCents ?? allocation.goalCents;
  const accumulatedDelta = (activeNotice?.deltaCents ?? 0) + Math.max(0, deltaCents);
  const updatedGoal = allocation.goalCents - cut;
  return {
    ...allocation,
    goalCents: updatedGoal,
    notice: {
      kindCode: 'goal_reduced',
      previousCents: previous,
      newCents: updatedGoal,
      deltaCents: accumulatedDelta,
      reasonCode,
      acknowledged: false,
    },
  };
}

// ============================================================================
// CONTAS FIXAS E RECEITAS FIXAS ATIVAS
// ============================================================================

const ADVANCE_FIXED_PREFIX = 'adv-fixed-';
const ADVANCE_FIXED_SEP = '--';

export function advanceFixedTransactionId(targetMonth: YearMonth, billId: string): string {
  return `${ADVANCE_FIXED_PREFIX}${formatYm(targetMonth)}${ADVANCE_FIXED_SEP}${billId}`;
}

export function advancedFixedBillIdsForMonth(targetMonth: YearMonth, transactions: TransactionItem[]): Set<string> {
  const prefix = `${ADVANCE_FIXED_PREFIX}${formatYm(targetMonth)}${ADVANCE_FIXED_SEP}`;
  const set = new Set<string>();
  for (const tx of transactions) {
    if (tx.id.startsWith(prefix)) {
      const billId = tx.id.slice(prefix.length);
      if (billId) set.add(billId);
    }
  }
  return set;
}

export function isFixedBillActiveInMonth(
  bill: FixedBill,
  mesAtual: YearMonth,
  paidFixedKeys: string[],
  hojeYm: YearMonth = currentYm(),
  hasActivity = false,
): boolean {
  const ymStr = formatYm(mesAtual);
  if (paidFixedKeys.includes(`${ymStr}|${bill.id}`)) return true;
  if (bill.fimYm.trim()) {
    const fim = parseYm(bill.fimYm);
    if (fim && ymIsAfter(mesAtual, fim)) return false;
  }
  if (bill.inicioYm.trim()) {
    const inicio = parseYm(bill.inicioYm);
    if (inicio && ymIsBefore(mesAtual, inicio)) return false;
  } else if (ymIsBefore(mesAtual, hojeYm) && !hasActivity) {
    return false;
  }
  return true;
}

export function isFixedIncomeActiveInMonth(
  income: FixedIncome,
  mesAtual: YearMonth,
  receivedKeys: string[],
  hojeYm: YearMonth = currentYm(),
  hasActivity = false,
): boolean {
  const ymStr = formatYm(mesAtual);
  if (receivedKeys.includes(`${ymStr}|${income.id}`)) return true;
  if (income.fimYm.trim()) {
    const fim = parseYm(income.fimYm);
    if (fim && ymIsAfter(mesAtual, fim)) return false;
  }
  if (income.inicioYm.trim()) {
    const inicio = parseYm(income.inicioYm);
    if (inicio && ymIsBefore(mesAtual, inicio)) return false;
  } else if (ymIsBefore(mesAtual, hojeYm) && !hasActivity) {
    return false;
  }
  return true;
}

export function isFixedIncomeSalaryCategory(income: FixedIncome): boolean {
  const cat = income.categoria.trim().toLowerCase();
  return cat === 'salário' || cat === 'salario';
}

export function activeFixedIncomesOf(
  mesAtual: YearMonth,
  state: FinanceUiState,
  txsDoMes: TransactionItem[],
  hojeYm: YearMonth = currentYm(),
): FixedIncome[] {
  const ymPrefix = `${formatYm(mesAtual)}|`;
  const hasActivity =
    txsDoMes.length > 0 ||
    state.paidFixedKeys.some((k) => k.startsWith(ymPrefix)) ||
    state.receivedFixedIncomeKeys.some((k) => k.startsWith(ymPrefix));
  return state.fixedIncomes.filter((inc) =>
    isFixedIncomeActiveInMonth(inc, mesAtual, state.receivedFixedIncomeKeys, hojeYm, hasActivity),
  );
}

export function activeFixedBillsOf(
  mesAtual: YearMonth,
  state: FinanceUiState,
  txsDoMes: TransactionItem[],
  hojeYm: YearMonth = currentYm(),
): FixedBill[] {
  const ymPrefix = `${formatYm(mesAtual)}|`;
  const hasActivity =
    txsDoMes.length > 0 ||
    state.paidFixedKeys.some((k) => k.startsWith(ymPrefix)) ||
    state.receivedFixedIncomeKeys.some((k) => k.startsWith(ymPrefix));
  const advancedIds = advancedFixedBillIdsForMonth(mesAtual, state.transactions);
  return state.fixedBills.filter(
    (bill) =>
      !advancedIds.has(bill.id) &&
      isFixedBillActiveInMonth(bill, mesAtual, state.paidFixedKeys, hojeYm, hasActivity),
  );
}

// ============================================================================
// RENDA-BASE E CÁLCULO MENSAL
// ============================================================================

export function baseIncomeCentsOf(
  state: FinanceUiState,
  txsDoMes: TransactionItem[],
  mesAtual?: YearMonth,
  hojeYm: YearMonth = currentYm(),
): number {
  const receitas = txsDoMes.filter((t) => t.tipo === 'INCOME');
  const recTotal = receitas.reduce((acc, r) => acc + Math.max(0, r.valorCents), 0);
  const evalYm = mesAtual ?? hojeYm;
  const activeFI = activeFixedIncomesOf(evalYm, state, txsDoMes, hojeYm);

  if (mesAtual && ymIsBefore(mesAtual, hojeYm)) {
    return recTotal + activeFI.reduce((acc, f) => acc + Math.max(0, f.valorCents), 0);
  }

  const salarioPadrao = salarioPadraoMensalCents(state.settings);
  const salariosLancados = receitas
    .filter(isSalaryIncome)
    .reduce((acc, r) => acc + Math.max(0, r.valorCents), 0);
  const fixedSalary = activeFI
    .filter(isFixedIncomeSalaryCategory)
    .reduce((acc, f) => acc + Math.max(0, f.valorCents), 0);
  const extras = receitas
    .filter((r) => !isSalaryIncome(r))
    .reduce((acc, r) => acc + Math.max(0, r.valorCents), 0);
  const fixedNonSalary = activeFI
    .filter((f) => !isFixedIncomeSalaryCategory(f))
    .reduce((acc, f) => acc + Math.max(0, f.valorCents), 0);

  return Math.max(salariosLancados + fixedSalary, salarioPadrao) + extras + fixedNonSalary;
}

export function resolveEffectiveAllocation(
  allocation: CategoryBudgetAllocation,
  incomeCents: number,
): CategoryBudgetAllocation {
  if (isAllocationLegacy(allocation)) {
    return migrateAllocationFromPercentages(
      allocation.legacyPercentages ?? {},
      allocation.legacyGoalsPercentage,
      incomeCents,
    );
  }
  return allocation;
}

export function calcularOrcamentoMensal(
  mesAtual: YearMonth,
  state: FinanceUiState,
  txsDoMes: TransactionItem[],
  hojeIso: string,
): BudgetMonth {
  const ymStr = formatYm(mesAtual);
  const hojeYm = dateToYm(hojeIso) ?? currentYm();
  const incomeCents = Math.max(0, baseIncomeCentsOf(state, txsDoMes, mesAtual, hojeYm));
  const activeBills = activeFixedBillsOf(mesAtual, state, txsDoMes, hojeYm);
  const fixedCents = activeBills.reduce((acc, b) => acc + Math.max(0, b.valorCents), 0);
  const avail = availableCents(incomeCents, fixedCents);
  const salarioPadrao = salarioPadraoMensalCents(state.settings);
  const alloc = resolveEffectiveAllocation(
    state.settings.budgetAllocation,
    salarioPadrao > 0 ? salarioPadrao : incomeCents,
  );
  const paidSet = new Set(state.paidFixedKeys);

  const billsByCat = new Map<string, FixedBill[]>();
  for (const bill of activeBills) {
    const norm = normalizeCategory(bill.categoria);
    const list = billsByCat.get(norm) ?? [];
    list.push(bill);
    billsByCat.set(norm, list);
  }

  const orderedCats = [...getDisplayOrder()];
  const fixedCats: string[] = [];
  for (const cat of orderedCats) {
    if (billsByCat.has(cat)) fixedCats.push(cat);
  }
  for (const cat of billsByCat.keys()) {
    if (!fixedCats.includes(cat)) fixedCats.push(cat);
  }

  const fixedLines: BudgetLine[] = fixedCats.map((cat) => {
    const catBills = billsByCat.get(cat) ?? [];
    const planned = catBills.reduce((acc, b) => acc + Math.max(0, b.valorCents), 0);
    let paidCents = 0;
    let paidCount = 0;
    let hasOverdue = false;
    let creditCount = 0;
    let creditPaidCount = 0;

    for (const bill of catBills) {
      const isCredit = isCreditPaymentMethod(bill.formaPagamento);
      if (isCredit) creditCount += 1;
      const isPaid = paidSet.has(`${ymStr}|${bill.id}`);
      if (isPaid) {
        paidCents += Math.max(0, bill.valorCents);
        paidCount += 1;
        if (isCredit) creditPaidCount += 1;
      } else if (!isCredit) {
        const dueIso = ymAtDay(mesAtual, Math.max(1, Math.min(daysInMonth(mesAtual), bill.diaVencimento)));
        if (compareIsoDate(hojeIso, dueIso) > 0) hasOverdue = true;
      }
    }

    const catKey = categoryKeyOf(cat, true);
    return {
      key: cat,
      label: catKey === 'assinaturas_fixas' ? 'Assinaturas' : cat,
      categoryKey: catKey,
      layer: 'fixed',
      plannedCents: planned,
      spentCents: paidCents,
      floorCents: null,
      percentOfAvailable: 0,
      status: 'ok',
      bills: catBills.length,
      billsPaid: paidCount,
      hasOverdueBill: hasOverdue,
      creditBills: creditCount,
      creditBillsPaid: creditPaidCount,
    };
  });

  const varExpenseByCat = new Map<string, number>();
  for (const tx of txsDoMes) {
    if (tx.tipo !== 'EXPENSE') continue;
    const norm = normalizeCategory(tx.categoria);
    const delta = signedCategoryExpenseCentsBasic(tx);
    if (delta !== 0) varExpenseByCat.set(norm, (varExpenseByCat.get(norm) ?? 0) + delta);
  }
  for (const [k, v] of varExpenseByCat.entries()) {
    varExpenseByCat.set(k, Math.max(0, v));
  }

  const aportesMetasCents = Math.max(
    0,
    state.goalLedger
      .filter((item) => {
        if (isInitialBalanceLedger(item)) return false;
        const ym = dateToYm(item.dataIso);
        return ym !== null && ymEquals(ym, mesAtual);
      })
      .reduce((acc, m) => acc + m.valorCents, 0),
  );

  interface RawVar {
    cat: string;
    displayLabel: string;
    layer: CategoryLayer;
    plannedCents: number;
    spentCents: number;
    floorCents: number | null;
  }
  const activeVarLines: RawVar[] = [];
  const unbudgeted: BudgetLine[] = [];

  for (const cat of orderedCats) {
    const layer = layerOfCategory(cat);
    const spent = varExpenseByCat.get(cat) ?? 0;
    const planned = plannedCentsFor(alloc, cat);
    const floor = floorCentsFor(alloc, cat);
    if (planned > 0) {
      const effectiveLayer: CategoryLayer = layer === 'fixed' ? 'essential' : layer;
      activeVarLines.push({
        cat,
        displayLabel: layer === 'fixed' && billsByCat.has(cat) ? `${cat} (avulsos)` : cat,
        layer: effectiveLayer,
        plannedCents: planned,
        spentCents: spent,
        floorCents: floor,
      });
    } else if (spent > 0) {
      unbudgeted.push({
        key: cat,
        label: cat,
        categoryKey: categoryKeyOf(cat, false),
        layer,
        plannedCents: 0,
        spentCents: spent,
        floorCents: null,
        percentOfAvailable: 0,
        status: 'over',
        bills: 0,
        billsPaid: 0,
        hasOverdueBill: false,
        creditBills: 0,
        creditBillsPaid: 0,
      });
    }
  }

  const varPlannedTotal = activeVarLines.reduce((acc, l) => acc + l.plannedCents, 0);
  const activeColchaoCents =
    isMesColchao(state.settings, ymStr) && incomeCents > 0
      ? Math.max(0, Math.min(Math.max(0, avail - varPlannedTotal), Math.max(0, state.settings.colchaoValorCents)))
      : 0;
  const rawGoalPlanned = Math.max(0, alloc.goalCents);
  const goalPlannedCents =
    activeColchaoCents > 0
      ? Math.min(rawGoalPlanned, Math.max(0, avail - varPlannedTotal - activeColchaoCents))
      : rawGoalPlanned;
  const distributed = goalPlannedCents + activeColchaoCents + varPlannedTotal;
  const rem = remainingCents(avail, distributed);
  const percents = percentsOfAvailable([goalPlannedCents, ...activeVarLines.map((l) => l.plannedCents)], avail);

  const goal: BudgetLine = {
    key: 'Metas e Acordos',
    label: 'Metas e Acordos',
    categoryKey: 'meta',
    layer: 'flexible',
    plannedCents: goalPlannedCents,
    spentCents: aportesMetasCents,
    floorCents: null,
    percentOfAvailable: percents[0] ?? 0,
    status: 'ok',
    bills: 0,
    billsPaid: 0,
    hasOverdueBill: false,
    creditBills: 0,
    creditBillsPaid: 0,
  };

  const essentialLines: BudgetLine[] = [];
  const flexibleLines: BudgetLine[] = [];
  activeVarLines.forEach((raw, idx) => {
    const line: BudgetLine = {
      key: raw.cat,
      label: raw.displayLabel,
      categoryKey: categoryKeyOf(raw.cat, false),
      layer: raw.layer,
      plannedCents: raw.plannedCents,
      spentCents: raw.spentCents,
      floorCents: raw.floorCents,
      percentOfAvailable: percents[idx + 1] ?? 0,
      status: budgetStatusOf(raw.spentCents, raw.plannedCents),
      bills: 0,
      billsPaid: 0,
      hasOverdueBill: false,
      creditBills: 0,
      creditBillsPaid: 0,
    };
    if (raw.layer === 'essential') essentialLines.push(line);
    else flexibleLines.push(line);
  });

  return {
    incomeCents,
    fixedCents,
    availableCents: avail,
    distributedCents: distributed,
    remainingCents: rem,
    fixedLines,
    goal,
    essentialLines,
    flexibleLines,
    unbudgeted,
    colchaoCents: activeColchaoCents,
  };
}

export function calcularDistribuicaoMensal(
  anoMes: YearMonth,
  rendaTotalCents: number,
  contasFixasCents: number,
  settings: AppSettings,
  despesasVariaveisRealizadasCents = 0,
): DistribuicaoMes {
  const income = Math.max(0, rendaTotalCents);
  const fixed = Math.max(0, contasFixasCents);
  const avail = Math.max(0, availableCents(income, fixed));
  const eff = resolveEffectiveAllocation(settings.budgetAllocation, income);

  let variavel = 0;
  if (income > 0) {
    if (!isAllocationEmpty(eff)) {
      const varPlanned = Object.values(eff.items).reduce((acc, p) => acc + Math.max(0, p.plannedCents), 0);
      variavel = Math.min(avail, varPlanned);
    } else {
      variavel = Math.min(avail, Math.max(0, settings.tetoVariavelCents));
    }
  }

  const variavelComprometida =
    income <= 0 ? 0 : Math.min(avail, Math.max(variavel, Math.max(0, despesasVariaveisRealizadasCents)));
  const restAposVar = Math.max(0, avail - variavelComprometida);
  const colchao =
    isMesColchao(settings, formatYm(anoMes)) && income > 0
      ? Math.min(restAposVar, Math.max(0, settings.colchaoValorCents))
      : 0;
  const restAposColchao = Math.max(0, restAposVar - colchao);
  const aporte =
    income <= 0
      ? 0
      : !isAllocationEmpty(eff)
      ? Math.min(restAposColchao, Math.max(0, eff.goalCents))
      : restAposColchao;

  const sugestao01 = settings.mensalUnico ? aporte : Math.round(aporte / 2);
  const sugestao15 = settings.mensalUnico ? 0 : aporte - sugestao01;

  return {
    contasFixasCents: fixed,
    orcamentoVariavelCents: variavel,
    colchaoPosFeriasCents: colchao,
    aportePrincipalCents: aporte,
    sugestaoDia01Cents: sugestao01,
    sugestaoDia15Cents: sugestao15,
  };
}
