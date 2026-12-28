import { defineConfig, devices } from '@playwright/test';

/**
 * Only for bombadil/seed.setup.ts, which run.mjs runs against the server it started
 * (BASE_URL). No server is started from here, and nothing of the suite in ../tests runs.
 */
export default defineConfig({
  testDir: '.',
  testMatch: 'seed.setup.ts',
  reporter: [['list']],
  workers: 1,
  outputDir: './out/seed-artifacts',
  use: {
    ...devices['Desktop Chrome'],
    baseURL: process.env.BASE_URL,
    serviceWorkers: 'block',
  },
});
