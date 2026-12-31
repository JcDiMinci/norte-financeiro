import { useRef, useState } from 'react';
import { Download, Lock, Plus, RotateCcw, Share, ShieldAlert, Trash2, Upload } from 'lucide-react';
import { CentsInput } from '../components/CentsInput';
import { ModalDialog } from '../components/ModalDialog';
import { SELECTABLE_CUSTOM_ICON_KEYS } from '../domain/categories';
import { formatYm, generateId, type YearMonth } from '../domain/date';
import { ALL_THEME_MODES, isMesColchao, type CategoryKey, type CategoryLayer } from '../domain/models';
import { useFinance } from '../store/FinanceContext';

export function AjustesModal({
  open,
  onClose,
  mesAtual,
}: {
  open: boolean;
  onClose: () => void;
  mesAtual: YearMonth;
}) {
  const {
    state,
    updateSettings,
    setThemeMode,
    toggleOcultarSaldos,
    upsertCustomCategory,
    deleteCustomCategory,
    pinConfig,
    setAppPin,
    removeAppPin,
    exportBackup,
    restoreBackup,
    hasSafetySnapshot,
    restoreLastSnapshot,
    exportCsv,
    resetAllData,
    showToast,
  } = useFinance();

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const [newCatNome, setNewCatNome] = useState('');
  const [newCatLayer, setNewCatLayer] = useState<CategoryLayer>('flexible');
  const [newCatIcon, setNewCatIcon] = useState<CategoryKey>('outros');
  const [pinDraft, setPinDraft] = useState('');
  const [confirmReset, setConfirmReset] = useState(false);

  const s = state.settings;
  const currentYmStr = formatYm(mesAtual);
  const colchaoAtivoNoMes = isMesColchao(s, currentYmStr);

  const toggleColchaoNoMes = (checked: boolean) => {
    const months = s.colchaoMeses
      .split(',')
      .map((m) => m.trim())
      .filter(Boolean);
    const set = new Set(months);
    if (checked) set.add(currentYmStr);
    else set.delete(currentYmStr);
    updateSettings({ colchaoMeses: Array.from(set).sort().join(', ') });
  };

  const handleImport = async (file: File | undefined) => {
    if (!file) return;
    const text = await file.text();
    const res = await restoreBackup(text);
    if (!res.ok) showToast(res.error ?? 'Backup inválido.');
  };

  return (
    <ModalDialog open={open} onClose={onClose} title="Ajustes">
      <div className="col" style={{ gap: '1rem' }}>
        <input
          ref={fileInputRef}
          type="file"
          accept="application/json,.json"
          className="visually-hidden"
          onChange={(e) => {
            void handleImport(e.target.files?.[0]);
            e.target.value = '';
          }}
        />

        {/* Renda e Ciclo */}
        <section className="card-subtle col" style={{ gap: '0.65rem' }}>
          <h2 className="section-title" style={{ fontSize: '0.92rem' }}>Renda e ciclo</h2>
          <div className="segmented">
            <button type="button" className={!s.mensalUnico ? 'active' : ''} onClick={() => updateSettings({ mensalUnico: false })}>
              Quinzenal
            </button>
            <button type="button" className={s.mensalUnico ? 'active' : ''} onClick={() => updateSettings({ mensalUnico: true })}>
              Mensal único
            </button>
          </div>
          {s.mensalUnico ? (
            <div className="form-grid-2">
              <CentsInput label="Salário mensal" valueCents={s.salarioDia01Cents} onChangeCents={(v) => updateSettings({ salarioDia01Cents: v })} />
              <div className="form-field">
                <label htmlFor="aj-d-unico">Dia pag.</label>
                <input id="aj-d-unico" type="number" min={1} max={31} className="input tnum" value={s.diaPagamentoUnico} onChange={(e) => updateSettings({ diaPagamentoUnico: Math.max(1, Math.min(31, Number(e.target.value) || 1)) })} />
              </div>
            </div>
          ) : (
            <>
              <div className="form-grid-2">
                <CentsInput label="Salário Q1" valueCents={s.salarioDia01Cents} onChangeCents={(v) => updateSettings({ salarioDia01Cents: v })} />
                <div className="form-field">
                  <label htmlFor="aj-dq1">Dia Q1</label>
                  <input id="aj-dq1" type="number" min={1} max={31} className="input tnum" value={s.diaPagamentoQ1} onChange={(e) => updateSettings({ diaPagamentoQ1: Math.max(1, Math.min(31, Number(e.target.value) || 1)) })} />
                </div>
              </div>
              <div className="form-grid-2">
                <CentsInput label="Salário Q2" valueCents={s.salarioDia15Cents} onChangeCents={(v) => updateSettings({ salarioDia15Cents: v })} />
                <div className="form-field">
                  <label htmlFor="aj-dq2">Dia Q2</label>
                  <input id="aj-dq2" type="number" min={2} max={31} className="input tnum" value={s.diaPagamentoQ2} onChange={(e) => updateSettings({ diaPagamentoQ2: Math.max(2, Math.min(31, Number(e.target.value) || 15)) })} />
                </div>
              </div>
            </>
          )}
        </section>

        {/* Colchão e Cartão padrão */}
        <section className="card-subtle col" style={{ gap: '0.65rem' }}>
          <h2 className="section-title" style={{ fontSize: '0.92rem' }}>Colchão e cartão padrão</h2>
          <CentsInput
            label="Valor do colchão (reserva extra)"
            valueCents={s.colchaoValorCents}
            onChangeCents={(v) => updateSettings({ colchaoValorCents: v })}
          />
          <label className="toggle-row">
            <span style={{ fontSize: '0.84rem' }}>Ativar colchão em {currentYmStr}</span>
            <input
              type="checkbox"
              checked={colchaoAtivoNoMes}
              onChange={(e) => toggleColchaoNoMes(e.target.checked)}
            />
          </label>
          <div className="form-field">
            <label htmlFor="aj-colchao-meses">Meses com colchão (AAAA-MM, separados por vírgula)</label>
            <input
              id="aj-colchao-meses"
              className="input tnum"
              placeholder="Ex.: 2026-01, 2026-02"
              value={s.colchaoMeses}
              onChange={(e) => updateSettings({ colchaoMeses: e.target.value })}
            />
          </div>
          <hr className="divider" />
          <div className="form-grid-2">
            <div className="form-field">
              <label htmlFor="aj-cc-fech">Fechamento padrão cartão</label>
              <input
                id="aj-cc-fech"
                type="number"
                min={1}
                max={31}
                className="input tnum"
                value={s.diaFechamentoCartao}
                onChange={(e) => updateSettings({ diaFechamentoCartao: Math.max(1, Math.min(31, Number(e.target.value) || 8)) })}
              />
            </div>
            <div className="form-field">
              <label htmlFor="aj-cc-venc">Vencimento padrão cartão</label>
              <input
                id="aj-cc-venc"
                type="number"
                min={1}
                max={31}
                className="input tnum"
                value={s.diaVencimentoCartao}
                onChange={(e) => updateSettings({ diaVencimentoCartao: Math.max(1, Math.min(31, Number(e.target.value) || 15)) })}
              />
            </div>
          </div>
        </section>

        {/* Aparência (6 temas) */}
        <section className="card-subtle col" style={{ gap: '0.6rem' }}>
          <h2 className="section-title" style={{ fontSize: '0.92rem' }}>Aparência</h2>
          <div className="col" style={{ gap: '0.45rem' }}>
            {ALL_THEME_MODES.map((t) => {
              const active = s.themeMode === t.code;
              return (
                <button
                  key={t.code}
                  type="button"
                  onClick={() => setThemeMode(t.code, true)}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '0.7rem',
                    padding: '0.55rem 0.7rem',
                    borderRadius: 12,
                    border: `1.5px solid ${active ? 'var(--primary)' : 'var(--line)'}`,
                    background: active ? 'var(--primary-container)' : 'var(--card)',
                    color: 'var(--tx)',
                    textAlign: 'left',
                    cursor: 'pointer',
                  }}
                >
                  <span style={{ width: 26, height: 26, borderRadius: 999, background: t.swatch, border: '1px solid rgba(0,0,0,0.12)', flexShrink: 0 }} />
                  <div style={{ flex: 1 }}>
                    <div style={{ fontWeight: 600, fontSize: '0.86rem' }}>{t.label}</div>
                    <div className="text-muted" style={{ fontSize: '0.72rem' }}>{t.subtitle}</div>
                  </div>
                </button>
              );
            })}
          </div>
        </section>

        {/* Categorias personalizadas */}
        <section className="card-subtle col" style={{ gap: '0.6rem' }}>
          <h2 className="section-title" style={{ fontSize: '0.92rem' }}>Categorias personalizadas</h2>
          <div className="form-grid-2">
            <input className="input" placeholder="Ex.: Pet, Streaming" value={newCatNome} onChange={(e) => setNewCatNome(e.target.value)} maxLength={32} />
            <select className="input" value={newCatLayer} onChange={(e) => setNewCatLayer(e.target.value as CategoryLayer)}>
              <option value="flexible">Flexível</option>
              <option value="essential">Essencial</option>
            </select>
          </div>
          <div className="row" style={{ gap: '0.5rem' }}>
            <select aria-label="Ícone da categoria" className="input" value={newCatIcon} onChange={(e) => setNewCatIcon(e.target.value as CategoryKey)}>
              {SELECTABLE_CUSTOM_ICON_KEYS.map((k) => <option key={k} value={k}>{k}</option>)}
            </select>
            <button
              type="button"
              className="btn btn-tonal btn-sm"
              onClick={() => {
                if (!newCatNome.trim()) return;
                upsertCustomCategory({ id: generateId('cat-'), nome: newCatNome.trim(), layer: newCatLayer, iconKey: newCatIcon });
                setNewCatNome('');
              }}
            >
              <Plus size={14} aria-hidden="true" /> Criar
            </button>
          </div>
          {state.customCategories.map((cat) => (
            <div key={cat.id} className="row-between" style={{ fontSize: '0.84rem' }}>
              <span>{cat.nome} ({cat.layer === 'essential' ? 'Essencial' : 'Flexível'})</span>
              <button type="button" className="icon-btn" aria-label={`Remover ${cat.nome}`} onClick={() => deleteCustomCategory(cat.id)}>
                <Trash2 size={15} aria-hidden="true" />
              </button>
            </div>
          ))}
        </section>

        {/* Privacidade & PIN */}
        <section className="card-subtle col" style={{ gap: '0.6rem' }}>
          <h2 className="section-title" style={{ fontSize: '0.92rem' }}>Privacidade e segurança</h2>
          <label className="toggle-row">
            <span style={{ fontSize: '0.86rem' }}>Ocultar valores (R$ ••••)</span>
            <input type="checkbox" checked={s.ocultarSaldos} onChange={toggleOcultarSaldos} />
          </label>
          <hr className="divider" />
          <div className="row" style={{ gap: '0.4rem' }}>
            <Lock size={16} aria-hidden="true" />
            <strong style={{ fontSize: '0.86rem' }}>Bloqueio por PIN local</strong>
          </div>
          {pinConfig ? (
            <div className="row-between">
              <span className="text-receita" style={{ fontSize: '0.82rem' }}>PIN de {pinConfig.length} dígitos ativo</span>
              <button type="button" className="btn btn-secondary btn-sm" onClick={() => void removeAppPin()}>Desativar</button>
            </div>
          ) : (
            <div className="row" style={{ gap: '0.5rem' }}>
              <input
                type="password"
                inputMode="numeric"
                className="input tnum"
                placeholder="4 a 6 dígitos"
                maxLength={6}
                value={pinDraft}
                onChange={(e) => setPinDraft(e.target.value.replace(/\D/g, '').slice(0, 6))}
              />
              <button
                type="button"
                className="btn btn-tonal btn-sm"
                onClick={() => {
                  if (pinDraft.length < 4) {
                    showToast('O PIN precisa ter de 4 a 6 dígitos.');
                    return;
                  }
                  void setAppPin(pinDraft);
                  setPinDraft('');
                }}
              >
                Ativar
              </button>
            </div>
          )}
        </section>

        {/* Backup & Dados */}
        <section className="card-subtle col" style={{ gap: '0.55rem' }}>
          <h2 className="section-title" style={{ fontSize: '0.92rem' }}>Backup e dados (100% offline)</h2>
          <p className="text-muted" style={{ margin: 0, fontSize: '0.78rem' }}>
            Compatível com o backup <strong>.json (v8)</strong> do app Android — você pode levar seus dados entre Android e iPhone.
            {s.lastBackupIso ? ` Último backup: ${s.lastBackupIso}.` : ''}
          </p>
          <div className="row wrap" style={{ gap: '0.45rem' }}>
            <button type="button" className="btn btn-primary btn-sm" onClick={exportBackup}>
              <Download size={14} aria-hidden="true" /> Exportar .json
            </button>
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => fileInputRef.current?.click()}>
              <Upload size={14} aria-hidden="true" /> Restaurar .json
            </button>
            <button type="button" className="btn btn-secondary btn-sm" onClick={() => exportCsv(mesAtual)}>
              CSV do mês
            </button>
            {hasSafetySnapshot ? (
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => void restoreLastSnapshot()}>
                <RotateCcw size={14} aria-hidden="true" /> Restaurar snapshot
              </button>
            ) : null}
          </div>
          <hr className="divider" />
          <button type="button" className="btn btn-danger btn-sm" onClick={() => setConfirmReset(true)}>
            <ShieldAlert size={14} aria-hidden="true" /> Limpar todos os dados
          </button>
        </section>

        {/* Como instalar no iPhone */}
        <section className="card-subtle col" style={{ gap: '0.4rem', fontSize: '0.8rem' }}>
          <strong style={{ fontSize: '0.88rem' }}>Como instalar no iPhone (iOS)</strong>
          <div>1. Abra esta página no <strong>Safari</strong>.</div>
          <div>
            2. Toque em <Share size={13} aria-hidden="true" style={{ verticalAlign: 'middle' }} /> <strong>Compartilhar</strong> →{' '}
            <strong>"Adicionar à Tela de Início"</strong>.
          </div>
          <div className="text-muted">O app abre em tela cheia, com ícone próprio e funciona sem internet.</div>
        </section>

        <div className="text-muted" style={{ fontSize: '0.74rem', textAlign: 'center', lineHeight: 1.5 }}>
          <strong>Norte Financeiro Web/PWA v1.1.0</strong><br />
          Desenvolvido por Jotape · Licença PolyForm Noncommercial 1.0.0<br />
          Uso exclusivamente gratuito e não comercial.
        </div>
      </div>

      <ModalDialog open={confirmReset} onClose={() => setConfirmReset(false)} title="Apagar todos os dados?" variant="center">
        <div className="col" style={{ gap: '0.85rem' }}>
          <p className="text-muted" style={{ margin: 0, fontSize: '0.88rem' }}>
            Um snapshot de segurança será salvo automaticamente antes de apagar, mas recomendamos exportar seu backup <strong>.json</strong> primeiro.
          </p>
          <div className="row" style={{ justifyContent: 'flex-end', gap: '0.5rem' }}>
            <button type="button" className="btn btn-secondary" autoFocus onClick={() => setConfirmReset(false)}>Cancelar</button>
            <button
              type="button"
              className="btn btn-danger"
              onClick={() => {
                void resetAllData();
                setConfirmReset(false);
                onClose();
              }}
            >
              Apagar tudo
            </button>
          </div>
        </div>
      </ModalDialog>
    </ModalDialog>
  );
}
