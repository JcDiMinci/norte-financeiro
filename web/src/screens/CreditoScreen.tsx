import { useMemo, useState } from 'react';
import {
  Archive,
  Calculator,
  Check,
  CheckCircle2,
  CreditCard as CardIcon,
  FastForward,
  Plus,
  RotateCcw,
  Trash2,
  Undo2,
} from 'lucide-react';
import { CategoryBadge } from '../components/CategoryIcon';
import { CentsInput } from '../components/CentsInput';
import { BankBadge, CreditCardVisual } from '../components/CreditCardVisual';
import { ModalDialog } from '../components/ModalDialog';
import { BANK_PRESETS, CARD_BRANDS, CUSTOM_COLOR_PALETTE } from '../domain/banks';
import { activeFixedBillsOf } from '../domain/budget';
import { categoryKeyOf, getExpenseCategories } from '../domain/categories';
import {
  activeCreditCardsOf,
  archivedCreditCardsOf,
  calculateActiveInstallmentGroups,
  calculateCreditLimitSummary,
  calculateCreditProjection,
  calculateInvoiceCategoryBreakdown,
  calculateInvoiceSummary,
  calculateSimpleQuinzenaInvoiceCoverage,
  canDeleteCreditCard,
  describeCreditCardCycleStatus,
  evaluateArchiveCreditCard,
  isBestPurchaseDay,
  matchesCreditCardFilter,
  nextBestPurchaseDateIso,
  resolveCreditCardFor,
  simulateInstallmentPurchase,
  type ActiveInstallmentGroup,
} from '../domain/creditCard';
import {
  addMonths,
  currentYm,
  formatDateBr,
  formatMesAbrev,
  formatMesExtenso,
  formatYm,
  generateId,
  todayIso,
  ymEquals,
  type YearMonth,
} from '../domain/date';
import { formatBrlCents } from '../domain/money';
import {
  effectiveYearMonth,
  isCreditPaymentMethod,
  isTxCredit,
  type CreditCard,
  type FixedBill,
  type TransactionItem,
} from '../domain/models';
import { useFinance } from '../store/FinanceContext';

