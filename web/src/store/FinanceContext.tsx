import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { buildMonthCsv, exportBackupJson, parseAndValidateBackupJson } from '../domain/backup';
import { activeFixedBillsOf, advanceFixedTransactionId, setCustomCategoriesOrEmpty } from './storeHelpers';
import { setCustomCategoriesSnapshot } from '../domain/categories';
import {
  activeCreditCardsOf,
  calculateInvoiceSummary,
  calcularFaturaSugerida,
  gerarParcelasCredito,
  isUnassignedCreditCard,
  matchesCreditCardFilter,
  resolveCreditCardFor,
  UNASSIGNED_CARD_FILTER_ID,
} from '../domain/creditCard';
import {
  addMonths,
  currentYm,
  dateToYm,
  formatMesExtenso,
  formatYm,
  generateId,
  todayIso,
  ymAtDay,
  ymEquals,
  type YearMonth,
} from '../domain/date';
import { formatBrlCents } from '../domain/money';
import {
  createEmptyState,
  DEFAULT_CREDIT_CARD_ID,
  effectiveYearMonth,
  isCreditPaymentMethod,
  isTxCredit,
  type AppSettings,
  type AppThemeMode,
  type CategoryBudgetAllocation,
  type CreditCard,
  type CreditInvoicePayment,
  type CustomCategory,
  type FinanceUiState,
  type FixedBill,
  type FixedIncome,
  type GoalItem,
  type GoalLedgerItem,
  type PaymentStatus,
  type TransactionItem,
} from '../domain/models';
import { formatRolloverLabel, rolloverTransactionId } from '../domain/quinzena';
import {
  generateSalt,
  hashPin,
  listSafetySnapshots,
  loadPersistedStateJson,
  loadPinConfig,
  savePersistedStateJson,
  savePinConfig,
  saveSafetySnapshot,
  type PinConfig,
} from './db';

export interface ToastMessage {
  id: number;
  text: string;
  actionLabel?: string;
  onAction?: () => void;
}

export interface AddTransactionPayload {
  id?: string;
  tipo: 'EXPENSE' | 'INCOME';
  nome: string;
  valorCents: number;
  categoria: string;
  dataIso: string;
  formaPagamento: string;
  status: PaymentStatus;
  faturaYm?: string;
  faturaDia?: number;
  cardId?: string;
  observacao?: string;
  parcelas?: number;
}

interface FinanceContextValue {
  state: FinanceUiState;
  resolvedTheme: Exclude<AppThemeMode, 'SISTEMA'>;
  toast: ToastMessage | null;
  dismissToast: () => void;
  showToast: (text: string, actionLabel?: string, onAction?: () => void) => void;
  hasSafetySnapshot: boolean;
  pinConfig: PinConfig | null;
  isLocked: boolean;
  unlockWithPin: (pin: string) => Promise<boolean>;
  setAppPin: (pin: string) => Promise<void>;
  removeAppPin: () => Promise<void>;
  completeOnboarding: (params: {
    settings: AppSettings;
    bills: FixedBill[];
    goalsWithInitial: Array<{ goal: GoalItem; initialCents: number }>;
    lancarSalarioMesAtual: boolean;
  }) => void;
  updateSettings: (patch: Partial<AppSettings>) => void;
  setThemeMode: (mode: AppThemeMode, playAudio?: boolean) => void;
  toggleOcultarSaldos: () => void;
  saveBudgetAllocation: (alloc: CategoryBudgetAllocation, tetoVariavelCents: number) => void;
  upsertTransaction: (payload: AddTransactionPayload) => void;
  toggleTransactionStatus: (tx: TransactionItem) => void;
  deleteTransaction: (tx: TransactionItem, deleteGroup?: boolean) => void;
  lancarSalarioPadrao: (ym: YearMonth) => void;
  adjustBalance: (currentRealizedCents: number, targetBankCents: number, ym: YearMonth, note: string) => void;
  upsertFixedBill: (bill: FixedBill) => void;
  deleteFixedBill: (bill: FixedBill) => void;
  toggleFixedBillPaid: (ym: YearMonth, billId: string) => void;
  advanceFixedBill: (ym: YearMonth, bill: FixedBill) => void;
  upsertFixedIncome: (income: FixedIncome) => void;
  deleteFixedIncome: (income: FixedIncome) => void;
  toggleFixedIncomeReceived: (ym: YearMonth, incomeId: string) => void;
  upsertCreditCard: (card: CreditCard) => void;
  archiveCreditCard: (cardId: string, archived: boolean) => void;
  deleteCreditCard: (cardId: string) => void;
  upsertCustomCategory: (cat: CustomCategory) => void;
  deleteCustomCategory: (catId: string) => void;
  payInvoiceFull: (ym: YearMonth, cardId: string | null, paymentMethod: string, paymentDateIso?: string) => void;
  payInvoicePartial: (ym: YearMonth, cardId: string, paidCents: number, interestCents: number, paymentMethod: string, paymentDateIso?: string) => void;
  payInvoiceAdvance: (ym: YearMonth, cardId: string, amountCents: number, paymentMethod: string, paymentDateIso?: string) => void;
  reopenInvoice: (ym: YearMonth, cardId: string) => void;
  registerCreditRefund: (ym: YearMonth, cardId: string, nome: string, amountCents: number, categoria: string, dataIso: string) => void;
  anticipateInstallments: (params: {
    groupTitle: string;
    cardId: string;
    pendingItems: TransactionItem[];
    targetYm: YearMonth;
    discountCents: number;
    categoria: string;
  }) => void;
  upsertGoal: (goal: GoalItem, initialCents?: number) => void;
  deleteGoal: (goal: GoalItem) => void;
  addGoalMovement: (goalId: string, valorCentsSigned: number, dataIso: string, observacao: string) => void;
  deleteGoalMovement: (mov: GoalLedgerItem) => void;
  handleMonthRollover: (sourceYm: YearMonth, targetYm: YearMonth, surplusCents: number, mode: 'carry' | 'goal' | 'dismiss', goalId?: string) => void;
  exportBackup: () => void;
  restoreBackup: (rawJson: string) => Promise<{ ok: boolean; error?: string }>;
  restoreLastSnapshot: () => Promise<boolean>;
  exportCsv: (ym: YearMonth) => void;
  resetAllData: () => Promise<void>;
}

const FinanceContext = createContext<FinanceContextValue | null>(null);

const THEME_META_COLORS: Record<Exclude<AppThemeMode, 'SISTEMA'>, string> = {
  CLARO: '#F6F7F5',
  ESCURO: '#080D14',
  FISHMANS: '#F2F8FD',
  LARKS_TONGUES: '#FBF7EC',
  BEATRICE: '#FDF8EA',
};

function getSystemDark(): boolean {
  if (typeof window === 'undefined' || !window.matchMedia) return true;
  return window.matchMedia('(prefers-color-scheme: dark)').matches;
}

