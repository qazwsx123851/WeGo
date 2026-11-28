import type { Locator, Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';

/**
 * The pages outside the app: the landing page, signing in and the error page
 * (templates/index.html, login.html, error/error.html; components/public.css).
 *
 * None of them has a script of its own. What the error page says for each status, and
 * when trying again is offered, are unit tests (ErrorPageTest, HomeControllerTest): a
 * failure on the server's side cannot be caused from here.
 *
 * - E2E-PUB-001: the landing page leads to signing in and to the sample trip
 * - E2E-PUB-002: the name on the board is the page's one animation
 * - E2E-PUB-003: someone signed in is led to their trips
 * - E2E-PUB-004: the landing page at phone and at desktop width
 * - E2E-PUB-005: the landing page loads nothing from outside but its fonts
 * - E2E-PUB-006: the sign-in page says what brought the person there, and which browsers work
 * - E2E-PUB-007: an address that does not exist
 * - E2E-PUB-008: an address in the wrong form
 * - E2E-PUB-009: an address that does not exist, for someone not signed in: 404, not the sign-in page
 * - E2E-PUB-010: the three pages without JavaScript
 * - E2E-PUB-011: an address that has a page still leads to signing in
 */

const cells = (flap: Locator) =>
  flap.locator('.ui-flap').evaluateAll((all) => all.map((cell) => (cell as HTMLElement).dataset.c).join(''));

async function sideways(page: Page): Promise<number> {
  return page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
}

test.describe('Landing page', () => {
  test('E2E-PUB-001: the landing page leads to signing in and to the sample trip', async ({ page }) => {
    await page.goto('/');

    await expect(page).toHaveTitle(/WeGo/);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('一群人出門，看同一份行程');
    // The name is text for a screen reader; the cells over it are decoration
    await expect(page.getByTestId('home-brand').locator('wego-flap')).toHaveAttribute('value', 'WEGO');
    await expect(page.getByTestId('home-brand').locator('.sr-only')).toHaveText('WEGO');
    await expect(page.locator('h1')).toHaveCount(1);

    const signIn = page.getByTestId('auth-google-login');
    await expect(signIn).toHaveText('使用 Google 帳號登入');
    await expect(signIn).toHaveAttribute('href', '/oauth2/authorization/google');
    await expect(page.getByTestId('home-trips')).toHaveCount(0);

    // What a trip holds: five parts, each with a sentence
    await expect(page.getByTestId('home-parts').locator('li')).toHaveCount(5);
    await expect(page.getByTestId('home-parts')).toContainText('路線');
    await expect(page.getByTestId('home-parts')).toContainText('花費');
    await expect(page.getByTestId('home-parts')).toContainText('待辦');
    await expect(page.getByTestId('home-parts')).not.toContainText(/分帳|代辦/);

    // The sample trip is shown as the card it is in the app, and is under way today
    const card = page.getByTestId('home-sample-card');
    await expect(card).toHaveAttribute('href', '/demo/trip');
    await expect(card).toHaveAttribute('data-state', 'ongoing');
    await expect(page.getByTestId('home-sample-card-tag')).toHaveText('第 2 天');
    const title = (await card.locator('.ui-pass__title').innerText()).trim();

    await card.click();
    await expect(page).toHaveURL(/\/demo\/trip$/);
    await expect(page.getByTestId('trip-title')).toHaveText(title);
    await expect(page.getByTestId('demo-note')).toBeVisible();

    await page.goto('/');
    await page.getByTestId('home-demo-link').click();
    await expect(page).toHaveURL(/\/demo\/trip$/);
  });

  test('E2E-PUB-002: the name on the board is the page\'s one animation', async ({ page }) => {
    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');

    await expect(page.locator('wego-flap')).toHaveCount(1);
    await expect(page.locator('wego-flap[autoplay]')).toHaveCount(1);
    const flap = page.getByTestId('home-brand').locator('wego-flap');
    await expect(flap.locator('.ui-flaps')).toHaveAttribute('aria-hidden', 'true');
    await expect(flap.locator('.ui-flap')).toHaveCount(4);
    // The cells run through other letters and stop on the name
    await expect.poll(() => cells(flap)).toBe('WEGO');

    // Nothing on the page keeps moving once it has arrived
    await page.waitForTimeout(1500);
    const running = await page.evaluate(() => document.getAnimations().filter((a) => a.playState === 'running').length);
    expect(running).toBe(0);
  });

  test('E2E-PUB-002b: with reduced motion the name is there at once', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');

    const flap = page.getByTestId('home-brand').locator('wego-flap');
    expect(await cells(flap)).toBe('WEGO');
    expect(await flap.locator('.ui-flap [style*="transform"]').count()).toBe(0);
  });

  test('E2E-PUB-003: someone signed in is led to their trips', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('pub-home'), name: '小明' });
    await page.goto('/');

    await expect(page.getByTestId('auth-google-login')).toHaveCount(0);
    const trips = page.getByTestId('home-trips');
    await expect(trips).toHaveText('回到我的行程');
    await trips.click();
    await expect(page).toHaveURL(/\/trips$/);
  });

  test('E2E-PUB-004: the landing page at phone and at desktop width', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto('/');
    expect(await sideways(page)).toBe(0);
    const board = page.getByTestId('home-board');
    const sample = page.getByTestId('home-sample');
    let boardBox = (await board.boundingBox())!;
    let sampleBox = (await sample.boundingBox())!;
    // One column: the board, then the sample trip. Both ways in are on the first screen
    expect(sampleBox.y).toBeGreaterThanOrEqual(boardBox.y + boardBox.height);
    for (const id of ['auth-google-login', 'home-demo-link']) {
      const box = (await page.getByTestId(id).boundingBox())!;
      expect(box.y + box.height, id).toBeLessThanOrEqual(844);
      expect(box.height, id).toBeGreaterThanOrEqual(44);
    }

    await page.setViewportSize({ width: 1280, height: 800 });
    expect(await sideways(page)).toBe(0);
    boardBox = (await board.boundingBox())!;
    sampleBox = (await sample.boundingBox())!;
    // Two columns: the sample trip beside the board
    expect(sampleBox.x).toBeGreaterThanOrEqual(boardBox.x + boardBox.width);
    expect(Math.abs(sampleBox.y - boardBox.y)).toBeLessThan(8);
  });

  test('E2E-PUB-005: the landing page loads nothing from outside but its fonts', async ({ page, baseURL }) => {
    const own = new URL(baseURL ?? 'http://localhost:8080').host;
    const outside: string[] = [];
    const scripts: string[] = [];
    const problems: string[] = [];
    page.on('request', (request) => {
      const url = new URL(request.url());
      if (url.host !== own && !/^fonts\.(googleapis|gstatic)\.com$/.test(url.host)) {
        outside.push(request.url());
      }
      if (request.resourceType() === 'script') scripts.push(url.pathname);
    });
    page.on('console', (message) => {
      // WebKit reports the viewport's interactive-widget key, which it does not know, as an error
      if (message.type() === 'error' && !message.text().includes('fonts.g') && !message.text().includes('Viewport argument key')) {
        problems.push(message.text());
      }
    });
    page.on('pageerror', (error) => problems.push(error.message));

    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');
    await page.waitForLoadState('networkidle');

    expect(outside).toEqual([]);
    expect(scripts.filter((path) => /landing|anime|flatpickr/.test(path))).toEqual([]);
    expect(problems).toEqual([]);
    expect(await page.evaluate(() => 'anime' in window || 'flatpickr' in window || 'LandingAnimation' in window)).toBe(false);
    // No handlers written into the markup
    expect(await page.locator('[onclick], [onload], [onsubmit]').count()).toBe(0);
  });
});

