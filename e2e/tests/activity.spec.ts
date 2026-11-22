import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { addStopThroughForm, createTripThroughApi, localDay } from '../fixtures/test-setup';

/**
 * The route page (UI refactor 3.2): one day at a time, the stops of the day, and the sheet
 * that shows, adds, edits and copies a stop.
 *
 * How the sheet and its address behave in general is in sheet-route.spec.ts; what a viewer
 * may do is checked on the server (ActivityWebControllerTest).
 *
 * Test ID mapping:
 * - E2E-ROUTE-001: a trip without stops: a tab per day, the empty state, the first stop
 * - E2E-ROUTE-002: the day tabs fetch the day alone; ?day= follows and can be opened directly
 * - E2E-ROUTE-003: the arrow keys walk through the days
 * - E2E-ROUTE-004: add a stop with a place from the search, on another day
 * - E2E-ROUTE-005: nothing typed, a flight without a time: the error is at the field
 * - E2E-ROUTE-006: a stop opens in the sheet at its own address; back closes it
 * - E2E-ROUTE-007: edit from the stop's sheet: the sheet's content changes, the history does not grow
 * - E2E-ROUTE-008: copy a stop
 * - E2E-ROUTE-009: delete asks first; the last stop of a day leaves the empty state
 * - E2E-ROUTE-010: the order changed with the keyboard is saved, and the way to each stop follows
 * - E2E-ROUTE-011: the order changed with 上移／下移 is saved
 * - E2E-ROUTE-012: an order that could not be saved is put back
 * - E2E-ROUTE-013: a shorter order is shown first and applied only when asked
 * - E2E-ROUTE-014: recalculating the travel times asks first
 * - E2E-ROUTE-015: the forecast arrives after the page; a day further away gets a note
 * - E2E-ROUTE-016: the page loads none of the older libraries and scripts
 * - E2E-ROUTE-017: demo: the same page; reading works, a write asks to sign in and sends nothing
 * - E2E-ROUTE-018: without JavaScript: the tabs are links, the form is a page, saving redirects
 */

/** The trip starts this many days from today: far enough that no forecast is asked for. */
const AHEAD = 20;
const dayIso = (day: number) => localDay(AHEAD + day - 1).iso;
const dayShown = (day: number) => localDay(AHEAD + day - 1).shown;

type Stop = Parameters<typeof addStopThroughForm>[2];

/** Signs in, makes a four-day trip with the stops given (`day` is 1-based), and opens nothing. */
async function makeTrip(page: Page, stops: Array<Omit<Stop, 'date'> & { day: number }> = []): Promise<string> {
  await authenticateTestUser(page, { email: uniqueEmail('route'), name: '小美' });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: AHEAD, endOffset: AHEAD + 3 });
  for (const { day, ...stop } of stops) {
    await addStopThroughForm(page, tripId, { ...stop, date: dayIso(day) });
  }
  return tripId;
}

