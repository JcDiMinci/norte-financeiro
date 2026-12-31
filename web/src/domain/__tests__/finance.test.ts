import { describe, expect, it } from 'vitest';
import { buildMonthCsv, CURRENT_BACKUP_VERSION, exportBackupJson, parseAndValidateBackupJson } from '../backup';
import {
  activeFixedBillsOf,
  advanceFixedTransactionId,
  applyDistributionPreset,
  calcularOrcamentoMensal,
  percentsLargestRemainder,
} from '../budget';
import {
  calculateCreditLimitSummary,
  calculateInvoiceSummary,
  calculateProjectedCashExpensesCents,
  calculateRealizedExpensesCents,
  calcularFaturaSugerida,
  calcularPlanoParcelamento,
  gerarParcelasCredito,
} from '../creditCard';
import { calcularProjecaoMeta, calcularResumoMeta, validarResgateMeta } from '../goals';
import { createEmptyState, type CreditCard, type TransactionItem } from '../models';
import { formatBrlCents, parseMoneyToCents } from '../money';
import { calcularPlanoOrcamentoQuinzenal, calcularResumoMensal } from '../quinzena';

describe('MoneyUtil (centavos exatos)', () => {
  it('faz parse de formatos pt-BR e en-US corretamente', () => {
    expect(parseMoneyToCents('1.234,56')).toBe(123456);
    expect(parseMoneyToCents('R$ 50,5')).toBe(5050);
    expect(parseMoneyToCents('100')).toBe(10000);
    expect(parseMoneyToCents('1,234.56')).toBe(123456);
    expect(parseMoneyToCents('-10,25')).toBe(-1025);
    expect(parseMoneyToCents('abc')).toBeNull();
  });

  it('formata BRL e respeita modo ocultar', () => {
    expect(formatBrlCents(123456)).toContain('1.234,56');
    expect(formatBrlCents(123456, true)).toBe('R$ ••••');
  });
});

describe('Cartão de Crédito e Parcelamento', () => {
  it('calcula fatura sugerida em mês curto e quando fechamento > vencimento', () => {
    // Fevereiro não tem dia 30 -> fecha dia 28
    expect(calcularFaturaSugerida('2025-02-28', 30, 10)).toEqual({ year: 2025, month: 4 });
    // Fechamento 8, vencimento 15: compra dia 7 fica no mês atual; dia 8 vai para o próximo
    expect(calcularFaturaSugerida('2026-05-07', 8, 15)).toEqual({ year: 2026, month: 5 });
    expect(calcularFaturaSugerida('2026-05-08', 8, 15)).toEqual({ year: 2026, month: 6 });
  });

  it('divide parcelas em centavos sem perder resto', () => {
    const plan = calcularPlanoParcelamento(10000, 3); // R$ 100,00 em 3x
    expect(plan.valoresCents).toEqual([3333, 3333, 3334]);
    expect(plan.valoresCents.reduce((a, b) => a + b, 0)).toBe(10000);
    expect(plan.hasDifferentLastInstallment).toBe(true);
  });

  it('propaga crédito excedente entre faturas e calcula limite corretamente', () => {
    const card: CreditCard = {
      id: 'c1',
      nome: 'Nubank',
      diaFechamento: 8,
      diaVencimento: 15,
      isDefault: true,
      limiteCents: 100000,
      bankPresetId: 'NUBANK',
      colorHex: '',
      cardBrand: 'Mastercard',
      isArchived: false,
      customInitials: '',
      lastDigits: '1234',
    };
    const txs: TransactionItem[] = [
      {
        id: 't1',
        tipo: 'EXPENSE',
        nome: 'Compra Maio',
        valorCents: 30000,
        categoria: 'Compras e Pessoal',
        dataIso: '2026-05-01',
        formaPagamento: 'Crédito',
        status: 'PENDING',
        faturaYm: '2026-05',
        faturaDia: 15,
        installmentGroupId: '',
        cardId: 'c1',
        observacao: '',
        creditEntryType: 'PURCHASE',
        originInvoiceYm: '',
      },
      {
        id: 'adv1',
        tipo: 'EXPENSE',
        nome: 'Adiantamento',
        valorCents: 50000,
        categoria: 'Outros',
        dataIso: '2026-05-02',
        formaPagamento: 'Crédito',
        status: 'PAID',
        faturaYm: '2026-05',
        faturaDia: 15,
        installmentGroupId: '',
        cardId: 'c1',
        observacao: '',
        creditEntryType: 'ADVANCE',
        originInvoiceYm: '2026-05',
      },
      {
        id: 't2',
        tipo: 'EXPENSE',
        nome: 'Compra Junho',
        valorCents: 40000,
        categoria: 'Alimentação',
        dataIso: '2026-05-20',
        formaPagamento: 'Crédito',
        status: 'PENDING',
        faturaYm: '2026-06',
        faturaDia: 15,
        installmentGroupId: '',
        cardId: 'c1',
        observacao: '',
        creditEntryType: 'PURCHASE',
        originInvoiceYm: '',
      },
    ];
    const state = { ...createEmptyState(false), creditCards: [card], transactions: txs };
    const mai = calculateInvoiceSummary({ year: 2026, month: 5 }, state, 'c1', '2026-05-03');
    expect(mai.totalCents).toBe(0);
    expect(mai.excessCreditCents).toBe(20000);

    const jun = calculateInvoiceSummary({ year: 2026, month: 6 }, state, 'c1', '2026-05-03');
    expect(jun.previousCreditCents).toBe(20000);
    expect(jun.totalCents).toBe(20000);

    const limit = calculateCreditLimitSummary(state, 'c1', '2026-05-03');
    expect(limit?.usedLimitCents).toBe(20000);
    expect(limit?.availableLimitCents).toBe(80000);
  });

  it('evita dupla contagem em caixa realizado e projetado com CreditInvoicePayment', () => {
    const state = {
      ...createEmptyState(false),
      creditCards: [
        {
          id: 'c1', nome: 'Inter', diaFechamento: 8, diaVencimento: 15, isDefault: true,
          limiteCents: 500000, bankPresetId: 'INTER', colorHex: '', cardBrand: 'Mastercard',
          isArchived: false, customInitials: '', lastDigits: '4321',
        },
      ],
      transactions: [
        {
          id: 'tx-cred', tipo: 'EXPENSE' as const, nome: 'Mercado', valorCents: 25000,
          categoria: 'Alimentação', dataIso: '2026-05-03', formaPagamento: 'Crédito',
          status: 'PAID' as const, faturaYm: '2026-05', faturaDia: 15, installmentGroupId: '',
          cardId: 'c1', observacao: '', creditEntryType: 'PURCHASE' as const, originInvoiceYm: '',
        },
      ],
      creditInvoicePayments: [
        {
          id: 'cip-1', cardId: 'c1', invoiceYm: '2026-05', paymentDateIso: '2026-05-14',
          amountCents: 25000, kind: 'FULL' as const, paymentMethod: 'Pix',
          settledTransactionIds: ['tx-cred'], settledFixedBillKeys: [], generatedTransactionIds: [], observacao: '',
        },
      ],
    };
    const realized = calculateRealizedExpensesCents({ year: 2026, month: 5 }, state, state.transactions, []);
    const projected = calculateProjectedCashExpensesCents({ year: 2026, month: 5 }, state, state.transactions, [], '2026-05-14');
    expect(realized).toBe(25000);
    expect(projected).toBe(25000);
  });
});

