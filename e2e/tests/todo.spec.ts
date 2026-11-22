import type { Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { apiDelete, apiPost, apiPut, createTestTodo, createTestTrip } from '../fixtures/test-setup';

/**
 * The todo page (UI refactor 3.4): the list, adding and editing in the sheet, deleting,
 * and the demo trip's read-only copy of the same page.
 *
 * Ticking, the counters and the tabs are in todo-htmx.spec.ts; how the sheet and its
 * address behave is in sheet-route.spec.ts. What a viewer may do is checked on the server
 * (TodoWebControllerTest).
 *
 * Test ID mapping:
 * - E2E-TODO-001: no todos: the empty state and its way to add the first one
 * - E2E-TODO-002: add a todo in the sheet: who, when and a note show in the row
 * - E2E-TODO-003: nothing typed: the error is at the field and what was typed stays
 * - E2E-TODO-004: edit a todo: title, progress; an emptied date is removed
 * - E2E-TODO-005: delete asks first; 取消 keeps the todo, 刪除 removes it
 * - E2E-TODO-006: a todo due before today is marked overdue until it is done
 * - E2E-TODO-007: changes made through the API show on the page
 * - E2E-TODO-008: the counters match what the server has
 * - E2E-TODO-009: the page loads none of the older libraries and scripts
 * - E2E-TODO-010: demo: the same page; a tick or an add asks to sign in and sends nothing
 * - E2E-TODO-011: demo without JavaScript: a write leads to the login page with a note
 */

async function openTrip(page: Page): Promise<string> {
  await authenticateTestUser(page, { email: uniqueEmail('todo'), name: '小美' });
  return createTestTrip(page);
}

async function openTodos(page: Page, tripId: string): Promise<void> {
  await page.goto(`/trips/${tripId}/todos`);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

const sheet = (page: Page) => page.getByTestId('route-sheet');
const rowOf = (page: Page, title: string) => page.getByTestId('todo-row').filter({ hasText: title });

/** A date `days` from today, as a date input wants it and as a row shows it. */
function dayFromToday(days: number): { iso: string; shown: string } {
  const date = new Date();
  date.setDate(date.getDate() + days);
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return { iso: `${date.getFullYear()}-${month}-${day}`, shown: `${month}/${day}` };
}

test.describe('Todo page', () => {
  test('E2E-TODO-001: no todos: the empty state and its way to add the first one', async ({ page }) => {
    const tripId = await openTrip(page);
    await openTodos(page, tripId);

    await expect(page.getByRole('heading', { level: 1, name: '待辦' })).toBeVisible();
    const empty = page.getByTestId('todo-list').getByTestId('empty-state');
    await expect(empty).toBeVisible();
    await expect(empty).toContainText('還沒有待辦');
    // Nothing to count and nothing to filter yet
    await expect(page.getByTestId('todo-progress')).toBeHidden();
    await expect(page.getByTestId('todo-filter-all')).toBeHidden();

    await page.getByTestId('todo-add-first').click();
    await expect(sheet(page)).toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('todo-title')).toBeFocused();
    await page.getByTestId('todo-title').fill('換日圓');
    await page.getByTestId('todo-save').click();

    await expect(rowOf(page, '換日圓')).toBeVisible();
    await expect(empty).toHaveCount(0);
    await expect(page.getByTestId('todo-progress')).toBeVisible();
    await expect(page.getByTestId('todo-filter-all')).toBeVisible();
    await expect(page.getByTestId('todo-progress-count')).toHaveText('0/1');
  });

  test('E2E-TODO-002: add a todo in the sheet', async ({ page }) => {
    const tripId = await openTrip(page);
    await createTestTodo(page, tripId, '買旅遊平安險');
    await openTodos(page, tripId);
    const due = dayFromToday(9);

    await page.getByTestId('todo-add').click();
    await expect(sheet(page).getByRole('heading', { name: '新增待辦' })).toBeVisible();
    await page.getByTestId('todo-title').fill('預訂晴空塔門票');
    await page.getByTestId('todo-assignee').selectOption({ label: '小美' });
    await page.getByTestId('todo-due').fill(due.iso);
    await page.getByTestId('todo-description').fill('線上買比現場便宜');

    const saved = page.waitForResponse((r) => r.url().endsWith(`/trips/${tripId}/todos`) && r.request().method() === 'POST');
    await page.getByTestId('todo-save').click();
    const response = await saved;
    expect(response.status()).toBe(200);
    expect(await response.text()).not.toContain('<html');

    await expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('toast-region')).toContainText('已新增待辦');
    const row = rowOf(page, '預訂晴空塔門票');
    await expect(row).toBeVisible();
    await expect(row).toContainText('線上買比現場便宜');
    await expect(row).toContainText(due.shown);
    await expect(row).not.toContainText('過期');
    // Who does it: the initial to see, the name to hear
    await expect(row.locator('.ui-avatar')).toHaveText('小');
    await expect(row).toContainText('負責：小美');
    await expect(page.getByTestId('todo-row')).toHaveCount(2);
    await expect(page.locator('#todo-count-all')).toHaveText('2');

    // Saved on the server, not only on the page
    await page.reload();
    await expect(rowOf(page, '預訂晴空塔門票')).toContainText('線上買比現場便宜');
  });

  test('E2E-TODO-003: nothing typed: the error is at the field and what was typed stays', async ({ page }) => {
    const tripId = await openTrip(page);
    await openTodos(page, tripId);
    const due = dayFromToday(3);

    await page.getByTestId('todo-add-first').click();
    await page.getByTestId('todo-due').fill(due.iso);
    await page.getByTestId('todo-description').fill('記得帶護照');
    await page.getByTestId('todo-save').click();

    const title = page.getByTestId('todo-title');
    await expect(title).toHaveAttribute('aria-invalid', 'true');
    await expect(title).toBeFocused();
    await expect(sheet(page)).toContainText('寫下要做的事');
    // The message belongs to the field for a screen reader too
    const describedBy = (await title.getAttribute('aria-describedby')) ?? '';
    const messageIds = describedBy.split(/\s+/).filter(Boolean);
    expect(messageIds.length).toBeGreaterThan(0);
    await expect(page.locator(`#${messageIds[messageIds.length - 1]}`)).toContainText('寫下要做的事');
    await expect(page.getByTestId('todo-due')).toHaveValue(due.iso);
    await expect(page.getByTestId('todo-description')).toHaveValue('記得帶護照');
    await expect(sheet(page)).toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('todo-row')).toHaveCount(0);

    await title.fill('帶護照');
    await page.getByTestId('todo-save').click();
    await expect(rowOf(page, '帶護照')).toContainText('記得帶護照');
  });

  test('E2E-TODO-004: edit a todo', async ({ page }) => {
    const tripId = await openTrip(page);
    const due = dayFromToday(5);
    const created = await apiPost(page, `/api/trips/${tripId}/todos`, { title: '訂機票', dueDate: due.iso });
    expect(created.status).toBe(201);
    await openTodos(page, tripId);

    await rowOf(page, '訂機票').getByTestId('todo-edit').click();
    await expect(sheet(page).getByRole('heading', { name: '編輯待辦' })).toBeVisible();
    await expect(page.getByTestId('todo-title')).toHaveValue('訂機票');
    await expect(page.getByTestId('todo-due')).toHaveValue(due.iso);

    await page.getByTestId('todo-title').fill('訂機票與住宿');
    await page.getByTestId('todo-due').fill('');
    await page.getByTestId('todo-status-in-progress').click();
    await page.getByTestId('todo-save').click();

    await expect(page.getByTestId('toast-region')).toContainText('已儲存待辦');
    const row = rowOf(page, '訂機票與住宿');
    await expect(row).toHaveAttribute('data-status', 'IN_PROGRESS');
    await expect(row).toContainText('進行中');
    await expect(row).not.toContainText(due.shown);
    await expect(page.locator('#todo-count-in-progress')).toHaveText('1');
    await expect(page.locator('#todo-count-pending')).toHaveText('0');

    // Ticking a todo in progress completes it
    await row.getByTestId('todo-toggle').click();
    await expect(row).toHaveAttribute('data-status', 'COMPLETED');
    await expect(row).not.toContainText('進行中');
  });

  test('E2E-TODO-005: delete asks first', async ({ page }) => {
    const tripId = await openTrip(page);
    await createTestTodo(page, tripId, '換日圓');
    await createTestTodo(page, tripId, '買網卡');
    await openTodos(page, tripId);
    let dialogs = 0;
    page.on('dialog', (dialog) => {
      dialogs += 1;
      void dialog.dismiss();
    });

    await rowOf(page, '換日圓').getByTestId('todo-edit').click();
    await page.getByTestId('todo-delete').click();
    const confirm = page.getByTestId('confirm-dialog');
    await expect(confirm).toBeVisible();
    await expect(confirm).toContainText('刪除這項待辦？');
    await expect(confirm).toContainText('無法復原');

    // 取消: nothing is sent, the sheet is still there
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(confirm).toBeHidden();
    await expect(sheet(page)).toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('todo-row')).toHaveCount(2);

    await page.getByTestId('todo-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('toast-region')).toContainText('已刪除待辦');
    await expect(page.getByTestId('todo-row')).toHaveCount(1);
    await expect(rowOf(page, '換日圓')).toHaveCount(0);
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/todos$`));
    // The page's own dialog asked, not the browser's
    expect(dialogs).toBe(0);

    await page.reload();
    await expect(page.getByTestId('todo-row')).toHaveCount(1);
  });

  test('E2E-TODO-006: overdue until done', async ({ page }) => {
    const tripId = await openTrip(page);
    const past = dayFromToday(-3);
    const today = dayFromToday(0);
    expect((await apiPost(page, `/api/trips/${tripId}/todos`, { title: '買保險', dueDate: past.iso })).status).toBe(201);
    expect((await apiPost(page, `/api/trips/${tripId}/todos`, { title: '換日圓', dueDate: today.iso })).status).toBe(201);
    await openTodos(page, tripId);

    const late = rowOf(page, '買保險');
    await expect(late).toContainText(`過期 ${past.shown}`);
    // Due today is not late yet
    await expect(rowOf(page, '換日圓')).toContainText(today.shown);
    await expect(rowOf(page, '換日圓')).not.toContainText('過期');

    await late.getByTestId('todo-toggle').click();
    await expect(late).toHaveAttribute('data-status', 'COMPLETED');
    await expect(late).not.toContainText('過期');
    await expect(late).toContainText(past.shown);
  });

  test('E2E-TODO-007: changes made through the API show on the page', async ({ page }) => {
    const tripId = await openTrip(page);
    const first = await createTestTodo(page, tripId, '原始標題');
    const second = await createTestTodo(page, tripId, '會被刪除');

    expect((await apiPut(page, `/api/trips/${tripId}/todos/${first.id}`, { title: '更新標題' })).status).toBe(200);
    await openTodos(page, tripId);
    await expect(rowOf(page, '更新標題')).toBeVisible();
    await expect(rowOf(page, '原始標題')).toHaveCount(0);
    await expect(rowOf(page, '會被刪除')).toBeVisible();

    expect([200, 204]).toContain((await apiDelete(page, `/api/trips/${tripId}/todos/${second.id}`)).status);
    await page.reload();
    await expect(rowOf(page, '會被刪除')).toHaveCount(0);
    await expect(page.getByTestId('todo-row')).toHaveCount(1);
  });

  test('E2E-TODO-008: the counters match what the server has', async ({ page }) => {
    const tripId = await openTrip(page);
    await createTestTodo(page, tripId, '統計一');
    const second = await createTestTodo(page, tripId, '統計二');
    const third = await createTestTodo(page, tripId, '統計三');
    await apiPut(page, `/api/trips/${tripId}/todos/${second.id}`, { status: 'IN_PROGRESS' });
    await apiPut(page, `/api/trips/${tripId}/todos/${third.id}`, { status: 'COMPLETED' });

    await openTodos(page, tripId);

    await expect(page.getByTestId('todo-progress-count')).toHaveText('1/3');
    await expect(page.locator('#todo-count-all')).toHaveText('3');
    await expect(page.locator('#todo-count-pending')).toHaveText('1');
    await expect(page.locator('#todo-count-in-progress')).toHaveText('1');
    await expect(page.locator('#todo-count-completed')).toHaveText('1');
    const meter = page.getByRole('progressbar', { name: '待辦完成進度' });
    await expect(meter).toHaveAttribute('aria-valuenow', '1');
    await expect(meter).toHaveAttribute('aria-valuemax', '3');
    // Finished todos come last
    await expect(page.getByTestId('todo-row').last()).toContainText('統計三');
  });

  test('E2E-TODO-009: the page loads none of the older libraries and scripts', async ({ page }) => {
    const requests: string[] = [];
    page.on('request', (request) => requests.push(request.url()));
    const tripId = await openTrip(page);
    requests.length = 0;
    await openTodos(page, tripId);
    await page.waitForLoadState('networkidle');

    const unwanted = requests.filter((url) => /animejs|anime\.min|flatpickr|lottie|chart\.js|\/js\/todo\.js|\/js\/app\.js|\/js\/common\.js/i.test(url));
    expect(unwanted).toEqual([]);
    expect(await page.locator('script:not([src]):not([type="application/json"])').count()).toBe(
      await page.locator('head script:not([src])').count()
    );
    expect(await page.locator('[onclick], [onchange], [onsubmit]').count()).toBe(0);
  });
});

test.describe('Todo page in the demo trip', () => {
  test('E2E-TODO-010: a tick or an add asks to sign in and sends nothing', async ({ page }) => {
    const writes: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
    });
    await page.goto('/demo/trip/todos');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    // The product's own page, saying what it is
    await expect(page.locator('html')).toHaveAttribute('data-page', 'todos');
    const note = page.getByTestId('demo-note');
    await expect(note).toContainText('這是範例行程');
    await expect(page.getByTestId('demo-signup')).toHaveAttribute('href', '/login');
    const rows = page.getByTestId('todo-row');
    expect(await rows.count()).toBeGreaterThan(2);
    const before = await rows.evaluateAll((all) => all.map((row) => `${row.getAttribute('data-id')}:${row.getAttribute('data-status')}`));
    const countBefore = await page.getByTestId('todo-progress-count').textContent();

    // A tick
    const firstToggle = rows.first().getByTestId('todo-toggle');
    const checkedBefore = await firstToggle.getAttribute('aria-checked');
    await firstToggle.click();
    const prompt = page.getByTestId('confirm-dialog');
    await expect(prompt).toBeVisible();
    await expect(prompt).toContainText('登入之後就能編輯');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();
    await expect(firstToggle).toHaveAttribute('aria-checked', checkedBefore ?? 'false');
    await expect(firstToggle).toBeFocused();

    // Adding
    await page.getByTestId('todo-add').click();
    await expect(prompt).toBeVisible();
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await expect(page).toHaveURL(/\/demo\/trip\/todos$/);
    await page.keyboard.press('Escape');
    await expect(prompt).toBeHidden();

    // Editing
    await rows.first().getByTestId('todo-edit').click();
    await expect(prompt).toBeVisible();
    await page.getByTestId('confirm-dialog-cancel').click();

    // The tabs are not writes: they work
    await page.getByTestId('todo-filter-completed').click();
    await expect(rows.filter({ visible: true }).first()).toHaveAttribute('data-status', 'COMPLETED');
    await page.getByTestId('todo-filter-all').click();

    expect(writes).toEqual([]);
    expect(await rows.evaluateAll((all) => all.map((row) => `${row.getAttribute('data-id')}:${row.getAttribute('data-status')}`))).toEqual(before);
    await expect(page.getByTestId('todo-progress-count')).toHaveText(countBefore ?? '');

    // 登入 leads to the login page
    await firstToggle.click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await page.waitForURL(/\/login$/);
  });

  test('E2E-TODO-011: without JavaScript a write leads to the login page with a note', async ({ browser, baseURL }) => {
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false });
    await prepareContext(plain);
    try {
      const page = await plain.newPage();
      await page.goto('/demo/trip/todos');
      await expect(page.getByTestId('demo-note')).toBeVisible();
      const first = page.getByTestId('todo-row').first();
      const id = await first.getAttribute('data-id');
      const status = await first.getAttribute('data-status');

      await first.getByTestId('todo-toggle').click();
      await page.waitForURL(/\/login\?demo/);
      await expect(page.getByTestId('login-demo-note')).toContainText('範例行程只能看');

      await page.goto('/demo/trip/todos');
      await expect(page.locator(`[data-testid="todo-row"][data-id="${id}"]`)).toHaveAttribute('data-status', status ?? '');

      // The demo has no address for a form
      const response = await page.goto('/demo/trip/todos/new');
      expect(response?.status()).toBe(404);
    } finally {
      await plain.close();
    }
  });
});

test.describe('Todo API Integration', () => {
  test('GET /api/trips/{id}/todos requires authentication or returns error', async ({ request }) => {
    const response = await request.get('/api/trips/00000000-0000-0000-0000-000000000001/todos');

    // Should return 401/403 (unauthenticated) or 404 (not found) or 200 with error
    expect([200, 401, 403, 404]).toContain(response.status());
  });

  test('POST /api/trips/{id}/todos requires authentication', async ({ request }) => {
    const response = await request.post('/api/trips/00000000-0000-0000-0000-000000000001/todos', {
      data: {
        title: 'Test Todo',
      },
    });

    // Should return 401/403 (unauthenticated) or 404 (not found)
    expect([401, 403, 404]).toContain(response.status());
  });
});