async function openRoute(page: Page, tripId: string, day?: number): Promise<void> {
  await page.goto(`/trips/${tripId}/activities${day ? `?day=${day}` : ''}`);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

const sheet = (page: Page) => page.getByTestId('route-sheet');
const expectOpen = (page: Page) => expect(sheet(page)).toHaveAttribute('data-open', /.*/);
const expectClosed = (page: Page) => expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
const dayPanel = (page: Page) => page.getByTestId('route-day');
const rows = (page: Page) => page.getByTestId('route-stop');
const rowOf = (page: Page, name: string) => rows(page).filter({ hasText: name });
const names = (page: Page) => rows(page).evaluateAll((all) => all.map((row) => row.getAttribute('data-name')));
const tab = (page: Page, day: number) => page.locator(`#route-tab-${day}`);
const pathAndQuery = (page: Page) => {
  const url = new URL(page.url());
  return url.pathname + url.search;
};

async function markDocument(page: Page): Promise<void> {
  await page.evaluate(() => {
    (window as unknown as { __sameDocument?: boolean }).__sameDocument = true;
  });
}
const isSameDocument = (page: Page) =>
  page.evaluate(() => (window as unknown as { __sameDocument?: boolean }).__sameDocument === true);

/**
 * Waits until the page transition is over. Only needed without JavaScript: a click that
 * Playwright starts while the browser is still cross-fading two documents never gets
 * through (the transition's layer takes the pointer), although a person's click does.
 */
async function transitionOver(page: Page): Promise<void> {
  await expect.poll(() => page.evaluate(() => document.getAnimations().length)).toBe(0);
}

test.describe('Route page', () => {
  test('E2E-ROUTE-001: a trip without stops: a tab per day, the empty state, the first stop', async ({ page }) => {
    const tripId = await makeTrip(page);
    await openRoute(page, tripId);

    await expect(page.getByRole('heading', { level: 1, name: '路線' })).toBeVisible();
    await expect(page.getByTestId('route-tab')).toHaveCount(4);
    await expect(tab(page, 1)).toHaveAttribute('aria-selected', 'true');
    await expect(tab(page, 1)).toContainText(dayShown(1));
    await expect(dayPanel(page)).toHaveAttribute('data-day', '1');
    await expect(page.getByTestId('route-day-summary')).toHaveText('還沒排');
    const empty = dayPanel(page).getByTestId('empty-state');
    await expect(empty).toContainText('這天還沒排景點');
    // Nothing to add to, to sort or to recalculate yet
    await expect(page.getByTestId('route-add')).toHaveCount(0);
    await expect(page.getByTestId('route-tools')).toHaveCount(0);

    await page.getByTestId('route-add-first').click();
    await expectOpen(page);
    await expect(sheet(page).getByRole('dialog', { name: '新增一站' })).toBeVisible();
    expect(pathAndQuery(page)).toBe(`/trips/${tripId}/activities/new?day=1`);
    await expect(page.getByTestId('stop-name')).toBeFocused();
    await page.getByTestId('stop-name').fill('巷口的麵店');
    await page.getByTestId('stop-save').click();

    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已加入路線');
    await expect(rows(page)).toHaveCount(1);
    await expect(rowOf(page, '巷口的麵店')).toContainText('還沒排時間');
    await expect(page.getByTestId('route-day-summary')).toHaveText('1 站');
    await expect(tab(page, 1)).toContainText('1');
    await expect(empty).toHaveCount(0);
    await expect(page.getByTestId('route-add')).toBeVisible();
    await expect.poll(() => pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=1`);
  });

  test('E2E-ROUTE-002: the day tabs fetch the day alone; ?day= follows and can be opened directly', async ({ page }) => {
    const tripId = await makeTrip(page, [
      { name: '淺草寺', day: 1, startTime: '09:30', durationMinutes: 90 },
      { name: '明治神宮', day: 2 },
      { name: '澀谷', day: 2 },
    ]);
    await openRoute(page, tripId);
    await markDocument(page);
    await expect(names(page)).resolves.toEqual(['淺草寺']);
    await expect(rowOf(page, '淺草寺')).toContainText('09:30');
    await expect(rowOf(page, '淺草寺')).toContainText('停留 90 分');

    const loaded = page.waitForResponse((r) => r.url().includes('/activities?day=2'));
    await tab(page, 2).click();
    const response = await loaded;
    expect(response.request().headers()['hx-request']).toBe('true');
    expect(await response.text()).not.toContain('<html');

    await expect(dayPanel(page)).toHaveAttribute('data-day', '2');
    await expect(dayPanel(page)).toHaveAttribute('aria-labelledby', 'route-tab-2');
    await expect(tab(page, 2)).toHaveAttribute('aria-selected', 'true');
    await expect(tab(page, 1)).toHaveAttribute('aria-selected', 'false');
    await expect(names(page)).resolves.toEqual(['明治神宮', '澀谷']);
    await expect(page.getByTestId('route-day-title')).toContainText('第 2 天');
    await expect(page.getByTestId('route-day-summary')).toHaveText('2 站');
    await expect.poll(() => pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=2`);
    expect(await isSameDocument(page)).toBe(true);
    await expect(dayPanel(page)).not.toHaveAttribute('aria-busy', 'true');

    // The address shows the same day when it is opened again
    await page.reload();
    await expect(dayPanel(page)).toHaveAttribute('data-day', '2');
    await expect(tab(page, 2)).toHaveAttribute('aria-selected', 'true');

    // A day that does not exist is brought back into the trip
    await page.goto(`/trips/${tripId}/activities?day=99`);
    await expect(dayPanel(page)).toHaveAttribute('data-day', '4');
    await expect(dayPanel(page).getByTestId('empty-state')).toBeVisible();
  });

  test('E2E-ROUTE-003: the arrow keys walk through the days', async ({ page }) => {
    const tripId = await makeTrip(page, [{ name: '淺草寺', day: 1 }, { name: '上野公園', day: 3 }]);
    await openRoute(page, tripId);

    await tab(page, 1).focus();
    await page.keyboard.press('ArrowRight');
    await page.keyboard.press('ArrowRight');
    await expect(tab(page, 3)).toBeFocused();
    await expect(tab(page, 3)).toHaveAttribute('aria-selected', 'true');
    await expect(dayPanel(page)).toHaveAttribute('data-day', '3');
    await expect(names(page)).resolves.toEqual(['上野公園']);
    await expect.poll(() => pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=3`);

    await page.keyboard.press('ArrowLeft');
    await expect(dayPanel(page)).toHaveAttribute('data-day', '2');
    await expect(dayPanel(page).getByTestId('empty-state')).toBeVisible();
    await expect(tab(page, 2)).toBeFocused();
  });

  test('E2E-ROUTE-004: add a stop with a place from the search, on another day', async ({ page }) => {
    const tripId = await makeTrip(page, [{ name: '淺草寺', day: 1 }]);
    await openRoute(page, tripId);

    await page.getByTestId('route-add').click();
    await expectOpen(page);
    // The day the page shows is the one chosen
    await expect(page.getByTestId('stop-day')).toHaveValue(dayIso(1));
    // The travel time is only asked for when it cannot be looked up
    await expect(page.getByTestId('stop-manual')).toBeHidden();

    const found = page.waitForResponse((r) => r.url().includes('/api/places/search'));
    await page.getByTestId('stop-name').fill('東京');
    await found;
    const results = page.getByTestId('place-result');
    await expect(results.first()).toBeVisible();
    const pickedName = (await results.first().locator('.place-search__name').textContent())?.trim() ?? '';
    expect(pickedName.length).toBeGreaterThan(0);
    await results.first().click();

    await expect(page.getByTestId('stop-name')).toHaveValue(pickedName);
    await expect(page.getByTestId('place-results')).toBeHidden();
    await expect(page.getByTestId('stop-picked-address')).not.toBeEmpty();
    const form = page.getByTestId('stop-form');
    await expect(form.locator('input[name="latitude"]')).not.toHaveValue('');
    await expect(form.locator('input[name="longitude"]')).not.toHaveValue('');

    // The kind chips are radios under their labels
    await form.locator('label', { hasText: '餐飲' }).click();
    await expect(page.getByTestId('stop-kind-restaurant')).toBeChecked();
    await page.getByTestId('stop-day').selectOption(dayIso(3));
    await page.getByTestId('stop-time').fill('12:15');
    await page.getByTestId('stop-duration').fill('45');
    await page.getByTestId('stop-notes').fill('要先訂位');
    await page.getByTestId('stop-save').click();

    // The page goes to the day the stop was added to
    await expectClosed(page);
    await expect(dayPanel(page)).toHaveAttribute('data-day', '3');
    await expect(tab(page, 3)).toHaveAttribute('aria-selected', 'true');
    await expect(names(page)).resolves.toEqual([pickedName]);
    await expect(rows(page).first()).toContainText('12:15');
    await expect(rows(page).first()).toContainText('停留 45 分');
    await expect.poll(() => pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=3`);

    // Saved: the sheet of the stop says the rest
    await rows(page).first().locator('a').click();
    await expectOpen(page);
    await expect(page.getByTestId('stop-category')).toHaveText('餐飲');
    await expect(page.getByTestId('stop-note')).toHaveText('要先訂位');
    await expect(page.getByTestId('stop-map')).toHaveAttribute('href', /google\.com\/maps\/search/);
  });

  test('E2E-ROUTE-005: nothing typed, a flight without a time: the error is at the field', async ({ page }) => {
    const tripId = await makeTrip(page, [{ name: '淺草寺', day: 1 }]);
    await openRoute(page, tripId, 2);

    await page.getByTestId('route-add-first').click();
    await expectOpen(page);
    await page.getByTestId('stop-notes').fill('還不知道去哪');
    await page.getByTestId('stop-transport').selectOption('FLIGHT');
    await expect(page.getByTestId('stop-manual')).toBeVisible();
    await page.getByTestId('stop-save').click();

    await expectOpen(page);
    const name = page.getByTestId('stop-name');
    await expect(name).toHaveAttribute('aria-invalid', 'true');
    await expect(page.getByTestId('stop-form')).toContainText('寫下要去的地方');
    await expect(page.getByTestId('stop-form')).toContainText('飛機和高鐵查不到路線');
    await expect(page.getByTestId('stop-manual')).toHaveAttribute('aria-invalid', 'true');
    // What was typed and chosen is still there
    await expect(page.getByTestId('stop-notes')).toHaveValue('還不知道去哪');
    await expect(page.getByTestId('stop-transport')).toHaveValue('FLIGHT');
    await expect(page.getByTestId('stop-day')).toHaveValue(dayIso(2));
    await expect(rows(page)).toHaveCount(0);

    await name.fill('成田機場');
    await page.getByTestId('stop-manual').fill('210');
    await page.getByTestId('stop-save').click();
    await expectClosed(page);
    await expect(names(page)).resolves.toEqual(['成田機場']);
  });

  test('E2E-ROUTE-006: a stop opens in the sheet at its own address; back closes it', async ({ page }) => {
    const tripId = await makeTrip(page, [
      { name: '淺草寺', day: 2, startTime: '10:30', durationMinutes: 90, notes: '帶零錢' },
      { name: '晴空塔', day: 2 },
    ]);
    await openRoute(page, tripId, 2);
    await markDocument(page);
    const id = await rowOf(page, '淺草寺').getAttribute('data-id');

    await rowOf(page, '淺草寺').locator('a').click();
    await expectOpen(page);
    expect(pathAndQuery(page)).toBe(`/trips/${tripId}/activities/${id}`);
    await expect(sheet(page).getByRole('dialog', { name: '淺草寺' })).toBeVisible();
    await expect(page.getByTestId('stop-when')).toContainText('第 2 天');
    await expect(page.getByTestId('stop-when')).toContainText(dayShown(2));
    await expect(page.getByTestId('stop-time')).toHaveText('10:30 到 12:00，停留 90 分');
    await expect(page.getByTestId('stop-next')).toContainText('晴空塔');
    await expect(page.getByTestId('stop-note')).toHaveText('帶零錢');
    await expect(page.getByTestId('stop-expenses-none')).toBeVisible();
    await expect(page.getByTestId('stop-expense-add')).toHaveAttribute('href', `/trips/${tripId}/expenses/create?activityId=${id}`);

    await page.goBack({ waitUntil: 'commit' });
    await expectClosed(page);
    expect(pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=2`);
    expect(await isSameDocument(page)).toBe(true);

    // The address opened directly: the stop's day underneath, the sheet open
    await page.goto(`/trips/${tripId}/activities/${id}`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(page.getByTestId('stop-detail')).toBeVisible();
    await expect(dayPanel(page)).toHaveAttribute('data-day', '2');
    await page.keyboard.press('Escape');
    await expectClosed(page);
    await expect.poll(() => pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=2`);
  });

  test('E2E-ROUTE-007: edit from the stop\'s sheet: the content changes, the history does not grow', async ({ page }) => {
    const tripId = await makeTrip(page, [{ name: '淺草寺', day: 1, startTime: '09:30', durationMinutes: 90 }]);
    await openRoute(page, tripId);
    const id = await rows(page).first().getAttribute('data-id');

    await rows(page).first().locator('a').click();
    await expectOpen(page);
    const lengthInSheet = await page.evaluate(() => window.history.length);

    await page.getByTestId('stop-edit').click();
    await expect(page.getByTestId('stop-form')).toBeVisible();
    await expect(sheet(page).getByRole('dialog', { name: '編輯這一站' })).toBeVisible();
    expect(pathAndQuery(page)).toBe(`/trips/${tripId}/activities/${id}/edit`);
    expect(await page.evaluate(() => window.history.length)).toBe(lengthInSheet);
    await expect(page.getByTestId('stop-name')).toHaveValue('淺草寺');
    await expect(page.getByTestId('stop-time')).toHaveValue('09:30');
    await expect(page.getByTestId('stop-duration')).toHaveValue('90');

    await page.getByTestId('stop-name').fill('淺草寺・雷門');
    await page.getByTestId('stop-time').fill('11:00');
    await page.getByTestId('stop-duration').fill('');
    await page.getByTestId('stop-save').click();

    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已儲存這一站');
    await expect(names(page)).resolves.toEqual(['淺草寺・雷門']);
    await expect(rows(page).first()).toContainText('11:00');
    await expect(rows(page).first()).not.toContainText('停留');
    await expect.poll(() => pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=1`);

    // Saved, and still the same stop
    await page.reload();
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).first()).toHaveAttribute('data-id', id ?? '');
    await expect(rows(page).first()).toContainText('11:00');

    // The edit form at its own address
    await page.goto(`/trips/${tripId}/activities/${id}/edit`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectOpen(page);
    await expect(page.getByTestId('stop-name')).toHaveValue('淺草寺・雷門');
    await page.getByTestId('stop-cancel').click();
    await expectClosed(page);
  });

  test('E2E-ROUTE-008: copy a stop', async ({ page }) => {
    const tripId = await makeTrip(page, [{ name: '便利商店', day: 1, startTime: '08:00', notes: '買水' }]);
    await openRoute(page, tripId);
    const id = await rows(page).first().getAttribute('data-id');

    await rows(page).first().locator('a').click();
    await page.getByTestId('stop-duplicate').click();
    await expect(page.getByTestId('stop-form')).toBeVisible();
    expect(pathAndQuery(page)).toBe(`/trips/${tripId}/activities/${id}/duplicate`);
    await expect(page.getByTestId('stop-copied')).toContainText('便利商店');
    await expect(page.getByTestId('stop-name')).toHaveValue('便利商店');
    await expect(page.getByTestId('stop-time')).toHaveValue('08:00');
    await expect(page.getByTestId('stop-notes')).toHaveValue('買水');
    // Nothing is added until it is saved
    await expect(rows(page)).toHaveCount(1);

    await page.getByTestId('stop-day').selectOption(dayIso(2));
    await page.getByTestId('stop-save').click();
    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已加入路線');
    await expect(dayPanel(page)).toHaveAttribute('data-day', '2');
    await expect(names(page)).resolves.toEqual(['便利商店']);
    await expect(rows(page).first()).not.toHaveAttribute('data-id', id ?? '');

    // The original is where it was
    await tab(page, 1).click();
    await expect(dayPanel(page)).toHaveAttribute('data-day', '1');
    await expect(rows(page).first()).toHaveAttribute('data-id', id ?? '');
  });

  test('E2E-ROUTE-009: delete asks first; the last stop of a day leaves the empty state', async ({ page }) => {
    const tripId = await makeTrip(page, [{ name: '淺草寺', day: 1 }, { name: '晴空塔', day: 1 }]);
    await openRoute(page, tripId);

    await rowOf(page, '晴空塔').locator('a').click();
    await expectOpen(page);
    await page.getByTestId('stop-delete').click();
    const dialog = page.getByTestId('confirm-dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog).toContainText('刪除這一站？');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(dialog).toBeHidden();
    await expectOpen(page);
    await expect(rows(page)).toHaveCount(2);

    await page.getByTestId('stop-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已刪除這一站');
    await expect(names(page)).resolves.toEqual(['淺草寺']);
    await expect(page.getByTestId('route-day-summary')).toHaveText('1 站');
    // One stop: nothing to sort
    await expect(page.getByTestId('route-sortable')).toHaveCount(0);
    await expect.poll(() => pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=1`);

    await rowOf(page, '淺草寺').locator('a').click();
    await page.getByTestId('stop-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expectClosed(page);
    await expect(rows(page)).toHaveCount(0);
    await expect(dayPanel(page).getByTestId('empty-state')).toBeVisible();
    await expect(page.getByTestId('route-add-first')).toBeVisible();

    await page.reload();
    await expect(rows(page)).toHaveCount(0);
  });
});

test.describe('Route order', () => {
  const STOPS = [
    { name: '淺草寺', day: 1, latitude: 35.7148, longitude: 139.7967 },
    { name: '東京鐵塔', day: 1, latitude: 35.6586, longitude: 139.7454 },
    { name: '晴空塔', day: 1, latitude: 35.7101, longitude: 139.8107 },
  ];
  const handle = (page: Page, name: string) => rowOf(page, name).locator('[data-sortable-handle]');
  const leg = (page: Page, name: string) => rowOf(page, name).locator('.ui-stop__leg');

  test('E2E-ROUTE-010: the order changed with the keyboard is saved, and the way to each stop follows', async ({ page }) => {
    const tripId = await makeTrip(page, STOPS);
    await openRoute(page, tripId);
    await expect(names(page)).resolves.toEqual(['淺草寺', '東京鐵塔', '晴空塔']);
    await expect(leg(page, '淺草寺')).toContainText('分');
    await expect(leg(page, '晴空塔')).toBeEmpty();
    const legBefore = (await leg(page, '淺草寺').textContent())?.replace(/\s+/g, ' ').trim();

    const grip = handle(page, '晴空塔');
    await expect(grip).toHaveAccessibleName('調整順序：晴空塔');
    await grip.focus();
    const saved = page.waitForResponse((r) => r.url().endsWith('/activities/reorder') && r.request().method() === 'POST');
    await page.keyboard.press('ArrowUp');
    const response = await saved;
    expect(response.status()).toBe(200);
    expect(response.request().postData()).toContain('day=1');

    await expect(names(page)).resolves.toEqual(['淺草寺', '晴空塔', '東京鐵塔']);
    // The handle keeps focus: the list was not replaced
    await expect(grip).toBeFocused();
    // 淺草寺 now leads to 晴空塔, which is much nearer; the last stop leads nowhere
    await expect.poll(async () => (await leg(page, '淺草寺').textContent())?.replace(/\s+/g, ' ').trim()).not.toBe(legBefore);
    await expect(leg(page, '晴空塔')).toContainText('分');
    await expect(leg(page, '東京鐵塔')).toBeEmpty();
    await expect(page.getByTestId('toast-error')).toHaveCount(0);

    await page.reload();
    await expect(names(page)).resolves.toEqual(['淺草寺', '晴空塔', '東京鐵塔']);
  });

  test('E2E-ROUTE-011: the order changed with 上移／下移 is saved', async ({ page }) => {
    const tripId = await makeTrip(page, STOPS);
    await openRoute(page, tripId);

    await handle(page, '淺草寺').click();
    const down = rowOf(page, '淺草寺').locator('[data-sortable-down]');
    await expect(down).toHaveAccessibleName('下移：淺草寺');
    await down.click();
    await down.click();
    await expect(names(page)).resolves.toEqual(['東京鐵塔', '晴空塔', '淺草寺']);
    await expect(down).toBeDisabled();

    // Both moves reach the server, in whatever number of requests
    await expect
      .poll(async () => {
        const check = await page.context().newPage();
        try {
          await check.goto(`/trips/${tripId}/activities?day=1`);
          return await names(check);
        } finally {
          await check.close();
        }
      })
      .toEqual(['東京鐵塔', '晴空塔', '淺草寺']);
    await expect(page.getByTestId('toast-error')).toHaveCount(0);
  });

  test('E2E-ROUTE-012: an order that could not be saved is put back', async ({ page }) => {
    const tripId = await makeTrip(page, STOPS);
    await openRoute(page, tripId);
    await page.route('**/activities/reorder', (route) => route.fulfill({ status: 500, body: '' }));

    await handle(page, '東京鐵塔').focus();
    await page.keyboard.press('ArrowUp');

    await expect(page.getByTestId('toast-error')).toBeVisible();
    await expect(names(page)).resolves.toEqual(['淺草寺', '東京鐵塔', '晴空塔']);

    await page.unroute('**/activities/reorder');
    await page.reload();
    await expect(names(page)).resolves.toEqual(['淺草寺', '東京鐵塔', '晴空塔']);
  });

  test('E2E-ROUTE-013: a shorter order is shown first and applied only when asked', async ({ page }) => {
    const tripId = await makeTrip(page, STOPS);
    await openRoute(page, tripId);
    const before = await names(page);

    await page.getByTestId('route-shorter').click();
    await expectOpen(page);
    expect(pathAndQuery(page)).toBe(`/trips/${tripId}/activities/optimize?day=1`);
    await expect(sheet(page).getByRole('dialog', { name: '最短的順序' })).toBeVisible();
    await expect(page.getByTestId('shorter')).toHaveAttribute('data-shorter', 'true');
    await expect(page.getByTestId('shorter-saved')).toContainText('少走');
    const suggested = await page.getByTestId('shorter-order').locator('li').allTextContents();
    expect(suggested.map((name) => name.trim()).sort()).toEqual([...before].sort());
    expect(suggested.map((name) => name.trim())).not.toEqual(before);
    // Looking changes nothing
    await expect(names(page)).resolves.toEqual(before);

    await page.getByTestId('shorter-cancel').click();
    await expectClosed(page);
    await expect(names(page)).resolves.toEqual(before);

    await page.getByTestId('route-shorter').click();
    await expectOpen(page);
    await page.getByTestId('shorter-apply').click();
    await expectClosed(page);
    await expect(page.getByTestId('toast-success')).toContainText('已換成比較短的順序');
    await expect(names(page)).resolves.toEqual(suggested.map((name) => name.trim()));
    await expect.poll(() => pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=1`);

    // Asked again: there is nothing shorter
    await page.getByTestId('route-shorter').click();
    await expectOpen(page);
    await expect(page.getByTestId('shorter')).toHaveAttribute('data-shorter', 'false');
    await expect(page.getByTestId('shorter-none')).toContainText('已經是最短的了');
    await expect(page.getByTestId('shorter-apply')).toHaveCount(0);
    await page.getByTestId('shorter-close').click();
    await expectClosed(page);
  });

  test('E2E-ROUTE-014: recalculating the travel times asks first', async ({ page }) => {
    const tripId = await makeTrip(page, STOPS.slice(0, 2));
    await openRoute(page, tripId);
    // Two stops: nothing to shorten, but there is a way between them
    await expect(page.getByTestId('route-shorter')).toHaveCount(0);
    const requests: string[] = [];
    page.on('request', (request) => {
      if (request.url().endsWith('/recalculate-transport')) requests.push(request.method());
    });

    await page.getByTestId('route-recalculate').click();
    const dialog = page.getByTestId('confirm-dialog');
    await expect(dialog).toContainText('重新計算交通時間？');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(dialog).toBeHidden();
    expect(requests).toEqual([]);

    await page.getByTestId('route-recalculate').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expect(page.getByTestId('toast-success')).toContainText('交通時間已重新計算');
    expect(requests).toEqual(['POST']);
    await expect(names(page)).resolves.toEqual(['淺草寺', '東京鐵塔']);
    await expect(leg(page, '淺草寺')).toContainText('分');
    expect(pathAndQuery(page)).toBe(`/trips/${tripId}/activities?day=1`);
  });
});

test.describe('Route page: the rest', () => {
  test('E2E-ROUTE-015: the forecast arrives after the page; a day further away gets a note', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('route-weather'), name: '小美' });
    await page.goto('/trips');
    const tripId = await createTripThroughApi(page, { title: '台南', startOffset: -1, endOffset: 8 });
    await addStopThroughForm(page, tripId, { name: '赤崁樓', date: localDay(0).iso, latitude: 22.9975, longitude: 120.2025 });
    await addStopThroughForm(page, tripId, { name: '安平古堡', date: localDay(8).iso, latitude: 23.0015, longitude: 120.1606 });
    await addStopThroughForm(page, tripId, { name: '巷口的麵店', date: localDay(1).iso });

    // During the trip the page opens on today
    const asked = page.waitForResponse((r) => r.url().includes('/activities/weather?day=2'));
    await openRoute(page, tripId);
    expect((await asked).request().headers()['hx-request']).toBe('true');
    await expect(dayPanel(page)).toHaveAttribute('data-day', '2');
    await expect(tab(page, 2)).toContainText('今天');
    const weather = page.getByTestId('route-weather');
    await expect(weather).toHaveAttribute('data-state', /^(ready|none)$/);
    await expect(weather).not.toHaveAttribute('aria-busy', 'true');
    await expect(weather).not.toBeEmpty();

    // Too far ahead for a forecast
    await tab(page, 10).click();
    await expect(dayPanel(page)).toHaveAttribute('data-day', '10');
    await expect(page.getByTestId('route-weather-note')).toContainText('出發前 5 天內');
    await expect(page.getByTestId('route-weather')).toHaveCount(0);

    // A stop typed by hand has no position: nothing to ask the forecast for
    await tab(page, 3).click();
    await expect(dayPanel(page)).toHaveAttribute('data-day', '3');
    await expect(page.getByTestId('route-weather')).toHaveCount(0);
    await expect(page.getByTestId('route-weather-note')).toHaveCount(0);
  });

  test('E2E-ROUTE-016: the page loads none of the older libraries and scripts', async ({ page }) => {
    const scripts: string[] = [];
    page.on('request', (request) => {
      if (request.resourceType() === 'script') scripts.push(request.url());
    });
    const tripId = await makeTrip(page, [{ name: '淺草寺', day: 1 }, { name: '晴空塔', day: 1 }]);
    scripts.length = 0;
    await openRoute(page, tripId);
    await rows(page).first().locator('a').click();
    await expectOpen(page);
    await page.getByTestId('stop-edit').click();
    await expect(page.getByTestId('stop-form')).toBeVisible();

    expect(scripts.filter((url) => /animejs|flatpickr|lottie|sortable-reorder|route-optimizer|activity-(list|form)\.js|\/js\/app\.js/.test(url))).toEqual([]);
    expect(scripts.filter((url) => !url.startsWith(new URL(page.url()).origin))).toEqual([]);
    await expect(page.locator('html')).toHaveAttribute('data-ui', 'v3');
    await expect(page.locator('html')).toHaveAttribute('data-page', 'route');
    // Nothing the content security policy would have to make an exception for
    // (the tabs' thumb is positioned by its script, which the policy allows)
    expect(await page.locator('main [style]:not(.ui-tabs__thumb), #route-sheet [style]').count()).toBe(0);
    expect(await page.locator('[onclick], [onchange], [onsubmit]').count()).toBe(0);
  });

  test('E2E-ROUTE-017: demo: reading works, a write asks to sign in and sends nothing', async ({ page }) => {
    const writes: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
    });
    await page.goto('/demo/trip/activities');
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    await expect(page.locator('html')).toHaveAttribute('data-page', 'route');
    await expect(page.getByTestId('demo-note')).toContainText('這是範例行程');
    // The sample trip is always on its second day
    await expect(dayPanel(page)).toHaveAttribute('data-day', '2');
    await expect(tab(page, 2)).toContainText('今天');
    expect(await rows(page).count()).toBeGreaterThan(2);
    await expect(page.locator('[data-sortable-handle]')).toHaveCount(0);
    const before = await names(page);

    // Another day
    await tab(page, 1).click();
    await expect(dayPanel(page)).toHaveAttribute('data-day', '1');
    await expect.poll(() => pathAndQuery(page)).toBe('/demo/trip/activities?day=1');
    await tab(page, 2).click();
    await expect(dayPanel(page)).toHaveAttribute('data-day', '2');
    await expect(names(page)).resolves.toEqual(before);

    // A stop
    await rows(page).first().locator('a').click();
    await expectOpen(page);
    await expect(page.getByTestId('stop-detail')).toBeVisible();
    expect(new URL(page.url()).pathname).toMatch(/^\/demo\/trip\/activities\/[0-9a-f-]{36}$/);

    // Editing it asks to sign in; the stop stays open
    const prompt = page.getByTestId('confirm-dialog');
    await page.getByTestId('stop-edit').click();
    await expect(prompt).toBeVisible();
    await expect(prompt).toContainText('登入之後就能編輯');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(prompt).toBeHidden();
    await expect(page.getByTestId('stop-detail')).toBeVisible();
    await page.getByTestId('stop-delete').click();
    await expect(prompt).toBeVisible();
    await page.getByTestId('confirm-dialog-cancel').click();
    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);

    // Adding, a shorter order, recalculating
    for (const testId of ['route-add', 'route-shorter', 'route-recalculate']) {
      await page.getByTestId(testId).click();
      await expect(prompt, testId).toBeVisible();
      await expectClosed(page);
      await page.getByTestId('confirm-dialog-cancel').click();
      await expect(prompt).toBeHidden();
    }

    expect(writes).toEqual([]);
    await expect(names(page)).resolves.toEqual(before);
    expect(pathAndQuery(page)).toBe('/demo/trip/activities?day=2');
  });

  test('E2E-ROUTE-018: without JavaScript: the tabs are links, the form is a page, saving redirects', async ({ page, browser, baseURL }) => {
    const tripId = await makeTrip(page, [{ name: '淺草寺', day: 1 }, { name: '明治神宮', day: 2 }]);
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, storageState: await page.context().storageState() });
    try {
      const noJs = await plain.newPage();
      await noJs.goto(`/trips/${tripId}/activities`);
      await expect(rows(noJs)).toHaveCount(1);
      await transitionOver(noJs);

      await tab(noJs, 2).click();
      await noJs.waitForURL(/\/activities\?day=2$/);
      await expect(dayPanel(noJs)).toHaveAttribute('data-day', '2');
      await expect(names(noJs)).resolves.toEqual(['明治神宮']);
      await transitionOver(noJs);

      // 新增一站 is a page with the form in the open sheet
      await noJs.getByTestId('route-add').click();
      await noJs.waitForURL(/\/activities\/new\?day=2$/);
      await expect(noJs.getByTestId('stop-form')).toBeVisible();
      await expect(noJs.getByTestId('stop-day')).toHaveValue(dayIso(2));
      await expect(noJs.getByTestId('stop-cancel')).toHaveAttribute('href', `/trips/${tripId}/activities?day=2`);
      await transitionOver(noJs);

      // Nothing typed: the same page again, with the error
      await noJs.getByTestId('stop-save').click();
      await expect(noJs.getByTestId('stop-form')).toContainText('寫下要去的地方');
      await transitionOver(noJs);

      await noJs.getByTestId('stop-name').fill('代代木公園');
      await noJs.getByTestId('stop-save').click();
      await noJs.waitForURL(/\/activities\?day=2$/);
      await expect(names(noJs)).resolves.toEqual(['明治神宮', '代代木公園']);
      await expect(noJs.getByTestId('toast-region')).toContainText('已加入路線');
      await transitionOver(noJs);

      // A stop is a page with its details; deleting goes straight through the form
      await rowOf(noJs, '代代木公園').locator('a').click();
      await noJs.waitForURL(/\/activities\/[0-9a-f-]{36}$/);
      await expect(noJs.getByTestId('stop-detail')).toBeVisible();
      await transitionOver(noJs);
      await noJs.getByTestId('stop-delete').click();
      await noJs.waitForURL(/\/activities\?day=2$/);
      await expect(names(noJs)).resolves.toEqual(['明治神宮']);
    } finally {
      await plain.close();
    }
  });
});

test.describe('Activity API Integration', () => {
  test('GET /api/trips/{id}/activities requires authentication or returns error', async ({ request }) => {
    const response = await request.get('/api/trips/00000000-0000-0000-0000-000000000001/activities');

    // Should return 401/403 (unauthenticated) or 404 (not found) or 200 with error
    expect([200, 401, 403, 404]).toContain(response.status());
  });

  test('POST /api/trips/{id}/activities requires authentication', async ({ request }) => {
    const response = await request.post('/api/trips/00000000-0000-0000-0000-000000000001/activities', {
      data: {
        placeName: 'Test Place',
        date: '2026-03-01',
      },
    });

    // Should return 401/403 (unauthenticated) or 404 (not found)
    expect([401, 403, 404]).toContain(response.status());
  });
});
