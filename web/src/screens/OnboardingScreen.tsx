import { useRef, useState } from 'react';
import { ArrowLeft, ArrowRight, Check, Plus, ShieldCheck, Trash2, Upload } from 'lucide-react';
import { CentsInput } from '../components/CentsInput';
import { getExpenseCategories } from '../domain/categories';
import { currentYm, formatYm, generateId } from '../domain/date';
import { formatBrlCents } from '../domain/money';
import { createDefaultSettings, type FixedBill, type GoalItem } from '../domain/models';
import { useFinance } from '../store/FinanceContext';

export function OnboardingScreen() {
  const { completeOnboarding, restoreBackup, showToast } = useFinance();
  const [step, setStep] = useState<0 | 1 | 2 | 3>(0);
  const [mensalUnico, setMensalUnico] = useState(false);
  const [sal01, setSal01] = useState(0);
  const [sal15, setSal15] = useState(0);
  const [diaUnico, setDiaUnico] = useState(5);
  const [diaQ1, setDiaQ1] = useState(1);
  const [diaQ2, setDiaQ2] = useState(15);
  const [lancarSalario, setLancarSalario] = useState(true);

  const [bills, setBills] = useState<FixedBill[]>([]);
  const [bNome, setBNome] = useState('');
  const [bVal, setBVal] = useState(0);
  const [bDia, setBDia] = useState(10);
  const [bCat, setBCat] = useState('Moradia');

  const [goals, setGoals] = useState<Array<{ goal: GoalItem; initialCents: number }>>([]);
  const [gNome, setGNome] = useState('');
  const [gMeta, setGMeta] = useState(0);
  const [gInit, setGInit] = useState(0);

  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const handleImportBackup = async (file: File | undefined) => {
    if (!file) return;
    const text = await file.text();
    const res = await restoreBackup(text);
    if (!res.ok) showToast(res.error ?? 'Arquivo inválido.');
  };

  const handleAddBill = () => {
    if (!bNome.trim() || bVal <= 0) return;
    setBills((prev) => [
      ...prev,
      {
        id: generateId('fix-'),
        nome: bNome.trim(),
        categoria: bCat,
        valorCents: bVal,
        diaVencimento: Math.max(1, Math.min(31, bDia)),
        formaPagamento: 'Pix',
        inicioYm: formatYm(currentYm()),
        fimYm: '',
        cardId: '',
      },
    ]);
    setBNome('');
    setBVal(0);
  };

  const handleAddGoal = () => {
    if (!gNome.trim() || gMeta <= 0) return;
    setGoals((prev) => [
      ...prev,
      {
        goal: {
          id: generateId('goal-'),
          nome: gNome.trim(),
          metaCents: gMeta,
          isDivida: false,
        },
        initialCents: gInit,
      },
    ]);
    setGNome('');
    setGMeta(0);
    setGInit(0);
  };

  const handleFinish = () => {
    const base = createDefaultSettings();
    completeOnboarding({
      settings: {
        ...base,
        mensalUnico,
        salarioDia01Cents: sal01,
        salarioDia15Cents: mensalUnico ? 0 : sal15,
        diaPagamentoUnico: Math.max(1, Math.min(31, diaUnico)),
        diaPagamentoQ1: Math.max(1, Math.min(31, diaQ1)),
        diaPagamentoQ2: Math.max(2, Math.min(31, diaQ2)),
        onboardingCompleted: true,
      },
      bills,
      goalsWithInitial: goals,
      lancarSalarioMesAtual: lancarSalario,
    });
  };

  return (
    <main className="app-shell" style={{ padding: 'max(1.5rem, env(safe-area-inset-top, 0px)) 1rem max(2rem, env(safe-area-inset-bottom, 0px))' }}>
      <input
        ref={fileInputRef}
        type="file"
        accept="application/json,.json"
        className="visually-hidden"
        onChange={(e) => {
          void handleImportBackup(e.target.files?.[0]);
          e.target.value = '';
        }}
      />

      {step === 0 ? (
        <section className="col" style={{ gap: '1.25rem', marginBlock: 'auto', paddingBlock: '1rem' }}>
          <div className="row" style={{ gap: '0.85rem' }}>
            <img
              src="./icons/icon-192.png"
              alt="Logo Norte Financeiro"
              width={64}
              height={64}
              style={{ borderRadius: 18, boxShadow: 'var(--shadow-card)' }}
            />
            <div>
              <h1 style={{ fontSize: '1.65rem', fontWeight: 700, letterSpacing: '-0.02em' }}>Norte Financeiro</h1>
              <p className="text-muted" style={{ margin: '0.2rem 0 0', fontSize: '0.9rem' }}>
                Organização quinzenal e mensal, 100% offline.
              </p>
            </div>
          </div>

          <div className="card col" style={{ gap: '0.75rem' }}>
            <div className="row" style={{ gap: '0.6rem' }}>
              <ShieldCheck size={22} className="text-receita" aria-hidden="true" />
              <strong>Privacidade total no seu aparelho</strong>
            </div>
            <p className="text-muted" style={{ margin: 0, fontSize: '0.88rem', lineHeight: 1.5 }}>
              Sem conta, sem nuvem, sem anúncios. Todos os dados ficam salvos localmente no seu iPhone ou navegador e são 100% compatíveis com o backup <strong>.json</strong> do app Android.
            </p>
          </div>

          <button type="button" className="btn btn-primary" style={{ minBlockSize: 52 }} onClick={() => setStep(1)}>
            Começar configuração <ArrowRight size={18} aria-hidden="true" />
          </button>

          <button
            type="button"
            className="btn btn-secondary"
            style={{ minBlockSize: 48 }}
            onClick={() => fileInputRef.current?.click()}
          >
            <Upload size={18} aria-hidden="true" /> Já tenho um backup .json (Android)
          </button>
        </section>
      ) : (
        <section className="col" style={{ gap: '1rem' }}>
          <div className="row-between">
            <button type="button" className="icon-btn" aria-label="Voltar" onClick={() => setStep((s) => (s - 1) as 0 | 1 | 2)}>
              <ArrowLeft size={20} aria-hidden="true" />
            </button>
            <span className="badge badge-info">Passo {step} de 3</span>
            <span style={{ width: 36 }} />
          </div>

          {step === 1 ? (
            <div className="card col" style={{ gap: '1rem' }}>
              <div>
                <h1 style={{ fontSize: '1.25rem' }}>Como você recebe?</h1>
                <p className="text-muted" style={{ margin: '0.25rem 0 0', fontSize: '0.86rem' }}>
                  Você pode ajustar tudo depois em Ajustes.
                </p>
              </div>
              <div className="segmented" role="group" aria-label="Modelo de recebimento">
                <button type="button" className={!mensalUnico ? 'active' : ''} onClick={() => setMensalUnico(false)}>
                  Quinzenal
                </button>
                <button type="button" className={mensalUnico ? 'active' : ''} onClick={() => setMensalUnico(true)}>
                  Mensal único
                </button>
              </div>

              {mensalUnico ? (
                <div className="col" style={{ gap: '0.75rem' }}>
                  <CentsInput label="Salário mensal líquido" valueCents={sal01} onChangeCents={setSal01} autoFocus />
                  <div className="form-field">
                    <label htmlFor="onb-dia-unico">Dia de pagamento</label>
                    <input
                      id="onb-dia-unico"
                      type="number"
                      min={1}
                      max={31}
                      className="input tnum"
                      value={diaUnico}
                      onChange={(e) => setDiaUnico(Number(e.target.value) || 1)}
                    />
                  </div>
                </div>
              ) : (
                <div className="col" style={{ gap: '0.75rem' }}>
                  <div className="form-grid-2">
                    <CentsInput label="1ª Quinzena" valueCents={sal01} onChangeCents={setSal01} autoFocus />
                    <div className="form-field">
                      <label htmlFor="onb-dia-q1">Dia Q1</label>
                      <input id="onb-dia-q1" type="number" min={1} max={31} className="input tnum" value={diaQ1} onChange={(e) => setDiaQ1(Number(e.target.value) || 1)} />
                    </div>
                  </div>
                  <div className="form-grid-2">
                    <CentsInput label="2ª Quinzena" valueCents={sal15} onChangeCents={setSal15} />
                    <div className="form-field">
                      <label htmlFor="onb-dia-q2">Dia Q2</label>
                      <input id="onb-dia-q2" type="number" min={2} max={31} className="input tnum" value={diaQ2} onChange={(e) => setDiaQ2(Number(e.target.value) || 15)} />
                    </div>
                  </div>
                </div>
              )}

              <label className="toggle-row card-subtle">
                <span style={{ fontSize: '0.86rem', fontWeight: 500 }}>Lançar salário do mês atual automaticamente</span>
                <input type="checkbox" checked={lancarSalario} onChange={(e) => setLancarSalario(e.target.checked)} />
              </label>

              <button type="button" className="btn btn-primary" onClick={() => setStep(2)}>
                Continuar <ArrowRight size={18} aria-hidden="true" />
              </button>
            </div>
          ) : null}

          {step === 2 ? (
            <div className="card col" style={{ gap: '1rem' }}>
              <div>
                <h1 style={{ fontSize: '1.25rem' }}>Contas fixas (opcional)</h1>
                <p className="text-muted" style={{ margin: '0.25rem 0 0', fontSize: '0.86rem' }}>
                  Aluguel, internet, faculdade, streaming…
                </p>
              </div>
              <div className="col" style={{ gap: '0.65rem' }}>
                <div className="form-field">
                  <label htmlFor="onb-b-nome">Nome da conta</label>
                  <input id="onb-b-nome" className="input" placeholder="Ex.: Aluguel" value={bNome} onChange={(e) => setBNome(e.target.value)} />
                </div>
                <div className="form-grid-2">
                  <CentsInput label="Valor" valueCents={bVal} onChangeCents={setBVal} />
                  <div className="form-field">
                    <label htmlFor="onb-b-dia">Vence dia</label>
                    <input id="onb-b-dia" type="number" min={1} max={31} className="input tnum" value={bDia} onChange={(e) => setBDia(Number(e.target.value) || 10)} />
                  </div>
                </div>
                <div className="form-field">
                  <label htmlFor="onb-b-cat">Categoria</label>
                  <select id="onb-b-cat" className="input" value={bCat} onChange={(e) => setBCat(e.target.value)}>
                    {getExpenseCategories().map((c) => (
                      <option key={c} value={c}>{c}</option>
                    ))}
                  </select>
                </div>
                <button type="button" className="btn btn-tonal" onClick={handleAddBill}>
                  <Plus size={18} aria-hidden="true" /> Adicionar conta
                </button>
              </div>

              {bills.length > 0 ? (
                <div>
                  {bills.map((b) => (
                    <div key={b.id} className="list-row">
                      <div className="list-row-body">
                        <div className="list-row-title">{b.nome}</div>
                        <div className="list-row-meta">{b.categoria} · Dia {b.diaVencimento}</div>
                      </div>
                      <span className="tnum" style={{ fontWeight: 700 }}>{formatBrlCents(b.valorCents)}</span>
                      <button type="button" className="icon-btn" aria-label={`Remover ${b.nome}`} onClick={() => setBills((p) => p.filter((x) => x.id !== b.id))}>
                        <Trash2 size={16} aria-hidden="true" />
                      </button>
                    </div>
                  ))}
                </div>
              ) : null}

              <button type="button" className="btn btn-primary" onClick={() => setStep(3)}>
                Continuar <ArrowRight size={18} aria-hidden="true" />
              </button>
            </div>
          ) : null}

          {step === 3 ? (
            <div className="card col" style={{ gap: '1rem' }}>
              <div>
                <h1 style={{ fontSize: '1.25rem' }}>Metas e reservas (opcional)</h1>
                <p className="text-muted" style={{ margin: '0.25rem 0 0', fontSize: '0.86rem' }}>
                  Reserva de emergência, viagem ou quitação de dívida.
                </p>
              </div>
              <div className="col" style={{ gap: '0.65rem' }}>
                <div className="form-field">
                  <label htmlFor="onb-g-nome">Nome da meta</label>
                  <input id="onb-g-nome" className="input" placeholder="Ex.: Reserva de emergência" value={gNome} onChange={(e) => setGNome(e.target.value)} />
                </div>
                <div className="form-grid-2">
                  <CentsInput label="Valor-alvo" valueCents={gMeta} onChangeCents={setGMeta} />
                  <CentsInput label="Já guardado" valueCents={gInit} onChangeCents={setGInit} />
                </div>
                <button type="button" className="btn btn-tonal" onClick={handleAddGoal}>
                  <Plus size={18} aria-hidden="true" /> Adicionar meta
                </button>
              </div>

              {goals.length > 0 ? (
                <div>
                  {goals.map(({ goal, initialCents }) => (
                    <div key={goal.id} className="list-row">
                      <div className="list-row-body">
                        <div className="list-row-title">{goal.nome}</div>
                        <div className="list-row-meta tnum">Inicial: {formatBrlCents(initialCents)}</div>
                      </div>
                      <span className="tnum" style={{ fontWeight: 700 }}>{formatBrlCents(goal.metaCents)}</span>
                      <button type="button" className="icon-btn" aria-label={`Remover ${goal.nome}`} onClick={() => setGoals((p) => p.filter((x) => x.goal.id !== goal.id))}>
                        <Trash2 size={16} aria-hidden="true" />
                      </button>
                    </div>
                  ))}
                </div>
              ) : null}

              <button type="button" className="btn btn-primary" onClick={handleFinish}>
                <Check size={18} aria-hidden="true" /> Finalizar e abrir app
              </button>
            </div>
          ) : null}
        </section>
      )}
    </main>
  );
}
