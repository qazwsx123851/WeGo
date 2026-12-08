import { defineConfig, devices } from '@playwright/test';

/**
 * WeGo E2E Test Configuration
 *
 * @see https://playwright.dev/docs/test-configuration
 */
/* Specs that also run on WebKit and Firefox. Add navigation.spec.ts in phase 2. */
const CROSS_ENGINE_SPECS = ['**/user-journey.spec.ts', '**/a11y.spec.ts', '**/frontend-build.spec.ts',
  '**/server-messages.spec.ts',
  '**/todo-htmx.spec.ts',
  '**/sheet-route.spec.ts',
  '**/components.spec.ts',
  '**/components-controls.spec.ts',
  '**/navigation.spec.ts',
  '**/page-transitions.spec.ts',
  // The one page that sends a request of its own (an upload with its progress) and whose
  // content depends on the browser (a PDF shown in the page or not)
  '**/document.spec.ts',
  // Two people in two browsers, a clipboard, and a sheet with two contents
  '**/member.spec.ts',
  // A form sent by htmx with a file in it, a calendar element, a <title> in the answer,
  // and a rule that only holds without scripting (@media (scripting: none))
  '**/trip.spec.ts',
  // The theme: storage read before the first paint, the device's preference changing
  // under an open page; and a sheet whose answer replaces the page's content
  '**/dark-mode.spec.ts',
  '**/profile.spec.ts',
  // The assistant: a request of its own (fetch with a time limit), input-method keys,
  // session storage, a sheet whose log scrolls
  '**/chat.spec.ts',
  // The landing page's one animation, and the pages that must work with nothing but HTML
  '**/public-pages.spec.ts',
  // The sample trip as a whole, with and without scripts
  '**/demo.spec.ts',
  // The panel beside the page: a media query changing under an open panel, the history,
  // focus that is not held
  '**/dock.spec.ts',
  // The map: a file fetched on demand, a stylesheet adopted by the document, a size
  // watched (ResizeObserver), and a rule that only holds without scripting
  '**/map.spec.ts',
  // Live updates: an EventSource that is refused, closed and opened again, in two browsers
  '**/live.spec.ts',
  // A share link: a session that starts on a redirect for someone not signed in, a
  // clipboard, and a write stopped in the page before it is sent
  '**/share.spec.ts'];

export default defineConfig({
  testDir: './tests',

  /* Run tests in files in parallel */
  fullyParallel: true,

  /* Fail the build on CI if you accidentally left test.only in the source code */
  forbidOnly: !!process.env.CI,

  /* Retry on CI only */
  retries: process.env.CI ? 2 : 0,

  /*
   * On CI two at a time: the runner has four cores, and the server under test and the
   * browsers share them. The suite is also split over several runners there (the matrix of
   * the e2e job in .github/workflows/ci.yml), each with a server of its own.
   */
  workers: process.env.CI ? 2 : undefined,

  /* Reporter to use */
  reporter: [
    ['html', { outputFolder: 'test-results/html-report' }],
    ['json', { outputFile: 'test-results/results.json' }],
    ['list']
  ],

  /* Shared settings for all the projects below */
  use: {
    /* Base URL to use in actions like `await page.goto('/')` */
    baseURL: process.env.BASE_URL || 'http://localhost:8080',

    /*
     * No service worker, except in the spec about reading without a connection
     * (offline.spec.ts turns it on for itself): a worker answers requests before a
     * test's `page.route` sees them, and what it kept would leak from one test's page
     * into the next within a context.
     */
    serviceWorkers: 'block',

    /* Collect trace when retrying the failed test */
    trace: 'on-first-retry',

    /* Screenshot on failure */
    screenshot: 'only-on-failure',

    /* Video on failure */
    video: 'on-first-retry',

    /* Timeout for each action */
    actionTimeout: 10000,

    /* Navigation timeout */
    navigationTimeout: 30000,
  },

  /* Configure projects for major browsers */
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
    },
    /* Mobile viewport for responsive testing */
    {
      name: 'mobile-chrome',
      use: { ...devices['Pixel 5'] },
    },
    /*
     * Cross-engine smoke checks (WebKit / Firefox).
     * Stand in for manual Safari / iOS / Firefox verification during the UI refactor
     * (openspec/changes/ui-refactor/tasks.md 1.3.5). They only run the specs listed in
     * CROSS_ENGINE_SPECS. Playwright WebKit is not real Safari and cannot test screen readers.
     * Requires: npx playwright install webkit firefox
     */
    {
      name: 'webkit',
      testMatch: CROSS_ENGINE_SPECS,
      use: { ...devices['Desktop Safari'] },
    },
    {
      name: 'mobile-safari',
      testMatch: CROSS_ENGINE_SPECS,
      use: { ...devices['iPhone 13'] },
    },
    {
      name: 'firefox',
      testMatch: CROSS_ENGINE_SPECS,
      use: { ...devices['Desktop Firefox'] },
    },
  ],

  /* Global timeout for each test */
  timeout: 60000,

  /* Expect timeout */
  expect: {
    timeout: 10000,
  },

  /* Run local dev server before starting the tests */
  webServer: {
    // useTestClasspath: the e2e profile uses H2, which is a test-scoped dependency
    // On CI the committed CSS and JS are used as they are (the build job checks they are
    // current) and the application is compiled before Playwright starts
    command: `cd .. && ./mvnw spring-boot:run -DskipTests${process.env.CI ? ' -Dskip.frontend=true' : ''} -Dspring-boot.run.profiles=e2e -Dspring-boot.run.useTestClasspath=true`,
    url: 'http://localhost:8080/api/health',
    reuseExistingServer: !process.env.CI,
    timeout: process.env.CI ? 300000 : 120000,
    stdout: 'pipe',
    stderr: 'pipe',
  },

  /* Output folder for test artifacts */
  outputDir: 'test-results/artifacts',
});
