import { test } from '@playwright/test';
import type { Page } from '@playwright/test';
import path from 'node:path';
import { connecter, deconnecter, preparerUtilisateur } from './keycloak';

/**
 * Captures des écrans en clair et en sombre (revue visuelle, docs). Ne tourne que si
 * E2E_CAPTURES désigne un répertoire, après parcours.spec.ts (données chargées).
 */
const DOSSIER = process.env.E2E_CAPTURES;
test.skip(!DOSSIER, 'E2E_CAPTURES non défini');
test.describe.configure({ mode: 'serial' });

async function photo(page: Page, nom: string, theme: string) {
  await page.waitForLoadState('networkidle');
  await page.waitForTimeout(400);
  await page.screenshot({ path: path.join(DOSSIER!, `${theme}-${nom}.png`), fullPage: true });
}

for (const theme of ['clair', 'sombre']) {
  test(`écrans en thème ${theme}`, async ({ page }) => {
    await page.addInitScript((t) => localStorage.setItem('sentinelle.theme', t), theme);
    for (const u of ['admin.demo', 'dpo.demo', 'professionnel.demo']) await preparerUtilisateur(u);

    await page.goto('/');
    await page.getByRole('button', { name: 'Se connecter' }).waitFor();
    await photo(page, '01-connexion', theme);

    await connecter(page, 'dpo.demo');
    await photo(page, '02-tableau-de-bord', theme);
    await page.getByRole('link', { name: 'Alertes', exact: true }).click();
    await page.locator('tbody tr').first().waitFor();
    await photo(page, '03-alertes', theme);
    await page.getByRole('link', { name: /hors relation de soin/i }).first().click();
    await page.getByText('Pourquoi cette alerte').waitFor();
    await page.getByText('Preuve technique').click();
    await photo(page, '04-detail', theme);
    await page.getByRole('link', { name: 'Consultations' }).click();
    await page.getByLabel('Pseudonyme du patient').fill('HX-0001');
    await page.getByRole('button', { name: 'Consulter' }).click();
    await page.waitForTimeout(800);
    await photo(page, '05-equipe-soin', theme);
    await page.getByRole('tab', { name: 'Politiques' }).click();
    await page.locator('table').waitFor();
    await photo(page, '06-politiques', theme);
    await page.getByRole('tab', { name: 'Statistiques' }).click();
    await page.getByText('Accordés').waitFor();
    await photo(page, '07-statistiques', theme);
    await page.getByRole('link', { name: 'Rapport de conformité' }).click();
    await photo(page, '07b-rapport-periode', theme);
    await page.getByRole('button', { name: 'Mois en cours' }).click();
    await page.getByRole('button', { name: 'Établir le rapport' }).click();
    await page.frameLocator('iframe[title="Rapport de conformité"]').getByText('Synthèse').waitFor();
    await photo(page, '07c-rapport', theme);
    await deconnecter(page);

    await connecter(page, 'professionnel.demo');
    await photo(page, '08-mes-alertes', theme);
    await deconnecter(page);

    await connecter(page, 'admin.demo');
    await page.getByRole('link', { name: 'Lots de données' }).click();
    await page.locator('tbody tr').first().waitFor();
    await photo(page, '09-lots', theme);
    await page.getByRole('link', { name: 'Exécutions' }).click();
    await page.locator('button[aria-expanded]').first().click();
    await photo(page, '10-executions', theme);
    await page.getByRole('link', { name: 'Détections' }).click();
    await page.getByText('Accès hors relation de soin').first().waitFor();
    await photo(page, '11-detections', theme);
    await page.getByRole('link', { name: 'Journal d’audit' }).click();
    await page.getByRole('button', { name: 'Vérifier' }).click();
    await page.getByText(/Chaîne intègre|Rupture/).waitFor();
    await photo(page, '12-journal', theme);
    await deconnecter(page);
  });
}
