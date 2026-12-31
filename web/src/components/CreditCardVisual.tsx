import { resolveCardVisualSpec } from '../domain/banks';
import type { CreditCard } from '../domain/models';
import { formatBrlCents } from '../domain/money';

export function BankBadge({ card, size = 34 }: { card: CreditCard; size?: number }) {
  const spec = resolveCardVisualSpec(card);
  return (
    <span
      aria-hidden="true"
      style={{
        width: size,
        height: size,
        borderRadius: Math.round(size * 0.3),
        background: spec.containerColorHex,
        color: spec.accentColorHex ?? spec.contentColorHex,
        fontSize: Math.max(10, Math.round(size * 0.34)),
        fontWeight: 800,
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        flexShrink: 0,
        letterSpacing: '-0.02em',
      }}
    >
      {spec.monogram}
    </span>
  );
}

export function CreditCardVisual({
  card,
  usedCents = 0,
  hideValues = false,
  selected = false,
  onClick,
}: {
  card: CreditCard;
  usedCents?: number;
  hideValues?: boolean;
  selected?: boolean;
  onClick?: () => void;
}) {
  const spec = resolveCardVisualSpec(card);
  const avail = Math.max(0, card.limiteCents - usedCents);
  return (
    <button
      type="button"
      onClick={onClick}
      className="cc-visual"
      style={{
        border: selected ? '3px solid var(--primary)' : '1px solid rgba(255,255,255,0.18)',
        background: `radial-gradient(circle at 85% 15%, rgba(255,255,255,0.22), transparent 55%), ${spec.containerColorHex}`,
        color: spec.contentColorHex,
        textAlign: 'left',
        cursor: onClick ? 'pointer' : 'default',
      }}
    >
      <div className="row-between" style={{ width: '100%' }}>
        <div className="row" style={{ gap: '0.5rem' }}>
          <span
            style={{
              background: 'rgba(255,255,255,0.18)',
              padding: '0.2rem 0.5rem',
              borderRadius: 8,
              fontWeight: 800,
              fontSize: '0.75rem',
              color: spec.accentColorHex ?? spec.contentColorHex,
            }}
          >
            {spec.monogram}
          </span>
          <span style={{ fontWeight: 700, fontSize: '0.92rem' }}>{card.nome}</span>
        </div>
        {card.cardBrand ? (
          <span style={{ fontSize: '0.74rem', fontWeight: 700, opacity: 0.85 }}>{card.cardBrand}</span>
        ) : null}
      </div>

      <div className="row-between" style={{ width: '100%' }}>
        <span className="cc-chip" aria-hidden="true" />
        <span className="tnum" style={{ fontSize: '0.84rem', fontWeight: 600, opacity: 0.9 }}>
          {card.lastDigits ? `•••• ${card.lastDigits}` : `Venc. dia ${card.diaVencimento}`}
        </span>
      </div>

      <div className="row-between" style={{ width: '100%', fontSize: '0.74rem' }}>
        <div>
          <div style={{ opacity: 0.78 }}>Fecha {card.diaFechamento} · Vence {card.diaVencimento}</div>
          {card.limiteCents > 0 ? (
            <div className="tnum" style={{ fontWeight: 700, fontSize: '0.82rem', marginTop: 2 }}>
              Disp. {formatBrlCents(avail, hideValues)}
            </div>
          ) : (
            <div style={{ opacity: 0.78, marginTop: 2 }}>Sem limite definido</div>
          )}
        </div>
        {card.isDefault ? (
          <span style={{ background: 'rgba(0,0,0,0.22)', padding: '2px 7px', borderRadius: 999, fontSize: '0.68rem', fontWeight: 600 }}>
            Padrão
          </span>
        ) : null}
      </div>
    </button>
  );
}
