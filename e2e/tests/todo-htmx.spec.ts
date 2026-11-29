import type { Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { apiDelete, createTestTodo, createTestTrip } from '../fixtures/test-setup';

/**
 * Partial page updates with htmx, on the todo page (UI refactor 1.8; rebuilt in 3.4).
 *
 * Ticking a todo posts a form with htmx and the server answers with the list and the
 * counters. The tick itself shows at once and is taken back if the server refuses.
 *
 * Test ID mapping (the checks of tasks.md 1.8.6, and 3.4 from 010 on):
 * - E2E-HTMX-001: the list is replaced in place; no page load, focus and scroll stay
 * - E2E-HTMX-002: one response updates the list and the counters elsewhere on the page
 * - E2E-HTMX-003: a 5xx response shows an error and leaves the list alone
 * - E2E-HTMX-004: a 404 response shows an error and leaves the list alone
 * - E2E-HTMX-005: a redirect answer is followed as a page load, never placed in the list
 * - E2E-HTMX-006: an expired session leads to the login page
 * - E2E-HTMX-007: no Content-Security-Policy violation
 * - E2E-HTMX-008: the back button leaves the page in one step
 * - E2E-HTMX-009: the toggle works without JavaScript
 * - E2E-HTMX-010: the tick shows before the server answers, and is taken back on an error
 * - E2E-HTMX-011: the tabs show the todos by progress, and say when a tab has none
 */

async function openTodos(page: Page, titles: string[]): Promise<{ tripId: string; ids: string[] }> {
  await authenticateTestUser(page, { email: uniqueEmail('htmx'), name: 'Htmx Tester' });
  const tripId = await createTestTrip(page);
  const ids: string[] = [];
  for (const title of titles) {
    ids.push((await createTestTodo(page, tripId, title)).id);
  }
  await page.goto(`/trips/${tripId}/todos`);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
  return { tripId, ids };
}

const row = (page: Page, id: string) => page.locator(`[data-testid="todo-row"][data-id="${id}"]`);
const toggle = (page: Page, id: string) => row(page, id).getByTestId('todo-toggle');

/** Marks the document so a later check can tell whether the page was loaded again. */
async function markDocument(page: Page): Promise<void> {
  await page.evaluate(() => {
    (window as unknown as { __sameDocument?: boolean }).__sameDocument = true;
  });
}
const isSameDocument = (page: Page) =>
  page.evaluate(() => (window as unknown as { __sameDocument?: boolean }).__sameDocument === true);

test.describe('Todo status with htmx', () => {
  test('E2E-HTMX-001: the list updates in place, focus and scroll position stay', async ({ page }) => {
    const titles = Array.from({ length: 14 }, (_, i) => `待辦 ${i + 1}`);
    const { ids } = await openTodos(page, titles);
    // Pick one far down the page
    const target = (await page.getByTestId('todo-row').nth(11).getAttribute('data-id')) as string;
    expect(ids).toContain(target);

    await markDocument(page);
    await toggle(page, target).scrollIntoViewIfNeeded();
    await toggle(page, target).focus();
    const scrollBefore = await page.evaluate(() => window.scrollY);
    expect(scrollBefore).toBeGreaterThan(0);

    const responsePromise = page.waitForResponse((r) => r.url().endsWith(`/todos/${target}/status`));
    await page.keyboard.press('Enter');
    const response = await responsePromise;

    expect(response.status()).toBe(200);
    expect(response.request().headers()['hx-request']).toBe('true');
    // CSRF travels as a header on every htmx request
    expect(response.request().headers()['x-csrf-token'] ?? response.request().headers()['x-xsrf-token']).toBeTruthy();
    // The answer is a fragment, not a page
    expect(await response.text()).not.toContain('<html');

    await expect(row(page, target)).toHaveAttribute('data-status', 'COMPLETED');
    await expect(toggle(page, target)).toHaveAttribute('aria-checked', 'true');
    expect(await isSameDocument(page)).toBe(true);
    // The whole list was replaced: focus is on the same tick in the new list
    expect(await page.evaluate(() => document.activeElement?.id)).toBe(`todo-toggle-${target}`);
    expect(await page.evaluate(() => window.scrollY)).toBe(scrollBefore);
    await expect(page.getByTestId('todo-row')).toHaveCount(14);
    // A finished todo goes to the end of the list, as the server orders it
    await expect(page.getByTestId('todo-row').last()).toHaveAttribute('data-id', target);
  });

  test('E2E-HTMX-002: one response updates the list and the counters', async ({ page }) => {
    const { ids } = await openTodos(page, ['訂機票', '換日幣', '買網卡']);
    const progress = page.getByTestId('todo-progress-count');
    const count = (key: string) => page.locator(`#todo-count-${key}`);

    await expect(progress).toHaveText('0/3');
    await expect(count('all')).toHaveText('3');
    await expect(count('pending')).toHaveText('3');
    await expect(page.getByRole('progressbar', { name: '待辦完成進度' })).toHaveAttribute('aria-valuenow', '0');

    await toggle(page, ids[0]).click();
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'COMPLETED');
    await expect(progress).toHaveText('1/3');
    await expect(count('pending')).toHaveText('2');
    await expect(count('completed')).toHaveText('1');
    await expect(count('all')).toHaveText('3');
    await expect(page.getByRole('progressbar', { name: '待辦完成進度' })).toHaveAttribute('aria-valuenow', '1');

    // Ticking a finished todo puts it back
    await toggle(page, ids[0]).click();
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'PENDING');
    await expect(progress).toHaveText('0/3');
    await expect(count('completed')).toHaveText('0');

    await toggle(page, ids[1]).click();
    await expect(row(page, ids[1])).toHaveAttribute('data-status', 'COMPLETED');

    // What the page shows is what the server has
    await page.reload();
    await expect(row(page, ids[1])).toHaveAttribute('data-status', 'COMPLETED');
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'PENDING');
    await expect(page.getByTestId('todo-progress-count')).toHaveText('1/3');
  });

  test('E2E-HTMX-003: a server error shows a message and leaves the list alone', async ({ page }) => {
    const { ids } = await openTodos(page, ['訂機票']);
    await page.route('**/todos/*/status', (route) =>
      route.fulfill({ status: 500, contentType: 'text/html', body: '<html><body><h1 id="leaked">Server error page</h1></body></html>' })
    );

    await toggle(page, ids[0]).click();

    const message = page.getByTestId('toast-region').getByTestId('toast-error');
    await expect(message).toBeVisible();
    await expect(message).toContainText('伺服器發生錯誤');
    await expect(page.locator('#leaked')).toHaveCount(0);
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'PENDING');
    // The tick that showed at once is taken back
    await expect(toggle(page, ids[0])).toHaveAttribute('aria-checked', 'false');
    await expect(row(page, ids[0])).not.toHaveAttribute('data-done', 'true');
    await expect(page.getByTestId('todo-progress-count')).toHaveText('0/1');
  });

  test('E2E-HTMX-004: a todo deleted by someone else shows a message', async ({ page }) => {
    const { tripId, ids } = await openTodos(page, ['訂機票', '換日幣']);
    const deleted = await apiDelete(page, `/api/trips/${tripId}/todos/${ids[0]}`);
    expect(deleted.status).toBeLessThan(300);

    const responsePromise = page.waitForResponse((r) => r.url().endsWith(`/todos/${ids[0]}/status`));
    await toggle(page, ids[0]).click();
    expect((await responsePromise).status()).toBe(404);

    const message = page.getByTestId('toast-region').getByTestId('toast-error');
    await expect(message).toBeVisible();
    await expect(message).toContainText('找不到這筆資料');
    // The error page the server sent for the 404 is not placed in the list
    await expect(page.getByTestId('todo-list').locator('[data-testid="app-shell"], h1')).toHaveCount(0);
    await expect(page.getByTestId('todo-row')).toHaveCount(2);
  });

  test('E2E-HTMX-005: a redirect answer is followed as a page load, not placed in the list', async ({ page }) => {
    const { tripId, ids } = await openTodos(page, ['訂機票']);
    // Without the HX-Request header the server answers this post with a redirect to the list
    // (the path a browser without JavaScript takes). htmx receives a whole page that way.
    await page.route('**/todos/*/status', async (route) => {
      const headers = { ...route.request().headers() };
      delete headers['hx-request'];
      await route.continue({ headers });
    });
    await markDocument(page);

    await toggle(page, ids[0]).click();

    // The browser goes to where the redirect led: the document is loaded again
    await expect.poll(() => isSameDocument(page).catch(() => false)).toBe(false);
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/todos$`));
    // One page, not a page inside a row
    await expect(page.locator('[data-testid="app-shell"]')).toHaveCount(1);
    await expect(page.getByTestId('todo-list').locator('header, nav, [data-testid="todo-list"]')).toHaveCount(0);
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'COMPLETED');
  });

  test('E2E-HTMX-006: an expired session leads to the login page', async ({ page, context }) => {
    const { ids } = await openTodos(page, ['訂機票']);
    // The session ends while the page is open
    await context.clearCookies({ name: 'JSESSIONID' });

    await toggle(page, ids[0]).click();

    // The server redirects the request to the login page; the browser must end up there,
    // and the todo page must never show a login page inside the list.
    await page.waitForURL(/\/login/);
    await expect(page.getByTestId('todo-list')).toHaveCount(0);
  });

  test('E2E-HTMX-007: no Content-Security-Policy violation', async ({ page }) => {
    const violations: string[] = [];
    page.on('console', (msg) => {
      if (/content security policy|refused to (load|execute|apply|evaluate|connect)/i.test(msg.text())) {
        violations.push(msg.text());
      }
    });
    await page.addInitScript(() => {
      document.addEventListener('securitypolicyviolation', (e) => {
        console.error(`Content Security Policy violation: ${e.violatedDirective} ${e.blockedURI}`);
      });
    });

    const { ids } = await openTodos(page, ['訂機票', '換日幣']);
    await toggle(page, ids[0]).click();
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'COMPLETED');
    await toggle(page, ids[1]).click();
    await expect(row(page, ids[1])).toHaveAttribute('data-status', 'COMPLETED');

    expect(violations).toEqual([]);
  });

  test('E2E-HTMX-008: the back button leaves the page in one step', async ({ page }) => {
    const { tripId, ids } = await openTodos(page, ['訂機票']);
    await page.goto(`/trips/${tripId}`);
    await page.goto(`/trips/${tripId}/todos`);

    await toggle(page, ids[0]).click();
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'COMPLETED');
    await toggle(page, ids[0]).click();
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'PENDING');
    await toggle(page, ids[0]).click();
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'COMPLETED');
    // The address does not change with a status change, and no history entry is added
    expect(await page.evaluate(() => window.history.state)).toBeNull();
    expect(new URL(page.url()).pathname).toBe(`/trips/${tripId}/todos`);

    // 'commit': the assertions below wait for the content. Waiting for the load event made
    // this test time out now and then (a page restored from history does not always fire it).
    await page.goBack({ waitUntil: 'commit' });
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}$`));

    await page.goForward({ waitUntil: 'commit' });
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/todos$`));
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'COMPLETED');
  });

  test('E2E-HTMX-009: the toggle works without JavaScript', async ({ page, browser, baseURL }) => {
    const { tripId, ids } = await openTodos(page, ['訂機票']);

    const plain = await browser.newContext({
      baseURL,
      javaScriptEnabled: false,
      storageState: await page.context().storageState(),
    });
    await prepareContext(plain);
    try {
      const plainPage = await plain.newPage();
      await plainPage.goto(`/trips/${tripId}/todos`);
      await toggle(plainPage, ids[0]).click();

      await expect(plainPage).toHaveURL(new RegExp(`/trips/${tripId}/todos$`));
      await expect(row(plainPage, ids[0])).toHaveAttribute('data-status', 'COMPLETED');
    } finally {
      await plain.close();
    }
  });

  test('E2E-HTMX-010: the tick shows at once, and is taken back when the server refuses', async ({ page }) => {
    const { ids } = await openTodos(page, ['訂機票']);
    let answer: (() => Promise<void>) | undefined;
    const held = new Promise<void>((resolve) => {
      void page.route('**/todos/*/status', (route) => {
        answer = () => route.fulfill({ status: 403, contentType: 'text/html', body: '<html><body>forbidden</body></html>' });
        resolve();
      });
    });

    await toggle(page, ids[0]).click();
    await held;
    // The request is still out: the row is already ticked
    await expect(toggle(page, ids[0])).toHaveAttribute('aria-checked', 'true');
    await expect(row(page, ids[0])).toHaveAttribute('data-done', 'true');

    await answer!();
    await expect(toggle(page, ids[0])).toHaveAttribute('aria-checked', 'false');
    await expect(row(page, ids[0])).not.toHaveAttribute('data-done', 'true');
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'PENDING');
    await expect(page.getByTestId('toast-region').getByTestId('toast-error')).toContainText('沒有權限');
  });

  test('E2E-HTMX-011: the tabs show the todos by progress', async ({ page }) => {
    const { ids } = await openTodos(page, ['訂機票', '換日幣', '買網卡']);
    await toggle(page, ids[0]).click();
    await expect(row(page, ids[0])).toHaveAttribute('data-status', 'COMPLETED');
    const none = page.getByTestId('todo-none');
    await expect(none).toBeHidden();

    await page.getByTestId('todo-filter-completed').click();
    await expect(page.getByTestId('todo-filter-completed')).toHaveAttribute('aria-selected', 'true');
    await expect(row(page, ids[0])).toBeVisible();
    await expect(row(page, ids[1])).toBeHidden();
    await expect(row(page, ids[2])).toBeHidden();

    await page.getByTestId('todo-filter-pending').click();
    await expect(row(page, ids[0])).toBeHidden();
    await expect(row(page, ids[1])).toBeVisible();

    // Ticking under a tab: the answer replaces the list, and the tab still applies
    await toggle(page, ids[1]).click();
    await expect(row(page, ids[1])).toHaveAttribute('data-status', 'COMPLETED');
    await expect(row(page, ids[1])).toBeHidden();
    await expect(row(page, ids[2])).toBeVisible();

    await page.getByTestId('todo-filter-in-progress').click();
    await expect(page.getByTestId('todo-row').filter({ visible: true })).toHaveCount(0);
    await expect(none).toBeVisible();
    await expect(none).toHaveText('這個分類裡沒有待辦。');

    // With the keyboard: the arrow keys move between the tabs
    await page.keyboard.press('ArrowLeft');
    await expect(page.getByTestId('todo-filter-pending')).toHaveAttribute('aria-selected', 'true');
    await expect(row(page, ids[2])).toBeVisible();

    await page.getByTestId('todo-filter-all').click();
    await expect(page.getByTestId('todo-row').filter({ visible: true })).toHaveCount(3);
    await expect(none).toBeHidden();
  });
});
