import { test, expect, refusedSoFar, toolMayBeRefused } from '../fixtures/test';

/**
 * Frontend build output (UI refactor 1.5)
 *
 * Test ID mapping:
 * - E2E-BUILD-001: the bundled module loads and runs on a page
 * - E2E-BUILD-002: CSS and JS URLs carry a content hash, so a new build is never served stale
 * - E2E-BUILD-003: loading a page raises no Content-Security-Policy violation
 * - E2E-BUILD-004: an inline script or style added to a page does not run, and the tests notice
 */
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
});
