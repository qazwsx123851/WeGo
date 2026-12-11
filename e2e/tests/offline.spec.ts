/**
 * Reading a trip without a connection (ADR-009): the service worker keeps the pages of
 * trips that were opened, and shows them when the server cannot be reached.
 *
 * The only spec that runs with service workers (they are blocked everywhere else:
 * playwright.config.ts), and only on Chromium's projects — Playwright can stand between a
 * worker and the network there. What Safari does is checked on a device (tasks.md 5.4).
 *
 * "No connection" here is two things at once, because Playwright's offline switch does not
 * reach a worker's own requests: every request of the context is refused (`refuse`), the
 * worker's included, and the page is told it is offline (`setOffline`: navigator.onLine,
 * the offline and online events).
 */
import AxeBuilder from '@axe-core/playwright';
import { BrowserContext, Page, Route } from '@playwright/test';
import { test, expect, toolMayBeRefused } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { addStopThroughForm, createTestTodo, createTripThroughApi, localDay } from '../fixtures/test-setup';

test.use({ serviceWorkers: 'allow' });

const WCAG_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];
const KEPT_NOTE = /^離線中，這是 \d{1,2}\/\d{1,2} \d{2}:\d{2} 的內容。$/;

const refuse = (route: Route) => route.abort('internetdisconnected');

async function goOffline(context: BrowserContext): Promise<void> {
  await context.route('**/*', refuse);
  await context.setOffline(true);
}

async function goOnline(context: BrowserContext): Promise<void> {
  await context.unroute('**/*', refuse);
  await context.setOffline(false);
}

/** The addresses kept in one of the worker's caches. */
function keptIn(page: Page, cache: string): Promise<string[]> {
  return page.evaluate(async (name) => {
    if (!(await caches.has(name))) return [];
    const requests = await (await caches.open(name)).keys();
    return requests.map((request) => new URL(request.url).pathname + new URL(request.url).search);
  }, cache);
}

/**
 * Opens a trip's page and waits until the worker has kept it (it keeps an answer on the
 * side, after giving it to the page).
 */
async function open(page: Page, path: string): Promise<void> {
  await page.goto(path);
  await expect.poll(() => keptIn(page, 'wego-pages-v1')).toContain(path);
}

/** The worker is there and has been told what this page is made of. */
async function workerReady(page: Page): Promise<void> {
  await expect(page.locator('html')).toHaveAttribute('data-offline-ready', '');
  await expect.poll(() => keptIn(page, 'wego-files-v1')).toContain('/offline');
}

const note = (page: Page) => page.getByTestId('offline-note');
const noteText = (page: Page) => note(page).locator('.ui-offline-note__text');
const warned = (page: Page) => page.getByTestId('toast-warning');
const sheet = (page: Page) => page.getByTestId('route-sheet');
const stop = (page: Page, name: string) => page.locator('.ui-stop').filter({ hasText: name });

/** Signs in, makes a trip with two stops and a todo, and waits for the worker. */
async function tripOnThisDevice(page: Page, name = '小明'): Promise<string> {
  await authenticateTestUser(page, { email: uniqueEmail('offline'), name });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: 10, endOffset: 13 });
  const day = localDay(10).iso;
  await addStopThroughForm(page, tripId, { name: '淺草寺', date: day, startTime: '09:00' });
  await addStopThroughForm(page, tripId, { name: '晴空塔', date: day, startTime: '11:00' });
  await createTestTodo(page, tripId, '訂機票');
  await workerReady(page);
  return tripId;
}

