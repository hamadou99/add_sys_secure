import { describe, expect, it } from 'vitest';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MesAlertes } from './MesAlertes';
import { PRO, rendre, simulerApi, violationsGraves } from '../test/outils';

const DEMANDE = {
  id: '7a1c1f9e-6c2b-4c66-9a4e-1f5d7b0e0a03',
  libelle: 'Accès hors relation de soin',
  horodatageEvenement: '2026-11-19T02:47:00Z',
  details: 'Consultation du dossier HX-0003 sans relation de soin active.',
  statut: 'JUSTIFICATION_DEMANDEE',
  demandeLe: '2026-12-01T09:00:00Z',
  messageDemande: 'Pouvez-vous préciser le contexte de cette consultation ?',
};

describe('Mes alertes (L6.5)', () => {
  it('liste les demandes sans aucune donnée technique et envoie la réponse', async () => {
    const appels = simulerApi({
      'GET /api/v1/moi/alertes': [DEMANDE],
      [`POST /api/v1/moi/alertes/${DEMANDE.id}/justification`]: new Response(null, { status: 200 }),
    });
    rendre(<MesAlertes />, { identite: PRO });

    expect(await screen.findByText(DEMANDE.messageDemande)).toBeInTheDocument();
    expect(screen.queryByText(/Preuve/)).not.toBeInTheDocument();
    expect(screen.queryByText(/sparql|\.rq|https:\/\//i)).not.toBeInTheDocument();

    const envoyer = screen.getByRole('button', { name: 'Envoyer ma réponse' });
    await userEvent.type(screen.getByLabelText('Votre explication'), 'Court');
    expect(envoyer).toBeDisabled();
    await userEvent.type(screen.getByLabelText('Votre explication'), ' : patient transféré des urgences.');
    expect(envoyer).toBeEnabled();
    await userEvent.click(envoyer);
    await waitFor(() =>
      expect(appels.find((a) => a.methode === 'POST')?.corps).toEqual({ texte: 'Court : patient transféré des urgences.' }),
    );
  });

  it('rassure quand il n’y a aucune demande', async () => {
    simulerApi({ 'GET /api/v1/moi/alertes': [] });
    rendre(<MesAlertes />, { identite: PRO });
    expect(await screen.findByText('Aucune demande')).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Bonjour Fatou, tout est en ordre');
  });

  it('n’a aucune violation d’accessibilité grave (axe)', async () => {
    simulerApi({ 'GET /api/v1/moi/alertes': [DEMANDE] });
    const { container } = rendre(<MesAlertes />, { identite: PRO });
    await screen.findByText(DEMANDE.messageDemande);
    expect(await violationsGraves(container)).toEqual([]);
  });
});
