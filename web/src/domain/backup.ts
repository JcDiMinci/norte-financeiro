import {
  activeFixedBillsOf,
  activeFixedIncomesOf,
  allocationFromJsonString,
  allocationToJsonString,
} from './budget';
import {
  isBuiltInExpenseCategory,
  normalizeCategory,
  normalizeIncomeCategory,
  setCustomCategoriesSnapshot,
} from './categories';
import {
  compareIsoDate,
  currentYm,
  dayOfMonth,
  formatYm,
  sanitizeIsoDate,
  todayIso,
  ymEquals,
  type YearMonth,
} from './date';
import {
  effectiveCreditCardsOf,
  effectiveFixedBillDueDay,
  resolveCreditCardFor,
} from './creditCard';
import { formatNumericCents } from './money';
import {
  createDefaultSettings,
  effectiveYearMonth,
  isCreditPaymentMethod,
  isTxCredit,
  normalizeThemeMode,
  type CategoryKey,
  type CategoryLayer,
  type CreditCard,
  type CreditEntryType,
  type CreditInvoicePayment,
  type CreditPaymentKind,
  type CustomCategory,
  type FinanceUiState,
  type FixedBill,
  type FixedIncome,
  type GoalItem,
  type GoalLedgerItem,
  type PaymentStatus,
  type TransactionItem,
  type TransactionType,
} from './models';

export const CURRENT_BACKUP_VERSION = 8;
export const MAX_BACKUP_JSON_CHARS = 10_000_000;

