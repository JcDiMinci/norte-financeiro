export function BeatriceOverlay({ visible }: { visible: boolean }) {
  if (!visible) return null;
  const butterflies = [
    { x: '90%', y: '7%', size: 28, rot: -20 },
    { x: '4%', y: '42%', size: 24, rot: 18 },
    { x: '91%', y: '62%', size: 22, rot: -14 },
    { x: '6%', y: '86%', size: 26, rot: 24 },
  ];
  return (
    <div className="beatrice-overlay" aria-hidden="true">
      {butterflies.map((b, i) => (
        <svg
          key={i}
          width={b.size}
          height={b.size}
          viewBox="0 0 40 40"
          style={{
            position: 'absolute',
            left: b.x,
            top: b.y,
            transform: `rotate(${b.rot}deg)`,
            opacity: 0.16,
          }}
        >
          <path d="M20 20 C12 4, 2 8, 6 20 C9 25, 16 24, 20 22 Z" fill="#F7C948" stroke="#C88A14" strokeWidth="1.4" />
          <path d="M20 22 C13 26, 7 31, 12 36 C16 38, 19 30, 20 25 Z" fill="#F7C948" stroke="#C88A14" strokeWidth="1.4" />
          <path d="M20 20 C28 4, 38 8, 34 20 C31 25, 24 24, 20 22 Z" fill="#F7C948" stroke="#C88A14" strokeWidth="1.4" />
          <path d="M20 22 C27 26, 33 31, 28 36 C24 38, 21 30, 20 25 Z" fill="#F7C948" stroke="#C88A14" strokeWidth="1.4" />
          <line x1="20" y1="15" x2="20" y2="28" stroke="#9A6806" strokeWidth="2" strokeLinecap="round" />
        </svg>
      ))}
    </div>
  );
}
