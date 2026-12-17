import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { Alertes, filtresDepuisUrl } from './Alertes';
import { rendre, simulerApi, violationsGraves } from '../test/outils';
import { PAGE_ALERTES, REGLES } from '../test/donnees';

const API = {
  'GET /api/v1/etablissements/demo/alertes': PAGE_ALERTES,
  'GET /api/v1/etablissements/demo/regles': REGLES,
};

describe('Liste des alertes (L6.3)', () => {
  it('traduit les filtres de l’adresse en paramètres de l’API', () => {
    const f = filtresDepuisUrl(new URLSearchParams('gravite=CRITIQUE&gravite=ELEVEE&statut=ouvertes&volet=A&jusqua=2026-12-01&regrouper=oui'));
    expect(f.gravite).toEqual(['CRITIQUE', 'ELEVEE']);
    expect(f.statut).toEqual(['NOUVELLE', 'EN_ANALYSE', 'JUSTIFICATION_DEMANDEE', 'JUSTIFICATION_RECUE']);
    expect(f.volet).toBe('A');
    expect(f.jusqua).toBe('2026-12-02T00:00:00.000Z');
    expect(f.regrouperParSujet).toBe(true);
  });

  it('affiche la gravité par une couleur et un libellé, et les cumuls du même sujet', async () => {
    simulerApi(API);
    rendre(<Alertes />, { chemin: '/alertes' });
    expect(await screen.findByRole('link', { name: 'Compte à privilèges sans propriétaire' })).toBeInTheDocument();
    expect(screen.getAllByText('Critique').length).toBeGreaterThan(0);
    expect(screen.getByText(/Même accès/)).toBeInTheDocument();
  });

  it('envoie le filtre de gravité à l’API', async () => {
    const appels = simulerApi(API);
    rendre(<Alertes />, { chemin: '/alertes' });
    await screen.findByRole('link', { name: 'Compte à privilèges sans propriétaire' });
    const pilule = screen.getAllByRole('button', { name: 'Critique' })[0]!;
    await userEvent.click(pilule);
    expect(pilule).toHaveAttribute('aria-pressed', 'true');
    await waitFor(() => expect(appels.some((a) => a.chemin.endsWith('/alertes'))).toBe(true));
    const fetchMock = globalThis.fetch as unknown as { mock: { calls: [Request][] } };
    const urls = fetchMock.mock.calls.map(([r]) => (r instanceof Request ? r.url : String(r)));
    await waitFor(() => expect(urls.some((u) => u.includes('gravite=CRITIQUE'))).toBe(true));
  });

  it('n’a aucune violation d’accessibilité grave (axe)', async () => {
    simulerApi(API);
    const { container } = rendre(<Alertes />, { chemin: '/alertes' });
    await screen.findByRole('link', { name: 'Compte à privilèges sans propriétaire' });
    expect(await violationsGraves(container)).toEqual([]);
  });
});
