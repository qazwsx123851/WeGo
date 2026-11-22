import type { Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';

/**
 * The sample trip, walked the way a visitor who is not signed in walks it: from the landing
 * page, through every page of the trip, and out to signing in.
 *
 * What each page of the demo shows, and that each of its writes asks to sign in, is tested
 * with that page (E2E-OV-011, E2E-ROUTE-017, E2E-EXPENSE-013 and 018, E2E-PE-009,
 * E2E-SETTLE-008, E2E-DOC-009, E2E-MEM-011, E2E-CHAT-010, todo.spec.ts). Here: the demo as
 * a whole. It is the product's own templates with sample data, so nothing in it may lead
 * into the product, need a session, or fail.
 *
 * - E2E-DEMO-001: the walk: every page, every link stays in the demo, nothing fails
 * - E2E-DEMO-002: writing: the pages for it do not exist, and a request is refused
 * - E2E-DEMO-003: the walk without JavaScript; a form that is sent lands on signing in
 */

/** The trip's pages, in the order of its navigation: address, <html data-page>, the item marked as current. */
const PAGES: [string, string, string][] = [
  ['/demo/trip', 'overview', 'overview'],
  ['/demo/trip/activities', 'route', 'activities'],
  ['/demo/trip/expenses', 'expenses', 'expenses'],
  ['/demo/trip/documents', 'documents', 'documents'],
  ['/demo/trip/todos', 'todos', 'todos'],
];

/** Pages reached from inside another page */
const INNER: [string, string][] = [
  ['/demo/trip/personal-expenses', 'expenses'],
  ['/demo/trip/settlement', 'settlement'],
  ['/demo/trip/members', 'overview'],
];

/** Where every link of the page leads that does not stay in the demo, go to signing in or to the landing page. */
async function linksOutOfTheDemo(page: Page): Promise<string[]> {
  return page.evaluate(() =>
    [...document.querySelectorAll<HTMLAnchorElement>('a[href]')]
      .map((link) => new URL(link.href, location.href))
      .filter((url) => url.origin === location.origin)
      .map((url) => url.pathname)
      .filter((path) => !(path === '/' || path === '/login' || path === '/demo/trip' || path.startsWith('/demo/trip/')))
  );
}

test.describe('The sample trip', () => {
  test('E2E-DEMO-001: the walk: every page, every link stays in the demo, nothing fails', async ({ page }) => {
    const failed: string[] = [];
    const product: string[] = [];
    const problems: string[] = [];
    page.on('response', (response) => {
      const url = new URL(response.url());
      if (url.host !== 'localhost:8080') return;
      if (response.status() >= 400) failed.push(`${response.status()} ${url.pathname}`);
      if (url.pathname.startsWith('/trips') || url.pathname.startsWith('/api/trips')) product.push(url.pathname);
    });
    page.on('console', (message) => {
      if (message.type() === 'error' && !message.text().includes('fonts.g') && !message.text().includes('Viewport argument key')) {
        problems.push(`${new URL(page.url()).pathname}: ${message.text()}`);
      }
    });
    page.on('pageerror', (error) => problems.push(`${new URL(page.url()).pathname}: ${error.message}`));

    // In from the landing page
    await page.goto('/');
    await page.getByTestId('home-sample-card').click();
    await expect(page).toHaveURL(/\/demo\/trip$/);

    for (const [address, pageId, item] of PAGES) {
      await test.step(address, async () => {
        // By the trip's own navigation, the way a visitor moves
        if (address !== '/demo/trip') {
          await page.locator(`[data-testid="nav-trip-${item}"]:visible`).first().click();
        }
        await expect(page).toHaveURL(new RegExp(`${address}(\\?.*)?$`));
        await expect(page.locator('html')).toHaveAttribute('data-page', pageId);
        await expect(page.locator('html')).toHaveAttribute('data-ui', 'v3');
        await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
        await expect(page.locator('body')).toHaveAttribute('data-demo', 'true');
        await expect(page.getByTestId('demo-note')).toBeVisible();
        await expect(page.getByTestId('demo-signup')).toHaveAttribute('href', '/login');
        await expect(page.locator(`[data-testid="nav-trip-${item}"]:visible`).first()).toHaveAttribute('aria-current', 'page');
        // The assistant is on every page of the trip
        await expect(page.getByTestId('chat-toggle')).toBeVisible();
        expect(await linksOutOfTheDemo(page), `links on ${address}`).toEqual([]);
        expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
      });
    }

    for (const [address, pageId] of INNER) {
      await test.step(address, async () => {
        const response = await page.goto(address);
        expect(response?.status()).toBe(200);
        await expect(page.locator('html')).toHaveAttribute('data-page', pageId);
        await expect(page.locator('body')).toHaveAttribute('data-demo', 'true');
        await expect(page.getByTestId('demo-note')).toBeVisible();
        expect(await linksOutOfTheDemo(page), `links on ${address}`).toEqual([]);
      });
    }

    // Nothing failed, nothing of the product was asked for, and no session was made for it
    expect(failed).toEqual([]);
    expect(product).toEqual([]);
    expect(problems).toEqual([]);

    // Out: the way to sign up is on every page
    await page.goto('/demo/trip/todos');
    await page.getByTestId('demo-signup').click();
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByTestId('auth-google-login')).toBeVisible();

    // The visitor is still nobody: the product sends them to sign in
    await page.goto('/trips');
    await expect(page).toHaveURL(/\/login$/);
  });

  test('E2E-DEMO-002: writing: the pages for it do not exist, and a request is refused', async ({ page }) => {
    // The product's addresses for adding and editing have no page in the demo
    for (const address of [
      '/demo/trip/activities/new', '/demo/trip/expenses/create', '/demo/trip/documents/new',
      '/demo/trip/personal-expenses/create', '/demo/trip/edit', '/demo/trip/todos/new',
    ]) {
      const response = await page.goto(address);
      expect(response?.status(), address).toBe(404);
      await expect(page.getByTestId('error-title')).toHaveText('找不到這一頁');
    }
    // The error page, for someone not signed in: its way on leads to signing in
    await page.getByTestId('error-home').click();
    await expect(page).toHaveURL(/\/login$/);

    // A request sent anyway, with the page's own token, changes nothing and asks to sign in
    await page.goto('/demo/trip/todos');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    const before = await page.getByTestId('todo-row').count();
    expect(before).toBeGreaterThan(0);
    const answers = await page.evaluate(async () => {
      const token = document.querySelector<HTMLMetaElement>('meta[name="_csrf"]')!.content;
      const header = document.querySelector<HTMLMetaElement>('meta[name="_csrf_header"]')!.content;
      const send = async (method: string, address: string, htmx: boolean) => {
        const response = await fetch(address, {
          method,
          redirect: 'manual',
          headers: { [header]: token, 'Content-Type': 'application/x-www-form-urlencoded', ...(htmx ? { 'HX-Request': 'true' } : {}) },
          body: method === 'DELETE' ? undefined : 'title=x',
        });
        return { status: response.status, type: response.type, trigger: response.headers.get('HX-Trigger') };
      };
      return {
        plain: await send('POST', '/demo/trip/todos', false),
        htmx: await send('POST', '/demo/trip/todos', true),
        remove: await send('DELETE', '/demo/trip/todos/1', true),
      };
    });
    // Sent as a page load: a redirect (to /login?demo); sent by htmx: the event that opens the prompt
    expect(answers.plain.type).toBe('opaqueredirect');
    expect(answers.htmx.status).toBe(200);
    expect(answers.htmx.trigger).toBeTruthy();
    expect(answers.remove.status).toBe(200);
    expect(answers.remove.trigger).toBe(answers.htmx.trigger);

    await page.reload();
    await expect(page.getByTestId('todo-row')).toHaveCount(before);
  });

  test('E2E-DEMO-003: the walk without JavaScript; a form that is sent lands on signing in', async ({ browser, baseURL }) => {
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, reducedMotion: 'reduce' });
    await prepareContext(plain);
    const page = await plain.newPage();
    try {
      for (const [address, pageId] of [...PAGES.map(([a, id]) => [a, id] as [string, string]), ...INNER]) {
        const response = await page.goto(address);
        expect(response?.status(), address).toBe(200);
        await expect(page.locator('html')).toHaveAttribute('data-page', pageId);
        await expect(page.getByTestId('demo-note')).toBeVisible();
        await expect(page.locator('main').first()).toBeVisible();
      }

      // A todo's tick is a form: sent without script, the server answers with the way to sign in
      await page.goto('/demo/trip/todos');
      await page.getByTestId('todo-toggle').first().click();
      await expect(page).toHaveURL(/\/login\?demo$/);
      await expect(page.getByTestId('login-demo-note')).toContainText('範例行程只能看');
    } finally {
      await plain.close();
    }
  });
});
