import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import {
  addExpenseThroughApi, addPersonWithoutAccount, createTripThroughApi, getCSRFToken,
} from '../fixtures/test-setup';

/**
 * The two pages across trips: shared expenses (/expenses) and documents (/documents).
 * Both only read: a trip's row leads to the trip's own page, where things are changed.
 *
 * How a trip's figures and a document's rows are put together is checked on the server
 * (GlobalExpenseViewHelperTest, DocumentViewHelperTest, the two controller tests).
 *
 * - E2E-ALL-001: expenses: what to get back and to pay, per currency; a trip's figure is the one on its own page
 * - E2E-ALL-002: expenses: nothing recorded yet: the empty state leads to the trips
 * - E2E-ALL-003: documents: trip by trip, the latest few and a link to the rest; a document opens on its trip's page
 * - E2E-ALL-004: documents: the search finds by name across trips, says what it found, and can be cleared
 * - E2E-ALL-005: documents: only the reader's own trips; nothing yet: the empty state, without a search
 * - E2E-ALL-006: on a phone nothing scrolls sideways and what can be pressed is large enough
 */

/** A 1×1 PNG: the server checks that a file's content is what its type says. */
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
  'base64'
);

const ready = (page: Page) => expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
const tripRows = (page: Page) => page.getByTestId('expense-overview-trip');
const figures = (page: Page) => page.getByTestId('expense-overview-figure');
const shelves = (page: Page) => page.getByTestId('document-shelf');
const docRows = (page: Page) => page.getByTestId('document-overview-row');
const words = (text: string | null) => (text ?? '').replace(/\s+/g, ' ').trim();

/** A user of this test's own: the pages then hold only what the test made. */
async function signIn(page: Page, name = '小明'): Promise<string> {
  const user = await authenticateTestUser(page, { email: uniqueEmail('all'), name });
  await page.goto('/trips');
  await ready(page);
  return user.userId;
}

/** Uploads a document without the page, the way the trip's sheet sends it. */
async function upload(page: Page, tripId: string, name: string): Promise<void> {
  const response = await page.request.post(`/trips/${tripId}/documents`, {
    multipart: {
      file: { name: 'scan.png', mimeType: 'image/png', buffer: PNG },
      description: name,
      category: 'tickets',
      where: '',
      _csrf: await getCSRFToken(page),
    },
    headers: { 'HX-Request': 'true' },
    maxRedirects: 0,
  });
  if (response.status() !== 200 || !response.headers()['hx-trigger']) {
    throw new Error(`Failed to upload "${name}": status=${response.status()}`);
  }
}

