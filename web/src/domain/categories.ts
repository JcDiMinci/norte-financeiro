import type { CategoryKey, CategoryLayer, CustomCategory, TransactionItem } from './models';

export const SELECTABLE_CUSTOM_ICON_KEYS: CategoryKey[] = [
  'alimentacao', 'cafe', 'transporte', 'veiculo', 'combustivel', 'saude',
  'academia', 'trabalho', 'educacao', 'moradia', 'manutencao', 'familia',
  'pet', 'lazer', 'jogos', 'assinaturas_fixas', 'compras', 'roupas',
  'beleza', 'presentes', 'viagem', 'tecnologia', 'impostos', 'outros',
];

export const BUILT_IN_EXPENSE_CATEGORIES = [
  'Moradia',
  'Alimentação',
  'Transporte',
  'Saúde',
  'Academia',
  'Trabalho',
  'Educação',
  'Lazer e Assinaturas',
  'Café',
  'Jogos',
  'Compras e Pessoal',
  'Outros',
];

export const BUILT_IN_DISPLAY_ORDER = [
  'Moradia',
  'Educação',
  'Alimentação',
  'Transporte',
  'Saúde',
  'Academia',
  'Trabalho',
  'Lazer e Assinaturas',
  'Café',
  'Jogos',
  'Compras e Pessoal',
  'Outros',
];

export const PAYMENT_METHODS = ['Pix', 'Crédito', 'Débito', 'Dinheiro'];

export const INCOME_CATEGORIES = [
  'Salário',
  'Benefício',
  'Renda Extra',
  'Freelance',
  'Bônus',
  'Reembolso',
  'Outros',
];

let customCategoriesSnapshot: CustomCategory[] = [];

export function stripAccentsLower(raw: string): string {
  return raw
    .trim()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase();
}

