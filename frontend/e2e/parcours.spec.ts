import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { connecter, deconnecter, preparerUtilisateur } from './keycloak';

const ICI = path.dirname(fileURLToPath(import.meta.url));
const PIVOT = path.resolve(ICI, '../../data/samples/pivot');
const FICHIERS = [
  'referentiel/services.csv',
  'referentiel/categories.csv',
  'referentiel/roles.csv',
  'referentiel/roles_incompatibles.csv',
  'referentiel/politiques.csv',
  'referentiel/systemes.csv',
  'personnes.csv',
  'comptes.csv',
  'patients.csv',
  'relations_soin.csv',
  'sessions_privilegiees.csv',
  'acces.csv',
].map((f) => path.join(PIVOT, f));

const CAPTURES = process.env.E2E_CAPTURES;
async function capture(page: Page, nom: string) {
  if (CAPTURES) await page.screenshot({ path: path.join(CAPTURES, `${nom}.png`), fullPage: true });
}

test.describe.configure({ mode: 'serial' });

test.beforeAll(async () => {
  for (const u of ['admin.plateforme', 'admin.demo', 'dpo.demo', 'professionnel.demo']) await preparerUtilisateur(u);
});

test('préparation : établissement demo, dépôt du jeu d’exemple, exécution', async ({ page }) => {
  await connecter(page, 'admin.plateforme');
  await page.getByRole('link', { name: 'Établissements' }).click();
  await page.getByRole('cell', { name: 'demo', exact: true }).or(page.getByText('Aucun établissement')).first().waitFor();
  if (!(await page.getByRole('cell', { name: 'demo', exact: true }).isVisible())) {
    await page.getByLabel('Code').fill('demo');
    await page.getByLabel('Nom', { exact: true }).fill('Hôpital de démonstration');
    await page.getByRole('button', { name: 'Créer' }).click();
    await expect(page.getByRole('cell', { name: 'demo', exact: true })).toBeVisible();
  }
  await deconnecter(page);

  await connecter(page, 'admin.demo');
  await page.getByRole('link', { name: 'Lots de données' }).click();
  await expect(page.getByRole('heading', { name: /Lots de données/ })).toBeVisible();
  if ((await page.getByText('Aucun lot déposé').count()) > 0) {
    await page.locator('input[type=file]').setInputFiles(FICHIERS);
    await page.getByRole('button', { name: 'Déposer dans l’ordre' }).click();
    await expect(page.locator('table').getByText('Importé', { exact: true })).toHaveCount(12, { timeout: 60_000 });
    await capture(page, 'lots');
    await page.getByRole('link', { name: 'Exécutions' }).click();
    await page.getByRole('button', { name: 'Lancer une exécution' }).click();
    await expect(page.getByText('Terminée').first()).toBeVisible({ timeout: 60_000 });
  }
  await deconnecter(page);
});

test('DPO demande une justification → professionnel répond → DPO clôt', async ({ page }) => {
  // 1. Le DPO ouvre l'alerte A02 (bris de glace non justifié) de Fatou Sène.
  await connecter(page, 'dpo.demo');
  await expect(page.getByRole('heading', { level: 1 })).toContainText('votre regard');
  await capture(page, 'tableau-de-bord');
  await page.getByRole('link', { name: 'Alertes', exact: true }).click();
  await page.getByLabel('Détection').selectOption('A02');
  await capture(page, 'alertes');
  await page.getByRole('link', { name: /Accès d.urgence/i }).first().click();
  await expect(page.getByText('Pourquoi cette alerte')).toBeVisible();

  const statut = page.locator('main header [data-statut]');
  if ((await page.getByRole('button', { name: 'Rouvrir' }).count()) > 0) {
    await page.getByRole('button', { name: 'Rouvrir' }).click();
    await page.getByRole('dialog').getByRole('textbox').fill('Nouvelle revue (test de bout en bout).');
    await page.getByRole('dialog').getByRole('button', { name: 'Rouvrir' }).click();
  }
  if ((await page.getByRole('button', { name: 'Prendre en charge' }).count()) > 0) {
    await page.getByRole('button', { name: 'Prendre en charge' }).click();
    await page.getByRole('dialog').getByRole('button', { name: 'Prendre en charge' }).click();
  }
  // État de départ : en analyse (ou justification reçue d'un passage précédent).
  await expect(statut).toHaveText(/En analyse|Justification reçue/);
  await page.getByRole('button', { name: 'Demander une justification' }).click();
  await page.getByRole('dialog').getByRole('textbox').fill('Pouvez-vous préciser le contexte de cet accès en urgence ?');
  await capture(page, 'demande-justification');
  await page.getByRole('dialog').getByRole('button', { name: 'Envoyer la demande' }).click();
  await expect(statut).toHaveText('Justification demandée');
  const adresse = page.url();
  await deconnecter(page);

  // 2. La professionnelle répond depuis « Mes alertes », sans voir la preuve technique.
  await connecter(page, 'professionnel.demo');
  await expect(page).toHaveURL(/\/mes-alertes$/);
  await expect(page.getByText('Pouvez-vous préciser le contexte de cet accès en urgence ?')).toBeVisible();
  await expect(page.getByText('Preuve technique')).toHaveCount(0);
  await page.getByLabel('Votre explication').first().fill('Patient admis en détresse à 2 h 40, dossier ouvert pour vérifier ses traitements.');
  await capture(page, 'mes-alertes');
  await page.getByRole('button', { name: 'Envoyer ma réponse' }).first().click();
  await expect(page.getByText('Merci, votre réponse a bien été transmise.')).toBeVisible();
  await deconnecter(page);

  // 3. Le DPO lit la réponse et clôt l'alerte comme légitime.
  await connecter(page, 'dpo.demo');
  await page.goto(adresse);
  await expect(statut).toHaveText('Justification reçue');
  await expect(page.getByText('Patient admis en détresse').first()).toBeVisible();
  await page.getByRole('button', { name: 'Clore' }).click();
  await page.getByRole('dialog').getByRole('radio', { name: /Accès légitime/ }).check();
  await page.getByRole('dialog').getByRole('textbox').fill('Urgence vitale avérée, justification recevable.');
  await capture(page, 'cloture');
  await page.getByRole('dialog').getByRole('button', { name: 'Clore l’alerte' }).click();
  await expect(statut).toHaveText('Clôturée');
  await page.getByText('Preuve technique').click();
  await capture(page, 'detail');

  // 4. L7.2 : le DPO établit le rapport de conformité du mois ; la clôture y figure.
  await page.getByRole('link', { name: 'Rapport de conformité' }).click();
  await page.getByRole('button', { name: 'Mois en cours' }).click();
  await page.getByRole('button', { name: 'Établir le rapport' }).click();
  const rapport = page.frameLocator('iframe[title="Rapport de conformité"]');
  await expect(rapport.getByRole('heading', { name: 'Rapport de conformité des accès' })).toBeVisible();
  await expect(rapport.getByText("Chaîne du journal d'audit intègre")).toBeVisible();
  await capture(page, 'rapport-conformite');
});
