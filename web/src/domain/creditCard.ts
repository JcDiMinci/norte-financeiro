import {
  activeFixedBillsOf,
  advancedFixedBillIdsForMonth,
  baseIncomeCentsOf,
  isFixedBillActiveInMonth,
  signedCategoryExpenseCentsBasic,
} from './budget';
import {
  categoryKeyOf,
  normalizeCategory,
  normalizeIncomeCategory,
} from './categories';
import {
  addDays,
  addMonths,
  compareIsoDate,
  compareYm,
  currentYm,
  dateToYm,
  dayOfMonth,
  dayOfWeek,
  daysBetween,
  daysInMonth,
  formatMesExtenso,
  formatYm,
  generateId,
  parseDateParts,
  parseYm,
  ymAtDay,
  ymEquals,
  ymIsAfter,
  ymIsBefore,
  type YearMonth,
} from './date';
import { formatBrlCents } from './money';
import {
  DEFAULT_CREDIT_CARD_ID,
  UNASSIGNED_CARD_FILTER_ID,
  effectiveYearMonth,
  isCreditPaymentMethod,
  isTxCredit,
  type CategoryKey,
  type CreditCard,
  type FinanceUiState,
  type FixedBill,
  type PaymentStatus,
  type TransactionItem,
  type TransactionType,
} from './models';

export { UNASSIGNED_CARD_FILTER_ID };

export type InvoiceStatus = 'EMPTY' | 'PAID' | 'OVERDUE' | 'CLOSED' | 'OPEN';
export type IncomeCommitmentLevel = 'SAFE' | 'WARNING' | 'CRITICAL';
export type TargetInvoiceCycleWarning = 'NONE' | 'ALREADY_PAID' | 'CLOSED_CURRENT' | 'OVERDUE';

export interface CreditInvoiceSummary {
  cardId: string | null;
  invoiceYm: YearMonth;
  purchasesCents: number;
  carryoverCents: number;
  chargesCents: number;
  refundsCents: number;
  advancesCents: number;
  previousCreditCents: number;
  rawNetCents: number;
  totalCents: number;
  excessCreditCents: number;
  pendingTotalCents: number;
  paidTotalCents: number;
  itemCount: number;
  pendingItemCount: number;
  status: InvoiceStatus;
  closeDateIso: string | null;
  dueDateIso: string | null;
  effectiveOverdueDateIso: string | null;
}

export interface CreditLimitSummary {
  limitCents: number;
  usedLimitCents: number;
  availableLimitCents: number;
  overLimitCents: number;
  percentUsed: number;
  isExceeded: boolean;
  configuredCardsCount: number;
  totalCardsCount: number;
  rawUsedLimitCents: number;
  excessCreditCents: number;
}

export interface ActiveInstallmentGroup {
  groupId: string;
  title: string;
  categoria: string;
  cardId: string;
  cardName: string;
  currentInstallment: number;
  totalInstallments: number;
  remainingCount: number;
  installmentAmountCents: number;
  remainingTotalCents: number;
  lastYearMonth: YearMonth;
  pendingInstallments: TransactionItem[];
}

export interface InstallmentPlan {
  totalParcelas: number;
  baseValorCents: number;
  lastValorCents: number;
  hasDifferentLastInstallment: boolean;
  valoresCents: number[];
}

export interface CreditIncomeCommitment {
  invoicesTotalCents: number;
  baseIncomeCents: number;
  percentInt: number;
  level: IncomeCommitmentLevel;
}

export interface CreditProjectionMonth {
  ym: YearMonth;
  installmentsCents: number;
  singlePurchasesCents: number;
  fixedBillsCents: number;
  totalCents: number;
}

export interface SimulatedInstallmentMonthImpact {
  invoiceYm: YearMonth;
  installmentIndex: number;
  installmentAmountCents: number;
  currentCardInvoiceCents: number;
  newCardInvoiceCents: number;
  currentAllInvoicesCents: number;
  newAllInvoicesCents: number;
  baseIncomeCents: number;
  commitmentBefore: CreditIncomeCommitment;
  commitmentAfter: CreditIncomeCommitment;
  cycleWarning: TargetInvoiceCycleWarning;
}

export interface InstallmentSimulationResult {
  cardId: string;
  cardName: string;
  hasConfiguredCard: boolean;
  totalPurchaseCents: number;
  installmentsCount: number;
  baseInstallmentCents: number;
  lastInstallmentCents: number;
  hasDifferentLastInstallment: boolean;
  firstInvoiceYm: YearMonth;
  lastInvoiceYm: YearMonth;
  firstInvoiceDueDateIso: string;
  firstInvoiceWarning: TargetInvoiceCycleWarning;
  hasAnyClosedOrPaidInvoice: boolean;
  hasLimitConfigured: boolean;
  limitCents: number;
  usedLimitBeforeCents: number;
  usedLimitAfterCents: number;
  availableLimitBeforeCents: number;
  availableLimitAfterCents: number;
  overLimitAfterCents: number;
  exceedsLimitAfter: boolean;
  monthImpacts: SimulatedInstallmentMonthImpact[];
  worstMonthImpact: SimulatedInstallmentMonthImpact | null;
}

export interface CreditPurchaseInvoicePreview {
  cardId: string;
  cardName: string;
  hasConfiguredCard: boolean;
  suggestedYm: YearMonth;
  targetYm: YearMonth;
  isManuallyAdjusted: boolean;
  isOnOrAfterClosingDay: boolean;
  closeDateIso: string;
  dueDateIso: string;
  effectiveOverdueDateIso: string;
  cycleWarning: TargetInvoiceCycleWarning;
  installmentsCount: number;
  totalPurchaseCents: number;
  firstInstallmentCents: number;
  lastInvoiceYm: YearMonth;
  targetInvoiceBeforeCents: number;
  targetInvoiceAfterCents: number;
  hasLimitConfigured: boolean;
  limitCents: number;
  availableLimitBeforeCents: number;
  availableLimitAfterCents: number;
  overLimitAfterCents: number;
  exceedsLimitAfter: boolean;
}

export interface InvoiceCategoryBreakdownItem {
  category: string;
  categoryKey: CategoryKey;
  totalCents: number;
  sharePercent: number;
}

export interface QuickLaunchTemplate {
  nome: string;
  categoria: string;
  formaPagamento: string;
  tipo: TransactionType;
  count: number;
  lastDateIso: string;
  cardId: string;
}

export interface QuinzenaInvoiceCoverage {
  dueDateIso: string | null;
  quinzenaLabel: string;
  incomePlannedCents: number;
  otherExpensesCents: number;
  allInvoicesInPeriodCents: number;
  surplusAfterAllCents: number;
  isCovered: boolean;
  shortfallCents: number;
  suggestedReserveFromPreviousCents: number;
  previousPeriodLabel: string;
}

export const signedCategoryExpenseCents = signedCategoryExpenseCentsBasic;

export function signedCreditInvoiceDeltaCents(tx: TransactionItem): number {
  if (tx.tipo !== 'EXPENSE' || !isTxCredit(tx)) return 0;
  const cents = Math.max(0, Math.round(tx.valorCents));
  switch (tx.creditEntryType) {
    case 'PURCHASE':
    case 'CARRYOVER':
    case 'CHARGE':
      return cents;
    case 'REFUND':
    case 'ADVANCE':
      return -cents;
  }
}

export function effectiveCreditCardsOf(state: FinanceUiState): CreditCard[] {
  return [...state.creditCards].sort((a, b) => {
    if (a.isArchived !== b.isArchived) return a.isArchived ? 1 : -1;
    if (a.isDefault !== b.isDefault) return a.isDefault ? -1 : 1;
    return a.nome.toLowerCase().localeCompare(b.nome.toLowerCase());
  });
}

export function activeCreditCardsOf(state: FinanceUiState): CreditCard[] {
  return effectiveCreditCardsOf(state).filter((c) => !c.isArchived);
}

export function archivedCreditCardsOf(state: FinanceUiState): CreditCard[] {
  return effectiveCreditCardsOf(state).filter((c) => c.isArchived);
}

