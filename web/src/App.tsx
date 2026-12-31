import { useState } from 'react';
import {
  BarChart3,
  ChevronLeft,
  ChevronRight,
  CreditCard,
  Eye,
  EyeOff,
  Flag,
  Home,
  List,
  Plus,
  Settings,
} from 'lucide-react';
import { BeatriceOverlay } from './components/BeatriceOverlay';
import { PinLockScreen } from './components/PinLockScreen';
import { ToastBar } from './components/ToastBar';
import { addMonths, currentYm, formatMesExtenso } from './domain/date';
import type { TransactionItem, TransactionType } from './domain/models';
import { AjustesModal } from './screens/AjustesModal';
import { BudgetEditorModal } from './screens/BudgetEditorScreen';
import { CreditoScreen } from './screens/CreditoScreen';
import { HomeScreen } from './screens/HomeScreen';
import { LancamentoModal, LancamentosScreen } from './screens/LancamentosScreen';
import { MetasScreen } from './screens/MetasScreen';
import { OnboardingScreen } from './screens/OnboardingScreen';
import { RelatoriosScreen } from './screens/RelatoriosScreen';
import { useFinance } from './store/FinanceContext';

const NAV_ITEMS = [
  { label: 'Início', icon: Home },
  { label: 'Lançamentos', icon: List },
  { label: 'Crédito', icon: CreditCard },
  { label: 'Metas', icon: Flag },
  { label: 'Relatórios', icon: BarChart3 },
];

export default function App() {
  const {
    state,
    resolvedTheme,
    toast,
    dismissToast,
    toggleOcultarSaldos,
    pinConfig,
    isLocked,
    unlockWithPin,
  } = useFinance();

  const [tab, setTab] = useState(0);
  const [lancSubTab, setLancSubTab] = useState(0);
  const [mesAtual, setMesAtual] = useState(currentYm);
  const [showSettings, setShowSettings] = useState(false);
  const [showBudget, setShowBudget] = useState(false);

  const [launchOpen, setLaunchOpen] = useState(false);
  const [launchType, setLaunchType] = useState<TransactionType>('EXPENSE');
  const [launchDefaultPay, setLaunchDefaultPay] = useState<string | undefined>(undefined);
  const [launchDefaultCardId, setLaunchDefaultCardId] = useState<string | undefined>(undefined);
  const [editingTx, setEditingTx] = useState<TransactionItem | null>(null);

  const openNewTx = (tipo: TransactionType, paymentMethod?: string, cardId?: string) => {
    setEditingTx(null);
    setLaunchType(tipo);
    setLaunchDefaultPay(paymentMethod);
    setLaunchDefaultCardId(cardId);
    setLaunchOpen(true);
  };

  if (state.isLoading) {
    return (
      <main className="pin-screen">
        <img src="./icons/icon-192.png" alt="Norte Financeiro" width={64} height={64} style={{ borderRadius: 18 }} />
        <p className="text-muted">Carregando seus dados locais…</p>
      </main>
    );
  }

  if (pinConfig && isLocked) {
    return <PinLockScreen pinLength={pinConfig.length} onUnlock={unlockWithPin} />;
  }

  if (!state.settings.onboardingCompleted) {
    return (
      <>
        <BeatriceOverlay visible={resolvedTheme === 'BEATRICE'} />
        <OnboardingScreen />
        <ToastBar toast={toast} onDismiss={dismissToast} />
      </>
    );
  }

  return (
    <div className="app-shell">
      <BeatriceOverlay visible={resolvedTheme === 'BEATRICE'} />

      <header className="top-bar">
        <div className="month-switcher">
          <button
            type="button"
            className="icon-btn"
            aria-label="Mês anterior"
            onClick={() => setMesAtual((m) => addMonths(m, -1))}
          >
            <ChevronLeft size={20} aria-hidden="true" />
          </button>
          <h1 className="month-title">{formatMesExtenso(mesAtual)}</h1>
          <button
            type="button"
            className="icon-btn"
            aria-label="Próximo mês"
            onClick={() => setMesAtual((m) => addMonths(m, 1))}
          >
            <ChevronRight size={20} aria-hidden="true" />
          </button>
        </div>

        <div className="top-actions">
          <button
            type="button"
            className="icon-btn"
            aria-label={state.settings.ocultarSaldos ? 'Mostrar valores' : 'Ocultar valores'}
            onClick={toggleOcultarSaldos}
          >
            {state.settings.ocultarSaldos ? <EyeOff size={20} aria-hidden="true" /> : <Eye size={20} aria-hidden="true" />}
          </button>
          <button
            type="button"
            className="icon-btn"
            aria-label="Abrir ajustes"
            onClick={() => setShowSettings(true)}
          >
            <Settings size={20} aria-hidden="true" />
          </button>
        </div>
      </header>

      <main className="app-main">
        {tab === 0 ? (
          <HomeScreen
            mesAtual={mesAtual}
            onOpenNewTx={(t) => openNewTx(t)}
            onOpenBudget={() => setShowBudget(true)}
            onGoToTab={(nextTab, sub) => {
              if (sub !== undefined) setLancSubTab(sub);
              setTab(nextTab);
            }}
          />
        ) : null}
        {tab === 1 ? (
          <LancamentosScreen
            mesAtual={mesAtual}
            subTab={lancSubTab}
            onSubTabChange={setLancSubTab}
            onEditTx={(tx) => {
              setEditingTx(tx);
              setLaunchType(tx.tipo);
              setLaunchOpen(true);
            }}
            onOpenNewTx={(t) => openNewTx(t)}
          />
        ) : null}
        {tab === 2 ? (
          <CreditoScreen
            mesAtual={mesAtual}
            onOpenNewCreditTx={(cid) => openNewTx('EXPENSE', 'Crédito', cid)}
            onEditTx={(tx) => {
              setEditingTx(tx);
              setLaunchType(tx.tipo);
              setLaunchOpen(true);
            }}
          />
        ) : null}
        {tab === 3 ? <MetasScreen /> : null}
        {tab === 4 ? <RelatoriosScreen mesAtual={mesAtual} /> : null}
      </main>

      {tab <= 2 ? (
        <button
          type="button"
          className="fab"
          aria-label="Novo lançamento"
          onClick={() => openNewTx('EXPENSE', tab === 2 ? 'Crédito' : undefined)}
        >
          <Plus size={26} aria-hidden="true" />
        </button>
      ) : null}

      <nav className="bottom-nav" aria-label="Navegação principal">
        {NAV_ITEMS.map((item, idx) => {
          const Icon = item.icon;
          const active = tab === idx;
          return (
            <button
              key={item.label}
              type="button"
              className={`nav-item ${active ? 'active' : ''}`}
              aria-current={active ? 'page' : undefined}
              onClick={() => setTab(idx)}
            >
              <span className="nav-pill">
                <Icon size={20} aria-hidden="true" />
              </span>
              <span>{item.label}</span>
            </button>
          );
        })}
      </nav>

      <LancamentoModal
        open={launchOpen}
        onClose={() => setLaunchOpen(false)}
        initialType={launchType}
        editingTx={editingTx}
        defaultPaymentMethod={launchDefaultPay}
        defaultCardId={launchDefaultCardId}
      />

      <BudgetEditorModal
        open={showBudget}
        onClose={() => setShowBudget(false)}
        mesAtual={mesAtual}
      />

      <AjustesModal
        open={showSettings}
        onClose={() => setShowSettings(false)}
        mesAtual={mesAtual}
      />

      <ToastBar toast={toast} onDismiss={dismissToast} />
    </div>
  );
}
