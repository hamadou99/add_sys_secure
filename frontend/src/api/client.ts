import createClient from 'openapi-fetch';
import type { Middleware } from 'openapi-fetch';
import type { paths, components } from './schema';

export type Schemas = components['schemas'];

let fournisseurJeton: () => string | undefined = () => undefined;

export function definirFournisseurJeton(f: () => string | undefined) {
  fournisseurJeton = f;
}

/** Erreur `application/problem+json` (RFC 9457) renvoyée par l'API. */
export class ProblemeApi extends Error {
  constructor(
    readonly status: number,
    readonly titre: string,
    readonly detail?: string,
  ) {
    super(detail ?? titre);
    this.name = 'ProblemeApi';
  }
}

const authentification: Middleware = {
  onRequest({ request }) {
    const jeton = fournisseurJeton();
    if (jeton) request.headers.set('Authorization', `Bearer ${jeton}`);
    return request;
  },
};

// Origine explicite (Request exige une URL absolue hors navigateur) ; fetch lu à chaque appel.
export const api = createClient<paths>({
  baseUrl: `${typeof window === 'undefined' ? '' : window.location.origin}/api/v1`,
  fetch: (requete: Request) => globalThis.fetch(requete),
});
api.use(authentification);

const TITRES: Record<number, string> = {
  401: 'Session expirée',
  403: 'Accès refusé',
  404: 'Introuvable',
  409: 'Conflit',
  413: 'Fichier trop volumineux',
  422: 'Données invalides',
  500: 'Erreur du serveur',
  501: 'Pas encore disponible',
};

/** Convertit la réponse d'openapi-fetch : données, ou exception {@link ProblemeApi}. */
export async function lire<T>(
  appel: Promise<{ data?: T; error?: unknown; response: Response }>,
): Promise<T> {
  let resultat;
  try {
    resultat = await appel;
  } catch {
    throw new ProblemeApi(0, 'Serveur injoignable', 'Vérifiez la connexion au réseau.');
  }
  const { data, error, response } = resultat;
  if (response.ok) return data as T;
  const p = (error ?? {}) as { title?: string; detail?: string };
  throw new ProblemeApi(
    response.status,
    p.title ?? TITRES[response.status] ?? `Erreur ${response.status}`,
    p.detail,
  );
}

/** Téléchargement authentifié (export CSV) : renvoie le fichier sous forme de Blob. */
export async function telecharger(chemin: string, nomFichier: string) {
  const jeton = fournisseurJeton();
  const reponse = await fetch(`/api/v1${chemin}`, {
    headers: jeton ? { Authorization: `Bearer ${jeton}` } : {},
  });
  if (!reponse.ok) throw new ProblemeApi(reponse.status, TITRES[reponse.status] ?? 'Erreur');
  const blob = await reponse.blob();
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = nomFichier;
  document.body.appendChild(a);
  a.click();
  a.remove();
  URL.revokeObjectURL(url);
}

/** Dépôt d'un lot en multipart (openapi-fetch ne sérialise pas les fichiers). */
export async function deposerLot(etab: string, type: string, fichier: File) {
  const corps = new FormData();
  corps.append('type', type);
  corps.append('fichier', fichier, fichier.name);
  const jeton = fournisseurJeton();
  const reponse = await fetch(`/api/v1/etablissements/${encodeURIComponent(etab)}/lots`, {
    method: 'POST',
    body: corps,
    headers: jeton ? { Authorization: `Bearer ${jeton}` } : {},
  });
  if (!reponse.ok) {
    let p: { title?: string; detail?: string } = {};
    try {
      p = await reponse.json();
    } catch {
      /* corps vide */
    }
    throw new ProblemeApi(reponse.status, p.title ?? TITRES[reponse.status] ?? 'Erreur', p.detail);
  }
  return (await reponse.json()) as Schemas['Lot'];
}
