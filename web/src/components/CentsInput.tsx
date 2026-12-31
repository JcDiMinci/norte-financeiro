import { useId } from 'react';
import { centsToMaskedInput, digitsToCents } from '../domain/money';

interface CentsInputProps {
  label: string;
  valueCents: number;
  onChangeCents: (cents: number) => void;
  id?: string;
  placeholder?: string;
  required?: boolean;
  hint?: string;
  error?: string;
  autoFocus?: boolean;
}

export function CentsInput({
  label,
  valueCents,
  onChangeCents,
  id,
  placeholder = '0,00',
  required = false,
  hint,
  error,
  autoFocus = false,
}: CentsInputProps) {
  const autoId = useId();
  const fieldId = id ?? autoId;
  const descId = error ? `${fieldId}-err` : hint ? `${fieldId}-hint` : undefined;

  return (
    <div className="form-field">
      <label htmlFor={fieldId}>
        {label}
        {required ? <span aria-hidden="true"> *</span> : null}
      </label>
      <div style={{ position: 'relative' }}>
        <span
          aria-hidden="true"
          style={{
            position: 'absolute',
            left: '0.8rem',
            top: '50%',
            transform: 'translateY(-50%)',
            color: 'var(--tx2)',
            fontWeight: 600,
            pointerEvents: 'none',
          }}
        >
          R$
        </span>
        <input
          id={fieldId}
          type="text"
          inputMode="numeric"
          enterKeyHint="next"
          className="input tnum"
          style={{ paddingLeft: '2.5rem', fontWeight: 600 }}
          value={valueCents > 0 ? centsToMaskedInput(valueCents) : ''}
          placeholder={placeholder}
          required={required}
          autoFocus={autoFocus}
          aria-invalid={error ? 'true' : undefined}
          aria-describedby={descId}
          onChange={(e) => {
            onChangeCents(digitsToCents(e.target.value));
          }}
        />
      </div>
      {error ? (
        <span id={`${fieldId}-err`} className="input-error" role="alert">
          {error}
        </span>
      ) : hint ? (
        <span id={`${fieldId}-hint`} className="list-row-meta">
          {hint}
        </span>
      ) : null}
    </div>
  );
}