export function CreditoScreen({
  mesAtual,
  onOpenNewCreditTx,
  onEditTx,
}: {
  mesAtual: YearMonth;
  onOpenNewCreditTx: (cardId: string) => void;
  onEditTx: (tx: TransactionItem) => void;
}) {
  const {
    state,
    upsertCreditCard,
    archiveCreditCard,
    deleteCreditCard,
    toggleFixedBillPaid,
    payInvoiceFull,
    payInvoicePartial,
    payInvoiceAdvance,
    reopenInvoice,
    registerCreditRefund,
    anticipateInstallments,
    showToast,
  } = useFinance();

  const ocultar = state.settings.ocultarSaldos;
  const hoje = todayIso();
  const ymStr = formatYm(mesAtual);
  const activeCards = useMemo(() => activeCreditCardsOf(state), [state]);
  const archivedCards = useMemo(() => archivedCreditCardsOf(state), [state]);

  const [selectedCardId, setSelectedCardId] = useState<string | null>(null);
  const effectiveSelectedId = useMemo(() => {
    if (selectedCardId && state.creditCards.some((c) => c.id === selectedCardId)) return selectedCardId;
    return null;
  }, [selectedCardId, state.creditCards]);

  const [invoiceFilter, setInvoiceFilter] = useState<0 | 1 | 2>(0); // 0=Todos, 1=Pendentes, 2=Pagos

  const [projMonths, setProjMonths] = useState<6 | 12>(6);
  const [showCardModal, setShowCardModal] = useState(false);
  const [editingCard, setEditingCard] = useState<CreditCard | null>(null);
  const [showSimulator, setShowSimulator] = useState(false);
  const [actionModal, setActionModal] = useState<'none' | 'partial' | 'advance' | 'refund'>('none');
  const [anticipating, setAnticipating] = useState<ActiveInstallmentGroup | null>(null);

  // Card Editor State
  const [cNome, setCNome] = useState('');
  const [cBankId, setCBankId] = useState('NUBANK');
  const [cColor, setCColor] = useState('#1E293B');
  const [cBrand, setCBrand] = useState('Mastercard');
  const [cFech, setCFech] = useState(8);
  const [cVenc, setCVenc] = useState(15);
  const [cLimite, setCLimite] = useState(0);
  const [cDigits, setCDigits] = useState('');
  const [cInitials, setCInitials] = useState('');
  const [cDefault, setCDefault] = useState(false);

  // Action Dialogs State
  const [actAmount, setActAmount] = useState(0);
  const [actExtra, setActExtra] = useState(0);
  const [actName, setActName] = useState('');
  const [actCat, setActCat] = useState('Outros');
  const [actDate, setActDate] = useState(hoje);
  const [actMethod, setActMethod] = useState('Pix');
  const [antTargetYm, setAntTargetYm] = useState(formatYm(mesAtual));
  const [antDiscount, setAntDiscount] = useState(0);

  // Simulator State
  const [simTotal, setSimTotal] = useState(0);
  const [simParcelas, setSimParcelas] = useState(6);
  const [simCardId, setSimCardId] = useState('');
  const [simDate, setSimDate] = useState(hoje);

  const resolvedCard = useMemo(
    () => resolveCreditCardFor(effectiveSelectedId ?? '', state),
    [effectiveSelectedId, state],
  );

  const invoiceSummary = useMemo(
    () => calculateInvoiceSummary(mesAtual, state, effectiveSelectedId, hoje),
    [mesAtual, state, effectiveSelectedId, hoje],
  );

  const limitSummary = useMemo(
    () => calculateCreditLimitSummary(state, effectiveSelectedId, hoje),
    [state, effectiveSelectedId, hoje],
  );

  const activeGroups = useMemo(
    () => calculateActiveInstallmentGroups(state, effectiveSelectedId),
    [state, effectiveSelectedId],
  );

  const projection = useMemo(
    () => calculateCreditProjection(mesAtual, projMonths, state, effectiveSelectedId),
    [mesAtual, projMonths, state, effectiveSelectedId],
  );

  const breakdown = useMemo(
    () => calculateInvoiceCategoryBreakdown(mesAtual, state, effectiveSelectedId),
    [mesAtual, state, effectiveSelectedId],
  );

  const coverage = useMemo(
    () => calculateSimpleQuinzenaInvoiceCoverage({ invoiceYm: mesAtual, state, card: resolvedCard, todayIsoStr: hoje }),
    [mesAtual, state, resolvedCard, hoje],
  );

  const invoiceEntries = useMemo(() => {
    const hojeYm = currentYm();
    const txsInYm = state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), mesAtual));
    const creditTxs = txsInYm.filter(
      (t) => t.tipo === 'EXPENSE' && isTxCredit(t) && matchesCreditCardFilter(t.cardId, effectiveSelectedId, state),
    );
    const creditBills = activeFixedBillsOf(mesAtual, state, txsInYm, hojeYm).filter(
      (b) => isCreditPaymentMethod(b.formaPagamento) && matchesCreditCardFilter(b.cardId, effectiveSelectedId, state),
    );
    const paidSet = new Set(state.paidFixedKeys);

    type InvoiceEntry =
      | { kind: 'tx'; id: string; isPaid: boolean; sortDate: string; tx: TransactionItem }
      | { kind: 'bill'; id: string; isPaid: boolean; sortDate: string; bill: FixedBill };

    const merged: InvoiceEntry[] = [
      ...creditTxs.map((tx) => ({
        kind: 'tx' as const,
        id: tx.id,
        isPaid: tx.status === 'PAID',
        sortDate: tx.dataIso,
        tx,
      })),
      ...creditBills.map((bill) => ({
        kind: 'bill' as const,
        id: bill.id,
        isPaid: paidSet.has(`${ymStr}|${bill.id}`),
        sortDate: `${ymStr}-${String(bill.diaVencimento).padStart(2, '0')}`,
        bill,
      })),
    ];

    return merged
      .filter((entry) => {
        if (invoiceFilter === 1 && entry.isPaid) return false;
        if (invoiceFilter === 2 && !entry.isPaid) return false;
        return true;
      })
      .sort((a, b) => b.sortDate.localeCompare(a.sortDate));
  }, [state, mesAtual, ymStr, effectiveSelectedId, invoiceFilter]);

  const simCard = useMemo(() => resolveCreditCardFor(simCardId || effectiveSelectedId || '', state), [simCardId, effectiveSelectedId, state]);
  const simulation = useMemo(() => {
    if (!showSimulator || simTotal <= 0) return null;
    return simulateInstallmentPurchase({
      state,
      card: simCard,
      totalPurchaseCents: simTotal,
      installmentsCount: simParcelas,
      purchaseDateIso: simDate,
      todayIsoStr: hoje,
    });
  }, [showSimulator, simTotal, simCard, simParcelas, simDate, state, hoje]);

  const openCardEditor = (card: CreditCard | null) => {
    setEditingCard(card);
    setCNome(card?.nome ?? '');
    setCBankId(card?.bankPresetId ?? 'NUBANK');
    setCColor(card?.colorHex || '#1E293B');
    setCBrand(card?.cardBrand || 'Mastercard');
    setCFech(card?.diaFechamento ?? 8);
    setCVenc(card?.diaVencimento ?? 15);
    setCLimite(card?.limiteCents ?? 0);
    setCDigits(card?.lastDigits ?? '');
    setCInitials(card?.customInitials ?? '');
    setCDefault(card ? card.isDefault : activeCards.length === 0);
    setShowCardModal(true);
  };

  const statusBadge = {
    EMPTY: { cls: 'badge-neutral', text: 'Sem lançamentos' },
    PAID: { cls: 'badge-ok', text: 'Paga' },
    OVERDUE: { cls: 'badge-danger', text: 'Vencida' },
    CLOSED: { cls: 'badge-warn', text: 'Fechada' },
    OPEN: { cls: 'badge-info', text: 'Aberta' },
  }[invoiceSummary.status];

  const maxProj = Math.max(1, ...projection.map((p) => p.totalCents));

  return (
    <div className="col" style={{ gap: '0.95rem' }}>
      {/* Ações topo */}
      <div className="row wrap" style={{ justifyContent: 'space-between', gap: '0.5rem' }}>
        <div className="row" style={{ gap: '0.5rem' }}>
          <button
            type="button"
            className="btn btn-tonal btn-sm"
            onClick={() => {
              setSimCardId(effectiveSelectedId ?? activeCards[0]?.id ?? '');
              setShowSimulator(true);
            }}
          >
            <Calculator size={15} aria-hidden="true" /> Posso parcelar?
          </button>
          <button type="button" className="btn btn-secondary btn-sm" onClick={() => openCardEditor(null)}>
            <Plus size={15} aria-hidden="true" /> Novo cartão
          </button>
        </div>
        {effectiveSelectedId ? (
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={() => {
              const card = state.creditCards.find((c) => c.id === effectiveSelectedId);
              if (card) openCardEditor(card);
            }}
          >
            Editar cartão
          </button>
        ) : null}
      </div>

      {/* Carrossel de cartões */}
      {activeCards.length === 0 ? (
        <div className="card empty-state">
          <CardIcon size={28} aria-hidden="true" />
          <span>Cadastre seus cartões para acompanhar limites, datas de fechamento e faturas separadas.</span>
          <button type="button" className="btn btn-primary btn-sm" onClick={() => openCardEditor(null)}>
            <Plus size={15} aria-hidden="true" /> Cadastrar cartão
          </button>
        </div>
      ) : (
        <div className="col" style={{ gap: '0.6rem' }}>
          <div className="chips-row">
            <button
              type="button"
              className={`chip ${effectiveSelectedId === null ? 'active' : ''}`}
              onClick={() => setSelectedCardId(null)}
            >
              Todos ({activeCards.length})
            </button>
            {activeCards.map((c) => (
              <button
                key={c.id}
                type="button"
                className={`chip ${effectiveSelectedId === c.id ? 'active' : ''}`}
                onClick={() => setSelectedCardId(c.id)}
              >
                <BankBadge card={c} size={20} />
                {c.nome}
              </button>
            ))}
          </div>

          <div className="card-carousel">
            {activeCards.map((c) => {
              const used = calculateCreditLimitSummary(state, c.id, hoje)?.usedLimitCents ?? 0;
              return (
                <CreditCardVisual
                  key={c.id}
                  card={c}
                  usedCents={used}
                  hideValues={ocultar}
                  selected={effectiveSelectedId === c.id}
                  onClick={() => setSelectedCardId(c.id === effectiveSelectedId ? null : c.id)}
                />
              );
            })}
          </div>
        </div>
      )}

      {/* Resumo Limite */}
      {limitSummary ? (
        <section className="card col" style={{ gap: '0.55rem' }}>
          <div className="row-between">
            <h2 className="section-title">Limite {effectiveSelectedId ? resolvedCard.nome : 'consolidado'}</h2>
            <span className={`badge ${limitSummary.isExceeded ? 'badge-danger' : limitSummary.percentUsed >= 85 ? 'badge-warn' : 'badge-ok'}`}>
              {limitSummary.percentUsed}% usado
            </span>
          </div>
          <div className="row-between" style={{ fontSize: '0.88rem' }}>
            <div>
              <div className="text-muted" style={{ fontSize: '0.73rem' }}>Usado</div>
              <strong className="tnum">{formatBrlCents(limitSummary.usedLimitCents, ocultar)}</strong>
            </div>
            <div style={{ textAlign: 'right' }}>
              <div className="text-muted" style={{ fontSize: '0.73rem' }}>Disponível</div>
              <strong className={`tnum ${limitSummary.isExceeded ? 'text-despesa' : 'text-receita'}`}>
                {formatBrlCents(limitSummary.availableLimitCents, ocultar)}
              </strong>
            </div>
          </div>
          <div className="progress-track">
            <div
              className="progress-fill"
              style={{
                width: `${Math.min(100, limitSummary.percentUsed)}%`,
                background: limitSummary.isExceeded ? 'var(--despesa)' : limitSummary.percentUsed >= 85 ? 'var(--alerta)' : 'var(--primary)',
              }}
            />
          </div>
          {effectiveSelectedId ? (
            <div className="text-muted" style={{ fontSize: '0.76rem' }}>
              {isBestPurchaseDay(resolvedCard, hoje)
                ? 'Hoje é o melhor dia de compra!'
                : `Próximo melhor dia: ${formatDateBr(nextBestPurchaseDateIso(resolvedCard, hoje))}`}
              {' · '}
              {describeCreditCardCycleStatus(resolvedCard, mesAtual, invoiceSummary.pendingItemCount > 0, hoje).label}
            </div>
          ) : null}
        </section>
      ) : null}

      {/* Fatura do mês */}
      <section className="card col" style={{ gap: '0.8rem' }}>
        <div className="row-between">
          <div>
            <h2 className="section-title">Fatura de {formatMesExtenso(mesAtual)}</h2>
            {invoiceSummary.dueDateIso ? (
              <div className="text-muted" style={{ fontSize: '0.76rem' }}>
                Fecha {formatDateBr(invoiceSummary.closeDateIso ?? '')} · Vence {formatDateBr(invoiceSummary.dueDateIso)}
              </div>
            ) : null}
          </div>
          <span className={`badge ${statusBadge.cls}`}>{statusBadge.text}</span>
        </div>

        <div className="row-between" style={{ alignItems: 'flex-end' }}>
          <div>
            <div className="text-muted" style={{ fontSize: '0.75rem' }}>Total da fatura</div>
            <div className="tnum" style={{ fontSize: '1.65rem', fontWeight: 800 }}>
              {formatBrlCents(invoiceSummary.totalCents, ocultar)}
            </div>
          </div>
          {invoiceSummary.pendingTotalCents > 0 && invoiceSummary.pendingTotalCents !== invoiceSummary.totalCents ? (
            <div style={{ textAlign: 'right' }}>
              <div className="text-muted" style={{ fontSize: '0.73rem' }}>Ainda pendente</div>
              <strong className="tnum text-alerta">{formatBrlCents(invoiceSummary.pendingTotalCents, ocultar)}</strong>
            </div>
          ) : null}
        </div>

        {/* Breakdown */}
        <div className="card-subtle col" style={{ gap: '0.3rem', fontSize: '0.8rem' }}>
          <div className="row-between"><span className="text-muted">Compras e fixas</span><span className="tnum">{formatBrlCents(invoiceSummary.purchasesCents, ocultar)}</span></div>
          {invoiceSummary.carryoverCents > 0 ? <div className="row-between"><span className="text-alerta">Saldo anterior (rotativo)</span><span className="tnum">{formatBrlCents(invoiceSummary.carryoverCents, ocultar)}</span></div> : null}
          {invoiceSummary.chargesCents > 0 ? <div className="row-between"><span className="text-despesa">Encargos / IOF</span><span className="tnum">{formatBrlCents(invoiceSummary.chargesCents, ocultar)}</span></div> : null}
          {invoiceSummary.refundsCents > 0 ? <div className="row-between"><span className="text-receita">Estornos</span><span className="tnum">-{formatBrlCents(invoiceSummary.refundsCents, ocultar)}</span></div> : null}
          {invoiceSummary.advancesCents > 0 ? <div className="row-between"><span className="text-receita">Adiantamentos</span><span className="tnum">-{formatBrlCents(invoiceSummary.advancesCents, ocultar)}</span></div> : null}
          {invoiceSummary.previousCreditCents > 0 ? <div className="row-between"><span className="text-receita">Crédito mês anterior</span><span className="tnum">-{formatBrlCents(invoiceSummary.previousCreditCents, ocultar)}</span></div> : null}
        </div>

        {/* Ações da fatura */}
        <div className="row wrap" style={{ gap: '0.45rem' }}>
          {invoiceSummary.pendingItemCount > 0 ? (
            <button
              type="button"
              className="btn btn-primary btn-sm"
              onClick={() => payInvoiceFull(mesAtual, effectiveSelectedId, 'Pix')}
            >
              <CheckCircle2 size={15} aria-hidden="true" /> Pagar total
            </button>
          ) : null}
          {invoiceSummary.pendingItemCount > 0 && effectiveSelectedId ? (
            <>
              <button
                type="button"
                className="btn btn-tonal btn-sm"
                onClick={() => {
                  setActAmount(Math.round(invoiceSummary.pendingTotalCents / 2));
                  setActExtra(0);
                  setActMethod('Pix');
                  setActionModal('partial');
                }}
              >
                Pagar parcial
              </button>
              <button
                type="button"
                className="btn btn-secondary btn-sm"
                onClick={() => {
                  setActAmount(0);
                  setActMethod('Pix');
                  setActionModal('advance');
                }}
              >
                Adiantar
              </button>
            </>
          ) : null}
          {effectiveSelectedId ? (
            <button
              type="button"
              className="btn btn-secondary btn-sm"
              onClick={() => {
                setActAmount(0);
                setActName('');
                setActCat('Outros');
                setActDate(hoje);
                setActionModal('refund');
              }}
            >
              Estorno
            </button>
          ) : null}
          {invoiceSummary.status === 'PAID' && effectiveSelectedId ? (
            <button
              type="button"
              className="btn btn-ghost btn-sm"
              onClick={() => reopenInvoice(mesAtual, effectiveSelectedId)}
            >
              <Undo2 size={14} aria-hidden="true" /> Reabrir fatura
            </button>
          ) : null}
          <button
            type="button"
            className="btn btn-ghost btn-sm"
            onClick={() => onOpenNewCreditTx(effectiveSelectedId ?? activeCards[0]?.id ?? '')}
          >
            <Plus size={14} aria-hidden="true" /> Lançar no crédito
          </button>
        </div>

        {/* Categorias da fatura */}
        {breakdown.length > 0 ? (
          <div className="col" style={{ gap: '0.4rem' }}>
            <div className="text-muted" style={{ fontSize: '0.78rem', fontWeight: 600 }}>Por categoria</div>
            {breakdown.map((b) => (
              <div key={b.category} className="row-between" style={{ fontSize: '0.82rem' }}>
                <span>{b.category} ({b.sharePercent}%)</span>
                <strong className="tnum">{formatBrlCents(b.totalCents, ocultar)}</strong>
              </div>
            ))}
          </div>
        ) : null}
      </section>

      {/* Cobertura por quinzena */}
      {invoiceSummary.totalCents > 0 ? (
        <section className={`alert-box ${coverage.isCovered ? 'alert-ok' : 'alert-warn'}`}>
          <div className="col" style={{ gap: 2, fontSize: '0.82rem' }}>
            <strong>Cobertura na {coverage.quinzenaLabel}</strong>
            {coverage.isCovered ? (
              <span>
                Renda planejada cobre as faturas com sobra estimada de{' '}
                <strong className="tnum">{formatBrlCents(coverage.surplusAfterAllCents, ocultar)}</strong>.
              </span>
            ) : (
              <span>
                Falta estimada de <strong className="tnum">{formatBrlCents(coverage.shortfallCents, ocultar)}</strong>.
                {coverage.suggestedReserveFromPreviousCents > 0
                  ? ` Sugestão: reserve ${formatBrlCents(coverage.suggestedReserveFromPreviousCents, ocultar)} da ${coverage.previousPeriodLabel}.`
                  : ''}
              </span>
            )}
          </div>
        </section>
      ) : null}

      {/* Lançamentos da fatura */}
      <section className="card col" style={{ gap: '0.7rem' }}>
        <div className="section-head" style={{ marginBottom: 0 }}>
          <h2 className="section-title">Lançamentos da fatura ({invoiceEntries.length})</h2>
        </div>
        <div className="segmented" role="group" aria-label="Filtrar itens da fatura">
          {(['Todos', 'Pendentes', 'Pagos'] as const).map((lbl, idx) => (
            <button
              key={lbl}
              type="button"
              className={invoiceFilter === idx ? 'active' : ''}
              onClick={() => setInvoiceFilter(idx as 0 | 1 | 2)}
            >
              {lbl}
            </button>
          ))}
        </div>
        {invoiceEntries.length === 0 ? (
          <div className="empty-state">Nenhum item nesta fatura para o filtro selecionado.</div>
        ) : (
          <div>
            {invoiceEntries.map((entry) => {
              if (entry.kind === 'bill') {
                const { bill, isPaid } = entry;
                return (
                  <div key={`bill-${bill.id}`} className="list-row">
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
                      <div className="row" style={{ gap: '0.35rem' }}>
                        <span className="list-row-title">{bill.nome}</span>
                        <span className="badge badge-info">Fixa</span>
                      </div>
                      <div className="list-row-meta">
                        {bill.categoria} · Dia {bill.diaVencimento} · {isPaid ? 'Paga' : 'Na fatura'}
                      </div>
                    </div>
                    <strong className="list-row-amount tnum">{formatBrlCents(bill.valorCents, ocultar)}</strong>
                  </div>
                );
              }
              const { tx, isPaid } = entry;
              const isCreditReduction = tx.creditEntryType === 'REFUND' || tx.creditEntryType === 'ADVANCE';
              const typeBadge =
                tx.creditEntryType === 'REFUND'
                  ? { cls: 'badge-ok', txt: 'Estorno' }
                  : tx.creditEntryType === 'ADVANCE'
                  ? { cls: 'badge-ok', txt: 'Adiantamento' }
                  : tx.creditEntryType === 'CARRYOVER'
                  ? { cls: 'badge-warn', txt: 'Rotativo' }
                  : tx.creditEntryType === 'CHARGE'
                  ? { cls: 'badge-danger', txt: 'Encargos' }
                  : null;
              return (
                <div
                  key={`tx-${tx.id}`}
                  className="list-row"
                  style={{ cursor: 'pointer' }}
                  onClick={() => onEditTx(tx)}
                >
                  <CategoryBadge categoryKey={categoryKeyOf(tx.categoria)} size={34} />
                  <div className="list-row-body">
                    <div className="row" style={{ gap: '0.35rem' }}>
                      <span className="list-row-title">{tx.nome}</span>
                      {typeBadge ? <span className={`badge ${typeBadge.cls}`}>{typeBadge.txt}</span> : null}
                    </div>
                    <div className="list-row-meta">
                      {tx.categoria} · {formatDateBr(tx.dataIso)} · {isPaid ? 'Paga' : 'Na fatura'}
                    </div>
                  </div>
                  <strong className={`list-row-amount tnum ${isCreditReduction ? 'text-receita' : ''}`}>
                    {isCreditReduction ? '-' : ''}{formatBrlCents(tx.valorCents, ocultar)}
                  </strong>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* Projeção 6m / 12m */}
      <section className="card col" style={{ gap: '0.75rem' }}>
        <div className="row-between">
          <h2 className="section-title">Projeção futura</h2>
          <div className="segmented" style={{ width: 112 }}>
            <button type="button" className={projMonths === 6 ? 'active' : ''} onClick={() => setProjMonths(6)}>6m</button>
            <button type="button" className={projMonths === 12 ? 'active' : ''} onClick={() => setProjMonths(12)}>12m</button>
          </div>
        </div>
        <div style={{ display: 'grid', gridTemplateColumns: `repeat(${projMonths}, 1fr)`, gap: 6, alignItems: 'end', height: 120 }}>
          {projection.map((p) => {
            const h = Math.max(4, Math.round((p.totalCents / maxProj) * 86));
            return (
              <div key={formatYm(p.ym)} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4 }}>
                <div
                  title={`${formatMesExtenso(p.ym)}: ${formatBrlCents(p.totalCents, ocultar)}`}
                  style={{
                    width: '100%',
                    height: h,
                    borderRadius: 6,
                    background: p.totalCents > 0 ? 'var(--primary)' : 'var(--card2)',
                  }}
                />
                <span style={{ fontSize: '0.62rem', color: 'var(--tx2)' }}>{formatMesAbrev(p.ym)}</span>
              </div>
            );
          })}
        </div>
      </section>

      {/* Parcelamentos ativos */}
      <section className="card">
        <div className="section-head">
          <h2 className="section-title">Parcelamentos ativos ({activeGroups.length})</h2>
        </div>
        {activeGroups.length === 0 ? (
          <div className="empty-state">Nenhum parcelamento pendente.</div>
        ) : (
          <div>
            {activeGroups.map((g) => (
              <div key={g.groupId} className="list-row">
                <div className="list-row-body">
                  <div className="list-row-title">{g.title}</div>
                  <div className="list-row-meta tnum">
                    {g.cardName} · {g.remainingCount}x restante(s) de {formatBrlCents(g.installmentAmountCents, ocultar)} · até {formatMesAbrev(g.lastYearMonth)}/{String(g.lastYearMonth.year).slice(-2)}
                  </div>
                </div>
                <div style={{ textAlign: 'right' }}>
                  <div className="tnum" style={{ fontWeight: 700, fontSize: '0.88rem' }}>{formatBrlCents(g.remainingTotalCents, ocultar)}</div>
                  <button
                    type="button"
                    className="btn btn-ghost btn-sm"
                    style={{ minBlockSize: 28, padding: '0 4px', fontSize: '0.75rem' }}
                    onClick={() => {
                      setAnticipating(g);
                      setAntTargetYm(formatYm(mesAtual));
                      setAntDiscount(0);
                    }}
                  >
                    <FastForward size={12} aria-hidden="true" /> Antecipar
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      {/* Arquivados */}
      {archivedCards.length > 0 ? (
        <section className="card col" style={{ gap: '0.5rem' }}>
          <h2 className="section-title">Cartões arquivados ({archivedCards.length})</h2>
          {archivedCards.map((c) => (
            <div key={c.id} className="list-row">
              <BankBadge card={c} />
              <div className="list-row-body">
                <div className="list-row-title">{c.nome}</div>
              </div>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => archiveCreditCard(c.id, false)}>
                <RotateCcw size={14} aria-hidden="true" /> Reativar
              </button>
            </div>
          ))}
        </section>
      ) : null}

      {/* Modal Editor de Cartão */}
      <ModalDialog open={showCardModal} onClose={() => setShowCardModal(false)} title={editingCard ? 'Editar cartão' : 'Novo cartão'}>
        <form
          className="col"
          style={{ gap: '0.85rem' }}
          onSubmit={(e) => {
            e.preventDefault();
            if (!cNome.trim()) return;
            upsertCreditCard({
              id: editingCard?.id ?? generateId('card-'),
              nome: cNome.trim(),
              diaFechamento: Math.max(1, Math.min(31, cFech)),
              diaVencimento: Math.max(1, Math.min(31, cVenc)),
              isDefault: cDefault,
              limiteCents: cLimite,
              bankPresetId: cBankId,
              colorHex: cBankId === 'CUSTOM' ? cColor : '',
              cardBrand: cBrand,
              isArchived: editingCard?.isArchived ?? false,
              customInitials: cBankId === 'CUSTOM' ? cInitials.slice(0, 2).toUpperCase() : '',
              lastDigits: cDigits.replace(/\D/g, '').slice(0, 4),
            });
            setShowCardModal(false);
          }}
        >
          <div className="form-field">
            <label htmlFor="cc-bank">Banco / Estilo</label>
            <select id="cc-bank" className="input" value={cBankId} onChange={(e) => {
              setCBankId(e.target.value);
              const preset = BANK_PRESETS.find((p) => p.id === e.target.value);
              if (preset && preset.id !== 'CUSTOM' && !cNome.trim()) setCNome(preset.displayName);
            }}>
              {BANK_PRESETS.map((p) => <option key={p.id} value={p.id}>{p.displayName}</option>)}
            </select>
          </div>
          {cBankId === 'CUSTOM' ? (
            <div className="col" style={{ gap: '0.5rem' }}>
              <div className="chips-row">
                {CUSTOM_COLOR_PALETTE.map((opt) => (
                  <button
                    key={opt.hex}
                    type="button"
                    aria-label={opt.name}
                    onClick={() => setCColor(opt.hex)}
                    style={{
                      width: 32,
                      height: 32,
                      borderRadius: 999,
                      background: opt.hex,
                      border: cColor === opt.hex ? '3px solid var(--primary)' : '1px solid var(--line)',
                      cursor: 'pointer',
                    }}
                  />
                ))}
              </div>
              <div className="form-field">
                <label htmlFor="cc-init">Sigla (2 letras)</label>
                <input id="cc-init" className="input" maxLength={2} value={cInitials} onChange={(e) => setCInitials(e.target.value)} />
              </div>
            </div>
          ) : null}
          <div className="form-field">
            <label htmlFor="cc-nome">Nome do cartão *</label>
            <input id="cc-nome" className="input" value={cNome} onChange={(e) => setCNome(e.target.value)} required />
          </div>
          <div className="form-grid-2">
            <div className="form-field">
              <label htmlFor="cc-fech">Dia fechamento</label>
              <input id="cc-fech" type="number" min={1} max={31} className="input tnum" value={cFech} onChange={(e) => setCFech(Number(e.target.value) || 8)} />
            </div>
            <div className="form-field">
              <label htmlFor="cc-venc">Dia vencimento</label>
              <input id="cc-venc" type="number" min={1} max={31} className="input tnum" value={cVenc} onChange={(e) => setCVenc(Number(e.target.value) || 15)} />
            </div>
          </div>
          <CentsInput label="Limite total (opcional)" valueCents={cLimite} onChangeCents={setCLimite} />
          <div className="form-grid-2">
            <div className="form-field">
              <label htmlFor="cc-brand">Bandeira</label>
              <select id="cc-brand" className="input" value={cBrand} onChange={(e) => setCBrand(e.target.value)}>
                {CARD_BRANDS.map((b) => <option key={b} value={b}>{b}</option>)}
              </select>
            </div>
            <div className="form-field">
              <label htmlFor="cc-digits">Últimos 4 dígitos</label>
              <input id="cc-digits" className="input tnum" inputMode="numeric" maxLength={4} value={cDigits} onChange={(e) => setCDigits(e.target.value)} />
            </div>
          </div>
          <label className="toggle-row card-subtle">
            <span style={{ fontSize: '0.86rem' }}>Definir como cartão padrão</span>
            <input type="checkbox" checked={cDefault} onChange={(e) => setCDefault(e.target.checked)} />
          </label>
          <div className="row wrap" style={{ justifyContent: editingCard ? 'space-between' : 'flex-end', gap: '0.5rem' }}>
            {editingCard ? (
              <div className="row" style={{ gap: '0.4rem' }}>
                <button
                  type="button"
                  className="btn btn-secondary btn-sm"
                  onClick={() => {
                    const evalRes = evaluateArchiveCreditCard(editingCard.id, state, hoje);
                    if (!evalRes.canArchive) {
                      showToast(evalRes.reason ?? 'Não foi possível arquivar.');
                      return;
                    }
                    archiveCreditCard(editingCard.id, true);
                    setShowCardModal(false);
                  }}
                >
                  <Archive size={14} aria-hidden="true" /> Arquivar
                </button>
                {canDeleteCreditCard(editingCard.id, state) ? (
                  <button
                    type="button"
                    className="btn btn-danger btn-sm"
                    onClick={() => {
                      deleteCreditCard(editingCard.id);
                      setShowCardModal(false);
                    }}
                  >
                    <Trash2 size={14} aria-hidden="true" /> Excluir
                  </button>
                ) : null}
              </div>
            ) : null}
            <div className="row" style={{ gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setShowCardModal(false)}>Cancelar</button>
              <button type="submit" className="btn btn-primary">Salvar</button>
            </div>
          </div>
        </form>
      </ModalDialog>

      {/* Simulador "Posso parcelar?" */}
      <ModalDialog open={showSimulator} onClose={() => setShowSimulator(false)} title='Simulador "Posso parcelar?"'>
        <div className="col" style={{ gap: '0.85rem' }}>
          <p className="text-muted" style={{ margin: 0, fontSize: '0.84rem' }}>
            Simulação somente leitura — nada será salvo no seu controle.
          </p>
          <CentsInput label="Valor total da compra" valueCents={simTotal} onChangeCents={setSimTotal} autoFocus />
          <div className="form-grid-2">
            <div className="form-field">
              <label htmlFor="sim-parc">Parcelas ({simParcelas}x)</label>
              <input id="sim-parc" type="range" min={1} max={48} value={simParcelas} onChange={(e) => setSimParcelas(Number(e.target.value))} />
            </div>
            <div className="form-field">
              <label htmlFor="sim-date">Data da compra</label>
              <input id="sim-date" type="date" className="input" value={simDate} onChange={(e) => setSimDate(e.target.value)} />
            </div>
          </div>
          {activeCards.length > 0 ? (
            <div className="form-field">
              <label htmlFor="sim-card">Cartão</label>
              <select id="sim-card" className="input" value={simCard.id} onChange={(e) => setSimCardId(e.target.value)}>
                {activeCards.map((c) => <option key={c.id} value={c.id}>{c.nome}</option>)}
              </select>
            </div>
          ) : null}

          {simulation ? (
            <div className="col" style={{ gap: '0.65rem' }}>
              <div className={`alert-box ${simulation.exceedsLimitAfter ? 'alert-danger' : simulation.worstMonthImpact?.commitmentAfter.level === 'CRITICAL' ? 'alert-warn' : 'alert-ok'}`}>
                <div className="col" style={{ gap: 2 }}>
                  <strong className="tnum">
                    {simulation.installmentsCount}x de {formatBrlCents(simulation.baseInstallmentCents, ocultar)}
                  </strong>
                  <span>
                    De {formatMesAbrev(simulation.firstInvoiceYm)}/{simulation.firstInvoiceYm.year} até {formatMesAbrev(simulation.lastInvoiceYm)}/{simulation.lastInvoiceYm.year}
                  </span>
                  {simulation.hasLimitConfigured ? (
                    <span className="tnum">
                      Limite após compra: {formatBrlCents(simulation.availableLimitAfterCents, ocultar)} disponível
                      {simulation.exceedsLimitAfter ? ' (EXCEDE)' : ''}
                    </span>
                  ) : null}
                </div>
              </div>
              <div className="card-subtle col" style={{ gap: '0.4rem', maxHeight: 240, overflowY: 'auto' }}>
                {simulation.monthImpacts.map((m) => (
                  <div key={m.installmentIndex} className="row-between" style={{ fontSize: '0.8rem' }}>
                    <span>{m.installmentIndex}/{simulation.installmentsCount} · {formatMesAbrev(m.invoiceYm)}/{String(m.invoiceYm.year).slice(-2)}</span>
                    <span className="tnum">
                      <strong>{formatBrlCents(m.newCardInvoiceCents, ocultar)}</strong> ({m.commitmentAfter.percentInt}% renda)
                    </span>
                  </div>
                ))}
              </div>
            </div>
          ) : null}
        </div>
      </ModalDialog>

      {/* Modais Parcial / Adiantar / Estorno */}
      <ModalDialog
        open={actionModal !== 'none'}
        onClose={() => setActionModal('none')}
        title={actionModal === 'partial' ? 'Pagamento parcial' : actionModal === 'advance' ? 'Adiantar fatura' : 'Registrar estorno'}
        variant="center"
      >
        <form
          className="col"
          style={{ gap: '0.8rem' }}
          onSubmit={(e) => {
            e.preventDefault();
            if (!effectiveSelectedId || actAmount <= 0) return;
            if (actionModal === 'partial') {
              payInvoicePartial(mesAtual, effectiveSelectedId, actAmount, actExtra, actMethod, actDate);
            } else if (actionModal === 'advance') {
              payInvoiceAdvance(mesAtual, effectiveSelectedId, actAmount, actMethod, actDate);
            } else if (actionModal === 'refund') {
              registerCreditRefund(mesAtual, effectiveSelectedId, actName || 'Estorno', actAmount, actCat, actDate);
            }
            setActionModal('none');
          }}
        >
          {actionModal === 'partial' ? (
            <div className="alert-box alert-warn">
              O saldo restante será transferido automaticamente para a fatura de {formatMesExtenso(addMonths(mesAtual, 1))}. Evite o rotativo se possível!
            </div>
          ) : null}
          {actionModal === 'refund' ? (
            <div className="form-field">
              <label htmlFor="ref-nome">Descrição</label>
              <input id="ref-nome" className="input" placeholder="Ex.: Estorno loja" value={actName} onChange={(e) => setActName(e.target.value)} />
            </div>
          ) : null}
          <CentsInput label="Valor" valueCents={actAmount} onChangeCents={setActAmount} required autoFocus />
          {actionModal === 'partial' ? (
            <CentsInput label="Juros/IOF do rotativo (opcional)" valueCents={actExtra} onChangeCents={setActExtra} />
          ) : null}
          {actionModal === 'refund' ? (
            <div className="form-field">
              <label htmlFor="ref-cat">Categoria</label>
              <select id="ref-cat" className="input" value={actCat} onChange={(e) => setActCat(e.target.value)}>
                {getExpenseCategories(state.customCategories).map((c) => <option key={c} value={c}>{c}</option>)}
              </select>
            </div>
          ) : null}
          <div className="form-field">
            <label htmlFor="act-date">Data</label>
            <input id="act-date" type="date" className="input" value={actDate} onChange={(e) => setActDate(e.target.value)} />
          </div>
          <div className="row" style={{ justifyContent: 'flex-end', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setActionModal('none')}>Cancelar</button>
            <button type="submit" className="btn btn-primary">Confirmar</button>
          </div>
        </form>
      </ModalDialog>

      {/* Modal Antecipar Parcelas */}
      <ModalDialog open={anticipating !== null} onClose={() => setAnticipating(null)} title="Antecipar parcelas" variant="center">
        {anticipating ? (
          <form
            className="col"
            style={{ gap: '0.8rem' }}
            onSubmit={(e) => {
              e.preventDefault();
              const [y, m] = antTargetYm.split('-').map(Number);
              anticipateInstallments({
                groupTitle: anticipating.title,
                cardId: anticipating.cardId,
                pendingItems: anticipating.pendingInstallments,
                targetYm: { year: y, month: m },
                discountCents: antDiscount,
                categoria: anticipating.categoria,
              });
              setAnticipating(null);
            }}
          >
            <p className="text-muted" style={{ margin: 0, fontSize: '0.86rem' }}>
              Consolidar <strong>{anticipating.remainingCount} parcelas</strong> de <strong>{anticipating.title}</strong> ({formatBrlCents(anticipating.remainingTotalCents, ocultar)}).
            </p>
            <div className="form-field">
              <label htmlFor="ant-ym">Lançar na fatura de</label>
              <input id="ant-ym" type="month" className="input" value={antTargetYm} onChange={(e) => setAntTargetYm(e.target.value)} />
            </div>
            <CentsInput label="Desconto por antecipação (opcional)" valueCents={antDiscount} onChangeCents={setAntDiscount} />
            <div className="row-between card-subtle">
              <span>Valor final</span>
              <strong className="tnum">{formatBrlCents(Math.max(0, anticipating.remainingTotalCents - antDiscount), ocultar)}</strong>
            </div>
            <div className="row" style={{ justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setAnticipating(null)}>Cancelar</button>
              <button type="submit" className="btn btn-primary">Confirmar antecipação</button>
            </div>
          </form>
        ) : null}
      </ModalDialog>
    </div>
  );
}
