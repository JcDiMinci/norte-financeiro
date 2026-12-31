import { useMemo, useState } from 'react';
import {
  AlertTriangle,
  ArrowDownLeft,
  ArrowRight,
  ArrowUpRight,
  Check,
  PieChart,
  Plus,
  Scale,
  Sparkles,
} from 'lucide-react';
import { CategoryBadge } from '../components/CategoryIcon';
import { CentsInput } from '../components/CentsInput';
import { IosInstallBanner } from '../components/IosInstallBanner';
import { ModalDialog } from '../components/ModalDialog';
import { calcularOrcamentoMensal } from '../domain/budget';
import { categoryKeyOf } from '../domain/categories';
import {
  calculateDaysUntilDue,
  formatMesAbrev,
  formatShortDayMonth,
  formatYm,
  todayIso,
  ymEquals,
  type YearMonth,
} from '../domain/date';
import { calcularResumoMeta } from '../domain/goals';
import { formatBrlCents } from '../domain/money';
import { effectiveYearMonth, type TransactionType } from '../domain/models';
import { calcularPlanoOrcamentoQuinzenal, calcularResumoMensal, calculateMonthRolloverOffer, formatRolloverLabel } from '../domain/quinzena';
import { useFinance } from '../store/FinanceContext';

interface HomeScreenProps {
  mesAtual: YearMonth;
  onOpenNewTx: (tipo: TransactionType) => void;
  onOpenBudget: () => void;
  onGoToTab: (tab: number, subFilter?: number) => void;
}

