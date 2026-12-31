import { addDays, addMonths, currentYm, dateToYm, daysBetween, formatMesAbrev, parseDateParts, ymFromIso, type YearMonth } from './date';
import { formatBrlCents } from './money';
import { isInitialBalanceLedger, type GoalItem, type GoalLedgerItem } from './models';

const MAX_PROJECTION_MONTHS = 1200;

export interface GoalSummary {
  goalId: string;
  totalAportadoCents: number;
  totalRetiradoCents: number;
  saldoLiquidoCents: number;
  saldoDisponivelResgateCents: number;
  faltanteCents: number;
  percentualConcluido: number;
  isConcluida: boolean;
}

export interface GoalProjection {
  goalId: string;
  guardadoCents: number;
  faltanteCents: number;
  ritmoMensalEstimadoCents: number;
  mesesRestantes: number | null;
  dataEstimadaYm: YearMonth | null;
  isConcluida: boolean;
  baseadoEmHistorico: boolean;
  isPrazoTruncado: boolean;
}

export function calcularResumoMeta(goal: GoalItem, ledger: GoalLedgerItem[]): GoalSummary {
  let aportado = 0;
  let retirado = 0;
  for (const mov of ledger) {
    if (mov.goalId !== goal.id) continue;
    if (mov.valorCents > 0) aportado += mov.valorCents;
    else if (mov.valorCents < 0) retirado += Math.abs(mov.valorCents);
  }
  const liquido = aportado - retirado;
  const disponivel = Math.max(0, liquido);
  const meta = Math.max(0, goal.metaCents);
  const faltante = Math.max(0, meta - disponivel);
  const isConcluida = meta > 0 && disponivel >= meta;
  const pct = meta > 0 ? Math.min(999, Math.floor((disponivel * 100) / meta)) : 0;

  return {
    goalId: goal.id,
    totalAportadoCents: aportado,
    totalRetiradoCents: retirado,
    saldoLiquidoCents: liquido,
    saldoDisponivelResgateCents: disponivel,
    faltanteCents: faltante,
    percentualConcluido: pct,
    isConcluida,
  };
}

export function validarResgateMeta(
  valorResgateCents: number,
  saldoDisponivelCents: number,
  hideValues = false,
): string | null {
  const valor = Math.round(valorResgateCents);
  const disponivel = Math.max(0, Math.round(saldoDisponivelCents));
  if (valor <= 0) return 'Informe um valor maior que R$ 0,00.';
  if (disponivel <= 0) return 'Esta meta não possui saldo disponível para resgate.';
  if (valor > disponivel) {
    return `Resgate acima do saldo disponível. Máximo: ${formatBrlCents(disponivel, hideValues)}.`;
  }
  return null;
}

export function calcularProjecaoMeta(
  goal: GoalItem,
  ledger: GoalLedgerItem[],
  aporteMensalFallbackCents: number,
  hojeIso: string,
): GoalProjection {
  const resumo = calcularResumoMeta(goal, ledger);
  const guardado = resumo.saldoDisponivelResgateCents;
  const meta = Math.max(0, goal.metaCents);

  if (meta <= 0) {
    return {
      goalId: goal.id,
      guardadoCents: guardado,
      faltanteCents: 0,
      ritmoMensalEstimadoCents: 0,
      mesesRestantes: null,
      dataEstimadaYm: null,
      isConcluida: false,
      baseadoEmHistorico: false,
      isPrazoTruncado: false,
    };
  }

  const faltante = Math.max(0, meta - guardado);
  if (faltante <= 0) {
    return {
      goalId: goal.id,
      guardadoCents: guardado,
      faltanteCents: 0,
      ritmoMensalEstimadoCents: 0,
      mesesRestantes: 0,
      dataEstimadaYm: dateToYm(hojeIso) ?? currentYm(),
      isConcluida: true,
      baseadoEmHistorico: true,
      isPrazoTruncado: false,
    };
  }

  const limite = addDays(hojeIso, -90);
  const movsRecentes = ledger.filter((m) => {
    if (m.goalId !== goal.id || isInitialBalanceLedger(m)) return false;
    if (!parseDateParts(m.dataIso)) return false;
    const d = m.dataIso.slice(0, 10);
    return d >= limite && d <= hojeIso.slice(0, 10);
  });

  const somaRecente = movsRecentes.reduce((a, m) => a + m.valorCents, 0);
  const fallback = Math.max(0, aporteMensalFallbackCents);
  let ritmo = fallback;
  let usaHistorico = false;

  if (somaRecente > 0) {
    const primeira = movsRecentes.map((m) => m.dataIso.slice(0, 10)).sort()[0];
    const mesesDistintos = new Set(
      movsRecentes.filter((m) => m.valorCents > 0).map((m) => `${ymFromIso(m.dataIso).year}-${ymFromIso(m.dataIso).month}`),
    ).size;
    const diasBrutos = daysBetween(primeira, hojeIso);
    const diasCiclos = mesesDistintos >= 2 ? mesesDistintos * 30 : 30;
    const diasEfetivos = Math.max(30, Math.min(90, Math.max(diasBrutos, diasCiclos)));
    const media = Math.round((somaRecente * 30) / diasEfetivos);
    if (media > 0) {
      ritmo = media;
      usaHistorico = true;
    }
  }

  if (ritmo <= 0) {
    return {
      goalId: goal.id,
      guardadoCents: guardado,
      faltanteCents: faltante,
      ritmoMensalEstimadoCents: 0,
      mesesRestantes: null,
      dataEstimadaYm: null,
      isConcluida: false,
      baseadoEmHistorico: usaHistorico,
      isPrazoTruncado: false,
    };
  }

  const mesesBruto = Math.ceil(faltante / ritmo);
  const isTruncado = mesesBruto > MAX_PROJECTION_MONTHS;
  const meses = Math.max(1, Math.min(MAX_PROJECTION_MONTHS, mesesBruto));
  const dataEstimadaYm = addMonths(dateToYm(hojeIso) ?? currentYm(), meses);

  return {
    goalId: goal.id,
    guardadoCents: guardado,
    faltanteCents: faltante,
    ritmoMensalEstimadoCents: ritmo,
    mesesRestantes: meses,
    dataEstimadaYm,
    isConcluida: false,
    baseadoEmHistorico: usaHistorico,
    isPrazoTruncado: isTruncado,
  };
}

export function formatResumoProjecao(proj: GoalProjection, isDivida = false): string {
  if (proj.isConcluida) return isDivida ? 'Acordo quitado' : 'Meta concluída';
  if (proj.mesesRestantes === null) {
    return proj.faltanteCents <= 0 ? 'Defina um valor-alvo para a meta' : 'Sem ritmo de aporte definido';
  }
  if (proj.isPrazoTruncado) {
    return 'Previsão: acima de 100 anos (ritmo atual muito baixo)';
  }
  const ym = proj.dataEstimadaYm ?? currentYm();
  const prazo = proj.mesesRestantes === 1 ? '1 mês' : `${proj.mesesRestantes} meses`;
  return `Previsão: ${formatMesAbrev(ym)}/${ym.year} (~${prazo})`;
}
