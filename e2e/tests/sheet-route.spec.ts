import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { createTestActivity, createTestTodo, createTestTrip } from '../fixtures/test-setup';

/**
 * The sheet whose content has an address (UI refactor 3.0; design.md, Decision 5;
 * src/main/frontend/src/js/lib/sheet-route.js). Tried on the todo page, the first page that
 * uses it: …/todos/new and …/todos/{id}/edit.
 *
 * Runs in every engine: it is about the history, which browsers do not handle alike.
 *
 * Test ID mapping:
 * - E2E-SHEET-001: a link opens the sheet over the page: the address changes, the page is not loaded again
 * - E2E-SHEET-002: back closes the sheet, forward opens it again; the page underneath is as it was
 * - E2E-SHEET-003: ✕, Esc and 取消 close it and take the address back; the history does not grow
 * - E2E-SHEET-004: the address opened directly shows the page with the sheet open; closing leaves the page's address
 * - E2E-SHEET-005: reloading keeps the sheet open
 * - E2E-SHEET-006: saving closes the sheet, updates the page and says so; back does not open the form again
 * - E2E-SHEET-007: with something wrong the sheet stays, with the error and what was typed
 * - E2E-SHEET-008: without JavaScript: the form is on the page, 取消 is a link, saving redirects with a message
 * - E2E-SHEET-009: an address that cannot be loaded: a message, no sheet, the address stays
 * - E2E-SHEET-010: a modified click opens the address in a new tab, as a link does
 * - E2E-SHEET-011: focus goes into the sheet and returns to the link that opened it
 * - E2E-SHEET-012: a link inside the open sheet (the route page: a stop → 編輯) changes what the sheet shows
 *                  and its address without a new history entry; one step back closes the sheet
 */

async function openTodos(page: Page, titles: string[] = ['訂機票']): Promise<{ tripId: string; ids: string[]; list: string }> {
  await authenticateTestUser(page, { email: uniqueEmail('sheet'), name: 'Sheet Tester' });
  const tripId = await createTestTrip(page);
  const ids: string[] = [];
  for (const title of titles) {
    ids.push((await createTestTodo(page, tripId, title)).id);
  }
  const list = `/trips/${tripId}/todos`;
  await page.goto(list);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
  return { tripId, ids, list };
}

const sheet = (page: Page) => page.getByTestId('route-sheet');
const expectOpen = (page: Page) => expect(sheet(page)).toHaveAttribute('data-open', /.*/);
const expectClosed = (page: Page) => expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
const path = (page: Page) => new URL(page.url()).pathname;

/** Closes the notifications: they lie over the top of the page, where the 新增 button is. */
async function dismissToasts(page: Page): Promise<void> {
  const close = page.getByTestId('toast-region').getByRole('button', { name: '關閉通知' });
  // All at once: a notification that is already leaving cannot be clicked one by one
  await close.evaluateAll((buttons) => buttons.forEach((button) => (button as HTMLElement).click()));
  await expect(page.getByTestId('toast-region').locator('.ui-toast')).toHaveCount(0);
}

/**
 * Waits until the page transition is over. Only needed without JavaScript: a click that
 * Playwright starts while the browser is still cross-fading two documents never gets
 * through (the transition's layer takes the pointer), although a person's click does.
 */
async function transitionOver(page: Page): Promise<void> {
  await expect.poll(() => page.evaluate(() => document.getAnimations().length)).toBe(0);
}

async function markDocument(page: Page): Promise<void> {
  await page.evaluate(() => {
    (window as unknown as { __sameDocument?: boolean }).__sameDocument = true;
  });
}
const isSameDocument = (page: Page) =>
  page.evaluate(() => (window as unknown as { __sameDocument?: boolean }).__sameDocument === true);

