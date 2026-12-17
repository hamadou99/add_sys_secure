import { describe, expect, it } from 'vitest';
import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { TableauDeBord } from './TableauDeBord';
import { rendre, simulerApi, violationsGraves } from '../test/outils';
import { TABLEAU } from '../test/donnees';

const API = {
  'GET /api/v1/etablissements/demo/tableau-de-bord': TABLEAU,
  'GET /api/v1/etablissements': [{ code: 'demo', nom: 'Hôpital de démonstration' }],
};

describe('Tableau de bord (L6.2)', () => {
  it('résume les alertes ouvertes, par gravité et par volet', async () => {
    simulerApi(API);
    rendre(<TableauDeBord />);
    expect(await screen.findByText(/20 alertes ouvertes dans votre périmètre, dont 2 critiques/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /2\s*Critique/ })).toHaveAttribute('href', '/alertes?gravite=CRITIQUE&statut=ouvertes');
    expect(screen.getByText('26,5 h')).toBeInTheDocument();
    expect(screen.getByText('50 %')).toBeInTheDocument();
  });

  it('donne la tendance en tableau pour les lecteurs d’écran', async () => {
    simulerApi(API);
    rendre(<TableauDeBord />);
    await userEvent.click(await screen.findByRole('button', { name: 'Voir en tableau' }));
    expect(screen.getByRole('table', { name: /nouvelles et clôturées par jour/ })).toBeInTheDocument();
  });

  it('n’a aucune violation d’accessibilité grave (axe)', async () => {
    simulerApi(API);
    const { container } = rendre(<TableauDeBord />);
    await screen.findByText(/20 alertes ouvertes/);
    expect(await violationsGraves(container)).toEqual([]);
  });
});
