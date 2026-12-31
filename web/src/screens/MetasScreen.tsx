import { useState } from 'react';
import { ArrowDownLeft, ArrowUpRight, Edit3, Plus, Target, Trash2 } from 'lucide-react';
import { CentsInput } from '../components/CentsInput';
import { ModalDialog } from '../components/ModalDialog';
import { formatDateBr, generateId, todayIso } from '../domain/date';
import { calcularProjecaoMeta, calcularResumoMeta, formatResumoProjecao, validarResgateMeta } from '../domain/goals';
import { formatBrlCents } from '../domain/money';
import type { GoalItem } from '../domain/models';
import { useFinance } from '../store/FinanceContext';

export function MetasScreen() {
  const { state, upsertGoal, deleteGoal, addGoalMovement, deleteGoalMovement } = useFinance();
  const ocultar = state.settings.ocultarSaldos;
  const hoje = todayIso();

  const [showGoalModal, setShowGoalModal] = useState(false);
  const [editingGoal, setEditingGoal] = useState<GoalItem | null>(null);
  const [gNome, setGNome] = useState('');
  const [gMeta, setGMeta] = useState(0);
  const [gInit, setGInit] = useState(0);
  const [gDivida, setGDivida] = useState(false);

  const [movGoal, setMovGoal] = useState<GoalItem | null>(null);
  const [movType, setMovType] = useState<'in' | 'out'>('in');
  const [movVal, setMovVal] = useState(0);
  const [movDate, setMovDate] = useState(hoje);
  const [movObs, setMovObs] = useState('');
  const [movError, setMovError] = useState('');

  const [historyGoal, setHistoryGoal] = useState<GoalItem | null>(null);

  const openGoalEditor = (goal: GoalItem | null) => {
    setEditingGoal(goal);
    setGNome(goal?.nome ?? '');
    setGMeta(goal?.metaCents ?? 0);
    setGInit(0);
    setGDivida(goal?.isDivida ?? false);
    setShowGoalModal(true);
  };

  const openMovModal = (goal: GoalItem, type: 'in' | 'out') => {
    setMovGoal(goal);
    setMovType(type);
    setMovVal(0);
    setMovDate(hoje);
    setMovObs('');
    setMovError('');
  };

  const monthlyFallback = Math.max(0, state.settings.budgetAllocation.goalCents);

  return (
    <div className="col" style={{ gap: '0.9rem' }}>
      <div className="row-between">
        <h2 className="section-title">Metas, reservas e dívidas</h2>
        <button type="button" className="btn btn-primary btn-sm" onClick={() => openGoalEditor(null)}>
          <Plus size={15} aria-hidden="true" /> Nova meta
        </button>
      </div>

      {state.goals.length === 0 ? (
        <div className="card empty-state">
          <Target size={30} aria-hidden="true" />
          <span>Crie metas para reserva de emergência, viagens ou quitação de acordos.</span>
          <button type="button" className="btn btn-tonal btn-sm" onClick={() => openGoalEditor(null)}>
            Criar primeira meta
          </button>
        </div>
      ) : (
        state.goals.map((g) => {
          const res = calcularResumoMeta(g, state.goalLedger);
          const proj = calcularProjecaoMeta(g, state.goalLedger, monthlyFallback, hoje);
          return (
            <section key={g.id} className="card col" style={{ gap: '0.7rem' }}>
              <div className="row-between">
                <div>
                  <div className="row" style={{ gap: '0.45rem' }}>
                    <h3 style={{ fontSize: '1rem', fontWeight: 700 }}>{g.nome}</h3>
                    {g.isDivida ? <span className="badge badge-warn">Dívida</span> : null}
                    {res.isConcluida ? <span className="badge badge-ok">Concluída</span> : null}
                  </div>
                  <div className="text-muted" style={{ fontSize: '0.76rem', marginTop: 2 }}>
                    {formatResumoProjecao(proj, g.isDivida)}
                  </div>
                </div>
                <button type="button" className="icon-btn" aria-label={`Editar ${g.nome}`} onClick={() => openGoalEditor(g)}>
                  <Edit3 size={16} aria-hidden="true" />
                </button>
              </div>

              <div className="row-between" style={{ fontSize: '0.88rem' }}>
                <strong className="tnum">{formatBrlCents(res.saldoDisponivelResgateCents, ocultar)}</strong>
                <span className="text-muted tnum">
                  de {formatBrlCents(g.metaCents, ocultar)} ({res.percentualConcluido}%)
                </span>
              </div>

              <div className="progress-track">
                <div
                  className="progress-fill"
                  style={{
                    width: `${Math.min(100, res.percentualConcluido)}%`,
                    background: res.isConcluida ? 'var(--receita)' : g.isDivida ? 'var(--alerta)' : 'var(--info)',
                  }}
                />
              </div>

              <div className="row wrap text-muted tnum" style={{ gap: '0.75rem', fontSize: '0.74rem' }}>
                <span>Aportado: {formatBrlCents(res.totalAportadoCents, ocultar)}</span>
                <span>Retirado: {formatBrlCents(res.totalRetiradoCents, ocultar)}</span>
                {res.faltanteCents > 0 ? <span>Falta: {formatBrlCents(res.faltanteCents, ocultar)}</span> : null}
              </div>

              <div className="row wrap" style={{ gap: '0.45rem' }}>
                <button type="button" className="btn btn-tonal btn-sm" onClick={() => openMovModal(g, 'in')}>
                  <ArrowDownLeft size={14} aria-hidden="true" /> Aportar
                </button>
                <button type="button" className="btn btn-secondary btn-sm" onClick={() => openMovModal(g, 'out')}>
                  <ArrowUpRight size={14} aria-hidden="true" /> Resgatar
                </button>
                <button type="button" className="btn btn-ghost btn-sm" onClick={() => setHistoryGoal(g)}>
                  Histórico
                </button>
              </div>
            </section>
          );
        })
      )}

      {/* Modal Criar/Editar Meta */}
      <ModalDialog open={showGoalModal} onClose={() => setShowGoalModal(false)} title={editingGoal ? 'Editar meta' : 'Nova meta'}>
        <form
          className="col"
          style={{ gap: '0.8rem' }}
          onSubmit={(e) => {
            e.preventDefault();
            if (!gNome.trim() || gMeta <= 0) return;
            upsertGoal(
              {
                id: editingGoal?.id ?? generateId('goal-'),
                nome: gNome.trim(),
                metaCents: gMeta,
                isDivida: gDivida,
              },
              editingGoal ? 0 : gInit,
            );
            setShowGoalModal(false);
          }}
        >
          <div className="form-field">
            <label htmlFor="goal-nome">Nome *</label>
            <input id="goal-nome" className="input" value={gNome} onChange={(e) => setGNome(e.target.value)} required autoFocus />
          </div>
          <CentsInput label="Valor-alvo" valueCents={gMeta} onChangeCents={setGMeta} required />
          {!editingGoal ? <CentsInput label="Saldo inicial (opcional)" valueCents={gInit} onChangeCents={setGInit} /> : null}
          <label className="toggle-row card-subtle">
            <span style={{ fontSize: '0.86rem' }}>É um acordo / dívida a quitar</span>
            <input type="checkbox" checked={gDivida} onChange={(e) => setGDivida(e.target.checked)} />
          </label>
          <div className="row" style={{ justifyContent: editingGoal ? 'space-between' : 'flex-end', gap: '0.5rem' }}>
            {editingGoal ? (
              <button
                type="button"
                className="btn btn-danger btn-sm"
                onClick={() => {
                  deleteGoal(editingGoal);
                  setShowGoalModal(false);
                }}
              >
                <Trash2 size={14} aria-hidden="true" /> Excluir
              </button>
            ) : null}
            <div className="row" style={{ gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setShowGoalModal(false)}>Cancelar</button>
              <button type="submit" className="btn btn-primary">Salvar</button>
            </div>
          </div>
        </form>
      </ModalDialog>

      {/* Modal Aporte / Resgate */}
      <ModalDialog
        open={movGoal !== null}
        onClose={() => setMovGoal(null)}
        title={movType === 'in' ? `Aportar em ${movGoal?.nome ?? ''}` : `Resgatar de ${movGoal?.nome ?? ''}`}
        variant="center"
      >
        {movGoal ? (
          <form
            className="col"
            style={{ gap: '0.8rem' }}
            onSubmit={(e) => {
              e.preventDefault();
              if (movType === 'out') {
                const avail = calcularResumoMeta(movGoal, state.goalLedger).saldoDisponivelResgateCents;
                const err = validarResgateMeta(movVal, avail, ocultar);
                if (err) {
                  setMovError(err);
                  return;
                }
              } else if (movVal <= 0) {
                setMovError('Informe um valor maior que R$ 0,00.');
                return;
              }
              addGoalMovement(movGoal.id, movType === 'in' ? movVal : -movVal, movDate, movObs);
              setMovGoal(null);
            }}
          >
            <CentsInput label="Valor" valueCents={movVal} onChangeCents={(v) => { setMovVal(v); setMovError(''); }} required autoFocus />
            <div className="form-field">
              <label htmlFor="mov-date">Data</label>
              <input id="mov-date" type="date" className="input" value={movDate} onChange={(e) => setMovDate(e.target.value)} />
            </div>
            <div className="form-field">
              <label htmlFor="mov-obs">Observação (opcional)</label>
              <input id="mov-obs" className="input" value={movObs} onChange={(e) => setMovObs(e.target.value)} />
            </div>
            {movError ? <div className="input-error" role="alert">{movError}</div> : null}
            <div className="row" style={{ justifyContent: 'flex-end', gap: '0.5rem' }}>
              <button type="button" className="btn btn-secondary" onClick={() => setMovGoal(null)}>Cancelar</button>
              <button type="submit" className="btn btn-primary">Confirmar</button>
            </div>
          </form>
        ) : null}
      </ModalDialog>

      {/* Modal Histórico */}
      <ModalDialog open={historyGoal !== null} onClose={() => setHistoryGoal(null)} title={`Histórico · ${historyGoal?.nome ?? ''}`}>
        {historyGoal ? (
          <div className="col" style={{ gap: '0.5rem' }}>
            {state.goalLedger.filter((m) => m.goalId === historyGoal.id).length === 0 ? (
              <div className="empty-state">Nenhuma movimentação registrada.</div>
            ) : (
              state.goalLedger
                .filter((m) => m.goalId === historyGoal.id)
                .sort((a, b) => b.dataIso.localeCompare(a.dataIso))
                .map((m) => (
                  <div key={m.id} className="list-row">
                    <div className="list-row-body">
                      <div className="list-row-title">{m.observacao || (m.valorCents >= 0 ? 'Aporte' : 'Resgate')}</div>
                      <div className="list-row-meta">{formatDateBr(m.dataIso)}</div>
                    </div>
                    <span className={`tnum ${m.valorCents >= 0 ? 'text-receita' : 'text-despesa'}`} style={{ fontWeight: 700 }}>
                      {m.valorCents >= 0 ? '+' : '-'}{formatBrlCents(Math.abs(m.valorCents), ocultar)}
                    </span>
                    <button type="button" className="icon-btn" aria-label="Excluir movimentação" onClick={() => deleteGoalMovement(m)}>
                      <Trash2 size={15} aria-hidden="true" />
                    </button>
                  </div>
                ))
            )}
          </div>
        ) : null}
      </ModalDialog>
    </div>
  );
}
