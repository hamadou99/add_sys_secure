import { describe, expect, it } from 'vitest';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AlerteDetail } from './AlerteDetail';
import { rendre, simulerApi, violationsGraves } from '../test/outils';
import { ALERTE } from '../test/donnees';

const CHEMIN = `/alertes/${ALERTE.id}`;

describe('Détail d’alerte (L6.4)', () => {
  it('place l’explication en tête et n’affiche que les actions possibles', async () => {
    simulerApi({ [`GET /api/v1/alertes/${ALERTE.id}`]: ALERTE });
    rendre(<AlerteDetail />, { chemin: CHEMIN, motif: '/alertes/:id' });

    expect(await screen.findByText(ALERTE.details!)).toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('Accès hors relation de soin');
    for (const libelle of ['Demander une justification', 'Clore', 'Commenter', 'Assigner']) {
      expect(screen.getByRole('button', { name: libelle })).toBeInTheDocument();
    }
    expect(screen.queryByRole('button', { name: 'Prendre en charge' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Rouvrir' })).not.toBeInTheDocument();
    // Faits : dossier pseudonymisé ; gravité en couleur ET en texte.
    expect(screen.getAllByText('DOS-0003')[0]).toBeInTheDocument();
    expect(screen.getByText('Élevée')).toBeInTheDocument();
  });

  it('montre la preuve technique repliée, puis dépliée', async () => {
    simulerApi({ [`GET /api/v1/alertes/${ALERTE.id}`]: ALERTE });
    rendre(<AlerteDetail />, { chemin: CHEMIN, motif: '/alertes/:id' });
    const resume = await screen.findByText('Preuve technique');
    const details = resume.closest('details')!;
    expect(details).not.toHaveAttribute('open');
    await userEvent.click(resume);
    expect(details).toHaveAttribute('open');
    expect(within(details).getByText('detections/A01-acces-hors-relation-soin.rq')).toBeInTheDocument();
  });

  it('exige une qualification pour clore, et un commentaire pour un incident confirmé', async () => {
    const appels = simulerApi({
      [`GET /api/v1/alertes/${ALERTE.id}`]: ALERTE,
      [`POST /api/v1/alertes/${ALERTE.id}/transitions`]: { ...ALERTE, statut: 'CLOTUREE', qualification: 'INCIDENT_CONFIRME', actionsPossibles: ['ROUVRIR', 'COMMENTER'] },
    });
    rendre(<AlerteDetail />, { chemin: CHEMIN, motif: '/alertes/:id' });
    await userEvent.click(await screen.findByRole('button', { name: 'Clore' }));

    const dialogue = screen.getByRole('dialog', { name: 'Clore' });
    const valider = within(dialogue).getByRole('button', { name: 'Clore l’alerte' });
    expect(valider).toBeDisabled();
    await userEvent.click(within(dialogue).getByRole('radio', { name: /Incident confirmé/ }));
    expect(valider).toBeDisabled();
    await userEvent.type(within(dialogue).getByRole('textbox', { name: /Commentaire \(obligatoire\)/ }), 'Signalé à la direction.');
    expect(valider).toBeEnabled();
    await userEvent.click(valider);

    await waitFor(() => expect(appels.some((a) => a.methode === 'POST')).toBe(true));
    expect(appels.find((a) => a.methode === 'POST')?.corps).toEqual({
      action: 'CLORE',
      version: 3,
      qualification: 'INCIDENT_CONFIRME',
      commentaire: 'Signalé à la direction.',
    });
    expect(await screen.findByRole('button', { name: 'Rouvrir' })).toBeInTheDocument();
  });

  it('n’a aucune violation d’accessibilité grave (axe)', async () => {
    simulerApi({ [`GET /api/v1/alertes/${ALERTE.id}`]: ALERTE });
    const { container } = rendre(<AlerteDetail />, { chemin: CHEMIN, motif: '/alertes/:id' });
    await screen.findByText(ALERTE.details!);
    expect(await violationsGraves(container)).toEqual([]);
  });

  it('affiche une erreur explicite si l’alerte n’est pas visible', async () => {
    simulerApi({});
    rendre(<AlerteDetail />, { chemin: CHEMIN, motif: '/alertes/:id' });
    expect(await screen.findByRole('alert')).toHaveTextContent('n’existe pas ou ne vous est pas visible');
  });
});
