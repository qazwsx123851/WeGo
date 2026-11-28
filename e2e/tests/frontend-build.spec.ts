import { test, expect, refusedSoFar, toolMayBeRefused } from '../fixtures/test';

/**
 * Frontend build output (UI refactor 1.5)
 *
 * Test ID mapping:
 * - E2E-BUILD-001: the bundled module loads and runs on a page
 * - E2E-BUILD-002: CSS and JS URLs carry a content hash, so a new build is never served stale
 * - E2E-BUILD-003: loading a page raises no Content-Security-Policy violation
 * - E2E-BUILD-004: an inline script or style added to a page does not run, and the tests notice
 * - E2E-BUILD-005: the files of the drag-and-drop list and of the calendar are fetched only
 *                  by a page that shows one
 * - E2E-BUILD-006: when such a file cannot be fetched the page works with what the server
 *                  rendered, and the file is asked for again later
 * - E2E-BUILD-007: the page lists the features that are on
 */
const LAZY_FILE = /\/js\/dist\/(sortable|date-range)-[0-9a-f]{8,}\.js$/;
test.describe('Frontend build', () => {
  test('E2E-BUILD-001: the bundled module runs', async ({ page }) => {
    await page.goto('/login');

    // Set by src/main/frontend/src/js/boot.js
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    // The shared tools are reachable for the component page and for tests (WeGo.ui)
    expect(await page.evaluate(() => typeof (window as unknown as { WeGo?: unknown }).WeGo)).toBe('object');
  });

  test('E2E-BUILD-002: stylesheet and bundle URLs carry a content hash', async ({ page }) => {
    await page.goto('/login');

    const css = await page.locator('link[rel="stylesheet"][href*="/css/styles"]').getAttribute('href');
    const js = await page.locator('script[type="module"][src*="/js/dist/app"]').getAttribute('src');

    expect(css).toMatch(/\/css\/styles-[0-9a-f]{8,}\.css$/);
    expect(js).toMatch(/\/js\/dist\/app-[0-9a-f]{8,}\.js$/);

    for (const url of [css!, js!]) {
      const response = await page.request.get(url);
      expect(response.status()).toBe(200);
      expect(response.headers()['cache-control']).toContain('max-age=31536000');
    }
  });

  test('E2E-BUILD-003: no Content-Security-Policy violation', async ({ page }) => {
    const violations: string[] = [];
    page.on('console', (message) => {
      if (/Content Security Policy|Content-Security-Policy/i.test(message.text())) {
        violations.push(message.text());
      }
    });

    await page.goto('/login');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    expect(violations).toEqual([]);
  });

  test('E2E-BUILD-004: an inline script or style does not run, and the tests notice', async ({ page }) => {
    // This test adds them itself; every other test fails when a page does (fixtures/test.ts)
    toolMayBeRefused(/^(script|style)-src-elem: inline on \/login/);
    await page.goto('/login');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    const colour = await page.evaluate(() => getComputedStyle(document.body).backgroundColor);

    // From a timer, the way a script of the page would add them
    await page.evaluate(() => {
      setTimeout(() => {
        const script = document.createElement('script');
        script.textContent = 'window.__inlineRan = true';
        document.head.appendChild(script);
        const style = document.createElement('style');
        style.textContent = 'body { background: rgb(255, 0, 0) !important }';
        document.head.appendChild(style);
        document.documentElement.dataset.inlineAdded = 'true';
      }, 0);
    });
    await expect(page.locator('html')).toHaveAttribute('data-inline-added', 'true');

    expect(await page.evaluate(() => '__inlineRan' in window)).toBe(false);
    expect(await page.evaluate(() => getComputedStyle(document.body).backgroundColor)).toBe(colour);
    await expect.poll(() => refusedSoFar().join('\n')).toContain('script-src-elem: inline on /login');
    await expect.poll(() => refusedSoFar().join('\n')).toContain('style-src-elem: inline on /login');
  });

  test('E2E-BUILD-005: the heavy elements are fetched only where a page shows one', async ({ page }) => {
    const fetched: string[] = [];
    page.on('request', (request) => {
      const file = LAZY_FILE.exec(new URL(request.url()).pathname)?.[1];
      if (file) fetched.push(file);
    });

    // A page with neither a list to rearrange nor a calendar
    await page.goto('/login');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    expect(fetched).toEqual([]);
    expect(await page.evaluate(() => [customElements.get('wego-sortable'), customElements.get('wego-date-range')].map(Boolean))).toEqual([false, false]);

    // The component page has both. Ready means they work: nothing more to wait for
    await page.goto('/dev/ui');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    expect([...fetched].sort()).toEqual(['date-range', 'sortable']);
    await expect(page.getByTestId('dev-dates-range-calendar')).toBeAttached();
    await expect(page.getByTestId('dev-sortable')).toHaveAttribute('data-ready', '');

    // Their addresses carry a content hash and are cached like the bundle's
    for (const name of ['sortable', 'date-range']) {
      const address = await page.locator(`meta[name="wego-module-${name}"]`).getAttribute('content');
      expect(address).toMatch(LAZY_FILE);
      const response = await page.request.get(address!);
      expect(response.status()).toBe(200);
      expect(response.headers()['cache-control']).toContain('max-age=31536000');
    }
  });

  test('E2E-BUILD-006: without the file the page still works, and asks again later', async ({ page }) => {
    let refuse = true;
    let asked = 0;
    // A second attempt has `?retry=1`: a browser does not import a failed address again
    await page.route(/\/js\/dist\/date-range-[0-9a-f]+\.js(\?.*)?$/, (route) => {
      asked += 1;
      return refuse ? route.abort('failed') : route.continue();
    });

    await page.goto('/dev/ui');
    // The missing file does not hold the page up
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    expect(asked).toBe(1);

    // What the server rendered: two native date fields that can be filled in
    const start = page.getByTestId('dev-dates-range-start');
    await expect(start).toBeVisible();
    await expect(start).toHaveAttribute('type', 'date');
    await start.fill('2027-03-15');
    await expect(start).toHaveValue('2027-03-15');
    await expect(page.getByTestId('dev-dates-range-calendar')).toHaveCount(0);
    // The other element is not affected
    await expect(page.getByTestId('dev-sortable')).toHaveAttribute('data-ready', '');

    // The next time the page changes, the file is asked for again
    refuse = false;
    await page.evaluate(() => document.body.append(document.createElement('span')));
    await expect(page.getByTestId('dev-dates-range-calendar')).toBeAttached();
    expect(asked).toBe(2);
    // What was typed into the native field is the calendar's range now
    await expect(start).toHaveValue('2027-03-15');
  });

  test('E2E-BUILD-007: the page lists the features that are on', async ({ page }) => {
    await page.goto('/login');
    await expect(page.locator('meta[name="wego-features"]')).toHaveAttribute('content', 'assistant-streaming live-updates offline');
  });
});