export function defaultCreditCardOf(state: FinanceUiState): CreditCard | null {
  const active = activeCreditCardsOf(state);
  return active.find((c) => c.isDefault) ?? active[0] ?? null;
}

export function resolveCreditCardFor(cardId: string, state: FinanceUiState): CreditCard {
  const clean = cardId.trim();
  const all = effectiveCreditCardsOf(state);
  if (clean) {
    const found = all.find((c) => c.id === clean);
    if (found) return found;
  }
  const def = defaultCreditCardOf(state);
  if (def) return def;
  if (all[0]) return all[0];
  return {
    id: DEFAULT_CREDIT_CARD_ID,
    nome: 'Cartão Principal',
    diaFechamento: Math.max(1, Math.min(31, state.settings.diaFechamentoCartao)),
    diaVencimento: Math.max(1, Math.min(31, state.settings.diaVencimentoCartao)),
    isDefault: true,
    limiteCents: 0,
    bankPresetId: 'CUSTOM',
    colorHex: '',
    cardBrand: '',
    isArchived: false,
    customInitials: '',
    lastDigits: '',
  };
}

export function isUnassignedCreditCard(cardId: string, state: FinanceUiState): boolean {
  const clean = cardId.trim();
  return !clean || !state.creditCards.some((c) => c.id === clean);
}

export function matchesCreditCardFilter(
  itemCardId: string,
  selectedCardId: string | null | undefined,
  state: FinanceUiState,
): boolean {
  const clean = (selectedCardId ?? '').trim();
  if (!clean) return true;
  if (clean === UNASSIGNED_CARD_FILTER_ID) return isUnassignedCreditCard(itemCardId, state);
  return itemCardId.trim() === clean;
}

export function canDeleteCreditCard(cardId: string, state: FinanceUiState): boolean {
  const clean = cardId.trim();
  if (!clean || !state.creditCards.some((c) => c.id === clean)) return false;
  const isOnlyCard = state.creditCards.length === 1;
  if (state.transactions.some((tx) => tx.cardId === clean || (isOnlyCard && isTxCredit(tx) && !tx.cardId.trim()))) {
    return false;
  }
  if (
    state.fixedBills.some(
      (b) => b.cardId === clean || (isOnlyCard && isCreditPaymentMethod(b.formaPagamento) && !b.cardId.trim()),
    )
  ) {
    return false;
  }
  if (state.creditInvoicePayments.some((p) => p.cardId === clean)) return false;
  return true;
}

export function evaluateArchiveCreditCard(
  cardId: string,
  state: FinanceUiState,
  todayIsoStr: string,
): { canArchive: boolean; reason: string | null } {
  const card = state.creditCards.find((c) => c.id === cardId);
  if (!card) return { canArchive: false, reason: 'Cartão não encontrado.' };
  if (card.isArchived) return { canArchive: false, reason: 'Este cartão já está arquivado.' };
  const hasPendingTx = state.transactions.some(
    (tx) =>
      tx.tipo === 'EXPENSE' &&
      isTxCredit(tx) &&
      tx.status === 'PENDING' &&
      resolveCreditCardFor(tx.cardId, state).id === cardId,
  );
  if (hasPendingTx) {
    return {
      canArchive: false,
      reason: 'Este cartão ainda possui lançamentos ou parcelas pendentes. Quite ou antecipe antes de arquivar.',
    };
  }
  const ymAtual = dateToYm(todayIsoStr) ?? currentYm();
  const ymStr = formatYm(ymAtual);
  const txsDoMes = state.transactions.filter((tx) => ymEquals(effectiveYearMonth(tx), ymAtual));
  const hasPendingBill = activeFixedBillsOf(ymAtual, state, txsDoMes, ymAtual).some(
    (bill) =>
      isCreditPaymentMethod(bill.formaPagamento) &&
      !state.paidFixedKeys.includes(`${ymStr}|${bill.id}`) &&
      resolveCreditCardFor(bill.cardId, state).id === cardId,
  );
  if (hasPendingBill) {
    return {
      canArchive: false,
      reason: 'Este cartão possui contas fixas no crédito em aberto neste mês. Encerre ou pague a fatura antes de arquivar.',
    };
  }
  return { canArchive: true, reason: null };
}

export function effectiveFixedBillDueDay(bill: FixedBill, state: FinanceUiState): number {
  return isCreditPaymentMethod(bill.formaPagamento)
    ? Math.max(1, Math.min(31, resolveCreditCardFor(bill.cardId, state).diaVencimento))
    : Math.max(1, Math.min(31, bill.diaVencimento));
}

export function calcularFaturaSugerida(
  dataCompraIso: string,
  diaFechamento: number,
  diaVencimento?: number | null,
): YearMonth {
  const parts = parseDateParts(dataCompraIso);
  const ymCompra = parts ? { year: parts.year, month: parts.month } : currentYm();
  const day = parts?.day ?? 1;
  const fechRaw = Math.max(1, Math.min(31, Math.floor(diaFechamento)));
  const fechEfetivo = Math.min(fechRaw, daysInMonth(ymCompra));
  const ymFechamento = day >= fechEfetivo ? addMonths(ymCompra, 1) : ymCompra;
  if (diaVencimento !== undefined && diaVencimento !== null) {
    const vencRaw = Math.max(1, Math.min(31, Math.floor(diaVencimento)));
    if (fechRaw > vencRaw) return addMonths(ymFechamento, 1);
  }
  return ymFechamento;
}

export function invoiceCloseDateIso(card: CreditCard, invoiceYm: YearMonth): string {
  const closeYm = card.diaFechamento > card.diaVencimento ? addMonths(invoiceYm, -1) : invoiceYm;
  return ymAtDay(closeYm, card.diaFechamento);
}

export function invoiceDueDateIso(card: CreditCard, invoiceYm: YearMonth): string {
  return ymAtDay(invoiceYm, card.diaVencimento);
}

export function effectiveOverdueCutoffDateIso(dueIso: string): string {
  const dow = dayOfWeek(dueIso);
  if (dow === 6) return addDays(dueIso, 2); // sábado -> segunda
  if (dow === 0) return addDays(dueIso, 1); // domingo -> segunda
  return dueIso;
}

export function openInvoiceYearMonthFor(card: CreditCard, todayIsoStr: string): YearMonth {
  return calcularFaturaSugerida(todayIsoStr, card.diaFechamento, card.diaVencimento);
}

export function isBestPurchaseDay(card: CreditCard, todayIsoStr: string): boolean {
  const ym = dateToYm(todayIsoStr) ?? currentYm();
  return todayIsoStr.slice(0, 10) === ymAtDay(ym, card.diaFechamento);
}

export function nextBestPurchaseDateIso(card: CreditCard, todayIsoStr: string): string {
  const ym = dateToYm(todayIsoStr) ?? currentYm();
  const thisMonth = ymAtDay(ym, card.diaFechamento);
  return compareIsoDate(todayIsoStr, thisMonth) <= 0 ? thisMonth : ymAtDay(addMonths(ym, 1), card.diaFechamento);
}

export function defaultPaymentStatusFor(tipo: TransactionType, formaPagamento: string): PaymentStatus {
  return tipo === 'EXPENSE' && isCreditPaymentMethod(formaPagamento) ? 'PENDING' : 'PAID';
}

export function calcularPlanoParcelamento(valorTotalCents: number, totalParcelas: number): InstallmentPlan {
  const n = Math.max(1, Math.floor(totalParcelas));
  const total = Math.max(0, Math.round(valorTotalCents));
  const baseCents = Math.floor(total / n);
  const remainder = total - baseCents * n;
  const lastCents = baseCents + remainder;
  const valoresCents = Array.from({ length: n }, (_, idx) => (idx === n - 1 ? lastCents : baseCents));
  return {
    totalParcelas: n,
    baseValorCents: baseCents,
    lastValorCents: lastCents,
    hasDifferentLastInstallment: n > 1 && lastCents !== baseCents,
    valoresCents,
  };
}

