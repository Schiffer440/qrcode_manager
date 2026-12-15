import { defineConfig, devices } from '@playwright/test';

/**
 * Tests e2e (parcours complets dans un vrai navigateur).
 *
 * Ils tournent contre le front en mode mock (MSW dans le navigateur) : aucun back ni base
 * nécessaire, donc lançables partout et en CI. Quand le back sera prêt, un second projet
 * pourra viser la stack Docker (make dev) en changeant baseURL.
 *
 * Port 4300 pour ne pas entrer en conflit avec le front de `make dev` (4200).
 */
const PORT = 4300;

export default defineConfig({
  testDir: './e2e',
  testMatch: '**/*.e2e.ts',
  fullyParallel: true,
  forbidOnly: !!process.env['CI'],
  retries: process.env['CI'] ? 1 : 0,
  reporter: process.env['CI'] ? [['github'], ['html', { open: 'never' }]] : [['list']],
  use: {
    baseURL: `http://localhost:${PORT}`,
    // Le centre est à Paris : les « cours du jour » ne doivent pas dépendre du fuseau de la machine.
    timezoneId: 'Europe/Paris',
    locale: 'fr-FR',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [
    { name: 'ordinateur', use: { ...devices['Desktop Chrome'] } },
    // Les étudiants émargent depuis leur téléphone.
    { name: 'telephone', use: { ...devices['Pixel 7'] } },
  ],
  webServer: {
    command: `npm run start:mock -- --port ${PORT} --no-open`,
    url: `http://localhost:${PORT}`,
    reuseExistingServer: !process.env['CI'],
    timeout: 120_000,
  },
});
