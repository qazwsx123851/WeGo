import type { BrowserContext, Page, Route } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { test, expect, listenLive, toolMayBeRefused } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import {
  apiDelete,
  addStopThroughForm,
  createTestTodo,
  createTripThroughApi,
  joinTrip,
  localDay,
  type Companion,
} from '../fixtures/test-setup';

/**
 * Other people's changes on an open page (UI refactor 4.2, ADR-008): two people, each in
 * a browser of their own, on the same trip.
 *
 * Everywhere else in the suite a page's request to listen is answered "nothing here"
 * (fixtures/test.ts): an open connection keeps a page from ever being network-idle. Here
 * both contexts listen (`listenLive`).
 *
 * Who is told, who is not, and the answers that end the listening are checked on the
 * server (TripEventHubTest, TripEventsControllerTest, LiveUpdatesIntegrationTest); with
 * the feature turned off no page is told to listen (LiveUpdatesAdviceTest).
 *
 * Test ID mapping:
 * - E2E-LIVE-001: one adds a todo; the other's list follows, keeps its filter, and says who
 * - E2E-LIVE-002: a sheet open over the page: the page waits, what was typed stays, and it follows once the sheet is closed
 * - E2E-LIVE-003: a change of one's own is not fetched again, and nothing is said about it
 * - E2E-LIVE-004: the route page: a stop added by the other shows in the day and on the map
 * - E2E-LIVE-005: a page that was not listening catches up when it connects again
 * - E2E-LIVE-006: in the middle of sorting: the page says someone changed it and waits for 更新
 * - E2E-LIVE-007: taken off the trip: the page says it may be out of date and stops listening
 * - E2E-LIVE-008: a panel standing beside the page (from 1280px): the page follows at once, the panel and what was typed stay
 */

const listening = (page: Page) => expect(page.locator('html')).toHaveAttribute('data-live', 'open');
const sheet = (page: Page) => page.getByTestId('route-sheet');
const todo = (page: Page, title: string) => page.getByTestId('todo-row').filter({ hasText: title });
const said = (page: Page) => page.getByTestId('toast-info').getByTestId('toast-title');