function escapeRegex(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function buildWholeTermRegex(terms: string[]): RegExp {
  const joined = [...terms]
    .sort((a, b) => b.length - a.length)
    .map(escapeRegex)
    .join('|');
  return new RegExp(`(?:^|[^\\p{L}\\p{N}])(?:${joined})(?:$|[^\\p{L}\\p{N}])`, 'u');
}

const SUGGESTION_RULES: Array<[string, RegExp]> = [
  ['Café', buildWholeTermRegex(['cafe', 'cafeteria', 'espresso', 'cappuccino', 'starbucks', 'coffee'])],
  ['Alimentação', buildWholeTermRegex([
    'agua de coco', 'supermercado', 'mercado', 'atacadao', 'assai', 'feira', 'hortifruti',
    'acougue', 'almoco', 'jantar', 'lanche', 'ifood', 'padaria', 'pizza', 'burger',
    'marmita', 'restaurante', 'pizzaria', 'hamburgueria', 'sushi', 'churrascaria', 'bar', 'bistro',
  ])],
  ['Transporte', buildWholeTermRegex([
    'gasolina', 'combustivel', 'uber', '99pop', '99 pop', '99 taxi', 'corrida 99',
    'onibus', 'posto', 'estacionamento', 'passagem', 'metro', 'pedagio',
  ])],
  ['Jogos', buildWholeTermRegex([
    'jogo', 'jogos', 'steam', 'psn', 'playstation', 'xbox', 'nintendo',
    'epic games', 'valorant', 'riot', 'game',
  ])],
  ['Lazer e Assinaturas', buildWholeTermRegex([
    'ao vivo', 'spotify', 'youtube', 'netflix', 'prime', 'icloud', 'google', 'disney',
    'max', 'chatgpt', 'gemini', 'cinema', 'show', 'ingresso', 'teatro', 'parque', 'viagem',
  ])],
  ['Moradia', buildWholeTermRegex([
    'internet', 'luz', 'energia', 'agua', 'aluguel', 'gas', 'botijao', 'tim', 'claro',
    'vivo', 'condominio', 'iptu',
  ])],
  ['Academia', buildWholeTermRegex([
    'academia', 'smartfit', 'smart fit', 'bluefit', 'crossfit', 'pilates',
    'natacao', 'musculacao', 'whey', 'suplemento', 'personal',
  ])],
  ['Saúde', buildWholeTermRegex([
    'farmacia', 'remedio', 'consulta', 'exame', 'dentista', 'medico', 'hospital',
  ])],
  ['Educação', buildWholeTermRegex([
    'faculdade', 'curso', 'livro', 'mensalidade', 'apostila', 'udemy', 'alura', 'escola',
  ])],
  ['Compras e Pessoal', buildWholeTermRegex([
    'barbearia', 'cabelo', 'corte', 'perfume', 'hidratante', 'shampoo', 'cosmetico',
    'unha', 'presente', 'aniversario', 'doacao', 'igreja', 'dizimo', 'roupa', 'tenis',
    'camisa', 'calca', 'sapato', 'monitor', 'mochila', 'loja', 'shopping',
  ])],
  ['Trabalho', buildWholeTermRegex([
    'escritorio', 'coworking', 'papelaria', 'impressao', 'xerox', 'cartucho', 'cracha', 'trabalho',
  ])],
  ['Transporte', buildWholeTermRegex(['99'])],
];

export function setCustomCategoriesSnapshot(categories: CustomCategory[]): void {
  const seen = new Set<string>();
  const filtered: CustomCategory[] = [];
  for (const cat of categories) {
    const clean = cat.nome.trim();
    if (!clean || isBuiltInExpenseCategory(clean)) continue;
    const key = clean.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    filtered.push({ ...cat, nome: clean });
  }
  customCategoriesSnapshot = filtered;
}

export function getCustomCategoriesSnapshot(): CustomCategory[] {
  return customCategoriesSnapshot;
}

export function isBuiltInExpenseCategory(raw: string): boolean {
  const clean = raw.trim().toLowerCase();
  return BUILT_IN_EXPENSE_CATEGORIES.some((c) => c.toLowerCase() === clean);
}

export function getExpenseCategories(custom?: CustomCategory[]): string[] {
  const list = custom ?? customCategoriesSnapshot;
  return [...BUILT_IN_EXPENSE_CATEGORIES, ...list.map((c) => c.nome)];
}

export function getDisplayOrder(custom?: CustomCategory[]): string[] {
  const list = custom ?? customCategoriesSnapshot;
  return [...BUILT_IN_DISPLAY_ORDER, ...list.map((c) => c.nome)];
}

export function normalizeIncomeCategory(raw: string): string {
  const clean = raw.trim();
  if (!clean) return 'Salário';
  switch (clean.toLowerCase()) {
    case 'salário':
    case 'salario':
      return 'Salário';
    case 'benefício':
    case 'beneficio':
    case 'vale':
    case 'va':
    case 'vr':
    case 'vale-alimentação':
    case 'vale-refeição':
    case 'vale-alimentacao':
    case 'vale-refeicao':
      return 'Benefício';
    case 'renda extra':
    case 'extra':
      return 'Renda Extra';
    case 'freelance':
    case 'freela':
      return 'Freelance';
    case 'bônus':
    case 'bonus':
    case '13º':
    case '13o':
    case 'décimo terceiro':
    case 'decimo terceiro':
      return 'Bônus';
    case 'reembolso':
      return 'Reembolso';
    case 'outros':
    case 'outras':
      return 'Outros';
    default:
      return INCOME_CATEGORIES.find((c) => c.toLowerCase() === clean.toLowerCase()) ?? clean;
  }
}

export function isSalaryIncome(tx: TransactionItem): boolean {
  if (tx.tipo !== 'INCOME') return false;
  if (tx.id.startsWith('sal-')) return true;
  const cat = tx.categoria.trim().toLowerCase();
  return cat === 'salário' || cat === 'salario';
}

export function normalizeCategory(raw: string, custom?: CustomCategory[]): string {
  const clean = raw.trim();
  if (!clean) return 'Outros';
  const low = clean.toLowerCase();
  switch (low) {
    case 'moradia':
    case 'moradia & casa':
      return 'Moradia';
    case 'alimentação':
    case 'alimentacao':
    case 'supermercado':
    case 'restaurantes & cafés':
    case 'restaurantes & cafes':
      return 'Alimentação';
    case 'transporte':
      return 'Transporte';
    case 'saúde':
    case 'saude':
    case 'saúde & farmácia':
    case 'saude & farmacia':
      return 'Saúde';
    case 'academia':
      return 'Academia';
    case 'trabalho':
      return 'Trabalho';
    case 'educação':
    case 'educacao':
      return 'Educação';
    case 'lazer e assinaturas':
    case 'assinaturas':
    case 'lazer & entretenimento':
      return 'Lazer e Assinaturas';
    case 'café':
    case 'cafe':
    case 'cafeteria':
      return 'Café';
    case 'jogos':
    case 'jogo':
    case 'games':
    case 'game':
      return 'Jogos';
    case 'compras e pessoal':
    case 'compras & vestuário':
    case 'compras & vestuario':
    case 'compras & lazer':
    case 'cuidados pessoais':
    case 'presentes & doações':
    case 'presentes & doacoes':
      return 'Compras e Pessoal';
    case 'outros':
    case 'outras':
      return 'Outros';
    default: {
      const builtIn = BUILT_IN_EXPENSE_CATEGORIES.find((c) => c.toLowerCase() === low);
      if (builtIn) return builtIn;
      const list = custom ?? customCategoriesSnapshot;
      const found = list.find((c) => c.nome.toLowerCase() === low);
      return found?.nome ?? 'Outros';
    }
  }
}

export function layerOfCategory(categoria: string, custom?: CustomCategory[]): CategoryLayer {
  const clean = categoria.trim().toLowerCase();
  const list = custom ?? customCategoriesSnapshot;
  const found = list.find((c) => c.nome.toLowerCase() === clean);
  if (found) return found.layer === 'essential' ? 'essential' : 'flexible';
  const norm = normalizeCategory(categoria, list);
  if (norm === 'Moradia' || norm === 'Educação') return 'fixed';
  if (['Alimentação', 'Transporte', 'Saúde', 'Academia', 'Trabalho'].includes(norm)) return 'essential';
  return 'flexible';
}

export function categoryKeyOf(
  categoria: string,
  comoContaFixa = false,
  custom?: CustomCategory[],
): CategoryKey {
  const clean = categoria.trim().toLowerCase();
  const list = custom ?? customCategoriesSnapshot;
  const found = list.find((c) => c.nome.toLowerCase() === clean);
  if (found) return found.iconKey;
  if (clean === 'metas e acordos' || clean === 'meta') return 'meta';
  if (
    ['receita', 'salário', 'salario', 'benefício', 'beneficio', 'renda extra', 'freelance', 'bônus', 'bonus', 'reembolso'].includes(clean)
  ) {
    return 'receita';
  }
  const norm = normalizeCategory(categoria, list);
  if (comoContaFixa && norm === 'Lazer e Assinaturas') return 'assinaturas_fixas';
  switch (norm) {
    case 'Moradia': return 'moradia';
    case 'Alimentação': return 'alimentacao';
    case 'Transporte': return 'transporte';
    case 'Saúde': return 'saude';
    case 'Academia': return 'academia';
    case 'Trabalho': return 'trabalho';
    case 'Educação': return 'educacao';
    case 'Lazer e Assinaturas': return 'lazer';
    case 'Café': return 'cafe';
    case 'Jogos': return 'jogos';
    case 'Compras e Pessoal': return 'compras';
    default: return 'outros';
  }
}

export function suggestCategory(nome: string): string | null {
  const normalized = stripAccentsLower(nome);
  if (!normalized) return null;
  const match = SUGGESTION_RULES.find(([, regex]) => regex.test(normalized));
  return match ? match[0] : null;
}

export function categoryColorVar(key: CategoryKey): string {
  switch (key) {
    case 'alimentacao':
    case 'cafe':
    case 'combustivel':
      return 'var(--c1-alimentacao)';
    case 'transporte':
    case 'veiculo':
    case 'viagem':
      return 'var(--cat-transporte)';
    case 'saude':
    case 'academia':
      return 'var(--cat-saude)';
    case 'trabalho':
    case 'tecnologia':
    case 'moradia':
      return 'var(--c2-moradia)';
    case 'lazer':
    case 'pet':
    case 'manutencao':
    case 'assinaturas_fixas':
      return 'var(--cat-lazer)';
    case 'jogos':
    case 'roupas':
    case 'educacao':
      return 'var(--c3-educacao)';
    case 'compras':
    case 'familia':
    case 'beleza':
    case 'presentes':
      return 'var(--cat-compras)';
    case 'meta':
      return 'var(--info)';
    case 'receita':
      return 'var(--receita)';
    default:
      return 'var(--c6-outros)';
  }
}
