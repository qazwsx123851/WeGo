import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { addStopThroughForm, apiPost, createTripThroughApi, localDay } from '../fixtures/test-setup';
import { appReady, linesOfEachAmount, sideways } from '../fixtures/page';

/**
 * The overview of a trip (UI refactor 3.1): one page with three contents, by where the
 * trip is in time for the person looking at it, and the demo trip's copy of it.
 *
 * What each part says for every combination of dates, times and data is checked on the
 * server (TripOverviewViewHelperTest, TripControllerTest); here: that a real trip in each
 * phase shows its part and that every row leads where it says.
 *
 * Test ID mapping:
 * - E2E-OV-001: before, a new trip: the days to go, and ways to start on todos and days
 * - E2E-OV-002: before, with content: the most pressing todos, the days, who has not joined
 * - E2E-OV-003: before: every row leads to its page
 * - E2E-OV-004: during: the stop one is at, the next one, recording an expense, today's spending
 * - E2E-OV-005: during, nothing planned today: says so, the day's route is one tap away
 * - E2E-OV-006: after: what is still owed, the totals, where the money went
 * - E2E-OV-007: after, nothing recorded: nothing to settle
 * - E2E-OV-008: the header: back to the trips, the members, the trip's settings
 * - E2E-OV-009: a long title and a long todo do not make the page scroll sideways
 * - E2E-OV-010: no inline styles, no inline handlers
 * - E2E-OV-011: demo: a trip on its second day; links stay in the demo; a write asks to sign in
 * - E2E-OV-012: demo: the assistant opens
 * - E2E-OV-013: during: a day paid in four currencies: the sum breaks between two amounts, the page stays as wide as the screen
 */

interface Me {
  userId: string;
}

async function signIn(page: Page, name = '小明'): Promise<Me> {
  const me = await authenticateTestUser(page, { email: uniqueEmail('overview'), name });
  // A page of the product: the API helpers read the CSRF token from it
  await page.goto('/trips');
  return me;
}

async function openOverview(page: Page, tripId: string): Promise<void> {
  await page.goto(`/trips/${tripId}`);
  await appReady(page);
}

const overview = (page: Page) => page.getByTestId('trip-overview-page');
const leadFigure = (page: Page) => page.getByTestId('trip-stat-lead').locator('wego-flap');

async function addExpense(
  page: Page,
  tripId: string,
  me: Me,
  expense: { description: string; amount: number; currency: string; category: string; dayOffset: number }
): Promise<void> {
  const result = await apiPost(page, `/api/trips/${tripId}/expenses`, {
    description: expense.description,
    amount: expense.amount,
    currency: expense.currency,
    paidBy: me.userId,
    splitType: 'EQUAL',
    category: expense.category,
    expenseDate: localDay(expense.dayOffset).iso,
  });
  expect(result.status, `expense ${expense.description}`).toBe(201);
}

