import { describe, expect, it } from 'vitest';
import { identiteDepuisJeton } from './jeton';

function jwt(charge: object) {
  const b64 = (o: object) => btoa(String.fromCharCode(...new TextEncoder().encode(JSON.stringify(o)))).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_');
  return `${b64({ alg: 'RS256' })}.${b64(charge)}.signature`;
}

describe('identiteDepuisJeton', () => {
  it('lit les rôles Sentinelle, les établissements et la personne du jeton Keycloak', () => {
    const id = identiteDepuisJeton(
      jwt({
        preferred_username: 'professionnel.demo',
        name: 'Fatou Sène',
        realm_access: { roles: ['PROFESSIONNEL', 'default-roles-sentinelle', 'offline_access'] },
        etablissements: ['demo'],
        personne_id: 'P-INF-01',
      }),
    );
    expect(id).toEqual({
      nom: 'professionnel.demo',
      nomComplet: 'Fatou Sène',
      roles: ['PROFESSIONNEL'],
      etablissements: ['demo'],
      personneId: 'P-INF-01',
    });
  });

  it('accepte un établissement unique sous forme de chaîne et l’absence de rôle', () => {
    const id = identiteDepuisJeton(jwt({ preferred_username: 'x', etablissements: 'demo' }));
    expect(id.roles).toEqual([]);
    expect(id.etablissements).toEqual(['demo']);
  });
});