test.describe('Pages across trips', () => {
  test('E2E-ALL-001: expenses: both sides per currency; a trip shows the figure of its own page', async ({ page }) => {
    const me = await signIn(page);
    // 東京 (JPY): 小明 paid 15,400 and 美香 1,200, shared by two → 小明 gets back 7,100
    const tokyo = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
    const mika = await addPersonWithoutAccount(page, tokyo, '美香');
    await addExpenseThroughApi(page, tokyo, { description: '淺草午餐', amount: 9000, paidBy: me });
    await addExpenseThroughApi(page, tokyo, { description: '晴空塔門票', amount: 6400, paidBy: me });
    await addExpenseThroughApi(page, tokyo, { description: '便利商店', amount: 1200, paidBy: mika });
    // 台南 (TWD): 大輝 paid 3,800, shared by two → 小明 pays 1,900
    const tainan = await createTripThroughApi(page, { title: '台南兩天', startOffset: -40, endOffset: -39 });
    const daiki = await addPersonWithoutAccount(page, tainan, '大輝');
    await addExpenseThroughApi(page, tainan, { description: '民宿', amount: 3800, paidBy: daiki, currency: 'TWD' });
    // 宜蘭 (TWD): each paid 800 of 1,600 → nothing either way
    const yilan = await createTripThroughApi(page, { title: '宜蘭一天', startOffset: 20, endOffset: 20 });
    const shin = await addPersonWithoutAccount(page, yilan, '阿信');
    await addExpenseThroughApi(page, yilan, { description: '午餐', amount: 800, paidBy: me, currency: 'TWD' });
    await addExpenseThroughApi(page, yilan, { description: '門票', amount: 800, paidBy: shin, currency: 'TWD' });
    // A trip nothing was recorded in is not listed
    await createTripThroughApi(page, { title: '還沒記帳的行程', startOffset: 50, endOffset: 52 });

    await page.goto('/expenses');
    await ready(page);
    await expect(page.getByTestId('nav-global-expenses')).toHaveAttribute('aria-current', 'page');

    // Nothing is converted between currencies: a figure each
    await expect(figures(page)).toHaveCount(2);
    expect(words(await figures(page).nth(0).textContent())).toBe('你可以收回 ¥7,100');
    expect(words(await figures(page).nth(1).textContent())).toBe('你還要付 NT$1,900');

    const open = page.getByTestId('expense-overview-open').getByTestId('expense-overview-trip');
    await expect(open).toHaveCount(2);
    expect(words(await open.nth(0).textContent())).toBe('東京四天 花了 ¥16,600 3 筆 可以收回 ¥7,100');
    expect(words(await open.nth(1).textContent())).toBe('台南兩天 花了 NT$3,800 1 筆 還要付 NT$1,900');
    const even = page.getByTestId('expense-overview-even').getByTestId('expense-overview-trip');
    await expect(even).toHaveCount(1);
    expect(words(await even.textContent())).toBe('宜蘭一天 花了 NT$1,600 2 筆');
    await expect(tripRows(page).filter({ hasText: '還沒記帳的行程' })).toHaveCount(0);

    // The row leads to the trip's own expense page, which says the same
    await open.nth(0).click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tokyo}/expenses$`));
    await expect(page.getByTestId('expense-balance-label')).toHaveText('你可以收回');
    await expect(page.getByTestId('expense-balance')).toHaveText('¥7,100');

    await page.goto('/expenses');
    await open.nth(1).click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tainan}/expenses$`));
    await expect(page.getByTestId('expense-balance-label')).toHaveText('你還要付');
    await expect(page.getByTestId('expense-balance')).toHaveText('NT$1,900');
  });

  test('E2E-ALL-002: expenses: nothing recorded yet: the empty state leads to the trips', async ({ page }) => {
    await signIn(page);
    await createTripThroughApi(page, { title: '還沒記帳的行程', startOffset: 5, endOffset: 7 });

    await page.goto('/expenses');
    await expect(page.getByTestId('empty-state')).toContainText('還沒有花費');
    await expect(page.getByTestId('expense-overview-summary')).toHaveCount(0);
    await expect(tripRows(page)).toHaveCount(0);

    await page.getByTestId('expense-overview-trips').click();
    await expect(page).toHaveURL(/\/trips$/);
  });

  test('E2E-ALL-003: documents: trip by trip, the latest few, and a document opens on its trip\'s page', async ({ page }) => {
    await signIn(page);
    const tokyo = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2 });
    const tainan = await createTripThroughApi(page, { title: '台南兩天', startOffset: -40, endOffset: -39 });
    for (const name of ['去程機票', '訂房確認信', '晴空塔門票', 'JR Pass 兌換券', '回程機票', '旅遊保險', '租車預約']) {
      await upload(page, tokyo, name);
    }
    await upload(page, tainan, '高鐵票');

    await page.goto('/documents');
    await ready(page);
    await expect(page.getByTestId('nav-global-documents')).toHaveAttribute('aria-current', 'page');
    await expect(page.getByTestId('document-overview-summary')).toContainText('8 份文件');

    // The trip with the newest document first
    await expect(shelves(page)).toHaveCount(2);
    const first = shelves(page).nth(0);
    const second = shelves(page).nth(1);
    await expect(first.getByTestId('document-shelf-trip')).toHaveText('台南兩天');
    await expect(first.getByTestId('document-shelf-count')).toHaveText('1 份');
    await expect(first.getByTestId('document-overview-row')).toHaveCount(1);
    await expect(first.getByTestId('document-shelf-more')).toHaveCount(0);

    // A trip with many shows its latest five, newest first, and leads to the rest
    await expect(second.getByTestId('document-shelf-trip')).toHaveText('東京四天');
    await expect(second.getByTestId('document-shelf-count')).toHaveText('7 份');
    await expect(second.getByTestId('document-overview-row')).toHaveCount(5);
    await expect(second.getByTestId('document-overview-row').first()).toContainText('租車預約');
    await expect(second.getByTestId('document-overview-row').filter({ hasText: '去程機票' })).toHaveCount(0);
    await second.getByTestId('document-shelf-more').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tokyo}/documents$`));
    await expect(page.getByTestId('document-row')).toHaveCount(7);

    // The trip's name leads there too
    await page.goto('/documents');
    await first.getByTestId('document-shelf-trip').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tainan}/documents$`));

    // A document opens in the sheet of its trip's page
    await page.goto('/documents');
    await first.getByTestId('document-overview-row').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tainan}/documents/[0-9a-f-]{36}$`));
    await expect(page.getByTestId('document-detail')).toBeVisible();
    await expect(page.locator('#route-sheet-title')).toHaveText('高鐵票');
  });

  test('E2E-ALL-004: documents: the search finds by name across trips and can be cleared', async ({ page }) => {
    await signIn(page);
    const tokyo = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2 });
    const tainan = await createTripThroughApi(page, { title: '台南兩天', startOffset: -40, endOffset: -39 });
    const yilan = await createTripThroughApi(page, { title: '宜蘭一天', startOffset: 20, endOffset: 20 });
    await upload(page, tokyo, '去程機票');
    await upload(page, tokyo, '訂房確認信');
    await upload(page, tainan, '回程機票');
    await upload(page, yilan, '民宿訂單');

    await page.goto('/documents');
    await page.getByTestId('document-search-input').fill('機票');
    await page.getByTestId('document-search-submit').click();

    // The search is an address: it can be reloaded and sent to someone on the trip
    await expect(page).toHaveURL(/\/documents\?search=/);
    expect(new URL(page.url()).searchParams.get('search')).toBe('機票');
    await expect(page.getByTestId('document-overview-found')).toContainText('「機票」找到 2 份');
    await expect(page.getByTestId('document-search-input')).toHaveValue('機票');
    await expect(shelves(page)).toHaveCount(2);
    await expect(docRows(page)).toHaveCount(2);
    await expect(shelves(page).filter({ hasText: '宜蘭一天' })).toHaveCount(0);
    await expect(shelves(page).nth(0).getByTestId('document-shelf-count')).toHaveText('1 份符合');
    await page.reload();
    await expect(docRows(page)).toHaveCount(2);

    // Enter sends the form as well; nothing found is said, with the way back
    await page.getByTestId('document-search-input').fill('護照');
    await page.getByTestId('document-search-input').press('Enter');
    await expect(page.getByTestId('document-overview-found')).toContainText('「護照」找到 0 份');
    await expect(page.getByTestId('empty-state')).toContainText('找不到符合的文件');
    await expect(shelves(page)).toHaveCount(0);
    await page.getByTestId('document-search-clear').click();
    await expect(page).toHaveURL(/\/documents$/);
    await expect(docRows(page)).toHaveCount(4);

    // 「清除搜尋」 beside what was found does the same
    await page.goto(`/documents?search=${encodeURIComponent('訂')}`);
    await expect(docRows(page)).toHaveCount(2);
    await page.getByTestId('document-filter-clear').click();
    await expect(page).toHaveURL(/\/documents$/);
    await expect(page.getByTestId('document-overview-summary')).toContainText('4 份文件');
  });

  test('E2E-ALL-005: documents: only the reader\'s own trips; nothing yet: the empty state', async ({ page, browser, baseURL }) => {
    await signIn(page, '小明');
    const tokyo = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2 });
    await upload(page, tokyo, '小明的機票');

    // Someone else, who is on no trip of 小明's
    const other = await browser.newContext({ baseURL });
    try {
      const theirs = await other.newPage();
      await authenticateTestUser(theirs, { email: uniqueEmail('all-other'), name: '美香' });
      await theirs.goto('/documents');
      await expect(theirs.getByTestId('empty-state')).toContainText('還沒有文件');
      await expect(theirs.getByTestId('document-search-form')).toHaveCount(0);
      await expect(theirs.getByTestId('document-overview-row')).toHaveCount(0);

      // Not by searching for it either, and not by its trip's address
      await theirs.goto(`/documents?search=${encodeURIComponent('機票')}`);
      await expect(theirs.getByTestId('document-overview-row')).toHaveCount(0);
      await expect(theirs.locator('body')).not.toContainText('小明的機票');
      await theirs.goto('/expenses');
      await expect(theirs.getByTestId('empty-state')).toContainText('還沒有花費');

      await theirs.getByTestId('nav-global-documents').click();
      await theirs.getByTestId('document-overview-trips').click();
      await expect(theirs).toHaveURL(/\/trips$/);
    } finally {
      await other.close();
    }
  });

  test('E2E-ALL-006: on a phone nothing scrolls sideways and what can be pressed is large enough', async ({ page }) => {
    const me = await signIn(page);
    const long = '北海道道東冬季流冰與溫泉十日（名字很長的行程）';
    const trip = await createTripThroughApi(page, { title: long, startOffset: -1, endOffset: 8, baseCurrency: 'JPY' });
    const mika = await addPersonWithoutAccount(page, trip, '美香');
    await addExpenseThroughApi(page, trip, { description: '流冰船', amount: 123456788, paidBy: me });
    await addExpenseThroughApi(page, trip, { description: '晚餐', amount: 1200, paidBy: mika });
    await upload(page, trip, '流冰船的電子票券'.repeat(8));
    await page.setViewportSize({ width: 390, height: 844 });

    // Heights are rounded: Firefox measures a 44px button as 43.99994
    const sideways = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    const tall = async (testId: string) => {
      for (const item of await page.getByTestId(testId).all()) {
        const box = await item.boundingBox();
        expect(Math.round(box!.height), testId).toBeGreaterThanOrEqual(44);
        expect(box!.x + box!.width, testId).toBeLessThanOrEqual(390);
      }
    };

    await page.goto('/expenses');
    await ready(page);
    expect(await sideways()).toBeLessThanOrEqual(0);
    await tall('expense-overview-trip');
    // The figure stays whole beside a long name
    await expect(tripRows(page).locator('.ui-row__amount')).toHaveText('¥61,727,794');

    await page.goto('/documents');
    await ready(page);
    expect(await sideways()).toBeLessThanOrEqual(0);
    for (const id of ['document-overview-row', 'document-shelf-trip', 'document-search-input', 'document-search-submit']) {
      await tall(id);
    }

    await page.goto(`/documents?search=${encodeURIComponent('流冰')}`);
    expect(await sideways()).toBeLessThanOrEqual(0);
    await tall('document-filter-clear');
  });
});