test.describe('Sign-in page', () => {
  test('E2E-PUB-006: the sign-in page says what brought the person there, and which browsers work', async ({ page }) => {
    await page.goto('/login');

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('登入 WeGo');
    await expect(page.getByTestId('auth-google-login')).toHaveAttribute('href', '/oauth2/authorization/google');
    await expect(page.getByTestId('login-browsers')).toContainText('Safari 16.4、Chrome 111、Firefox 128');
    await expect(page.getByTestId('login-demo-link')).toHaveAttribute('href', '/demo/trip');
    for (const id of ['login-error', 'login-expired', 'login-demo-note']) {
      await expect(page.getByTestId(id)).toHaveCount(0);
    }
    expect(await sideways(page)).toBe(0);

    await page.goto('/login?error=true');
    await expect(page.getByTestId('login-error')).toHaveAttribute('role', 'alert');
    await expect(page.getByTestId('login-error')).toContainText('沒有登入成功');

    await page.goto('/login?expired=true');
    await expect(page.getByTestId('login-expired')).toHaveAttribute('role', 'alert');
    await expect(page.getByTestId('login-expired')).toContainText('登入已經過期');

    await page.goto('/login?demo');
    await expect(page.getByTestId('login-demo-note')).toHaveAttribute('role', 'status');
    await expect(page.getByTestId('login-demo-note')).toContainText('範例行程只能看');

    // The name leads back to the landing page
    const home = page.getByTestId('auth-back-home');
    const box = (await home.boundingBox())!;
    expect(box.height).toBeGreaterThanOrEqual(44);
    await home.click();
    await expect(page).toHaveURL(/\/$/);
    await expect(page.getByTestId('home-board')).toBeVisible();
  });
});