test.describe('Sheet with an address', () => {
  test('E2E-SHEET-001: a link opens the sheet over the page', async ({ page }) => {
    const { list } = await openTodos(page);
    await markDocument(page);

    const loaded = page.waitForResponse((r) => r.url().endsWith(`${list}/new`));
    await page.getByTestId('todo-add').click();
    const response = await loaded;
    // The server was asked for the form alone
    expect(response.request().headers()['hx-request']).toBe('true');
    expect(await response.text()).not.toContain('<html');

    await expectOpen(page);
    expect(path(page)).toBe(`${list}/new`);
    await expect(sheet(page).getByRole('dialog', { name: '新增待辦' })).toBeVisible();
    await expect(page.getByTestId('todo-row')).toHaveCount(1);
    expect(await isSameDocument(page)).toBe(true);
  });

  test('E2E-SHEET-002: back closes the sheet, forward opens it again', async ({ page }) => {
    const titles = Array.from({ length: 14 }, (_, i) => `待辦 ${i + 1}`);
    const { list, ids } = await openTodos(page, titles);
    await markDocument(page);
    const target = page.locator(`[data-testid="todo-row"][data-id="${ids[10]}"]`);
    await target.scrollIntoViewIfNeeded();
    const scrollBefore = await page.evaluate(() => window.scrollY);

    await target.getByTestId('todo-edit').click();
    await expectOpen(page);
    expect(path(page)).toBe(`${list}/${ids[10]}/edit`);
    await expect(page.getByTestId('todo-title')).toHaveValue('待辦 11');

    await page.goBack({ waitUntil: 'commit' });
    await expectClosed(page);
    expect(path(page)).toBe(list);
    expect(await isSameDocument(page)).toBe(true);
    expect(await page.evaluate(() => window.scrollY)).toBe(scrollBefore);
    await expect(page.getByTestId('todo-row')).toHaveCount(14);

    await page.goForward({ waitUntil: 'commit' });
    await expectOpen(page);
    expect(path(page)).toBe(`${list}/${ids[10]}/edit`);
    await expect(page.getByTestId('todo-title')).toHaveValue('待辦 11');
    expect(await isSameDocument(page)).toBe(true);

    await page.goBack({ waitUntil: 'commit' });
    await expectClosed(page);
    expect(path(page)).toBe(list);
  });

  test('E2E-SHEET-003: ✕, Esc and 取消 close it; the history does not grow', async ({ page }) => {
    const { tripId, list } = await openTodos(page);
    // Arrive from the overview, so "back" from the list has somewhere to go
    await page.goto(`/trips/${tripId}`);
    await page.goto(list);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    const lengthBefore = await page.evaluate(() => window.history.length);

    await page.getByTestId('todo-add').click();
    await expectOpen(page);
    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(list);

    await page.getByTestId('todo-add').click();
    await expectOpen(page);
    await page.keyboard.press('Escape');
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(list);

    await page.getByTestId('todo-add').click();
    await expectOpen(page);
    await page.getByTestId('todo-cancel').click();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(list);

    // Three times opened and closed: at most the one entry a closed sheet leaves ahead
    expect(await page.evaluate(() => window.history.length)).toBeLessThanOrEqual(lengthBefore + 1);
    // One step back leaves the list
    await page.goBack({ waitUntil: 'commit' });
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}$`));
  });

  test('E2E-SHEET-004: the address opened directly shows the page with the sheet open', async ({ page }) => {
    const { tripId, list, ids } = await openTodos(page);
    await page.goto(`/trips/${tripId}`);

    await page.goto(`${list}/${ids[0]}/edit`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(sheet(page).getByRole('dialog', { name: '編輯待辦' })).toBeVisible();
    await expect(page.getByTestId('todo-title')).toHaveValue('訂機票');
    // The page it belongs to is underneath
    await expect(page.getByTestId('todo-row')).toHaveCount(1);

    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);
    expect(path(page)).toBe(list);

    // The form's address was replaced, not left behind: back goes to where we came from
    await page.goBack({ waitUntil: 'commit' });
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}$`));
  });

  test('E2E-SHEET-005: reloading keeps the sheet open', async ({ page }) => {
    const { list } = await openTodos(page);
    await page.getByTestId('todo-add').click();
    await expectOpen(page);

    await page.reload();
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    expect(path(page)).toBe(`${list}/new`);
    await expectOpen(page);
    await expect(page.getByTestId('todo-title')).toBeVisible();

    // And it still works: save from here
    await page.getByTestId('todo-title').fill('換日圓');
    await page.getByTestId('todo-save').click();
    await expectClosed(page);
    expect(path(page)).toBe(list);
    await expect(page.getByTestId('todo-row')).toHaveCount(2);
  });

  test('E2E-SHEET-006: saving closes the sheet, updates the page and says so', async ({ page }) => {
    const { tripId, list } = await openTodos(page);
    await page.goto(`/trips/${tripId}`);
    await page.goto(list);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await markDocument(page);

    await page.getByTestId('todo-add').click();
    await page.getByTestId('todo-title').fill('換日圓');
    await page.getByTestId('todo-title').press('Enter');

    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(list);
    await expect(page.getByTestId('toast-region')).toContainText('已新增待辦');
    await expect(page.getByTestId('todo-row')).toHaveCount(2);
    await expect(page.getByTestId('todo-progress-count')).toHaveText('0/2');
    expect(await isSameDocument(page)).toBe(true);
    // The sheet is empty of the sent form's values when it opens again
    await dismissToasts(page);
    await page.getByTestId('todo-add').click();
    await expectOpen(page);
    await expect(page.getByTestId('todo-title')).toHaveValue('');
    await page.keyboard.press('Escape');
    await expectClosed(page);

    // Back leaves the list; it does not show the form again
    await expect.poll(() => path(page)).toBe(list);
    await page.goBack({ waitUntil: 'commit' });
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}$`));
  });

  test('E2E-SHEET-007: with something wrong the sheet stays', async ({ page }) => {
    const { list } = await openTodos(page);
    await page.getByTestId('todo-add').click();
    await page.getByTestId('todo-description').fill('備註留著');

    const answered = page.waitForResponse((r) => r.url().endsWith(list) && r.request().method() === 'POST');
    await page.getByTestId('todo-save').click();
    // 200 with the form: htmx does not swap error answers
    expect((await answered).status()).toBe(200);

    await expectOpen(page);
    expect(path(page)).toBe(`${list}/new`);
    await expect(page.getByTestId('todo-title')).toHaveAttribute('aria-invalid', 'true');
    await expect(page.getByTestId('todo-title')).toBeFocused();
    await expect(page.getByTestId('todo-description')).toHaveValue('備註留著');
    await expect(sheet(page).getByRole('heading', { name: '新增待辦' })).toBeVisible();
    await expect(page.getByTestId('todo-row')).toHaveCount(1);
    await expect(page.getByTestId('toast-region').getByTestId('toast-error')).toHaveCount(0);
  });

  test('E2E-SHEET-008: without JavaScript', async ({ page, browser, baseURL }) => {
    const { list, ids } = await openTodos(page);
    const plain = await browser.newContext({
      baseURL,
      javaScriptEnabled: false,
      storageState: await page.context().storageState(),
    });
    try {
      const plainPage = await plain.newPage();
      await plainPage.goto(list);
      // The link is a link
      await plainPage.getByTestId('todo-add').click();
      await expect(plainPage).toHaveURL(new RegExp(`${list}/new$`));
      await transitionOver(plainPage);
      const form = plainPage.getByTestId('route-sheet');
      await expect(form.getByRole('heading', { name: '新增待辦' })).toBeVisible();
      await expect(plainPage.getByTestId('todo-title')).toBeVisible();
      // …on top of the page, inside the window
      const box = await plainPage.getByTestId('todo-save').boundingBox();
      const viewport = plainPage.viewportSize();
      expect(box).not.toBeNull();
      expect(box!.y + box!.height).toBeLessThanOrEqual(viewport!.height);

      // 取消 and ✕ lead back to the page
      await expect(plainPage.getByTestId('route-sheet-close')).toHaveAttribute('href', list);
      await plainPage.getByTestId('todo-cancel').click();
      await expect(plainPage).toHaveURL(new RegExp(`${list}$`));
      await expect(plainPage.getByTestId('todo-title')).toBeHidden();
      await transitionOver(plainPage);

      // Something wrong: the form again, with the error
      await plainPage.goto(`${list}/new`);
      await transitionOver(plainPage);
      await plainPage.getByTestId('todo-description').fill('備註留著');
      await plainPage.getByTestId('todo-save').click();
      await expect(plainPage.getByTestId('todo-title')).toHaveAttribute('aria-invalid', 'true');
      await expect(plainPage.getByTestId('todo-description')).toHaveValue('備註留著');
      await transitionOver(plainPage);

      // Saving redirects to the page and the message is there
      await plainPage.getByTestId('todo-title').fill('換日圓');
      await plainPage.getByTestId('todo-save').click();
      await expect(plainPage).toHaveURL(new RegExp(`${list}$`));
      await expect(plainPage.getByTestId('todo-row')).toHaveCount(2);
      await expect(plainPage.locator('body')).toContainText('已新增待辦');

      // Editing and deleting work the same way
      await plainPage.goto(`${list}/${ids[0]}/edit`);
      await transitionOver(plainPage);
      await plainPage.getByTestId('todo-title').fill('訂機票與住宿');
      await plainPage.getByTestId('todo-save').click();
      await expect(plainPage).toHaveURL(new RegExp(`${list}$`));
      await expect(plainPage.getByTestId('todo-row').filter({ hasText: '訂機票與住宿' })).toHaveCount(1);

      await plainPage.goto(`${list}/${ids[0]}/edit`);
      await transitionOver(plainPage);
      await plainPage.getByTestId('todo-delete').click();
      await expect(plainPage).toHaveURL(new RegExp(`${list}$`));
      await expect(plainPage.getByTestId('todo-row')).toHaveCount(1);
    } finally {
      await plain.close();
    }
  });

  test('E2E-SHEET-009: an address that cannot be loaded', async ({ page }) => {
    const { list } = await openTodos(page);
    await page.route('**/todos/new', (route) =>
      route.fulfill({ status: 500, contentType: 'text/html', body: '<html><body><h1 id="leaked">Server error page</h1></body></html>' })
    );

    await page.getByTestId('todo-add').click();

    await expect(page.getByTestId('toast-region').getByTestId('toast-error')).toContainText('伺服器發生錯誤');
    await expectClosed(page);
    expect(path(page)).toBe(list);
    await expect(page.locator('#leaked')).toHaveCount(0);
    // The button is usable again
    await expect(page.getByTestId('todo-add')).not.toHaveAttribute('aria-busy', 'true');

    await page.unroute('**/todos/new');
    await dismissToasts(page);
    await page.getByTestId('todo-add').click();
    await expectOpen(page);
  });

  test('E2E-SHEET-010: a modified click opens the address in a new tab', async ({ page, context }) => {
    const { list } = await openTodos(page);

    const [tab] = await Promise.all([
      context.waitForEvent('page'),
      page.getByTestId('todo-add').click({ modifiers: ['ControlOrMeta'] }),
    ]);
    await tab.waitForURL(`**${list}/new`);
    await expect(tab.getByTestId('todo-title')).toBeVisible();
    // This tab stays as it was
    await expectClosed(page);
    expect(path(page)).toBe(list);
    await tab.close();
  });

  test('E2E-SHEET-011: focus goes into the sheet and returns to the link', async ({ page }) => {
    await openTodos(page);
    const add = page.getByTestId('todo-add');

    await add.focus();
    await page.keyboard.press('Enter');
    await expectOpen(page);
    await expect(page.getByTestId('todo-title')).toBeFocused();
    // The page behind cannot be reached
    expect(await page.getByTestId('todo-page').evaluate((main) => main.closest('[inert]') !== null)).toBe(true);

    await page.keyboard.press('Escape');
    await expectClosed(page);
    await expect(add).toBeFocused();
  });

  test('E2E-SHEET-012: a link inside the open sheet changes its content, not the history', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('sheet-in'), name: 'Sheet Tester' });
    const tripId = await createTestTrip(page);
    await createTestActivity(page, tripId, { placeName: '淺草寺' });
    const list = `/trips/${tripId}/activities`;
    // Arrive from the overview, so "back" from the list has somewhere to go
    await page.goto(`/trips/${tripId}`);
    await page.goto(`${list}?day=1`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await markDocument(page);
    const stop = page.getByTestId('route-stop').first();
    const id = await stop.getAttribute('data-id');

    await stop.locator('a').click();
    await expectOpen(page);
    expect(path(page)).toBe(`${list}/${id}`);
    const lengthInSheet = await page.evaluate(() => window.history.length);

    // 編輯 is a link to another address of the sheet
    const loaded = page.waitForResponse((r) => r.url().endsWith(`${list}/${id}/edit`));
    await page.getByTestId('stop-edit').click();
    expect((await loaded).request().headers()['hx-request']).toBe('true');
    await expect(page.getByTestId('stop-form')).toBeVisible();
    await expect(page.getByTestId('stop-detail')).toHaveCount(0);
    await expectOpen(page);
    await expect(sheet(page).getByRole('dialog', { name: '編輯這一站' })).toBeVisible();
    expect(path(page)).toBe(`${list}/${id}/edit`);
    expect(await page.evaluate(() => window.history.length)).toBe(lengthInSheet);
    expect(await isSameDocument(page)).toBe(true);

    // One step back closes the sheet: the stop's details are not an entry of their own
    await page.goBack({ waitUntil: 'commit' });
    await expectClosed(page);
    expect(path(page)).toBe(list);
    expect(await isSameDocument(page)).toBe(true);

    // Forward opens what the sheet showed last
    await page.goForward({ waitUntil: 'commit' });
    await expectOpen(page);
    expect(path(page)).toBe(`${list}/${id}/edit`);
    await expect(page.getByTestId('stop-form')).toBeVisible();

    // Reloading keeps it
    await page.reload();
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(page.getByTestId('stop-name')).toHaveValue('淺草寺');

    await page.keyboard.press('Escape');
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(list);
  });
});
