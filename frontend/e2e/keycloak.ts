import type { Page } from '@playwright/test';
import { authenticator } from 'otplib';

const KEYCLOAK = process.env.KEYCLOAK_URL ?? 'http://localhost:8180/auth';
const REALM = 'sentinelle';
export const MOT_DE_PASSE = process.env.E2E_MOT_DE_PASSE ?? 'e2e-Sentinelle-2026!';

async function jetonAdmin(): Promise<string> {
  const corps = new URLSearchParams({
    grant_type: 'password',
    client_id: 'admin-cli',
    username: process.env.KEYCLOAK_ADMIN ?? 'admin',
    password: process.env.KEYCLOAK_ADMIN_PASSWORD ?? '',
  });
  const r = await fetch(`${KEYCLOAK}/realms/master/protocol/openid-connect/token`, { method: 'POST', body: corps });
  if (!r.ok) throw new Error(`Administration Keycloak refusée (${r.status}) : définir KEYCLOAK_ADMIN_PASSWORD`);
  return ((await r.json()) as { access_token: string }).access_token;
}

/**
 * Prépare un utilisateur fictif du realm d'exemple : mot de passe définitif connu du test, actions
 * requises retirées sauf la configuration TOTP (imposée par le flux aux rôles sensibles), anciens
 * secrets TOTP supprimés pour que le test enrôle le sien.
 */
export async function preparerUtilisateur(nom: string) {
  const jeton = await jetonAdmin();
  const h = { Authorization: `Bearer ${jeton}`, 'Content-Type': 'application/json' };
  const base = `${KEYCLOAK}/admin/realms/${REALM}/users`;
  const [u] = (await (await fetch(`${base}?username=${encodeURIComponent(nom)}&exact=true`, { headers: h })).json()) as { id: string; requiredActions?: string[] }[];
  if (!u) throw new Error(`Utilisateur ${nom} absent du realm`);
  await fetch(`${base}/${u.id}/reset-password`, {
    method: 'PUT',
    headers: h,
    body: JSON.stringify({ type: 'password', value: MOT_DE_PASSE, temporary: false }),
  });
  const creds = (await (await fetch(`${base}/${u.id}/credentials`, { headers: h })).json()) as { id: string; type: string }[];
  for (const c of creds.filter((c) => c.type === 'otp')) {
    await fetch(`${base}/${u.id}/credentials/${c.id}`, { method: 'DELETE', headers: h });
  }
  await fetch(`${base}/${u.id}`, {
    method: 'PUT',
    headers: h,
    body: JSON.stringify({ requiredActions: (u.requiredActions ?? []).filter((a) => a === 'CONFIGURE_TOTP') }),
  });
  await fetch(`${base}/${u.id}/logout`, { method: 'POST', headers: h });
}

const secrets = new Map<string, string>();
const derniersCodes = new Map<string, string>();

/** Code TOTP frais : Keycloak refuse de rejouer un code déjà utilisé dans la même fenêtre. */
async function codeFrais(nom: string, secret: string): Promise<string> {
  let code = authenticator.generate(secret);
  while (code === derniersCodes.get(nom)) {
    await new Promise((r) => setTimeout(r, 1000));
    code = authenticator.generate(secret);
  }
  derniersCodes.set(nom, code);
  return code;
}

/** Connexion par la page Keycloak, avec enrôlement puis saisie du TOTP si le flux l'exige. */
export async function connecter(page: Page, nom: string) {
  await page.goto('/');
  await page.getByRole('button', { name: 'Se connecter' }).click();
  await page.locator('#username').fill(nom);
  await page.locator('#password').fill(MOT_DE_PASSE);
  await page.locator('#kc-login').click();

  const enrolement = page.locator('#totp');
  const saisie = page.locator('#otp');
  const application = page.locator('#contenu');
  await enrolement.or(saisie).or(application).first().waitFor();

  if (await enrolement.isVisible()) {
    await page.locator('#mode-manual').click();
    const secret = ((await page.locator('#kc-totp-secret-key').textContent()) ?? '').replace(/\s+/g, '');
    secrets.set(nom, secret);
    await enrolement.fill(await codeFrais(nom, secret));
    await page.locator('#userLabel').fill('e2e').catch(() => undefined);
    await page.locator('#saveTOTPBtn, input[type=submit]').first().click();
  } else if (await saisie.isVisible()) {
    const secret = secrets.get(nom);
    if (!secret) throw new Error(`Secret TOTP inconnu pour ${nom}`);
    await saisie.fill(await codeFrais(nom, secret));
    await page.locator('#kc-login').click();
  }
  await application.waitFor();
}

export async function deconnecter(page: Page) {
  await page.getByRole('button', { name: 'Quitter' }).click();
  await page.getByRole('button', { name: 'Se connecter' }).waitFor();
}

/** Attribut personne_id d'un utilisateur (démonstration : relié par tools/charger_demo.py). */
export async function personneDe(nom: string): Promise<string> {
  const jeton = await jetonAdmin();
  const base = `${KEYCLOAK}/admin/realms/${REALM}/users`;
  const [u] = (await (
    await fetch(`${base}?username=${encodeURIComponent(nom)}&exact=true`, { headers: { Authorization: `Bearer ${jeton}` } })
  ).json()) as { attributes?: Record<string, string[]> }[];
  const id = u?.attributes?.personne_id?.[0];
  if (!id) throw new Error(`${nom} n'a pas d'attribut personne_id : lancer tools/charger_demo.py`);
  return id;
}
