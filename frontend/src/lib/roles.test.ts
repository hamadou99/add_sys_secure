import { describe, expect, it } from 'vitest';
import { administrationVisible, consultationsVisibles, peut } from './roles';

describe('droits de l’interface (copie de MatriceAcces)', () => {
  it('le professionnel ne voit que « Mes alertes »', () => {
    expect(peut(['PROFESSIONNEL'], 'mesAlertes')).toBe(true);
    expect(peut(['PROFESSIONNEL'], 'alertes')).toBe(false);
    expect(consultationsVisibles(['PROFESSIONNEL'])).toBe(false);
    expect(administrationVisible(['PROFESSIONNEL'])).toBe(false);
  });

  it('le RSSI n’a ni l’équipe de soin ni la piste d’audit (C01, C05)', () => {
    expect(peut(['RSSI'], 'equipeSoin')).toBe(false);
    expect(peut(['RSSI'], 'pisteAudit')).toBe(false);
    expect(peut(['RSSI'], 'statistiques')).toBe(true);
    expect(peut(['RSSI'], 'rapportConformite')).toBe(true);
  });

  it('l’administrateur de plateforme ne lit pas les alertes', () => {
    expect(peut(['ADMIN_PLATEFORME'], 'alertes')).toBe(false);
    expect(peut(['ADMIN_PLATEFORME'], 'etablissements')).toBe(true);
    expect(peut(['ADMIN_PLATEFORME'], 'rapportConformite')).toBe(false);
    expect(peut(['ADMIN_ETABLISSEMENT'], 'rapportConformite')).toBe(false);
  });
});
