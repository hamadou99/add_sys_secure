import { render } from '@testing-library/react';
import type { ReactElement } from 'react';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { vi } from 'vitest';
import axe from 'axe-core';
import { FournisseurAuthTest } from '../auth/Auth';
import type { Identite } from '../auth/jeton';
import { FournisseurEtablissement } from '../lib/etablissement';

export const DPO: Identite = { nom: 'dpo.demo', nomComplet: 'Aminata Diop', roles: ['DPO'], etablissements: ['demo'] };
export const PRO: Identite = {
  nom: 'professionnel.demo',
  nomComplet: 'Fatou Sène',
  roles: ['PROFESSIONNEL'],
  etablissements: ['demo'],
  personneId: 'P-INF-01',
};

type Gestionnaire = (url: URL, init: Request) => unknown | Promise<unknown>;

/** Remplace fetch : chaque motif (méthode + chemin) renvoie un objet JSON, ou une Response. */
export function simulerApi(routes: Record<string, Gestionnaire | object>) {
  const appels: { methode: string; chemin: string; corps?: unknown }[] = [];
  const f = vi.fn(async (entree: RequestInfo | URL, init?: RequestInit) => {
    const requete = entree instanceof Request ? entree : new Request(String(entree), init);
    const url = new URL(requete.url);
    const cle = `${requete.method} ${url.pathname}`;
    let corps: unknown;
    if (requete.method !== 'GET') {
      try {
        corps = await requete.clone().json();
      } catch {
        corps = undefined;
      }
    }
    appels.push({ methode: requete.method, chemin: url.pathname, corps });
    const trouve = Object.entries(routes).find(([motif]) => new RegExp(`^${motif}$`).test(cle));
    if (!trouve) return new Response(JSON.stringify({ title: 'Introuvable' }), { status: 404, headers: { 'Content-Type': 'application/problem+json' } });
    const valeur = typeof trouve[1] === 'function' ? await (trouve[1] as Gestionnaire)(url, requete) : trouve[1];
    if (valeur instanceof Response) return valeur;
    return new Response(JSON.stringify(valeur), { status: 200, headers: { 'Content-Type': 'application/json' } });
  });
  vi.stubGlobal('fetch', f);
  return appels;
}

export function rendre(
  element: ReactElement,
  { identite = DPO, chemin = '/', motif = '*' }: { identite?: Identite; chemin?: string; motif?: string } = {},
) {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <FournisseurAuthTest identite={identite}>
        <FournisseurEtablissement disponibles={identite.etablissements}>
          <MemoryRouter initialEntries={[chemin]}>
            <Routes>
              <Route path={motif} element={element} />
            </Routes>
          </MemoryRouter>
        </FournisseurEtablissement>
      </FournisseurAuthTest>
    </QueryClientProvider>,
  );
}

/** Contrôle axe-core : renvoie les violations graves ou critiques. */
export async function violationsGraves(conteneur: Element) {
  const r = await axe.run(conteneur, {
    rules: { 'color-contrast': { enabled: false } }, // jsdom ne calcule pas les styles
    resultTypes: ['violations'],
  });
  return r.violations
    .filter((v) => v.impact === 'serious' || v.impact === 'critical')
    .map((v) => `${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(' ')).join(', ')})`);
}
