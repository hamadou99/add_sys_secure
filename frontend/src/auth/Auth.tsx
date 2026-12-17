import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { UserManager, WebStorageStateStore } from 'oidc-client-ts';
import type { User } from 'oidc-client-ts';
import { chargerConfiguration } from '../lib/config';
import { definirFournisseurJeton } from '../api/client';
import { identiteDepuisJeton } from './jeton';
import type { Identite } from './jeton';

type Etat =
  | { phase: 'chargement' }
  | { phase: 'anonyme'; erreur?: string }
  | { phase: 'connecte'; identite: Identite };

interface ContexteAuth {
  etat: Etat;
  /** Page demandée avant la connexion, à rejoindre après le retour de Keycloak. */
  retour: string | null;
  connecter: (retour?: string) => Promise<void>;
  deconnecter: () => Promise<void>;
}

const Contexte = createContext<ContexteAuth | null>(null);

export const CHEMIN_RETOUR = '/connexion/retour';

/**
 * Connexion OIDC (code + PKCE S256) auprès de Keycloak, client public `sentinelle-web`.
 * Le jeton reste en sessionStorage (fermé avec l'onglet) et se renouvelle en silence.
 */
export function FournisseurAuth({ children }: { children: ReactNode }) {
  const [gestionnaire, setGestionnaire] = useState<UserManager | null>(null);
  const [etat, setEtat] = useState<Etat>({ phase: 'chargement' });
  const [retour, setRetour] = useState<string | null>(null);

  const appliquer = useCallback((user: User | null) => {
    if (user && !user.expired && user.access_token) {
      definirFournisseurJeton(() => user.access_token);
      setEtat({ phase: 'connecte', identite: identiteDepuisJeton(user.access_token) });
    } else {
      definirFournisseurJeton(() => undefined);
      setEtat({ phase: 'anonyme' });
    }
  }, []);

  useEffect(() => {
    let annule = false;
    void (async () => {
      const config = await chargerConfiguration();
      const origine = window.location.origin;
      const um = new UserManager({
        authority: config.oidcAutorite,
        client_id: config.oidcClient,
        redirect_uri: origine + CHEMIN_RETOUR,
        post_logout_redirect_uri: origine + '/',
        response_type: 'code',
        scope: 'openid profile',
        automaticSilentRenew: true,
        userStore: new WebStorageStateStore({ store: window.sessionStorage }),
      });
      um.events.addUserLoaded((u) => appliquer(u));
      um.events.addUserUnloaded(() => appliquer(null));
      um.events.addAccessTokenExpired(() => appliquer(null));
      if (annule) return;
      setGestionnaire(um);
      try {
        if (window.location.pathname === CHEMIN_RETOUR) {
          const user = await um.signinRedirectCallback();
          setRetour((user.state as string | undefined) ?? '/');
          appliquer(user);
        } else {
          appliquer(await um.getUser());
        }
      } catch (e) {
        setEtat({
          phase: 'anonyme',
          erreur: e instanceof Error ? e.message : 'Connexion impossible',
        });
      }
    })();
    return () => {
      annule = true;
    };
  }, [appliquer]);

  const valeur = useMemo<ContexteAuth>(
    () => ({
      etat,
      retour,
      connecter: async (cible) => {
        if (!gestionnaire) return;
        await gestionnaire.signinRedirect({
          state: cible ?? window.location.pathname + window.location.search,
        });
      },
      deconnecter: async () => {
        if (!gestionnaire) return;
        await gestionnaire.signoutRedirect();
      },
    }),
    [etat, gestionnaire, retour],
  );

  return <Contexte.Provider value={valeur}>{children}</Contexte.Provider>;
}

export function useAuth(): ContexteAuth {
  const c = useContext(Contexte);
  if (!c) throw new Error('useAuth hors de FournisseurAuth');
  return c;
}

/** Identité de l'utilisateur connecté (à n'appeler que sous une route protégée). */
export function useIdentite(): Identite {
  const { etat } = useAuth();
  if (etat.phase !== 'connecte') throw new Error('Utilisateur non connecté');
  return etat.identite;
}

/** Contexte figé pour les tests de composants. */
export function FournisseurAuthTest({
  identite,
  children,
}: {
  identite: Identite;
  children: ReactNode;
}) {
  const valeur = useMemo<ContexteAuth>(
    () => ({
      etat: { phase: 'connecte', identite },
      retour: null,
      connecter: async () => {},
      deconnecter: async () => {},
    }),
    [identite],
  );
  return <Contexte.Provider value={valeur}>{children}</Contexte.Provider>;
}
