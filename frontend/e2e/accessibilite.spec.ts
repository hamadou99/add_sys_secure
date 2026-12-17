import { expect, test } from '@playwright/test';
import type { Page } from '@playwright/test';
import { createRequire } from 'node:module';
import { connecter, deconnecter, preparerUtilisateur } from './keycloak';

/**
 * CA du lot 6 : axe-core dans un vrai navigateur (contrastes compris), thèmes clair et sombre,
 * sur les quatre écrans principaux. Aucune violation « serious » ou « critical » admise.
 */
const AXE = createRequire(import.meta.url).resolve('axe-core/axe.min.js');
test.use({ bypassCSP: true }); // l'injection d'axe est un script en ligne
test.describe.configure({ mode: 'serial' });

async function graves(page: Page, ecran: string) {
  await page.waitForLoadState('networkidle');
  await page.addScriptTag({ path: AXE });
  const violations = await page.evaluate(async () => {
    const r = await (window as unknown as { axe: { run: (c: Document, o: object) => Promise<{ violations: { id: string; impact: string; nodes: { target: string[] }[] }[] }> } }).axe.run(document, {
      runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'] },
    });
    return r.violations
      .filter((v) => v.impact === 'serious' || v.impact === 'critical')
      .map((v) => `${v.id} : ${v.nodes.slice(0, 3).map((n) => n.target.join(' ')).join(' | ')}`);
  });
  expect(violations, ecran).toEqual([]);
}

for (const theme of ['clair', 'sombre']) {
  test(`axe, thème ${theme} : tableau de bord, alertes, détail, Mes alertes`, async ({ page }) => {
    await page.addInitScript((t) => localStorage.setItem('sentinelle.theme', t), theme);
    for (const u of ['dpo.demo', 'professionnel.demo']) await preparerUtilisateur(u);

    await connecter(page, 'dpo.demo');
    await page.getByText('Tendance sur 30 jours').waitFor();
    await graves(page, `tableau de bord (${theme})`);
    await page.getByRole('link', { name: 'Alertes', exact: true }).click();
    await page.locator('tbody tr').first().waitFor();
    await graves(page, `alertes (${theme})`);
    await page.locator('tbody tr a').first().click();
    await page.getByText('Pourquoi cette alerte').waitFor();
    await page.getByText('Preuve technique').click();
    await graves(page, `détail (${theme})`);
    await deconnecter(page);

    await connecter(page, 'professionnel.demo');
    await page.getByRole('heading', { level: 1 }).waitFor();
    await graves(page, `Mes alertes (${theme})`);
    await deconnecter(page);
  });
}
