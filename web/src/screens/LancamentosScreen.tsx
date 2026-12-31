import { useEffect, useMemo, useState } from 'react';
import {
  Check,
  Edit3,
  FastForward,
  Plus,
  Search,
  Trash2,
  Wallet,
} from 'lucide-react';
import { CategoryBadge } from '../components/CategoryIcon';
import { CentsInput } from '../components/CentsInput';
import { ModalDialog } from '../components/ModalDialog';
import { activeFixedBillsOf, activeFixedIncomesOf } from '../domain/budget';
import {
  categoryKeyOf,
  getExpenseCategories,
  INCOME_CATEGORIES,
  PAYMENT_METHODS,
  suggestCategory,
} from '../domain/categories';
import {
  activeCreditCardsOf,
  calcularFaturaSugerida,
  calcularPlanoParcelamento,
  defaultPaymentStatusFor,
  previewCreditPurchaseImpact,
  resolveCreditCardFor,
  suggestFrequentTemplates,
} from '../domain/creditCard';
import {
  currentYm,
  formatDateBr,
  formatMesExtenso,
  formatYm,
  generateId,
  parseYm,
  todayIso,
  ymEquals,
  type YearMonth,
} from '../domain/date';
import { formatBrlCents } from '../domain/money';
import {
  effectiveYearMonth,
  isCreditPaymentMethod,
  isTxCredit,
  type FixedBill,
  type FixedIncome,
  type PaymentStatus,
  type TransactionItem,
  type TransactionType,
} from '../domain/models';
import { useFinance } from '../store/FinanceContext';

