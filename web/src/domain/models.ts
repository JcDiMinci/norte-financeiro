import { currentYm, dateToYm, parseYm, type YearMonth } from './date';

export const DEFAULT_CREDIT_CARD_ID = 'default-card';
export const UNASSIGNED_CARD_FILTER_ID = '__UNASSIGNED__';

export type TransactionType = 'EXPENSE' | 'INCOME';
export type PaymentStatus = 'PAID' | 'PENDING';
export type CreditEntryType = 'PURCHASE' | 'REFUND' | 'ADVANCE' | 'CARRYOVER' | 'CHARGE';
export type CreditPaymentKind = 'FULL' | 'PARTIAL' | 'ADVANCE';

export type CategoryLayer = 'fixed' | 'essential' | 'flexible';

export type CategoryKey =
  | 'moradia'
  | 'educacao'
  | 'assinaturas_fixas'
  | 'alimentacao'
  | 'transporte'
  | 'saude'
  | 'academia'
  | 'trabalho'
  | 'lazer'
  | 'cafe'
  | 'jogos'
  | 'compras'
  | 'pet'
  | 'veiculo'
  | 'combustivel'
  | 'familia'
  | 'viagem'
  | 'beleza'
  | 'presentes'
  | 'roupas'
  | 'tecnologia'
  | 'impostos'
  | 'manutencao'
  | 'outros'
  | 'meta'
  | 'receita';

export type BudgetStatus = 'ok' | 'near_limit' | 'over';

export type AppThemeMode =
  | 'SISTEMA'
  | 'CLARO'
  | 'ESCURO'
  | 'FISHMANS'
  | 'LARKS_TONGUES'
  | 'BEATRICE';

export interface FixedBill {
  id: string;
  nome: string;
  categoria: string;
  valorCents: number;
  diaVencimento: number;
  formaPagamento: string;
  inicioYm: string;
  fimYm: string;
  cardId: string;
}

export interface FixedIncome {
  id: string;
  nome: string;
  categoria: string;
  valorCents: number;
  diaRecebimento: number;
  formaRecebimento: string;
  inicioYm: string;
  fimYm: string;
}

export interface TransactionItem {
  id: string;
  tipo: TransactionType;
  nome: string;
  valorCents: number;
  categoria: string;
  dataIso: string;
  formaPagamento: string;
  status: PaymentStatus;
  faturaYm: string;
  faturaDia: number;
  installmentGroupId: string;
  cardId: string;
  observacao: string;
  creditEntryType: CreditEntryType;
  originInvoiceYm: string;
}

export interface CreditCard {
  id: string;
  nome: string;
  diaFechamento: number;
  diaVencimento: number;
  isDefault: boolean;
  limiteCents: number;
  bankPresetId: string;
  colorHex: string;
  cardBrand: string;
  isArchived: boolean;
  customInitials: string;
  lastDigits: string;
}

export interface CreditInvoicePayment {
  id: string;
  cardId: string;
  invoiceYm: string;
  paymentDateIso: string;
  amountCents: number;
  kind: CreditPaymentKind;
  paymentMethod: string;
  settledTransactionIds: string[];
  settledFixedBillKeys: string[];
  generatedTransactionIds: string[];
  observacao: string;
}

export interface CustomCategory {
  id: string;
  nome: string;
  layer: CategoryLayer;
  iconKey: CategoryKey;
}

export interface GoalItem {
  id: string;
  nome: string;
  metaCents: number;
  isDivida: boolean;
}

export interface GoalLedgerItem {
  id: string;
  goalId: string;
  valorCents: number; // positivo = aporte, negativo = resgate
  dataIso: string;
  observacao: string;
}

export interface BudgetItemPlan {
  plannedCents: number;
  floorCents: number | null;
}

export interface BudgetNotice {
  kindCode: string;
  previousCents: number;
  newCents: number;
  deltaCents: number;
  reasonCode: string;
  acknowledged: boolean;
}

export interface CategoryBudgetAllocation {
  goalCents: number;
  items: Record<string, BudgetItemPlan>;
  notice: BudgetNotice | null;
  legacyPercentages: Record<string, number> | null;
  legacyGoalsPercentage: number;
}

export interface AppSettings {
  salarioDia01Cents: number;
  salarioDia15Cents: number;
  tetoVariavelCents: number;
  colchaoValorCents: number;
  colchaoMeses: string;
  ocultarSaldos: boolean;
  diaFechamentoCartao: number;
  diaVencimentoCartao: number;
  lembretesAtivos: boolean;
  lembreteHora: number;
  lembreteMinuto: number;
  lembreteDiasAntecedencia: number;
  budgetAllocation: CategoryBudgetAllocation;
  biometricLockEnabled: boolean;
  themeMode: AppThemeMode;
  onboardingCompleted: boolean;
  mensalUnico: boolean;
  diaPagamentoUnico: number;
  diaPagamentoQ1: number;
  diaPagamentoQ2: number;
  handledRolloverMonths: string;
  lastBackupIso: string;
  backupReminderSnoozedUntilIso: string;
}

export interface FinanceUiState {
  fixedBills: FixedBill[];
  paidFixedKeys: string[];
  transactions: TransactionItem[];
  goals: GoalItem[];
  goalLedger: GoalLedgerItem[];
  settings: AppSettings;
  isLoading: boolean;
  fixedIncomes: FixedIncome[];
  receivedFixedIncomeKeys: string[];
  creditCards: CreditCard[];
  customCategories: CustomCategory[];
  creditInvoicePayments: CreditInvoicePayment[];
}

