import type { Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { addExpenseThroughApi, addPersonWithoutAccount, createTripThroughApi, transitionOver } from '../fixtures/test-setup';

/**
 * The settling page (UI refactor 3.3.9–3.3.11; payment records, change payment-records): who
 * still pays whom, marking a payment as paid (the amount on the card is recorded), taking
 * that back (the record is deleted).
 *
 * What each role may do and every state of the page are checked on the server
 * (SettlementWebControllerTest, SettlementViewHelperTest); here is what a person does.
 *
 * Test ID mapping:
 * - E2E-SETTLE-001: who pays whom; a payment marked as paid is stamped at once, then the page says what is left
 * - E2E-SETTLE-002: everything paid: settled, on this page and on the expense page; taking one back
 * - E2E-SETTLE-003: the server refuses: the stamp is taken off again and a message says why
 * - E2E-SETTLE-004: a payment worked out from several debts is marked like any other, and stays marked
 * - E2E-SETTLE-005: what is recorded is the amount on the card: the other payments stay as they were
 * - E2E-SETTLE-006: nothing recorded: nothing to settle, and the way back
 * - E2E-SETTLE-007: without JavaScript: marking is a form, the page comes back with the result
 * - E2E-SETTLE-008: demo: reading works, marking asks to sign in and sends nothing
 * - E2E-SETTLE-009: the page loads none of the older scripts and does not scroll sideways
 * - E2E-SETTLE-010: an expense changed since the page was loaded: nothing is recorded, and the page shows what stands now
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
  const user = await authenticateTestUser(page, { email: uniqueEmail('settle'), name: '小明' });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
  const mika = await addPersonWithoutAccount(page, tripId, '美香');
  const daiki = await addPersonWithoutAccount(page, tripId, '大輝');
  return { tripId, me: user.userId, mika, daiki };
}

/** 小明 paid ¥60,000 for the three: 美香 and 大輝 each owe ¥20,000. */
async function hotelPaidByMe(page: Page, trip: Trip): Promise<void> {
  await addExpenseThroughApi(page, trip.tripId, { description: '飯店', amount: 60000, paidBy: trip.me, dayOffset: -1 });
}

async function openSettlement(page: Page, tripId: string): Promise<void> {
  await page.goto(`/trips/${tripId}/settlement`);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

const board = (page: Page) => page.getByTestId('settle-board');
const heading = (page: Page) => page.getByTestId('settle-heading');
const open = (page: Page) => page.getByTestId('settle-card');
const paid = (page: Page) => page.getByTestId('settle-card-paid');
const pay = (page: Page, who: string) => page.getByRole('button', { name: new RegExp(`^標記已付：${who}`) });
const undo = (page: Page, who: string) => page.getByRole('button', { name: new RegExp(`^改回未付：${who}`) });

async function markDocument(page: Page): Promise<void> {
  await page.evaluate(() => {
    (window as unknown as { __sameDocument?: boolean }).__sameDocument = true;
  });
}
const isSameDocument = (page: Page) =>
  page.evaluate(() => (window as unknown as { __sameDocument?: boolean }).__sameDocument === true);

test.describe('Settling page', () => {
  test('E2E-SETTLE-001: who pays whom; a payment marked as paid is stamped at once, then the page says what is left', async ({ page }) => {
    const trip = await makeTrip(page);
    await hotelPaidByMe(page, trip);
    await openSettlement(page, trip.tripId);
    await markDocument(page);

    await expect(page.locator('html')).toHaveAttribute('data-page', 'settlement');
    await expect(board(page)).toHaveAttribute('data-state', 'open');
    await expect(heading(page)).toHaveText('還有 2 筆要付');
    await expect(page.getByTestId('settle-figures')).toContainText('¥60,000');
    await expect(page.getByTestId('settle-figures')).toContainText('¥20,000');
    await expect(open(page)).toHaveCount(2);
    const mikas = open(page).filter({ hasText: '美香' });
    await expect(mikas).toContainText('小明');
    await expect(mikas).toContainText('¥20,000');
    await expect(mikas).toContainText('你會收到');
    await expect(paid(page)).toHaveCount(0);

    // Hold the answer back: the card is stamped before the server has said anything
    let release: (() => Promise<void>) | undefined;
    const held = new Promise<void>((resolve) => {
      void page.route('**/settlement/settle', (route) => {
        release = () => route.continue();
        resolve();
      });
    });
    await pay(page, '美香').click();
    await held;
    await expect(mikas).toHaveAttribute('data-paid', 'true');
    await expect(heading(page)).toHaveText('還有 2 筆要付');

    await release!();
    await expect(heading(page)).toHaveText('還有 1 筆要付');
    await expect(page.getByTestId('settle-detail')).toHaveText('付完這一筆，這趟的帳就結清了。');
    await expect(open(page)).toHaveCount(1);
    await expect(open(page)).toContainText('大輝');
    await expect(paid(page)).toHaveCount(1);
    await expect(paid(page)).toContainText('美香');
    await expect(paid(page)).toContainText('¥20,000');
    await expect(paid(page)).toContainText('你收到了');
    await expect(paid(page)).toHaveAttribute('data-paid', 'true');
    await expect(page.getByTestId('settle-problem')).toHaveCount(0);
    expect(await isSameDocument(page)).toBe(true);

    // What the page shows is what the server has
    await page.reload();
    await expect(heading(page)).toHaveText('還有 1 筆要付');
    await expect(paid(page)).toHaveCount(1);
  });

  test('E2E-SETTLE-002: everything paid: settled, on this page and on the expense page; taking one back', async ({ page }) => {
    const trip = await makeTrip(page);
    await hotelPaidByMe(page, trip);
    await openSettlement(page, trip.tripId);

    await pay(page, '美香').click();
    await expect(open(page)).toHaveCount(1);
    await pay(page, '大輝').click();
    await expect(board(page)).toHaveAttribute('data-state', 'done');
    await expect(heading(page)).toHaveText('全部結清');
    await expect(open(page)).toHaveCount(0);
    await expect(page.getByTestId('settle-open')).toHaveCount(0);
    await expect(paid(page)).toHaveCount(2);

    // The expense page agrees, and its link comes back here
    await page.goto(`/trips/${trip.tripId}/expenses`);
    await expect(page.getByTestId('expense-settled')).toBeVisible();
    await expect(page.getByTestId('expense-open')).toHaveCount(0);
    await page.getByTestId('expense-settle').click();
    await page.waitForURL(new RegExp(`/trips/${trip.tripId}/settlement$`));
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await markDocument(page);

    // Taking one back: the stamp goes at once, then the payment is open again
    await undo(page, '大輝').click();
    await expect(heading(page)).toHaveText('還有 1 筆要付');
    await expect(open(page)).toHaveCount(1);
    await expect(open(page)).toContainText('大輝');
    await expect(open(page)).not.toHaveAttribute('data-paid', 'true');
    await expect(paid(page)).toHaveCount(1);
    expect(await isSameDocument(page)).toBe(true);

    await page.goto(`/trips/${trip.tripId}/expenses`);
    await expect(page.getByTestId('expense-open')).toHaveText('1 筆未結清');
  });

  test('E2E-SETTLE-003: the server refuses: the stamp is taken off again and a message says why', async ({ page }) => {
    const trip = await makeTrip(page);
    await hotelPaidByMe(page, trip);
    await openSettlement(page, trip.tripId);
    let answer: (() => Promise<void>) | undefined;
    const held = new Promise<void>((resolve) => {
      void page.route('**/settlement/settle', (route) => {
        answer = () => route.fulfill({ status: 403, contentType: 'text/html', body: '<html><body><h1 id="leaked">forbidden</h1></body></html>' });
        resolve();
      });
    });
    const mikas = open(page).filter({ hasText: '美香' });

    await pay(page, '美香').click();
    await held;
    await expect(mikas).toHaveAttribute('data-paid', 'true');

    await answer!();
    await expect(mikas).not.toHaveAttribute('data-paid', 'true');
    await expect(page.getByTestId('toast-region').getByTestId('toast-error')).toContainText('沒有權限');
    await expect(page.locator('#leaked')).toHaveCount(0);
    await expect(heading(page)).toHaveText('還有 2 筆要付');
    await expect(open(page)).toHaveCount(2);
    await expect(paid(page)).toHaveCount(0);

    // Nothing was marked
    await page.unroute('**/settlement/settle');
    await page.reload();
    await expect(open(page)).toHaveCount(2);
  });

  test('E2E-SETTLE-004: a payment worked out from several debts is marked like any other, and stays marked', async ({ page }) => {
    const trip = await makeTrip(page);
    // 美香 owes 小明, 大輝 owes 美香: put together, 大輝 pays 小明 — and those two have no expense between them
    await addExpenseThroughApi(page, trip.tripId, {
      description: '代墊車票', amount: 1000, paidBy: trip.me, dayOffset: 0, splitType: 'CUSTOM', splits: [{ userId: trip.mika, amount: 1000 }],
    });
    await addExpenseThroughApi(page, trip.tripId, {
      description: '代墊門票', amount: 1000, paidBy: trip.mika, dayOffset: 0, splitType: 'CUSTOM', splits: [{ userId: trip.daiki, amount: 1000 }],
    });
    await openSettlement(page, trip.tripId);
    await expect(heading(page)).toHaveText('還有 1 筆要付');
    await expect(open(page)).toContainText('大輝');
    await expect(open(page)).toContainText('小明');
    await expect(open(page)).toContainText('¥1,000');

    await pay(page, '大輝').click();

    await expect(board(page)).toHaveAttribute('data-state', 'done');
    await expect(heading(page)).toHaveText('全部結清');
    await expect(page.getByTestId('settle-problem')).toHaveCount(0);
    await expect(open(page)).toHaveCount(0);
    await expect(paid(page)).toHaveCount(1);
    await expect(paid(page)).toContainText('大輝');
    await expect(paid(page)).toContainText('小明');
    await expect(paid(page)).toContainText('¥1,000');

    // It is a record: still there on a new page, and on the expense page
    await page.reload();
    await expect(heading(page)).toHaveText('全部結清');
    await expect(paid(page)).toHaveCount(1);
    await page.goto(`/trips/${trip.tripId}/expenses`);
    await expect(page.getByTestId('expense-settled')).toBeVisible();

    // Taken back, the same payment is asked for again
    await openSettlement(page, trip.tripId);
    await undo(page, '大輝').click();
    await expect(heading(page)).toHaveText('還有 1 筆要付');
    await expect(open(page)).toContainText('¥1,000');
    await expect(paid(page)).toHaveCount(0);
  });

  test('E2E-SETTLE-005: what is recorded is the amount on the card: the other payments stay as they were', async ({ page }) => {
    const trip = await makeTrip(page);
    await addExpenseThroughApi(page, trip.tripId, { description: '飯店', amount: 96000, paidBy: trip.mika, dayOffset: -1 });
    await addExpenseThroughApi(page, trip.tripId, { description: '車票', amount: 9210, paidBy: trip.me, dayOffset: -1 });
    await addExpenseThroughApi(page, trip.tripId, { description: '拉麵', amount: 4500, paidBy: trip.me, dayOffset: 0 });
    await addExpenseThroughApi(page, trip.tripId, { description: '門票', amount: 9300, paidBy: trip.daiki, dayOffset: 0 });
    await addExpenseThroughApi(page, trip.tripId, { description: '藥妝', amount: 12000, paidBy: trip.me, dayOffset: 0 });
    await openSettlement(page, trip.tripId);
    await expect(open(page)).toHaveCount(2);
    await expect(open(page).filter({ hasText: '大輝' })).toContainText('¥34,370');
    await expect(open(page).filter({ hasText: '小明' })).toContainText('¥17,960');

    // Of the ¥34,370, ¥5,470 is what 大輝 owes 小明, sent by way of 美香: the whole amount is recorded all the same
    await pay(page, '大輝').click();

    await expect(heading(page)).toHaveText('還有 1 筆要付');
    await expect(page.getByTestId('settle-problem')).toHaveCount(0);
    await expect(paid(page)).toHaveCount(1);
    await expect(paid(page)).toContainText('大輝');
    await expect(paid(page)).toContainText('美香');
    await expect(paid(page)).toContainText('¥34,370');
    await expect(open(page)).toHaveCount(1);
    await expect(open(page)).toContainText('小明');
    await expect(open(page)).toContainText('¥17,960');

    await pay(page, '小明').click();
    await expect(heading(page)).toHaveText('全部結清');
    await expect(paid(page)).toHaveCount(2);
    await expect(paid(page).filter({ hasText: '小明' })).toContainText('¥17,960');
  });

  test('E2E-SETTLE-010: an expense changed since the page was loaded: nothing is recorded, and the page shows what stands now', async ({ page }) => {
    const trip = await makeTrip(page);
    await hotelPaidByMe(page, trip);
    await openSettlement(page, trip.tripId);
    await expect(open(page).filter({ hasText: '美香' })).toContainText('¥20,000');

    // Meanwhile dinner is added: 美香 now owes ¥23,000, and the card on this page is out of date
    await addExpenseThroughApi(page, trip.tripId, { description: '晚餐', amount: 9000, paidBy: trip.me, dayOffset: 0 });
    await pay(page, '美香').click();

    const problem = page.getByTestId('settle-problem');
    await expect(problem).toBeVisible();
    await expect(problem).toHaveAttribute('role', 'alert');
    await expect(problem).toContainText('已經不在要付的清單裡');
    await expect(paid(page)).toHaveCount(0);
    await expect(open(page)).toHaveCount(2);
    await expect(open(page).filter({ hasText: '美香' })).toContainText('¥23,000');
    await expect(open(page).filter({ hasText: '美香' })).not.toHaveAttribute('data-paid', 'true');

    // The card is up to date now: marking it works
    await pay(page, '美香').click();
    await expect(paid(page)).toHaveCount(1);
    await expect(paid(page)).toContainText('¥23,000');
    await expect(page.getByTestId('settle-problem')).toHaveCount(0);
  });

  test('E2E-SETTLE-006: nothing recorded: nothing to settle, and the way back', async ({ page }) => {
    const trip = await makeTrip(page);
    await openSettlement(page, trip.tripId);

    await expect(board(page)).toHaveAttribute('data-state', 'none');
    await expect(heading(page)).toHaveText('還沒有帳要結');
    await expect(page.getByTestId('settle-figures')).toHaveCount(0);
    await expect(open(page)).toHaveCount(0);
    await expect(paid(page)).toHaveCount(0);

    await page.getByTestId('settle-to-expenses').click();
    await page.waitForURL(new RegExp(`/trips/${trip.tripId}/expenses$`));
    await expect(page.getByTestId('expense-settle')).toHaveCount(0);

    // The header's arrow goes the same way
    await openSettlement(page, trip.tripId);
    await page.getByTestId('page-header-back').click();
    await page.waitForURL(new RegExp(`/trips/${trip.tripId}/expenses$`));
  });

  test('E2E-SETTLE-007: without JavaScript: marking is a form, the page comes back with the result', async ({ page, browser, baseURL }) => {
    const trip = await makeTrip(page);
    await hotelPaidByMe(page, trip);
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, storageState: await page.context().storageState() });
    await prepareContext(plain);
    try {
      const noJs = await plain.newPage();
      await noJs.goto(`/trips/${trip.tripId}/settlement`);
      await expect(heading(noJs)).toHaveText('還有 2 筆要付');
      await transitionOver(noJs);

      await pay(noJs, '美香').click();
      await noJs.waitForURL(new RegExp(`/trips/${trip.tripId}/settlement$`));
      await expect(heading(noJs)).toHaveText('還有 1 筆要付');
      await expect(paid(noJs)).toHaveCount(1);
      await transitionOver(noJs);

      await undo(noJs, '美香').click();
      await noJs.waitForURL(new RegExp(`/trips/${trip.tripId}/settlement$`));
      await expect(heading(noJs)).toHaveText('還有 2 筆要付');
      await expect(paid(noJs)).toHaveCount(0);
    } finally {
      await plain.close();
    }
  });

  test('E2E-SETTLE-008: demo: reading works, marking asks to sign in and sends nothing', async ({ page }) => {
    const writes: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
    });
    await page.goto('/demo/trip/expenses');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('expense-settle').click();
    await page.waitForURL(/\/demo\/trip\/settlement$/);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    await expect(page.locator('html')).toHaveAttribute('data-page', 'settlement');
    await expect(page.getByTestId('demo-note')).toContainText('這是範例行程');
    await expect(board(page)).toHaveAttribute('data-state', 'open');
    const count = await open(page).count();
    expect(count).toBeGreaterThan(0);
    await expect(heading(page)).toHaveText(`還有 ${count} 筆要付`);
    await expect(page.getByTestId('page-header-back')).toHaveAttribute('href', '/demo/trip/expenses');

    await page.getByTestId('settle-pay').first().click();
    const prompt = page.getByTestId('confirm-dialog');
    await expect(prompt).toBeVisible();
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();

    expect(writes).toEqual([]);
    await expect(open(page)).toHaveCount(count);
    await expect(open(page).first()).not.toHaveAttribute('data-paid', 'true');
    await expect(paid(page)).toHaveCount(0);
  });

  test('E2E-SETTLE-009: the page loads none of the older scripts and does not scroll sideways', async ({ page }) => {
    const trip = await makeTrip(page);
    await hotelPaidByMe(page, trip);
    await page.setViewportSize({ width: 390, height: 844 });
    const loaded: string[] = [];
    page.on('request', (request) => loaded.push(request.url()));
    await openSettlement(page, trip.tripId);
    await pay(page, '美香').click();
    await expect(paid(page)).toHaveCount(1);

    const old = loaded.filter((url) => /settlement\.js|common\.js|\/js\/app\.js|chart|cdn\.|cdnjs|unpkg|jsdelivr/i.test(url));
    expect(old).toEqual([]);
    expect(await page.locator('main [style]').count()).toBe(0);
    expect(await page.locator('[onclick], [onchange], [onsubmit]').count()).toBe(0);
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBeLessThanOrEqual(0);
    await expect(page.locator('body')).not.toContainText('分帳');

    // Each button says which payment it marks, and is large enough to press
    const button = pay(page, '大輝');
    await expect(button).toHaveAccessibleName(/^標記已付：大輝付給小明 ¥20,000$/);
    const box = await button.boundingBox();
    expect(box!.height).toBeGreaterThanOrEqual(36);
  });
});
