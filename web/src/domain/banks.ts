import { stripAccentsLower } from './categories';
import type { CreditCard } from './models';

export interface BankPreset {
  id: string;
  displayName: string;
  monogram: string;
  containerColorHex: string;
  contentColorHex: string;
  accentColorHex?: string;
}

export interface CustomColorOption {
  hex: string;
  name: string;
  contentHex: string;
}

export interface ResolvedCardVisualSpec {
  preset: BankPreset;
  containerColorHex: string;
  contentColorHex: string;
  accentColorHex?: string;
  monogram: string;
  isDarkContainer: boolean;
}

export const CARD_BRANDS = ['Visa', 'Mastercard', 'Elo', 'Amex', 'Outra'];

export const CUSTOM_COLOR_PALETTE: CustomColorOption[] = [
  { hex: '#1E293B', name: 'Grafite', contentHex: '#FFFFFF' },
  { hex: '#A3E635', name: 'Matcha', contentHex: '#111111' },
  { hex: '#FDE047', name: 'Amarelo', contentHex: '#111111' },
  { hex: '#0F766E', name: 'Petróleo', contentHex: '#FFFFFF' },
  { hex: '#4F46E5', name: 'Índigo', contentHex: '#FFFFFF' },
  { hex: '#BE123C', name: 'Rubi', contentHex: '#FFFFFF' },
  { hex: '#B45309', name: 'Âmbar', contentHex: '#FFFFFF' },
  { hex: '#93C5FD', name: 'Céu', contentHex: '#111111' },
  { hex: '#C4B5FD', name: 'Lavanda', contentHex: '#111111' },
  { hex: '#27272A', name: 'Carvão', contentHex: '#FFFFFF' },
];

export const BANK_PRESETS: BankPreset[] = [
  { id: 'NUBANK', displayName: 'Nubank', monogram: 'NU', containerColorHex: '#820AD1', contentColorHex: '#FFFFFF' },
  { id: 'PICPAY', displayName: 'PicPay', monogram: 'PP', containerColorHex: '#11C76F', contentColorHex: '#111111' },
  { id: 'ITAU', displayName: 'Itaú', monogram: 'IT', containerColorHex: '#EC7000', contentColorHex: '#111111' },
  { id: 'INTER', displayName: 'Inter', monogram: 'IN', containerColorHex: '#FF7A00', contentColorHex: '#111111' },
  { id: 'BRADESCO', displayName: 'Bradesco', monogram: 'BR', containerColorHex: '#CC092F', contentColorHex: '#FFFFFF' },
  { id: 'SANTANDER', displayName: 'Santander', monogram: 'ST', containerColorHex: '#CC0000', contentColorHex: '#FFFFFF' },
  { id: 'BANCO_DO_BRASIL', displayName: 'Banco do Brasil', monogram: 'BB', containerColorHex: '#F8D117', contentColorHex: '#111111' },
  { id: 'CAIXA', displayName: 'Caixa', monogram: 'CX', containerColorHex: '#005CA9', contentColorHex: '#FFFFFF' },
  { id: 'C6', displayName: 'C6 Bank', monogram: 'C6', containerColorHex: '#18181B', contentColorHex: '#F4F5F2' },
  { id: 'MERCADO_PAGO', displayName: 'Mercado Pago', monogram: 'MP', containerColorHex: '#009EE3', contentColorHex: '#111111' },
  { id: 'PAGBANK', displayName: 'PagBank', monogram: 'PB', containerColorHex: '#00A859', contentColorHex: '#111111' },
  { id: 'BTG', displayName: 'BTG Pactual', monogram: 'BT', containerColorHex: '#001E62', contentColorHex: '#FFFFFF' },
  { id: 'BANCO_PAN', displayName: 'Banco Pan', monogram: 'PN', containerColorHex: '#00A8E8', contentColorHex: '#111111' },
  { id: 'XP', displayName: 'XP', monogram: 'XP', containerColorHex: '#111111', contentColorHex: '#FACC15' },
  { id: 'NEON', displayName: 'Neon', monogram: 'NE', containerColorHex: '#00A4D3', contentColorHex: '#111111' },
  { id: 'RECARGAPAY', displayName: 'RecargaPay', monogram: 'RP', containerColorHex: '#1D4ED8', contentColorHex: '#FFFFFF' },
  { id: 'SICOOB', displayName: 'Sicoob', monogram: 'SC', containerColorHex: '#003641', contentColorHex: '#FFFFFF' },
  { id: 'SICREDI', displayName: 'Sicredi', monogram: 'SI', containerColorHex: '#3FA110', contentColorHex: '#111111' },
  { id: 'CUSTOM', displayName: 'Personalizado', monogram: 'CC', containerColorHex: '#1E293B', contentColorHex: '#FFFFFF' },
];