export function formatarResumoParcelamento(
  valorTotalCents: number,
  totalParcelas: number,
  primeiraFatura: YearMonth,
): string {
  const plan = calcularPlanoParcelamento(valorTotalCents, totalParcelas);
  const inicio = formatMesExtenso(primeiraFatura);
  if (plan.hasDifferentLastInstallment) {
    return `${plan.totalParcelas - 1}x de ${formatBrlCents(plan.baseValorCents)} + 1x de ${formatBrlCents(plan.lastValorCents)} a partir de ${inicio}`;
  }
  return `${plan.totalParcelas}x de ${formatBrlCents(plan.baseValorCents)} a partir de ${inicio}`;
}

export function gerarParcelasCredito(params: {
  nome: string;
  valorTotalCents: number;
  categoria: string;
  dataCompraIso: string;
  formaPagamento: string;
  primeiraParcelaStatus: PaymentStatus;
  primeiraFatura: YearMonth;
  faturaDia: number;
  totalParcelas: number;
  cardId: string;
  observacao?: string;
  groupId?: string;
}): TransactionItem[] {
  const groupId = params.groupId ?? generateId('grp-');
  const nomeTrim = params.nome.trim();
  const plan = calcularPlanoParcelamento(params.valorTotalCents, params.totalParcelas);
  return plan.valoresCents.map((parcelCents, idx) => ({
    id: generateId('tx-'),
    tipo: 'EXPENSE',
    nome: `${nomeTrim} (${idx + 1}/${plan.totalParcelas})`,
    valorCents: parcelCents,
    categoria: params.categoria,
    dataIso: params.dataCompraIso,
    formaPagamento: params.formaPagamento,
    status: idx === 0 ? params.primeiraParcelaStatus : 'PENDING',
    faturaYm: formatYm(addMonths(params.primeiraFatura, idx)),
    faturaDia: params.faturaDia,
    installmentGroupId: groupId,
    cardId: params.cardId,
    observacao: (params.observacao ?? '').trim(),
    creditEntryType: 'PURCHASE',
    originInvoiceYm: '',
  }));
}

export function settledIdsByInvoicePayments(state: FinanceUiState): { txIds: Set<string>; fixedKeys: Set<string> } {
  const txIds = new Set<string>();
  const fixedKeys = new Set<string>();
  for (const p of state.creditInvoicePayments) {
    for (const id of p.settledTransactionIds) txIds.add(id);
    for (const k of p.settledFixedBillKeys) fixedKeys.add(k);
  }
  return { txIds, fixedKeys };
}

function allCreditScopesForMonth(state: FinanceUiState): string[] {
  const scopes = state.creditCards.map((c) => c.id);
  const hasUnassigned =
    state.transactions.some((tx) => tx.tipo === 'EXPENSE' && isTxCredit(tx) && isUnassignedCreditCard(tx.cardId, state)) ||
    state.fixedBills.some((b) => isCreditPaymentMethod(b.formaPagamento) && isUnassignedCreditCard(b.cardId, state));
  if (hasUnassigned) scopes.push(UNASSIGNED_CARD_FILTER_ID);
  return scopes;
}

function calculateSingleScopeInvoiceSummary(
  scopeCardId: string,
  invoiceYm: YearMonth,
  state: FinanceUiState,
  todayIsoStr: string,
  hojeYm: YearMonth,
): CreditInvoiceSummary {
  const allScopedTxs = state.transactions.filter(
    (tx) => tx.tipo === 'EXPENSE' && isTxCredit(tx) && matchesCreditCardFilter(tx.cardId, scopeCardId, state),
  );
  let startYm = invoiceYm;
  for (const tx of allScopedTxs) {
    const ym = effectiveYearMonth(tx);
    if (ymIsBefore(ym, startYm)) startYm = ym;
  }

  const cardForDates =
    scopeCardId === UNASSIGNED_CARD_FILTER_ID
      ? resolveCreditCardFor('', state)
      : state.creditCards.find((c) => c.id === scopeCardId) ?? resolveCreditCardFor(scopeCardId, state);

  const paidSet = new Set(state.paidFixedKeys);
  let carriedCredit = 0;
  let current = startYm;
  let result: CreditInvoiceSummary | null = null;
  let guard = 0;

  while (!ymIsAfter(current, invoiceYm) && guard < 240) {
    guard += 1;
    const ymStr = formatYm(current);
    const txsInYmAll = state.transactions.filter((tx) => ymEquals(effectiveYearMonth(tx), current));
    const scopedTxs = txsInYmAll.filter(
      (tx) => tx.tipo === 'EXPENSE' && isTxCredit(tx) && matchesCreditCardFilter(tx.cardId, scopeCardId, state),
    );
    const scopedFixed = activeFixedBillsOf(current, state, txsInYmAll, hojeYm).filter(
      (b) => isCreditPaymentMethod(b.formaPagamento) && matchesCreditCardFilter(b.cardId, scopeCardId, state),
    );

    let purchases = 0;
    let carryover = 0;
    let charges = 0;
    let refunds = 0;
    let advances = 0;
    let pendingPos = 0;
    let pendingNeg = 0;
    let pendingCount = 0;

    for (const tx of scopedTxs) {
      const c = Math.max(0, tx.valorCents);
      const isPending = tx.status === 'PENDING';
      switch (tx.creditEntryType) {
        case 'PURCHASE':
          purchases += c;
          if (isPending) { pendingPos += c; pendingCount += 1; }
          break;
        case 'CARRYOVER':
          carryover += c;
          if (isPending) { pendingPos += c; pendingCount += 1; }
          break;
        case 'CHARGE':
          charges += c;
          if (isPending) { pendingPos += c; pendingCount += 1; }
          break;
        case 'REFUND':
          refunds += c;
          if (isPending) { pendingNeg += c; pendingCount += 1; }
          break;
        case 'ADVANCE':
          advances += c;
          if (isPending) { pendingNeg += c; pendingCount += 1; }
          break;
      }
    }

    for (const bill of scopedFixed) {
      const c = Math.max(0, bill.valorCents);
      purchases += c;
      if (!paidSet.has(`${ymStr}|${bill.id}`)) {
        pendingPos += c;
        pendingCount += 1;
      }
    }

    const prevCredit = Math.max(0, carriedCredit);
    const rawNet = purchases + carryover + charges - refunds - advances - prevCredit;
    const totalCents = Math.max(0, rawNet);
    const excessCreditCents = rawNet < 0 ? -rawNet : 0;
    const pendingTotalCents =
      pendingCount === 0 || totalCents === 0
        ? 0
        : Math.min(totalCents, Math.max(0, pendingPos - pendingNeg - prevCredit));
    const paidTotalCents = Math.max(0, totalCents - pendingTotalCents);
    const itemCount = scopedTxs.length + scopedFixed.length;

    const closeIso = invoiceCloseDateIso(cardForDates, current);
    const dueIso = invoiceDueDateIso(cardForDates, current);
    const cutoffIso = effectiveOverdueCutoffDateIso(dueIso);

    let status: InvoiceStatus;
    if (itemCount === 0 && prevCredit === 0) status = 'EMPTY';
    else if (totalCents === 0 || pendingCount === 0) status = 'PAID';
    else if (compareIsoDate(todayIsoStr, cutoffIso) > 0) status = 'OVERDUE';
    else if (compareIsoDate(todayIsoStr, closeIso) >= 0) status = 'CLOSED';
    else status = 'OPEN';

    if (ymEquals(current, invoiceYm)) {
      result = {
        cardId: scopeCardId,
        invoiceYm: current,
        purchasesCents: purchases,
        carryoverCents: carryover,
        chargesCents: charges,
        refundsCents: refunds,
        advancesCents: advances,
        previousCreditCents: prevCredit,
        rawNetCents: rawNet,
        totalCents,
        excessCreditCents,
        pendingTotalCents,
        paidTotalCents,
        itemCount,
        pendingItemCount: pendingCount,
        status,
        closeDateIso: closeIso,
        dueDateIso: dueIso,
        effectiveOverdueDateIso: cutoffIso,
      };
    }

    carriedCredit = excessCreditCents;
    current = addMonths(current, 1);
  }

  return result ?? {
    cardId: scopeCardId,
    invoiceYm,
    purchasesCents: 0,
    carryoverCents: 0,
    chargesCents: 0,
    refundsCents: 0,
    advancesCents: 0,
    previousCreditCents: 0,
    rawNetCents: 0,
    totalCents: 0,
    excessCreditCents: 0,
    pendingTotalCents: 0,
    paidTotalCents: 0,
    itemCount: 0,
    pendingItemCount: 0,
    status: 'EMPTY',
    closeDateIso: null,
    dueDateIso: null,
    effectiveOverdueDateIso: null,
  };
}