describe('Orçamento e Quinzenas', () => {
  it('soma percentuais exatamente em 100%', () => {
    const pcts = percentsLargestRemainder([3333, 3333, 3334]);
    expect(pcts.reduce((a, b) => a + b, 0)).toBe(100);
  });

  it('distribui preset sugerido somando exatamente o disponível', () => {
    const alloc = applyDistributionPreset('suggested', 500000, 150000);
    const totalItems = Object.values(alloc.items).reduce((a, p) => a + p.plannedCents, 0);
    expect(alloc.goalCents + totalItems).toBe(350000);
    expect(alloc.items['Saúde']?.floorCents).toBe(alloc.items['Saúde']?.plannedCents);
  });

  it('calcula plano quinzenal com reserva da Q1 para fixas da Q2', () => {
    const st = createEmptyState(false);
    st.settings.salarioDia01Cents = 300000;
    st.settings.salarioDia15Cents = 100000;
    st.settings.diaPagamentoQ2 = 15;
    st.fixedBills = [
      { id: 'b1', nome: 'Aluguel', categoria: 'Moradia', valorCents: 150000, diaVencimento: 20, formaPagamento: 'Pix', inicioYm: '2026-05', fimYm: '', cardId: '' },
    ];
    const plan = calcularPlanoOrcamentoQuinzenal({ year: 2026, month: 5 }, st, '2026-05-05');
    expect(plan.reserveFromQ1ForQ2FixedCents).toBe(50000);
    const budget = calcularOrcamentoMensal({ year: 2026, month: 5 }, st, [], '2026-05-05');
    expect(budget.incomeCents).toBe(400000);
  });

  it('soma receitas fixas e respeita vigência e adiantamento de contas fixas', () => {
    const st = createEmptyState(false);
    const ym = { year: 2026, month: 5 };
    st.fixedIncomes = [
      { id: 'fi-1', nome: 'Salário Fixo', categoria: 'Salário', valorCents: 350000, diaRecebimento: 5, formaRecebimento: 'Pix', inicioYm: '2026-01', fimYm: '' },
      { id: 'fi-old', nome: 'Freela Antigo', categoria: 'Freelance', valorCents: 50000, diaRecebimento: 10, formaRecebimento: 'Pix', inicioYm: '2026-01', fimYm: '2026-04' },
    ];
    st.receivedFixedIncomeKeys = ['2026-05|fi-1'];
    st.fixedBills = [
      { id: 'b-ativa', nome: 'Internet', categoria: 'Moradia', valorCents: 12000, diaVencimento: 10, formaPagamento: 'Pix', inicioYm: '2026-01', fimYm: '', cardId: '' },
      { id: 'b-futura', nome: 'Curso', categoria: 'Educação', valorCents: 30000, diaVencimento: 12, formaPagamento: 'Pix', inicioYm: '2026-06', fimYm: '', cardId: '' },
      { id: 'b-encerrada', nome: 'Academia antiga', categoria: 'Academia', valorCents: 10000, diaVencimento: 15, formaPagamento: 'Pix', inicioYm: '2026-01', fimYm: '2026-04', cardId: '' },
      { id: 'b-adiantada', nome: 'Aluguel', categoria: 'Moradia', valorCents: 100000, diaVencimento: 20, formaPagamento: 'Pix', inicioYm: '2026-01', fimYm: '', cardId: '' },
    ];
    st.transactions = [
      {
        id: advanceFixedTransactionId(ym, 'b-adiantada'),
        tipo: 'EXPENSE',
        nome: 'Aluguel (adiantada 2026-05)',
        valorCents: 100000,
        categoria: 'Moradia',
        dataIso: '2026-04-28',
        formaPagamento: 'Pix',
        status: 'PAID',
        faturaYm: '',
        faturaDia: 0,
        installmentGroupId: '',
        cardId: '',
        observacao: '',
        creditEntryType: 'PURCHASE',
        originInvoiceYm: '',
      },
    ];

    const txsDoMes = st.transactions.filter((t) => t.dataIso.startsWith('2026-05'));
    const activeBills = activeFixedBillsOf(ym, st, txsDoMes, ym);
    expect(activeBills.map((b) => b.id)).toEqual(['b-ativa']);

    const resumo = calcularResumoMensal(ym, st, '2026-05-05', txsDoMes);
    expect(resumo.fixedIncomeTotalCents).toBe(350000);
    expect(resumo.recTotalCents).toBe(350000);
    expect(resumo.saldoRealizadoCents).toBe(350000);
    expect(resumo.fixTotalCents).toBe(12000);
    expect(resumo.saldoPrevistoCents).toBe(338000);
  });
});