test.describe('Trip overview: before the trip', () => {
  test('E2E-OV-001: a new trip: the days to go, and ways to start', async ({ page }) => {
    await signIn(page);
    const tripId = await createTripThroughApi(page, {
      title: '東京四天三夜自由行', description: '探索東京經典景點', startOffset: 12, endOffset: 15, baseCurrency: 'JPY',
    });
    await openOverview(page, tripId);

    await expect(overview(page)).toHaveAttribute('data-phase', 'before');
    await expect(page.getByTestId('trip-phase')).toHaveText('出發前');
    await expect(page.getByRole('heading', { level: 1, name: '東京四天三夜自由行' })).toBeVisible();
    await expect(page.getByTestId('trip-description')).toHaveText('探索東京經典景點');

    // The board: the days to go lead, then the dates
    await expect(page.getByTestId('trip-stat-lead')).toContainText('還有');
    await expect(leadFigure(page)).toHaveAttribute('value', '12');
    await expect(page.getByTestId('trip-stats')).toContainText('出發');
    await expect(page.getByTestId('trip-stats').locator('wego-flap').nth(1)).toHaveAttribute('value', localDay(12).shown);
    await expect(page.getByTestId('trip-stats').locator('wego-flap').nth(2)).toHaveAttribute('value', localDay(15).shown);

    // Nothing yet: each part says what it is for
    await expect(page.getByTestId('overview-todos-empty')).toBeVisible();
    await expect(page.getByTestId('overview-todos-open')).toHaveCount(0);
    await expect(page.getByTestId('overview-day')).toHaveCount(4);
    await expect(page.getByTestId('overview-days-empty')).toHaveText('4 天還沒排');
    await expect(page.getByTestId('overview-waiting')).toHaveCount(0);
    // None of the other phases' parts
    await expect(page.getByTestId('overview-now')).toHaveCount(0);
    await expect(page.getByTestId('overview-settle')).toHaveCount(0);

    // The way to the first todo: the todo page with its sheet open
    await page.getByTestId('trip-todos-empty-add').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/todos/new$`));
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
  });

  test('E2E-OV-002: the most pressing todos, the days, who has not joined', async ({ page }) => {
    await signIn(page);
    const tripId = await createTripThroughApi(page, { title: '東京行', startOffset: 12, endOffset: 15, baseCurrency: 'JPY' });
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '買旅遊平安險' });
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '預訂晴空塔門票', dueDate: localDay(8).iso });
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '換日圓', dueDate: localDay(-2).iso });
    await addStopThroughForm(page, tripId, { name: '淺草寺', date: localDay(12).iso, startTime: '11:30', durationMinutes: 90 });
    await addStopThroughForm(page, tripId, { name: '上野公園', date: localDay(12).iso, startTime: '15:00', durationMinutes: 120 });
    await addStopThroughForm(page, tripId, { name: '明治神宮', date: localDay(13).iso, startTime: '09:30' });
    await apiPost(page, `/api/trips/${tripId}/ghost-members`, { displayName: '阿哲' });
    await openOverview(page, tripId);

    // Todos: three open, the two with the nearest dates listed, the overdue one first
    await expect(page.getByTestId('overview-todos-open')).toHaveText('還有 3 項');
    const rows = page.getByTestId('trip-todo-row');
    await expect(rows).toHaveCount(2);
    await expect(rows.nth(0)).toContainText('換日圓');
    await expect(rows.nth(0)).toContainText('過期');
    await expect(rows.nth(0)).toContainText(localDay(-2).shown);
    await expect(rows.nth(1)).toContainText('預訂晴空塔門票');
    await expect(rows.nth(1)).not.toContainText('過期');
    await expect(page.getByTestId('overview-todos-empty')).toHaveCount(0);

    // Days: the stops of each, the empty ones marked
    const days = page.getByTestId('overview-day');
    await expect(days).toHaveCount(4);
    await expect(days.nth(0)).toContainText('第 1 天');
    await expect(days.nth(0)).toContainText(localDay(12).shown);
    await expect(days.nth(0)).toContainText('2 站');
    await expect(days.nth(1)).toContainText('1 站');
    await expect(days.nth(2)).toContainText('還沒排');
    await expect(days.nth(2)).toHaveAttribute('data-empty', 'true');
    await expect(days.nth(0)).not.toHaveAttribute('data-empty', 'true');
    await expect(page.getByTestId('overview-days-empty')).toHaveText('2 天還沒排');

    // The member who has a place in the trip and no account yet
    await expect(page.getByTestId('overview-waiting')).toContainText('1 位還沒加入');
    await expect(page.getByTestId('overview-waiting')).toContainText('阿哲');
    await expect(page.getByTestId('trip-members-link')).toHaveAccessibleName(/小明、阿哲/);
  });

  test('E2E-OV-003: every row leads to its page', async ({ page }) => {
    await signIn(page);
    const tripId = await createTripThroughApi(page, { title: '東京行', startOffset: 12, endOffset: 15 });
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '換日圓' });
    await apiPost(page, `/api/trips/${tripId}/ghost-members`, { displayName: '阿哲' });

    await openOverview(page, tripId);
    await page.getByTestId('trip-todo-row').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/todos$`));

    await openOverview(page, tripId);
    await page.getByTestId('trip-todos-all').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/todos$`));

    await openOverview(page, tripId);
    await page.getByTestId('overview-day').nth(2).click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/activities\\?day=3$`));

    await openOverview(page, tripId);
    await page.getByTestId('overview-waiting-all').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/members$`));
  });
});

test.describe('Trip overview: during the trip', () => {
  test('E2E-OV-004: the stop one is at, the next one, an expense, today\'s spending', async ({ page }) => {
    const me = await signIn(page);
    const tripId = await createTripThroughApi(page, { title: '台南三日小旅行', startOffset: -1, endOffset: 1, baseCurrency: 'TWD' });
    // A stop that began at midnight and lasts until the next one, which begins in the
    // day's last minute: whatever the time, one is "now" and the other "next"
    await addStopThroughForm(page, tripId, { name: '赤崁樓', date: localDay(0).iso, startTime: '00:00' });
    await addStopThroughForm(page, tripId, { name: '度小月擔仔麵', date: localDay(0).iso, startTime: '23:59', type: 'RESTAURANT' });
    await addStopThroughForm(page, tripId, { name: '安平古堡', date: localDay(1).iso, startTime: '10:00' });
    await addExpense(page, tripId, me, { description: '牛肉湯', amount: 360, currency: 'TWD', category: 'FOOD', dayOffset: 0 });
    await addExpense(page, tripId, me, { description: '虱目魚粥', amount: 140, currency: 'TWD', category: 'FOOD', dayOffset: 0 });
    await addExpense(page, tripId, me, { description: '高鐵', amount: 2700, currency: 'TWD', category: 'TRANSPORT', dayOffset: -1 });
    await openOverview(page, tripId);

    await expect(overview(page)).toHaveAttribute('data-phase', 'during');
    await expect(page.getByTestId('trip-phase')).toHaveText('旅途中');
    await expect(page.getByTestId('trip-stat-lead')).toContainText('今天');
    await expect(leadFigure(page)).toHaveAttribute('value', '2');

    const now = page.getByTestId('overview-stop-now');
    await expect(now).toContainText('現在');
    await expect(now).toContainText('赤崁樓');
    await expect(now).toContainText('00:00');
    const next = page.getByTestId('overview-stop-next');
    await expect(next).toContainText('下一站');
    await expect(next).toContainText('度小月擔仔麵');
    // No way between them: places typed into the form have no coordinates, so nothing was
    // worked out (what a leg says is checked in TripOverviewViewHelperTest)
    await expect(page.getByTestId('overview-leg')).toHaveCount(0);
    await expect(page.getByTestId('overview-stop-now').or(page.getByTestId('overview-stop-next'))).toHaveCount(2);
    await expect(overview(page)).not.toContainText('安平古堡');

    // Only today's expenses, in the trip's currency
    const spent = page.getByTestId('overview-spent');
    await expect(spent).toContainText('2 筆');
    await expect(spent).toContainText('NT$500');

    // None of the other phases' parts
    await expect(page.getByTestId('overview-todos')).toHaveCount(0);
    await expect(page.getByTestId('overview-settle')).toHaveCount(0);

    // Where the rows lead
    await now.click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/activities/[a-f0-9-]{36}$`));
    await openOverview(page, tripId);
    await page.getByTestId('overview-route').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/activities\\?day=2$`));
    await openOverview(page, tripId);
    await spent.click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/expenses$`));
    await openOverview(page, tripId);
    await page.getByTestId('overview-add-expense').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/expenses/create$`));
  });

  test('E2E-OV-005: nothing planned today: says so; the first and the last day are during the trip', async ({ page }) => {
    await signIn(page);
    const startsToday = await createTripThroughApi(page, { title: '今天出發', startOffset: 0, endOffset: 2 });
    const endsToday = await createTripThroughApi(page, { title: '今天回程', startOffset: -2, endOffset: 0 });

    await openOverview(page, startsToday);
    await expect(overview(page)).toHaveAttribute('data-phase', 'during');
    await expect(leadFigure(page)).toHaveAttribute('value', '1');
    await expect(page.getByTestId('overview-now')).toHaveAttribute('data-state', 'none');
    await expect(page.getByTestId('overview-now-note')).toHaveText('今天還沒有排行程。');
    await expect(page.getByTestId('overview-stop-now')).toHaveCount(0);
    await expect(page.getByTestId('overview-route')).toHaveAttribute('href', `/trips/${startsToday}/activities?day=1`);
    await expect(page.getByTestId('overview-spent')).toContainText('今天還沒有記');
    await expect(page.getByTestId('overview-spent')).toContainText('NT$0');
    await expect(page.getByTestId('overview-tickets')).toHaveCount(0);

    await openOverview(page, endsToday);
    await expect(overview(page)).toHaveAttribute('data-phase', 'during');
    await expect(leadFigure(page)).toHaveAttribute('value', '3');
  });
});

test.describe('Trip overview: after the trip', () => {
  test('E2E-OV-006: what is still owed, the totals, where the money went', async ({ page }) => {
    const me = await signIn(page);
    const tripId = await createTripThroughApi(page, { title: '京都賞楓', startOffset: -20, endOffset: -16, baseCurrency: 'JPY' });
    await apiPost(page, `/api/trips/${tripId}/ghost-members`, { displayName: '美香' });
    await addExpense(page, tripId, me, { description: '旅館三晚', amount: 90000, currency: 'JPY', category: 'ACCOMMODATION', dayOffset: -18 });
    await addExpense(page, tripId, me, { description: '懷石料理', amount: 24000, currency: 'JPY', category: 'FOOD', dayOffset: -18 });
    await addExpense(page, tripId, me, { description: '藥妝', amount: 300, currency: 'JPY', category: 'HEALTH', dayOffset: -17 });
    await openOverview(page, tripId);

    await expect(overview(page)).toHaveAttribute('data-phase', 'after');
    await expect(page.getByTestId('trip-phase')).toHaveText('回程後');
    await expect(page.getByTestId('trip-stat-lead')).toHaveCount(0);
    await expect(page.getByTestId('trip-stats')).toContainText('共');

    // 114,300 between two people: 美香 owes her half
    await expect(page.getByTestId('overview-settle-open')).toHaveText('還有 1 筆沒結清');
    const debt = page.getByTestId('overview-debt');
    await expect(debt).toHaveCount(1);
    await expect(debt).toContainText('美香 付給 小明');
    await expect(debt).toContainText('¥57,150');
    await expect(page.getByTestId('overview-total')).toContainText('¥114,300');
    await expect(page.getByTestId('overview-per-person')).toContainText('2 人');
    await expect(page.getByTestId('overview-per-person')).toContainText('¥57,150');

    // Largest first; the bar has one piece for each row of the list
    const shares = page.getByTestId('overview-share');
    await expect(shares).toHaveCount(3);
    await expect(shares.nth(0)).toContainText('住宿');
    await expect(shares.nth(0)).toContainText('¥90,000');
    await expect(shares.nth(0)).toContainText('79%');
    await expect(shares.nth(1)).toContainText('餐飲');
    await expect(shares.nth(2)).toContainText('健康');
    await expect(shares.nth(2)).toContainText('<1%');
    await expect(page.getByTestId('overview-shares').locator('svg.ui-stackbar rect')).toHaveCount(3);

    await expect(page.getByTestId('overview-now')).toHaveCount(0);
    await expect(page.getByTestId('overview-todos')).toHaveCount(0);

    await page.getByTestId('overview-settle-go').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/settlement$`));
    await openOverview(page, tripId);
    await page.getByTestId('trip-expenses-all').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/expenses$`));
  });

  test('E2E-OV-007: nothing recorded: nothing to settle', async ({ page }) => {
    await signIn(page);
    const tripId = await createTripThroughApi(page, { title: '去年的旅行', startOffset: -400, endOffset: -397 });
    await openOverview(page, tripId);

    await expect(overview(page)).toHaveAttribute('data-phase', 'after');
    await expect(page.getByTestId('overview-settle-none')).toBeVisible();
    await expect(page.getByTestId('overview-settle-go')).toHaveCount(0);
    await expect(page.getByTestId('overview-total')).toHaveCount(0);
    await expect(page.getByTestId('overview-shares')).toHaveCount(0);
    // More than a year ago: the year is in the label, the figure stays month and day
    const year = localDay(-400).iso.slice(0, 4);
    await expect(page.getByTestId('trip-stats')).toContainText(`${year} 年出發`);
    await expect(page.getByTestId('trip-stats').locator('wego-flap').first()).toHaveAttribute('value', localDay(-400).shown);
  });
});

test.describe('Trip overview: the page', () => {
  test('E2E-OV-008: the header: back to the trips, the members, the settings', async ({ page }) => {
    await signIn(page);
    const tripId = await createTripThroughApi(page, { title: '東京行', startOffset: 12, endOffset: 15 });

    await openOverview(page, tripId);
    await expect(page.getByTestId('nav-trip')).toBeVisible();
    await page.getByTestId('trip-members-link').click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/members$`));

    await openOverview(page, tripId);
    await expect(page.getByTestId('trip-edit')).toHaveAccessibleName('行程設定');
    await page.getByTestId('trip-edit').click();
    // The settings are a sheet over the overview (trip.spec.ts has what is in it)
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/edit$`));
    await expect(page.getByTestId('trip-form')).toBeVisible();
    await expect(page.getByTestId('trip-overview-page')).toBeVisible();

    await openOverview(page, tripId);
    await page.getByTestId('nav-back').click();
    await expect(page).toHaveURL(/\/trips$/);
  });

  test('E2E-OV-009: long text does not make the page scroll sideways', async ({ page }) => {
    await page.setViewportSize({ width: 360, height: 740 });
    await signIn(page);
    const tripId = await createTripThroughApi(page, {
      title: '二〇二七年春天全家一起去北海道看流冰順便泡溫泉吃螃蟹的十天九夜大旅行',
      description: 'Supercalifragilisticexpialidocious-and-an-address-without-any-spaces-https://example.com/a/very/long/path',
      startOffset: 120, endOffset: 129,
    });
    await apiPost(page, `/api/trips/${tripId}/todos`, {
      title: '預訂晴空塔門票，線上買比現場便宜，記得選傍晚的時段，這樣可以同時看到夕陽和夜景', dueDate: localDay(-1).iso,
    });
    await openOverview(page, tripId);

    const width = await page.evaluate(() => ({ page: document.documentElement.scrollWidth, window: window.innerWidth }));
    expect(width.page).toBeLessThanOrEqual(width.window);
    await expect(page.getByTestId('overview-day')).toHaveCount(10);
    // The date of the todo stays readable beside its long title
    await expect(page.getByTestId('trip-todo-row')).toContainText(localDay(-1).shown);
    await expect(page.getByTestId('trip-todo-row').locator('.ui-ov__line-end')).toBeInViewport();
  });

  // Found by the Bombadil campaign of 2026-12-27: it recorded expenses in a third currency
  test('E2E-OV-013: a day paid in four currencies does not make the page scroll sideways', async ({ page }) => {
    await page.setViewportSize({ width: 320, height: 740 });
    const me = await signIn(page);
    const tripId = await createTripThroughApi(page, { title: '東京五天', startOffset: -1, endOffset: 3, baseCurrency: 'JPY' });
    for (const [amount, currency] of [[24088, 'JPY'], [1200, 'TWD'], [58899, 'HKD'], [1234.5, 'USD']] as const) {
      await addExpense(page, tripId, me, { description: '花費', amount, currency, category: 'OTHER', dayOffset: 0 });
    }
    await openOverview(page, tripId);

    const spent = page.getByTestId('overview-spent');
    const sum = spent.locator('.ui-row__amount');
    await expect(sum).toHaveText('$1,234.50＋HK$58,899.00＋NT$1,200＋¥24,088');
    expect(await sideways(page)).toBe(0);
    expect(await linesOfEachAmount(sum)).toEqual([1, 1, 1, 1]);
    // The figure stays inside its row, and what it is a figure of is still said beside it
    const [row, figure] = [await spent.boundingBox(), await sum.boundingBox()];
    expect(figure!.x + figure!.width).toBeLessThanOrEqual(row!.x + row!.width);
    await expect(spent.locator('.ui-row__title')).toBeInViewport();
  });

  test('E2E-OV-010: no inline styles, no inline handlers', async ({ page }) => {
    await signIn(page);
    const tripId = await createTripThroughApi(page, { title: '東京行', startOffset: 12, endOffset: 15 });
    await openOverview(page, tripId);
    await page.waitForLoadState('networkidle');

    expect(await overview(page).locator('[onclick], [onchange], [onsubmit], script').count()).toBe(0);
    // As the server sends it: no inline styles, no inline handlers (scripts may set styles later)
    const html = await (await page.request.get(`/trips/${tripId}`)).text();
    expect(html).not.toMatch(/\sstyle="/);
    expect(html).not.toMatch(/\son[a-z]+="/);
  });
});

test.describe('Trip overview in the demo trip', () => {
  test('E2E-OV-011: a trip on its second day; links stay in the demo; a write asks to sign in', async ({ page }) => {
    const writes: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
    });
    await page.goto('/demo/trip');
    await appReady(page);

    // The product's own page, saying what it is
    await expect(page.locator('html')).toHaveAttribute('data-page', 'overview');
    await expect(page.getByTestId('demo-note')).toContainText('這是範例行程');
    await expect(overview(page)).toHaveAttribute('data-phase', 'during');
    await expect(page.getByTestId('trip-phase')).toHaveText('旅途中');
    await expect(leadFigure(page)).toHaveAttribute('value', '2');
    // The trip began yesterday and ends the day after tomorrow, whenever this runs
    await expect(page.getByTestId('trip-stats').locator('wego-flap').nth(2)).toHaveAttribute('value', localDay(2).shown);
    await expect(page.getByTestId('overview-spent')).toContainText('¥25,200');

    // Every link stays in the demo
    const hrefs = await page.locator('#main-content a[href], [data-testid="page-header"] a[href]')
      .evaluateAll((links) => links.map((link) => link.getAttribute('href') ?? ''));
    expect(hrefs.length).toBeGreaterThan(3);
    expect(hrefs.filter((href) => href !== '/' && !href.startsWith('/demo/'))).toEqual([]);

    // Recording an expense: the sign-in prompt, and nothing is sent
    await page.getByTestId('overview-add-expense').click();
    const prompt = page.getByTestId('confirm-dialog');
    await expect(prompt).toBeVisible();
    await expect(prompt).toContainText('登入之後就能編輯');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();
    await expect(page).toHaveURL(/\/demo\/trip$/);
    await expect(page.getByTestId('overview-add-expense')).toBeFocused();

    // The trip's settings likewise
    await page.getByTestId('trip-edit').click();
    await expect(prompt).toBeVisible();
    await page.getByTestId('confirm-dialog-cancel').click();
    expect(writes).toEqual([]);

    // Reading goes on: today's route in the demo
    await page.getByTestId('overview-route').click();
    await expect(page).toHaveURL(/\/demo\/trip\/activities\?day=2$/);
  });

  test('E2E-OV-012: the assistant opens', async ({ page }) => {
    await page.goto('/demo/trip');
    await appReady(page);

    // In the header, after the members and the settings (the assistant itself: chat.spec.ts)
    const toggle = page.getByTestId('page-header').getByTestId('chat-toggle');
    await expect(toggle).toBeVisible();
    await toggle.click();
    await expect(page.getByTestId('chat-panel').getByRole('dialog')).toBeVisible();
    await expect(page.getByTestId('chat-input')).toBeFocused();
  });
});