export function LancamentoModal({
  open,
  onClose,
  initialType,
  editingTx,
  defaultPaymentMethod,
  defaultCardId,
}: {
  open: boolean;
  onClose: () => void;
  initialType: TransactionType;
  editingTx: TransactionItem | null;
  defaultPaymentMethod?: string;
  defaultCardId?: string;
}) {
  const { state, upsertTransaction, deleteTransaction } = useFinance();
  const ocultar = state.settings.ocultarSaldos;
  const activeCards = useMemo(() => activeCreditCardsOf(state), [state]);
  const hoje = todayIso();

  const [tipo, setTipo] = useState<TransactionType>(initialType);
  const [nome, setNome] = useState('');
  const [valorCents, setValorCents] = useState(0);
  const [categoria, setCategoria] = useState('Alimentação');
  const [catTouched, setCatTouched] = useState(false);
  const [dataIso, setDataIso] = useState(hoje);
  const [formaPagamento, setFormaPagamento] = useState('Pix');
  const [status, setStatus] = useState<PaymentStatus>('PAID');
  const [cardId, setCardId] = useState('');
  const [parcelas, setParcelas] = useState(1);
  const [manualFaturaYm, setManualFaturaYm] = useState('');
  const [observacao, setObservacao] = useState('');
  const [error, setError] = useState('');

  useEffect(() => {
    if (!open) return;
    setError('');
    if (editingTx) {
      setTipo(editingTx.tipo);
      setNome(editingTx.nome);
      setValorCents(editingTx.valorCents);
      setCategoria(editingTx.categoria);
      setCatTouched(true);
      setDataIso(editingTx.dataIso);
      setFormaPagamento(editingTx.formaPagamento);
      setStatus(editingTx.status);
      setCardId(editingTx.cardId);
      setParcelas(1);
      setManualFaturaYm(editingTx.faturaYm);
      setObservacao(editingTx.observacao);
    } else {
      const pay = initialType === 'INCOME' ? 'Pix' : defaultPaymentMethod ?? 'Pix';
      setTipo(initialType);
      setNome('');
      setValorCents(0);
      setCategoria(initialType === 'INCOME' ? 'Salário' : 'Alimentação');
      setCatTouched(false);
      setDataIso(hoje);
      setFormaPagamento(pay);
      setStatus(defaultPaymentStatusFor(initialType, pay));
      setCardId(defaultCardId ?? activeCards.find((c) => c.isDefault)?.id ?? activeCards[0]?.id ?? '');
      setParcelas(1);
      setManualFaturaYm('');
      setObservacao('');
    }
  }, [open, editingTx, initialType, defaultPaymentMethod, defaultCardId, activeCards, hoje]);

  const templates = useMemo(
    () => (editingTx ? [] : suggestFrequentTemplates(state.transactions, tipo, 5)),
    [state.transactions, tipo, editingTx],
  );

  const isCredit = tipo === 'EXPENSE' && isCreditPaymentMethod(formaPagamento);
  const selectedCard = useMemo(() => resolveCreditCardFor(cardId, state), [cardId, state]);
  const suggestedYm = useMemo(
    () => calcularFaturaSugerida(dataIso, selectedCard.diaFechamento, selectedCard.diaVencimento),
    [dataIso, selectedCard],
  );
  const targetYm = useMemo(() => parseYm(manualFaturaYm) ?? suggestedYm, [manualFaturaYm, suggestedYm]);

  const preview = useMemo(() => {
    if (!isCredit) return null;
    return previewCreditPurchaseImpact({
      state,
      card: selectedCard,
      purchaseDateIso: dataIso,
      targetYm,
      totalPurchaseCents: valorCents,
      installmentsCount: editingTx ? 1 : parcelas,
      draftStatus: status,
      editingItem: editingTx,
      todayIsoStr: hoje,
    });
  }, [isCredit, state, selectedCard, dataIso, targetYm, valorCents, editingTx, parcelas, status, hoje]);

  const handleSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    if (!nome.trim()) {
      setError('Informe uma descrição.');
      return;
    }
    if (valorCents <= 0) {
      setError('Informe um valor maior que R$ 0,00.');
      return;
    }
    upsertTransaction({
      id: editingTx?.id,
      tipo,
      nome: nome.trim(),
      valorCents,
      categoria,
      dataIso,
      formaPagamento,
      status,
      faturaYm: isCredit ? formatYm(targetYm) : '',
      faturaDia: isCredit ? selectedCard.diaVencimento : 0,
      cardId: isCredit ? (state.creditCards.some((c) => c.id === selectedCard.id) ? selectedCard.id : '') : '',
      observacao,
      parcelas: editingTx ? 1 : parcelas,
    });
    onClose();
  };

  return (
    <ModalDialog open={open} onClose={onClose} title={editingTx ? 'Editar lançamento' : 'Novo lançamento'}>
      <form className="col" style={{ gap: '0.85rem' }} onSubmit={handleSubmit}>
        <div className="segmented" role="group" aria-label="Tipo de lançamento">
          <button
            type="button"
            className={tipo === 'EXPENSE' ? 'active' : ''}
            onClick={() => {
              setTipo('EXPENSE');
              setCategoria('Alimentação');
              setCatTouched(false);
              setStatus(defaultPaymentStatusFor('EXPENSE', formaPagamento));
            }}
          >
            Despesa
          </button>
          <button
            type="button"
            className={tipo === 'INCOME' ? 'active' : ''}
            onClick={() => {
              setTipo('INCOME');
              setCategoria('Salário');
              setFormaPagamento('Pix');
              setStatus('PAID');
            }}
          >
            Receita
          </button>
        </div>

        {templates.length > 0 ? (
          <div className="chips-row" aria-label="Atalhos frequentes">
            {templates.map((tpl) => (
              <button
                key={tpl.nome}
                type="button"
                className="chip"
                onClick={() => {
                  setNome(tpl.nome);
                  setCategoria(tpl.categoria);
                  setCatTouched(true);
                  setFormaPagamento(tpl.formaPagamento);
                  setStatus(defaultPaymentStatusFor(tipo, tpl.formaPagamento));
                  if (tpl.cardId) setCardId(tpl.cardId);
                }}
              >
                {tpl.nome}
              </button>
            ))}
          </div>
        ) : null}

        <div className="form-field">
          <label htmlFor="tx-nome">Descrição *</label>
          <input
            id="tx-nome"
            className="input"
            placeholder={tipo === 'INCOME' ? 'Ex.: Salário, Freelance' : 'Ex.: Supermercado, Uber'}
            value={nome}
            autoFocus={!editingTx}
            onChange={(e) => {
              const val = e.target.value;
              setNome(val);
              if (!catTouched && tipo === 'EXPENSE') {
                const sug = suggestCategory(val);
                if (sug) setCategoria(sug);
              }
            }}
          />
        </div>

        <div className="form-grid-2">
          <CentsInput label="Valor" valueCents={valorCents} onChangeCents={setValorCents} required />
          <div className="form-field">
            <label htmlFor="tx-data">Data</label>
            <input id="tx-data" type="date" className="input" value={dataIso} onChange={(e) => setDataIso(e.target.value)} />
          </div>
        </div>

        <div className="form-grid-2">
          <div className="form-field">
            <label htmlFor="tx-cat">Categoria</label>
            <select
              id="tx-cat"
              className="input"
              value={categoria}
              onChange={(e) => {
                setCategoria(e.target.value);
                setCatTouched(true);
              }}
            >
              {(tipo === 'INCOME' ? INCOME_CATEGORIES : getExpenseCategories(state.customCategories)).map((c) => (
                <option key={c} value={c}>{c}</option>
              ))}
            </select>
          </div>
          <div className="form-field">
            <label htmlFor="tx-pay">Forma</label>
            <select
              id="tx-pay"
              className="input"
              value={formaPagamento}
              onChange={(e) => {
                const val = e.target.value;
                setFormaPagamento(val);
                if (!editingTx) setStatus(defaultPaymentStatusFor(tipo, val));
              }}
            >
              {(tipo === 'INCOME' ? ['Pix', 'Débito', 'Dinheiro'] : PAYMENT_METHODS).map((m) => (
                <option key={m} value={m}>{m}</option>
              ))}
            </select>
          </div>
        </div>

        {isCredit ? (
          <div className="card-subtle col" style={{ gap: '0.65rem' }}>
            {activeCards.length > 0 ? (
              <div className="form-field">
                <label htmlFor="tx-card">Cartão</label>
                <select id="tx-card" className="input" value={cardId || selectedCard.id} onChange={(e) => setCardId(e.target.value)}>
                  {activeCards.map((c) => (
                    <option key={c.id} value={c.id}>{c.nome} (fecha {c.diaFechamento} · vence {c.diaVencimento})</option>
                  ))}
                </select>
              </div>
            ) : null}

            <div className="form-grid-2">
              {!editingTx ? (
                <div className="form-field">
                  <label htmlFor="tx-parc">Parcelas</label>
                  <select id="tx-parc" className="input" value={parcelas} onChange={(e) => setParcelas(Number(e.target.value))}>
                    {Array.from({ length: 48 }, (_, i) => i + 1).map((n) => (
                      <option key={n} value={n}>
                        {n === 1 ? 'À vista (1x)' : `${n}x`}
                      </option>
                    ))}
                  </select>
                </div>
              ) : null}
              <div className="form-field">
                <label htmlFor="tx-fatura">1ª fatura</label>
                <input
                  id="tx-fatura"
                  type="month"
                  className="input"
                  value={formatYm(targetYm)}
                  onChange={(e) => setManualFaturaYm(e.target.value)}
                />
              </div>
            </div>

            {preview ? (
              <div className={`alert-box ${preview.exceedsLimitAfter ? 'alert-danger' : preview.cycleWarning !== 'NONE' ? 'alert-warn' : 'alert-info'}`}>
                <div className="col" style={{ gap: 2, fontSize: '0.8rem' }}>
                  <strong>
                    Vai cair em: {formatMesExtenso(preview.targetYm)} (venc. {formatDateBr(preview.dueDateIso)})
                  </strong>
                  {!editingTx && parcelas > 1 && valorCents > 0 ? (
                    <span>
                      {parcelas}x de{' '}
                      <strong className="tnum">
                        {formatBrlCents(calcularPlanoParcelamento(valorCents, parcelas).baseValorCents, ocultar)}
                      </strong>{' '}
                      (até {formatMesExtenso(preview.lastInvoiceYm)})
                    </span>
                  ) : null}
                  {preview.hasLimitConfigured ? (
                    <span>
                      Limite após compra:{' '}
                      <strong className="tnum">{formatBrlCents(preview.availableLimitAfterCents, ocultar)}</strong>{' '}
                      {preview.exceedsLimitAfter ? '(ULTRAPASSA O LIMITE)' : 'disponível'}
                    </span>
                  ) : null}
                  {preview.cycleWarning === 'ALREADY_PAID' ? <span>Atenção: essa fatura já está marcada como paga.</span> : null}
                  {preview.cycleWarning === 'CLOSED_CURRENT' ? <span>Atenção: essa fatura já fechou.</span> : null}
                </div>
              </div>
            ) : null}
          </div>
        ) : null}

        <div className="form-field">
          <label htmlFor="tx-obs">Observação (opcional)</label>
          <textarea id="tx-obs" className="input" value={observacao} onChange={(e) => setObservacao(e.target.value)} />
        </div>

        <label className="toggle-row card-subtle">
          <span style={{ fontSize: '0.86rem', fontWeight: 500 }}>
            {tipo === 'INCOME' ? 'Já recebido' : isCredit ? 'Fatura já paga' : 'Já pago'}
          </span>
          <input
            type="checkbox"
            checked={status === 'PAID'}
            onChange={(e) => setStatus(e.target.checked ? 'PAID' : 'PENDING')}
          />
        </label>

        {error ? <div className="input-error" role="alert">{error}</div> : null}

        <div className="row wrap" style={{ gap: '0.5rem', justifyContent: editingTx ? 'space-between' : 'flex-end' }}>
          {editingTx ? (
            editingTx.installmentGroupId ? (
              <div className="row wrap" style={{ gap: '0.4rem' }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => {
                    deleteTransaction(editingTx, false);
                    onClose();
                  }}
                >
                  <Trash2 size={14} aria-hidden="true" /> Excluir só esta
                </button>
                <button
                  type="button"
                  className="btn btn-danger btn-sm"
                  onClick={() => {
                    deleteTransaction(editingTx, true);
                    onClose();
                  }}
                >
                  <Trash2 size={14} aria-hidden="true" /> Excluir todas
                </button>
              </div>
            ) : (
              <button
                type="button"
                className="btn btn-danger btn-sm"
                onClick={() => {
                  deleteTransaction(editingTx, false);
                  onClose();
                }}
              >
                <Trash2 size={15} aria-hidden="true" /> Excluir
              </button>
            )
          ) : null}
          <div className="row" style={{ gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={onClose}>Cancelar</button>
            <button type="submit" className="btn btn-primary">{editingTx ? 'Salvar' : 'Adicionar'}</button>
          </div>
        </div>
      </form>
    </ModalDialog>
  );
}

interface LancamentosScreenProps {
  mesAtual: YearMonth;
  subTab: number;
  onSubTabChange: (idx: number) => void;
  onEditTx: (tx: TransactionItem) => void;
  onOpenNewTx: (tipo: TransactionType) => void;
}

const SUB_TABS = ['Fixas', 'Diárias', 'Crédito', 'Receitas', 'Todos'];

export function LancamentosScreen({ mesAtual, subTab, onSubTabChange, onEditTx, onOpenNewTx }: LancamentosScreenProps) {
  const {
    state,
    toggleFixedBillPaid,
    upsertFixedBill,
    deleteFixedBill,
    advanceFixedBill,
    upsertFixedIncome,
    deleteFixedIncome,
    toggleFixedIncomeReceived,
    toggleTransactionStatus,
    deleteTransaction,
    lancarSalarioPadrao,
  } = useFinance();
  const ocultar = state.settings.ocultarSaldos;
  const ymStr = formatYm(mesAtual);
  const activeCards = useMemo(() => activeCreditCardsOf(state), [state]);

  const [query, setQuery] = useState('');
  const [statusFilter, setStatusFilter] = useState<0 | 1 | 2>(0); // 0=Todos, 1=Pendentes, 2=Pagos
  const [categoryFilter, setCategoryFilter] = useState('');
  const [editingBill, setEditingBill] = useState<FixedBill | null>(null);
  const [showBillModal, setShowBillModal] = useState(false);
  const [editingIncome, setEditingIncome] = useState<FixedIncome | null>(null);
  const [showIncomeModal, setShowIncomeModal] = useState(false);

  const [bNome, setBNome] = useState('');
  const [bValor, setBValor] = useState(0);
  const [bDia, setBDia] = useState(10);
  const [bCat, setBCat] = useState('Moradia');
  const [bForma, setBForma] = useState('Pix');
  const [bCardId, setBCardId] = useState('');
  const [bInicio, setBInicio] = useState(ymStr);
  const [bFim, setBFim] = useState('');

  const [iNome, setINome] = useState('');
  const [iValor, setIValor] = useState(0);
  const [iDia, setIDia] = useState(1);
  const [iCat, setICat] = useState('Salário');

  const openBillModal = (bill: FixedBill | null) => {
    setEditingBill(bill);
    setBNome(bill?.nome ?? '');
    setBValor(bill?.valorCents ?? 0);
    setBDia(bill?.diaVencimento ?? 10);
    setBCat(bill?.categoria ?? 'Moradia');
    setBForma(bill?.formaPagamento ?? 'Pix');
    setBCardId(bill?.cardId ?? activeCards[0]?.id ?? '');
    setBInicio(bill?.inicioYm ?? ymStr);
    setBFim(bill?.fimYm ?? '');
    setShowBillModal(true);
  };

  const openIncomeModal = (inc: FixedIncome | null) => {
    setEditingIncome(inc);
    setINome(inc?.nome ?? '');
    setIValor(inc?.valorCents ?? 0);
    setIDia(inc?.diaRecebimento ?? 1);
    setICat(inc?.categoria ?? 'Salário');
    setShowIncomeModal(true);
  };

  const q = query.trim().toLowerCase();
  const txsDoMes = useMemo(
    () => state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), mesAtual)),
    [state.transactions, mesAtual],
  );

  const hojeYm = currentYm();
  const activeFixedBills = useMemo(
    () => activeFixedBillsOf(mesAtual, state, txsDoMes, hojeYm),
    [mesAtual, state, txsDoMes, hojeYm],
  );
  const activeFixedIncomes = useMemo(
    () => activeFixedIncomesOf(mesAtual, state, txsDoMes, hojeYm),
    [mesAtual, state, txsDoMes, hojeYm],
  );

  const categoryOptions = useMemo(() => {
    const exp = getExpenseCategories(state.customCategories);
    if (subTab === 3) return INCOME_CATEGORIES;
    if (subTab === 4) return Array.from(new Set([...exp, ...INCOME_CATEGORIES]));
    return exp;
  }, [state.customCategories, subTab]);

  const filteredBills = useMemo(() => {
    const paidSet = new Set(state.paidFixedKeys);
    return activeFixedBills
      .filter((b) => {
        const isPaid = paidSet.has(`${ymStr}|${b.id}`);
        if (statusFilter === 1 && isPaid) return false;
        if (statusFilter === 2 && !isPaid) return false;
        if (categoryFilter && b.categoria.toLowerCase() !== categoryFilter.toLowerCase()) return false;
        if (q && !`${b.nome} ${b.categoria} ${b.formaPagamento}`.toLowerCase().includes(q)) return false;
        return true;
      })
      .sort((a, b) => a.diaVencimento - b.diaVencimento);
  }, [activeFixedBills, state.paidFixedKeys, ymStr, statusFilter, categoryFilter, q]);

  const filteredFixedIncomes = useMemo(() => {
    const recSet = new Set(state.receivedFixedIncomeKeys);
    return activeFixedIncomes
      .filter((inc) => {
        const isRec = recSet.has(`${ymStr}|${inc.id}`);
        if (statusFilter === 1 && isRec) return false;
        if (statusFilter === 2 && !isRec) return false;
        if (categoryFilter && inc.categoria.toLowerCase() !== categoryFilter.toLowerCase()) return false;
        if (q && !`${inc.nome} ${inc.categoria} ${inc.formaRecebimento}`.toLowerCase().includes(q)) return false;
        return true;
      })
      .sort((a, b) => a.diaRecebimento - b.diaRecebimento);
  }, [activeFixedIncomes, state.receivedFixedIncomeKeys, ymStr, statusFilter, categoryFilter, q]);

  const filteredTxs = useMemo(() => {
    return txsDoMes
      .filter((t) => {
        if (subTab === 1 && (t.tipo !== 'EXPENSE' || isTxCredit(t))) return false;
        if (subTab === 2 && (t.tipo !== 'EXPENSE' || !isTxCredit(t))) return false;
        if (subTab === 3 && t.tipo !== 'INCOME') return false;
        if (statusFilter === 1 && t.status === 'PAID') return false;
        if (statusFilter === 2 && t.status === 'PENDING') return false;
        if (categoryFilter && t.categoria.toLowerCase() !== categoryFilter.toLowerCase()) return false;
        if (q && !`${t.nome} ${t.categoria} ${t.formaPagamento}`.toLowerCase().includes(q)) return false;
        return true;
      })
      .sort((a, b) => b.dataIso.localeCompare(a.dataIso));
  }, [txsDoMes, subTab, statusFilter, categoryFilter, q]);

  return (
    <div className="col" style={{ gap: '0.85rem' }}>
      <div className="chips-row" role="tablist" aria-label="Categorias de lançamentos">
        {SUB_TABS.map((label, idx) => (
          <button
            key={label}
            type="button"
            role="tab"
            aria-selected={subTab === idx}
            className={`chip ${subTab === idx ? 'active' : ''}`}
            onClick={() => onSubTabChange(idx)}
          >
            {label}
          </button>
        ))}
      </div>

      <search>
        <div className="col" style={{ gap: '0.55rem' }}>
          <div style={{ position: 'relative' }}>
            <Search
              size={16}
              aria-hidden="true"
              style={{ position: 'absolute', left: '0.85rem', top: '50%', transform: 'translateY(-50%)', color: 'var(--tx2)' }}
            />
            <input
              type="search"
              className="input"
              style={{ paddingLeft: '2.4rem' }}
              placeholder="Buscar lançamento ou categoria…"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </div>
          <div className="segmented">
            {(['Todos', 'Pendentes', 'Pagos'] as const).map((lbl, idx) => (
              <button key={lbl} type="button" className={statusFilter === idx ? 'active' : ''} onClick={() => setStatusFilter(idx as 0 | 1 | 2)}>
                {lbl}
              </button>
            ))}
          </div>
          <div className="form-field">
            <label htmlFor="lanc-cat-filter" className="visually-hidden">Filtrar por categoria</label>
            <select
              id="lanc-cat-filter"
              className="input"
              style={{ minBlockSize: 40, fontSize: '0.88rem' }}
              value={categoryFilter}
              onChange={(e) => setCategoryFilter(e.target.value)}
            >
              <option value="">Todas as categorias</option>
              {categoryOptions.map((cat) => (
                <option key={cat} value={cat}>{cat}</option>
              ))}
            </select>
          </div>
        </div>
      </search>

      {subTab === 0 ? (
        <section className="card col" style={{ gap: '0.75rem' }}>
          <div className="section-head" style={{ marginBottom: 0 }}>
            <h2 className="section-title">Contas fixas ({filteredBills.length})</h2>
            <button type="button" className="btn btn-tonal btn-sm" onClick={() => openBillModal(null)}>
              <Plus size={14} aria-hidden="true" /> Nova fixa
            </button>
          </div>
          {filteredBills.length === 0 ? (
            <div className="empty-state">Nenhuma conta fixa encontrada.</div>
          ) : (
            <div>
              {filteredBills.map((bill) => {
                const isPaid = state.paidFixedKeys.includes(`${ymStr}|${bill.id}`);
                return (
                  <div key={bill.id} className="list-row">
                    <button
                      type="button"
                      aria-label={isPaid ? `Desmarcar ${bill.nome}` : `Marcar ${bill.nome} como paga`}
                      onClick={() => toggleFixedBillPaid(mesAtual, bill.id)}
                      style={{
                        width: 28,
                        height: 28,
                        borderRadius: 9,
                        border: `2px solid ${isPaid ? 'var(--receita)' : 'var(--ctl)'}`,
                        background: isPaid ? 'var(--receita)' : 'transparent',
                        color: '#fff',
                        display: 'inline-flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        cursor: 'pointer',
                        flexShrink: 0,
                      }}
                    >
                      {isPaid ? <Check size={16} aria-hidden="true" /> : null}
                    </button>
                    <div className="list-row-body">
                      <div className="list-row-title">{bill.nome}</div>
                      <div className="list-row-meta">
                        {bill.categoria} · Dia {bill.diaVencimento} · {bill.formaPagamento}
                      </div>
                    </div>
                    <span className="list-row-amount tnum">{formatBrlCents(bill.valorCents, ocultar)}</span>
                    <button type="button" className="icon-btn" aria-label={`Adiantar ${bill.nome}`} onClick={() => advanceFixedBill(mesAtual, bill)}>
                      <FastForward size={16} aria-hidden="true" />
                    </button>
                    <button type="button" className="icon-btn" aria-label={`Editar ${bill.nome}`} onClick={() => openBillModal(bill)}>
                      <Edit3 size={16} aria-hidden="true" />
                    </button>
                  </div>
                );
              })}
            </div>
          )}
        </section>
      ) : null}

      {subTab === 3 ? (
        <div className="row wrap" style={{ gap: '0.5rem' }}>
          <button type="button" className="btn btn-tonal btn-sm" onClick={() => lancarSalarioPadrao(mesAtual)}>
            <Wallet size={15} aria-hidden="true" /> Lançar salário padrão
          </button>
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => openIncomeModal(null)}>
            <Plus size={15} aria-hidden="true" /> Receita fixa
          </button>
        </div>
      ) : null}

      {subTab === 3 && filteredFixedIncomes.length > 0 ? (
        <section className="card">
          <div className="section-head">
            <h2 className="section-title">Receitas recorrentes ({filteredFixedIncomes.length})</h2>
          </div>
          {filteredFixedIncomes.map((inc) => {
            const isRec = state.receivedFixedIncomeKeys.includes(`${ymStr}|${inc.id}`);
            return (
              <div key={inc.id} className="list-row">
                <button
                  type="button"
                  aria-label={isRec ? `Desmarcar ${inc.nome}` : `Marcar ${inc.nome} recebida`}
                  onClick={() => toggleFixedIncomeReceived(mesAtual, inc.id)}
                  style={{
                    width: 28,
                    height: 28,
                    borderRadius: 9,
                    border: `2px solid ${isRec ? 'var(--receita)' : 'var(--ctl)'}`,
                    background: isRec ? 'var(--receita)' : 'transparent',
                    color: '#fff',
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    cursor: 'pointer',
                  }}
                >
                  {isRec ? <Check size={16} aria-hidden="true" /> : null}
                </button>
                <div className="list-row-body">
                  <div className="list-row-title">{inc.nome}</div>
                  <div className="list-row-meta">{inc.categoria} · Dia {inc.diaRecebimento}</div>
                </div>
                <span className="list-row-amount tnum text-receita">+{formatBrlCents(inc.valorCents, ocultar)}</span>
                <button type="button" className="icon-btn" aria-label={`Editar ${inc.nome}`} onClick={() => openIncomeModal(inc)}>
                  <Edit3 size={16} aria-hidden="true" />
                </button>
              </div>
            );
          })}
        </section>
      ) : null}

      {subTab !== 0 ? (
        <section className="card">
          <div className="section-head">
            <h2 className="section-title">
              {SUB_TABS[subTab]} ({filteredTxs.length})
            </h2>
            <button type="button" className="btn btn-tonal btn-sm" onClick={() => onOpenNewTx(subTab === 3 ? 'INCOME' : 'EXPENSE')}>
              <Plus size={14} aria-hidden="true" /> Novo
            </button>
          </div>
          {filteredTxs.length === 0 ? (
            <div className="empty-state">Nenhum lançamento encontrado.</div>
          ) : (
            <div>
              {filteredTxs.map((tx) => {
                const isInc = tx.tipo === 'INCOME';
                const isNegCredit = isTxCredit(tx) && (tx.creditEntryType === 'REFUND' || tx.creditEntryType === 'ADVANCE');
                const key = isInc ? 'receita' : categoryKeyOf(tx.categoria);
                return (
                  <div key={tx.id} className="list-row">
                    <CategoryBadge categoryKey={key} />
                    <div className="list-row-body" style={{ cursor: 'pointer' }} onClick={() => onEditTx(tx)}>
                      <div className="list-row-title">{tx.nome}</div>
                      <div className="list-row-meta">
                        {tx.categoria} · {tx.formaPagamento} · {formatDateBr(tx.dataIso)}
                        {tx.status === 'PENDING' ? ' · Pendente' : ''}
                      </div>
                    </div>
                    <span className={`list-row-amount tnum ${isInc || isNegCredit ? 'text-receita' : ''}`}>
                      {isInc || isNegCredit ? '+' : '-'}{formatBrlCents(tx.valorCents, ocultar)}
                    </span>
                    <button
                      type="button"
                      className="icon-btn"
                      aria-label={tx.status === 'PAID' ? `Marcar ${tx.nome} como pendente` : `Marcar ${tx.nome} como pago`}
                      onClick={() => toggleTransactionStatus(tx)}
                    >
                      <Check size={16} aria-hidden="true" color={tx.status === 'PAID' ? 'var(--receita)' : 'var(--ctl)'} />
                    </button>
                    <button type="button" className="icon-btn" aria-label={`Excluir ${tx.nome}`} onClick={() => deleteTransaction(tx)}>
                      <Trash2 size={15} aria-hidden="true" />
                    </button>
                  </div>
                );
              })}
            </div>
          )}
        </section>
      ) : null}

      {/* Modal Conta Fixa */}
      <ModalDialog open={showBillModal} onClose={() => setShowBillModal(false)} title={editingBill ? 'Editar conta fixa' : 'Nova conta fixa'}>
        <form
          className="col"
          style={{ gap: '0.8rem' }}
          onSubmit={(e) => {
            e.preventDefault();
            if (!bNome.trim() || bValor <= 0) return;
            upsertFixedBill({
              id: editingBill?.id ?? generateId('fix-'),
              nome: bNome.trim(),
              categoria: bCat,
              valorCents: bValor,
              diaVencimento: Math.max(1, Math.min(31, bDia)),
              formaPagamento: bForma,
              inicioYm: bInicio,
              fimYm: bFim,
              cardId: isCreditPaymentMethod(bForma) ? bCardId : '',
            });
            setShowBillModal(false);
          }}
        >
          <div className="form-field">
            <label htmlFor="fb-nome">Nome *</label>
            <input id="fb-nome" className="input" value={bNome} onChange={(e) => setBNome(e.target.value)} required />
          </div>
          <div className="form-grid-2">
            <CentsInput label="Valor" valueCents={bValor} onChangeCents={setBValor} required />
            <div className="form-field">
              <label htmlFor="fb-dia">Dia venc.</label>
              <input id="fb-dia" type="number" min={1} max={31} className="input tnum" value={bDia} onChange={(e) => setBDia(Number(e.target.value) || 1)} />
            </div>
          </div>
          <div className="form-grid-2">
            <div className="form-field">
              <label htmlFor="fb-cat">Categoria</label>
              <select id="fb-cat" className="input" value={bCat} onChange={(e) => setBCat(e.target.value)}>
                {getExpenseCategories(state.customCategories).map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            </div>
            <div className="form-field">
              <label htmlFor="fb-pay">Forma</label>
              <select id="fb-pay" className="input" value={bForma} onChange={(e) => setBForma(e.target.value)}>
                {PAYMENT_METHODS.map((m) => <option key={m} value={m}>{m}</option>)}
              </select>
            </div>
          </div>
          {isCreditPaymentMethod(bForma) && activeCards.length > 0 ? (
            <div className="form-field">
              <label htmlFor="fb-card">Cartão</label>
              <select id="fb-card" className="input" value={bCardId} onChange={(e) => setBCardId(e.target.value)}>
                {activeCards.map((c) => <option key={c.id} value={c.id}>{c.nome}</option>)}
              </select>
            </div>
          ) : null}
          <div className="form-grid-2">
            <div className="form-field">
              <label htmlFor="fb-ini">Início (opcional)</label>
              <input id="fb-ini" type="month" className="input" value={bInicio} onChange={(e) => setBInicio(e.target.value)} />
            </div>
            <div className="form-field">
              <label htmlFor="fb-fim">Fim (opcional)</label>
              <input id="fb-fim" type="month" className="input" value={bFim} onChange={(e) => setBFim(e.target.value)} />
            </div>
          </div>
          <div className="row" style={{ justifyContent: editingBill ? 'space-between' : 'flex-end', gap: '0.5rem' }}>
            {editingBill ? (
              <button
                type="button"
                className="btn btn-danger btn-sm"
                onClick={() => {
                  deleteFixedBill(editingBill);
                  setShowBillModal(false);
                }}
              >
                <Trash2 size={15} aria-hidden="true" /> Excluir
              </button>
            ) : null}
            <div className="row" style={{ gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setShowBillModal(false)}>Cancelar</button>
              <button type="submit" className="btn btn-primary">Salvar</button>
            </div>
          </div>
        </form>
      </ModalDialog>

      {/* Modal Receita Fixa */}
      <ModalDialog open={showIncomeModal} onClose={() => setShowIncomeModal(false)} title={editingIncome ? 'Editar receita fixa' : 'Nova receita fixa'}>
        <form
          className="col"
          style={{ gap: '0.8rem' }}
          onSubmit={(e) => {
            e.preventDefault();
            if (!iNome.trim() || iValor <= 0) return;
            upsertFixedIncome({
              id: editingIncome?.id ?? generateId('fi-'),
              nome: iNome.trim(),
              categoria: iCat,
              valorCents: iValor,
              diaRecebimento: Math.max(1, Math.min(31, iDia)),
              formaRecebimento: 'Pix',
              inicioYm: editingIncome?.inicioYm ?? ymStr,
              fimYm: editingIncome?.fimYm ?? '',
            });
            setShowIncomeModal(false);
          }}
        >
          <div className="form-field">
            <label htmlFor="fi-nome">Nome *</label>
            <input id="fi-nome" className="input" value={iNome} onChange={(e) => setINome(e.target.value)} required />
          </div>
          <div className="form-grid-2">
            <CentsInput label="Valor" valueCents={iValor} onChangeCents={setIValor} required />
            <div className="form-field">
              <label htmlFor="fi-dia">Dia receb.</label>
              <input id="fi-dia" type="number" min={1} max={31} className="input tnum" value={iDia} onChange={(e) => setIDia(Number(e.target.value) || 1)} />
            </div>
          </div>
          <div className="form-field">
            <label htmlFor="fi-cat">Categoria</label>
            <select id="fi-cat" className="input" value={iCat} onChange={(e) => setICat(e.target.value)}>
              {INCOME_CATEGORIES.map((c) => <option key={c} value={c}>{c}</option>)}
            </select>
          </div>
          <div className="row" style={{ justifyContent: editingIncome ? 'space-between' : 'flex-end', gap: '0.5rem' }}>
            {editingIncome ? (
              <button
                type="button"
                className="btn btn-danger btn-sm"
                onClick={() => {
                  deleteFixedIncome(editingIncome);
                  setShowIncomeModal(false);
                }}
              >
                <Trash2 size={15} aria-hidden="true" /> Excluir
              </button>
            ) : null}
            <div className="row" style={{ gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setShowIncomeModal(false)}>Cancelar</button>
              <button type="submit" className="btn btn-primary">Salvar</button>
            </div>
          </div>
        </form>
      </ModalDialog>
    </div>
  );
}