describe('Metas', () => {
  it('valida resgate acima do disponível e projeta conclusão', () => {
    const goal = { id: 'g1', nome: 'Reserva', metaCents: 100000, isDivida: false };
    const ledger = [
      { id: 'm1', goalId: 'g1', valorCents: 40000, dataIso: '2026-04-01', observacao: 'Aporte' },
    ];
    expect(calcularResumoMeta(goal, ledger).percentualConcluido).toBe(40);
    expect(validarResgateMeta(50000, 40000)).toContain('Máximo');
    expect(validarResgateMeta(20000, 40000)).toBeNull();
    const proj = calcularProjecaoMeta(goal, ledger, 20000, '2026-05-01');
    expect(proj.isConcluida).toBe(false);
    expect(proj.mesesRestantes).toBeGreaterThan(0);
  });
});

describe('Backup JSON (compatibilidade Android v8) e CSV', () => {
  it('faz round-trip completo do schema v8 preservando dados e budgetAllocationJson', () => {
    const st = createEmptyState(false);
    st.settings.onboardingCompleted = true;
    st.settings.salarioDia01Cents = 250000;
    st.settings.budgetAllocation = applyDistributionPreset('50_30_20', 250000, 50000);
    st.transactions = gerarParcelasCredito({
      nome: 'Notebook',
      valorTotalCents: 300000,
      categoria: 'Trabalho',
      dataCompraIso: '2026-05-02',
      formaPagamento: 'Crédito',
      primeiraParcelaStatus: 'PENDING',
      primeiraFatura: { year: 2026, month: 5 },
      faturaDia: 15,
      totalParcelas: 3,
      cardId: 'c1',
    });

    const json = exportBackupJson(st, '2026-05-02');
    const raw = JSON.parse(json) as { version: number; settings: { budgetAllocationJson: string } };
    expect(raw.version).toBe(CURRENT_BACKUP_VERSION);
    expect(typeof raw.settings.budgetAllocationJson).toBe('string');

    const restored = parseAndValidateBackupJson(json);
    expect(restored.error).toBeNull();
    expect(restored.state?.transactions.length).toBe(3);
    expect(restored.state?.settings.salarioDia01Cents).toBe(250000);
    expect(restored.state?.settings.budgetAllocation.goalCents).toBe(st.settings.budgetAllocation.goalCents);
  });

  it('rejeita JSON inválido e sanitiza fórmulas no CSV', () => {
    expect(parseAndValidateBackupJson('{nao-valido').state).toBeNull();
    const st = createEmptyState(false);
    st.transactions = [
      {
        id: 't1', tipo: 'EXPENSE', nome: '=SUM(A1:A2)', valorCents: 1500, categoria: 'Outros',
        dataIso: '2026-05-01', formaPagamento: 'Pix', status: 'PAID', faturaYm: '', faturaDia: 0,
        installmentGroupId: '', cardId: '', observacao: '', creditEntryType: 'PURCHASE', originInvoiceYm: '',
      },
    ];
    const csv = buildMonthCsv({ year: 2026, month: 5 }, st, { year: 2026, month: 5 });
    expect(csv.startsWith('\uFEFF')).toBe(true);
    expect(csv).toContain("'=SUM(A1:A2)");
  });
});
