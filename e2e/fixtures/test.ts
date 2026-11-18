/**
 * Shared Playwright `test` for all specs.
 *
 * Import `test` and `expect` from here instead of '@playwright/test'.
 *
 * It prepares every browser context so that tests start from a predictable page:
 *
 * - Third-party images are answered locally. The trip overview loads weather icons from
 *   openweathermap.org; when that host is slow or unreachable the page never becomes
 *   network-idle and every test that waits for it times out.
 * - The first-visit tour on the dashboard is marked as seen. Its overlay covers the whole
 *   page and swallows clicks.
 *
 * Nothing in the app is changed.
 */
import { test as base, expect, BrowserContext } from '@playwright/test';

/** 1×1 transparent PNG */
const TRANSPARENT_PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
  'base64'
);

const EXTERNAL_IMAGES = /^https?:\/\/openweathermap\.org\/img\//;

/**
 * Prepares a browser context (see the file comment). The default context gets this
 * automatically; call it yourself for a context made with `browser.newContext()`.
 *
 * Pass `{ onboarding: true }` to keep the first-visit tour, for a test about the tour itself.
 */
export async function prepareContext(
  context: BrowserContext,
  opts?: { onboarding?: boolean }
): Promise<void> {
  await context.route(EXTERNAL_IMAGES, (route) =>
    route.fulfill({ status: 200, contentType: 'image/png', body: TRANSPARENT_PNG })
  );

  if (!opts?.onboarding) {
    await context.addInitScript(() => {
      try {
        localStorage.setItem('wego_onboarded', '1');
      } catch {
        /* storage unavailable */
      }
    });
  }
}

export const test = base.extend({
  context: async ({ context }, use) => {
    await prepareContext(context);
    await use(context);
  },
});

export { expect };