test.describe('Error page', () => {
  test('E2E-PUB-007: an address that does not exist', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('pub-404'), name: '小明' });
    const response = await page.goto('/no-such-page-here');

    expect(response?.status()).toBe(404);
    await expect(page.getByTestId('error-page')).toBeVisible();
    await expect(page.getByTestId('error-title')).toHaveText('找不到這一頁');
    await expect(page.getByTestId('error-text')).not.toBeEmpty();
    await expect(page.getByTestId('error-status')).toHaveText('代碼 404');
    await expect(page).toHaveTitle(/找不到這一頁/);
    // A mistake in the address cannot be tried again; there is no handler in the markup
    await expect(page.getByTestId('error-retry')).toHaveCount(0);
    await expect(page.getByTestId('error-login')).toHaveCount(0);
    expect(await page.locator('[onclick]').count()).toBe(0);
    expect(await sideways(page)).toBe(0);
    // No navigation on this page: the way on is the button
    await expect(page.locator('wego-nav')).toHaveCount(0);

    await page.getByTestId('error-home').click();
    await expect(page).toHaveURL(/\/trips$/);
  });

  test('E2E-PUB-008: an address in the wrong form', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('pub-400'), name: '小明' });
    const response = await page.goto('/trips/not-an-id/expenses');

    expect(response?.status()).toBe(400);
    await expect(page.getByTestId('error-title')).toHaveText('這個網址打不開');
    await expect(page.getByTestId('error-status')).toHaveText('代碼 400');
    await expect(page.getByTestId('error-retry')).toHaveCount(0);
    // Nothing from the exception is on the page
    await expect(page.getByTestId('error-page')).not.toContainText(/Exception|UUID|java\.|Failed to convert/);
    await expect(page.getByTestId('error-home')).toHaveAttribute('href', '/trips');
  });

  test('E2E-PUB-009: an address that does not exist, for someone not signed in', async ({ page }) => {
    const response = await page.goto('/no-such-page-here');

    // Told straight away, not after signing in
    expect(response?.status()).toBe(404);
    await expect(page).toHaveURL(/\/no-such-page-here$/);
    await expect(page.getByTestId('error-title')).toHaveText('找不到這一頁');
    await expect(page.getByTestId('error-status')).toHaveText('代碼 404');

    // The way on leads to the sign-in page, and from there nowhere unexpected:
    // the address that failed was not kept as the place to return to
    await expect(page.getByTestId('error-home')).toHaveAttribute('href', '/trips');
    await page.getByTestId('error-home').click();
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByTestId('auth-google-login')).toBeVisible();
  });

  test('E2E-PUB-011: an address that has a page still leads to signing in', async ({ page }) => {
    // Whether or not this trip exists is not something a visitor is told
    for (const path of [
      '/trips',
      '/trips/00000000-0000-0000-0000-000000000000',
      '/trips/00000000-0000-0000-0000-000000000000/expenses',
      '/invite/not-a-real-token',
      '/profile',
    ]) {
      const response = await page.goto(path);
      expect(response?.status(), path).toBe(200);
      await expect(page, path).toHaveURL(/\/login$/);
      await expect(page.getByTestId('auth-google-login')).toBeVisible();
    }
  });
});

test.describe('Without JavaScript', () => {
  test('E2E-PUB-010: the three pages without JavaScript', async ({ browser, baseURL }) => {
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, reducedMotion: 'reduce' });
    await prepareContext(plain);
    const page = await plain.newPage();
    try {
      await page.goto('/');
      // The name is plain text in the same place
      await expect(page.getByTestId('home-brand')).toHaveText('WEGO');
      await expect(page.getByTestId('home-brand')).toBeVisible();
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      await expect(page.getByTestId('home-sample-card')).toBeVisible();
      await page.getByTestId('home-demo-link').click();
      await expect(page).toHaveURL(/\/demo\/trip$/);
      await expect(page.getByTestId('trip-title')).toBeVisible();

      await page.goto('/login?expired=true');
      await expect(page.getByTestId('login-expired')).toBeVisible();
      await expect(page.getByTestId('auth-google-login')).toBeVisible();

      // An address with nothing behind it: the error page, and its way on works
      // (no session id is written into the link)
      await page.goto('/no-such-page-here');
      await expect(page.getByTestId('error-title')).toHaveText('找不到這一頁');
      await expect(page.getByTestId('error-home')).toHaveAttribute('href', '/trips');
      await page.getByTestId('error-home').click();
      await expect(page).toHaveURL(/\/login$/);
    } finally {
      await plain.close();
    }
  });
});
