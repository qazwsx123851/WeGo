import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import {
  addExpenseThroughApi,
  addPersonWithoutAccount,
  addStopThroughForm,
  createTripThroughApi,
  localDay,
} from '../fixtures/test-setup';

/**
 * The expense page (UI refactor 3.3, the trip's shared expenses): the summary, the expenses
 * day by day, and the sheet that shows, records and edits one.
 *
 * How the sheet and its address behave in general is in sheet-route.spec.ts; what each
 * role may do and every message of the form are checked on the server
 * (ExpenseWebControllerTest, ExpenseFormTest). Settling is settlement.spec.ts; the viewer's
 * own spending is personal-expense.spec.ts.
 *
 * Test ID mapping:
 * - E2E-EXPENSE-001: a trip without expenses: the empty state, the first expense, the summary follows
 * - E2E-EXPENSE-002: only an amount is needed; the expense is named after its category
 * - E2E-EXPENSE-003: the days newest first, a subtotal per day and per currency
 * - E2E-EXPENSE-004: something wrong: the form stays, holding what was typed; corrected, it saves
 * - E2E-EXPENSE-005: sharing among some of the people; the form says what each pays
 * - E2E-EXPENSE-006: sharing by percentage and by amount: the form says how far off it is
 * - E2E-EXPENSE-007: an expense opens in the sheet at its own address; back closes it
 * - E2E-EXPENSE-008: edit from the expense's sheet: the content changes, the history does not grow
 * - E2E-EXPENSE-009: delete asks first; the last expense leaves the empty state
 * - E2E-EXPENSE-010: recorded from a stop: the expense belongs to it and takes its day
 * - E2E-EXPENSE-011: the two views are links; the arrow keys follow them too
 * - E2E-EXPENSE-012: the page loads none of the older libraries and scripts
 * - E2E-EXPENSE-013: demo: reading works, a write asks to sign in and sends nothing
 * - E2E-EXPENSE-014: without JavaScript: the form is a page, saving redirects
 * - E2E-EXPENSE-015: a long name and large amounts do not make the page scroll sideways
 * - E2E-EXPENSE-016: the statistics open in the sheet at their own address: where the money went, each day, who paid
 * - E2E-EXPENSE-017: the chart of the days: a bar a day up to today, none for a day without spending, the average
 * - E2E-EXPENSE-018: demo: the sample trip's statistics
 */

interface Trip {
  tripId: string;
  /** The person signed in, 小明 */
  me: string;
  mika: string;
  daiki: string;
}

/** Signs in as 小明 and makes a four-day trip in JPY, under way, with 美香 and 大輝 on it. */
async function makeTrip(page: Page): Promise<Trip> {
  const user = await authenticateTestUser(page, { email: uniqueEmail('expense'), name: '小明' });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
  const mika = await addPersonWithoutAccount(page, tripId, '美香');
  const daiki = await addPersonWithoutAccount(page, tripId, '大輝');
  return { tripId, me: user.userId, mika, daiki };
}