export function calculateInvoiceSummary(
  invoiceYm: YearMonth,
  state: FinanceUiState,
  selectedCardId: string | null | undefined,
  todayIsoStr: string,
): CreditInvoiceSummary {
  const cleanSelected = (selectedCardId ?? '').trim();
  const hojeYm = dateToYm(todayIsoStr) ?? currentYm();
  if (cleanSelected) {
    return calculateSingleScopeInvoiceSummary(cleanSelected, invoiceYm, state, todayIsoStr, hojeYm);
  }

  const scopes = allCreditScopesForMonth(state);
  if (scopes.length === 0) {
    return {
      cardId: null,
      invoiceYm,
      purchasesCents: 0,
      carryoverCents: 0,
      chargesCents: 0,
      refundsCents: 0,
      advancesCents: 0,
      previousCreditCents: 0,
      rawNetCents: 0,
      totalCents: 0,
      excessCreditCents: 0,
      pendingTotalCents: 0,
      paidTotalCents: 0,
      itemCount: 0,
      pendingItemCount: 0,
      status: 'EMPTY',
      closeDateIso: null,
      dueDateIso: null,
      effectiveOverdueDateIso: null,
    };
  }

  const summaries = scopes.map((s) => calculateSingleScopeInvoiceSummary(s, invoiceYm, state, todayIsoStr, hojeYm));
  const purchases = summaries.reduce((a, s) => a + s.purchasesCents, 0);
  const carryover = summaries.reduce((a, s) => a + s.carryoverCents, 0);
  const charges = summaries.reduce((a, s) => a + s.chargesCents, 0);
  const refunds = summaries.reduce((a, s) => a + s.refundsCents, 0);
  const advances = summaries.reduce((a, s) => a + s.advancesCents, 0);
  const prevCredit = summaries.reduce((a, s) => a + s.previousCreditCents, 0);
  const total = summaries.reduce((a, s) => a + s.totalCents, 0);
  const excessCredit = summaries.reduce((a, s) => a + s.excessCreditCents, 0);
  const pendingTotal = summaries.reduce((a, s) => a + s.pendingTotalCents, 0);
  const paidTotal = summaries.reduce((a, s) => a + s.paidTotalCents, 0);
  const itemCount = summaries.reduce((a, s) => a + s.itemCount, 0);
  const pendingItemCount = summaries.reduce((a, s) => a + s.pendingItemCount, 0);
  const rawNet = purchases + carryover + charges - refunds - advances - prevCredit;

  let status: InvoiceStatus;
  if (summaries.every((s) => s.status === 'EMPTY')) status = 'EMPTY';
  else if (total === 0 || pendingItemCount === 0) status = 'PAID';
  else if (summaries.some((s) => s.status === 'OVERDUE')) status = 'OVERDUE';
  else if (summaries.some((s) => s.status === 'CLOSED')) status = 'CLOSED';
  else status = 'OPEN';

  return {
    cardId: null,
    invoiceYm,
    purchasesCents: purchases,
    carryoverCents: carryover,
    chargesCents: charges,
    refundsCents: refunds,
    advancesCents: advances,
    previousCreditCents: prevCredit,
    rawNetCents: rawNet,
    totalCents: total,
    excessCreditCents: excessCredit,
    pendingTotalCents: pendingTotal,
    paidTotalCents: paidTotal,
    itemCount,
    pendingItemCount,
    status,
    closeDateIso: null,
    dueDateIso: null,
    effectiveOverdueDateIso: null,
  };
}

export function calculateRealizedExpensesCents(
  mesAtual: YearMonth,
  state: FinanceUiState,
  txsDoMes: TransactionItem[],
  activeFixedBills: FixedBill[],
  dayRange?: [number, number],
): number {
  const ymStr = formatYm(mesAtual);
  const monthLen = daysInMonth(mesAtual);
  const { txIds: settledTxIds, fixedKeys: settledFixedKeys } = settledIdsByInvoicePayments(state);
  const paidSet = new Set(state.paidFixedKeys);
  const inRange = (day: number | null) =>
    !dayRange || (day !== null && day >= dayRange[0] && day <= dayRange[1]);

  let total = 0;

  for (const tx of txsDoMes) {
    if (tx.tipo === 'EXPENSE' && !isTxCredit(tx) && tx.status === 'PAID') {
      if (inRange(parseDateParts(tx.dataIso)?.day ?? null)) {
        total += Math.max(0, tx.valorCents);
      }
    }
  }

  for (const bill of activeFixedBills) {
    if (!isCreditPaymentMethod(bill.formaPagamento) && paidSet.has(`${ymStr}|${bill.id}`)) {
      const day = Math.max(1, Math.min(monthLen, bill.diaVencimento));
      if (inRange(day)) total += Math.max(0, bill.valorCents);
    }
  }

  for (const p of state.creditInvoicePayments) {
    const pYm = dateToYm(p.paymentDateIso);
    if (pYm && ymEquals(pYm, mesAtual) && inRange(dayOfMonth(p.paymentDateIso))) {
      total += Math.max(0, p.amountCents);
    }
  }

  // Legado sem CreditInvoicePayment
  for (const tx of txsDoMes) {
    if (
      tx.tipo === 'EXPENSE' &&
      isTxCredit(tx) &&
      tx.status === 'PAID' &&
      !settledTxIds.has(tx.id) &&
      tx.creditEntryType !== 'ADVANCE' &&
      tx.creditEntryType !== 'CARRYOVER'
    ) {
      const day = tx.faturaDia > 0
        ? Math.max(1, Math.min(monthLen, tx.faturaDia))
        : Math.max(1, Math.min(monthLen, resolveCreditCardFor(tx.cardId, state).diaVencimento));
      if (inRange(day)) total += Math.max(0, signedCategoryExpenseCents(tx));
    }
  }

  for (const bill of activeFixedBills) {
    const key = `${ymStr}|${bill.id}`;
    if (isCreditPaymentMethod(bill.formaPagamento) && paidSet.has(key) && !settledFixedKeys.has(key)) {
      const day = Math.max(1, Math.min(monthLen, effectiveFixedBillDueDay(bill, state)));
      if (inRange(day)) total += Math.max(0, bill.valorCents);
    }
  }

  return Math.max(0, total);
}