export function exportBackupJson(state: FinanceUiState, overrideLastBackupIso?: string): string {
  const s = overrideLastBackupIso
    ? {
        ...state.settings,
        lastBackupIso: sanitizeIsoDate(overrideLastBackupIso),
        backupReminderSnoozedUntilIso: '',
      }
    : state.settings;

  setCustomCategoriesSnapshot(state.customCategories);

  const payload = {
    version: CURRENT_BACKUP_VERSION,
    exportedAt: todayIso(),
    fixedBills: state.fixedBills.map((b) => ({
      id: b.id,
      nome: b.nome,
      categoria: b.categoria,
      valorCents: Math.round(b.valorCents),
      diaVencimento: b.diaVencimento,
      formaPagamento: b.formaPagamento,
      inicioYm: b.inicioYm,
      fimYm: b.fimYm,
      cardId: b.cardId,
    })),
    paidFixedKeys: state.paidFixedKeys,
    fixedIncomes: state.fixedIncomes.map((inc) => ({
      id: inc.id,
      nome: inc.nome,
      categoria: inc.categoria,
      valorCents: Math.round(inc.valorCents),
      diaRecebimento: inc.diaRecebimento,
      formaRecebimento: inc.formaRecebimento,
      inicioYm: inc.inicioYm,
      fimYm: inc.fimYm,
    })),
    receivedFixedIncomeKeys: state.receivedFixedIncomeKeys,
    transactions: state.transactions.map((t) => ({
      id: t.id,
      tipo: t.tipo,
      nome: t.nome,
      valorCents: Math.round(t.valorCents),
      categoria: t.categoria,
      dataIso: t.dataIso,
      formaPagamento: t.formaPagamento,
      status: t.status,
      faturaYm: t.faturaYm,
      faturaDia: t.faturaDia,
      installmentGroupId: t.installmentGroupId,
      cardId: t.cardId,
      observacao: t.observacao,
      creditEntryType: t.creditEntryType,
      originInvoiceYm: t.originInvoiceYm,
    })),
    creditCards: effectiveCreditCardsOf(state).map((c) => ({
      id: c.id,
      nome: c.nome,
      diaFechamento: c.diaFechamento,
      diaVencimento: c.diaVencimento,
      isDefault: c.isDefault,
      limiteCents: Math.max(0, Math.round(c.limiteCents)),
      bankPresetId: c.bankPresetId,
      colorHex: c.colorHex,
      cardBrand: c.cardBrand,
      isArchived: c.isArchived,
      customInitials: c.customInitials,
      lastDigits: c.lastDigits,
    })),
    creditInvoicePayments: state.creditInvoicePayments.map((p) => ({
      id: p.id,
      cardId: p.cardId,
      invoiceYm: p.invoiceYm,
      paymentDateIso: p.paymentDateIso,
      amountCents: Math.max(0, Math.round(p.amountCents)),
      kind: p.kind,
      paymentMethod: p.paymentMethod,
      settledTransactionIds: p.settledTransactionIds,
      settledFixedBillKeys: p.settledFixedBillKeys,
      generatedTransactionIds: p.generatedTransactionIds,
      observacao: p.observacao,
    })),
    customCategories: state.customCategories.map((cat) => ({
      id: cat.id,
      nome: cat.nome,
      layer: cat.layer,
      iconKey: cat.iconKey,
    })),
    goals: state.goals.map((g) => ({
      id: g.id,
      nome: g.nome,
      metaCents: Math.round(g.metaCents),
      isDivida: g.isDivida,
    })),
    goalLedger: state.goalLedger.map((m) => ({
      id: m.id,
      goalId: m.goalId,
      valorCents: Math.round(m.valorCents),
      dataIso: m.dataIso,
      observacao: m.observacao,
    })),
    settings: {
      salarioDia01Cents: Math.round(s.salarioDia01Cents),
      salarioDia15Cents: Math.round(s.salarioDia15Cents),
      tetoVariavelCents: Math.round(s.tetoVariavelCents),
      colchaoValorCents: Math.round(s.colchaoValorCents),
      colchaoMeses: s.colchaoMeses,
      ocultarSaldos: s.ocultarSaldos,
      diaFechamentoCartao: s.diaFechamentoCartao,
      diaVencimentoCartao: s.diaVencimentoCartao,
      lembretesAtivos: s.lembretesAtivos,
      lembreteHora: s.lembreteHora,
      lembreteMinuto: s.lembreteMinuto,
      lembreteDiasAntecedencia: s.lembreteDiasAntecedencia,
      budgetAllocationJson: allocationToJsonString(s.budgetAllocation),
      biometricLockEnabled: s.biometricLockEnabled,
      themeMode: s.themeMode,
      onboardingCompleted: s.onboardingCompleted,
      mensalUnico: s.mensalUnico,
      diaPagamentoUnico: s.diaPagamentoUnico,
      diaPagamentoQ1: s.diaPagamentoQ1,
      diaPagamentoQ2: s.diaPagamentoQ2,
      handledRolloverMonths: s.handledRolloverMonths,
      lastBackupIso: s.lastBackupIso,
      backupReminderSnoozedUntilIso: s.backupReminderSnoozedUntilIso,
    },
  };

  return JSON.stringify(payload, null, 2);
}

function asStr(v: unknown, fallback = ''): string {
  return typeof v === 'string' ? v.trim() : fallback;
}

function asInt(v: unknown, fallback = 0): number {
  const n = Number(v);
  return Number.isFinite(n) ? Math.round(n) : fallback;
}

function asBool(v: unknown, fallback = false): boolean {
  return typeof v === 'boolean' ? v : fallback;
}

function asStrArray(v: unknown): string[] {
  return Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string' && x.trim().length > 0) : [];
}

function clampDay(d: number, fallback = 1): number {
  if (!Number.isFinite(d) || d < 1 || d > 31) return fallback;
  return Math.round(d);
}