export const ALL_THEME_MODES: Array<{ code: AppThemeMode; label: string; subtitle: string; swatch: string }> = [
  { code: 'SISTEMA', label: 'Sistema (Automático)', subtitle: 'Segue o modo Claro ou Escuro do aparelho', swatch: 'linear-gradient(135deg, #0A5C36 50%, #7BC4F8 50%)' },
  { code: 'CLARO', label: 'Claro', subtitle: 'Superfícies claras e leitura diurna limpa', swatch: '#0A5C36' },
  { code: 'ESCURO', label: 'Escuro', subtitle: 'Céu de entardecer em azul-marinho profundo', swatch: '#122740' },
  { code: 'FISHMANS', label: 'Fishmans', subtitle: 'Céu de tarde azul-celeste e branco arejado', swatch: '#8CC4EE' },
  { code: 'LARKS_TONGUES', label: "Lark's Tongues in Aspic", subtitle: 'Marfim quente, moldura carmesim e sol dourado', swatch: '#9E1F33' },
  { code: 'BEATRICE', label: 'Beatrice', subtitle: 'Ouro luminoso com borboletas douradas', swatch: '#E2B443' },
];

export function normalizeThemeMode(raw: string | null | undefined): AppThemeMode {
  const clean = (raw ?? '').trim().toUpperCase();
  const valid: AppThemeMode[] = ['SISTEMA', 'CLARO', 'ESCURO', 'FISHMANS', 'LARKS_TONGUES', 'BEATRICE'];
  return valid.find((v) => v === clean) ?? 'SISTEMA';
}

export function isCreditPaymentMethod(formaPagamento: string): boolean {
  const clean = formaPagamento.trim().toLowerCase();
  return clean === 'crédito' || clean === 'credito';
}

export function isTxCredit(tx: TransactionItem): boolean {
  return isCreditPaymentMethod(tx.formaPagamento);
}

export function effectiveYearMonthOrNull(tx: TransactionItem): YearMonth | null {
  if (isTxCredit(tx) && tx.faturaYm.trim()) {
    const parsed = parseYm(tx.faturaYm);
    if (parsed) return parsed;
  }
  return dateToYm(tx.dataIso);
}

export function effectiveYearMonth(tx: TransactionItem): YearMonth {
  return effectiveYearMonthOrNull(tx) ?? currentYm();
}

export function salarioPadraoMensalCents(settings: AppSettings): number {
  return settings.mensalUnico
    ? Math.max(0, settings.salarioDia01Cents)
    : Math.max(0, settings.salarioDia01Cents) + Math.max(0, settings.salarioDia15Cents);
}

export function isMesColchao(settings: AppSettings, ymStr: string): boolean {
  return settings.colchaoMeses
    .split(',')
    .map((s) => s.trim())
    .some((s) => s === ymStr);
}

export function isRolloverHandled(settings: AppSettings, ymStr: string): boolean {
  return settings.handledRolloverMonths
    .split(',')
    .map((s) => s.trim())
    .some((s) => s === ymStr);
}

export function isInitialBalanceLedger(item: GoalLedgerItem): boolean {
  return item.observacao.trim().toLowerCase() === 'saldo inicial';
}

export function defaultPaymentStatusLabel(status: PaymentStatus, tipo: TransactionType): string {
  if (status === 'PAID' && tipo === 'INCOME') return 'Recebido';
  if (status === 'PAID') return 'Paga';
  return 'Pendente';
}

export function createDefaultAllocation(): CategoryBudgetAllocation {
  return {
    goalCents: 0,
    items: {},
    notice: null,
    legacyPercentages: {
      Moradia: 15,
      Alimentação: 21,
      Transporte: 5,
      Saúde: 3,
      Educação: 25,
      'Lazer e Assinaturas': 5,
      'Compras e Pessoal': 5,
      Outros: 1,
    },
    legacyGoalsPercentage: 20,
  };
}

export function createDefaultSettings(): AppSettings {
  return {
    salarioDia01Cents: 0,
    salarioDia15Cents: 0,
    tetoVariavelCents: 0,
    colchaoValorCents: 0,
    colchaoMeses: '',
    ocultarSaldos: false,
    diaFechamentoCartao: 8,
    diaVencimentoCartao: 15,
    lembretesAtivos: false,
    lembreteHora: 9,
    lembreteMinuto: 0,
    lembreteDiasAntecedencia: 1,
    budgetAllocation: createDefaultAllocation(),
    biometricLockEnabled: false,
    themeMode: 'SISTEMA',
    onboardingCompleted: false,
    mensalUnico: false,
    diaPagamentoUnico: 1,
    diaPagamentoQ1: 1,
    diaPagamentoQ2: 15,
    handledRolloverMonths: '',
    lastBackupIso: '',
    backupReminderSnoozedUntilIso: '',
  };
}

export function createEmptyState(isLoading = false): FinanceUiState {
  return {
    fixedBills: [],
    paidFixedKeys: [],
    transactions: [],
    goals: [],
    goalLedger: [],
    settings: createDefaultSettings(),
    isLoading,
    fixedIncomes: [],
    receivedFixedIncomeKeys: [],
    creditCards: [],
    customCategories: [],
    creditInvoicePayments: [],
  };
}
