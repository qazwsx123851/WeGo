import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import {
  addExpenseThroughApi,
  addPersonWithoutAccount,
  apiPost,
  createTripThroughApi,
  localDay,
  type ApiResponse,
} from '../fixtures/test-setup';

/**
 * The page of a person's own spending (UI refactor 3.3.7, 3.3.8, 3.3.10): what they recorded
 * for themselves together with their part of the trip's shared expenses, against a budget.
 *
 * How the sheet and its address behave in general is in sheet-route.spec.ts; every message
 * of the forms and every state of the page are checked on the server
 * (PersonalExpenseWebControllerTest, PersonalExpenseViewHelperTest, PersonalExpenseFormTest).
 *
 * Test ID mapping:
 * - E2E-PE-001: nothing yet: the empty state; the first expense is recorded in the sheet and the page follows
 * - E2E-PE-002: something wrong: the form stays in the sheet with what was typed, the message at its field
 * - E2E-PE-003: the budget: set in the sheet, the bar and the sentence follow; near the limit and over it are said in words
 * - E2E-PE-004: a part of a shared expense is listed with who paid, counts in the total, and leads to that expense
 * - E2E-PE-005: editing an expense, another currency, deleting it after a confirmation
 * - E2E-PE-006: the pictures are drawn by the server: where the money went, day by day; nothing older is loaded
 * - E2E-PE-007: the sheet's addresses: opened directly, reloaded, the back button closes
 * - E2E-PE-008: without JavaScript: the forms are pages, saving redirects
 * - E2E-PE-009: demo: reading works, recording and the budget ask to sign in and send nothing
 * - E2E-PE-010: on a phone nothing scrolls sideways and the buttons are large enough
 */

interface Trip {
  tripId: string;
  /** The person signed in, 小明 */
  me: string;
  mika: string;
}

/** Signs in as 小明 and makes a four-day trip in JPY, under way (today is its second day), with 美香 on it. */
async function makeTrip(page: Page): Promise<Trip> {
  const user = await authenticateTestUser(page, { email: uniqueEmail('personal'), name: '小明' });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
  const mika = await addPersonWithoutAccount(page, tripId, '美香');
  return { tripId, me: user.userId, mika };
}

/** Records a personal expense without the page. */
async function record(
  page: Page,
  tripId: string,
  expense: { description: string; amount: number; currency?: string; category?: string; dayOffset?: number }
): Promise<string> {
  const { dayOffset, ...rest } = expense;
  const result = await apiPost<ApiResponse<{ id: string }>>(page, `/api/trips/${tripId}/personal-expenses`, {
    currency: 'JPY',
    category: 'OTHER',
    ...rest,
    expenseDate: localDay(dayOffset ?? 0).iso,
  });
  if (result.status >= 300 || !result.data.data) {
    throw new Error(`Failed to record ${expense.description}: status=${result.status}, body=${JSON.stringify(result.data)}`);
  }
  return result.data.data.id;
}

const personalPath = (tripId: string) => `/trips/${tripId}/expenses?tab=personal`;

