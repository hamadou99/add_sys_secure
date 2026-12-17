import type { SVGProps } from 'react';

const TRACES = {
  tableau: 'M4 13h6V4H4v9Zm0 7h6v-5H4v5Zm10 0h6v-9h-6v9Zm0-16v5h6V4h-6Z',
  alerte: 'M12 3 2.5 19.5h19L12 3Zm0 6v5m0 3v.5',
  boite: 'M4 7l8-4 8 4v10l-8 4-8-4V7Zm0 0 8 4 8-4M12 11v10',
  loupe: 'M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14Zm5-2 4.5 4.5',
  engrenage:
    'M12 15.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7Zm7.4-3.5c0-.5 0-.9-.1-1.4l2-1.5-2-3.4-2.3 1a7.4 7.4 0 0 0-2.4-1.4L14.3 3h-4l-.3 2.4c-.9.3-1.7.8-2.4 1.4l-2.3-1-2 3.4 2 1.5a7.3 7.3 0 0 0 0 2.8l-2 1.5 2 3.4 2.3-1c.7.6 1.5 1.1 2.4 1.4l.3 2.4h4l.3-2.4c.9-.3 1.7-.8 2.4-1.4l2.3 1 2-3.4-2-1.5c.1-.5.1-.9.1-1.4Z',
  journal: 'M6 3h10l3 3v15H6V3Zm3 6h7m-7 4h7m-7 4h4',
  sortie: 'M15 4h4v16h-4M10 8l-4 4 4 4m-4-4h10',
  soleil:
    'M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm0-14v2m0 16v2M4.9 4.9l1.4 1.4m11.4 11.4 1.4 1.4M2 12h2m16 0h2M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4',
  lune: 'M20 14.5A8 8 0 0 1 9.5 4a8 8 0 1 0 10.5 10.5Z',
  fleche: 'M5 12h14m-6-6 6 6-6 6',
  retour: 'M19 12H5m6-6-6 6 6 6',
  telecharger: 'M12 4v11m-5-5 5 5 5-5M5 20h14',
  televerser: 'M12 20V9m-5 5 5-5 5 5M5 4h14',
  check: 'M5 12.5 10 17.5 19 7',
  croix: 'M6 6l12 12M18 6 6 18',
  horloge: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18Zm0-13v5l3 2',
  bouclier: 'M12 3 4.5 6v5.5c0 4.6 3.2 8.4 7.5 9.5 4.3-1.1 7.5-4.9 7.5-9.5V6L12 3Zm-3 9 2.2 2.2L15.5 10',
  utilisateur: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8Zm-7 9a7 7 0 0 1 14 0',
  equipe:
    'M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7Zm-6 9a6 6 0 0 1 12 0m1-9a3 3 0 1 0 0-6m2 15a6 6 0 0 0-3-5.2',
  filtre: 'M4 5h16l-6 7.5V19l-4 1.5v-8L4 5Z',
  lecture: 'M8 5v14l11-7L8 5Z',
  chevron: 'm9 6 6 6-6 6',
  chevronBas: 'm6 9 6 6 6-6',
  lien: 'M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1m2 3.7a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1',
  message: 'M4 5h16v11H8l-4 4V5Z',
  cadenas: 'M6 11h12v10H6V11Zm2 0V8a4 4 0 1 1 8 0v3',
  calque: 'm12 3 9 5-9 5-9-5 9-5Zm-9 9 9 5 9-5M3 16l9 5 9-5',
  graphique: 'M4 20V4m0 16h16M8 16l4-5 3 3 5-6',
  ajout: 'M12 5v14M5 12h14',
  epingle: 'M12 21s7-6.1 7-11.5A7 7 0 0 0 5 9.5C5 14.9 12 21 12 21Zm0-9a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5Z',
  info: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18Zm0-10v6m0-9v.5',
  imprimer: 'M7 9V3h10v6M7 17H4v-7a1 1 0 0 1 1-1h14a1 1 0 0 1 1 1v7h-3M7 14h10v7H7v-7Z',
  rapport: 'M6 3h9l4 4v14H6V3Zm9 0v4h4M9 17v-3m3 3v-6m3 6v-4',
  rafraichir: 'M20 11a8 8 0 0 0-14.6-4.5M4 4v3h3m-3 6a8 8 0 0 0 14.6 4.5M20 20v-3h-3',
} as const;

export type NomIcone = keyof typeof TRACES;

export function Icone({
  nom,
  taille = 18,
  ...props
}: { nom: NomIcone; taille?: number } & SVGProps<SVGSVGElement>) {
  return (
    <svg
      width={taille}
      height={taille}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={1.7}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
      {...props}
    >
      <path d={TRACES[nom]} />
    </svg>
  );
}