export function calculateProjectedCashExpensesCents(
  mesAtual: YearMonth,
  state: FinanceUiState,
  txsDoMes: TransactionItem[],
  activeFixedBills: FixedBill[],
  todayIsoStr: string,
  dayRange?: [number, number],
): number {
  const ymStr = formatYm(mesAtual);
  const monthLen = daysInMonth(mesAtual);
  const { txIds: settledTxIds, fixedKeys: settledFixedKeys } = settledIdsByInvoicePayments(state);
  const paidSet = new Set(state.paidFixedKeys);
  const inRange = (day: number | null) =>
    !dayRange || (day !== null && day >= dayRange[0] && day <= dayRange[1]);

  let total = 0;

  for (const bill of activeFixedBills) {
    if (!isCreditPaymentMethod(bill.formaPagamento)) {
      const day = Math.max(1, Math.min(monthLen, effectiveFixedBillDueDay(bill, state)));
      if (inRange(day)) total += Math.max(0, bill.valorCents);
    }
  }

  for (const tx of txsDoMes) {
    if (tx.tipo === 'EXPENSE' && !isTxCredit(tx)) {
      if (inRange(parseDateParts(tx.dataIso)?.day ?? null)) {
        total += Math.max(0, tx.valorCents);
      }
    }
  }

  for (const p of state.creditInvoicePayments) {
    const pYm = dateToYm(p.paymentDateIso);
    if (pYm && ymEquals(pYm, mesAtual) && inRange(dayOfMonth(p.paymentDateIso))) {
      total += Math.max(0, p.amountCents);
    }
  }

  for (const scopeId of allCreditScopesForMonth(state)) {
    const summary = calculateInvoiceSummary(mesAtual, state, scopeId, todayIsoStr);
    if (summary.pendingTotalCents > 0) {
      const cardForDates =
        scopeId === UNASSIGNED_CARD_FILTER_ID
          ? resolveCreditCardFor('', state)
          : state.creditCards.find((c) => c.id === scopeId) ?? resolveCreditCardFor(scopeId, state);
      const dueDay = Math.max(1, Math.min(monthLen, summary.dueDateIso ? dayOfMonth(summary.dueDateIso) : cardForDates.diaVencimento));
      if (inRange(dueDay)) total += summary.pendingTotalCents;
    }
  }

  // Legado sem CreditInvoicePayment
  for (const tx of txsDoMes) {
    if (
      tx.tipo === 'EXPENSE' &&
      isTxCredit(tx) &&
      tx.status === 'PAID' &&
      !settledTxIds.has(tx.id) &&
      tx.creditEntryType !== 'ADVANCE' &&
      tx.creditEntryType !== 'CARRYOVER'
    ) {
      const day = tx.faturaDia > 0
        ? Math.max(1, Math.min(monthLen, tx.faturaDia))
        : Math.max(1, Math.min(monthLen, resolveCreditCardFor(tx.cardId, state).diaVencimento));
      if (inRange(day)) total += Math.max(0, signedCategoryExpenseCents(tx));
    }
  }

  for (const bill of activeFixedBills) {
    const key = `${ymStr}|${bill.id}`;
    if (isCreditPaymentMethod(bill.formaPagamento) && paidSet.has(key) && !settledFixedKeys.has(key)) {
      const day = Math.max(1, Math.min(monthLen, effectiveFixedBillDueDay(bill, state)));
      if (inRange(day)) total += Math.max(0, bill.valorCents);
    }
  }

  return Math.max(0, total);
}

export function calculateCreditLimitSummary(
  state: FinanceUiState,
  selectedCardId: string | null | undefined,
  todayIsoStr: string,
): CreditLimitSummary | null {
  const activeCards = activeCreditCardsOf(state);
  const cleanSelected = (selectedCardId ?? '').trim();
  const scopedCards = cleanSelected
    ? cleanSelected === UNASSIGNED_CARD_FILTER_ID
      ? []
      : state.creditCards.filter((c) => c.id === cleanSelected)
    : activeCards;
  const configuredCards = scopedCards.filter((c) => c.limiteCents > 0);
  if (configuredCards.length === 0) return null;

  const hojeYm = dateToYm(todayIsoStr) ?? currentYm();
  const paidSet = new Set(state.paidFixedKeys);
  const limitCents = configuredCards.reduce((a, c) => a + Math.max(0, c.limiteCents), 0);
  let rawUsed = 0;

  for (const card of configuredCards) {
    const openYm = openInvoiceYearMonthFor(card, todayIsoStr);
    const earliestAllowedBillYm = addMonths(openYm, -12);
    const cardTxs = state.transactions.filter(
      (tx) => tx.tipo === 'EXPENSE' && isTxCredit(tx) && tx.cardId.trim() === card.id,
    );
    const cardBills = state.fixedBills.filter(
      (b) => isCreditPaymentMethod(b.formaPagamento) && b.cardId.trim() === card.id,
    );

    const txYms = cardTxs.map(effectiveYearMonth);
    const minTxYm = txYms.length ? txYms.reduce((a, b) => (compareYm(a, b) <= 0 ? a : b)) : null;
    const maxTxYm = txYms.length ? txYms.reduce((a, b) => (compareYm(a, b) >= 0 ? a : b)) : null;

    const billStarts = cardBills
      .map((b) => {
        const parsedStart = parseYm(b.inicioYm);
        const s = !parsedStart
          ? ymIsBefore(hojeYm, openYm) ? hojeYm : openYm
          : ymIsBefore(parsedStart, earliestAllowedBillYm) ? earliestAllowedBillYm : parsedStart;
        const parsedEnd = parseYm(b.fimYm);
        const e = parsedEnd && ymIsBefore(parsedEnd, openYm) ? parsedEnd : openYm;
        return !ymIsAfter(s, e) ? s : null;
      })
      .filter((v): v is YearMonth => v !== null);
    const minBillYm = billStarts.length ? billStarts.reduce((a, b) => (compareYm(a, b) <= 0 ? a : b)) : null;

    const starts = [minTxYm, minBillYm].filter((v): v is YearMonth => v !== null);
    const ends = [maxTxYm, cardBills.length ? openYm : null].filter((v): v is YearMonth => v !== null);
    if (!starts.length || !ends.length) continue;

    let ym = starts.reduce((a, b) => (compareYm(a, b) <= 0 ? a : b));
    const endYm = ends.reduce((a, b) => (compareYm(a, b) >= 0 ? a : b));
    let carriedCredit = 0;
    let cardPending = 0;
    let guard = 0;

    while (!ymIsAfter(ym, endYm) && guard < 240) {
      guard += 1;
      const ymStr = formatYm(ym);
      const txsInYm = cardTxs.filter((tx) => ymEquals(effectiveYearMonth(tx), ym));
      let pos = 0;
      let neg = 0;
      let pendingPos = 0;
      let pendingNeg = 0;
      let pendingCount = 0;

      for (const tx of txsInYm) {
        const c = Math.max(0, tx.valorCents);
        const isPending = tx.status === 'PENDING';
        if (tx.creditEntryType === 'PURCHASE' || tx.creditEntryType === 'CARRYOVER' || tx.creditEntryType === 'CHARGE') {
          pos += c;
          if (isPending) { pendingPos += c; pendingCount += 1; }
        } else {
          neg += c;
          if (isPending) { pendingNeg += c; pendingCount += 1; }
        }
      }

      if (!ymIsAfter(ym, openYm)) {
        const advIds = advancedFixedBillIdsForMonth(ym, state.transactions);
        for (const bill of cardBills) {
          if (!advIds.has(bill.id) && isFixedBillActiveInMonth(bill, ym, state.paidFixedKeys, hojeYm, true)) {
            const c = Math.max(0, bill.valorCents);
            pos += c;
            if (!paidSet.has(`${ymStr}|${bill.id}`)) {
              pendingPos += c;
              pendingCount += 1;
            }
          }
        }
      }

      const rawNet = pos - neg - carriedCredit;
      const monthTotal = Math.max(0, rawNet);
      const excess = rawNet < 0 ? -rawNet : 0;
      if (pendingCount > 0 && monthTotal > 0) {
        cardPending += Math.min(monthTotal, Math.max(0, pendingPos - pendingNeg - carriedCredit));
      }
      carriedCredit = excess;
      ym = addMonths(ym, 1);
    }

    rawUsed += cardPending - carriedCredit;
  }

  const usedLimitCents = Math.max(0, rawUsed);
  const availableLimitCents = Math.max(0, limitCents - usedLimitCents);
  const overLimitCents = Math.max(0, usedLimitCents - limitCents);
  const percentUsed = limitCents > 0 ? Math.min(999, Math.round((usedLimitCents * 100) / limitCents)) : 0;

  return {
    limitCents,
    usedLimitCents,
    availableLimitCents,
    overLimitCents,
    percentUsed,
    isExceeded: overLimitCents > 0,
    configuredCardsCount: configuredCards.length,
    totalCardsCount: scopedCards.length,
    rawUsedLimitCents: rawUsed,
    excessCreditCents: rawUsed < 0 ? -rawUsed : 0,
  };
}

