import {
  activeFixedBillsOf,
  activeFixedIncomesOf,
  baseIncomeCentsOf,
  calcularDistribuicaoMensal,
  isFixedIncomeSalaryCategory,
  resolveEffectiveAllocation,
  type DistribuicaoMes,
} from './budget';
import { isSalaryIncome } from './categories';
import {
  calculateProjectedCashExpensesCents,
  calculateRealizedExpensesCents,
  effectiveFixedBillDueDay,
} from './creditCard';
import {
  addMonths,
  currentYm,
  dateToYm,
  dayOfMonth,
  daysInMonth,
  formatMesCurto,
  formatYm,
  ymEquals,
  ymIsAfter,
  ymIsBefore,
  type YearMonth,
} from './date';
import {
  effectiveYearMonth,
  isCreditPaymentMethod,
  isRolloverHandled,
  type FinanceUiState,
  type FixedBill,
  type FixedIncome,
  type TransactionItem,
} from './models';

export interface MonthlyFinancialSummary {
  mesAtual: YearMonth;
  activeFixedBills: FixedBill[];
  activeFixedIncomes: FixedIncome[];
  despesasVar: TransactionItem[];
  creditoDoMes: TransactionItem[];
  receitas: TransactionItem[];
  recTotalCents: number;
  fixTotalCents: number;
  varTotalCents: number;
  creditoTotalCents: number;
  fixedIncomeTotalCents: number;
  baseRendaCents: number;
  cashOutflowTotalCents: number;
  saldoPrevistoCents: number;
  saldoRealizadoCents: number;
  dist: DistribuicaoMes;
  tetoDiarioAtivoCents: number;
  livreDiariasCents: number;
}

export interface QuinzenaPeriodBudget {
  index: 1 | 2;
  title: string;
  startDay: number;
  endDay: number;
  totalDays: number;
  remainingDays: number;
  isCurrent: boolean;
  isClosed: boolean;
  statusTag: string;
  incomePlannedCents: number;
  incomeRealizedCents: number;
  fixedPlannedCents: number;
  fixedPaidCents: number;
  cashAfterFixedCents: number;
  variableLimitBaseCents: number;
  variableLimitEffectiveCents: number;
  variableSpentCents: number;
  variableRemainingCents: number;
  dailyRecommendedCents: number;
  goalAndColchaoSuggestedCents: number;
  realizedCashBalanceCents: number;
  cashOutflowPlannedCents: number;
  cashBalanceProjectedCents: number;
}

export interface QuinzenaMonthlyBudgetPlan {
  mesAtual: YearMonth;
  isQuinzenalActive: boolean;
  splitDayQ2: number;
  q1: QuinzenaPeriodBudget;
  q2: QuinzenaPeriodBudget;
  activeQuinzena: QuinzenaPeriodBudget;
  monthlyVariableLimitCents: number;
  monthlyGoalAndColchaoCents: number;
  cashShortfallQ1Cents: number;
  reserveFromQ1ForQ2FixedCents: number;
}

export interface MonthRolloverOffer {
  sourceMonth: YearMonth;
  targetMonth: YearMonth;
  realizedSurplusCents: number;
  hasPendingBillsOrExpensesInSource: boolean;
  isSourceMonthInProgress: boolean;
}

export function signedExpenseForCategory(tx: TransactionItem): number {
  if (tx.tipo !== 'EXPENSE') return 0;
  const c = Math.max(0, tx.valorCents);
  if (!isCreditPaymentMethod(tx.formaPagamento)) return c;
  if (tx.creditEntryType === 'REFUND') return -c;
  if (tx.creditEntryType === 'ADVANCE' || tx.creditEntryType === 'CARRYOVER') return 0;
  return c;
}

