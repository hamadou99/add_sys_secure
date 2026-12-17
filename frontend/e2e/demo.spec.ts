import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';
import path from 'node:path';
import { connecter, deconnecter, personneDe, preparerUtilisateur } from './keycloak';

/**
 * L8.5 : le scénario de démonstration de 10 minutes (docs/demo/scenario-10-minutes.md), joué de
 * bout en bout sur une pile où tools/charger_demo.py a chargé le jeu de 10 000 accès.
 *   E2E_DEMO=1 SENTINELLE_URL=https://… KEYCLOAK_URL=https://localhost:9443/auth \
 *     KEYCLOAK_ADMIN_PASSWORD=… npx playwright test e2e/demo.spec.ts
 */
test.skip(!process.env.E2E_DEMO, 'Scénario de démonstration : définir E2E_DEMO=1 (jeu chargé par charger_demo.py)');
test.use({ ignoreHTTPSErrors: !!process.env.E2E_TLS_AUTOSIGNE });
test.describe.configure({ mode: 'serial' });

const CAPTURES = process.env.E2E_CAPTURES;
async function capture(page: Page, nom: string) {
  if (CAPTURES) await page.screenshot({ path: path.join(CAPTURES, `${nom}.png`), fullPage: true });
}

test.beforeAll(async () => {
  for (const u of ['dpo.demo', 'rssi.demo', 'professionnel.demo']) await preparerUtilisateur(u);
});

test('scénario de démonstration : tableau de bord, revue A01 contradictoire, volet B, rapport', async ({ page }) => {
  const personne = await personneDe('professionnel.demo');

  // 1. Le DPO découvre le tableau de bord : 15 détections, alertes ouvertes par gravité.
  await connecter(page, 'dpo.demo');
  await expect(page.getByRole('heading', { level: 1 })).toContainText('votre regard');
  await capture(page, 'demo-1-tableau-de-bord');

  // 2. Liste filtrée : accès hors relation de soin (A01) de la personne de la démonstration.
  await page.getByRole('link', { name: 'Alertes', exact: true }).click();
  await page.getByLabel('Détection').selectOption('A01');
  await page.getByLabel('Personne (identifiant)').fill(personne);
  await page.getByLabel('Personne (identifiant)').press('Enter');
  await expect(page.getByRole('link', { name: /hors relation de soin/i }).first()).toBeVisible();
  await capture(page, 'demo-2-alertes');
  await page.getByRole('link', { name: /hors relation de soin/i }).first().click();
  await expect(page.getByText('Pourquoi cette alerte')).toBeVisible();
  const statut = page.locator('main header [data-statut]');

  // 3. Prise en charge puis demande de justification (rejouable : rouvre l'alerte d'une passe
  // précédente).
  if ((await page.getByRole('button', { name: 'Rouvrir' }).count()) > 0) {
    await page.getByRole('button', { name: 'Rouvrir' }).click();
    await page.getByRole('dialog').getByRole('textbox').fill('Nouvelle démonstration.');
    await page.getByRole('dialog').getByRole('button', { name: 'Rouvrir' }).click();
  }
  if ((await page.getByRole('button', { name: 'Prendre en charge' }).count()) > 0) {
    await page.getByRole('button', { name: 'Prendre en charge' }).click();
    await page.getByRole('dialog').getByRole('button', { name: 'Prendre en charge' }).click();
  }
  await expect(statut).toHaveText(/En analyse|Justification reçue/);
  await page.getByRole('button', { name: 'Demander une justification' }).click();
  await page.getByRole('dialog').getByRole('textbox').fill('Merci de préciser le motif de cette consultation.');
  await page.getByRole('dialog').getByRole('button', { name: 'Envoyer la demande' }).click();
  await expect(statut).toHaveText('Justification demandée');
  await capture(page, 'demo-3-detail');
  const adresse = page.url();
  await deconnecter(page);

  // 4. Le professionnel répond depuis « Mes alertes », sans voir la preuve.
  await connecter(page, 'professionnel.demo');
  await expect(page).toHaveURL(/\/mes-alertes$/);
  await expect(page.getByText('Merci de préciser le motif de cette consultation.').first()).toBeVisible();
  await expect(page.getByText('Preuve technique')).toHaveCount(0);
  await page.getByLabel('Votre explication').first().fill('Remplacement d’un collègue pendant la garde, avis demandé par l’équipe.');
  await capture(page, 'demo-4-mes-alertes');
  await page.getByRole('button', { name: 'Envoyer ma réponse' }).first().click();
  await expect(page.getByText('Merci, votre réponse a bien été transmise.')).toBeVisible();
  await deconnecter(page);

  // 5. Le DPO lit la réponse et clôt : accès légitime.
  await connecter(page, 'dpo.demo');
  await page.goto(adresse);
  await expect(statut).toHaveText('Justification reçue');
  await page.getByRole('button', { name: 'Clore' }).click();
  await page.getByRole('dialog').getByRole('radio', { name: /Accès légitime/ }).check();
  await page.getByRole('dialog').getByRole('textbox').fill('Remplacement confirmé par le chef de service.');
  await page.getByRole('dialog').getByRole('button', { name: 'Clore l’alerte' }).click();
  await expect(statut).toHaveText('Clôturée');
  await page.getByText('Preuve technique').click();
  await capture(page, 'demo-5-cloture');

  // 6. Piste d'audit et rapport de conformité.
  await page.getByRole('link', { name: 'Rapport de conformité' }).click();
  await page.getByRole('button', { name: 'Mois en cours' }).click();
  await page.getByRole('button', { name: 'Établir le rapport' }).click();
  const rapport = page.frameLocator('iframe[title="Rapport de conformité"]');
  await expect(rapport.getByText("Chaîne du journal d'audit intègre")).toBeVisible();
  await capture(page, 'demo-6-rapport');
  await deconnecter(page);

  // 7. Le RSSI : volet B (compte actif après départ, cumul de rôles, sessions).
  await connecter(page, 'rssi.demo');
  await page.getByRole('link', { name: 'Alertes', exact: true }).click();
  await page.getByRole('button', { name: 'Volet B' }).click();
  await expect(page.getByRole('link', { name: /après le départ/i }).first()).toBeVisible();
  await capture(page, 'demo-7-volet-b');
});