const INSTALLMENT_SUFFIX_REGEX = /\s*\((\d+)\/(\d+)\)\s*$/;

export function calculateActiveInstallmentGroups(
  state: FinanceUiState,
  selectedCardId?: string | null,
): ActiveInstallmentGroup[] {
  const map = new Map<string, TransactionItem[]>();
  for (const tx of state.transactions) {
    if (
      tx.tipo === 'EXPENSE' &&
      isTxCredit(tx) &&
      tx.creditEntryType === 'PURCHASE' &&
      tx.installmentGroupId.trim() &&
      matchesCreditCardFilter(tx.cardId, selectedCardId, state)
    ) {
      const list = map.get(tx.installmentGroupId) ?? [];
      list.push(tx);
      map.set(tx.installmentGroupId, list);
    }
  }

  const groups: ActiveInstallmentGroup[] = [];
  for (const [groupId, items] of map.entries()) {
    const pending = items
      .filter((t) => t.status === 'PENDING')
      .sort((a, b) => compareYm(effectiveYearMonth(a), effectiveYearMonth(b)));
    if (pending.length === 0) continue;

    const sortedAll = [...items].sort((a, b) => compareYm(effectiveYearMonth(a), effectiveYearMonth(b)));
    const firstPending = pending[0];
    const match = INSTALLMENT_SUFFIX_REGEX.exec(firstPending.nome);
    const parsedCurrent = match ? Number(match[1]) : null;
    const parsedTotal = match ? Number(match[2]) : null;
    const totalInstallments = Math.max(parsedTotal ?? 0, sortedAll.length, 1);
    const currentInstallment = Math.max(
      1,
      Math.min(totalInstallments, parsedCurrent ?? sortedAll.findIndex((i) => i.id === firstPending.id) + 1),
    );
    const title = firstPending.nome.replace(INSTALLMENT_SUFFIX_REGEX, '').trim() || firstPending.nome;
    const cardName = isUnassignedCreditCard(firstPending.cardId, state)
      ? 'Sem cartão'
      : state.creditCards.find((c) => c.id === firstPending.cardId)?.nome ?? 'Sem cartão';
    const remainingTotalCents = pending.reduce((a, t) => a + Math.max(0, t.valorCents), 0);

    groups.push({
      groupId,
      title,
      categoria: firstPending.categoria,
      cardId: firstPending.cardId,
      cardName,
      currentInstallment,
      totalInstallments,
      remainingCount: pending.length,
      installmentAmountCents: Math.max(0, firstPending.valorCents),
      remainingTotalCents,
      lastYearMonth: effectiveYearMonth(pending[pending.length - 1]),
      pendingInstallments: pending,
    });
  }

  return groups.sort(
    (a, b) => compareYm(a.lastYearMonth, b.lastYearMonth) || a.title.toLowerCase().localeCompare(b.title.toLowerCase()),
  );
}

export function calculateCreditProjection(
  startYm: YearMonth,
  monthsCount: number,
  state: FinanceUiState,
  selectedCardId?: string | null,
  hojeYm: YearMonth = currentYm(),
): CreditProjectionMonth[] {
  const result: CreditProjectionMonth[] = [];
  for (let i = 0; i < monthsCount; i++) {
    const ym = addMonths(startYm, i);
    const txsInYm = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), ym));
    const scopedTxs = txsInYm.filter(
      (t) =>
        t.tipo === 'EXPENSE' &&
        isTxCredit(t) &&
        matchesCreditCardFilter(t.cardId, selectedCardId, state),
    );
    let installments = 0;
    let singles = 0;
    for (const tx of scopedTxs) {
      const delta = signedCreditInvoiceDeltaCents(tx);
      if (tx.installmentGroupId.trim()) installments += delta;
      else singles += delta;
    }
    const fixedBills = activeFixedBillsOf(ym, state, txsInYm, hojeYm)
      .filter((b) => isCreditPaymentMethod(b.formaPagamento) && matchesCreditCardFilter(b.cardId, selectedCardId, state))
      .reduce((a, b) => a + Math.max(0, b.valorCents), 0);
    const total = Math.max(0, installments + singles + fixedBills);
    result.push({
      ym,
      installmentsCents: Math.max(0, installments),
      singlePurchasesCents: Math.max(0, singles),
      fixedBillsCents: fixedBills,
      totalCents: total,
    });
  }
  return result;
}

export function calculateInvoiceCategoryBreakdown(
  invoiceYm: YearMonth,
  state: FinanceUiState,
  selectedCardId?: string | null,
  hojeYm: YearMonth = currentYm(),
): InvoiceCategoryBreakdownItem[] {
  const txsInYm = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), invoiceYm));
  const map = new Map<string, number>();

  for (const tx of txsInYm) {
    if (tx.tipo !== 'EXPENSE' || !isTxCredit(tx) || !matchesCreditCardFilter(tx.cardId, selectedCardId, state)) {
      continue;
    }
    const delta = signedCategoryExpenseCents(tx);
    if (delta === 0) continue;
    const cat = normalizeCategory(tx.categoria);
    map.set(cat, (map.get(cat) ?? 0) + delta);
  }
  for (const b of activeFixedBillsOf(invoiceYm, state, txsInYm, hojeYm)) {
    if (!isCreditPaymentMethod(b.formaPagamento) || !matchesCreditCardFilter(b.cardId, selectedCardId, state)) {
      continue;
    }
    const cat = normalizeCategory(b.categoria);
    map.set(cat, (map.get(cat) ?? 0) + Math.max(0, b.valorCents));
  }

  const rows = [...map.entries()]
    .map(([category, cents]) => ({ category, totalCents: Math.max(0, cents) }))
    .filter((r) => r.totalCents > 0)
    .sort((a, b) => b.totalCents - a.totalCents);
  const grandTotal = rows.reduce((a, r) => a + r.totalCents, 0);
  if (grandTotal <= 0) return [];

  return rows.map((r) => ({
    category: r.category,
    categoryKey: categoryKeyOf(r.category, false),
    totalCents: r.totalCents,
    sharePercent: Math.round((r.totalCents * 100) / grandTotal),
  }));
}

export function evaluateTargetInvoiceCycleWarning(
  card: CreditCard,
  targetYm: YearMonth,
  state: FinanceUiState,
  todayIsoStr: string,
): TargetInvoiceCycleWarning {
  const hasCard = state.creditCards.some((c) => c.id === card.id);
  const summary = calculateInvoiceSummary(
    targetYm,
    state,
    hasCard ? card.id : UNASSIGNED_CARD_FILTER_ID,
    todayIsoStr,
  );
  if (summary.status === 'PAID' && summary.itemCount > 0) return 'ALREADY_PAID';
  if (summary.status === 'OVERDUE') return 'OVERDUE';
  const closeIso = invoiceCloseDateIso(card, targetYm);
  if (compareIsoDate(todayIsoStr, closeIso) >= 0) return 'CLOSED_CURRENT';
  return 'NONE';
}