function downloadTextFile(content: string, filename: string, mime: string): void {
  const blob = new Blob([content], { type: mime });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}

export function FinanceProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<FinanceUiState>(() => createEmptyState(true));
  const [systemDark, setSystemDark] = useState<boolean>(getSystemDark);
  const [toast, setToast] = useState<ToastMessage | null>(null);
  const [hasSafetySnapshot, setHasSafetySnapshot] = useState(false);
  const [pinConfig, setPinConfig] = useState<PinConfig | null>(null);
  const [isLocked, setIsLocked] = useState(false);

  const toastTimerRef = useRef<number | null>(null);
  const stateRef = useRef(state);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  stateRef.current = state;

  const dismissToast = useCallback(() => {
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
      toastTimerRef.current = null;
    }
    setToast(null);
  }, []);

  const showToast = useCallback((text: string, actionLabel?: string, onAction?: () => void) => {
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current);
    }
    setToast({ id: Date.now(), text, actionLabel, onAction });
    toastTimerRef.current = window.setTimeout(() => {
      setToast(null);
      toastTimerRef.current = null;
    }, actionLabel ? 5500 : 3200);
  }, []);

  const playBeatriceAudio = useCallback(() => {
    try {
      if (audioRef.current) {
        audioRef.current.pause();
        audioRef.current.currentTime = 0;
      }
      const audio = new Audio('./audio/beatrice.mp3');
      audio.volume = 0.65;
      audioRef.current = audio;
      void audio.play().catch(() => {
        // Autoplay bloqueado ou arquivo indisponível
      });
    } catch {
      // ignore
    }
  }, []);

  // Carregamento inicial do IndexedDB
  useEffect(() => {
    let active = true;
    (async () => {
      const [rawJson, snaps, savedPin] = await Promise.all([
        loadPersistedStateJson(),
        listSafetySnapshots(),
        loadPinConfig(),
      ]);
      if (!active) return;

      setHasSafetySnapshot(snaps.length > 0);
      if (savedPin) {
        setPinConfig(savedPin);
        setIsLocked(true);
      }

      if (rawJson) {
        const parsed = parseAndValidateBackupJson(rawJson);
        if (parsed.state) {
          setCustomCategoriesOrEmpty(parsed.state.customCategories);
          setState({ ...parsed.state, isLoading: false });
          return;
        }
      }
      setState(createEmptyState(false));
    })();
    return () => {
      active = false;
    };
  }, []);

  // Escuta alteração do tema do sistema (prefers-color-scheme)
  useEffect(() => {
    if (typeof window === 'undefined' || !window.matchMedia) return;
    const mq = window.matchMedia('(prefers-color-scheme: dark)');
    const handler = (e: MediaQueryListEvent) => setSystemDark(e.matches);
    mq.addEventListener('change', handler);
    return () => mq.removeEventListener('change', handler);
  }, []);

  const resolvedTheme = useMemo<Exclude<AppThemeMode, 'SISTEMA'>>(() => {
    if (state.settings.themeMode === 'SISTEMA') {
      return systemDark ? 'ESCURO' : 'CLARO';
    }
    return state.settings.themeMode;
  }, [state.settings.themeMode, systemDark]);

  // Aplica data-theme, color-scheme e meta theme-color no documento
  useEffect(() => {
    const root = document.documentElement;
    root.dataset.theme = resolvedTheme;
    root.style.colorScheme = resolvedTheme === 'ESCURO' ? 'dark' : 'light';
    const meta = document.getElementById('meta-theme-color');
    if (meta) meta.setAttribute('content', THEME_META_COLORS[resolvedTheme]);
  }, [resolvedTheme]);

  // Bloqueia novamente quando o app vai para segundo plano (se PIN ativo)
  useEffect(() => {
    if (!pinConfig) return;
    const onVisibility = () => {
      if (document.visibilityState === 'hidden') {
        setIsLocked(true);
      }
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => document.removeEventListener('visibilitychange', onVisibility);
  }, [pinConfig]);

  // Persiste alterações automaticamente
  const commit = useCallback((updater: (prev: FinanceUiState) => FinanceUiState) => {
    setState((prev) => {
      const next = updater(prev);
      setCustomCategoriesSnapshot(next.customCategories);
      const serialized = exportBackupJson(next);
      void savePersistedStateJson(serialized);
      return next;
    });
  }, []);

  const unlockWithPin = useCallback(
    async (pin: string) => {
      if (!pinConfig) {
        setIsLocked(false);
        return true;
      }
      const computed = await hashPin(pin, pinConfig.salt);
      if (computed === pinConfig.hash) {
        setIsLocked(false);
        return true;
      }
      return false;
    },
    [pinConfig],
  );

  const setAppPin = useCallback(async (pin: string) => {
    const salt = generateSalt();
    const hash = await hashPin(pin, salt);
    const cfg: PinConfig = { salt, hash, length: pin.length };
    await savePinConfig(cfg);
    setPinConfig(cfg);
    setIsLocked(false);
    showToast('Bloqueio por PIN ativado neste aparelho.');
  }, [showToast]);

  const removeAppPin = useCallback(async () => {
    await savePinConfig(null);
    setPinConfig(null);
    setIsLocked(false);
    showToast('Bloqueio por PIN desativado.');
  }, [showToast]);

  const completeOnboarding = useCallback<FinanceContextValue['completeOnboarding']>(
    ({ settings, bills, goalsWithInitial, lancarSalarioMesAtual }) => {
      const hoje = todayIso();
      const ym = currentYm();
      const ymStr = formatYm(ym);
      commit((prev) => {
        const newTxs: TransactionItem[] = [];
        if (lancarSalarioMesAtual) {
          if (settings.mensalUnico && settings.salarioDia01Cents > 0) {
            newTxs.push({
              id: `sal-${ymStr}-01`,
              tipo: 'INCOME',
              nome: 'Salário mensal',
              valorCents: settings.salarioDia01Cents,
              categoria: 'Salário',
              dataIso: ymAtDay(ym, settings.diaPagamentoUnico),
              formaPagamento: 'Pix',
              status: 'PAID',
              faturaYm: '',
              faturaDia: 0,
              installmentGroupId: '',
              cardId: '',
              observacao: '',
              creditEntryType: 'PURCHASE',
              originInvoiceYm: '',
            });
          } else {
            if (settings.salarioDia01Cents > 0) {
              newTxs.push({
                id: `sal-${ymStr}-01`,
                tipo: 'INCOME',
                nome: 'Salário 1ª quinzena',
                valorCents: settings.salarioDia01Cents,
                categoria: 'Salário',
                dataIso: ymAtDay(ym, settings.diaPagamentoQ1),
                formaPagamento: 'Pix',
                status: 'PAID',
                faturaYm: '',
                faturaDia: 0,
                installmentGroupId: '',
                cardId: '',
                observacao: '',
                creditEntryType: 'PURCHASE',
                originInvoiceYm: '',
              });
            }
            if (settings.salarioDia15Cents > 0) {
              newTxs.push({
                id: `sal-${ymStr}-15`,
                tipo: 'INCOME',
                nome: 'Salário 2ª quinzena',
                valorCents: settings.salarioDia15Cents,
                categoria: 'Salário',
                dataIso: ymAtDay(ym, settings.diaPagamentoQ2),
                formaPagamento: 'Pix',
                status: 'PAID',
                faturaYm: '',
                faturaDia: 0,
                installmentGroupId: '',
                cardId: '',
                observacao: '',
                creditEntryType: 'PURCHASE',
                originInvoiceYm: '',
              });
            }
          }
        }
        const goals: GoalItem[] = goalsWithInitial.map((g) => g.goal);
        const goalLedger: GoalLedgerItem[] = goalsWithInitial
          .filter((g) => g.initialCents > 0)
          .map((g) => ({
            id: generateId('gl-'),
            goalId: g.goal.id,
            valorCents: g.initialCents,
            dataIso: hoje,
            observacao: 'Saldo inicial',
          }));

        return {
          ...prev,
          fixedBills: bills,
          goals,
          goalLedger,
          transactions: [...prev.transactions, ...newTxs],
          settings: { ...settings, onboardingCompleted: true },
          isLoading: false,
        };
      });
      showToast('Tudo pronto! Bem-vindo ao Norte Financeiro.');
    },
    [commit, showToast],
  );

  const updateSettings = useCallback((patch: Partial<AppSettings>) => {
    commit((prev) => ({
      ...prev,
      settings: { ...prev.settings, ...patch },
    }));
  }, [commit]);

  const setThemeMode = useCallback(
    (mode: AppThemeMode, playAudio = false) => {
      commit((prev) => ({ ...prev, settings: { ...prev.settings, themeMode: mode } }));
      if (mode === 'BEATRICE' && playAudio) {
        playBeatriceAudio();
      }
    },
    [commit, playBeatriceAudio],
  );

  const toggleOcultarSaldos = useCallback(() => {
    commit((prev) => ({
      ...prev,
      settings: { ...prev.settings, ocultarSaldos: !prev.settings.ocultarSaldos },
    }));
  }, [commit]);

  const saveBudgetAllocation = useCallback(
    (alloc: CategoryBudgetAllocation, tetoVariavelCents: number) => {
      commit((prev) => ({
        ...prev,
        settings: {
          ...prev.settings,
          budgetAllocation: alloc,
          tetoVariavelCents: Math.max(0, tetoVariavelCents),
        },
      }));
      showToast('Orçamento atualizado!');
    },
    [commit, showToast],
  );

  const upsertTransaction = useCallback(
    (payload: AddTransactionPayload) => {
      commit((prev) => {
        const isCredit = payload.tipo === 'EXPENSE' && isCreditPaymentMethod(payload.formaPagamento);
        if (payload.id) {
          const updated = prev.transactions.map((t) =>
            t.id === payload.id
              ? {
                  ...t,
                  tipo: payload.tipo,
                  nome: payload.nome.trim(),
                  valorCents: Math.max(0, payload.valorCents),
                  categoria: payload.categoria,
                  dataIso: payload.dataIso,
                  formaPagamento: payload.formaPagamento,
                  status: payload.status,
                  faturaYm: isCredit ? payload.faturaYm ?? t.faturaYm : '',
                  faturaDia: isCredit ? payload.faturaDia ?? t.faturaDia : 0,
                  cardId: isCredit ? payload.cardId ?? t.cardId : '',
                  observacao: (payload.observacao ?? '').trim(),
                }
              : t,
          );
          return { ...prev, transactions: updated };
        }

        const parcelas = isCredit ? Math.max(1, Math.min(48, payload.parcelas ?? 1)) : 1;
        if (isCredit && parcelas > 1) {
          const card = resolveCreditCardFor(payload.cardId ?? '', prev);
          const firstYm =
            payload.faturaYm
              ? dateToYm(`${payload.faturaYm}-01`) ?? calcularFaturaSugerida(payload.dataIso, card.diaFechamento, card.diaVencimento)
              : calcularFaturaSugerida(payload.dataIso, card.diaFechamento, card.diaVencimento);
          const generated = gerarParcelasCredito({
            nome: payload.nome,
            valorTotalCents: payload.valorCents,
            categoria: payload.categoria,
            dataCompraIso: payload.dataIso,
            formaPagamento: payload.formaPagamento,
            primeiraParcelaStatus: payload.status,
            primeiraFatura: firstYm,
            faturaDia: card.diaVencimento,
            totalParcelas: parcelas,
            cardId: prev.creditCards.some((c) => c.id === card.id) ? card.id : payload.cardId ?? '',
            observacao: payload.observacao,
          });
          return { ...prev, transactions: [...prev.transactions, ...generated] };
        }

        const card = isCredit ? resolveCreditCardFor(payload.cardId ?? '', prev) : null;
        const resolvedFaturaYm = isCredit
          ? payload.faturaYm || formatYm(calcularFaturaSugerida(payload.dataIso, card!.diaFechamento, card!.diaVencimento))
          : '';
        const newTx: TransactionItem = {
          id: generateId('tx-'),
          tipo: payload.tipo,
          nome: payload.nome.trim(),
          valorCents: Math.max(0, payload.valorCents),
          categoria: payload.categoria,
          dataIso: payload.dataIso,
          formaPagamento: payload.formaPagamento,
          status: payload.status,
          faturaYm: resolvedFaturaYm,
          faturaDia: isCredit ? card!.diaVencimento : 0,
          installmentGroupId: '',
          cardId: isCredit && prev.creditCards.some((c) => c.id === card!.id) ? card!.id : isCredit ? payload.cardId ?? '' : '',
          observacao: (payload.observacao ?? '').trim(),
          creditEntryType: 'PURCHASE',
          originInvoiceYm: '',
        };
        return { ...prev, transactions: [...prev.transactions, newTx] };
      });
      showToast(payload.id ? 'Lançamento atualizado.' : 'Lançamento adicionado!');
    },
    [commit, showToast],
  );

  const toggleTransactionStatus = useCallback(
    (tx: TransactionItem) => {
      commit((prev) => ({
        ...prev,
        transactions: prev.transactions.map((t) =>
          t.id === tx.id ? { ...t, status: t.status === 'PAID' ? 'PENDING' : 'PAID' } : t,
        ),
      }));
    },
    [commit],
  );

  const deleteTransaction = useCallback(
    (tx: TransactionItem, deleteGroup = false) => {
      const removed = deleteGroup && tx.installmentGroupId
        ? stateRef.current.transactions.filter((t) => t.installmentGroupId === tx.installmentGroupId)
        : [tx];
      const removedIds = new Set(removed.map((r) => r.id));

      commit((prev) => ({
        ...prev,
        transactions: prev.transactions.filter((t) => !removedIds.has(t.id)),
      }));

      showToast(
        removed.length > 1 ? `${removed.length} parcelas removidas` : `"${tx.nome}" removido`,
        'Desfazer',
        () => {
          commit((prev) => ({ ...prev, transactions: [...prev.transactions, ...removed] }));
        },
      );
    },
    [commit, showToast],
  );

  const lancarSalarioPadrao = useCallback(
    (ym: YearMonth) => {
      const ymStr = formatYm(ym);
      const s = stateRef.current.settings;
      const toAdd: TransactionItem[] = [];
      const existing = new Set(stateRef.current.transactions.map((t) => t.id));
      if (s.mensalUnico && s.salarioDia01Cents > 0 && !existing.has(`sal-${ymStr}-01`)) {
        toAdd.push({
          id: `sal-${ymStr}-01`,
          tipo: 'INCOME',
          nome: 'Salário mensal',
          valorCents: s.salarioDia01Cents,
          categoria: 'Salário',
          dataIso: ymAtDay(ym, s.diaPagamentoUnico),
          formaPagamento: 'Pix',
          status: 'PAID',
          faturaYm: '',
          faturaDia: 0,
          installmentGroupId: '',
          cardId: '',
          observacao: '',
          creditEntryType: 'PURCHASE',
          originInvoiceYm: '',
        });
      } else {
        if (s.salarioDia01Cents > 0 && !existing.has(`sal-${ymStr}-01`)) {
          toAdd.push({
            id: `sal-${ymStr}-01`,
            tipo: 'INCOME',
            nome: 'Salário 1ª quinzena',
            valorCents: s.salarioDia01Cents,
            categoria: 'Salário',
            dataIso: ymAtDay(ym, s.diaPagamentoQ1),
            formaPagamento: 'Pix',
            status: 'PAID',
            faturaYm: '',
            faturaDia: 0,
            installmentGroupId: '',
            cardId: '',
            observacao: '',
            creditEntryType: 'PURCHASE',
            originInvoiceYm: '',
          });
        }
        if (s.salarioDia15Cents > 0 && !existing.has(`sal-${ymStr}-15`)) {
          toAdd.push({
            id: `sal-${ymStr}-15`,
            tipo: 'INCOME',
            nome: 'Salário 2ª quinzena',
            valorCents: s.salarioDia15Cents,
            categoria: 'Salário',
            dataIso: ymAtDay(ym, s.diaPagamentoQ2),
            formaPagamento: 'Pix',
            status: 'PAID',
            faturaYm: '',
            faturaDia: 0,
            installmentGroupId: '',
            cardId: '',
            observacao: '',
            creditEntryType: 'PURCHASE',
            originInvoiceYm: '',
          });
        }
      }
      if (toAdd.length === 0) {
        showToast('Salário padrão já lançado neste mês (ou não configurado).');
        return;
      }
      commit((prev) => ({ ...prev, transactions: [...prev.transactions, ...toAdd] }));
      showToast(`Salário de ${formatMesExtenso(ym)} lançado!`);
    },
    [commit, showToast],
  );

  const adjustBalance = useCallback(
    (currentRealizedCents: number, targetBankCents: number, ym: YearMonth, note: string) => {
      const delta = targetBankCents - currentRealizedCents;
      if (delta === 0) {
        showToast('O saldo já está igual ao informado.');
        return;
      }
      const hoje = todayIso();
      const hojeYm = currentYm();
      const dataIso = ymEquals(ym, hojeYm) ? hoje : ymAtDay(ym, 1);
      const cleanNote = note.trim();
      const tx: TransactionItem = {
        id: generateId('adj-bal-'),
        tipo: delta > 0 ? 'INCOME' : 'EXPENSE',
        nome: cleanNote ? `Ajuste de saldo · ${cleanNote}` : 'Ajuste de saldo',
        valorCents: Math.abs(delta),
        categoria: delta > 0 ? 'Renda Extra' : 'Outros',
        dataIso,
        formaPagamento: 'Pix',
        status: 'PAID',
        faturaYm: '',
        faturaDia: 0,
        installmentGroupId: '',
        cardId: '',
        observacao: cleanNote,
        creditEntryType: 'PURCHASE',
        originInvoiceYm: '',
      };
      commit((prev) => ({ ...prev, transactions: [...prev.transactions, tx] }));
      showToast('Saldo ajustado com sucesso!');
    },
    [commit, showToast],
  );

  const upsertFixedBill = useCallback(
    (bill: FixedBill) => {
      commit((prev) => {
        const exists = prev.fixedBills.some((b) => b.id === bill.id);
        return {
          ...prev,
          fixedBills: exists
            ? prev.fixedBills.map((b) => (b.id === bill.id ? bill : b))
            : [...prev.fixedBills, bill],
        };
      });
      showToast(`Conta fixa "${bill.nome}" salva.`);
    },
    [commit, showToast],
  );

  const deleteFixedBill = useCallback(
    (bill: FixedBill) => {
      commit((prev) => ({ ...prev, fixedBills: prev.fixedBills.filter((b) => b.id !== bill.id) }));
      showToast(`Conta fixa "${bill.nome}" removida`, 'Desfazer', () => {
        commit((prev) => ({ ...prev, fixedBills: [...prev.fixedBills, bill] }));
      });
    },
    [commit, showToast],
  );

  const toggleFixedBillPaid = useCallback(
    (ym: YearMonth, billId: string) => {
      const key = `${formatYm(ym)}|${billId}`;
      commit((prev) => {
        const has = prev.paidFixedKeys.includes(key);
        return {
          ...prev,
          paidFixedKeys: has
            ? prev.paidFixedKeys.filter((k) => k !== key)
            : [...prev.paidFixedKeys, key],
        };
      });
    },
    [commit],
  );

  const advanceFixedBill = useCallback(
    (ym: YearMonth, bill: FixedBill) => {
      const txId = advanceFixedTransactionId(ym, bill.id);
      const tx: TransactionItem = {
        id: txId,
        tipo: 'EXPENSE',
        nome: `${bill.nome} (adiantada ${formatYm(ym)})`,
        valorCents: bill.valorCents,
        categoria: bill.categoria,
        dataIso: todayIso(),
        formaPagamento: isCreditPaymentMethod(bill.formaPagamento) ? 'Pix' : bill.formaPagamento,
        status: 'PAID',
        faturaYm: '',
        faturaDia: 0,
        installmentGroupId: '',
        cardId: '',
        observacao: `Adiantamento da conta fixa referente a ${formatYm(ym)}`,
        creditEntryType: 'PURCHASE',
        originInvoiceYm: '',
      };
      commit((prev) => ({
        ...prev,
        transactions: [...prev.transactions.filter((t) => t.id !== txId), tx],
      }));
      showToast(`Conta "${bill.nome}" adiantada para hoje!`);
    },
    [commit, showToast],
  );

  const upsertFixedIncome = useCallback(
    (income: FixedIncome) => {
      commit((prev) => {
        const exists = prev.fixedIncomes.some((i) => i.id === income.id);
        return {
          ...prev,
          fixedIncomes: exists
            ? prev.fixedIncomes.map((i) => (i.id === income.id ? income : i))
            : [...prev.fixedIncomes, income],
        };
      });
      showToast(`Receita fixa "${income.nome}" salva.`);
    },
    [commit, showToast],
  );

  const deleteFixedIncome = useCallback(
    (income: FixedIncome) => {
      commit((prev) => ({ ...prev, fixedIncomes: prev.fixedIncomes.filter((i) => i.id !== income.id) }));
      showToast(`Receita fixa "${income.nome}" removida`, 'Desfazer', () => {
        commit((prev) => ({ ...prev, fixedIncomes: [...prev.fixedIncomes, income] }));
      });
    },
    [commit, showToast],
  );

  const toggleFixedIncomeReceived = useCallback(
    (ym: YearMonth, incomeId: string) => {
      const key = `${formatYm(ym)}|${incomeId}`;
      commit((prev) => {
        const has = prev.receivedFixedIncomeKeys.includes(key);
        return {
          ...prev,
          receivedFixedIncomeKeys: has
            ? prev.receivedFixedIncomeKeys.filter((k) => k !== key)
            : [...prev.receivedFixedIncomeKeys, key],
        };
      });
    },
    [commit],
  );

  const upsertCreditCard = useCallback(
    (card: CreditCard) => {
      commit((prev) => {
        const exists = prev.creditCards.some((c) => c.id === card.id);
        let cards = exists
          ? prev.creditCards.map((c) => (c.id === card.id ? card : c))
          : [...prev.creditCards, card];
        if (card.isDefault) {
          cards = cards.map((c) => ({ ...c, isDefault: c.id === card.id }));
        } else if (!cards.some((c) => c.isDefault && !c.isArchived)) {
          const first = cards.find((c) => !c.isArchived);
          if (first) cards = cards.map((c) => ({ ...c, isDefault: c.id === first.id }));
        }
        return { ...prev, creditCards: cards };
      });
      showToast(`Cartão "${card.nome}" salvo.`);
    },
    [commit, showToast],
  );

  const archiveCreditCard = useCallback(
    (cardId: string, archived: boolean) => {
      commit((prev) => ({
        ...prev,
        creditCards: prev.creditCards.map((c) =>
          c.id === cardId ? { ...c, isArchived: archived, isDefault: archived ? false : c.isDefault } : c,
        ),
      }));
      showToast(archived ? 'Cartão arquivado.' : 'Cartão reativado.');
    },
    [commit, showToast],
  );

  const deleteCreditCard = useCallback(
    (cardId: string) => {
      commit((prev) => ({ ...prev, creditCards: prev.creditCards.filter((c) => c.id !== cardId) }));
      showToast('Cartão excluído.');
    },
    [commit, showToast],
  );

  const upsertCustomCategory = useCallback(
    (cat: CustomCategory) => {
      commit((prev) => {
        const exists = prev.customCategories.some((c) => c.id === cat.id);
        return {
          ...prev,
          customCategories: exists
            ? prev.customCategories.map((c) => (c.id === cat.id ? cat : c))
            : [...prev.customCategories, cat],
        };
      });
      showToast(`Categoria "${cat.nome}" salva.`);
    },
    [commit, showToast],
  );

  const deleteCustomCategory = useCallback(
    (catId: string) => {
      commit((prev) => ({
        ...prev,
        customCategories: prev.customCategories.filter((c) => c.id !== catId),
      }));
      showToast('Categoria removida.');
    },
    [commit, showToast],
  );

  const payInvoiceFull = useCallback(
    (ym: YearMonth, cardId: string | null, paymentMethod: string, paymentDateIso = todayIso()) => {
      const snapshot = stateRef.current;
      const ymStr = formatYm(ym);
      const txsInYm = snapshot.transactions.filter((t) => ymEquals(effectiveYearMonth(t), ym));
      const pendingTxs = txsInYm.filter(
        (t) =>
          t.tipo === 'EXPENSE' &&
          isTxCredit(t) &&
          t.status === 'PENDING' &&
          matchesCreditCardFilter(t.cardId, cardId, snapshot),
      );
      const pendingBills = activeFixedBillsOf(ym, snapshot, txsInYm, currentYm()).filter(
        (b) =>
          isCreditPaymentMethod(b.formaPagamento) &&
          !snapshot.paidFixedKeys.includes(`${ymStr}|${b.id}`) &&
          matchesCreditCardFilter(b.cardId, cardId, snapshot),
      );
      const summary = calculateInvoiceSummary(ym, snapshot, cardId, paymentDateIso);
      if (pendingTxs.length === 0 && pendingBills.length === 0) {
        showToast('Não há itens pendentes nesta fatura.');
        return;
      }

      const settledTxIds = pendingTxs.map((t) => t.id);
      const settledFixedKeys = pendingBills.map((b) => `${ymStr}|${b.id}`);
      const payment: CreditInvoicePayment = {
        id: generateId('cip-'),
        cardId: cardId ?? activeCreditCardsOf(snapshot)[0]?.id ?? DEFAULT_CREDIT_CARD_ID,
        invoiceYm: ymStr,
        paymentDateIso,
        amountCents: Math.max(0, summary.pendingTotalCents),
        kind: 'FULL',
        paymentMethod,
        settledTransactionIds: settledTxIds,
        settledFixedBillKeys: settledFixedKeys,
        generatedTransactionIds: [],
        observacao: `Pagamento total da fatura ${ymStr}`,
      };

      commit((prev) => ({
        ...prev,
        transactions: prev.transactions.map((t) => (settledTxIds.includes(t.id) ? { ...t, status: 'PAID' } : t)),
        paidFixedKeys: [...new Set([...prev.paidFixedKeys, ...settledFixedKeys])],
        creditInvoicePayments: [...prev.creditInvoicePayments, payment],
      }));

      showToast(
        `Fatura paga (${formatBrlCents(payment.amountCents, snapshot.settings.ocultarSaldos)})!`,
        'Desfazer',
        () => {
          commit((prev) => ({
            ...prev,
            transactions: prev.transactions.map((t) => (settledTxIds.includes(t.id) ? { ...t, status: 'PENDING' } : t)),
            paidFixedKeys: prev.paidFixedKeys.filter((k) => !settledFixedKeys.includes(k)),
            creditInvoicePayments: prev.creditInvoicePayments.filter((p) => p.id !== payment.id),
          }));
        },
      );
    },
    [commit, showToast],
  );

  const payInvoicePartial = useCallback(
    (
      ym: YearMonth,
      cardId: string,
      paidCents: number,
      interestCents: number,
      paymentMethod: string,
      paymentDateIso = todayIso(),
    ) => {
      const snapshot = stateRef.current;
      const ymStr = formatYm(ym);
      const nextYm = addMonths(ym, 1);
      const nextYmStr = formatYm(nextYm);
      const summary = calculateInvoiceSummary(ym, snapshot, cardId, paymentDateIso);
      const safePaid = Math.max(0, Math.min(summary.pendingTotalCents, paidCents));
      const leftover = Math.max(0, summary.pendingTotalCents - safePaid);
      if (safePaid <= 0 || leftover <= 0) {
        showToast('Para quitar o valor total, use "Pagar fatura total".');
        return;
      }

      const txsInYm = snapshot.transactions.filter((t) => ymEquals(effectiveYearMonth(t), ym));
      const pendingTxs = txsInYm.filter(
        (t) =>
          t.tipo === 'EXPENSE' &&
          isTxCredit(t) &&
          t.status === 'PENDING' &&
          matchesCreditCardFilter(t.cardId, cardId, snapshot),
      );
      const pendingBills = activeFixedBillsOf(ym, snapshot, txsInYm, currentYm()).filter(
        (b) =>
          isCreditPaymentMethod(b.formaPagamento) &&
          !snapshot.paidFixedKeys.includes(`${ymStr}|${b.id}`) &&
          matchesCreditCardFilter(b.cardId, cardId, snapshot),
      );
      const settledTxIds = pendingTxs.map((t) => t.id);
      const settledFixedKeys = pendingBills.map((b) => `${ymStr}|${b.id}`);
      const card = resolveCreditCardFor(cardId, snapshot);

      const generatedTxs: TransactionItem[] = [
        {
          id: generateId('co-'),
          tipo: 'EXPENSE',
          nome: `Saldo restante fatura ${ymStr}`,
          valorCents: leftover,
          categoria: 'Outros',
          dataIso: paymentDateIso,
          formaPagamento: 'Crédito',
          status: 'PENDING',
          faturaYm: nextYmStr,
          faturaDia: card.diaVencimento,
          installmentGroupId: '',
          cardId: isUnassignedCreditCard(cardId, snapshot) ? '' : cardId,
          observacao: `Transferido por pagamento parcial da fatura ${ymStr}`,
          creditEntryType: 'CARRYOVER',
          originInvoiceYm: ymStr,
        },
      ];
      if (interestCents > 0) {
        generatedTxs.push({
          id: generateId('chg-'),
          tipo: 'EXPENSE',
          nome: `Encargos rotativo (${ymStr})`,
          valorCents: interestCents,
          categoria: 'Outros',
          dataIso: paymentDateIso,
          formaPagamento: 'Crédito',
          status: 'PENDING',
          faturaYm: nextYmStr,
          faturaDia: card.diaVencimento,
          installmentGroupId: '',
          cardId: isUnassignedCreditCard(cardId, snapshot) ? '' : cardId,
          observacao: `Juros/IOF do rotativo de ${ymStr}`,
          creditEntryType: 'CHARGE',
          originInvoiceYm: ymStr,
        });
      }

      const payment: CreditInvoicePayment = {
        id: generateId('cip-'),
        cardId,
        invoiceYm: ymStr,
        paymentDateIso,
        amountCents: safePaid,
        kind: 'PARTIAL',
        paymentMethod,
        settledTransactionIds: settledTxIds,
        settledFixedBillKeys: settledFixedKeys,
        generatedTransactionIds: generatedTxs.map((g) => g.id),
        observacao: `Pagamento parcial (${formatBrlCents(leftover)} levado para ${nextYmStr})`,
      };

      commit((prev) => ({
        ...prev,
        transactions: [
          ...prev.transactions.map((t) => (settledTxIds.includes(t.id) ? { ...t, status: 'PAID' as const } : t)),
          ...generatedTxs,
        ],
        paidFixedKeys: [...new Set([...prev.paidFixedKeys, ...settledFixedKeys])],
        creditInvoicePayments: [...prev.creditInvoicePayments, payment],
      }));
      showToast(`Pagamento parcial registrado. Restante enviado para ${formatMesExtenso(nextYm)}.`);
    },
    [commit, showToast],
  );

  const payInvoiceAdvance = useCallback(
    (ym: YearMonth, cardId: string, amountCents: number, paymentMethod: string, paymentDateIso = todayIso()) => {
      if (amountCents <= 0) return;
      const snapshot = stateRef.current;
      const ymStr = formatYm(ym);
      const card = resolveCreditCardFor(cardId, snapshot);
      const advTx: TransactionItem = {
        id: generateId('adv-'),
        tipo: 'EXPENSE',
        nome: `Adiantamento fatura ${ymStr}`,
        valorCents: amountCents,
        categoria: 'Outros',
        dataIso: paymentDateIso,
        formaPagamento: 'Crédito',
        status: 'PAID',
        faturaYm: ymStr,
        faturaDia: card.diaVencimento,
        installmentGroupId: '',
        cardId: cardId === UNASSIGNED_CARD_FILTER_ID ? '' : cardId,
        observacao: `Adiantamento via ${paymentMethod}`,
        creditEntryType: 'ADVANCE',
        originInvoiceYm: ymStr,
      };
      const payment: CreditInvoicePayment = {
        id: generateId('cip-'),
        cardId,
        invoiceYm: ymStr,
        paymentDateIso,
        amountCents,
        kind: 'ADVANCE',
        paymentMethod,
        settledTransactionIds: [],
        settledFixedBillKeys: [],
        generatedTransactionIds: [advTx.id],
        observacao: `Adiantamento da fatura ${ymStr}`,
      };
      commit((prev) => ({
        ...prev,
        transactions: [...prev.transactions, advTx],
        creditInvoicePayments: [...prev.creditInvoicePayments, payment],
      }));
      showToast('Adiantamento registrado e abatido da fatura!');
    },
    [commit, showToast],
  );

  const reopenInvoice = useCallback(
    (ym: YearMonth, cardId: string) => {
      const ymStr = formatYm(ym);
      commit((prev) => {
        const payments = prev.creditInvoicePayments.filter(
          (p) => !(p.invoiceYm === ymStr && p.cardId === cardId && p.kind !== 'ADVANCE'),
        );
        const removedPayments = prev.creditInvoicePayments.filter(
          (p) => p.invoiceYm === ymStr && p.cardId === cardId && p.kind !== 'ADVANCE',
        );
        const generatedIds = new Set(removedPayments.flatMap((p) => p.generatedTransactionIds));
        const txIdsToReopen = new Set(
          removedPayments.flatMap((p) => p.settledTransactionIds),
        );
        const fixedKeysToReopen = new Set(removedPayments.flatMap((p) => p.settledFixedBillKeys));

        // Se não havia registro de pagamento (legado), reabre itens pagos do mês/cartão
        const fallbackReopen = removedPayments.length === 0;
        const txs = prev.transactions
          .filter((t) => !generatedIds.has(t.id))
          .map((t) => {
            if (txIdsToReopen.has(t.id)) return { ...t, status: 'PENDING' as const };
            if (
              fallbackReopen &&
              t.tipo === 'EXPENSE' &&
              isTxCredit(t) &&
              t.status === 'PAID' &&
              t.creditEntryType !== 'ADVANCE' &&
              ymEquals(effectiveYearMonth(t), ym) &&
              matchesCreditCardFilter(t.cardId, cardId, prev)
            ) {
              return { ...t, status: 'PENDING' as const };
            }
            return t;
          });

        const paidKeys = prev.paidFixedKeys.filter((k) => !fixedKeysToReopen.has(k));
        return {
          ...prev,
          transactions: txs,
          paidFixedKeys: paidKeys,
          creditInvoicePayments: payments,
        };
      });
      showToast('Fatura reaberta.');
    },
    [commit, showToast],
  );

  const registerCreditRefund = useCallback(
    (ym: YearMonth, cardId: string, nome: string, amountCents: number, categoria: string, dataIso: string) => {
      if (amountCents <= 0) return;
      const card = resolveCreditCardFor(cardId, stateRef.current);
      const tx: TransactionItem = {
        id: generateId('ref-'),
        tipo: 'EXPENSE',
        nome: nome.trim() || 'Estorno',
        valorCents: amountCents,
        categoria,
        dataIso,
        formaPagamento: 'Crédito',
        status: 'PENDING',
        faturaYm: formatYm(ym),
        faturaDia: card.diaVencimento,
        installmentGroupId: '',
        cardId: cardId === UNASSIGNED_CARD_FILTER_ID ? '' : cardId,
        observacao: 'Estorno registrado na fatura',
        creditEntryType: 'REFUND',
        originInvoiceYm: formatYm(ym),
      };
      commit((prev) => ({ ...prev, transactions: [...prev.transactions, tx] }));
      showToast('Estorno lançado e abatido da fatura!');
    },
    [commit, showToast],
  );

  const anticipateInstallments = useCallback<FinanceContextValue['anticipateInstallments']>(
    ({ groupTitle, cardId, pendingItems, targetYm, discountCents, categoria }) => {
      if (pendingItems.length === 0) return;
      const removeIds = new Set(pendingItems.map((p) => p.id));
      const total = pendingItems.reduce((a, p) => a + Math.max(0, p.valorCents), 0);
      const finalCents = Math.max(0, total - Math.max(0, discountCents));
      const card = resolveCreditCardFor(cardId, stateRef.current);
      const consolidated: TransactionItem = {
        id: generateId('ant-'),
        tipo: 'EXPENSE',
        nome: `${groupTitle} (antecipação ${pendingItems.length}x)`,
        valorCents: finalCents,
        categoria,
        dataIso: todayIso(),
        formaPagamento: 'Crédito',
        status: 'PENDING',
        faturaYm: formatYm(targetYm),
        faturaDia: card.diaVencimento,
        installmentGroupId: '',
        cardId: isUnassignedCreditCard(cardId, stateRef.current) ? '' : cardId,
        observacao: discountCents > 0 ? `Antecipado com desconto de ${formatBrlCents(discountCents)}` : 'Antecipação de parcelas',
        creditEntryType: 'PURCHASE',
        originInvoiceYm: '',
      };
      commit((prev) => ({
        ...prev,
        transactions: [...prev.transactions.filter((t) => !removeIds.has(t.id)), consolidated],
      }));
      showToast('Parcelas antecipadas com sucesso!');
    },
    [commit, showToast],
  );

  const upsertGoal = useCallback(
    (goal: GoalItem, initialCents = 0) => {
      commit((prev) => {
        const exists = prev.goals.some((g) => g.id === goal.id);
        const ledgerAdd: GoalLedgerItem[] =
          !exists && initialCents > 0
            ? [{ id: generateId('gl-'), goalId: goal.id, valorCents: initialCents, dataIso: todayIso(), observacao: 'Saldo inicial' }]
            : [];
        return {
          ...prev,
          goals: exists ? prev.goals.map((g) => (g.id === goal.id ? goal : g)) : [...prev.goals, goal],
          goalLedger: [...prev.goalLedger, ...ledgerAdd],
        };
      });
      showToast(`Meta "${goal.nome}" salva.`);
    },
    [commit, showToast],
  );

  const deleteGoal = useCallback(
    (goal: GoalItem) => {
      const removedMovs = stateRef.current.goalLedger.filter((m) => m.goalId === goal.id);
      commit((prev) => ({
        ...prev,
        goals: prev.goals.filter((g) => g.id !== goal.id),
        goalLedger: prev.goalLedger.filter((m) => m.goalId !== goal.id),
      }));
      showToast(`Meta "${goal.nome}" removida`, 'Desfazer', () => {
        commit((prev) => ({
          ...prev,
          goals: [...prev.goals, goal],
          goalLedger: [...prev.goalLedger, ...removedMovs],
        }));
      });
    },
    [commit, showToast],
  );

  const addGoalMovement = useCallback(
    (goalId: string, valorCentsSigned: number, dataIso: string, observacao: string) => {
      if (valorCentsSigned === 0) return;
      const mov: GoalLedgerItem = {
        id: generateId('gl-'),
        goalId,
        valorCents: valorCentsSigned,
        dataIso,
        observacao: observacao.trim(),
      };
      commit((prev) => ({ ...prev, goalLedger: [...prev.goalLedger, mov] }));
      showToast(valorCentsSigned > 0 ? 'Aporte registrado!' : 'Resgate registrado!');
    },
    [commit, showToast],
  );

  const deleteGoalMovement = useCallback(
    (mov: GoalLedgerItem) => {
      commit((prev) => ({ ...prev, goalLedger: prev.goalLedger.filter((m) => m.id !== mov.id) }));
      showToast('Movimentação removida', 'Desfazer', () => {
        commit((prev) => ({ ...prev, goalLedger: [...prev.goalLedger, mov] }));
      });
    },
    [commit, showToast],
  );

  const handleMonthRollover = useCallback<FinanceContextValue['handleMonthRollover']>(
    (sourceYm, targetYm, surplusCents, mode, goalId) => {
      const sourceStr = formatYm(sourceYm);
      commit((prev) => {
        const handledSet = new Set(
          prev.settings.handledRolloverMonths.split(',').map((s) => s.trim()).filter(Boolean),
        );
        handledSet.add(sourceStr);
        const updatedSettings = {
          ...prev.settings,
          handledRolloverMonths: [...handledSet].join(','),
        };
        if (mode === 'dismiss') return { ...prev, settings: updatedSettings };
        if (mode === 'goal' && goalId) {
          const mov: GoalLedgerItem = {
            id: generateId('gl-'),
            goalId,
            valorCents: surplusCents,
            dataIso: todayIso(),
            observacao: `Sobra de ${formatRolloverLabel(sourceYm)}`,
          };
          return { ...prev, settings: updatedSettings, goalLedger: [...prev.goalLedger, mov] };
        }
        const tx: TransactionItem = {
          id: rolloverTransactionId(sourceYm),
          tipo: 'INCOME',
          nome: `Sobra de ${formatRolloverLabel(sourceYm)}`,
          valorCents: surplusCents,
          categoria: 'Renda Extra',
          dataIso: ymAtDay(targetYm, 1),
          formaPagamento: 'Pix',
          status: 'PAID',
          faturaYm: '',
          faturaDia: 0,
          installmentGroupId: '',
          cardId: '',
          observacao: 'Saldo realizado transferido do mês anterior',
          creditEntryType: 'PURCHASE',
          originInvoiceYm: '',
        };
        return { ...prev, settings: updatedSettings, transactions: [...prev.transactions, tx] };
      });
      showToast(
        mode === 'dismiss'
          ? 'Aviso de virada dispensado.'
          : mode === 'goal'
          ? 'Sobra guardada na meta!'
          : 'Sobra transferida para este mês!',
      );
    },
    [commit, showToast],
  );

  const exportBackup = useCallback(() => {
    const hoje = todayIso();
    const json = exportBackupJson(stateRef.current, hoje);
    commit((prev) => ({
      ...prev,
      settings: { ...prev.settings, lastBackupIso: hoje, backupReminderSnoozedUntilIso: '' },
    }));
    downloadTextFile(json, `norte-financeiro-backup-${hoje}.json`, 'application/json;charset=utf-8');
    showToast('Backup .json exportado! Compatível com o app Android.');
  }, [commit, showToast]);

  const restoreBackup = useCallback(
    async (rawJson: string): Promise<{ ok: boolean; error?: string }> => {
      const parsed = parseAndValidateBackupJson(rawJson);
      if (!parsed.state) {
        return { ok: false, error: parsed.error ?? 'Backup inválido.' };
      }
      const prevJson = exportBackupJson(stateRef.current);
      await saveSafetySnapshot(prevJson, 'Antes de restaurar backup');
      setHasSafetySnapshot(true);

      const nextState = { ...parsed.state, isLoading: false };
      setCustomCategoriesSnapshot(nextState.customCategories);
      await savePersistedStateJson(exportBackupJson(nextState));
      setState(nextState);
      showToast('Backup restaurado com sucesso!');
      return { ok: true };
    },
    [showToast],
  );

  const restoreLastSnapshot = useCallback(async (): Promise<boolean> => {
    const snaps = await listSafetySnapshots();
    if (snaps.length === 0) return false;
    const parsed = parseAndValidateBackupJson(snaps[0].json);
    if (!parsed.state) return false;
    const nextState = { ...parsed.state, isLoading: false };
    setCustomCategoriesSnapshot(nextState.customCategories);
    await savePersistedStateJson(exportBackupJson(nextState));
    setState(nextState);
    showToast('Snapshot de segurança restaurado!');
    return true;
  }, [showToast]);

  const exportCsv = useCallback(
    (ym: YearMonth) => {
      const csv = buildMonthCsv(ym, stateRef.current);
      downloadTextFile(csv, `norte-financeiro-${formatYm(ym)}.csv`, 'text/csv;charset=utf-8');
      showToast(`Planilha CSV de ${formatMesExtenso(ym)} exportada!`);
    },
    [showToast],
  );

  const resetAllData = useCallback(async () => {
    await saveSafetySnapshot(exportBackupJson(stateRef.current), 'Antes de limpar dados');
    setHasSafetySnapshot(true);
    const fresh = createEmptyState(false);
    setCustomCategoriesSnapshot([]);
    await savePersistedStateJson(exportBackupJson(fresh));
    setState(fresh);
    showToast('Todos os dados foram apagados.');
  }, [showToast]);

  const value = useMemo<FinanceContextValue>(
    () => ({
      state,
      resolvedTheme,
      toast,
      dismissToast,
      showToast,
      hasSafetySnapshot,
      pinConfig,
      isLocked,
      unlockWithPin,
      setAppPin,
      removeAppPin,
      completeOnboarding,
      updateSettings,
      setThemeMode,
      toggleOcultarSaldos,
      saveBudgetAllocation,
      upsertTransaction,
      toggleTransactionStatus,
      deleteTransaction,
      lancarSalarioPadrao,
      adjustBalance,
      upsertFixedBill,
      deleteFixedBill,
      toggleFixedBillPaid,
      advanceFixedBill,
      upsertFixedIncome,
      deleteFixedIncome,
      toggleFixedIncomeReceived,
      upsertCreditCard,
      archiveCreditCard,
      deleteCreditCard,
      upsertCustomCategory,
      deleteCustomCategory,
      payInvoiceFull,
      payInvoicePartial,
      payInvoiceAdvance,
      reopenInvoice,
      registerCreditRefund,
      anticipateInstallments,
      upsertGoal,
      deleteGoal,
      addGoalMovement,
      deleteGoalMovement,
      handleMonthRollover,
      exportBackup,
      restoreBackup,
      restoreLastSnapshot,
      exportCsv,
      resetAllData,
    }),
    [
      state, resolvedTheme, toast, dismissToast, showToast, hasSafetySnapshot, pinConfig, isLocked,
      unlockWithPin, setAppPin, removeAppPin, completeOnboarding, updateSettings, setThemeMode,
      toggleOcultarSaldos, saveBudgetAllocation, upsertTransaction, toggleTransactionStatus,
      deleteTransaction, lancarSalarioPadrao, adjustBalance, upsertFixedBill, deleteFixedBill,
      toggleFixedBillPaid, advanceFixedBill, upsertFixedIncome, deleteFixedIncome,
      toggleFixedIncomeReceived, upsertCreditCard, archiveCreditCard, deleteCreditCard,
      upsertCustomCategory, deleteCustomCategory, payInvoiceFull, payInvoicePartial,
      payInvoiceAdvance, reopenInvoice, registerCreditRefund, anticipateInstallments,
      upsertGoal, deleteGoal, addGoalMovement, deleteGoalMovement, handleMonthRollover,
      exportBackup, restoreBackup, restoreLastSnapshot, exportCsv, resetAllData,
    ],
  );

  return <FinanceContext.Provider value={value}>{children}</FinanceContext.Provider>;
}

export function useFinance(): FinanceContextValue {
  const ctx = useContext(FinanceContext);
  if (!ctx) throw new Error('useFinance deve ser usado dentro de FinanceProvider');
  return ctx;
}
