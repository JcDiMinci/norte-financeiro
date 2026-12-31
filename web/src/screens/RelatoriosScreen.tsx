import { useMemo, useState } from 'react';
import { Download } from 'lucide-react';
import { CategoryBadge } from '../components/CategoryIcon';
import { categoryColorVar } from '../domain/categories';
import { formatMesAbrev, formatMesExtenso, todayIso, ymEquals, type YearMonth } from '../domain/date';
import { formatBrlCents } from '../domain/money';
import { effectiveYearMonth } from '../domain/models';
import {
  calcularCategoriasRelatorio,
  calcularComparativoMesAnterior,
  calcularEvolucao6Meses,
  calcularResumoAnual,
} from '../domain/reports';
import { useFinance } from '../store/FinanceContext';

const REPORT_TABS = ['Categorias', 'Evolução 6m', 'Comparativo', 'Anual'];

export function RelatoriosScreen({ mesAtual }: { mesAtual: YearMonth }) {
  const { state, exportCsv } = useFinance();
  const ocultar = state.settings.ocultarSaldos;
  const hoje = todayIso();
  const [tab, setTab] = useState(0);

  const txsDoMes = useMemo(
    () => state.transactions.filter((t) => ymEquals(effectiveYearMonth(t), mesAtual)),
    [state.transactions, mesAtual],
  );

  const categorias = useMemo(
    () => calcularCategoriasRelatorio(mesAtual, state, txsDoMes, hoje),
    [mesAtual, state, txsDoMes, hoje],
  );
  const totalCatCents = useMemo(() => categorias.reduce((a, r) => a + r.totalCents, 0), [categorias]);

  const evolucao = useMemo(
    () => calcularEvolucao6Meses(mesAtual, state, hoje),
    [mesAtual, state, hoje],
  );
  const maxEvo = Math.max(1, ...evolucao.flatMap((e) => [e.receitasCents, e.despesasCents]));

  const comparativo = useMemo(
    () => calcularComparativoMesAnterior(mesAtual, state, hoje),
    [mesAtual, state, hoje],
  );

  const anual = useMemo(
    () => calcularResumoAnual(mesAtual.year, state, hoje),
    [mesAtual.year, state, hoje],
  );

  // Arcos SVG do gráfico Donut
  const donutSegments = useMemo(() => {
    const r = 60;
    const circ = 2 * Math.PI * r;
    let offset = 0;
    return categorias.map((c) => {
      const frac = totalCatCents > 0 ? c.totalCents / totalCatCents : 0;
      const len = frac * circ;
      const seg = { key: c.category, color: categoryColorVar(c.categoryKey), len, offset, circ };
      offset += len;
      return seg;
    });
  }, [categorias, totalCatCents]);

  return (
    <div className="col" style={{ gap: '0.9rem' }}>
      <div className="row-between wrap" style={{ gap: '0.5rem' }}>
        <h2 className="section-title">Relatórios</h2>
        <button type="button" className="btn btn-secondary btn-sm" onClick={() => exportCsv(mesAtual)}>
          <Download size={15} aria-hidden="true" /> Exportar CSV
        </button>
      </div>

      <div className="chips-row" role="tablist">
        {REPORT_TABS.map((lbl, idx) => (
          <button key={lbl} type="button" role="tab" aria-selected={tab === idx} className={`chip ${tab === idx ? 'active' : ''}`} onClick={() => setTab(idx)}>
            {lbl}
          </button>
        ))}
      </div>

      {tab === 0 ? (
        <section className="card col" style={{ gap: '1rem' }}>
          {categorias.length === 0 ? (
            <div className="empty-state">Sem gastos registrados em {formatMesExtenso(mesAtual)}.</div>
          ) : (
            <>
              <div style={{ display: 'flex', justifyContent: 'center', position: 'relative', height: 170 }}>
                <svg width={170} height={170} viewBox="0 0 170 170" aria-label="Gráfico de gastos por categoria">
                  <circle cx={85} cy={85} r={60} fill="none" stroke="var(--card2)" strokeWidth={22} />
                  <g transform="rotate(-90 85 85)">
                    {donutSegments.map((s) => (
                      <circle
                        key={s.key}
                        cx={85}
                        cy={85}
                        r={60}
                        fill="none"
                        stroke={s.color}
                        strokeWidth={22}
                        strokeDasharray={`${s.len} ${s.circ - s.len}`}
                        strokeDashoffset={-s.offset}
                      />
                    ))}
                  </g>
                </svg>
                <div style={{ position: 'absolute', inset: 0, display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center' }}>
                  <span className="text-muted" style={{ fontSize: '0.72rem' }}>Total</span>
                  <strong className="tnum" style={{ fontSize: '0.95rem' }}>{formatBrlCents(totalCatCents, ocultar)}</strong>
                </div>
              </div>

              <div>
                {categorias.map((c) => {
                  const statusBadge = {
                    FIXED_PLANNED: { cls: 'badge-neutral', txt: 'Fixa' },
                    OK: { cls: 'badge-ok', txt: 'No teto' },
                    NEAR_LIMIT: { cls: 'badge-warn', txt: 'Perto do limite' },
                    OVER: { cls: 'badge-danger', txt: 'Estourado' },
                    UNBUDGETED: { cls: 'badge-neutral', txt: 'Sem teto' },
                  }[c.status];
                  return (
                    <div key={c.category} className="list-row">
                      <CategoryBadge categoryKey={c.categoryKey} />
                      <div className="list-row-body">
                        <div className="row" style={{ gap: '0.4rem' }}>
                          <span className="list-row-title">{c.category}</span>
                          <span className={`badge ${statusBadge.cls}`}>{statusBadge.txt}</span>
                        </div>
                        <div className="list-row-meta tnum">
                          {c.sharePercent}% do total
                          {c.fixedCents > 0 && c.variableSpentCents > 0
                            ? ` · Fixa ${formatBrlCents(c.fixedCents, ocultar)} + Var. ${formatBrlCents(c.variableSpentCents, ocultar)}`
                            : ''}
                        </div>
                      </div>
                      <strong className="list-row-amount tnum">{formatBrlCents(c.totalCents, ocultar)}</strong>
                    </div>
                  );
                })}
              </div>
            </>
          )}
        </section>
      ) : null}

      {tab === 1 ? (
        <section className="card col" style={{ gap: '0.85rem' }}>
          <h3 style={{ fontSize: '0.95rem' }}>Receitas × Despesas (6 meses)</h3>
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(6, 1fr)', gap: 10, alignItems: 'end', height: 150 }}>
            {evolucao.map((pt) => {
              const hRec = Math.max(3, Math.round((pt.receitasCents / maxEvo) * 110));
              const hDes = Math.max(3, Math.round((pt.despesasCents / maxEvo) * 110));
              return (
                <div key={`${pt.ym.year}-${pt.ym.month}`} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 6 }}>
                  <div style={{ display: 'flex', alignItems: 'end', gap: 3, height: 112 }}>
                    <div title={`Receitas: ${formatBrlCents(pt.receitasCents, ocultar)}`} style={{ width: 10, height: hRec, borderRadius: 4, background: 'var(--receita)' }} />
                    <div title={`Despesas: ${formatBrlCents(pt.despesasCents, ocultar)}`} style={{ width: 10, height: hDes, borderRadius: 4, background: 'var(--despesa)' }} />
                  </div>
                  <span style={{ fontSize: '0.72rem', color: 'var(--tx2)' }}>{formatMesAbrev(pt.ym)}</span>
                </div>
              );
            })}
          </div>
          <div className="row" style={{ gap: '1rem', fontSize: '0.78rem', justifyContent: 'center' }}>
            <span className="text-receita">● Receitas</span>
            <span className="text-despesa">● Despesas</span>
          </div>
        </section>
      ) : null}

      {tab === 2 ? (
        <section className="card col" style={{ gap: '0.85rem' }}>
          <h3 style={{ fontSize: '0.95rem' }}>
            {formatMesExtenso(comparativo.currentMonth)} vs {formatMesAbrev(comparativo.previousMonth)}/{comparativo.previousMonth.year}
          </h3>
          <div className="form-grid-2">
            <div className="card-subtle">
              <div className="text-muted" style={{ fontSize: '0.74rem' }}>Receitas</div>
              <div className="tnum" style={{ fontWeight: 700 }}>{formatBrlCents(comparativo.currentIncomeCents, ocultar)}</div>
              <div className={`tnum ${comparativo.incomeDeltaCents >= 0 ? 'text-receita' : 'text-despesa'}`} style={{ fontSize: '0.75rem' }}>
                {comparativo.incomeDeltaCents >= 0 ? '+' : ''}{formatBrlCents(comparativo.incomeDeltaCents, ocultar)}
                {comparativo.incomeDeltaPercent !== null ? ` (${comparativo.incomeDeltaPercent}%)` : ''}
              </div>
            </div>
            <div className="card-subtle">
              <div className="text-muted" style={{ fontSize: '0.74rem' }}>Despesas</div>
              <div className="tnum" style={{ fontWeight: 700 }}>{formatBrlCents(comparativo.currentExpensesCents, ocultar)}</div>
              <div className={`tnum ${comparativo.expensesDeltaCents <= 0 ? 'text-receita' : 'text-despesa'}`} style={{ fontSize: '0.75rem' }}>
                {comparativo.expensesDeltaCents >= 0 ? '+' : ''}{formatBrlCents(comparativo.expensesDeltaCents, ocultar)}
                {comparativo.expensesDeltaPercent !== null ? ` (${comparativo.expensesDeltaPercent}%)` : ''}
              </div>
            </div>
          </div>
          {comparativo.categoryDeltas.length > 0 ? (
            <div>
              {comparativo.categoryDeltas.map((d) => (
                <div key={d.category} className="list-row">
                  <CategoryBadge categoryKey={d.categoryKey} size={32} />
                  <div className="list-row-body">
                    <div className="list-row-title">{d.category}</div>
                    <div className="list-row-meta tnum">
                      Ant.: {formatBrlCents(d.previousCents, ocultar)} → Atual: {formatBrlCents(d.currentCents, ocultar)}
                    </div>
                  </div>
                  <span className={`tnum ${d.deltaCents <= 0 ? 'text-receita' : 'text-despesa'}`} style={{ fontWeight: 700, fontSize: '0.84rem' }}>
                    {d.deltaCents >= 0 ? '+' : ''}{formatBrlCents(d.deltaCents, ocultar)}
                  </span>
                </div>
              ))}
            </div>
          ) : (
            <div className="empty-state">Sem variações em relação ao mês anterior.</div>
          )}
        </section>
      ) : null}

      {tab === 3 ? (
        <section className="card col" style={{ gap: '0.75rem' }}>
          <h3 style={{ fontSize: '0.95rem' }}>Resumo de {anual.year} ({anual.activeMonthsCount} meses ativos)</h3>
          <div className="form-grid-2">
            <div className="card-subtle">
              <div className="text-muted" style={{ fontSize: '0.74rem' }}>Receitas</div>
              <strong className="tnum text-receita">{formatBrlCents(anual.totalIncomeCents, ocultar)}</strong>
            </div>
            <div className="card-subtle">
              <div className="text-muted" style={{ fontSize: '0.74rem' }}>Despesas</div>
              <strong className="tnum text-despesa">{formatBrlCents(anual.totalExpensesCents, ocultar)}</strong>
            </div>
            <div className="card-subtle">
              <div className="text-muted" style={{ fontSize: '0.74rem' }}>Média mensal gasto</div>
              <strong className="tnum">{formatBrlCents(anual.averageMonthlyExpenseCents, ocultar)}</strong>
            </div>
            <div className="card-subtle">
              <div className="text-muted" style={{ fontSize: '0.74rem' }}>Guardado em metas</div>
              <strong className="tnum text-primary">{formatBrlCents(anual.totalGoalSavedCents, ocultar)}</strong>
            </div>
          </div>
          <div className="row-between card-subtle">
            <span>Saldo líquido acumulado</span>
            <strong className={`tnum ${anual.netBalanceCents >= 0 ? 'text-receita' : 'text-despesa'}`}>
              {formatBrlCents(anual.netBalanceCents, ocultar)}
            </strong>
          </div>
        </section>
      ) : null}
    </div>
  );
}