export function previewCreditPurchaseImpact(params: {
  state: FinanceUiState;
  card: CreditCard;
  purchaseDateIso: string;
  targetYm: YearMonth;
  totalPurchaseCents: number;
  installmentsCount?: number;
  draftStatus?: PaymentStatus;
  editingItem?: TransactionItem | null;
  todayIsoStr: string;
}): CreditPurchaseInvoicePreview {
  const { state, card, purchaseDateIso, targetYm, todayIsoStr } = params;
  const safeTotal = Math.max(0, params.totalPurchaseCents);
  const safeInst = Math.max(1, params.installmentsCount ?? 1);
  const draftStatus = params.draftStatus ?? 'PENDING';
  const hasCard = state.creditCards.some((c) => c.id === card.id);

  const cleanState: FinanceUiState = params.editingItem
    ? { ...state, transactions: state.transactions.filter((t) => t.id !== params.editingItem!.id) }
    : state;

  const suggestedYm = calcularFaturaSugerida(purchaseDateIso, card.diaFechamento, card.diaVencimento);
  const purchaseYm = dateToYm(purchaseDateIso) ?? currentYm();
  const isOnOrAfterClosingDay = compareIsoDate(purchaseDateIso, invoiceCloseDateIso(card, purchaseYm)) >= 0;
  const closeIso = invoiceCloseDateIso(card, targetYm);
  const dueIso = invoiceDueDateIso(card, targetYm);
  const effectiveOverdueDateIso = effectiveOverdueCutoffDateIso(dueIso);
  const cycleWarning = evaluateTargetInvoiceCycleWarning(card, targetYm, cleanState, todayIsoStr);

  const plan = calcularPlanoParcelamento(safeTotal, safeInst);
  const firstInstallmentCents = safeTotal <= 0 ? 0 : plan.valoresCents[0];
  const scopeId = hasCard ? card.id : UNASSIGNED_CARD_FILTER_ID;
  const beforeSummary = calculateInvoiceSummary(targetYm, cleanState, scopeId, todayIsoStr);
  const targetInvoiceAfterCents = Math.max(0, beforeSummary.rawNetCents + firstInstallmentCents);

  const limitBefore = hasCard ? calculateCreditLimitSummary(cleanState, card.id, todayIsoStr) : null;
  const hasLimitConfigured = Boolean(limitBefore && limitBefore.limitCents > 0);
  const limitCents = limitBefore?.limitCents ?? 0;
  const availBefore = limitBefore?.availableLimitCents ?? 0;
  const usedAfter = Math.max(0, (limitBefore?.rawUsedLimitCents ?? 0) + (draftStatus === 'PENDING' ? safeTotal : 0));
  const availAfter = hasLimitConfigured ? Math.max(0, limitCents - usedAfter) : 0;
  const overAfter = hasLimitConfigured ? Math.max(0, usedAfter - limitCents) : 0;

  return {
    cardId: hasCard ? card.id : '',
    cardName: card.nome,
    hasConfiguredCard: hasCard,
    suggestedYm,
    targetYm,
    isManuallyAdjusted: !ymEquals(targetYm, suggestedYm),
    isOnOrAfterClosingDay,
    closeDateIso: closeIso,
    dueDateIso: dueIso,
    effectiveOverdueDateIso,
    cycleWarning,
    installmentsCount: safeInst,
    totalPurchaseCents: safeTotal,
    firstInstallmentCents,
    lastInvoiceYm: addMonths(targetYm, safeInst - 1),
    targetInvoiceBeforeCents: beforeSummary.totalCents,
    targetInvoiceAfterCents,
    hasLimitConfigured,
    limitCents,
    availableLimitBeforeCents: availBefore,
    availableLimitAfterCents: availAfter,
    overLimitAfterCents: overAfter,
    exceedsLimitAfter: overAfter > 0,
  };
}

function buildIncomeCommitment(invoicesTotalCents: number, baseIncomeCents: number): CreditIncomeCommitment {
  const safeInv = Math.max(0, invoicesTotalCents);
  const safeInc = Math.max(0, baseIncomeCents);
  let level: IncomeCommitmentLevel = 'SAFE';
  if (safeInv <= 0) level = 'SAFE';
  else if (safeInc <= 0) level = 'CRITICAL';
  else if (safeInv * 100 < safeInc * 30) level = 'SAFE';
  else if (safeInv * 100 < safeInc * 50) level = 'WARNING';
  else level = 'CRITICAL';

  const percentInt = safeInv <= 0 ? 0 : safeInc <= 0 ? 100 : Math.floor((safeInv * 100) / safeInc);
  return { invoicesTotalCents: safeInv, baseIncomeCents: safeInc, percentInt, level };
}

export function simulateInstallmentPurchase(params: {
  state: FinanceUiState;
  card: CreditCard;
  totalPurchaseCents: number;
  installmentsCount: number;
  purchaseDateIso: string;
  todayIsoStr: string;
}): InstallmentSimulationResult {
  const { state, card, purchaseDateIso, todayIsoStr } = params;
  const safeTotal = Math.max(0, params.totalPurchaseCents);
  const safeInst = Math.max(1, Math.min(48, Math.floor(params.installmentsCount)));
  const hasCard = state.creditCards.some((c) => c.id === card.id);
  const scopeId = hasCard ? card.id : UNASSIGNED_CARD_FILTER_ID;
  const firstInvoiceYm = calcularFaturaSugerida(purchaseDateIso, card.diaFechamento, card.diaVencimento);
  const lastInvoiceYm = addMonths(firstInvoiceYm, safeInst - 1);
  const firstInvoiceDueDateIso = invoiceDueDateIso(card, firstInvoiceYm);
  const plan = calcularPlanoParcelamento(safeTotal, safeInst);

  const limitBefore = hasCard ? calculateCreditLimitSummary(state, card.id, todayIsoStr) : null;
  const hasLimitConfigured = Boolean(limitBefore && limitBefore.limitCents > 0);
  const limitCents = limitBefore?.limitCents ?? 0;
  const usedAfter = Math.max(0, (limitBefore?.rawUsedLimitCents ?? 0) + safeTotal);
  const availAfter = hasLimitConfigured ? Math.max(0, limitCents - usedAfter) : 0;
  const overAfter = hasLimitConfigured ? Math.max(0, usedAfter - limitCents) : 0;

  const hojeYm = dateToYm(todayIsoStr) ?? currentYm();
  const impacts: SimulatedInstallmentMonthImpact[] = plan.valoresCents.map((instCents, idx) => {
    const ym = addMonths(firstInvoiceYm, idx);
    const cardSum = calculateInvoiceSummary(ym, state, scopeId, todayIsoStr);
    const allSum = calculateInvoiceSummary(ym, state, null, todayIsoStr);
    const newCard = Math.max(0, cardSum.rawNetCents + instCents);
    const delta = Math.max(0, newCard - cardSum.totalCents);
    const newAll = allSum.totalCents + delta;
    const txsDoMes = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), ym));
    const baseIncome = baseIncomeCentsOf(state, txsDoMes, ym, hojeYm);
    return {
      invoiceYm: ym,
      installmentIndex: idx + 1,
      installmentAmountCents: instCents,
      currentCardInvoiceCents: cardSum.totalCents,
      newCardInvoiceCents: newCard,
      currentAllInvoicesCents: allSum.totalCents,
      newAllInvoicesCents: newAll,
      baseIncomeCents: baseIncome,
      commitmentBefore: buildIncomeCommitment(allSum.totalCents, baseIncome),
      commitmentAfter: buildIncomeCommitment(newAll, baseIncome),
      cycleWarning: evaluateTargetInvoiceCycleWarning(card, ym, state, todayIsoStr),
    };
  });

  const levelWeight: Record<IncomeCommitmentLevel, number> = { SAFE: 0, WARNING: 1, CRITICAL: 2 };
  const worst = impacts.length
    ? impacts.reduce((best, cur) => {
        if (levelWeight[cur.commitmentAfter.level] !== levelWeight[best.commitmentAfter.level]) {
          return levelWeight[cur.commitmentAfter.level] > levelWeight[best.commitmentAfter.level] ? cur : best;
        }
        if (cur.commitmentAfter.percentInt !== best.commitmentAfter.percentInt) {
          return cur.commitmentAfter.percentInt > best.commitmentAfter.percentInt ? cur : best;
        }
        return cur.newAllInvoicesCents > best.newAllInvoicesCents ? cur : best;
      })
    : null;

  return {
    cardId: hasCard ? card.id : '',
    cardName: card.nome,
    hasConfiguredCard: hasCard,
    totalPurchaseCents: safeTotal,
    installmentsCount: safeInst,
    baseInstallmentCents: plan.baseValorCents,
    lastInstallmentCents: plan.lastValorCents,
    hasDifferentLastInstallment: plan.hasDifferentLastInstallment,
    firstInvoiceYm,
    lastInvoiceYm,
    firstInvoiceDueDateIso,
    firstInvoiceWarning: impacts[0]?.cycleWarning ?? 'NONE',
    hasAnyClosedOrPaidInvoice: impacts.some((i) => i.cycleWarning !== 'NONE'),
    hasLimitConfigured,
    limitCents,
    usedLimitBeforeCents: limitBefore?.usedLimitCents ?? 0,
    usedLimitAfterCents: usedAfter,
    availableLimitBeforeCents: limitBefore?.availableLimitCents ?? 0,
    availableLimitAfterCents: availAfter,
    overLimitAfterCents: overAfter,
    exceedsLimitAfter: overAfter > 0,
    monthImpacts: impacts,
    worstMonthImpact: worst,
  };
}

