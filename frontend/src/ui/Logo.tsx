/**
 * Marque Sentinelle : un œil-lanterne. L'amande dessine la veille, la pupille safran la lampe
 * du veilleur, l'arc supérieur le toit de la guérite. Dessin original.
 */
export function Logo({ taille = 36 }: { taille?: number }) {
  return (
    <svg width={taille} height={taille} viewBox="0 0 40 40" aria-hidden="true" focusable="false">
      <defs>
        <linearGradient id="logo-fond" x1="0" y1="0" x2="1" y2="1">
          <stop offset="0" stopColor="#2b3a8f" />
          <stop offset="1" stopColor="#0c1330" />
        </linearGradient>
        <radialGradient id="logo-lampe" cx="0.5" cy="0.45" r="0.6">
          <stop offset="0" stopColor="#ffe2a1" />
          <stop offset="0.55" stopColor="#f2b544" />
          <stop offset="1" stopColor="#c97c08" />
        </radialGradient>
      </defs>
      <rect width="40" height="40" rx="11" fill="url(#logo-fond)" />
      <path d="M9 14.5c3.4-4.3 7-6.5 11-6.5s7.6 2.2 11 6.5" fill="none" stroke="#f2b544" strokeWidth="1.8" strokeLinecap="round" opacity="0.55" />
      <path d="M6.5 22c3.9-6.2 8.4-9.3 13.5-9.3S29.6 15.8 33.5 22c-3.9 6.2-8.4 9.3-13.5 9.3S10.4 28.2 6.5 22Z" fill="none" stroke="#f4efe6" strokeWidth="1.8" strokeLinejoin="round" />
      <circle cx="20" cy="22" r="5.2" fill="url(#logo-lampe)" />
      <circle cx="21.6" cy="20.4" r="1.3" fill="#fffaf0" opacity="0.9" />
    </svg>
  );
}