async function open(page: Page, path: string): Promise<void> {
  await page.goto(path);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

/** Counts what a page fetches again because someone else changed it. */
function countRefreshes(context: BrowserContext): { count: () => number } {
  let refreshes = 0;
  context.on('request', (request) => {
    if (request.headers()['x-wego-refresh']) refreshes += 1;
  });
  return { count: () => refreshes };
}

test.describe('Live updates', () => {
  let tripId: string;
  let mika: Companion;

  /** 小明 owns the trip (the test's own page); 美香 joins it in a browser of her own. */
  test.beforeEach(async ({ page, context, browser }) => {
    await listenLive(context);
    await authenticateTestUser(page, { email: uniqueEmail('live'), name: '小明' });
    await page.goto('/trips');
    tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: 10, endOffset: 13 });
    mika = await joinTrip(browser, page, tripId, { name: '美香' });
    await listenLive(mika.context);
  });

  test.afterEach(async () => {
    await mika?.context.close();
  });

  test('E2E-LIVE-001: one adds a todo; the other\'s list follows, keeps its filter, and says who', async ({ page }) => {
    await createTestTodo(page, tripId, '換日圓');
    await open(mika.page, `/trips/${tripId}/todos`);
    await mika.page.getByTestId('todo-filter-pending').click();
    await expect(mika.page.getByTestId('todo-filter-pending')).toHaveAttribute('aria-selected', 'true');
    await listening(mika.page);
    await open(page, `/trips/${tripId}/todos`);
    await listening(page);

    await page.getByTestId('todo-add').click();
    await page.getByTestId('todo-title').fill('買旅遊平安險');
    await page.getByTestId('todo-save').click();
    await expect(todo(page, '買旅遊平安險')).toBeVisible();

    // No reload: the same document, the tab it had chosen, and the counter with it
    await expect(todo(mika.page, '買旅遊平安險')).toBeVisible();
    await expect(mika.page.getByTestId('todo-filter-pending')).toHaveAttribute('aria-selected', 'true');
    await expect(mika.page.getByTestId('todo-progress-count')).toHaveText('0/2');
    await expect(said(mika.page)).toHaveText('小明剛改了待辦');
  });

  test('E2E-LIVE-002: a sheet open over the page: the page waits, what was typed stays, and it follows once the sheet is closed', async ({ page }) => {
    // Narrower than 1280px the sheet lies over the page (on a phone, from the bottom)
    if ((mika.page.viewportSize()?.width ?? 0) >= 1280) await mika.page.setViewportSize({ width: 1100, height: 800 });
    await createTestTodo(page, tripId, '換日圓');
    await open(mika.page, `/trips/${tripId}/todos`);
    await listening(mika.page);
    const refreshes = countRefreshes(mika.context);
    await mika.page.getByTestId('todo-add').click();
    await expect(sheet(mika.page)).toHaveAttribute('data-open', /.*/);
    await mika.page.getByTestId('todo-title').fill('訂餐廳');

    await open(page, `/trips/${tripId}/todos`);
    await createTestTodo(page, tripId, '買旅遊平安險');

    // Long enough for the page to have fetched, had it not been waiting
    await mika.page.waitForTimeout(1500);
    expect(refreshes.count()).toBe(0);
    await expect(todo(mika.page, '買旅遊平安險')).toHaveCount(0);
    await expect(mika.page.getByTestId('todo-title')).toHaveValue('訂餐廳');
    await expect(mika.page.getByTestId('live-note')).toHaveCount(0);

    await mika.page.keyboard.press('Escape');
    // What was typed is asked about before it is thrown away
    const discard = mika.page.getByTestId('confirm-ok');
    if (await discard.isVisible().catch(() => false)) await discard.click();
    await expect(sheet(mika.page)).not.toHaveAttribute('data-open', /.*/);

    await expect(todo(mika.page, '買旅遊平安險')).toBeVisible();
    await expect(said(mika.page)).toHaveText('小明剛改了待辦');
  });

  test('E2E-LIVE-003: a change of one\'s own is not fetched again, and nothing is said about it', async ({ page, context }) => {
    await open(page, `/trips/${tripId}/todos`);
    await listening(page);
    await open(mika.page, `/trips/${tripId}/todos`);
    await listening(mika.page);
    const mine = countRefreshes(context);

    await page.getByTestId('todo-add-first').click();
    await page.getByTestId('todo-title').fill('換日圓');
    await page.getByTestId('todo-save').click();
    await expect(todo(page, '換日圓')).toBeVisible();

    // The other page has followed, so the news has been sent to everyone it goes to
    await expect(todo(mika.page, '換日圓')).toBeVisible();
    await page.waitForTimeout(800);
    expect(mine.count()).toBe(0);
    await expect(said(page)).toHaveCount(0);

    // Ticking is a request of the page's own kind too
    await todo(page, '換日圓').getByTestId('todo-toggle').click();
    await expect(mika.page.getByTestId('todo-progress-count')).toHaveText('1/1');
    await page.waitForTimeout(800);
    expect(mine.count()).toBe(0);
  });

  test('E2E-LIVE-004: the route page: a stop added by the other shows in the day and on the map', async ({ page }) => {
    const day = localDay(10).iso;
    await addStopThroughForm(page, tripId, { name: '淺草寺', date: day, startTime: '09:00' });
    await open(mika.page, `/trips/${tripId}/activities`);
    await listening(mika.page);
    await expect(mika.page.locator('.ui-stop')).toHaveCount(1);

    await addStopThroughForm(page, tripId, { name: '晴空塔', date: day, startTime: '11:00' });

    await expect(mika.page.locator('.ui-stop')).toHaveCount(2);
    await expect(mika.page.locator('.ui-stop').nth(1)).toContainText('晴空塔');
    await expect(said(mika.page)).toHaveText('小明剛改了路線');
    // The day that is open stays the address
    expect(new URL(mika.page.url()).pathname).toBe(`/trips/${tripId}/activities`);
  });

  test('E2E-LIVE-005: a page that was not listening catches up when it connects again', async ({ page }) => {
    // 美香's page is refused at first, as a page is that has been away
    const refuse = (route: Route) => route.fulfill({ status: 204 });
    await mika.context.route('**/trips/*/events*', refuse);
    await open(mika.page, `/trips/${tripId}/todos`);
    await expect(mika.page.locator('html')).toHaveAttribute('data-live', 'closed');

    await createTestTodo(page, tripId, '換日圓');
    await mika.page.waitForTimeout(500);
    await expect(todo(mika.page, '換日圓')).toHaveCount(0);

    // Looked at again: it connects, hears where the trip stands, and fetches
    await mika.context.unroute('**/trips/*/events*', refuse);
    await mika.page.evaluate(() => document.dispatchEvent(new Event('visibilitychange')));

    await listening(mika.page);
    await expect(todo(mika.page, '換日圓')).toBeVisible();
    await expect(said(mika.page)).toHaveText('這一頁剛更新了');
  });

  test('E2E-LIVE-006: in the middle of sorting: the page says someone changed it and waits for 更新', async ({ page }) => {
    const day = localDay(10).iso;
    await addStopThroughForm(page, tripId, { name: '淺草寺', date: day, startTime: '09:00' });
    await addStopThroughForm(page, tripId, { name: '晴空塔', date: day, startTime: '11:00' });
    await open(mika.page, `/trips/${tripId}/activities`);
    await listening(mika.page);
    const stops = mika.page.locator('.ui-stop');
    await expect(stops).toHaveCount(2);

    // 美香 has taken hold of a stop: its 上移／下移 are showing
    await stops.first().locator('[data-sortable-handle]').click();
    await expect(stops.first().locator('[data-sortable-down]')).toBeVisible();

    await addStopThroughForm(page, tripId, { name: '上野公園', date: day, startTime: '14:00' });

    const note = mika.page.getByTestId('live-note');
    await expect(note).toBeVisible();
    await expect(note).toContainText('小明剛改過這一頁。');
    await expect(stops).toHaveCount(2);
    await expect(stops.first().locator('[data-sortable-down]')).toBeVisible();

    // The note: announced, readable, large enough to press, and reachable with the keyboard
    await expect(note).toHaveAttribute('role', 'status');
    const button = mika.page.getByTestId('live-update');
    const box = await button.boundingBox();
    // Rounded: the box is measured in fractions of a pixel
    expect(Math.round(box?.height ?? 0)).toBeGreaterThanOrEqual(44);
    expect(Math.round(box?.width ?? 0)).toBeGreaterThanOrEqual(44);
    toolMayBeRefused(/^connect-src: https:\/\/fonts\.googleapis\.com\//);
    for (const scheme of ['light', 'dark'] as const) {
      // The default theme is light whatever the device asks for: set the theme itself
      await mika.page.evaluate((dark) => document.documentElement.classList.toggle('dark', dark), scheme === 'dark');
      // Colours change over a moment; measured half-way they are neither theme's
      await mika.page.waitForTimeout(700);
      const found = await new AxeBuilder({ page: mika.page }).include('[data-testid="live-note"]')
        .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze();
      expect(found.violations.map((violation) => violation.id), `the note, ${scheme}`).toEqual([]);
    }
    await button.focus();
    await mika.page.keyboard.press('Enter');

    await expect(stops).toHaveCount(3);
    await expect(note).toBeHidden();
    await expect(said(mika.page)).toHaveText('小明剛改了路線');
  });

  test('E2E-LIVE-007: taken off the trip: the page says it may be out of date and stops listening', async ({ page }) => {
    await open(mika.page, `/trips/${tripId}`);
    await listening(mika.page);

    const removed = await apiDelete(page, `/api/trips/${tripId}/members/${mika.userId}`);
    expect(removed.status).toBeLessThan(300);

    await expect(mika.page.getByTestId('toast-warning').getByTestId('toast-title')).toHaveText('這一頁可能不是最新的');
    await expect(mika.page.locator('html')).toHaveAttribute('data-live', 'closed');
  });

  test('E2E-LIVE-008: a panel standing beside the page (from 1280px): the page follows at once, the panel and what was typed stay', async ({ page }) => {
    test.skip((mika.page.viewportSize()?.width ?? 0) < 1280, 'the panel stands beside the page from 1280px');
    await createTestTodo(page, tripId, '換日圓');
    await open(mika.page, `/trips/${tripId}/todos`);
    await listening(mika.page);
    await mika.page.getByTestId('todo-add').click();
    await expect(sheet(mika.page)).toHaveAttribute('data-open', /.*/);
    await mika.page.getByTestId('todo-title').fill('訂餐廳');

    await open(page, `/trips/${tripId}/todos`);
    await createTestTodo(page, tripId, '買旅遊平安險');

    await expect(todo(mika.page, '買旅遊平安險')).toBeVisible();
    await expect(sheet(mika.page)).toHaveAttribute('data-open', /.*/);
    await expect(mika.page.getByTestId('todo-title')).toHaveValue('訂餐廳');
    await expect(mika.page.getByTestId('todo-title')).toBeFocused();
  });
});