export function parseAndValidateBackupJson(rawJson: string): { state: FinanceUiState | null; error: string | null } {
  if (!rawJson || !rawJson.trim()) {
    return { state: null, error: 'O arquivo de backup está vazio.' };
  }
  if (rawJson.length > MAX_BACKUP_JSON_CHARS) {
    return { state: null, error: 'O arquivo de backup excede o tamanho máximo suportado.' };
  }

  let root: Record<string, unknown>;
  try {
    const parsed = JSON.parse(rawJson);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      return { state: null, error: 'Formato JSON inválido.' };
    }
    root = parsed as Record<string, unknown>;
  } catch {
    return { state: null, error: 'Não foi possível ler o JSON. Verifique se o arquivo não está corrompido.' };
  }

  if ('version' in root) {
    const v = asInt(root.version, -1);
    if (v < 1 || v > CURRENT_BACKUP_VERSION) {
      return { state: null, error: `Versão de backup não suportada (${v}).` };
    }
  }

  if (!Array.isArray(root.fixedBills) || !Array.isArray(root.transactions) || !Array.isArray(root.goals)) {
    return { state: null, error: 'Campos obrigatórios (fixedBills, transactions, goals) ausentes.' };
  }
  if (!root.settings || typeof root.settings !== 'object' || Array.isArray(root.settings)) {
    return { state: null, error: 'Campo obrigatório "settings" ausente ou inválido.' };
  }

  try {
    const seenCatIds = new Set<string>();
    const seenCatNames = new Set<string>();
    const customCategories: CustomCategory[] = [];
    if (Array.isArray(root.customCategories)) {
      for (const item of root.customCategories) {
        if (!item || typeof item !== 'object') continue;
        const o = item as Record<string, unknown>;
        const id = asStr(o.id);
        const nome = asStr(o.nome).slice(0, 32);
        if (!id || id.includes('|') || seenCatIds.has(id) || !nome || isBuiltInExpenseCategory(nome)) continue;
        const key = nome.toLowerCase();
        if (seenCatNames.has(key)) continue;
        seenCatIds.add(id);
        seenCatNames.add(key);
        const layer: CategoryLayer = asStr(o.layer).toLowerCase() === 'essential' ? 'essential' : 'flexible';
        const iconKey = (asStr(o.iconKey, 'outros').toLowerCase() || 'outros') as CategoryKey;
        customCategories.push({ id, nome, layer, iconKey });
      }
    }

    setCustomCategoriesSnapshot(customCategories);

    const seenBillIds = new Set<string>();
    const fixedBills: FixedBill[] = [];
    for (const item of root.fixedBills) {
      if (!item || typeof item !== 'object') throw new Error('Conta fixa inválida.');
      const o = item as Record<string, unknown>;
      const id = asStr(o.id);
      const nome = asStr(o.nome);
      const categoriaRaw = asStr(o.categoria);
      const valorCents = asInt(o.valorCents, -1);
      const diaVenc = asInt(o.diaVencimento, 0);
      if (!id || id.includes('|') || seenBillIds.has(id) || !nome || !categoriaRaw || valorCents < 0 || diaVenc < 1 || diaVenc > 31) {
        throw new Error('Dados inválidos em conta fixa.');
      }
      seenBillIds.add(id);
      fixedBills.push({
        id,
        nome,
        categoria: normalizeCategory(categoriaRaw, customCategories),
        valorCents,
        diaVencimento: diaVenc,
        formaPagamento: asStr(o.formaPagamento, 'Pix') || 'Pix',
        inicioYm: asStr(o.inicioYm),
        fimYm: asStr(o.fimYm),
        cardId: asStr(o.cardId),
      });
    }

    const fixedIncomes: FixedIncome[] = [];
    const seenIncIds = new Set<string>();
    if (Array.isArray(root.fixedIncomes)) {
      for (const item of root.fixedIncomes) {
        if (!item || typeof item !== 'object') continue;
        const o = item as Record<string, unknown>;
        const id = asStr(o.id);
        const nome = asStr(o.nome);
        const valorCents = asInt(o.valorCents, -1);
        if (!id || id.includes('|') || seenIncIds.has(id) || !nome || valorCents < 0) continue;
        seenIncIds.add(id);
        fixedIncomes.push({
          id,
          nome,
          categoria: normalizeIncomeCategory(asStr(o.categoria, 'Salário')),
          valorCents,
          diaRecebimento: clampDay(asInt(o.diaRecebimento, 1), 1),
          formaRecebimento: asStr(o.formaRecebimento, 'Pix') || 'Pix',
          inicioYm: asStr(o.inicioYm),
          fimYm: asStr(o.fimYm),
        });
      }
    }

    const seenTxIds = new Set<string>();
    const transactions: TransactionItem[] = [];
    const validEntryTypes = new Set<CreditEntryType>(['PURCHASE', 'REFUND', 'ADVANCE', 'CARRYOVER', 'CHARGE']);
    for (const item of root.transactions) {
      if (!item || typeof item !== 'object') throw new Error('Lançamento inválido.');
      const o = item as Record<string, unknown>;
      const id = asStr(o.id);
      const nome = asStr(o.nome);
      const valorCents = asInt(o.valorCents, -1);
      if (!id || seenTxIds.has(id) || !nome || valorCents < 0) {
        throw new Error('Dados inválidos em lançamento.');
      }
      seenTxIds.add(id);
      const tipo: TransactionType = asStr(o.tipo).toUpperCase() === 'INCOME' ? 'INCOME' : 'EXPENSE';
      const status: PaymentStatus = asStr(o.status).toUpperCase() === 'PENDING' ? 'PENDING' : 'PAID';
      const rawEntry = asStr(o.creditEntryType, 'PURCHASE').toUpperCase() as CreditEntryType;
      const creditEntryType: CreditEntryType = validEntryTypes.has(rawEntry) ? rawEntry : 'PURCHASE';
      const catRaw = asStr(o.categoria, tipo === 'INCOME' ? 'Salário' : 'Outros');
      transactions.push({
        id,
        tipo,
        nome,
        valorCents,
        categoria: tipo === 'INCOME' ? normalizeIncomeCategory(catRaw) : normalizeCategory(catRaw, customCategories),
        dataIso: sanitizeIsoDate(asStr(o.dataIso)),
        formaPagamento: asStr(o.formaPagamento, 'Pix') || 'Pix',
        status,
        faturaYm: asStr(o.faturaYm),
        faturaDia: asInt(o.faturaDia, 0),
        installmentGroupId: asStr(o.installmentGroupId),
        cardId: asStr(o.cardId),
        observacao: asStr(o.observacao),
        creditEntryType,
        originInvoiceYm: asStr(o.originInvoiceYm),
      });
    }

    const creditCards: CreditCard[] = [];
    const seenCardIds = new Set<string>();
    if (Array.isArray(root.creditCards)) {
      for (const item of root.creditCards) {
        if (!item || typeof item !== 'object') continue;
        const o = item as Record<string, unknown>;
        const id = asStr(o.id);
        const nome = asStr(o.nome);
        if (!id || seenCardIds.has(id) || !nome) continue;
        seenCardIds.add(id);
        creditCards.push({
          id,
          nome,
          diaFechamento: clampDay(asInt(o.diaFechamento, 8), 8),
          diaVencimento: clampDay(asInt(o.diaVencimento, 15), 15),
          isDefault: asBool(o.isDefault, false),
          limiteCents: Math.max(0, asInt(o.limiteCents, 0)),
          bankPresetId: asStr(o.bankPresetId, 'CUSTOM') || 'CUSTOM',
          colorHex: asStr(o.colorHex),
          cardBrand: asStr(o.cardBrand),
          isArchived: asBool(o.isArchived, false),
          customInitials: asStr(o.customInitials).slice(0, 2),
          lastDigits: asStr(o.lastDigits).replace(/\D/g, '').slice(0, 4),
        });
      }
    }

    const creditInvoicePayments: CreditInvoicePayment[] = [];
    const validKinds = new Set<CreditPaymentKind>(['FULL', 'PARTIAL', 'ADVANCE']);
    if (Array.isArray(root.creditInvoicePayments)) {
      for (const item of root.creditInvoicePayments) {
        if (!item || typeof item !== 'object') continue;
        const o = item as Record<string, unknown>;
        const id = asStr(o.id);
        const cardId = asStr(o.cardId);
        const invoiceYm = asStr(o.invoiceYm);
        if (!id || !cardId || !invoiceYm) continue;
        const rawKind = asStr(o.kind, 'FULL').toUpperCase() as CreditPaymentKind;
        creditInvoicePayments.push({
          id,
          cardId,
          invoiceYm,
          paymentDateIso: sanitizeIsoDate(asStr(o.paymentDateIso)),
          amountCents: Math.max(0, asInt(o.amountCents, 0)),
          kind: validKinds.has(rawKind) ? rawKind : 'FULL',
          paymentMethod: asStr(o.paymentMethod, 'Pix') || 'Pix',
          settledTransactionIds: asStrArray(o.settledTransactionIds),
          settledFixedBillKeys: asStrArray(o.settledFixedBillKeys),
          generatedTransactionIds: asStrArray(o.generatedTransactionIds),
          observacao: asStr(o.observacao),
        });
      }
    }

    const goals: GoalItem[] = [];
    const seenGoalIds = new Set<string>();
    for (const item of root.goals) {
      if (!item || typeof item !== 'object') throw new Error('Meta inválida.');
      const o = item as Record<string, unknown>;
      const id = asStr(o.id);
      const nome = asStr(o.nome);
      if (!id || seenGoalIds.has(id) || !nome) throw new Error('Dados inválidos em meta.');
      seenGoalIds.add(id);
      goals.push({
        id,
        nome,
        metaCents: Math.max(0, asInt(o.metaCents, 0)),
        isDivida: asBool(o.isDivida, false),
      });
    }

    const goalLedger: GoalLedgerItem[] = [];
    const seenLedgerIds = new Set<string>();
    if (Array.isArray(root.goalLedger)) {
      for (const item of root.goalLedger) {
        if (!item || typeof item !== 'object') continue;
        const o = item as Record<string, unknown>;
        const id = asStr(o.id);
        const goalId = asStr(o.goalId);
        if (!id || seenLedgerIds.has(id) || !goalId || !seenGoalIds.has(goalId)) continue;
        seenLedgerIds.add(id);
        goalLedger.push({
          id,
          goalId,
          valorCents: asInt(o.valorCents, 0),
          dataIso: sanitizeIsoDate(asStr(o.dataIso)),
          observacao: asStr(o.observacao),
        });
      }
    }

    const sObj = root.settings as Record<string, unknown>;
    const defaults = createDefaultSettings();
    const budgetRaw = typeof sObj.budgetAllocationJson === 'string' ? sObj.budgetAllocationJson : '';

    const settings = {
      ...defaults,
      salarioDia01Cents: Math.max(0, asInt(sObj.salarioDia01Cents, 0)),
      salarioDia15Cents: Math.max(0, asInt(sObj.salarioDia15Cents, 0)),
      tetoVariavelCents: Math.max(0, asInt(sObj.tetoVariavelCents, 0)),
      colchaoValorCents: Math.max(0, asInt(sObj.colchaoValorCents, 0)),
      colchaoMeses: asStr(sObj.colchaoMeses),
      ocultarSaldos: asBool(sObj.ocultarSaldos, false),
      diaFechamentoCartao: clampDay(asInt(sObj.diaFechamentoCartao, 8), 8),
      diaVencimentoCartao: clampDay(asInt(sObj.diaVencimentoCartao, 15), 15),
      lembretesAtivos: asBool(sObj.lembretesAtivos, false),
      lembreteHora: Math.max(0, Math.min(23, asInt(sObj.lembreteHora, 9))),
      lembreteMinuto: Math.max(0, Math.min(59, asInt(sObj.lembreteMinuto, 0))),
      lembreteDiasAntecedencia: Math.max(0, Math.min(7, asInt(sObj.lembreteDiasAntecedencia, 1))),
      budgetAllocation: allocationFromJsonString(budgetRaw),
      biometricLockEnabled: asBool(sObj.biometricLockEnabled, false),
      themeMode: normalizeThemeMode(asStr(sObj.themeMode, 'SISTEMA')),
      onboardingCompleted: asBool(sObj.onboardingCompleted, true),
      mensalUnico: asBool(sObj.mensalUnico, false),
      diaPagamentoUnico: clampDay(asInt(sObj.diaPagamentoUnico, 1), 1),
      diaPagamentoQ1: clampDay(asInt(sObj.diaPagamentoQ1, 1), 1),
      diaPagamentoQ2: clampDay(asInt(sObj.diaPagamentoQ2, 15), 15),
      handledRolloverMonths: asStr(sObj.handledRolloverMonths),
      lastBackupIso: asStr(sObj.lastBackupIso),
      backupReminderSnoozedUntilIso: asStr(sObj.backupReminderSnoozedUntilIso),
    };

    const paidFixedKeys = [...new Set(asStrArray(root.paidFixedKeys))];
    const receivedFixedIncomeKeys = [...new Set(asStrArray(root.receivedFixedIncomeKeys))];

    return {
      state: {
        fixedBills,
        paidFixedKeys,
        transactions,
        goals,
        goalLedger,
        settings,
        isLoading: false,
        fixedIncomes,
        receivedFixedIncomeKeys,
        creditCards,
        customCategories,
        creditInvoicePayments,
      },
      error: null,
    };
  } catch (err) {
    return {
      state: null,
      error: err instanceof Error ? err.message : 'Erro ao validar o conteúdo do backup.',
    };
  }
}

