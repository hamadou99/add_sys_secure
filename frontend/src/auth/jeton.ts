import type { Role } from '../lib/roles';
import { ROLES } from '../lib/roles';

/** Revendications du jeton d'accès Keycloak utilisées par l'interface (docs/07 §2). */
export interface Identite {
  nom: string;
  nomComplet: string;
  roles: Role[];
  etablissements: string[];
  personneId?: string;
}

function charge(jwt: string): Record<string, unknown> {
  const partie = jwt.split('.')[1];
  if (!partie) return {};
  const base64 = partie.replace(/-/g, '+').replace(/_/g, '/');
  const texte = atob(base64.padEnd(base64.length + ((4 - (base64.length % 4)) % 4), '='));
  const octets = Uint8Array.from(texte, (c) => c.charCodeAt(0));
  return JSON.parse(new TextDecoder().decode(octets)) as Record<string, unknown>;
}

function liste(valeur: unknown): string[] {
  if (Array.isArray(valeur)) return valeur.map(String);
  if (typeof valeur === 'string' && valeur) return [valeur];
  return [];
}

export function identiteDepuisJeton(accessToken: string): Identite {
  const c = charge(accessToken);
  const realm = (c.realm_access as { roles?: unknown } | undefined)?.roles;
  const roles = liste(realm).filter((r): r is Role => (ROLES as string[]).includes(r));
  const nom = String(c.preferred_username ?? c.sub ?? 'inconnu');
  const personne = liste(c.personne_id)[0];
  return {
    nom,
    nomComplet: String(c.name ?? nom),
    roles,
    etablissements: liste(c.etablissements),
    ...(personne ? { personneId: personne } : {}),
  };
}