export function calcularResumoMensal(
  mesAtual: YearMonth,
  state: FinanceUiState,
  todayIsoStr: string,
  txsPreFiltradas?: TransactionItem[],
): MonthlyFinancialSummary {
  const hojeYm = dateToYm(todayIsoStr) ?? currentYm();
  const ymStr = formatYm(mesAtual);
  const txsDoMes = txsPreFiltradas ?? state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), mesAtual));
  const activeFixedBills = activeFixedBillsOf(mesAtual, state, txsDoMes, hojeYm);
  const activeFixedIncomes = activeFixedIncomesOf(mesAtual, state, txsDoMes, hojeYm);

  const despesasVar = txsDoMes.filter((t) => t.tipo === 'EXPENSE');
  const creditoDoMes = despesasVar.filter((t) => isCreditPaymentMethod(t.formaPagamento));
  const receitas = txsDoMes.filter((t) => t.tipo === 'INCOME');

  const fixedIncomeTotalCents = activeFixedIncomes.reduce((a, f) => a + Math.max(0, f.valorCents), 0);
  const recTotalCents = receitas.reduce((a, r) => a + Math.max(0, r.valorCents), 0) + fixedIncomeTotalCents;
  const fixTotalCents = activeFixedBills.reduce((a, b) => a + Math.max(0, b.valorCents), 0);
  const varTotalCents = Math.max(0, despesasVar.reduce((a, d) => a + signedExpenseForCategory(d), 0));
  const creditoTotalCents = Math.max(0, creditoDoMes.reduce((a, d) => a + signedExpenseForCategory(d), 0));

  const cashOutflowTotalCents = calculateProjectedCashExpensesCents(mesAtual, state, txsDoMes, activeFixedBills, todayIsoStr);
  const saldoPrevistoCents = recTotalCents - cashOutflowTotalCents;

  const recRecebidaCents =
    receitas.filter((r) => r.status === 'PAID').reduce((a, r) => a + Math.max(0, r.valorCents), 0) +
    activeFixedIncomes
      .filter((f) => state.receivedFixedIncomeKeys.includes(`${ymStr}|${f.id}`))
      .reduce((a, f) => a + Math.max(0, f.valorCents), 0);
  const realizedExpensesCents = calculateRealizedExpensesCents(mesAtual, state, txsDoMes, activeFixedBills);
  const saldoRealizadoCents = recRecebidaCents - realizedExpensesCents;

  const baseRendaCents = baseIncomeCentsOf(state, txsDoMes, mesAtual, hojeYm);
  const effAlloc = resolveEffectiveAllocation(state.settings.budgetAllocation, baseRendaCents);
  const dist = calcularDistribuicaoMensal(
    mesAtual,
    baseRendaCents,
    fixTotalCents,
    { ...state.settings, budgetAllocation: effAlloc },
    varTotalCents,
  );
  const tetoDiarioAtivoCents = dist.orcamentoVariavelCents;
  const livreDiariasCents = Math.max(0, tetoDiarioAtivoCents - varTotalCents);

  return {
    mesAtual,
    activeFixedBills,
    activeFixedIncomes,
    despesasVar,
    creditoDoMes,
    receitas,
    recTotalCents,
    fixTotalCents,
    varTotalCents,
    creditoTotalCents,
    fixedIncomeTotalCents,
    baseRendaCents,
    cashOutflowTotalCents,
    saldoPrevistoCents,
    saldoRealizadoCents,
    dist,
    tetoDiarioAtivoCents,
    livreDiariasCents,
  };
}

function isIncomeInFirstQuinzena(tx: TransactionItem, ymStr: string, diaFimQ1: number): boolean {
  const nome = tx.nome.toLowerCase();
  if (tx.id === `sal-${ymStr}-01` || nome.includes('1ª quinzena') || nome.includes('1a quinzena')) return true;
  if (tx.id === `sal-${ymStr}-15` || nome.includes('2ª quinzena') || nome.includes('2a quinzena')) return false;
  return dayOfMonth(tx.dataIso) <= diaFimQ1;
}

