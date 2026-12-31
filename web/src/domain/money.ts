const ALLOWED_CHARS_REGEX = /^[+-]?[0-9.,]+$/;
const PT_BR_MIXED_REGEX = /^[+-]?\d{1,3}(\.\d{3})+(,\d+)?$/;
const EN_US_MIXED_REGEX = /^[+-]?\d{1,3}(,\d{3})+(\.\d+)?$/;
const COMMA_DECIMAL_REGEX = /^[+-]?\d+(,\d+)?$/;
const DOT_DECIMAL_REGEX = /^[+-]?\d+(\.\d+)?$/;
const PT_BR_THOUSANDS_REGEX = /^[+-]?[1-9]\d{0,2}(\.\d{3})+$/;
const INTEGER_ONLY_REGEX = /^[+-]?\d+$/;

const MAX_ABS_CENTS = 99_999_999_999_999; // R$ 999.999.999.999,99

const brlFormatter = new Intl.NumberFormat('pt-BR', {
  style: 'currency',
  currency: 'BRL',
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

const numericFormatter = new Intl.NumberFormat('pt-BR', {
  minimumFractionDigits: 2,
  maximumFractionDigits: 2,
});

export function parseMoneyToCents(texto: string): number | null {
  const limpo = texto
    .trim()
    .replace(/R\$/gi, '')
    .replace(/\s+/g, '');
  if (!limpo || limpo.length > 32) return null;
  if (!ALLOWED_CHARS_REGEX.test(limpo)) return null;

  let normalizado: string;
  if (limpo.includes(',') && limpo.includes('.')) {
    if (limpo.lastIndexOf(',') > limpo.lastIndexOf('.')) {
      if (!PT_BR_MIXED_REGEX.test(limpo)) return null;
      normalizado = limpo.replace(/\./g, '').replace(',', '.');
    } else {
      if (!EN_US_MIXED_REGEX.test(limpo)) return null;
      normalizado = limpo.replace(/,/g, '');
    }
  } else if (limpo.includes(',')) {
    if (!COMMA_DECIMAL_REGEX.test(limpo)) return null;
    normalizado = limpo.replace(',', '.');
  } else if (limpo.includes('.')) {
    if (PT_BR_THOUSANDS_REGEX.test(limpo)) {
      normalizado = limpo.replace(/\./g, '');
    } else {
      if (!DOT_DECIMAL_REGEX.test(limpo)) return null;
      normalizado = limpo;
    }
  } else {
    if (!INTEGER_ONLY_REGEX.test(limpo)) return null;
    normalizado = limpo;
  }

  const sign = normalizado.startsWith('-') ? -1 : 1;
  const unsigned = normalizado.replace(/^[+-]/, '');
  const [intPart = '0', decPart = ''] = unsigned.split('.');
  const padded = (decPart + '000').slice(0, 3);
  const centsBase = Number(intPart) * 100 + Number(padded.slice(0, 2));
  const thirdDigit = Number(padded[2]);
  const rounded = thirdDigit >= 5 ? centsBase + 1 : centsBase;
  if (!Number.isFinite(rounded) || rounded > MAX_ABS_CENTS) return null;
  return sign === -1 && rounded > 0 ? -rounded : rounded;
}

export function formatBrlCents(cents: number, ocultar = false): string {
  if (ocultar) return 'R$ ••••';
  const safe = Math.round(Number.isFinite(cents) ? cents : 0);
  const normalized = Object.is(safe, -0) ? 0 : safe;
  return brlFormatter.format(normalized / 100);
}

export function formatNumericCents(cents: number, ocultar = false): string {
  if (ocultar) return '••••';
  const safe = Math.round(Number.isFinite(cents) ? cents : 0);
  const normalized = Object.is(safe, -0) ? 0 : safe;
  return numericFormatter.format(normalized / 100);
}

export function centsToMaskedInput(cents: number): string {
  const safe = Math.max(0, Math.round(Number.isFinite(cents) ? cents : 0));
  return numericFormatter.format(safe / 100);
}

export function digitsToCents(raw: string): number {
  const digits = raw.replace(/\D/g, '').slice(0, 14);
  if (!digits) return 0;
  return Math.min(MAX_ABS_CENTS, Number(digits));
}
