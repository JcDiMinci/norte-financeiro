import { useState } from 'react';
import { Share, Smartphone, X } from 'lucide-react';

const DISMISS_KEY = 'norte_ios_install_dismissed';

function isIosSafariNotStandalone(): boolean {
  if (typeof window === 'undefined') return false;
  const ua = window.navigator.userAgent;
  const isIos = /iPad|iPhone|iPod/.test(ua) || (window.navigator.platform === 'MacIntel' && window.navigator.maxTouchPoints > 1);
  const isStandalone =
    window.matchMedia('(display-mode: standalone)').matches ||
    (window.navigator as Navigator & { standalone?: boolean }).standalone === true;
  return isIos && !isStandalone;
}

export function IosInstallBanner() {
  const [dismissed, setDismissed] = useState<boolean>(() => {
    try {
      return localStorage.getItem(DISMISS_KEY) === '1';
    } catch {
      return false;
    }
  });

  if (dismissed || !isIosSafariNotStandalone()) return null;

  return (
    <div className="alert-box alert-info" style={{ justifyContent: 'space-between', alignItems: 'center' }}>
      <Smartphone size={20} aria-hidden="true" style={{ flexShrink: 0 }} />
      <div style={{ flex: 1 }}>
        <strong>Instalar no iPhone:</strong> toque em <Share size={13} aria-hidden="true" style={{ verticalAlign: 'middle' }} />{' '}
        <strong>Compartilhar</strong> e depois em <strong>"Adicionar à Tela de Início"</strong> para abrir em tela cheia e offline.
      </div>
      <button
        type="button"
        className="icon-btn"
        aria-label="Fechar aviso de instalação"
        onClick={() => {
          setDismissed(true);
          try {
            localStorage.setItem(DISMISS_KEY, '1');
          } catch {
            // ignore
          }
        }}
      >
        <X size={16} aria-hidden="true" />
      </button>
    </div>
  );
}