export function calcularPlanoOrcamentoQuinzenal(
  mesAtual: YearMonth,
  state: FinanceUiState,
  todayIsoStr: string,
  txsPreFiltradas?: TransactionItem[],
): QuinzenaMonthlyBudgetPlan {
  const settings = state.settings;
  const hojeYm = dateToYm(todayIsoStr) ?? currentYm();
  const hojeDia = dayOfMonth(todayIsoStr);
  const ymStr = formatYm(mesAtual);
  const monthLen = daysInMonth(mesAtual);
  const diaInicioQ2 = Math.max(2, Math.min(monthLen, settings.diaPagamentoQ2));
  const diaFimQ1 = Math.max(1, diaInicioQ2 - 1);
  const daysQ1 = diaFimQ1;
  const daysQ2 = Math.max(1, monthLen - diaInicioQ2 + 1);

  const summary = calcularResumoMensal(mesAtual, state, todayIsoStr, txsPreFiltradas);
  const paidSet = new Set(state.paidFixedKeys);
  const recFixedSet = new Set(state.receivedFixedIncomeKeys);
  const isPastMonth = ymIsBefore(mesAtual, hojeYm);

  const recQ1 = summary.receitas.filter((r) => isIncomeInFirstQuinzena(r, ymStr, diaFimQ1));
  const recQ2 = summary.receitas.filter((r) => !isIncomeInFirstQuinzena(r, ymStr, diaFimQ1));
  const fiQ1 = summary.activeFixedIncomes.filter((f) => f.diaRecebimento <= diaFimQ1);
  const fiQ2 = summary.activeFixedIncomes.filter((f) => f.diaRecebimento > diaFimQ1);

  const salPadraoQ1 = Math.max(0, settings.salarioDia01Cents);
  const salPadraoQ2 = settings.mensalUnico ? 0 : Math.max(0, settings.salarioDia15Cents);

  const plannedIncome = (recs: TransactionItem[], fis: FixedIncome[], salPadrao: number) => {
    if (isPastMonth) {
      return recs.reduce((a, r) => a + Math.max(0, r.valorCents), 0) + fis.reduce((a, f) => a + Math.max(0, f.valorCents), 0);
    }
    const salTx = recs.filter(isSalaryIncome).reduce((a, r) => a + Math.max(0, r.valorCents), 0);
    const salFi = fis.filter(isFixedIncomeSalaryCategory).reduce((a, f) => a + Math.max(0, f.valorCents), 0);
    const extras = recs.filter((r) => !isSalaryIncome(r)).reduce((a, r) => a + Math.max(0, r.valorCents), 0);
    const fiExtra = fis.filter((f) => !isFixedIncomeSalaryCategory(f)).reduce((a, f) => a + Math.max(0, f.valorCents), 0);
    return Math.max(salTx + salFi, salPadrao) + extras + fiExtra;
  };

  const incomePlannedQ1 = plannedIncome(recQ1, fiQ1, salPadraoQ1);
  const incomePlannedQ2 = plannedIncome(recQ2, fiQ2, salPadraoQ2);
  const incomeRealizedQ1 =
    recQ1.filter((r) => r.status === 'PAID').reduce((a, r) => a + Math.max(0, r.valorCents), 0) +
    fiQ1.filter((f) => recFixedSet.has(`${ymStr}|${f.id}`)).reduce((a, f) => a + Math.max(0, f.valorCents), 0);
  const incomeRealizedQ2 =
    recQ2.filter((r) => r.status === 'PAID').reduce((a, r) => a + Math.max(0, r.valorCents), 0) +
    fiQ2.filter((f) => recFixedSet.has(`${ymStr}|${f.id}`)).reduce((a, f) => a + Math.max(0, f.valorCents), 0);

  const billsQ1 = summary.activeFixedBills.filter((b) => effectiveFixedBillDueDay(b, state) <= diaFimQ1);
  const billsQ2 = summary.activeFixedBills.filter((b) => effectiveFixedBillDueDay(b, state) >= diaInicioQ2);
  const fixedPlannedQ1 = billsQ1.reduce((a, b) => a + Math.max(0, b.valorCents), 0);
  const fixedPlannedQ2 = billsQ2.reduce((a, b) => a + Math.max(0, b.valorCents), 0);
  const fixedPaidQ1 = billsQ1.filter((b) => paidSet.has(`${ymStr}|${b.id}`)).reduce((a, b) => a + Math.max(0, b.valorCents), 0);
  const fixedPaidQ2 = billsQ2.filter((b) => paidSet.has(`${ymStr}|${b.id}`)).reduce((a, b) => a + Math.max(0, b.valorCents), 0);

  const cashAfterFixedQ1 = incomePlannedQ1 - fixedPlannedQ1;
  const cashAfterFixedQ2 = incomePlannedQ2 - fixedPlannedQ2;
  const shortfallQ1 = Math.max(0, -cashAfterFixedQ1);
  const reserveFromQ1ForQ2 = Math.min(Math.max(0, cashAfterFixedQ1), Math.max(0, -cashAfterFixedQ2));
  const maxSafeVarQ1 = Math.max(0, cashAfterFixedQ1 - Math.max(0, -cashAfterFixedQ2));
  const maxSafeVarQ2 = Math.max(0, cashAfterFixedQ2 - shortfallQ1);

  const monthlyVarLimit = Math.max(0, summary.tetoDiarioAtivoCents);
  const monthlyGoalAndColchao = Math.max(0, summary.dist.aportePrincipalCents + summary.dist.colchaoPosFeriasCents);
  const idealQ1 = Math.floor((monthlyVarLimit * daysQ1 + monthLen / 2) / monthLen);
  const minNeededQ1 = Math.max(0, monthlyVarLimit - maxSafeVarQ2);
  const baseVarQ1 = Math.min(Math.min(monthlyVarLimit, maxSafeVarQ1), Math.max(idealQ1, minNeededQ1));
  const baseVarQ2 = Math.max(0, monthlyVarLimit - baseVarQ1);

  const cashDayOfTx = (tx: TransactionItem) =>
    isCreditPaymentMethod(tx.formaPagamento)
      ? tx.faturaDia > 0 ? tx.faturaDia : settings.diaVencimentoCartao
      : dayOfMonth(tx.dataIso);

  const varSpentQ1 = Math.max(0, summary.despesasVar.filter((d) => cashDayOfTx(d) <= diaFimQ1).reduce((a, d) => a + signedExpenseForCategory(d), 0));
  const varSpentQ2 = Math.max(0, summary.despesasVar.filter((d) => cashDayOfTx(d) >= diaInicioQ2).reduce((a, d) => a + signedExpenseForCategory(d), 0));

  const txsDoMes = txsPreFiltradas ?? state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), mesAtual));
  const realizedExpQ1 = calculateRealizedExpensesCents(mesAtual, state, txsDoMes, summary.activeFixedBills, [1, diaFimQ1]);
  const realizedExpQ2 = calculateRealizedExpensesCents(mesAtual, state, txsDoMes, summary.activeFixedBills, [diaInicioQ2, monthLen]);
  const cashOutQ1 = calculateProjectedCashExpensesCents(mesAtual, state, txsDoMes, summary.activeFixedBills, todayIsoStr, [1, diaFimQ1]);
  const cashOutQ2 = calculateProjectedCashExpensesCents(mesAtual, state, txsDoMes, summary.activeFixedBills, todayIsoStr, [diaInicioQ2, monthLen]);

  const isCurrentMonth = ymEquals(hojeYm, mesAtual);
  const q1Current = isCurrentMonth && hojeDia <= diaFimQ1;
  const q2Current = isCurrentMonth && hojeDia >= diaInicioQ2;
  const q1Closed = isPastMonth || (isCurrentMonth && hojeDia >= diaInicioQ2);
  const q2Closed = isPastMonth;

  const effVarQ1 = baseVarQ1;
  const effVarQ2 = q1Closed || varSpentQ1 > baseVarQ1 ? Math.max(0, monthlyVarLimit - varSpentQ1) : baseVarQ2;
  const remDaysQ1 = q1Current ? Math.max(1, diaFimQ1 - hojeDia + 1) : q1Closed ? 1 : daysQ1;
  const remDaysQ2 = q2Current ? Math.max(1, monthLen - hojeDia + 1) : q2Closed ? 1 : daysQ2;
  const remVarQ1 = effVarQ1 - varSpentQ1;
  const remVarQ2 = effVarQ2 - varSpentQ2;

  const committedQ1 = q1Closed ? varSpentQ1 : Math.max(effVarQ1, varSpentQ1);
  const committedQ2 = q2Closed ? varSpentQ2 : Math.max(effVarQ2, varSpentQ2);
  const netQ1 = cashAfterFixedQ1 - committedQ1;
  const netQ2 = cashAfterFixedQ2 - committedQ2;
  const goalQ1 = Math.min(monthlyGoalAndColchao, Math.max(0, netQ1 - Math.max(0, -netQ2)));
  const goalQ2 = Math.max(0, monthlyGoalAndColchao - goalQ1);

  const q1: QuinzenaPeriodBudget = {
    index: 1,
    title: '1ª Quinzena',
    startDay: 1,
    endDay: diaFimQ1,
    totalDays: daysQ1,
    remainingDays: remDaysQ1,
    isCurrent: q1Current,
    isClosed: q1Closed,
    statusTag: q1Current ? 'Atual' : q1Closed ? 'Encerrada' : 'Futura',
    incomePlannedCents: incomePlannedQ1,
    incomeRealizedCents: incomeRealizedQ1,
    fixedPlannedCents: fixedPlannedQ1,
    fixedPaidCents: fixedPaidQ1,
    cashAfterFixedCents: cashAfterFixedQ1,
    variableLimitBaseCents: baseVarQ1,
    variableLimitEffectiveCents: effVarQ1,
    variableSpentCents: varSpentQ1,
    variableRemainingCents: remVarQ1,
    dailyRecommendedCents: remVarQ1 > 0 && !q1Closed ? Math.round(remVarQ1 / remDaysQ1) : 0,
    goalAndColchaoSuggestedCents: goalQ1,
    realizedCashBalanceCents: incomeRealizedQ1 - realizedExpQ1,
    cashOutflowPlannedCents: cashOutQ1,
    cashBalanceProjectedCents: incomePlannedQ1 - cashOutQ1,
  };

  const q2: QuinzenaPeriodBudget = {
    index: 2,
    title: '2ª Quinzena',
    startDay: diaInicioQ2,
    endDay: monthLen,
    totalDays: daysQ2,
    remainingDays: remDaysQ2,
    isCurrent: q2Current,
    isClosed: q2Closed,
    statusTag: q2Current ? 'Atual' : q2Closed ? 'Encerrada' : isCurrentMonth ? 'Próxima' : 'Futura',
    incomePlannedCents: incomePlannedQ2,
    incomeRealizedCents: incomeRealizedQ2,
    fixedPlannedCents: fixedPlannedQ2,
    fixedPaidCents: fixedPaidQ2,
    cashAfterFixedCents: cashAfterFixedQ2,
    variableLimitBaseCents: baseVarQ2,
    variableLimitEffectiveCents: effVarQ2,
    variableSpentCents: varSpentQ2,
    variableRemainingCents: remVarQ2,
    dailyRecommendedCents: remVarQ2 > 0 && !q2Closed ? Math.round(remVarQ2 / remDaysQ2) : 0,
    goalAndColchaoSuggestedCents: goalQ2,
    realizedCashBalanceCents: incomeRealizedQ2 - realizedExpQ2,
    cashOutflowPlannedCents: cashOutQ2,
    cashBalanceProjectedCents: incomePlannedQ2 - cashOutQ2,
  };

  return {
    mesAtual,
    isQuinzenalActive: !settings.mensalUnico,
    splitDayQ2: diaInicioQ2,
    q1,
    q2,
    activeQuinzena: q2Current ? q2 : q1,
    monthlyVariableLimitCents: monthlyVarLimit,
    monthlyGoalAndColchaoCents: monthlyGoalAndColchao,
    cashShortfallQ1Cents: shortfallQ1,
    reserveFromQ1ForQ2FixedCents: reserveFromQ1ForQ2,
  };
}

