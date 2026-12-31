import { useState } from 'react';
import { Delete, Lock } from 'lucide-react';

interface PinLockScreenProps {
  pinLength: number;
  onUnlock: (pin: string) => Promise<boolean>;
}

export function PinLockScreen({ pinLength, onUnlock }: PinLockScreenProps) {
  const [pin, setPin] = useState('');
  const [error, setError] = useState('');

  const handleDigit = async (digit: string) => {
    if (pin.length >= pinLength) return;
    setError('');
    const next = pin + digit;
    setPin(next);
    if (next.length === pinLength) {
      const ok = await onUnlock(next);
      if (!ok) {
        setError('PIN incorreto. Tente novamente.');
        setPin('');
      }
    }
  };

  return (
    <main className="pin-screen">
      <div
        style={{
          width: 68,
          height: 68,
          borderRadius: 20,
          background: 'var(--primary-container)',
          color: 'var(--on-primary-container)',
          display: 'flex',
          alignItems: 'center',
          justifyContent: 'center',
        }}
      >
        <Lock size={32} aria-hidden="true" />
      </div>
      <div>
        <h1 style={{ fontSize: '1.35rem', fontWeight: 700 }}>Norte Financeiro bloqueado</h1>
        <p className="text-muted" style={{ fontSize: '0.9rem', margin: '0.35rem 0 0' }}>
          Digite seu PIN de {pinLength} dígitos para visualizar seus dados.
        </p>
      </div>

      <div className="pin-dots" aria-label={`${pin.length} de ${pinLength} dígitos digitados`}>
        {Array.from({ length: pinLength }).map((_, i) => (
          <span key={i} className={`pin-dot ${i < pin.length ? 'filled' : ''}`} />
        ))}
      </div>

      {error ? (
        <div role="alert" className="text-despesa" style={{ fontSize: '0.88rem', fontWeight: 600 }}>
          {error}
        </div>
      ) : (
        <div style={{ height: '1.2rem' }} />
      )}

      <div className="pin-keypad">
        {['1', '2', '3', '4', '5', '6', '7', '8', '9'].map((d) => (
          <button key={d} type="button" className="pin-key tnum" onClick={() => void handleDigit(d)}>
            {d}
          </button>
        ))}
        <div />
        <button type="button" className="pin-key tnum" onClick={() => void handleDigit('0')}>
          0
        </button>
        <button
          type="button"
          className="pin-key"
          aria-label="Apagar último dígito"
          onClick={() => {
            setError('');
            setPin((p) => p.slice(0, -1));
          }}
        >
          <Delete size={22} aria-hidden="true" />
        </button>
      </div>
    </main>
  );
}