test.describe('Reading without a connection', () => {
  test.skip(({ browserName }) => browserName !== 'chromium', 'a worker\'s requests can only be refused on Chromium');

  test('E2E-OFFLINE-001: pages of a trip that were opened can be read without a connection, and say since when', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}`);
    await open(page, `/trips/${tripId}/activities`);
    await open(page, `/trips/${tripId}/todos`);
    await open(page, `/trips/${tripId}/expenses`);

    await goOffline(context);

    await page.goto(`/trips/${tripId}/activities`);
    await expect(page.locator('html')).toHaveAttribute('data-offline', /^\d{4}-\d{2}-\d{2}T/);
    await expect(stop(page, '淺草寺')).toBeVisible();
    await expect(stop(page, '晴空塔')).toBeVisible();
    await expect(noteText(page)).toHaveText(KEPT_NOTE);
    await expect(note(page)).toHaveAttribute('role', 'status');
    // The page is whole: styles and scripts came from the device too
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    expect(await page.evaluate(() => getComputedStyle(document.body).fontFamily)).toContain('Sofia Sans');
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);

    // Around the trip, by its own navigation
    await page.locator('wego-nav a[href$="/todos"]').first().click();
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/todos$`));
    await expect(page.getByTestId('todo-row').filter({ hasText: '訂機票' })).toBeVisible();
    await expect(noteText(page)).toHaveText(KEPT_NOTE);

    await page.goto(`/trips/${tripId}`);
    await expect(page.locator('#main-content')).toContainText('東京四天');
    await page.goto(`/trips/${tripId}/expenses`);
    await expect(page.locator('html')).toHaveAttribute('data-page', 'expenses');
    await page.goto('/trips');
    await expect(page.locator('#main-content')).toContainText('東京四天');
  });

  test('E2E-OFFLINE-002: the page on which the worker was first installed is kept too', async ({ page, context }) => {
    await authenticateTestUser(page, { email: uniqueEmail('offline'), name: '小明' });
    await page.goto('/trips');
    await workerReady(page);
    await expect.poll(() => keptIn(page, 'wego-pages-v1')).toContain('/trips');

    await goOffline(context);
    await page.reload();

    await expect(page.locator('html')).toHaveAttribute('data-offline', /T/);
    await expect(page.locator('html')).toHaveAttribute('data-page', 'trips');
    await expect(noteText(page)).toHaveText(KEPT_NOTE);
  });

  test('E2E-OFFLINE-003: a page that was never opened says so, at its own address; 再試一次 loads it once there is a connection', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);

    await goOffline(context);
    await page.goto(`/trips/${tripId}/todos`);

    await expect(page.getByTestId('offline-page')).toBeVisible();
    await expect(page.getByTestId('offline-title')).toHaveText('這一頁還沒存下來');
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/todos$`));
    await expect(page).toHaveTitle('離線中 - Plan Pin');
    // Styled, and nobody's page: no navigation, no name
    expect(await page.evaluate(() => getComputedStyle(document.querySelector('.ui-card')!).borderRadius)).not.toBe('0px');
    await expect(page.locator('wego-nav')).toHaveCount(0);
    await expect(note(page)).toHaveCount(0);

    // A page of the site that is never kept gets the same answer
    await page.goto('/profile');
    await expect(page.getByTestId('offline-page')).toBeVisible();

    await page.getByTestId('offline-home').click();
    await expect(page).toHaveURL(/\/trips$/);
    await expect(page.locator('#main-content')).toContainText('東京四天');

    await page.goto(`/trips/${tripId}/todos`);
    await goOnline(context);
    await page.getByTestId('offline-retry').click();
    await expect(page.getByTestId('todo-row').filter({ hasText: '訂機票' })).toBeVisible();
    await expect(page.locator('html')).not.toHaveAttribute('data-offline');
  });

  test('E2E-OFFLINE-004: nothing can be changed: forms and links to forms explain, nothing is sent, sorting is not offered', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}/todos`);
    await open(page, `/trips/${tripId}/activities`);
    await expect(stop(page, '淺草寺').locator('[data-sortable-handle]')).toBeVisible();

    const sent: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') sent.push(`${request.method()} ${new URL(request.url()).pathname}`);
    });
    await goOffline(context);
    await page.reload();
    await expect(noteText(page)).toHaveText(KEPT_NOTE);

    // A link to a form
    await page.getByTestId('route-add').click();
    await expect(warned(page).getByTestId('toast-title')).toHaveText('離線中，這個動作做不了');
    await expect(warned(page).getByTestId('toast-message')).toHaveText('連上網路之後再試一次。');
    await expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
    await expect(page).toHaveURL(new RegExp(`/trips/${tripId}/activities$`));
    // Moving a row is not offered
    await expect(page.locator('[data-sortable-handle]')).toHaveCount(2);
    await expect(stop(page, '淺草寺').locator('[data-sortable-handle]')).toBeHidden();

    // A form
    await page.goto(`/trips/${tripId}/todos`);
    const toggle = page.getByTestId('todo-row').filter({ hasText: '訂機票' }).getByTestId('todo-toggle');
    await toggle.click();
    await expect(warned(page).getByTestId('toast-title')).toHaveText('離線中，這個動作做不了');
    await expect(toggle).toHaveAttribute('aria-checked', 'false');

    expect(sent).toEqual([]);
  });

  test('E2E-OFFLINE-005: details opened before open again; details never opened say so', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}/activities`);
    await stop(page, '淺草寺').locator('a.ui-stop__text').click();
    await expect(sheet(page)).toHaveAttribute('data-open', /.*/);
    await expect(sheet(page)).toContainText('淺草寺');
    await expect.poll(async () => (await keptIn(page, 'wego-parts-v1')).length).toBe(1);

    await goOffline(context);
    await page.goto(`/trips/${tripId}/activities`);
    await expect(noteText(page)).toHaveText(KEPT_NOTE);

    await stop(page, '晴空塔').locator('a.ui-stop__text').click();
    await expect(warned(page).getByTestId('toast-title')).toHaveText('這一筆還沒在這台裝置上開過');
    await expect(warned(page).getByTestId('toast-message')).toHaveText('離線中只看得到開過的內容。');
    await expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('toast-error')).toHaveCount(0);

    await stop(page, '淺草寺').locator('a.ui-stop__text').click();
    await expect(sheet(page)).toHaveAttribute('data-open', /.*/);
    await expect(sheet(page)).toContainText('淺草寺');
    // Editing from there is a write like any other
    await sheet(page).locator('a[href$="/edit"]').first().click();
    await expect(warned(page).getByTestId('toast-title').last()).toHaveText('離線中，這個動作做不了');
  });

  test('E2E-OFFLINE-006: the connection comes back on a kept page: it says so and offers the latest; until then it stays read-only', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}/activities`);
    await goOffline(context);
    await page.reload();
    await expect(noteText(page)).toHaveText(KEPT_NOTE);
    await expect(page.getByTestId('offline-reload')).toBeHidden();

    // Meanwhile someone adds a stop
    await goOnline(context);
    await addStopThroughForm(page, tripId, { name: '上野公園', date: localDay(10).iso, startTime: '14:00' });

    await expect(noteText(page)).toHaveText('已恢復連線。');
    const reload = page.getByTestId('offline-reload');
    await expect(reload).toBeVisible();
    await expect(reload).toHaveText('載入最新內容');
    const box = await reload.boundingBox();
    expect(Math.round(box?.height ?? 0)).toBeGreaterThanOrEqual(44);
    // Still the old page: its content and its token are from before
    await expect(stop(page, '上野公園')).toHaveCount(0);
    await page.getByTestId('route-add').click();
    await expect(warned(page).getByTestId('toast-title')).toHaveText('先載入最新內容');
    await expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);

    await reload.focus();
    await page.keyboard.press('Enter');
    await expect(stop(page, '上野公園')).toBeVisible();
    await expect(page.locator('html')).not.toHaveAttribute('data-offline');
    await expect(note(page)).toHaveCount(0);
    await page.getByTestId('route-add').click();
    await expect(sheet(page)).toHaveAttribute('data-open', /.*/);
  });

  test('E2E-OFFLINE-007: a page that loses its connection says nothing can be changed, and works again when it is back', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}/activities`);
    await expect(note(page)).toHaveCount(0);

    await goOffline(context);
    await expect(noteText(page)).toHaveText('離線中，恢復連線之前不能修改。');
    await expect(page.locator('html')).toHaveAttribute('data-offline', '');
    await expect(stop(page, '淺草寺').locator('[data-sortable-handle]')).toBeHidden();
    await page.getByTestId('route-add').click();
    await expect(warned(page).getByTestId('toast-title')).toHaveText('離線中，這個動作做不了');
    await expect(sheet(page)).not.toHaveAttribute('data-open', /.*/);

    await goOnline(context);
    await expect(page.getByTestId('toast-success').getByTestId('toast-title')).toHaveText('已恢復連線');
    await expect(note(page)).toBeHidden();
    await expect(page.locator('html')).not.toHaveAttribute('data-offline');
    await expect(stop(page, '淺草寺').locator('[data-sortable-handle]')).toBeVisible();
    await page.getByTestId('route-add').click();
    await expect(sheet(page)).toHaveAttribute('data-open', /.*/);
  });

  test('E2E-OFFLINE-008: signing out throws the kept pages away', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}/activities`);
    expect(await keptIn(page, 'wego-pages-v1')).toContain(`/trips/${tripId}/activities`);

    await page.goto('/profile');
    await page.getByTestId('auth-logout').click();
    await expect(page).toHaveURL(/\/$/);
    await expect.poll(() => keptIn(page, 'wego-pages-v1')).toEqual([]);
    await expect.poll(() => keptIn(page, 'wego-parts-v1')).toEqual([]);

    await goOffline(context);
    await page.goto(`/trips/${tripId}/activities`);
    await expect(page.getByTestId('offline-page')).toBeVisible();
    await expect(page.locator('body')).not.toContainText('淺草寺');
  });

  test('E2E-OFFLINE-009: another person on the same browser does not get the first one\'s trips', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page, '小明');
    await open(page, `/trips/${tripId}/activities`);

    // The first person's session simply ends (no sign-out), and someone else signs in
    await context.clearCookies();
    await authenticateTestUser(page, { email: uniqueEmail('offline-other'), name: '美香' });
    await page.goto('/trips');
    await expect(page.locator('html')).toHaveAttribute('data-page', 'trips');

    expect(await keptIn(page, 'wego-pages-v1')).toEqual(['/trips']);
    await goOffline(context);
    await page.goto(`/trips/${tripId}/activities`);
    await expect(page.getByTestId('offline-page')).toBeVisible();
    await expect(page.locator('body')).not.toContainText('淺草寺');
  });

  test('E2E-OFFLINE-010: a session that ended, and being sent to the sign-in page, throw nothing away', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}/activities`);

    await context.clearCookies();
    await page.goto(`/trips/${tripId}/activities`);
    await expect(page).toHaveURL(/\/login/);

    await goOffline(context);
    await page.goto(`/trips/${tripId}/activities`);
    await expect(stop(page, '淺草寺')).toBeVisible();
    await expect(noteText(page)).toHaveText(KEPT_NOTE);
  });

  test('E2E-OFFLINE-011: a network that does not answer: the kept page is shown after a few seconds, then offers the latest', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}/activities`);

    // One bar of signal: the page's address is answered far too late; the rest of the site is fine
    const slow = async (route: Route) => {
      if (!route.request().serviceWorker()) return route.fallback();
      await new Promise((resolve) => setTimeout(resolve, 9000));
      await route.continue().catch(() => {});
    };
    await context.route(`**/trips/${tripId}/activities`, slow);

    const began = Date.now();
    await page.goto(`/trips/${tripId}/activities`);
    await expect(stop(page, '淺草寺')).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('data-offline', /T/);
    expect(Date.now() - began).toBeLessThan(8000);

    // The server is there (only this answer was late): the page says so
    await expect(noteText(page)).toHaveText('已恢復連線。');
    await expect(page.getByTestId('offline-reload')).toBeVisible();
    await context.unroute(`**/trips/${tripId}/activities`, slow);
  });

  test('E2E-OFFLINE-012: the note and the "not on this device" page are readable and operable, light and dark', async ({ page, context }) => {
    const tripId = await tripOnThisDevice(page);
    await open(page, `/trips/${tripId}/activities`);
    await goOffline(context);
    await page.reload();
    await expect(noteText(page)).toHaveText(KEPT_NOTE);

    // axe fetches the fonts' stylesheet to read its rules, which the policy (and here the
    // missing connection) refuses
    toolMayBeRefused(/^connect-src: https:\/\/fonts\.googleapis\.com\//);
    const scan = async (selector: string, what: string) => {
      for (const scheme of ['light', 'dark'] as const) {
        // The default theme is light whatever the device asks for: set the theme itself
        await page.evaluate((dark) => document.documentElement.classList.toggle('dark', dark), scheme === 'dark');
        // Colours change over a moment; measured half-way they are neither theme's
        await page.waitForTimeout(700);
        const found = await new AxeBuilder({ page }).include(selector).withTags(WCAG_TAGS).analyze();
        expect(found.violations.map((violation) => violation.id), `${what}, ${scheme}`).toEqual([]);
      }
    };
    await scan('[data-testid="offline-note"]', 'the note of a kept page');

    await page.goto(`/trips/${tripId}/todos`);
    await expect(page.getByTestId('offline-page')).toBeVisible();
    await scan('body', 'the page for what was never kept');
    // Keyboard: the two things to do, in order
    await page.keyboard.press('Tab');
    await page.keyboard.press('Tab');
    await expect(page.getByTestId('offline-retry')).toBeFocused();
    await page.keyboard.press('Tab');
    await expect(page.getByTestId('offline-home')).toBeFocused();
  });
});