export function rolloverTransactionId(sourceMonth: YearMonth): string {
  return `rollover-${formatYm(sourceMonth)}`;
}

export function formatRolloverLabel(ym: YearMonth): string {
  return formatMesCurto(ym);
}

export function calculateMonthRolloverOffer(
  targetMonth: YearMonth,
  state: FinanceUiState,
  todayIsoStr: string,
): MonthRolloverOffer | null {
  const hojeYm = dateToYm(todayIsoStr) ?? currentYm();
  if (ymIsBefore(targetMonth, hojeYm) || ymIsAfter(targetMonth, addMonths(hojeYm, 1))) return null;

  const sourceMonth = addMonths(targetMonth, -1);
  const sourceYmStr = formatYm(sourceMonth);
  if (isRolloverHandled(state.settings, sourceYmStr)) return null;
  if (state.transactions.some((t) => t.id === rolloverTransactionId(sourceMonth))) return null;

  const txsSource = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), sourceMonth));
  const hasActivity =
    txsSource.length > 0 ||
    state.paidFixedKeys.some((k) => k.startsWith(`${sourceYmStr}|`)) ||
    state.receivedFixedIncomeKeys.some((k) => k.startsWith(`${sourceYmStr}|`));
  if (!hasActivity) return null;

  const activeFixed = activeFixedBillsOf(sourceMonth, state, txsSource, hojeYm);
  const activeFI = activeFixedIncomesOf(sourceMonth, state, txsSource, hojeYm);
  const recRecebida =
    txsSource.filter((t) => t.tipo === 'INCOME' && t.status === 'PAID').reduce((a, r) => a + Math.max(0, r.valorCents), 0) +
    activeFI
      .filter((f) => state.receivedFixedIncomeKeys.includes(`${sourceYmStr}|${f.id}`))
      .reduce((a, f) => a + Math.max(0, f.valorCents), 0);
  const saidasRealizadas = calculateRealizedExpensesCents(sourceMonth, state, txsSource, activeFixed);
  const surplus = recRecebida - saidasRealizadas;
  if (surplus <= 0) return null;

  const hasPending =
    activeFixed.some((b) => !state.paidFixedKeys.includes(`${sourceYmStr}|${b.id}`)) ||
    txsSource.some((t) => t.tipo === 'EXPENSE' && t.status === 'PENDING');

  return {
    sourceMonth,
    targetMonth,
    realizedSurplusCents: surplus,
    hasPendingBillsOrExpensesInSource: hasPending,
    isSourceMonthInProgress: !ymIsBefore(sourceMonth, hojeYm),
  };
}