export const CUSTOM_BANK_PRESET: BankPreset = BANK_PRESETS[BANK_PRESETS.length - 1];
const PRESET_MAP = new Map(BANK_PRESETS.map((p) => [p.id.toUpperCase(), p]));
const HEX_COLOR_REGEX = /^#[0-9A-Fa-f]{6}$/;

export function bankPresetById(id: string | null | undefined): BankPreset {
  const clean = (id ?? '').trim().toUpperCase();
  return PRESET_MAP.get(clean) ?? CUSTOM_BANK_PRESET;
}

export function searchBankPresets(query: string): BankPreset[] {
  const norm = stripAccentsLower(query);
  if (!norm) return BANK_PRESETS;
  const matches = BANK_PRESETS.filter(
    (p) =>
      p.id !== CUSTOM_BANK_PRESET.id &&
      (stripAccentsLower(p.displayName).includes(norm) ||
        stripAccentsLower(p.id).includes(norm) ||
        stripAccentsLower(p.monogram).includes(norm)),
  );
  return [...matches, CUSTOM_BANK_PRESET];
}

export function isValidHexColor(hex: string | null | undefined): boolean {
  if (!hex) return false;
  return HEX_COLOR_REGEX.test(hex.trim());
}

function parseRgb(hex: string): [number, number, number] | null {
  const clean = hex.trim().replace(/^#/, '');
  if (clean.length !== 6) return null;
  const r = parseInt(clean.slice(0, 2), 16);
  const g = parseInt(clean.slice(2, 4), 16);
  const b = parseInt(clean.slice(4, 6), 16);
  if ([r, g, b].some((v) => Number.isNaN(v))) return null;
  return [r, g, b];
}

export function relativeLuminance(hex: string): number {
  const rgb = parseRgb(hex);
  if (!rgb) return 0;
  const channel = (c: number) => {
    const s = c / 255;
    return s <= 0.03928 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4);
  };
  return 0.2126 * channel(rgb[0]) + 0.7152 * channel(rgb[1]) + 0.0722 * channel(rgb[2]);
}

export function contrastRatio(hexA: string, hexB: string): number {
  const a = relativeLuminance(hexA);
  const b = relativeLuminance(hexB);
  const lighter = Math.max(a, b);
  const darker = Math.min(a, b);
  return (lighter + 0.05) / (darker + 0.05);
}

export function bestContentColorHexFor(containerHex: string): string {
  return contrastRatio(containerHex, '#111111') >= contrastRatio(containerHex, '#FFFFFF')
    ? '#111111'
    : '#FFFFFF';
}

export function deriveMonogramFromName(name: string, fallback = 'CC'): string {
  const words = name
    .trim()
    .split(/\s+/)
    .map((w) => w.replace(/[^\p{L}\p{N}]/gu, ''))
    .filter(Boolean);
  if (words.length >= 2) return `${words[0][0]}${words[1][0]}`.toUpperCase();
  if (words.length === 1) return words[0].slice(0, 2).toUpperCase() || fallback;
  return fallback;
}

export function resolveCardVisualSpec(card: CreditCard): ResolvedCardVisualSpec {
  const preset = bankPresetById(card.bankPresetId);
  const isCustom = preset.id === CUSTOM_BANK_PRESET.id;
  const containerHex = isCustom && isValidHexColor(card.colorHex)
    ? card.colorHex.trim().toUpperCase()
    : preset.containerColorHex;
  const contentHex = isCustom && isValidHexColor(card.colorHex)
    ? bestContentColorHexFor(containerHex)
    : preset.contentColorHex;
  const monogram = isCustom
    ? card.customInitials.replace(/[^\p{L}\p{N}]/gu, '').slice(0, 2).toUpperCase() ||
      (card.nome.trim() ? deriveMonogramFromName(card.nome, preset.monogram) : preset.monogram)
    : preset.monogram;

  return {
    preset,
    containerColorHex: containerHex,
    contentColorHex: contentHex,
    accentColorHex: preset.accentColorHex,
    monogram,
    isDarkContainer: relativeLuminance(containerHex) < 0.08,
  };
}