export function HomeScreen({ mesAtual, onOpenNewTx, onOpenBudget, onGoToTab }: HomeScreenProps) {
  const { state, toggleFixedBillPaid, adjustBalance, handleMonthRollover } = useFinance();
  const ocultar = state.settings.ocultarSaldos;
  const hoje = todayIso();
  const ymStr = formatYm(mesAtual);
  const mesAbrev = formatMesAbrev(mesAtual).toLowerCase();

  const [showAdjustModal, setShowAdjustModal] = useState(false);
  const [targetBalanceCents, setTargetBalanceCents] = useState(0);
  const [adjustNote, setAdjustNote] = useState('');

  const [rolloverGoalId, setRolloverGoalId] = useState('');

  const txsDoMes = useMemo(
    () => state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), mesAtual)),
    [state.transactions, mesAtual],
  );

  const resumo = useMemo(
    () => calcularResumoMensal(mesAtual, state, hoje, txsDoMes),
    [mesAtual, state, hoje, txsDoMes],
  );

  const plan = useMemo(
    () => calcularPlanoOrcamentoQuinzenal(mesAtual, state, hoje, txsDoMes),
    [mesAtual, state, hoje, txsDoMes],
  );

  const budget = useMemo(
    () => calcularOrcamentoMensal(mesAtual, state, txsDoMes, hoje),
    [mesAtual, state, txsDoMes, hoje],
  );

  const rollover = useMemo(
    () => calculateMonthRolloverOffer(mesAtual, state, hoje),
    [mesAtual, state, hoje],
  );

  const realizedBalance = resumo.saldoRealizadoCents;
  const recTotal = resumo.recTotalCents;
  const cashOutTotal = resumo.cashOutflowTotalCents;
  const saldoPrevisto = resumo.saldoPrevistoCents;

  const activeFixed = useMemo(() => {
    const paidSet = new Set(state.paidFixedKeys);
    return resumo.activeFixedBills
      .slice()
      .sort((a, b) => {
        const pa = paidSet.has(`${ymStr}|${a.id}`) ? 1 : 0;
        const pb = paidSet.has(`${ymStr}|${b.id}`) ? 1 : 0;
        if (pa !== pb) return pa - pb;
        return a.diaVencimento - b.diaVencimento;
      })
      .slice(0, 6);
  }, [resumo.activeFixedBills, state.paidFixedKeys, ymStr]);

  const recentTxs = useMemo(
    () => txsDoMes.slice().sort((a, b) => b.dataIso.localeCompare(a.dataIso)).slice(0, 5),
    [txsDoMes],
  );

  const spentTotal = budget.essentialLines.concat(budget.flexibleLines, budget.unbudgeted).reduce((a, l) => a + l.spentCents, 0);
  const plannedVarTotal = budget.essentialLines.concat(budget.flexibleLines).reduce((a, l) => a + l.plannedCents, 0);
  const budgetPct = plannedVarTotal > 0 ? Math.min(100, Math.round((spentTotal * 100) / plannedVarTotal)) : 0;

  return (
    <div className="col" style={{ gap: '0.95rem' }}>
      <IosInstallBanner />

      {/* Card Hero */}
      <section className="hero-card">
        <div className="row-between">
          <div>
            <div className="hero-muted" style={{ fontSize: '0.8rem', fontWeight: 600 }}>Saldo previsto do mês</div>
            <div className="tnum" style={{ fontSize: '1.9rem', fontWeight: 800, letterSpacing: '-0.02em', marginTop: 2 }}>
              {formatBrlCents(saldoPrevisto, ocultar)}
            </div>
          </div>
          <button
            type="button"
            className="btn btn-sm"
            style={{ background: 'var(--hero-cell-bg)', color: 'var(--on-hero)', borderColor: 'rgba(255,255,255,0.16)' }}
            onClick={() => {
              setTargetBalanceCents(Math.max(0, realizedBalance));
              setAdjustNote('');
              setShowAdjustModal(true);
            }}
          >
            <Scale size={14} aria-hidden="true" /> Ajustar
          </button>
        </div>

        <div className="hero-muted" style={{ fontSize: '0.82rem', marginTop: 6 }}>
          Realizado em conta: <strong className="tnum" style={{ color: 'var(--on-hero)' }}>{formatBrlCents(realizedBalance, ocultar)}</strong>
        </div>

        <div className="hero-metrics">
          <div className="hero-cell">
            <div className="row hero-muted" style={{ fontSize: '0.75rem', gap: 4 }}>
              <ArrowDownLeft size={13} aria-hidden="true" /> Entradas
            </div>
            <div className="tnum" style={{ fontWeight: 700, fontSize: '0.98rem', marginTop: 2 }}>
              {formatBrlCents(recTotal, ocultar)}
            </div>
          </div>
          <div className="hero-cell">
            <div className="row hero-muted" style={{ fontSize: '0.75rem', gap: 4 }}>
              <ArrowUpRight size={13} aria-hidden="true" /> Saídas previstas
            </div>
            <div className="tnum" style={{ fontWeight: 700, fontSize: '0.98rem', marginTop: 2 }}>
              {formatBrlCents(cashOutTotal, ocultar)}
            </div>
          </div>
        </div>
      </section>

      {/* Banner de virada de mês (Rollover) */}
      {rollover ? (
        <section className="card col" style={{ gap: '0.65rem', borderColor: 'var(--primary)' }}>
          <div className="row" style={{ gap: '0.5rem' }}>
            <Sparkles size={18} className="text-primary" aria-hidden="true" />
            <strong style={{ fontSize: '0.92rem' }}>
              Sobrou {formatBrlCents(rollover.realizedSurplusCents, ocultar)} de {formatRolloverLabel(rollover.sourceMonth)}!
            </strong>
          </div>
          {rollover.hasPendingBillsOrExpensesInSource ? (
            <p className="text-alerta" style={{ margin: 0, fontSize: '0.8rem' }}>
              Atenção: ainda há itens pendentes naquele mês.
            </p>
          ) : null}
          <div className="row wrap" style={{ gap: '0.45rem' }}>
            <button
              type="button"
              className="btn btn-primary btn-sm"
              onClick={() => handleMonthRollover(rollover.sourceMonth, rollover.targetMonth, rollover.realizedSurplusCents, 'carry')}
            >
              Trazer para este mês
            </button>
            {state.goals.length > 0 ? (
              <div className="row" style={{ gap: '0.35rem' }}>
                <select
                  aria-label="Escolher meta para sobra"
                  className="input"
                  style={{ minBlockSize: 36, fontSize: '0.82rem', width: 'auto', padding: '0 0.5rem' }}
                  value={rolloverGoalId || state.goals[0]?.id || ''}
                  onChange={(e) => setRolloverGoalId(e.target.value)}
                >
                  {state.goals.map((g) => (
                    <option key={g.id} value={g.id}>{g.nome}</option>
                  ))}
                </select>
                <button
                  type="button"
                  className="btn btn-tonal btn-sm"
                  onClick={() =>
                    handleMonthRollover(
                      rollover.sourceMonth,
                      rollover.targetMonth,
                      rollover.realizedSurplusCents,
                      'goal',
                      rolloverGoalId || state.goals[0]?.id,
                    )
                  }
                >
                  Guardar
                </button>
              </div>
            ) : null}
            <button
              type="button"
              className="btn btn-ghost btn-sm"
              onClick={() => handleMonthRollover(rollover.sourceMonth, rollover.targetMonth, rollover.realizedSurplusCents, 'dismiss')}
            >
              Dispensar
            </button>
          </div>
        </section>
      ) : null}

      {/* Ações rápidas */}
      <div className="row" style={{ gap: '0.55rem' }}>
        <button type="button" className="btn btn-primary" style={{ flex: 1 }} onClick={() => onOpenNewTx('EXPENSE')}>
          <Plus size={16} aria-hidden="true" /> Despesa
        </button>
        <button type="button" className="btn btn-tonal" style={{ flex: 1 }} onClick={() => onOpenNewTx('INCOME')}>
          <ArrowDownLeft size={16} aria-hidden="true" /> Receita
        </button>
        <button type="button" className="btn btn-secondary" onClick={onOpenBudget} aria-label="Abrir orçamento">
          <PieChart size={16} aria-hidden="true" /> Orçamento
        </button>
      </div>

      {/* Quinzenas */}
      {plan.isQuinzenalActive ? (
        <section className="col" style={{ gap: '0.6rem' }}>
          <div className="section-head" style={{ marginBottom: 0 }}>
            <h2 className="section-title">Quinzenas</h2>
            <span className="text-muted" style={{ fontSize: '0.78rem' }}>
              Vira no dia {plan.splitDayQ2}
            </span>
          </div>
          {plan.reserveFromQ1ForQ2FixedCents > 0 ? (
            <div className="alert-box alert-warn">
              <AlertTriangle size={16} aria-hidden="true" style={{ flexShrink: 0, marginTop: 2 }} />
              <span>
                Reserve <strong className="tnum">{formatBrlCents(plan.reserveFromQ1ForQ2FixedCents, ocultar)}</strong> da 1ª quinzena para cobrir as fixas da 2ª.
              </span>
            </div>
          ) : null}
          <div className="form-grid-2">
            {[plan.q1, plan.q2].map((q) => {
              const pct = q.variableLimitEffectiveCents > 0
                ? Math.min(100, Math.round((q.variableSpentCents * 100) / q.variableLimitEffectiveCents))
                : 0;
              return (
                <div
                  key={q.index}
                  className="card col"
                  style={{
                    gap: '0.45rem',
                    borderColor: q.isCurrent ? 'var(--primary)' : undefined,
                  }}
                >
                  <div className="col" style={{ gap: '0.28rem', alignItems: 'flex-start' }}>
                    <strong style={{ fontSize: '0.88rem', whiteSpace: 'nowrap' }}>{q.title}</strong>
                    <span className={`badge ${q.isCurrent ? 'badge-info' : q.isClosed ? 'badge-neutral' : 'badge-warn'}`}>
                      {q.statusTag}
                    </span>
                  </div>
                  <span className="text-muted" style={{ fontSize: '0.73rem' }}>
                    {String(q.startDay).padStart(2, '0')} a {String(q.endDay).padStart(2, '0')} {mesAbrev}
                  </span>
                  <div className="tnum" style={{ fontSize: '1.12rem', fontWeight: 800, color: q.variableRemainingCents < 0 ? 'var(--despesa)' : 'var(--tx)' }}>
                    {formatBrlCents(q.variableRemainingCents, ocultar)}
                  </div>
                  <span className="text-muted" style={{ fontSize: '0.73rem' }}>
                    livre p/ gastos diários
                  </span>
                  <div className="progress-track">
                    <div
                      className="progress-fill"
                      style={{
                        width: `${pct}%`,
                        background: q.variableRemainingCents < 0 ? 'var(--despesa)' : pct >= 90 ? 'var(--alerta)' : 'var(--primary)',
                      }}
                    />
                  </div>
                  {!q.isClosed && q.dailyRecommendedCents > 0 ? (
                    <span className="text-muted tnum" style={{ fontSize: '0.72rem' }}>
                      ~{formatBrlCents(q.dailyRecommendedCents, ocultar)}/dia ({q.remainingDays}d)
                    </span>
                  ) : null}
                </div>
              );
            })}
          </div>
        </section>
      ) : null}

      {/* Resumo Orçamento */}
      <section className="card col" style={{ gap: '0.6rem' }}>
        <div className="section-head" style={{ marginBottom: 0 }}>
          <h2 className="section-title">Orçamento do mês</h2>
          <button type="button" className="btn btn-ghost btn-sm" onClick={onOpenBudget}>
            Ajustar <ArrowRight size={14} aria-hidden="true" />
          </button>
        </div>
        <div className="row-between" style={{ fontSize: '0.84rem' }}>
          <span className="text-muted">Gasto variável</span>
          <span className="tnum" style={{ fontWeight: 700 }}>
            {formatBrlCents(spentTotal, ocultar)} / {formatBrlCents(plannedVarTotal, ocultar)}
          </span>
        </div>
        <div className="progress-track">
          <div
            className="progress-fill"
            style={{
              width: `${budgetPct}%`,
              background: budgetPct >= 100 ? 'var(--despesa)' : budgetPct >= 90 ? 'var(--alerta)' : 'var(--primary)',
            }}
          />
        </div>
        <div className="row-between text-muted" style={{ fontSize: '0.76rem' }}>
          <span>Meta mensal: {formatBrlCents(budget.goal.plannedCents, ocultar)}</span>
          <span className="tnum">Fixas: {formatBrlCents(budget.fixedCents, ocultar)}</span>
        </div>
      </section>

      {/* Próximas contas fixas */}
      <section className="card">
        <div className="section-head">
          <h2 className="section-title">Contas fixas</h2>
          <button type="button" className="btn btn-ghost btn-sm" onClick={() => onGoToTab(1, 0)}>
            Ver todas <ArrowRight size={14} aria-hidden="true" />
          </button>
        </div>
        {activeFixed.length === 0 ? (
          <div className="empty-state">
            <span>Nenhuma conta fixa cadastrada ainda.</span>
            <button type="button" className="btn btn-tonal btn-sm" onClick={() => onGoToTab(1, 0)}>
              Adicionar conta fixa
            </button>
          </div>
        ) : (
          <div>
            {activeFixed.map((bill) => {
              const isPaid = state.paidFixedKeys.includes(`${ymStr}|${bill.id}`);
              const days = calculateDaysUntilDue(hoje, mesAtual, bill.diaVencimento);
              const statusTxt = isPaid ? 'Paga' : days === 0 ? 'Vence hoje' : days < 0 ? `${Math.abs(days)}d em atraso` : `Em ${days}d`;
              return (
                <div key={bill.id} className="list-row">
                  <button
                    type="button"
                    aria-label={isPaid ? `Desmarcar ${bill.nome} como paga` : `Marcar ${bill.nome} como paga`}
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
                    <div className="list-row-title" style={{ textDecoration: isPaid ? 'line-through' : 'none', opacity: isPaid ? 0.65 : 1 }}>
                      {bill.nome}
                    </div>
                    <div className="list-row-meta">
                      Dia {bill.diaVencimento} · {bill.formaPagamento} · {statusTxt}
                    </div>
                  </div>
                  <span className="list-row-amount tnum">{formatBrlCents(bill.valorCents, ocultar)}</span>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* Metas ativas */}
      {state.goals.length > 0 ? (
        <section className="card">
          <div className="section-head">
            <h2 className="section-title">Metas ativas</h2>
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => onGoToTab(3)}>
              Ver todas <ArrowRight size={14} aria-hidden="true" />
            </button>
          </div>
          <div className="col" style={{ gap: '0.75rem' }}>
            {state.goals.slice(0, 3).map((g) => {
              const res = calcularResumoMeta(g, state.goalLedger);
              return (
                <div key={g.id} className="col" style={{ gap: '0.3rem' }}>
                  <div className="row-between" style={{ fontSize: '0.88rem' }}>
                    <strong>{g.nome}</strong>
                    <span className="tnum text-muted">
                      {formatBrlCents(res.saldoDisponivelResgateCents, ocultar)} / {formatBrlCents(g.metaCents, ocultar)}
                    </span>
                  </div>
                  <div className="progress-track">
                    <div
                      className="progress-fill"
                      style={{
                        width: `${Math.min(100, res.percentualConcluido)}%`,
                        background: g.isDivida ? 'var(--alerta)' : 'var(--info)',
                      }}
                    />
                  </div>
                </div>
              );
            })}
          </div>
        </section>
      ) : null}

      {/* Últimos lançamentos */}
      <section className="card">
        <div className="section-head">
          <h2 className="section-title">Últimos lançamentos</h2>
          <button type="button" className="btn btn-ghost btn-sm" onClick={() => onGoToTab(1, 4)}>
            Ver todos <ArrowRight size={14} aria-hidden="true" />
          </button>
        </div>
        {recentTxs.length === 0 ? (
          <div className="empty-state">Nenhum lançamento neste mês.</div>
        ) : (
          <div>
            {recentTxs.map((tx) => {
              const isInc = tx.tipo === 'INCOME';
              const key = isInc ? 'receita' : categoryKeyOf(tx.categoria);
              return (
                <div key={tx.id} className="list-row">
                  <CategoryBadge categoryKey={key} />
                  <div className="list-row-body">
                    <div className="list-row-title">{tx.nome}</div>
                    <div className="list-row-meta">
                      {tx.categoria} · {tx.formaPagamento} · {formatShortDayMonth(tx.dataIso)}
                    </div>
                  </div>
                  <span className={`list-row-amount tnum ${isInc ? 'text-receita' : ''}`}>
                    {isInc ? '+' : '-'}{formatBrlCents(tx.valorCents, ocultar)}
                  </span>
                </div>
              );
            })}
          </div>
        )}
      </section>

      {/* Modal Ajustar Saldo */}
      <ModalDialog open={showAdjustModal} onClose={() => setShowAdjustModal(false)} title="Ajustar saldo em conta" variant="center">
        <form
          className="col"
          style={{ gap: '0.85rem' }}
          onSubmit={(e) => {
            e.preventDefault();
            adjustBalance(realizedBalance, targetBalanceCents, mesAtual, adjustNote);
            setShowAdjustModal(false);
          }}
        >
          <p className="text-muted" style={{ margin: 0, fontSize: '0.86rem' }}>
            Saldo realizado atual no app: <strong className="tnum">{formatBrlCents(realizedBalance, ocultar)}</strong>. Informe o saldo real do seu banco para criar um ajuste automático.
          </p>
          <CentsInput label="Saldo real no banco" valueCents={targetBalanceCents} onChangeCents={setTargetBalanceCents} autoFocus />
          <div className="form-field">
            <label htmlFor="adj-note">Observação (opcional)</label>
            <input id="adj-note" className="input" placeholder="Ex.: Conferência extrato" value={adjustNote} onChange={(e) => setAdjustNote(e.target.value)} />
          </div>
          <div className="row" style={{ justifyContent: 'flex-end', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setShowAdjustModal(false)}>Cancelar</button>
            <button type="submit" className="btn btn-primary">Aplicar ajuste</button>
          </div>
        </form>
      </ModalDialog>
    </div>
  );
}
