import { createContext, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';

interface ContexteEtab {
  etab: string | null;
  choisir: (code: string) => void;
}

const Contexte = createContext<ContexteEtab | null>(null);
const CLE = 'sentinelle.etablissement';

/** Établissement courant, choisi parmi ceux du jeton ; mémorisé entre deux visites. */
export function FournisseurEtablissement({
  disponibles,
  children,
}: {
  disponibles: string[];
  children: ReactNode;
}) {
  const [etab, setEtab] = useState<string | null>(() => {
    const memorise = localStorage.getItem(CLE);
    return memorise && disponibles.includes(memorise) ? memorise : (disponibles[0] ?? null);
  });

  useEffect(() => {
    if (etab && !disponibles.includes(etab)) setEtab(disponibles[0] ?? null);
    if (!etab && disponibles[0]) setEtab(disponibles[0]);
  }, [disponibles, etab]);

  const valeur = useMemo(
    () => ({
      etab,
      choisir: (code: string) => {
        localStorage.setItem(CLE, code);
        setEtab(code);
      },
    }),
    [etab],
  );
  return <Contexte.Provider value={valeur}>{children}</Contexte.Provider>;
}

export function useEtablissement(): ContexteEtab {
  const c = useContext(Contexte);
  if (!c) throw new Error('useEtablissement hors de FournisseurEtablissement');
  return c;
}

/** Code de l'établissement courant (les écrans qui l'exigent ne s'affichent qu'avec lui). */
export function useEtab(): string {
  const { etab } = useEtablissement();
  if (!etab) throw new Error('Aucun établissement choisi');
  return etab;
}