export function describeCreditCardCycleStatus(
  card: CreditCard,
  invoiceYm: YearMonth,
  hasPendingItems: boolean,
  todayIsoStr: string,
): { label: string; isOpen: boolean; isOverdue: boolean } {
  const closeIso = invoiceCloseDateIso(card, invoiceYm);
  const dueIso = invoiceDueDateIso(card, invoiceYm);
  const cutoffIso = effectiveOverdueCutoffDateIso(dueIso);

  if (compareIsoDate(todayIsoStr, closeIso) < 0) {
    const days = daysBetween(todayIsoStr, closeIso);
    return {
      label: days > 31
        ? `Fatura futura · fecha dia ${card.diaFechamento}`
        : `Fatura aberta · fecha em ${days} ${days === 1 ? 'dia' : 'dias'}`,
      isOpen: true,
      isOverdue: false,
    };
  }
  if (compareIsoDate(todayIsoStr, cutoffIso) <= 0) {
    if (todayIsoStr.slice(0, 10) === dueIso) {
      return { label: 'Fatura fechada · vence hoje', isOpen: false, isOverdue: false };
    }
    if (compareIsoDate(todayIsoStr, dueIso) > 0) {
      return { label: 'Fatura fechada · vence no próximo dia útil', isOpen: false, isOverdue: false };
    }
    const days = daysBetween(todayIsoStr, dueIso);
    return {
      label: `Fatura fechada · vence em ${days} ${days === 1 ? 'dia' : 'dias'}`,
      isOpen: false,
      isOverdue: false,
    };
  }
  return hasPendingItems
    ? { label: `Vencida · venceu dia ${card.diaVencimento}`, isOpen: false, isOverdue: true }
    : { label: `Ciclo encerrado · venc. dia ${card.diaVencimento}`, isOpen: false, isOverdue: false };
}

export function suggestFrequentTemplates(
  transactions: TransactionItem[],
  tipo: TransactionType,
  limit = 5,
): QuickLaunchTemplate[] {
  if (limit <= 0) return [];
  const map = new Map<string, TransactionItem[]>();
  for (const tx of transactions) {
    if (
      tx.tipo === tipo &&
      tx.nome.trim() &&
      !tx.installmentGroupId.trim() &&
      !tx.id.startsWith('sal-') &&
      !tx.id.startsWith('rollover-') &&
      !tx.id.startsWith('adv-fixed-') &&
      !tx.id.startsWith('adj-bal-') &&
      (!isTxCredit(tx) || tx.creditEntryType === 'PURCHASE')
    ) {
      const key = tx.nome.trim().toLowerCase();
      const list = map.get(key) ?? [];
      list.push(tx);
      map.set(key, list);
    }
  }

  return [...map.values()]
    .map((items) => {
      const latest = items.reduce((best, cur) =>
        compareIsoDate(cur.dataIso, best.dataIso) > 0 || (cur.dataIso === best.dataIso && cur.id > best.id) ? cur : best,
      );
      const cat = tipo === 'INCOME' ? normalizeIncomeCategory(latest.categoria) : normalizeCategory(latest.categoria);
      const pay = tipo === 'INCOME' && isCreditPaymentMethod(latest.formaPagamento) ? 'Pix' : latest.formaPagamento || 'Pix';
      return {
        nome: latest.nome.trim(),
        categoria: cat,
        formaPagamento: pay,
        tipo,
        count: items.length,
        lastDateIso: latest.dataIso,
        cardId: isCreditPaymentMethod(pay) ? latest.cardId : '',
      };
    })
    .sort((a, b) => b.count - a.count || compareIsoDate(b.lastDateIso, a.lastDateIso) || a.nome.localeCompare(b.nome))
    .slice(0, limit);
}

export function calculateSimpleQuinzenaInvoiceCoverage(params: {
  invoiceYm: YearMonth;
  state: FinanceUiState;
  card: CreditCard;
  todayIsoStr: string;
}): QuinzenaInvoiceCoverage {
  const { invoiceYm, state, card, todayIsoStr } = params;
  const dueIso = invoiceDueDateIso(card, invoiceYm);
  const dueDay = dayOfMonth(dueIso);
  const txsInYm = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), invoiceYm));
  const hojeYm = dateToYm(todayIsoStr) ?? currentYm();
  const activeFixed = activeFixedBillsOf(invoiceYm, state, txsInYm, hojeYm);
  const baseIncome = baseIncomeCentsOf(state, txsInYm, invoiceYm, hojeYm);
  const allInv = calculateInvoiceSummary(invoiceYm, state, null, todayIsoStr).totalCents;

  if (state.settings.mensalUnico) {
    const otherExpenses =
      activeFixed.filter((b) => !isCreditPaymentMethod(b.formaPagamento)).reduce((a, b) => a + Math.max(0, b.valorCents), 0) +
      txsInYm.filter((t) => t.tipo === 'EXPENSE' && !isTxCredit(t)).reduce((a, t) => a + Math.max(0, t.valorCents), 0);
    const surplus = baseIncome - otherExpenses - allInv;
    return {
      dueDateIso: dueIso,
      quinzenaLabel: 'Mês inteiro',
      incomePlannedCents: baseIncome,
      otherExpensesCents: otherExpenses,
      allInvoicesInPeriodCents: allInv,
      surplusAfterAllCents: surplus,
      isCovered: surplus >= 0,
      shortfallCents: Math.max(0, -surplus),
      suggestedReserveFromPreviousCents: 0,
      previousPeriodLabel: '',
    };
  }

  const splitQ2 = Math.max(2, Math.min(daysInMonth(invoiceYm), state.settings.diaPagamentoQ2));
  const endQ1 = splitQ2 - 1;
  const inQ1 = dueDay <= endQ1;
  const salQ1 = Math.max(0, state.settings.salarioDia01Cents);
  const salQ2 = Math.max(0, state.settings.salarioDia15Cents);
  const incomeInPeriod = inQ1 ? salQ1 : salQ2;
  const incomeOther = inQ1 ? salQ2 : salQ1;

  const otherExpensesIn = (first: boolean) => {
    const fixed = activeFixed
      .filter((b) => !isCreditPaymentMethod(b.formaPagamento) && (b.diaVencimento <= endQ1) === first)
      .reduce((a, b) => a + Math.max(0, b.valorCents), 0);
    const vars = txsInYm
      .filter((t) => t.tipo === 'EXPENSE' && !isTxCredit(t) && (dayOfMonth(t.dataIso) <= endQ1) === first)
      .reduce((a, t) => a + Math.max(0, t.valorCents), 0);
    return fixed + vars;
  };

  const otherExp = otherExpensesIn(inQ1);
  const prevSurplus = Math.max(0, incomeOther - otherExpensesIn(!inQ1));
  const surplus = incomeInPeriod - otherExp - allInv;
  const shortfall = Math.max(0, -surplus);

  return {
    dueDateIso: dueIso,
    quinzenaLabel: inQ1 ? '1ª Quinzena' : '2ª Quinzena',
    incomePlannedCents: incomeInPeriod,
    otherExpensesCents: otherExp,
    allInvoicesInPeriodCents: allInv,
    surplusAfterAllCents: surplus,
    isCovered: surplus >= 0,
    shortfallCents: shortfall,
    suggestedReserveFromPreviousCents: Math.min(shortfall, prevSurplus),
    previousPeriodLabel: inQ1 ? '2ª Quinzena anterior' : '1ª Quinzena',
  };
}