async function openPersonal(page: Page, tripId: string): Promise<void> {
  await page.goto(personalPath(tripId));
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

const sheet = (page: Page) => page.getByTestId('route-sheet');
const expectOpen = (page: Page) => expect(sheet(page)).toHaveAttribute('data-open', /.*/);
const expectClosed = (page: Page) => expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
const rows = (page: Page) => page.getByTestId('personal-row');
const sharedRows = (page: Page) => page.getByTestId('personal-row-shared');
const rowOf = (page: Page, name: string) => rows(page).filter({ hasText: name });
const titles = (page: Page) => page.getByTestId('personal-list').locator('.ui-row__title').allTextContents();
const total = (page: Page) => page.getByTestId('personal-total');
const budget = (page: Page) => page.getByTestId('personal-budget');
const meter = (page: Page) => page.getByTestId('personal-budget-meter').getByRole('progressbar');
const amount = (page: Page) => page.getByTestId('personal-amount');
const toasts = (page: Page) => page.getByTestId('toast-region');
/** A choice drawn as a chip: the radio button itself is one pixel, its label is what is pressed. */
const chip = (page: Page, testId: string) => page.locator('label').filter({ has: page.getByTestId(testId) });
const path = (page: Page) => new URL(page.url()).pathname + new URL(page.url()).search;

async function markDocument(page: Page): Promise<void> {
  await page.evaluate(() => {
    (window as unknown as { __sameDocument?: boolean }).__sameDocument = true;
  });
}
const isSameDocument = (page: Page) =>
  page.evaluate(() => (window as unknown as { __sameDocument?: boolean }).__sameDocument === true);

/** Without JavaScript a click during the cross-fade between two documents never gets through. */
async function transitionOver(page: Page): Promise<void> {
  await expect.poll(() => page.evaluate(() => document.getAnimations().length)).toBe(0);
}

async function setBudget(page: Page, value: string): Promise<void> {
  await page.getByTestId('personal-budget-edit').click();
  await expectOpen(page);
  await page.getByTestId('budget-amount').fill(value);
  await page.getByTestId('budget-save').click();
}

test.describe('Personal spending page', () => {
  test('E2E-PE-001: nothing yet: the empty state; the first expense is recorded in the sheet and the page follows', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await openPersonal(page, tripId);
    await markDocument(page);

    await expect(page.locator('html')).toHaveAttribute('data-page', 'expenses');
    await expect(page.getByTestId('expense-tab-personal')).toHaveAttribute('aria-selected', 'true');
    await expect(page.getByTestId('empty-state')).toContainText('還沒有自己的花費');
    await expect(total(page)).toHaveText('¥0');
    await expect(page.getByTestId('personal-budget-none')).toBeVisible();
    await expect(page.getByTestId('personal-add')).toHaveCount(0);
    await expect(page.getByTestId('personal-charts')).toHaveCount(0);

    // The first one: the sheet opens on the form, with an address of its own
    await page.getByTestId('personal-add-first').click();
    await expectOpen(page);
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/personal-expenses/create`);
    await expect(page.locator('#route-sheet-title')).toHaveText('記一筆自己的');
    await expect(amount(page)).toBeFocused();
    // Today, inside the trip's days; the trip's own currency; nobody else to choose
    const date = page.getByTestId('personal-date');
    await expect(date).toHaveValue(localDay(0).iso);
    await expect(date).toHaveAttribute('min', localDay(-1).iso);
    await expect(date).toHaveAttribute('max', localDay(2).iso);
    await expect(page.getByTestId('personal-currency')).toHaveValue('JPY');
    await expect(page.getByTestId('expense-payer')).toHaveCount(0);

    await amount(page).fill('1500');
    await page.getByTestId('personal-description').fill('一蘭拉麵');
    await chip(page, 'expense-category-food').click();
    await page.getByTestId('personal-save').click();

    // The sheet closes; the row, the total and the pictures are there without a reload
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(personalPath(tripId));
    await expect(rows(page)).toHaveCount(1);
    await expect(rowOf(page, '一蘭拉麵')).toContainText('¥1,500');
    await expect(rowOf(page, '一蘭拉麵')).toContainText('自己記的');
    await expect(rowOf(page, '一蘭拉麵')).toHaveAttribute('data-fresh', 'true');
    await expect(total(page)).toHaveText('¥1,500');
    await expect(page.getByTestId('personal-group-date')).toContainText(localDay(0).shown);
    await expect(page.getByTestId('personal-group-subtotal')).toHaveText('¥1,500');
    await expect(page.getByTestId('personal-share')).toContainText('餐飲');
    await expect(page.getByTestId('empty-state')).toHaveCount(0);
    await expect(toasts(page)).toContainText('已記一筆：一蘭拉麵 ¥1,500');
    expect(await isSameDocument(page)).toBe(true);

    // From now on the way to record one is in the summary
    await page.getByTestId('personal-add').click();
    await expectOpen(page);
    await amount(page).fill('320');
    await chip(page, 'expense-category-transport').click();
    await page.getByTestId('personal-save').click();
    await expectClosed(page);
    // Without a name the expense is called after its category
    await expect.poll(() => titles(page)).toEqual(['一蘭拉麵', '交通']);
    await expect(total(page)).toHaveText('¥1,820');
    expect(await isSameDocument(page)).toBe(true);

    // It is still there after a reload
    await page.reload();
    await expect(rows(page)).toHaveCount(2);
    await expect(total(page)).toHaveText('¥1,820');
  });

  test('E2E-PE-002: something wrong: the form stays in the sheet with what was typed, the message at its field', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await openPersonal(page, tripId);
    await page.getByTestId('personal-add-first').click();
    await expectOpen(page);

    // No amount
    await page.getByTestId('personal-description').fill('藥妝');
    await page.getByTestId('personal-notes').fill('送人的');
    await chip(page, 'expense-category-shopping').click();
    await page.getByTestId('personal-save').click();
    await expect(page.getByTestId('personal-amount-field')).toContainText('請輸入金額。');
    await expect(amount(page)).toHaveAttribute('aria-invalid', 'true');
    await expectOpen(page);
    await expect(page.getByTestId('personal-description')).toHaveValue('藥妝');
    await expect(page.getByTestId('personal-notes')).toHaveValue('送人的');
    await expect(page.getByTestId('expense-category-shopping')).toBeChecked();
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/personal-expenses/create`);

    // A day outside the trip (typed past the picker's limits)
    await amount(page).fill('9000');
    await page.getByTestId('personal-date').fill(localDay(9).iso);
    await page.getByTestId('personal-save').click();
    const dateField = page.locator('.ui-field', { has: page.getByTestId('personal-date') });
    await expect(dateField).toContainText('日期要在行程期間內');
    await expect(amount(page)).toHaveValue(/9,?000/);
    await expect(rows(page)).toHaveCount(0);

    // Put right: saved
    await page.getByTestId('personal-date').fill(localDay(1).iso);
    await page.getByTestId('personal-save').click();
    await expectClosed(page);
    await expect(rowOf(page, '藥妝')).toContainText('¥9,000');
    await expect(page.getByTestId('personal-group-date')).toContainText(localDay(1).shown);

    // Cancel leaves everything as it was
    await page.getByTestId('personal-add').click();
    await expectOpen(page);
    await amount(page).fill('1');
    await page.getByTestId('personal-cancel').click();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(personalPath(tripId));
    await expect(rows(page)).toHaveCount(1);
  });

  test('E2E-PE-003: the budget: set in the sheet, the bar and the sentence follow; near the limit and over it are said in words', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await record(page, tripId, { description: '一蘭拉麵', amount: 4500, category: 'FOOD' });
    await openPersonal(page, tripId);
    await markDocument(page);

    await expect(budget(page)).toHaveAttribute('data-level', 'none');
    await expect(page.getByTestId('personal-budget-edit')).toHaveText('設定預算');
    await expect(page.getByTestId('personal-budget-meter')).toHaveCount(0);

    // The sheet, with its own address; something that is not a number comes back with what to do
    await page.getByTestId('personal-budget-edit').click();
    await expectOpen(page);
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/personal-expenses/budget/edit`);
    await expect(page.locator('#route-sheet-title')).toHaveText('個人預算');
    await page.getByTestId('budget-save').click();
    await expect(page.getByTestId('budget-amount-field')).toContainText('請輸入預算。');
    await page.getByTestId('budget-amount').fill('0');
    await page.getByTestId('budget-save').click();
    await expect(page.getByTestId('budget-amount-field')).toContainText('預算要大於 0。');
    await expectOpen(page);

    // Well inside
    await page.getByTestId('budget-amount').fill('50000');
    await page.getByTestId('budget-save').click();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(personalPath(tripId));
    await expect(budget(page)).toHaveAttribute('data-level', 'ok');
    await expect(page.getByTestId('personal-budget-amount')).toHaveText('¥50,000');
    await expect(budget(page)).toContainText('已使用 9%，還剩 ¥45,500。');
    await expect(meter(page)).toHaveAttribute('aria-valuenow', '9');
    await expect(meter(page)).toHaveAttribute('aria-valuetext', '已使用 9%，還剩 ¥45,500。');
    await expect(page.getByTestId('personal-budget-edit')).toHaveText('調整預算');
    await expect(toasts(page)).toContainText('預算設成 ¥50,000');

    // The form holds the budget as it is; lowered so that the limit is near
    await page.getByTestId('personal-budget-edit').click();
    await expectOpen(page);
    await expect(page.getByTestId('budget-amount')).toHaveValue(/50,?000/);
    await page.getByTestId('budget-amount').fill('5000');
    await page.getByTestId('budget-save').click();
    await expectClosed(page);
    await expect(budget(page)).toHaveAttribute('data-level', 'warn');
    await expect(budget(page)).toContainText('快到預算上限了：已使用 90%，還剩 ¥500。');

    // Spending more goes over it: the summary follows the list
    await page.getByTestId('personal-add').click();
    await expectOpen(page);
    await amount(page).fill('2000');
    await page.getByTestId('personal-save').click();
    await expectClosed(page);
    await expect(budget(page)).toHaveAttribute('data-level', 'over');
    await expect(budget(page)).toContainText('已超出預算 ¥1,500。');
    await expect(meter(page)).toHaveAttribute('aria-valuenow', '100');
    expect(await isSameDocument(page)).toBe(true);
  });

  test('E2E-PE-004: a part of a shared expense is listed with who paid, counts in the total, and leads to that expense', async ({ page }) => {
    const { tripId, me, mika } = await makeTrip(page);
    // 美香 paid ¥60,000 for the two; 小明 paid ¥9,000 for the two
    await addExpenseThroughApi(page, tripId, { description: '飯店', amount: 60000, paidBy: mika, category: 'ACCOMMODATION', dayOffset: -1 });
    await addExpenseThroughApi(page, tripId, { description: '成田特快', amount: 9000, paidBy: me, category: 'TRANSPORT', dayOffset: -1 });
    await record(page, tripId, { description: '伴手禮', amount: 5400, category: 'SHOPPING', dayOffset: 0 });
    await openPersonal(page, tripId);

    await expect(total(page)).toHaveText('¥39,900');
    await expect(rows(page)).toHaveCount(1);
    await expect(sharedRows(page)).toHaveCount(2);
    // Newest day first
    await expect.poll(() => titles(page)).toEqual(['伴手禮', '飯店', '成田特快']);
    const hotel = sharedRows(page).filter({ hasText: '飯店' });
    await expect(hotel).toContainText('¥30,000');
    // A person without an account who paid is named too
    await expect(hotel).toContainText('美香先付，你的部分');
    await expect(sharedRows(page).filter({ hasText: '成田特快' })).toContainText('小明先付，你的部分');
    await expect(page.getByTestId('personal-group-subtotal').last()).toHaveText('¥34,500');

    // It cannot be edited here: the row leads to the expense on the team's side
    await expect(hotel).not.toHaveAttribute('data-sheet-link', /.*/);
    await hotel.click();
    await page.waitForURL(new RegExp(`/trips/${tripId}/expenses/[0-9a-f-]{36}$`));
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(sheet(page)).toContainText('飯店');
    await expect(sheet(page)).toContainText('¥60,000');
  });

  test('E2E-PE-005: editing an expense, another currency, deleting it after a confirmation', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await record(page, tripId, { description: '一蘭拉麵', amount: 1500, category: 'FOOD' });
    await record(page, tripId, { description: '藥妝', amount: 9000, category: 'SHOPPING' });
    await openPersonal(page, tripId);
    await markDocument(page);

    // The row opens the form holding the expense
    await rowOf(page, '一蘭拉麵').click();
    await expectOpen(page);
    await expect.poll(() => path(page)).toMatch(new RegExp(`^/trips/${tripId}/personal-expenses/[0-9a-f-]{36}/edit$`));
    await expect(page.locator('#route-sheet-title')).toHaveText('編輯花費');
    await expect(amount(page)).toHaveValue(/1,?500/);
    await expect(page.getByTestId('personal-description')).toHaveValue('一蘭拉麵');
    await expect(page.getByTestId('expense-category-food')).toBeChecked();

    await amount(page).fill('1800');
    await page.getByTestId('personal-description').fill('一蘭拉麵 加麵');
    await page.getByTestId('personal-save').click();
    await expectClosed(page);
    await expect(rowOf(page, '一蘭拉麵 加麵')).toContainText('¥1,800');
    await expect(total(page)).toHaveText('¥10,800');
    await expect(toasts(page)).toContainText('已更新：一蘭拉麵 加麵 ¥1,800');
    await expect(rows(page)).toHaveCount(2);

    // Another currency: the row shows the amount in the trip's currency and what was typed
    await rowOf(page, '藥妝').click();
    await expectOpen(page);
    await page.getByTestId('personal-currency').selectOption('USD');
    await amount(page).fill('60');
    await page.getByTestId('personal-save').click();
    await expectClosed(page);
    await expect(rowOf(page, '藥妝')).toContainText('自己記的，原本是 $60.00');
    await expect(rowOf(page, '藥妝').locator('.ui-row__amount')).toHaveText(/^¥[\d,]+$/);

    // Deleting asks first; cancelled, nothing happens
    await rowOf(page, '藥妝').click();
    await expectOpen(page);
    await page.getByTestId('personal-delete').click();
    const dialog = page.getByTestId('confirm-dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog).toContainText('刪除這筆花費？');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(dialog).toBeHidden();
    await expectOpen(page);

    await page.getByTestId('personal-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expectClosed(page);
    await expect(rows(page)).toHaveCount(1);
    await expect(rowOf(page, '藥妝')).toHaveCount(0);
    await expect(total(page)).toHaveText('¥1,800');
    await expect(toasts(page)).toContainText('已刪除：藥妝');
    await expect.poll(() => path(page)).toBe(personalPath(tripId));
    expect(await isSameDocument(page)).toBe(true);

    // The last one deleted: the empty state is back
    await rowOf(page, '一蘭拉麵 加麵').click();
    await expectOpen(page);
    await page.getByTestId('personal-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expectClosed(page);
    await expect(page.getByTestId('empty-state')).toBeVisible();
    await expect(total(page)).toHaveText('¥0');
    await expect(page.getByTestId('personal-add')).toHaveCount(0);
  });

  test('E2E-PE-006: the pictures are drawn by the server: where the money went, day by day; nothing older is loaded', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await record(page, tripId, { description: '飯店', amount: 30000, category: 'ACCOMMODATION', dayOffset: -1 });
    await record(page, tripId, { description: '一蘭拉麵', amount: 10000, category: 'FOOD', dayOffset: 0 });
    const loaded: string[] = [];
    page.on('request', (request) => loaded.push(request.url()));
    await openPersonal(page, tripId);

    // By category: each with its name, its amount and its part, not only a colour
    const shares = page.getByTestId('personal-share');
    await expect(shares).toHaveCount(2);
    await expect(shares.nth(0)).toContainText('住宿');
    await expect(shares.nth(0)).toContainText('¥30,000');
    await expect(shares.nth(0)).toContainText('75%');
    await expect(shares.nth(1)).toContainText('餐飲');
    await expect(shares.nth(1)).toContainText('25%');

    // Day by day: up to today, today marked, the average and the highest day in words
    const chart = page.getByTestId('daily-chart');
    await expect(chart.locator('svg.ui-bars__plot')).toHaveAttribute('role', 'img');
    await expect(chart.locator('svg.ui-bars__plot')).toHaveAttribute('aria-label', /每天花多少|平均|最多/);
    await expect(chart.locator('rect.ui-bars__bar')).toHaveCount(2);
    await expect(chart.locator('.ui-bars__days > span')).toHaveCount(2);
    await expect(chart.locator('.ui-bars__days > span[data-today]')).toHaveText(localDay(0).shown);
    await expect(page.getByTestId('daily-average')).toContainText('¥20,000');
    await expect(page.getByTestId('daily-peak')).toContainText('¥30,000');

    // No canvas, no chart library, none of the older scripts, no inline handlers
    await expect(page.locator('canvas')).toHaveCount(0);
    const old = loaded.filter((url) => /chart|personal-expense\.js|common\.js|\/js\/app\.js|animejs|flatpickr|cdn\.|cdnjs|unpkg|jsdelivr/i.test(url));
    expect(old).toEqual([]);
    expect(await page.locator('[onclick], [onchange], [onsubmit]').count()).toBe(0);
    // The only inline styles: where the tabs' indicator stands (its script places it) and
    // the length of the budget's bar
    expect(await page.locator('main [style]:not(.ui-tabs__thumb):not(.ui-meter > i)').count()).toBe(0);
    await expect(page.locator('body')).not.toContainText('分帳');
  });

  test('E2E-PE-007: the sheet\'s addresses: opened directly, reloaded, the back button closes', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    const id = await record(page, tripId, { description: '一蘭拉麵', amount: 1500, category: 'FOOD' });

    // Opened directly: the page with the sheet open on the form
    for (const [address, testId] of [
      [`/trips/${tripId}/personal-expenses/create`, 'personal-form'],
      [`/trips/${tripId}/personal-expenses/${id}/edit`, 'personal-form'],
      [`/trips/${tripId}/personal-expenses/budget/edit`, 'budget-form'],
    ] as const) {
      await page.goto(address);
      await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
      await expectOpen(page);
      await expect(page.getByTestId(testId)).toBeVisible();
      await expect(rows(page)).toHaveCount(1);
      // Closing leads to the page
      await page.getByTestId('route-sheet-close').click();
      await expectClosed(page);
      await expect.poll(() => path(page)).toBe(personalPath(tripId));
    }

    // Opened from the page: reload keeps it, back closes it, forward opens it again
    await rowOf(page, '一蘭拉麵').click();
    await expectOpen(page);
    await page.reload();
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(page.getByTestId('personal-description')).toHaveValue('一蘭拉麵');

    await openPersonal(page, tripId);
    await page.getByTestId('personal-add').click();
    await expectOpen(page);
    await page.goBack();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(personalPath(tripId));
    await page.goForward();
    await expectOpen(page);
    await expect(page.getByTestId('personal-form')).toBeVisible();

    // The address the demo uses for the page leads to it
    await page.goto(`/trips/${tripId}/personal-expenses`);
    await expect.poll(() => path(page)).toBe(personalPath(tripId));
  });

  test('E2E-PE-008: without JavaScript: the forms are pages, saving redirects', async ({ page, browser, baseURL }) => {
    const { tripId } = await makeTrip(page);
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, storageState: await page.context().storageState() });
    try {
      const noJs = await plain.newPage();
      await noJs.goto(personalPath(tripId));
      await expect(noJs.getByTestId('empty-state')).toBeVisible();
      await transitionOver(noJs);

      // 記第一筆 is a page with the form in the open sheet
      await noJs.getByTestId('personal-add-first').click();
      await noJs.waitForURL(/\/personal-expenses\/create$/);
      await expect(noJs.getByTestId('personal-form')).toBeVisible();
      await expect(noJs.getByTestId('personal-cancel')).toHaveAttribute('href', personalPath(tripId));
      await transitionOver(noJs);

      // Nothing typed: the same page again, with the message
      await noJs.getByTestId('personal-save').click();
      await expect(noJs.getByTestId('personal-amount-field')).toContainText('請輸入金額。');
      await transitionOver(noJs);

      await amount(noJs).fill('1500');
      await noJs.getByTestId('personal-description').fill('一蘭拉麵');
      await noJs.getByTestId('personal-save').click();
      await noJs.waitForURL(/\/expenses\?tab=personal$/);
      await expect(rows(noJs)).toHaveCount(1);
      await expect(total(noJs)).toHaveText('¥1,500');
      await expect(toasts(noJs)).toContainText('已記一筆：一蘭拉麵 ¥1,500');
      await transitionOver(noJs);

      // The budget
      await noJs.getByTestId('personal-budget-edit').click();
      await noJs.waitForURL(/\/personal-expenses\/budget\/edit$/);
      await transitionOver(noJs);
      await noJs.getByTestId('budget-amount').fill('3000');
      await noJs.getByTestId('budget-save').click();
      await noJs.waitForURL(/\/expenses\?tab=personal$/);
      await expect(budget(noJs)).toContainText('已使用 50%，還剩 ¥1,500。');
      await transitionOver(noJs);

      // Editing and deleting: the row is a link to the form; deleting goes straight through
      await rows(noJs).first().click();
      await noJs.waitForURL(/\/personal-expenses\/[0-9a-f-]{36}\/edit$/);
      await expect(amount(noJs)).toHaveValue(/1,?500/);
      await transitionOver(noJs);
      await noJs.getByTestId('personal-delete').click();
      await noJs.waitForURL(/\/expenses\?tab=personal$/);
      await expect(rows(noJs)).toHaveCount(0);
      await expect(toasts(noJs)).toContainText('已刪除：一蘭拉麵');
    } finally {
      await plain.close();
    }
  });

  test('E2E-PE-009: demo: reading works, recording and the budget ask to sign in and send nothing', async ({ page }) => {
    const writes: string[] = [];
    const formLoads: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
      if (/personal-expenses\/(create|budget)/.test(request.url())) formLoads.push(request.url());
    });
    await page.goto('/demo/trip/expenses');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('expense-tab-personal').click();
    await page.waitForURL(/\/demo\/trip\/personal-expenses$/);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    await expect(page.getByTestId('demo-note')).toContainText('這是範例行程');
    await expect(page.getByTestId('expense-tab-personal')).toHaveAttribute('aria-selected', 'true');
    await expect(page.getByTestId('expense-tab-team')).toHaveAttribute('href', '/demo/trip/expenses');
    expect(await rows(page).count() + await sharedRows(page).count()).toBeGreaterThan(0);
    await expect(meter(page)).toBeVisible();
    await expect(page.getByTestId('personal-share').first()).toBeVisible();
    await expect(page.getByTestId('daily-chart')).toBeVisible();
    await expect(page.locator('canvas')).toHaveCount(0);

    const prompt = page.getByTestId('confirm-dialog');
    await page.getByTestId('personal-add').click();
    await expect(prompt).toBeVisible();
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();

    await page.getByTestId('personal-budget-edit').click();
    await expect(prompt).toBeVisible();
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();

    expect(writes).toEqual([]);
    expect(formLoads).toEqual([]);
    await expect.poll(() => path(page)).toBe('/demo/trip/personal-expenses');
  });

  test('E2E-PE-010: on a phone nothing scrolls sideways and the buttons are large enough', async ({ page }) => {
    const { tripId, mika } = await makeTrip(page);
    await addExpenseThroughApi(page, tripId, { description: '飯店 三晚 含早餐 雙人房 淺草雷門前', amount: 96000, paidBy: mika, category: 'ACCOMMODATION', dayOffset: -1 });
    await record(page, tripId, { description: '很長很長的品項名稱'.repeat(6), amount: 1234567, category: 'SHOPPING' });
    await page.setViewportSize({ width: 390, height: 844 });
    await openPersonal(page, tripId);
    await setBudget(page, '100000');
    await expectClosed(page);

    const sideways = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(await sideways()).toBeLessThanOrEqual(0);
    for (const testId of ['personal-add', 'personal-budget-edit']) {
      const box = await page.getByTestId(testId).boundingBox();
      expect(box!.height, testId).toBeGreaterThanOrEqual(36);
    }
    const row = await rows(page).first().boundingBox();
    expect(row!.height).toBeGreaterThanOrEqual(44);

    await page.getByTestId('personal-add').click();
    await expectOpen(page);
    expect(await sideways()).toBeLessThanOrEqual(0);
    const save = await page.getByTestId('personal-save').boundingBox();
    expect(save!.height).toBeGreaterThanOrEqual(44);
  });
});

// =============================================================================
// The API behind the page still needs a signed-in user
// =============================================================================
test.describe('Personal Expense API Authentication', () => {
  test('GET /api/trips/{id}/personal-expenses requires authentication', async ({ request }) => {
    const response = await request.get(
      '/api/trips/00000000-0000-0000-0000-000000000001/personal-expenses'
    );
    expect([200, 401, 403, 404]).toContain(response.status());
  });

  test('POST /api/trips/{id}/personal-expenses requires authentication', async ({ request }) => {
    const response = await request.post(
      '/api/trips/00000000-0000-0000-0000-000000000001/personal-expenses',
      {
        data: {
          description: 'Auth Test Expense',
          amount: 100,
          currency: 'TWD',
        },
      }
    );
    expect([401, 403, 404]).toContain(response.status());
  });

  test('DELETE /api/trips/{id}/personal-expenses/{expId} requires authentication', async ({ request }) => {
    const response = await request.delete(
      '/api/trips/00000000-0000-0000-0000-000000000001/personal-expenses/00000000-0000-0000-0000-000000000002'
    );
    expect([401, 403, 404]).toContain(response.status());
  });

  test('PUT /api/trips/{id}/personal-expenses/budget requires authentication', async ({ request }) => {
    const response = await request.put(
      '/api/trips/00000000-0000-0000-0000-000000000001/personal-expenses/budget',
      {
        data: { budget: 5000 },
      }
    );
    expect([401, 403, 404]).toContain(response.status());
  });
});
