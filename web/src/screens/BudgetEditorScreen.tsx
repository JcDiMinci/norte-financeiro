import { useMemo, useState } from 'react';
import { ArrowLeftRight, Check, Minus, Plus, Sparkles } from 'lucide-react';
import { CentsInput } from '../components/CentsInput';
import { ModalDialog } from '../components/ModalDialog';
import {
  activeFixedBillsOf,
  applyDistributionPreset,
  baseIncomeCentsOf,
  buildSpendHistory,
  describeSuggestedPresetReason,
  moveBudgetCents,
  resolveEffectiveAllocation,
  STEP_CENTS,
  type DistributionPreset,
} from '../domain/budget';
import { getDisplayOrder, layerOfCategory } from '../domain/categories';
import { currentYm, todayIso, ymEquals, type YearMonth } from '../domain/date';
import { formatBrlCents } from '../domain/money';
import { effectiveYearMonth, type CategoryBudgetAllocation } from '../domain/models';
import { useFinance } from '../store/FinanceContext';

export function BudgetEditorModal({
  open,
  onClose,
  mesAtual,
}: {
  open: boolean;
  onClose: () => void;
  mesAtual: YearMonth;
}) {
  const { state, saveBudgetAllocation } = useFinance();
  const ocultar = state.settings.ocultarSaldos;
  const hoje = todayIso();

  const txsDoMes = useMemo(
    () => state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), mesAtual)),
    [state.transactions, mesAtual],
  );
  const incomeCents = useMemo(() => baseIncomeCentsOf(state, txsDoMes, mesAtual, currentYm()), [state, txsDoMes, mesAtual]);
  const fixedCents = useMemo(
    () => activeFixedBillsOf(mesAtual, state, txsDoMes, currentYm()).reduce((a, b) => a + b.valorCents, 0),
    [mesAtual, state, txsDoMes],
  );
  const available = Math.max(0, incomeCents - fixedCents);

  const [draft, setDraft] = useState<CategoryBudgetAllocation>(() =>
    resolveEffectiveAllocation(state.settings.budgetAllocation, incomeCents),
  );
  const [presetReason, setPresetReason] = useState('');
  const [showMoveModal, setShowMoveModal] = useState(false);
  const [moveFrom, setMoveFrom] = useState('Lazer e Assinaturas');
  const [moveTo, setMoveTo] = useState('META');
  const [moveAmount, setMoveAmount] = useState(0);

  const history = useMemo(() => buildSpendHistory(state.transactions, mesAtual), [state.transactions, mesAtual]);
  const currentSpend = useMemo(() => {
    const m: Record<string, number> = {};
    for (const tx of txsDoMes) {
      if (tx.tipo !== 'EXPENSE') continue;
      m[tx.categoria] = (m[tx.categoria] ?? 0) + tx.valorCents;
    }
    return m;
  }, [txsDoMes]);

  const variableCats = useMemo(
    () => getDisplayOrder(state.customCategories).filter((c) => layerOfCategory(c, state.customCategories) !== 'fixed'),
    [state.customCategories],
  );

  const varTotal = Object.values(draft.items).reduce((a, p) => a + Math.max(0, p.plannedCents), 0);
  const distributed = draft.goalCents + varTotal;
  const remaining = available - distributed;

  const essentialTotal = variableCats
    .filter((c) => layerOfCategory(c, state.customCategories) === 'essential')
    .reduce((a, c) => a + (draft.items[c]?.plannedCents ?? 0), 0);
  const flexibleTotal = varTotal - essentialTotal;

  const handlePreset = (preset: DistributionPreset) => {
    const next = applyDistributionPreset(preset, incomeCents, fixedCents, history, {
      hasActiveGoals: state.goals.length > 0,
      currentMonthSpendByCategory: currentSpend,
    });
    setDraft(next);
    if (preset === 'suggested') {
      setPresetReason(
        describeSuggestedPresetReason(incomeCents, fixedCents, history, {
          hasActiveGoals: state.goals.length > 0,
          currentMonthSpendByCategory: currentSpend,
        }),
      );
    } else if (preset === '50_30_20') {
      setPresetReason('Regra 50% essenciais (com fixas), 30% flexíveis e 20% metas.');
    } else {
      setPresetReason('Prioriza despesas essenciais (55%) sobre flexíveis (30%) e metas (15%).');
    }
  };

  const setCatCents = (cat: string, nextCents: number) => {
    const clamped = Math.max(0, Math.round(nextCents));
    setDraft((prev) => ({
      ...prev,
      items: {
        ...prev.items,
        [cat]: {
          plannedCents: clamped,
          floorCents: prev.items[cat]?.floorCents ?? null,
        },
      },
      legacyPercentages: null,
    }));
  };

  const handleSave = () => {
    const cleanedItems = Object.fromEntries(
      Object.entries(draft.items).filter(([, p]) => p.plannedCents > 0 || (p.floorCents ?? 0) > 0),
    );
    saveBudgetAllocation({ ...draft, items: cleanedItems, legacyPercentages: null }, varTotal);
    onClose();
  };

  return (
    <ModalDialog open={open} onClose={onClose} title="Editor de Orçamento">
      <div className="col" style={{ gap: '0.9rem' }}>
        <div className="card-subtle col" style={{ gap: '0.5rem' }}>
          <div className="row-between" style={{ fontSize: '0.82rem' }}>
            <span className="text-muted">Renda ({formatBrlCents(incomeCents, ocultar)}) - Fixas ({formatBrlCents(fixedCents, ocultar)})</span>
          </div>
          <div className="row-between">
            <div>
              <div className="text-muted" style={{ fontSize: '0.75rem' }}>Disponível</div>
              <div className="tnum" style={{ fontSize: '1.25rem', fontWeight: 800 }}>{formatBrlCents(available, ocultar)}</div>
            </div>
            <div style={{ textAlign: 'right' }}>
              <div className="text-muted" style={{ fontSize: '0.75rem' }}>{remaining < 0 ? 'Excedente' : 'Restante'}</div>
              <div className={`tnum ${remaining < 0 ? 'text-despesa' : remaining === 0 ? 'text-receita' : 'text-primary'}`} style={{ fontSize: '1.1rem', fontWeight: 700 }}>
                {formatBrlCents(Math.abs(remaining), ocultar)}
              </div>
            </div>
          </div>

          {available > 0 ? (
            <div className="stacked-bar" aria-label="Distribuição do orçamento">
              <div style={{ width: `${Math.min(100, (draft.goalCents * 100) / available)}%`, background: 'var(--info)' }} title="Metas" />
              <div style={{ width: `${Math.min(100, (essentialTotal * 100) / available)}%`, background: 'var(--primary)' }} title="Essenciais" />
              <div style={{ width: `${Math.min(100, (flexibleTotal * 100) / available)}%`, background: 'var(--alerta)' }} title="Flexíveis" />
            </div>
          ) : null}
          <div className="row wrap text-muted" style={{ fontSize: '0.74rem', gap: '0.75rem' }}>
            <span>● Metas: {formatBrlCents(draft.goalCents, ocultar)}</span>
            <span>● Essenciais: {formatBrlCents(essentialTotal, ocultar)}</span>
            <span>● Flexíveis: {formatBrlCents(flexibleTotal, ocultar)}</span>
          </div>
        </div>

        {/* Presets */}
        <div className="col" style={{ gap: '0.45rem' }}>
          <div className="row-between">
            <span style={{ fontSize: '0.82rem', fontWeight: 700 }}>Modelos prontos</span>
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => setShowMoveModal(true)}>
              <ArrowLeftRight size={14} aria-hidden="true" /> Mover saldo
            </button>
          </div>
          <div className="chips-row">
            <button type="button" className="chip" onClick={() => handlePreset('suggested')}>
              <Sparkles size={13} aria-hidden="true" /> Sugerido
            </button>
            <button type="button" className="chip" onClick={() => handlePreset('50_30_20')}>
              50 / 30 / 20
            </button>
            <button type="button" className="chip" onClick={() => handlePreset('essential_heavy')}>
              Foco em essenciais
            </button>
          </div>
          {presetReason ? (
            <div className="text-muted" style={{ fontSize: '0.78rem' }}>{presetReason}</div>
          ) : null}
        </div>

        {/* Metas */}
        <div className="card-subtle col" style={{ gap: '0.45rem' }}>
          <div className="row-between">
            <strong>Metas e Acordos</strong>
            <span className="tnum" style={{ fontWeight: 700, color: 'var(--info)' }}>{formatBrlCents(draft.goalCents, ocultar)}</span>
          </div>
          <div className="row" style={{ gap: '0.5rem' }}>
            <button
              type="button"
              className="icon-btn"
              aria-label="Diminuir metas em R$ 10"
              onClick={() => setDraft((p) => ({ ...p, goalCents: Math.max(0, p.goalCents - STEP_CENTS) }))}
            >
              <Minus size={16} aria-hidden="true" />
            </button>
            <input
              type="range"
              aria-label="Valor para metas"
              min={0}
              max={Math.max(available, draft.goalCents, 10000)}
              step={STEP_CENTS}
              value={draft.goalCents}
              onChange={(e) => setDraft((p) => ({ ...p, goalCents: Number(e.target.value) }))}
            />
            <button
              type="button"
              className="icon-btn"
              aria-label="Aumentar metas em R$ 10"
              onClick={() => setDraft((p) => ({ ...p, goalCents: p.goalCents + STEP_CENTS }))}
            >
              <Plus size={16} aria-hidden="true" />
            </button>
          </div>
        </div>

        {/* Categorias variáveis */}
        <div className="col" style={{ gap: '0.6rem' }}>
          {variableCats.map((cat) => {
            const val = draft.items[cat]?.plannedCents ?? 0;
            const floor = draft.items[cat]?.floorCents ?? null;
            const belowFloor = floor !== null && val < floor;
            const spent = currentSpend[cat] ?? 0;
            return (
              <div key={cat} className="card-subtle col" style={{ gap: '0.35rem' }}>
                <div className="row-between">
                  <div>
                    <strong style={{ fontSize: '0.88rem' }}>{cat}</strong>
                    {spent > 0 ? (
                      <div className="text-muted tnum" style={{ fontSize: '0.72rem' }}>
                        Gasto no mês: {formatBrlCents(spent, ocultar)}
                      </div>
                    ) : null}
                  </div>
                  <span className="tnum" style={{ fontWeight: 700 }}>{formatBrlCents(val, ocultar)}</span>
                </div>
                <div className="row" style={{ gap: '0.5rem' }}>
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label={`Diminuir ${cat} em R$ 10`}
                    onClick={() => setCatCents(cat, val - STEP_CENTS)}
                  >
                    <Minus size={16} aria-hidden="true" />
                  </button>
                  <input
                    type="range"
                    aria-label={`Orçamento de ${cat}`}
                    min={0}
                    max={Math.max(available, val, 10000)}
                    step={STEP_CENTS}
                    value={val}
                    onChange={(e) => setCatCents(cat, Number(e.target.value))}
                  />
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label={`Aumentar ${cat} em R$ 10`}
                    onClick={() => setCatCents(cat, val + STEP_CENTS)}
                  >
                    <Plus size={16} aria-hidden="true" />
                  </button>
                </div>
                {belowFloor ? (
                  <div className="text-alerta" style={{ fontSize: '0.74rem' }}>
                    Abaixo do piso sugerido ({formatBrlCents(floor, ocultar)}).
                  </div>
                ) : null}
              </div>
            );
          })}
        </div>

        <div className="text-muted" style={{ fontSize: '0.74rem' }}>
          Referência: {hoje} · O teto diário da Home é atualizado automaticamente ao salvar.
        </div>

        <div className="row" style={{ justifyContent: 'flex-end', gap: '0.5rem' }}>
          <button type="button" className="btn btn-secondary" onClick={onClose}>Cancelar</button>
          <button type="button" className="btn btn-primary" onClick={handleSave}>
            <Check size={16} aria-hidden="true" /> Salvar orçamento
          </button>
        </div>
      </div>

      <ModalDialog open={showMoveModal} onClose={() => setShowMoveModal(false)} title="Mover saldo" variant="center">
        <form
          className="col"
          style={{ gap: '0.75rem' }}
          onSubmit={(e) => {
            e.preventDefault();
            if (moveAmount <= 0) return;
            setDraft((prev) =>
              moveBudgetCents(prev, moveFrom, moveTo === 'META', moveAmount, moveTo === 'META' ? undefined : moveTo),
            );
            setMoveAmount(0);
            setShowMoveModal(false);
          }}
        >
          <div className="form-field">
            <label htmlFor="mv-from">Tirar de</label>
            <select id="mv-from" className="input" value={moveFrom} onChange={(e) => setMoveFrom(e.target.value)}>
              {variableCats.map((c) => (
                <option key={c} value={c}>{c} ({formatBrlCents(draft.items[c]?.plannedCents ?? 0, ocultar)})</option>
              ))}
            </select>
          </div>
          <div className="form-field">
            <label htmlFor="mv-to">Enviar para</label>
            <select id="mv-to" className="input" value={moveTo} onChange={(e) => setMoveTo(e.target.value)}>
              <option value="META">Metas e Acordos</option>
              {variableCats.filter((c) => c !== moveFrom).map((c) => <option key={c} value={c}>{c}</option>)}
            </select>
          </div>
          <CentsInput label="Valor a mover" valueCents={moveAmount} onChangeCents={setMoveAmount} required />
          <div className="row" style={{ justifyContent: 'flex-end', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" onClick={() => setShowMoveModal(false)}>Cancelar</button>
            <button type="submit" className="btn btn-primary">Mover</button>
          </div>
        </form>
      </ModalDialog>
    </ModalDialog>
  );
}