// ============================================================================
// EXPORTADOR CSV (compatível com Excel pt-BR e seguro contra formula injection)
// ============================================================================

const PURE_NEGATIVE_NUMBER_REGEX = /^-\d+(?:\.\d{3})*(?:,\d+)?$/;
const FORMULA_TRIGGER_CHARS = new Set(['=', '+', '-', '@', '|', '\t', '\r']);
const CRLF = '\r\n';

function sanitizeSingleLineFormula(line: string): string {
  if (!line) return line;
  if (PURE_NEGATIVE_NUMBER_REGEX.test(line)) return line;
  const trimmed = line.replace(/^[\s\uFEFF\u200B\u200C\u200D\u2060]+/, '');
  const first = line[0];
  const firstMeaningful = trimmed[0];
  const dangerous =
    FORMULA_TRIGGER_CHARS.has(first) ||
    (firstMeaningful !== undefined &&
      FORMULA_TRIGGER_CHARS.has(firstMeaningful) &&
      !PURE_NEGATIVE_NUMBER_REGEX.test(trimmed));
  return dangerous ? `'${line}` : line;
}

export function escapeCsvField(value: string): string {
  const safe = value
    .split(/\r\n|\r|\n/)
    .map(sanitizeSingleLineFormula)
    .join('\r\n');
  if (safe.includes(';') || safe.includes('"') || safe.includes('\n') || safe.includes('\r')) {
    return `"${safe.replace(/"/g, '""')}"`;
  }
  return safe;
}

