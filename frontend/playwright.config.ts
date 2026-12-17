import { defineConfig, devices } from '@playwright/test';

/**
 * Parcours de bout en bout (L6.8) sur la pile Docker Compose démarrée :
 *   docker compose --env-file .env -f deploy/docker-compose.yml --profile ui up -d
 *   SENTINELLE_URL=http://localhost:3000 KEYCLOAK_ADMIN=… KEYCLOAK_ADMIN_PASSWORD=… npm run e2e
 * Les comptes fictifs du realm d'exemple sont préparés par l'API d'administration de Keycloak.
 */
export default defineConfig({
  testDir: './e2e',
  timeout: 120_000,
  expect: { timeout: 15_000 },
  fullyParallel: false,
  workers: 1,
  reporter: [['list']],
  use: {
    baseURL: process.env.SENTINELLE_URL ?? 'http://localhost:3000',
    locale: 'fr-FR',
    timezoneId: 'Africa/Dakar',
    trace: 'off',
    ...(process.env.PW_CHROMIUM ? { launchOptions: { executablePath: process.env.PW_CHROMIUM } } : {}),
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'], viewport: { width: 1440, height: 960 } } }],
});