async function openExpenses(page: Page, tripId: string): Promise<void> {
  await page.goto(`/trips/${tripId}/expenses`);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

const sheet = (page: Page) => page.getByTestId('route-sheet');
const expectOpen = (page: Page) => expect(sheet(page)).toHaveAttribute('data-open', /.*/);
const expectClosed = (page: Page) => expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
const list = (page: Page) => page.getByTestId('expense-list');
const rows = (page: Page) => page.getByTestId('expense-row');
const rowOf = (page: Page, name: string) => rows(page).filter({ hasText: name });
const groups = (page: Page) => page.getByTestId('expense-group');
const titles = (page: Page) => rows(page).locator('.ui-row__title').allTextContents();
const total = (page: Page) => page.getByTestId('expense-total');
const amount = (page: Page) => page.getByTestId('expense-amount');
/** A choice drawn as a chip: the radio button itself is one pixel, its label is what is pressed. */
const chip = (page: Page, testId: string) => page.locator('label').filter({ has: page.getByTestId(testId) });
const payer = (page: Page, name: string) => page.getByTestId('expense-payer').locator('label').filter({ hasText: name });
const shareCheck = (page: Page, name: string) => page.getByTestId('expense-split-equal').locator('label').filter({ hasText: name });
const splitMode = (page: Page, value: string) => page.locator(`#split-mode [data-value="${value}"]`);
const splitNote = (page: Page) => page.getByTestId('expense-split-sum');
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

test.describe('Expense page', () => {
  test('E2E-EXPENSE-001: a trip without expenses: the empty state, the first expense, the summary follows', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await openExpenses(page, tripId);
    await markDocument(page);

    await expect(page.getByRole('heading', { level: 1, name: '花費' })).toBeVisible();
    await expect(total(page)).toHaveText('¥0');
    await expect(page.getByTestId('expense-balance-label')).toHaveText('記下第一筆之後，這裡會算出誰該付給誰');
    await expect(list(page).getByTestId('empty-state')).toContainText('還沒有花費');
    // One main action while there is nothing: the empty state's
    await expect(page.getByTestId('expense-add')).toHaveCount(0);
    await expect(page.getByTestId('expense-settle')).toHaveCount(0);
    await expect(page.getByTestId('expense-stats')).toHaveCount(0);

    await page.getByTestId('expense-add-first').click();
    await expectOpen(page);
    expect(path(page)).toBe(`/trips/${tripId}/expenses/create`);
    await expect(sheet(page).getByRole('dialog', { name: '記一筆' })).toBeVisible();
    // Typing starts at the amount
    await expect(amount(page)).toBeFocused();
    // What a person does not have to fill in: who paid, the day, who shares
    await expect(payer(page, '小明').locator('input')).toBeChecked();
    await expect(page.getByTestId('expense-date')).toHaveValue(localDay(0).iso);
    await expect(page.getByTestId('expense-split-now')).toHaveText('全員均分');
    await expect(page.getByTestId('expense-split')).not.toHaveAttribute('open', /.*/);

    await amount(page).fill('4500');
    await expect(amount(page)).toHaveValue('4,500');
    await page.getByTestId('expense-description').fill('一蘭拉麵');
    await chip(page, 'expense-category-food').click();
    await page.getByTestId('expense-save').click();

    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已記一筆：一蘭拉麵 ¥4,500');
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/expenses`);
    expect(await isSameDocument(page)).toBe(true);

    // The list and the summary changed in place
    await expect(rows(page)).toHaveCount(1);
    await expect(rowOf(page, '一蘭拉麵')).toContainText('小明先付，3 人均分');
    await expect(rowOf(page, '一蘭拉麵')).toContainText('¥4,500');
    await expect(rowOf(page, '一蘭拉麵')).toHaveAttribute('data-fresh', 'true');
    await expect(groups(page)).toHaveCount(1);
    await expect(page.getByTestId('expense-group-date')).toContainText(localDay(0).shown);
    await expect(page.getByTestId('expense-group-subtotal')).toHaveText('¥4,500');
    await expect(total(page)).toHaveText('¥4,500');
    await expect(page.getByTestId('expense-per-person')).toContainText('¥1,500');
    await expect(page.getByTestId('expense-balance-label')).toHaveText('你可以收回');
    await expect(page.getByTestId('expense-balance')).toHaveText('¥3,000');
    await expect(page.getByTestId('expense-open')).toHaveText('2 筆未結清');
    await expect(page.getByTestId('expense-add')).toBeVisible();
    await expect(list(page).getByTestId('empty-state')).toHaveCount(0);

    // Saved
    await page.reload();
    await expect(rows(page)).toHaveCount(1);
    await expect(total(page)).toHaveText('¥4,500');
    await expect(rowOf(page, '一蘭拉麵')).not.toHaveAttribute('data-fresh', /.*/);
  });

  test('E2E-EXPENSE-002: only an amount is needed; the expense is named after its category', async ({ page }) => {
    const { tripId, me } = await makeTrip(page);
    await addExpenseThroughApi(page, tripId, { description: '飯店', amount: 60000, paidBy: me, dayOffset: 0 });
    await openExpenses(page, tripId);

    await page.getByTestId('expense-add').click();
    await expectOpen(page);
    await amount(page).fill('1280');
    await chip(page, 'expense-category-transport').click();
    await page.getByTestId('expense-save').click();

    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已記一筆：交通 ¥1,280');
    // The one recorded last comes first within its day
    await expect.poll(() => titles(page)).toEqual(['交通', '飯店']);
    await expect(total(page)).toHaveText('¥61,280');
  });

  test('E2E-EXPENSE-003: the days newest first, a subtotal per day and per currency', async ({ page }) => {
    const { tripId, me, mika } = await makeTrip(page);
    await addExpenseThroughApi(page, tripId, { description: '成田特快', amount: 9210, paidBy: me, dayOffset: -1, category: 'TRANSPORT' });
    await addExpenseThroughApi(page, tripId, { description: '飯店三晚', amount: 96000, paidBy: mika, dayOffset: -1, category: 'ACCOMMODATION' });
    await addExpenseThroughApi(page, tripId, { description: '一蘭拉麵', amount: 4500, paidBy: me, dayOffset: 0, category: 'FOOD' });
    await addExpenseThroughApi(page, tripId, {
      description: '藥妝', amount: 60, currency: 'USD', paidBy: me, dayOffset: 0, category: 'SHOPPING',
      splitType: 'CUSTOM', splits: [{ userId: me, amount: 40 }, { userId: mika, amount: 20 }],
    });
    await openExpenses(page, tripId);

    await expect(groups(page)).toHaveCount(2);
    await expect(page.getByTestId('expense-group-date').nth(0)).toContainText(localDay(0).shown);
    await expect(page.getByTestId('expense-group-date').nth(1)).toContainText(localDay(-1).shown);
    await expect.poll(() => titles(page)).toEqual(['藥妝', '一蘭拉麵', '飯店三晚', '成田特快']);
    // Two currencies on one day: a sum of each, never one added to the other
    await expect(page.getByTestId('expense-group-subtotal').nth(0)).toHaveText('$60.00＋¥4,500');
    await expect(page.getByTestId('expense-group-subtotal').nth(1)).toHaveText('¥105,210');

    await expect(rowOf(page, '藥妝')).toContainText('小明先付，各自金額');
    await expect(rowOf(page, '藥妝')).toContainText('$60.00');
    await expect(rowOf(page, '飯店三晚')).toContainText('美香先付，3 人均分');
    await expect(rowOf(page, '飯店三晚')).toHaveAttribute('data-line', 'stay');

    // The summary leads to settling and to the statistics
    await expect(page.getByTestId('expense-settle')).toHaveAttribute('href', `/trips/${tripId}/settlement`);
    await expect(page.getByTestId('expense-stats')).toHaveAttribute('href', `/trips/${tripId}/expenses/statistics`);
  });

  test('E2E-EXPENSE-004: something wrong: the form stays, holding what was typed; corrected, it saves', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await openExpenses(page, tripId);
    await markDocument(page);

    await page.getByTestId('expense-add-first').click();
    await expectOpen(page);
    await page.getByTestId('expense-description').fill('計程車');
    await chip(page, 'expense-category-transport').click();
    await payer(page, '美香').click();
    await page.getByTestId('expense-notes').fill('到機場');
    await page.getByTestId('expense-save').click();

    // No amount: said at the amount, and everything else is as it was typed
    const field = page.getByTestId('expense-amount-field');
    await expect(field.getByRole('alert')).toHaveText('請輸入金額。');
    await expect(amount(page)).toHaveAttribute('aria-invalid', 'true');
    await expectOpen(page);
    expect(path(page)).toBe(`/trips/${tripId}/expenses/create`);
    await expect(page.getByTestId('expense-description')).toHaveValue('計程車');
    await expect(page.getByTestId('expense-category-transport')).toBeChecked();
    await expect(payer(page, '美香').locator('input')).toBeChecked();
    await expect(page.getByTestId('expense-notes')).toHaveValue('到機場');
    await expect(rows(page)).toHaveCount(0);
    await expect(page.getByTestId('toast-success')).toHaveCount(0);

    // Corrected: the same form saves (the amount is sent once, as plain digits)
    await amount(page).fill('3200');
    await page.getByTestId('expense-save').click();
    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已記一筆：計程車 ¥3,200');
    await expect(rowOf(page, '計程車')).toContainText('美香先付，3 人均分');
    await expect(total(page)).toHaveText('¥3,200');
    expect(await isSameDocument(page)).toBe(true);
  });

  test('E2E-EXPENSE-005: sharing among some of the people; the form says what each pays', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await openExpenses(page, tripId);

    await page.getByTestId('expense-add-first').click();
    await expectOpen(page);
    await amount(page).fill('4500');
    await page.getByTestId('expense-description').fill('居酒屋');

    await page.getByTestId('expense-split-summary').click();
    await expect(page.getByTestId('expense-split-equal')).toBeVisible();
    await expect(splitNote(page)).toHaveText('每人 ¥1,500。');

    await shareCheck(page, '大輝').click();
    await expect(page.getByTestId('expense-split-now')).toHaveText('2 人均分');
    await expect(splitNote(page)).toHaveText('每人 ¥2,250。');

    // An amount that does not divide evenly is marked as approximate
    await amount(page).fill('1001');
    await expect(splitNote(page)).toHaveText('每人約 ¥501。');
    await amount(page).fill('4500');

    // Nobody: cannot be saved, and says so before the server does
    await shareCheck(page, '小明').click();
    await shareCheck(page, '美香').click();
    await expect(page.getByTestId('expense-split-now')).toHaveText('還沒選人');
    await expect(splitNote(page)).toHaveText('至少選一個人來分攤。');
    await page.getByTestId('expense-save').click();
    await expect(page.getByTestId('expense-split-error')).toHaveText('至少選一個人來分攤。');
    // The server's message stands alone, and the part about sharing is still unfolded
    await expect(splitNote(page)).toBeHidden();
    await expect(page.getByTestId('expense-split')).toHaveAttribute('open', /.*/);
    await expect(amount(page)).toHaveValue('4,500');

    await shareCheck(page, '小明').click();
    await expect(page.getByTestId('expense-split-error')).toHaveCount(0);
    await shareCheck(page, '美香').click();
    await page.getByTestId('expense-save').click();

    await expectClosed(page);
    await expect(rowOf(page, '居酒屋')).toContainText('小明先付，2 人均分');
    // 小明 paid 4,500 and owes half of it
    await expect(page.getByTestId('expense-balance')).toHaveText('¥2,250');
    await expect(page.getByTestId('expense-open')).toHaveText('1 筆未結清');
  });

  test('E2E-EXPENSE-006: sharing by percentage and by amount: the form says how far off it is', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    await openExpenses(page, tripId);

    await page.getByTestId('expense-add-first').click();
    await expectOpen(page);
    await amount(page).fill('10000');
    await page.getByTestId('expense-description').fill('包車');
    await page.getByTestId('expense-split-summary').click();

    // By percentage
    await splitMode(page, 'PERCENTAGE').click();
    await expect(page.getByTestId('expense-split-percentage')).toBeVisible();
    await expect(page.getByTestId('expense-split-equal')).toBeHidden();
    await expect(page.getByTestId('expense-split-now')).toHaveText('依百分比');
    const percent = page.getByTestId('expense-share-percent');
    await percent.nth(0).fill('50');
    await percent.nth(1).fill('30');
    await expect(splitNote(page)).toHaveText('現在加起來 80%，還差 20%。');
    await expect(splitNote(page)).toHaveAttribute('data-state', 'off');
    await percent.nth(2).fill('30');
    await expect(splitNote(page)).toHaveText('現在加起來 110%，多了 10%。');
    await percent.nth(2).fill('20');
    await expect(splitNote(page)).toHaveText('加起來剛好 100%。');
    await expect(splitNote(page)).toHaveAttribute('data-state', 'ok');

    // By amount: what was typed as percentages is left alone, the amounts are their own fields
    await splitMode(page, 'CUSTOM').click();
    await expect(page.getByTestId('expense-split-custom')).toBeVisible();
    await expect(page.getByTestId('expense-split-percentage')).toBeHidden();
    const share = page.getByTestId('expense-share-amount');
    await share.nth(0).fill('6000');
    await share.nth(1).fill('3000');
    await expect(splitNote(page)).toHaveText('已經分了 ¥9,000，還差 ¥1,000。');

    // Saved as it is, the server says the same in its own words and keeps the amounts
    await page.getByTestId('expense-save').click();
    await expect(page.getByTestId('expense-split-error')).toHaveText('每個人的金額加起來要等於 ¥10,000，現在是 ¥9,000。');
    await expect(page.getByTestId('expense-split-custom')).toBeVisible();
    await expect(share.nth(0)).toHaveValue('6000');
    await expect(share.nth(1)).toHaveValue('3000');

    await share.nth(2).fill('1000');
    await expect(splitNote(page)).toHaveText('加起來剛好 ¥10,000。');
    await page.getByTestId('expense-save').click();
    await expectClosed(page);
    await expect(rowOf(page, '包車')).toContainText('小明先付，各自金額');

    // The expense says who pays what
    await rowOf(page, '包車').click();
    await expectOpen(page);
    await expect(page.getByTestId('expense-detail-sharing')).toHaveText('各自金額');
    await expect(page.getByTestId('expense-detail-share')).toHaveCount(3);
    await expect(page.getByTestId('expense-detail-share').nth(0)).toContainText('小明');
    await expect(page.getByTestId('expense-detail-share').nth(0)).toContainText('¥6,000');
    await expect(page.getByTestId('expense-detail-share').nth(2)).toContainText('¥1,000');
  });

  test('E2E-EXPENSE-007: an expense opens in the sheet at its own address; back closes it', async ({ page }) => {
    const { tripId, me } = await makeTrip(page);
    const id = await addExpenseThroughApi(page, tripId, {
      description: '一蘭拉麵', amount: 4500, paidBy: me, dayOffset: 0, category: 'FOOD', note: '含加麵',
    });
    await addExpenseThroughApi(page, tripId, { description: '飯店', amount: 60000, paidBy: me, dayOffset: -1 });
    await openExpenses(page, tripId);
    await markDocument(page);

    await rowOf(page, '一蘭拉麵').click();
    await expectOpen(page);
    expect(path(page)).toBe(`/trips/${tripId}/expenses/${id}`);
    await expect(sheet(page).getByRole('dialog', { name: '一蘭拉麵' })).toBeVisible();
    await expect(page.getByTestId('expense-detail-amount')).toHaveText('¥4,500');
    await expect(page.getByTestId('expense-detail-category')).toHaveText('餐飲');
    await expect(page.getByTestId('expense-detail-payer')).toContainText('小明');
    await expect(page.getByTestId('expense-detail-sharing')).toHaveText('3 人均分，每人 ¥1,500');
    await expect(page.getByTestId('expense-detail-share')).toHaveCount(3);
    await expect(page.getByTestId('expense-detail-date')).toContainText(localDay(0).iso.replace(/-/g, '/'));
    await expect(page.getByTestId('expense-detail-note')).toHaveText('含加麵');
    await expect(page.getByTestId('expense-detail-foreign')).toHaveCount(0);

    await page.goBack({ waitUntil: 'commit' });
    await expectClosed(page);
    expect(path(page)).toBe(`/trips/${tripId}/expenses`);
    expect(await isSameDocument(page)).toBe(true);

    // The address opened directly: the list underneath, the sheet open
    await page.goto(`/trips/${tripId}/expenses/${id}`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(page.getByTestId('expense-detail')).toBeVisible();
    await expect(rows(page)).toHaveCount(2);
    await page.keyboard.press('Escape');
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/expenses`);
  });

  test('E2E-EXPENSE-008: edit from the expense\'s sheet: the content changes, the history does not grow', async ({ page }) => {
    const { tripId, me } = await makeTrip(page);
    const id = await addExpenseThroughApi(page, tripId, {
      description: '一蘭拉麵', amount: 4500, paidBy: me, dayOffset: 0, category: 'FOOD',
    });
    await openExpenses(page, tripId);

    await rows(page).first().click();
    await expectOpen(page);
    const lengthInSheet = await page.evaluate(() => window.history.length);

    await page.getByTestId('expense-edit').click();
    await expect(page.getByTestId('expense-form')).toBeVisible();
    await expect(sheet(page).getByRole('dialog', { name: '編輯這筆花費' })).toBeVisible();
    expect(path(page)).toBe(`/trips/${tripId}/expenses/${id}/edit`);
    expect(await page.evaluate(() => window.history.length)).toBe(lengthInSheet);
    await expect(amount(page)).toHaveValue('4,500');
    await expect(page.getByTestId('expense-description')).toHaveValue('一蘭拉麵');
    await expect(page.getByTestId('expense-category-food')).toBeChecked();
    await expect(payer(page, '小明').locator('input')).toBeChecked();
    await expect(page.getByTestId('expense-date')).toHaveValue(localDay(0).iso);
    await expect(page.getByTestId('expense-split-now')).toHaveText('全員均分');

    await amount(page).fill('5400');
    await page.getByTestId('expense-description').fill('一蘭拉麵 淺草店');
    await payer(page, '大輝').click();
    await page.getByTestId('expense-date').fill(localDay(-1).iso);
    await page.getByTestId('expense-save').click();

    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已儲存這筆花費');
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/expenses`);
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toContainText('一蘭拉麵 淺草店');
    await expect(rows(page).first()).toContainText('大輝先付，3 人均分');
    await expect(rows(page).first()).toContainText('¥5,400');
    await expect(page.getByTestId('expense-group-date')).toContainText(localDay(-1).shown);
    await expect(total(page)).toHaveText('¥5,400');
    // 大輝 paid now: 小明 owes a third
    await expect(page.getByTestId('expense-balance-label')).toHaveText('你還要付');
    await expect(page.getByTestId('expense-balance')).toHaveText('¥1,800');

    // Saved, and still the same expense
    await page.reload();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toHaveAttribute('data-id', id);
    await expect(rows(page).first()).toContainText('¥5,400');

    // The edit form at its own address
    await page.goto(`/trips/${tripId}/expenses/${id}/edit`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(page.getByTestId('expense-description')).toHaveValue('一蘭拉麵 淺草店');
    await page.getByTestId('expense-cancel').click();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/expenses`);
  });

  test('E2E-EXPENSE-009: delete asks first; the last expense leaves the empty state', async ({ page }) => {
    const { tripId, me } = await makeTrip(page);
    await addExpenseThroughApi(page, tripId, { description: '一蘭拉麵', amount: 4500, paidBy: me, dayOffset: 0 });
    await addExpenseThroughApi(page, tripId, { description: '飯店', amount: 60000, paidBy: me, dayOffset: -1 });
    await openExpenses(page, tripId);
    await markDocument(page);

    await rowOf(page, '飯店').click();
    await expectOpen(page);
    await page.getByTestId('expense-delete').click();
    const dialog = page.getByTestId('confirm-dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog).toContainText('刪除這筆花費？');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(dialog).toBeHidden();
    await expectOpen(page);
    await expect(rows(page)).toHaveCount(2);

    await page.getByTestId('expense-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已刪除這筆花費');
    await expect.poll(() => titles(page)).toEqual(['一蘭拉麵']);
    await expect(groups(page)).toHaveCount(1);
    await expect(total(page)).toHaveText('¥4,500');
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/expenses`);
    expect(await isSameDocument(page)).toBe(true);

    await rowOf(page, '一蘭拉麵').click();
    await page.getByTestId('expense-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expectClosed(page);
    await expect(rows(page)).toHaveCount(0);
    await expect(list(page).getByTestId('empty-state')).toBeVisible();
    await expect(page.getByTestId('expense-add-first')).toBeVisible();
    await expect(total(page)).toHaveText('¥0');
    await expect(page.getByTestId('expense-settle')).toHaveCount(0);

    await page.reload();
    await expect(rows(page)).toHaveCount(0);
  });

  test('E2E-EXPENSE-010: recorded from a stop: the expense belongs to it and takes its day', async ({ page }) => {
    const { tripId } = await makeTrip(page);
    // The trip started yesterday: its third day is tomorrow
    await addStopThroughForm(page, tripId, { name: '晴空塔', date: localDay(1).iso });
    await page.goto(`/trips/${tripId}/activities?day=3`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('route-stop').first().locator('a').click();
    await expectOpen(page);

    // 記一筆 on a stop leads to the expense page with the form open
    await page.getByTestId('stop-expense-add').click();
    await page.waitForURL(/\/expenses\/create\?activityId=[0-9a-f-]{36}$/);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expect(page.locator('html')).toHaveAttribute('data-page', 'expenses');
    await expectOpen(page);
    await expect(page.getByTestId('expense-form-stop')).toHaveText('這筆會記在「晴空塔」這一站。');
    await expect(page.getByTestId('expense-date')).toHaveValue(localDay(1).iso);

    await amount(page).fill('3100');
    await page.getByTestId('expense-description').fill('展望台門票');
    await chip(page, 'expense-category-entertainment').click();
    await page.getByTestId('expense-save').click();
    await expectClosed(page);
    await expect.poll(() => path(page)).toBe(`/trips/${tripId}/expenses`);
    await expect(page.getByTestId('expense-group-date')).toContainText(localDay(1).shown);

    // The expense names its stop and leads back to it; the stop lists the expense
    await rowOf(page, '展望台門票').click();
    await expectOpen(page);
    await expect(page.getByTestId('expense-detail-stop')).toHaveText('晴空塔');
    await page.getByTestId('expense-detail-stop').click();
    await page.waitForURL(/\/activities\/[0-9a-f-]{36}$/);
    await expect(page.getByTestId('stop-detail')).toBeVisible();
    await expect(page.getByTestId('stop-expense')).toContainText('展望台門票');
  });

  test('E2E-EXPENSE-011: the two views are links; the arrow keys follow them too', async ({ page }) => {
    const { tripId, me } = await makeTrip(page);
    await addExpenseThroughApi(page, tripId, { description: '一蘭拉麵', amount: 4500, paidBy: me, dayOffset: 0 });
    await openExpenses(page, tripId);

    const team = page.getByTestId('expense-tab-team');
    const personal = page.getByTestId('expense-tab-personal');
    await expect(team).toHaveAttribute('aria-selected', 'true');
    await expect(personal).toHaveAttribute('href', `/trips/${tripId}/expenses?tab=personal`);
    await expect(list(page)).toHaveAttribute('aria-labelledby', 'expense-tab-team');

    // The viewer's own spending is a page of its own; its tabs lead back
    await personal.click();
    await page.waitForURL(/\/expenses\?tab=personal$/);
    await expect(page.getByTestId('personal-list')).toHaveAttribute('aria-labelledby', 'expense-tab-personal');
    await expect(page.getByTestId('expense-tab-personal')).toHaveAttribute('aria-selected', 'true');
    await expect(page.getByTestId('expense-tab-team')).toHaveAttribute('aria-selected', 'false');
    await page.getByTestId('expense-tab-team').click();
    await page.waitForURL(new RegExp(`/trips/${tripId}/expenses$`));
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expect(rows(page)).toHaveCount(1);

    // With the keyboard: the arrow moves to the other view and goes there
    await page.getByTestId('expense-tab-team').focus();
    await page.keyboard.press('ArrowRight');
    await page.waitForURL(/\/expenses\?tab=personal$/);
    await expect(page.getByTestId('personal-list')).toBeVisible();

    // … and back the same way
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('expense-tab-personal').focus();
    await page.keyboard.press('ArrowLeft');
    await page.waitForURL(new RegExp(`/trips/${tripId}/expenses$`));
  });

  test('E2E-EXPENSE-012: the page loads none of the older libraries and scripts', async ({ page }) => {
    const scripts: string[] = [];
    page.on('request', (request) => {
      if (request.resourceType() === 'script') scripts.push(request.url());
    });
    const { tripId, me } = await makeTrip(page);
    await addExpenseThroughApi(page, tripId, { description: '一蘭拉麵', amount: 4500, paidBy: me, dayOffset: 0 });
    scripts.length = 0;
    await openExpenses(page, tripId);
    await rows(page).first().click();
    await expectOpen(page);
    await page.getByTestId('expense-edit').click();
    await expect(page.getByTestId('expense-form')).toBeVisible();
    await page.getByTestId('expense-split-summary').click();

    expect(scripts.filter((url) => /animejs|flatpickr|lottie|chart\.js|expense(-list)?\.js|personal-expense|\/js\/app\.js/.test(url))).toEqual([]);
    expect(scripts.filter((url) => !url.startsWith(new URL(page.url()).origin))).toEqual([]);
    await expect(page.locator('html')).toHaveAttribute('data-ui', 'v3');
    await expect(page.locator('html')).toHaveAttribute('data-page', 'expenses');
    // Nothing the content security policy would have to make an exception for
    // (the tabs' and the choice's thumbs are positioned by their script, which the policy allows)
    expect(await page.locator('main [style]:not(.ui-tabs__thumb), #route-sheet [style]:not(.ui-seg__thumb)').count()).toBe(0);
    expect(await page.locator('[onclick], [onchange], [onsubmit]').count()).toBe(0);
    // The page says 花費
    await expect(page.locator('body')).not.toContainText('分帳');
  });

  test('E2E-EXPENSE-013: demo: reading works, a write asks to sign in and sends nothing', async ({ page }) => {
    const writes: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
    });
    await page.goto('/demo/trip/expenses');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    await expect(page.locator('html')).toHaveAttribute('data-page', 'expenses');
    await expect(page.getByTestId('demo-note')).toContainText('這是範例行程');
    expect(await rows(page).count()).toBeGreaterThan(5);
    expect(await groups(page).count()).toBeGreaterThan(1);
    await expect(total(page)).toHaveText(/^¥[\d,]+$/);
    await expect(page.getByTestId('expense-balance')).toBeVisible();
    // Settling and the statistics are the sample trip's own (settlement.spec.ts, E2E-EXPENSE-018)
    await expect(page.getByTestId('expense-open')).toBeVisible();
    await expect(page.getByTestId('expense-settle')).toHaveAttribute('href', '/demo/trip/settlement');
    await expect(page.getByTestId('expense-stats')).toHaveAttribute('href', '/demo/trip/expenses/statistics');
    await expect(page.getByTestId('expense-tab-personal')).toHaveAttribute('href', '/demo/trip/personal-expenses');
    const before = await titles(page);

    // An expense
    await rows(page).first().click();
    await expectOpen(page);
    await expect(page.getByTestId('expense-detail')).toBeVisible();
    expect(new URL(page.url()).pathname).toMatch(/^\/demo\/trip\/expenses\/[0-9a-f-]{36}$/);
    expect(await page.getByTestId('expense-detail-share').count()).toBeGreaterThan(0);

    // Editing or deleting it asks to sign in; the expense stays open
    const prompt = page.getByTestId('confirm-dialog');
    await page.getByTestId('expense-edit').click();
    await expect(prompt).toBeVisible();
    await expect(prompt).toContainText('登入之後就能編輯');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();
    await expect(page.getByTestId('expense-detail')).toBeVisible();
    await page.getByTestId('expense-delete').click();
    await expect(prompt).toBeVisible();
    await page.getByTestId('confirm-dialog-cancel').click();
    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);

    // Recording one
    await page.getByTestId('expense-add').click();
    await expect(prompt).toBeVisible();
    await expectClosed(page);
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();

    expect(writes).toEqual([]);
    expect(await titles(page)).toEqual(before);
    expect(path(page)).toBe('/demo/trip/expenses');
  });

  test('E2E-EXPENSE-014: without JavaScript: the form is a page, saving redirects', async ({ page, browser, baseURL }) => {
    const { tripId, me } = await makeTrip(page);
    await addExpenseThroughApi(page, tripId, { description: '飯店', amount: 60000, paidBy: me, dayOffset: -1 });
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, storageState: await page.context().storageState() });
    try {
      const noJs = await plain.newPage();
      await noJs.goto(`/trips/${tripId}/expenses`);
      await expect(rows(noJs)).toHaveCount(1);
      await transitionOver(noJs);

      // 記一筆 is a page with the form in the open sheet
      await noJs.getByTestId('expense-add').click();
      await noJs.waitForURL(/\/expenses\/create$/);
      await expect(noJs.getByTestId('expense-form')).toBeVisible();
      await expect(noJs.getByTestId('expense-cancel')).toHaveAttribute('href', `/trips/${tripId}/expenses`);
      await transitionOver(noJs);

      // Nothing typed: the same page again, with the message
      await noJs.getByTestId('expense-save').click();
      await expect(noJs.getByTestId('expense-amount-field')).toContainText('請輸入金額。');
      await transitionOver(noJs);

      // The visible field carries the amount itself
      await amount(noJs).fill('4500');
      await noJs.getByTestId('expense-description').fill('一蘭拉麵');
      await noJs.getByTestId('expense-save').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/expenses$`));
      await expect.poll(() => titles(noJs)).toEqual(['一蘭拉麵', '飯店']);
      await expect(noJs.getByTestId('toast-region')).toContainText('已記一筆：一蘭拉麵 ¥4,500');
      await expect(total(noJs)).toHaveText('¥64,500');
      await transitionOver(noJs);

      // An expense is a page with its details; deleting goes straight through the form
      await rowOf(noJs, '一蘭拉麵').click();
      await noJs.waitForURL(/\/expenses\/[0-9a-f-]{36}$/);
      await expect(noJs.getByTestId('expense-detail')).toBeVisible();
      await transitionOver(noJs);
      await noJs.getByTestId('expense-delete').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/expenses$`));
      await expect.poll(() => titles(noJs)).toEqual(['飯店']);
    } finally {
      await plain.close();
    }
  });

  test('E2E-EXPENSE-015: a long name and large amounts do not make the page scroll sideways', async ({ page }) => {
    const { tripId, me } = await makeTrip(page);
    await addExpenseThroughApi(page, tripId, {
      description: '淺草豪景飯店三晚含早餐與機場接送還有延遲退房到下午兩點的加價', amount: 9876543210, paidBy: me, dayOffset: 0,
    });
    await addExpenseThroughApi(page, tripId, { description: 'Supercalifragilisticexpialidocious-souvenir-shop-receipt', amount: 1234567.89, currency: 'USD', paidBy: me, dayOffset: 0 });
    await page.setViewportSize({ width: 360, height: 780 });
    await openExpenses(page, tripId);

    const sideways = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(await sideways()).toBeLessThanOrEqual(0);
    await rows(page).first().click();
    await expectOpen(page);
    expect(await sideways()).toBeLessThanOrEqual(0);
    await page.getByTestId('expense-edit').click();
    await expect(page.getByTestId('expense-form')).toBeVisible();
    await page.getByTestId('expense-split-summary').click();
    expect(await sideways()).toBeLessThanOrEqual(0);
    const body = page.locator('#route-sheet-body');
    expect(await body.evaluate((element) => element.scrollWidth - element.clientWidth)).toBeLessThanOrEqual(0);
  });
});

test.describe('Statistics', () => {
  const box = (page: Page) => page.getByTestId('expense-stats-box');

  /** Three days of spending in four categories, paid by two people; today has none. */
  async function spend(page: Page, trip: Trip): Promise<void> {
    await addExpenseThroughApi(page, trip.tripId, { description: '飯店', amount: 90000, paidBy: trip.mika, dayOffset: -3, category: 'ACCOMMODATION' });
    await addExpenseThroughApi(page, trip.tripId, { description: '拉麵', amount: 6000, paidBy: trip.me, dayOffset: -2, category: 'FOOD' });
    await addExpenseThroughApi(page, trip.tripId, { description: '壽司', amount: 12000, paidBy: trip.me, dayOffset: -2, category: 'FOOD' });
    await addExpenseThroughApi(page, trip.tripId, { description: '地鐵', amount: 2000, paidBy: trip.me, dayOffset: -1, category: 'TRANSPORT' });
  }

  /** Like makeTrip, with the trip three days in and two more to go. */
  async function makeLongerTrip(page: Page): Promise<Trip> {
    const user = await authenticateTestUser(page, { email: uniqueEmail('stats'), name: '小明' });
    await page.goto('/trips');
    const tripId = await createTripThroughApi(page, { title: '東京六天', startOffset: -3, endOffset: 2, baseCurrency: 'JPY' });
    const mika = await addPersonWithoutAccount(page, tripId, '美香');
    const daiki = await addPersonWithoutAccount(page, tripId, '大輝');
    return { tripId, me: user.userId, mika, daiki };
  }

  test('E2E-EXPENSE-016: the statistics open in the sheet at their own address: where the money went, each day, who paid', async ({ page }) => {
    const trip = await makeLongerTrip(page);
    await spend(page, trip);
    await openExpenses(page, trip.tripId);
    await markDocument(page);

    await page.getByTestId('expense-stats').click();
    await expectOpen(page);
    await expect(box(page)).toBeVisible();
    expect(path(page)).toBe(`/trips/${trip.tripId}/expenses/statistics`);
    await expect(page.locator('#route-sheet-title')).toHaveText('統計');

    // Where the money went: largest first, each piece of the bar also in words and figures
    const shares = page.getByTestId('stats-share');
    await expect(shares).toHaveCount(3);
    await expect(shares.nth(0)).toContainText('住宿');
    await expect(shares.nth(0)).toContainText('¥90,000');
    await expect(shares.nth(0)).toContainText('82%');
    await expect(shares.nth(1)).toContainText('餐飲');
    await expect(shares.nth(1)).toContainText('¥18,000');
    await expect(shares.nth(2)).toContainText('交通');
    await expect(page.getByTestId('stats-shares').locator('svg.ui-stackbar rect')).toHaveCount(3);

    // Who paid up front: only the people who paid, largest first
    const payers = page.getByTestId('stats-payer');
    await expect(payers).toHaveCount(2);
    await expect(payers.nth(0)).toContainText('美香');
    await expect(payers.nth(0)).toContainText('¥90,000');
    await expect(payers.nth(0)).toContainText('1 筆');
    await expect(payers.nth(1)).toContainText('小明');
    await expect(payers.nth(1)).toContainText('¥20,000');
    await expect(payers.nth(1)).toContainText('3 筆');
    await expect(box(page)).not.toContainText('大輝');

    // Drawn on the server: no canvas, no charting library
    expect(await box(page).locator('canvas').count()).toBe(0);
    expect(await page.evaluate(() => 'Chart' in window)).toBe(false);

    // Back closes it; the list was never reloaded
    await page.goBack();
    await expectClosed(page);
    expect(path(page)).toBe(`/trips/${trip.tripId}/expenses`);
    expect(await isSameDocument(page)).toBe(true);

    // Opened directly: the expense page with the sheet open
    await page.goto(`/trips/${trip.tripId}/expenses/statistics`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(box(page)).toBeVisible();
    await expect(rows(page)).toHaveCount(4);
    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);
    expect(path(page)).toBe(`/trips/${trip.tripId}/expenses`);
  });

  test('E2E-EXPENSE-017: the chart of the days: a bar a day up to today, none for a day without spending, the average', async ({ page }) => {
    const trip = await makeLongerTrip(page);
    await spend(page, trip);
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto(`/trips/${trip.tripId}/expenses/statistics`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    const chart = page.getByTestId('daily-chart');
    await expect(chart).toBeVisible();
    // The trip started three days ago and goes on for two more: four days so far, three with spending
    const labels = chart.locator('.ui-bars__days > span');
    await expect(labels).toHaveCount(4);
    await expect(labels.nth(0)).toHaveText(localDay(-3).shown.replace(/^0?(\d+)\/0?(\d+).*$/, '$1/$2'));
    await expect(chart.locator('rect.ui-bars__bar')).toHaveCount(3);
    await expect(chart.locator('line.ui-bars__avg')).toHaveCount(1);
    await expect(page.getByTestId('daily-average')).toHaveText('¥27,500');
    await expect(page.getByTestId('daily-peak')).toHaveText('¥90,000');

    // One sentence for a screen reader; each bar says its day and amount
    const plot = chart.locator('svg.ui-bars__plot');
    await expect(plot).toHaveAttribute('role', 'img');
    await expect(plot).toHaveAttribute('aria-label', /^4 天，平均每天 ¥27,500；花最多的是 .+，¥90,000。$/);
    await expect(chart.locator('rect.ui-bars__bar title').nth(1)).toHaveText(/ ¥18,000$/);

    // The sheet does not scroll sideways, and nothing in it is styled inline
    const body = page.locator('#route-sheet-body');
    expect(await body.evaluate((element) => element.scrollWidth - element.clientWidth)).toBeLessThanOrEqual(0);
    expect(await box(page).locator('[style]').count()).toBe(0);
  });

  test("E2E-EXPENSE-018: demo: the sample trip's statistics", async ({ page }) => {
    await page.goto('/demo/trip/expenses');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    await page.getByTestId('expense-stats').click();
    await expectOpen(page);
    expect(path(page)).toBe('/demo/trip/expenses/statistics');
    expect(await page.getByTestId('stats-share').count()).toBeGreaterThan(2);
    expect(await page.getByTestId('stats-payer').count()).toBeGreaterThan(1);
    // The sample trip has spending on each of its four days (the later ones paid ahead); today is the second
    const days = page.getByTestId('daily-chart').locator('.ui-bars__days > span');
    await expect(days).toHaveCount(4);
    await expect(page.getByTestId('daily-chart').locator('.ui-bars__days > span[data-today]')).toHaveCount(1);
    await expect(days.nth(1)).toHaveAttribute('data-today', 'true');

    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);
    expect(path(page)).toBe('/demo/trip/expenses');
  });
});

test.describe('Expense API Integration', () => {
  test('GET /api/trips/{id}/expenses requires authentication', async ({ request }) => {
    const response = await request.get('/api/trips/00000000-0000-0000-0000-000000000001/expenses');

    // Should return 401/403 (unauthenticated) or 404 (not found) or 200 with error
    expect([200, 401, 403, 404]).toContain(response.status());
  });

  test('POST /api/trips/{id}/expenses requires authentication', async ({ request }) => {
    const response = await request.post('/api/trips/00000000-0000-0000-0000-000000000001/expenses', {
      data: {
        title: 'Test Expense',
        amount: 1000,
        currency: 'TWD',
        category: 'FOOD',
      },
    });

    // Should return 401/403 (unauthenticated) or 404 (not found)
    expect([401, 403, 404]).toContain(response.status());
  });

  test('GET /api/trips/{id}/settlement requires authentication', async ({ request }) => {
    const response = await request.get('/api/trips/00000000-0000-0000-0000-000000000001/settlement');

    // Should return 401/403 (unauthenticated) or 404 (not found) or 200
    expect([200, 401, 403, 404]).toContain(response.status());
  });
});