export function buildMonthCsv(
  anoMes: YearMonth,
  state: FinanceUiState,
  hojeYm: YearMonth = currentYm(),
): string {
  const ym = formatYm(anoMes);
  const txsDoMes = state.transactions
    .filter((t) => ymEquals(effectiveYearMonth(t), anoMes))
    .sort((a, b) => compareIsoDate(a.dataIso, b.dataIso) || a.nome.localeCompare(b.nome) || a.id.localeCompare(b.id));

  const hasMultipleCards = effectiveCreditCardsOf(state).length > 1;
  const hasAnyObs = txsDoMes.some((t) => t.observacao.trim().length > 0);
  const activeBills = activeFixedBillsOf(anoMes, state, txsDoMes, hojeYm).sort(
    (a, b) => effectiveFixedBillDueDay(a, state) - effectiveFixedBillDueDay(b, state) || a.nome.localeCompare(b.nome),
  );
  const activeIncomes = activeFixedIncomesOf(anoMes, state, txsDoMes, hojeYm).sort(
    (a, b) => a.diaRecebimento - b.diaRecebimento || a.nome.localeCompare(b.nome),
  );

  const lines: string[] = [];
  lines.push(
    hasAnyObs
      ? 'Tipo;Nome;Categoria;Data/Dia;FormaPagamento;Status;ValorLiquido;Valor;Observacao'
      : 'Tipo;Nome;Categoria;Data/Dia;FormaPagamento;Status;ValorLiquido;Valor',
  );

  for (const inc of activeIncomes) {
    const status = state.receivedFixedIncomeKeys.includes(`${ym}|${inc.id}`) ? 'Recebida' : 'A receber';
    const valFmt = formatNumericCents(inc.valorCents);
    const cols = [
      'Receita Fixa',
      inc.nome,
      normalizeIncomeCategory(inc.categoria),
      `Dia ${inc.diaRecebimento}`,
      inc.formaRecebimento,
      status,
      valFmt,
      valFmt,
    ];
    if (hasAnyObs) cols.push('');
    lines.push(cols.map(escapeCsvField).join(';'));
  }

  for (const b of activeBills) {
    const isCredit = isCreditPaymentMethod(b.formaPagamento);
    const isPaid = state.paidFixedKeys.includes(`${ym}|${b.id}`);
    const status = isCredit ? (isPaid ? 'Fatura paga' : 'Na fatura') : isPaid ? 'Paga' : 'Pendente';
    const dayLabel = isCredit ? `Fatura (dia ${effectiveFixedBillDueDay(b, state)})` : `Dia ${b.diaVencimento}`;
    const formaLabel = hasMultipleCards && isCredit ? `Crédito (${resolveCreditCardFor(b.cardId, state).nome})` : b.formaPagamento;
    const cols = [
      'Conta Fixa',
      b.nome,
      normalizeCategory(b.categoria, state.customCategories),
      dayLabel,
      formaLabel,
      status,
      formatNumericCents(-b.valorCents),
      formatNumericCents(b.valorCents),
    ];
    if (hasAnyObs) cols.push('');
    lines.push(cols.map(escapeCsvField).join(';'));
  }

  for (const t of txsDoMes) {
    const isCred = isTxCredit(t);
    const refLabel =
      isCred && t.faturaYm
        ? `${t.dataIso} [Fatura ${t.faturaYm} (venc. dia ${t.status === 'PENDING' ? resolveCreditCardFor(t.cardId, state).diaVencimento : t.faturaDia > 0 ? t.faturaDia : dayOfMonth(t.dataIso)})]`
        : t.dataIso;
    const catNorm = t.tipo === 'EXPENSE' ? normalizeCategory(t.categoria, state.customCategories) : t.categoria;
    let tipoLabel = t.tipo === 'INCOME' ? 'Receita' : 'Despesa';
    if (isCred && t.tipo === 'EXPENSE') {
      if (t.creditEntryType === 'REFUND') tipoLabel = 'Estorno Crédito';
      else if (t.creditEntryType === 'ADVANCE') tipoLabel = 'Adiantamento Fatura';
      else if (t.creditEntryType === 'CARRYOVER') tipoLabel = 'Saldo Restante Fatura';
      else if (t.creditEntryType === 'CHARGE') tipoLabel = 'Encargos Fatura';
    }
    const signedCents =
      t.tipo === 'INCOME' || (isCred && (t.creditEntryType === 'REFUND' || t.creditEntryType === 'ADVANCE'))
        ? t.valorCents
        : -t.valorCents;
    const formaLabel = hasMultipleCards && isCred ? `Crédito (${resolveCreditCardFor(t.cardId, state).nome})` : t.formaPagamento;
    const statusLabel = t.status === 'PAID' ? (t.tipo === 'INCOME' ? 'Recebido' : 'Paga') : 'Pendente';
    const cols = [
      tipoLabel,
      t.nome,
      catNorm,
      refLabel,
      formaLabel,
      statusLabel,
      formatNumericCents(signedCents),
      formatNumericCents(t.valorCents),
    ];
    if (hasAnyObs) cols.push(t.observacao.trim());
    lines.push(cols.map(escapeCsvField).join(';'));
  }

  return '\uFEFF' + lines.join(CRLF) + CRLF;
}
