import { test, expect } from '../fixtures/test';

/**
 * Frontend build output (UI refactor 1.5)
 *
 * Test ID mapping:
 * - E2E-BUILD-001: the bundled module loads and runs on a page
 * - E2E-BUILD-002: CSS and JS URLs carry a content hash, so a new build is never served stale
 * - E2E-BUILD-003: loading a page raises no Content-Security-Policy violation
 */
test.describe('Frontend build', () => {
  test('E2E-BUILD-001: the bundled module runs', async ({ page }) => {
    await page.goto('/login');

    // Set by src/main/frontend/src/js/boot.js
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    // The older deferred scripts still run next to it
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
});
