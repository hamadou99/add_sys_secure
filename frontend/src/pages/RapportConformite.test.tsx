import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { RapportConformite } from './RapportConformite';
import { rendre, simulerApi, violationsGraves } from '../test/outils';

const HTML = '<!DOCTYPE html><html lang="fr"><head><title>Rapport</title></head><body><h1>Rapport de conformité des accès</h1></body></html>';

function reponseHtml() {
  return new Response(HTML, {
    status: 200,
    headers: {
      'Content-Type': 'text/html;charset=UTF-8',
      'Content-Disposition': 'inline; filename="rapport-conformite-demo-2026-11-01_2026-11-30.html"',
    },
  });
}

describe('Rapport de conformité (L7.2)', () => {
  it('établit le rapport de la période choisie et l’affiche dans un cadre sans script', async () => {
    const appels = simulerApi({ 'GET /api/v1/etablissements/demo/rapport-conformite': () => reponseHtml() });
    rendre(<RapportConformite />);

    expect(screen.getByRole('button', { name: 'Mois précédent' })).toHaveAttribute('aria-pressed', 'true');
    await userEvent.clear(screen.getByLabelText('Du'));
    await userEvent.type(screen.getByLabelText('Du'), '2026-11-01');
    await userEvent.clear(screen.getByLabelText('Au (inclus)'));
    await userEvent.type(screen.getByLabelText('Au (inclus)'), '2026-11-30');
    expect(screen.getByRole('button', { name: 'Mois précédent' })).toHaveAttribute('aria-pressed', 'false');
    await userEvent.click(screen.getByRole('button', { name: 'Établir le rapport' }));

    const cadre = await screen.findByTitle('Rapport de conformité');
    expect(cadre).toHaveAttribute('sandbox', 'allow-same-origin allow-modals');
    expect(cadre.getAttribute('srcdoc')).toContain('Rapport de conformité des accès');
    expect(screen.getByText('rapport-conformite-demo-2026-11-01_2026-11-30.html')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Imprimer ou PDF' })).toBeInTheDocument();
    await waitFor(() => expect(appels).toHaveLength(1));
    expect(appels[0]!.chemin).toBe('/api/v1/etablissements/demo/rapport-conformite');
  });

  it('explique un refus de période (422)', async () => {
    simulerApi({
      'GET /api/v1/etablissements/demo/rapport-conformite': new Response(
        JSON.stringify({ title: 'Données invalides', detail: 'La période ne peut dépasser 366 jours.' }),
        { status: 422, headers: { 'Content-Type': 'application/problem+json' } },
      ),
    });
    rendre(<RapportConformite />);
    await userEvent.click(screen.getByRole('button', { name: 'Établir le rapport' }));
    expect(await screen.findByText('La période ne peut dépasser 366 jours.')).toBeInTheDocument();
  });

  it('n’a aucune violation d’accessibilité grave (axe)', async () => {
    simulerApi({});
    const { container } = rendre(<RapportConformite />);
    expect(await violationsGraves(container)).toEqual([]);
  });
});
