export interface YearMonth {
  year: number;
  month: number; // 1..12
}

const MESES_EXTENSO = [
  'Janeiro', 'Fevereiro', 'Março', 'Abril', 'Maio', 'Junho',
  'Julho', 'Agosto', 'Setembro', 'Outubro', 'Novembro', 'Dezembro',
];

const MESES_ABREV = [
  'Jan', 'Fev', 'Mar', 'Abr', 'Mai', 'Jun',
  'Jul', 'Ago', 'Set', 'Out', 'Nov', 'Dez',
];

export function pad2(n: number): string {
  return String(Math.floor(Math.abs(n))).padStart(2, '0');
}

export function todayIso(): string {
  const now = new Date();
  return `${now.getFullYear()}-${pad2(now.getMonth() + 1)}-${pad2(now.getDate())}`;
}

export function currentYm(): YearMonth {
  const now = new Date();
  return { year: now.getFullYear(), month: now.getMonth() + 1 };
}

export function formatYm(ym: YearMonth): string {
  return `${ym.year}-${pad2(ym.month)}`;
}

export function parseYm(raw: string | null | undefined): YearMonth | null {
  if (!raw) return null;
  const clean = raw.trim();
  const m = /^(\d{4})-(\d{2})$/.exec(clean);
  if (!m) return null;
  const year = Number(m[1]);
  const month = Number(m[2]);
  if (!Number.isInteger(year) || !Number.isInteger(month) || month < 1 || month > 12) return null;
  return { year, month };
}

export function parseDateParts(raw: string | null | undefined): { year: number; month: number; day: number } | null {
  if (!raw) return null;
  const prefix = raw.trim().slice(0, 10);
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(prefix);
  if (!m) return null;
  const year = Number(m[1]);
  const month = Number(m[2]);
  const day = Number(m[3]);
  if (month < 1 || month > 12) return null;
  const maxDay = daysInMonth({ year, month });
  if (day < 1 || day > maxDay) return null;
  return { year, month, day };
}

export function sanitizeIsoDate(raw: string | null | undefined, fallback?: string): string {
  const parts = parseDateParts(raw);
  if (parts) return `${parts.year}-${pad2(parts.month)}-${pad2(parts.day)}`;
  return fallback ?? todayIso();
}

export function dateToYm(iso: string): YearMonth | null {
  const parts = parseDateParts(iso);
  if (!parts) return null;
  return { year: parts.year, month: parts.month };
}

export function ymFromIso(iso: string): YearMonth {
  return dateToYm(iso) ?? currentYm();
}

export function addMonths(ym: YearMonth, delta: number): YearMonth {
  const total = ym.year * 12 + (ym.month - 1) + delta;
  const year = Math.floor(total / 12);
  const month = ((total % 12) + 12) % 12 + 1;
  return { year, month };
}

export function compareYm(a: YearMonth, b: YearMonth): number {
  if (a.year !== b.year) return a.year - b.year;
  return a.month - b.month;
}

export function ymEquals(a: YearMonth, b: YearMonth): boolean {
  return a.year === b.year && a.month === b.month;
}

export function ymIsBefore(a: YearMonth, b: YearMonth): boolean {
  return compareYm(a, b) < 0;
}

export function ymIsAfter(a: YearMonth, b: YearMonth): boolean {
  return compareYm(a, b) > 0;
}

export function daysInMonth(ym: YearMonth): number {
  return new Date(ym.year, ym.month, 0).getDate();
}

export function ymAtDay(ym: YearMonth, day: number): string {
  const clamped = Math.max(1, Math.min(daysInMonth(ym), Math.floor(day)));
  return `${ym.year}-${pad2(ym.month)}-${pad2(clamped)}`;
}

/** 0 = Domingo, 1 = Segunda, ..., 6 = Sábado */
export function dayOfWeek(iso: string): number {
  const p = parseDateParts(iso);
  if (!p) return 1;
  return new Date(p.year, p.month - 1, p.day).getDay();
}

export function addDays(iso: string, deltaDays: number): string {
  const p = parseDateParts(iso);
  if (!p) return iso;
  const d = new Date(p.year, p.month - 1, p.day + deltaDays);
  return `${d.getFullYear()}-${pad2(d.getMonth() + 1)}-${pad2(d.getDate())}`;
}

export function daysBetween(startIso: string, endIso: string): number {
  const a = parseDateParts(startIso);
  const b = parseDateParts(endIso);
  if (!a || !b) return 0;
  const utcA = Date.UTC(a.year, a.month - 1, a.day);
  const utcB = Date.UTC(b.year, b.month - 1, b.day);
  return Math.round((utcB - utcA) / 86_400_000);
}

export function compareIsoDate(a: string, b: string): number {
  return a.slice(0, 10).localeCompare(b.slice(0, 10));
}

export function formatMesExtenso(ym: YearMonth): string {
  return `${MESES_EXTENSO[ym.month - 1] ?? ''} ${ym.year}`;
}

export function formatMesAbrev(ym: YearMonth): string {
  return MESES_ABREV[ym.month - 1] ?? '';
}

export function formatMesCurto(ym: YearMonth): string {
  return `${formatMesAbrev(ym)}/${String(ym.year).slice(-2)}`;
}

export function formatShortDayMonth(iso: string): string {
  const p = parseDateParts(iso);
  if (!p) return iso;
  return `${pad2(p.day)} ${formatMesAbrev({ year: p.year, month: p.month }).toLowerCase()}`;
}

export function formatDateBr(iso: string): string {
  const p = parseDateParts(iso);
  if (!p) return iso;
  return `${pad2(p.day)}/${pad2(p.month)}/${p.year}`;
}

export function dayOfMonth(iso: string, fallback = 1): number {
  return parseDateParts(iso)?.day ?? fallback;
}

export function calculateDaysUntilDue(today: string, targetYm: YearMonth, dueDay: number): number {
  const dueIso = ymAtDay(targetYm, dueDay);
  return daysBetween(today, dueIso);
}

export function generateId(prefix = ''): string {
  const raw = typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function'
    ? crypto.randomUUID()
    : `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
  return prefix ? `${prefix}${raw}` : raw;
}
