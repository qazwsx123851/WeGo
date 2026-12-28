import type { Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import {
  createTripThroughApi, getCSRFToken, joinTrip, localDay, setTripDates,
} from '../fixtures/test-setup';
import { appReady, path, sideways } from '../fixtures/page';

/**
 * The trip list, and a trip's own form: making one, its settings, deleting it.
 *
 * The form is a sheet with an address: /trips/create over the trip list, /trips/{id}/edit
 * over the trip's overview (how such a sheet behaves in general is sheet-route.spec.ts).
 *
 * - E2E-TRIP-001: the list groups the trips: under way, coming up, over
 * - E2E-TRIP-002: no trips yet: the empty state leads to the form
 * - E2E-TRIP-003: a trip is made in the sheet, with its days picked on the calendar
 * - E2E-TRIP-004: what has to be corrected is said at the field; nothing is made
 * - E2E-TRIP-005: a cover that is not a picture is refused before anything is made
 * - E2E-TRIP-006: the settings change the overview under them without loading it again
 * - E2E-TRIP-007: the settings refuse an empty name and a last day before the first
 * - E2E-TRIP-008: deleting a trip asks first, by name; then the list says which one went
 * - E2E-TRIP-009: the settings and deleting are the owner's alone
 * - E2E-TRIP-010: all of it without JavaScript, where deleting asks on a page of its own
 * - E2E-TRIP-011: the members sheet shows who made the trip
 * - E2E-TRIP-012: the trip API refuses a request without a session
 * - E2E-TRIP-013: a name and a trip's title with nowhere to break do not make the list scroll sideways
 */

const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
  'base64'
);

const sheet = (page: Page) => page.getByTestId('route-sheet').getByRole('dialog');
const sheetTitle = (page: Page) => page.locator('#route-sheet-title');
const form = (page: Page) => page.getByTestId('trip-form');
const success = (page: Page) => page.locator('[data-testid="toast-region"] [data-testid="toast-success"]');
const failure = (page: Page) => page.locator('[data-testid="toast-region"] [data-testid="toast-error"]');
const cards = (page: Page) => page.getByTestId('trip-card');

/** A user of this test's own: the list then holds only what the test made. */
async function signIn(page: Page, name = '小明'): Promise<void> {
  await authenticateTestUser(page, { email: uniqueEmail('trip'), name });
  await page.goto('/trips');
  await appReady(page);
}

async function ownTrip(page: Page, title = '東京四天'): Promise<string> {
  await signIn(page);
  return createTripThroughApi(page, { title, startOffset: 12, endOffset: 15 });
}

async function openSettings(page: Page, tripId: string): Promise<void> {
  await page.goto(`/trips/${tripId}`);
  await appReady(page);
  await page.getByTestId('trip-edit').click();
  await expect(form(page)).toBeVisible();
}

test.describe('Trip list', () => {
  test('E2E-TRIP-001: the trips are grouped: under way, coming up, over', async ({ page }) => {
    await signIn(page);
    await createTripThroughApi(page, { title: '去年的首爾', startOffset: -40, endOffset: -36 });
    const osaka = await createTripThroughApi(page, { title: '下個月的大阪', startOffset: 12, endOffset: 15 });
    await createTripThroughApi(page, { title: '這幾天的東京', startOffset: -1, endOffset: 2 });
    await createTripThroughApi(page, { title: '明天的台南', startOffset: 1, endOffset: 1 });

    await page.goto('/trips');
    await expect(page.getByTestId('trip-list-greeting')).toContainText('小明');

    // Each group says what it is and how many it holds; what matters soonest comes first
    const groups = page.locator('[data-testid^="trip-group-"]');
    await expect(groups).toHaveCount(3);
    await expect(groups.nth(0)).toHaveAttribute('data-testid', 'trip-group-ongoing');
    await expect(groups.nth(1)).toHaveAttribute('data-testid', 'trip-group-upcoming');
    await expect(groups.nth(2)).toHaveAttribute('data-testid', 'trip-group-ended');
    await expect(groups.nth(0).getByRole('heading')).toContainText('進行中');
    await expect(groups.nth(1).getByRole('heading')).toContainText('即將出發');
    await expect(groups.nth(2).getByRole('heading')).toContainText('已結束');

    const ongoing = groups.nth(0).getByTestId('trip-card');
    await expect(ongoing).toHaveCount(1);
    await expect(ongoing).toContainText('這幾天的東京');
    await expect(ongoing).toHaveAttribute('data-state', 'ongoing');
    await expect(ongoing.getByTestId('trip-card-tag')).toHaveText('第 2 天');
    await expect(ongoing).toContainText('4 天 3 夜');

    // The pass's two ends are the first and the last day
    const upcoming = groups.nth(1).getByTestId('trip-card');
    await expect(upcoming).toHaveCount(2);
    await expect(upcoming.nth(0)).toContainText('明天的台南');
    await expect(upcoming.nth(0).getByTestId('trip-card-tag')).toHaveText('明天出發');
    await expect(upcoming.nth(0)).toContainText('當天來回');
    await expect(upcoming.nth(1)).toContainText('下個月的大阪');
    await expect(upcoming.nth(1).getByTestId('trip-card-tag')).toHaveText('還有 12 天');
    await expect(upcoming.nth(1)).toContainText(localDay(12).shown);
    await expect(upcoming.nth(1)).toContainText(localDay(15).shown);
    await expect(upcoming.nth(1)).toContainText('出發');
    await expect(upcoming.nth(1)).toContainText('回程');

    const ended = groups.nth(2).getByTestId('trip-card');
    await expect(ended).toContainText('去年的首爾');
    await expect(ended.getByTestId('trip-card-tag')).toHaveText('已結束');

    // A card is one link, named by the trip, and leads to its overview
    await expect(upcoming.nth(1)).toHaveAttribute('href', `/trips/${osaka}`);
    await upcoming.nth(1).click();
    await page.waitForURL(`**/trips/${osaka}`);
    await expect(page.getByTestId('trip-title')).toHaveText('下個月的大阪');

    // Nothing wider than the screen
    await page.goto('/trips');
    expect(await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth)).toBe(0);
  });

  // Found by the Bombadil campaigns of 2026-12-27: it typed a name, then a title, without a space
  test('E2E-TRIP-013: a name and a title with nowhere to break do not make the list scroll sideways', async ({ page }) => {
    const name = 'W'.repeat(50);
    const title = `${'Q'.repeat(60)}台北兩天`;
    await page.setViewportSize({ width: 320, height: 740 });
    await signIn(page, name);
    await expect(page.getByTestId('trip-list-greeting')).toContainText(name);
    expect(await sideways(page)).toBe(0);

    await createTripThroughApi(page, { title, startOffset: 0, endOffset: 1 });
    await page.goto('/trips');
    await expect(cards(page)).toContainText(title);
    expect(await sideways(page)).toBe(0);
  });

  test('E2E-TRIP-002: no trips yet: the empty state leads to the form', async ({ page }) => {
    await signIn(page);

    await expect(page.getByTestId('empty-state')).toContainText('還沒有行程');
    await expect(page.locator('[data-testid^="trip-group-"]')).toHaveCount(0);

    await page.getByTestId('trip-create-first').click();
    await expect(sheet(page)).toBeVisible();
    await expect(sheetTitle(page)).toHaveText('新增行程');
    expect(path(page)).toBe('/trips/create');
    await expect(page.getByTestId('trip-name')).toBeFocused();

    // One step back closes it; the list is still there under it
    await page.goBack();
    await expect(sheet(page)).toBeHidden();
    expect(path(page)).toBe('/trips');
    await expect(page.getByTestId('empty-state')).toBeVisible();
  });
});

test.describe('Making a trip', () => {
  test('E2E-TRIP-003: made in the sheet, with its days picked on the calendar', async ({ page }) => {
    await signIn(page);
    await page.getByTestId('trip-create').click();
    await expect(sheet(page)).toBeVisible();
    await expect(sheetTitle(page)).toHaveText('新增行程');
    expect(path(page)).toBe('/trips/create');
    // No way to delete what does not exist yet
    await expect(page.getByTestId('trip-delete')).toHaveCount(0);

    await page.getByTestId('trip-name').fill('東京四天三夜');
    await page.getByTestId('trip-about').fill('櫻花季之前的東京');

    // Next month, the 10th to the 13th: two taps on one calendar
    const calendar = page.getByTestId('trip-dates-calendar');
    await calendar.getByRole('button', { name: '下個月' }).click();
    const day = (number: number) => calendar.locator('calendar-month button', { hasText: new RegExp(`^${number}$`) });
    await day(10).click();
    await day(13).click();
    const next = new Date();
    next.setDate(1);
    next.setMonth(next.getMonth() + 1);
    const month = `${next.getFullYear()}-${String(next.getMonth() + 1).padStart(2, '0')}`;
    await expect(page.getByTestId('trip-dates-start')).toHaveValue(`${month}-10`);
    await expect(page.getByTestId('trip-dates-end')).toHaveValue(`${month}-13`);
    await expect(page.getByTestId('trip-dates')).toContainText('4 天 3 夜');

    await page.getByTestId('trip-save').click();

    // The browser is sent on to the new trip, which says it was made
    await page.waitForURL(/\/trips\/[a-f0-9-]{36}$/);
    await expect(success(page)).toContainText('已建立行程');
    await expect(page.getByTestId('trip-title')).toHaveText('東京四天三夜');
    await expect(page.getByTestId('trip-description')).toHaveText('櫻花季之前的東京');
    await expect(page.getByTestId('trip-overview-page')).toHaveAttribute('data-phase', 'before');
    // Whoever made it owns it: the settings are offered
    await expect(page.getByTestId('trip-edit')).toBeVisible();
    await expect(page.getByTestId('overview-day')).toHaveCount(4);

    // And it is on the list
    await page.goto('/trips');
    await expect(cards(page)).toHaveCount(1);
    await expect(cards(page)).toContainText('東京四天三夜');
    await expect(cards(page)).toContainText('4 天 3 夜');
  });

  test('E2E-TRIP-004: what has to be corrected is said at the field; nothing is made', async ({ page }) => {
    await signIn(page);
    await page.goto('/trips/create');
    await appReady(page);
    // Opened at its address: the list with the sheet open
    await expect(sheet(page)).toBeVisible();
    await expect(page.getByTestId('trip-list-page')).toBeVisible();

    // Nothing filled in
    await page.getByTestId('trip-save').click();
    await expect(page.locator('#trip-name-msg')).toHaveText('寫上行程名稱。');
    await expect(page.getByTestId('trip-name')).toHaveAttribute('aria-invalid', 'true');
    await expect(page.getByTestId('trip-dates-error')).toHaveText('選出發日和回程日。');
    await expect(sheet(page)).toBeVisible();
    expect(path(page)).toBe('/trips/create');

    // A last day before the first (the calendar cannot pick this; the server is asked)
    await page.getByTestId('trip-name').fill('東京');
    await page.getByTestId('trip-about').fill('這段文字要留著');
    await setTripDates(page, localDay(15).iso, localDay(12).iso, { direct: true });
    await page.getByTestId('trip-save').click();
    await expect(page.getByTestId('trip-dates-error')).toHaveText('回程日不能比出發日早。');
    await expect(page.locator('#trip-name-msg')).toHaveCount(0);
    // What was typed is still there
    await expect(page.getByTestId('trip-name')).toHaveValue('東京');
    await expect(page.getByTestId('trip-about')).toHaveValue('這段文字要留著');

    // Closing leaves the list as it was: nothing was made
    await page.getByTestId('trip-cancel').click();
    await expect(sheet(page)).toBeHidden();
    expect(path(page)).toBe('/trips');
    await page.reload();
    await expect(page.getByTestId('empty-state')).toBeVisible();
  });

  test('E2E-TRIP-005: a cover that is not a picture is refused before anything is made', async ({ page }) => {
    await signIn(page);
    await page.goto('/trips/create');
    await appReady(page);

    await page.getByTestId('trip-name').fill('有封面的行程');
    await setTripDates(page, localDay(12).iso, localDay(15).iso);
    await page.getByTestId('trip-cover').setInputFiles({ name: 'notes.txt', mimeType: 'text/plain', buffer: Buffer.from('not a picture') });
    await page.getByTestId('trip-save').click();

    await expect(page.getByTestId('trip-cover-error')).toHaveText('封面只能是 JPG、PNG 或 WebP。');
    await expect(sheet(page)).toBeVisible();
    await expect(page.getByTestId('trip-name')).toHaveValue('有封面的行程');

    // A picture is taken: the trip is made, and its settings show the cover
    await page.getByTestId('trip-cover').setInputFiles({ name: 'cover.png', mimeType: 'image/png', buffer: PNG });
    await page.getByTestId('trip-save').click();
    await page.waitForURL(/\/trips\/[a-f0-9-]{36}$/);
    await expect(success(page)).toContainText('已建立行程');
    await appReady(page);
    await page.getByTestId('trip-edit').click();
    await expect(page.getByTestId('trip-cover-now')).toBeVisible();
    await expect(form(page)).toContainText('換一張封面');

    // Only the one trip: the refused attempt made nothing
    await page.goto('/trips');
    await expect(cards(page)).toHaveCount(1);
  });
});

test.describe('A trip\'s settings', () => {
  test('E2E-TRIP-006: saving changes the overview under the sheet without loading it again', async ({ page }) => {
    const tripId = await ownTrip(page);
    await openSettings(page, tripId);
    await expect(sheetTitle(page)).toHaveText('行程設定');
    expect(path(page)).toBe(`/trips/${tripId}/edit`);
    await expect(page.getByTestId('trip-name')).toHaveValue('東京四天');
    await expect(page.getByTestId('trip-dates-start')).toHaveValue(localDay(12).iso);
    await expect(page.getByTestId('trip-dates-end')).toHaveValue(localDay(15).iso);
    await expect(page.getByTestId('overview-day')).toHaveCount(4);

    await page.evaluate(() => { (window as unknown as { stayed: boolean }).stayed = true; });
    await page.getByTestId('trip-name').fill('東京五天');
    await page.getByTestId('trip-about').fill('多留一天');
    await setTripDates(page, localDay(12).iso, localDay(16).iso);
    await page.getByTestId('trip-save').click();

    // The sheet closes; the overview, the address and the tab's title follow
    await expect(sheet(page)).toBeHidden();
    await expect(success(page)).toContainText('已儲存行程設定');
    await expect(page.getByTestId('trip-title')).toHaveText('東京五天');
    await expect(page.getByTestId('trip-description')).toHaveText('多留一天');
    await expect(page.getByTestId('overview-day')).toHaveCount(5);
    await expect(page).toHaveTitle('東京五天 - Plan Pin');
    expect(path(page)).toBe(`/trips/${tripId}`);
    expect(await page.evaluate(() => (window as unknown as { stayed?: boolean }).stayed)).toBe(true);
    // The answer's <title> went to the document's head, not into the page
    await expect(page.locator('body title')).toHaveCount(0);

    // One step back does not open the sheet again; the saved trip is what a reload shows
    await page.reload();
    await expect(page.getByTestId('trip-title')).toHaveText('東京五天');
    await expect(sheet(page)).toBeHidden();

    // Opened again, the settings hold what was saved
    await appReady(page);
    await page.getByTestId('trip-edit').click();
    await expect(page.getByTestId('trip-name')).toHaveValue('東京五天');
    await expect(page.getByTestId('trip-dates-end')).toHaveValue(localDay(16).iso);
  });

  test('E2E-TRIP-007: an empty name and a last day before the first are refused; nothing changes', async ({ page }) => {
    const tripId = await ownTrip(page);
    await page.goto(`/trips/${tripId}/edit`);
    await appReady(page);
    // Opened at its address: the overview with the sheet open
    await expect(sheet(page)).toBeVisible();
    await expect(page.getByTestId('trip-overview-page')).toBeVisible();

    await page.getByTestId('trip-name').fill('');
    await setTripDates(page, localDay(15).iso, localDay(12).iso, { direct: true });
    await page.getByTestId('trip-save').click();

    await expect(page.locator('#trip-name-msg')).toHaveText('寫上行程名稱。');
    await expect(page.getByTestId('trip-dates-error')).toHaveText('回程日不能比出發日早。');
    await expect(sheet(page)).toBeVisible();
    await expect(sheetTitle(page)).toHaveText('行程設定');
    // Still the settings: the way to delete is still there
    await expect(page.getByTestId('trip-delete')).toBeVisible();

    await page.getByTestId('trip-cancel').click();
    await expect(sheet(page)).toBeHidden();
    expect(path(page)).toBe(`/trips/${tripId}`);
    await page.reload();
    await expect(page.getByTestId('trip-title')).toHaveText('東京四天');
    await expect(page.getByTestId('overview-day')).toHaveCount(4);
  });

  test('E2E-TRIP-008: deleting asks first, by name; then the list says which trip went', async ({ page }) => {
    const tripId = await ownTrip(page);
    await createTripThroughApi(page, { title: '留下來的大阪', startOffset: 30, endOffset: 33 });
    await openSettings(page, tripId);

    await page.getByTestId('trip-delete').click();
    const dialog = page.getByTestId('confirm-dialog');
    await expect(dialog).toBeVisible();
    await expect(dialog).toContainText('刪除「東京四天」？');
    await expect(dialog).toContainText('無法復原');
    await expect(page.getByTestId('confirm-dialog-confirm')).toHaveText('刪除行程');

    // 取消: nothing happens, the settings are still open
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(dialog).toBeHidden();
    await expect(form(page)).toBeVisible();
    await expect(page.getByTestId('trip-delete')).toBeFocused();

    await page.getByTestId('trip-delete').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await page.getByTestId('confirm-dialog-confirm').click();

    await page.waitForURL((url) => url.pathname === '/trips');
    await expect(success(page)).toContainText('已刪除行程：東京四天');
    await expect(cards(page)).toHaveCount(1);
    await expect(cards(page)).toContainText('留下來的大阪');

    // Its address leads back to the list, which says the trip cannot be found
    await page.goto(`/trips/${tripId}`);
    await expect(page).toHaveURL(/\/trips$/);
    await expect(failure(page)).toBeVisible();
  });

  test('E2E-TRIP-009: the settings and deleting are the owner\'s alone', async ({ page, browser }) => {
    const tripId = await ownTrip(page);
    const meika = await joinTrip(browser, page, tripId, { name: '美香' });
    try {
      // An editor is not offered the settings
      await meika.page.goto(`/trips/${tripId}`);
      await expect(meika.page.getByTestId('trip-title')).toHaveText('東京四天');
      await expect(meika.page.getByTestId('trip-edit')).toHaveCount(0);

      // Their address says whose they are
      await meika.page.goto(`/trips/${tripId}/edit`);
      await expect(meika.page).toHaveURL(new RegExp(`/trips/${tripId}$`));
      await expect(failure(meika.page)).toContainText('只有行程的建立者可以修改行程設定');
      await expect(meika.page.getByTestId('trip-form')).toHaveCount(0);

      // And the requests themselves are refused
      const token = await getCSRFToken(meika.page);
      const saved = await meika.page.request.post(`/trips/${tripId}/edit`, {
        form: { _csrf: token, title: '被改掉了', startDate: localDay(12).iso, endDate: localDay(15).iso },
        maxRedirects: 0,
      });
      expect(saved.status()).toBe(302);
      await meika.page.goto(`/trips/${tripId}`);
      await expect(failure(meika.page)).toContainText('只有行程的建立者可以修改行程設定');
      await expect(meika.page.getByTestId('trip-title')).toHaveText('東京四天');
      const deleted = await meika.page.request.post(`/trips/${tripId}/delete`, {
        form: { _csrf: token, confirmed: 'true' },
        maxRedirects: 0,
      });
      expect(deleted.status()).toBe(302);
      expect(deleted.headers().location).toMatch(new RegExp(`/trips/${tripId}$`));
      await meika.page.goto(`/trips/${tripId}`);
      await expect(failure(meika.page)).toContainText('只有行程的建立者可以刪除行程');
    } finally {
      await meika.context.close();
    }

    // The trip is as it was
    await page.goto(`/trips/${tripId}`);
    await expect(page.getByTestId('trip-title')).toHaveText('東京四天');
    await expect(page.getByTestId('trip-edit')).toBeVisible();
  });
});

test.describe('Without JavaScript', () => {
  test('E2E-TRIP-010: making, correcting, the settings, and deleting with a question of its own', async ({ page, browser, baseURL }) => {
    await signIn(page, '美香');
    // No transitions: a click begun during one never arrives on a page without scripts
    // (see transitionOver in fixtures/test-setup.ts)
    const plain = await browser.newContext({
      baseURL, javaScriptEnabled: false, reducedMotion: 'reduce', storageState: await page.context().storageState(),
    });
    await prepareContext(plain, { intro: true });
    // The signed-in state was copied from a context where the card is marked as closed
    await plain.clearCookies({ name: 'wego_intro' });
    const bare = await plain.newPage();
    const start = localDay(3).iso;
    const end = localDay(5).iso;
    try {
      // The card that says what the product is for closes with a form of its own
      await bare.goto('/trips');
      await expect(bare.getByTestId('trip-intro')).toBeVisible();
      await bare.getByTestId('trip-intro-close').click();
      await expect(bare).toHaveURL(/\/trips$/);
      await expect(bare.getByTestId('trip-intro')).toHaveCount(0);

      // The form is the list's own page with the sheet open; the days are two date fields
      await bare.getByTestId('trip-create').click();
      await expect(bare).toHaveURL(/\/trips\/create$/);
      await expect(bare.getByTestId('trip-form')).toBeVisible();
      await expect(bare.getByTestId('trip-list-page')).toBeVisible();
      await bare.getByTestId('trip-save').click();
      await expect(bare).toHaveURL(/\/trips\/create$/);
      await expect(bare.locator('#trip-name-msg')).toHaveText('寫上行程名稱。');
      await expect(bare.getByTestId('trip-dates-error')).toHaveText('選出發日和回程日。');

      await bare.getByTestId('trip-name').fill('沒有腳本的行程');
      await bare.getByTestId('trip-dates-start').fill(start);
      await bare.getByTestId('trip-dates-end').fill(end);
      await bare.getByTestId('trip-save').click();
      await expect(bare).toHaveURL(/\/trips\/[a-f0-9-]{36}$/);
      await expect(bare.getByTestId('toast-success')).toContainText('已建立行程');
      await expect(bare.getByTestId('trip-title')).toHaveText('沒有腳本的行程');
      const overview = new URL(bare.url()).pathname;

      // The message cannot be closed here, so it must not keep the settings out of reach
      await bare.getByTestId('trip-edit').click();
      await expect(bare).toHaveURL(new RegExp(`${overview}/edit$`));
      await expect(bare.getByTestId('trip-name')).toHaveValue('沒有腳本的行程');
      await bare.getByTestId('trip-name').fill('改過名字');
      await bare.getByTestId('trip-save').click();
      await expect(bare).toHaveURL(new RegExp(`${overview}$`));
      await expect(bare.getByTestId('toast-success')).toContainText('已儲存行程設定');
      await expect(bare.getByTestId('trip-title')).toHaveText('改過名字');

      // Deleting: no dialog can ask here, so the server asks before it deletes anything
      await bare.goto(`${overview}/edit`);
      await bare.getByTestId('trip-delete').click();
      const question = bare.getByTestId('trip-delete-check');
      await expect(question).toBeVisible();
      await expect(question).toContainText('刪除「改過名字」？');
      await expect(question).toContainText('無法復原');
      // 不刪除 leads back to the settings; the trip is still there
      await bare.getByTestId('trip-delete-back').click();
      await expect(bare).toHaveURL(new RegExp(`${overview}/edit$`));
      await expect(bare.getByTestId('trip-name')).toHaveValue('改過名字');

      await bare.getByTestId('trip-delete').click();
      await bare.getByTestId('trip-delete-confirm').click();
      await expect(bare).toHaveURL(/\/trips$/);
      await expect(bare.getByTestId('toast-success')).toContainText('已刪除行程：改過名字');
      await expect(bare.getByTestId('trip-card')).toHaveCount(0);
    } finally {
      await plain.close();
    }
  });
});

test.describe('Members and the API', () => {
  test('E2E-TRIP-011: the members sheet shows who made the trip', async ({ page }) => {
    const tripId = await ownTrip(page);

    // The members' address: the overview with the members sheet open (member.spec.ts has the rest)
    await page.goto(`/trips/${tripId}/members`);
    await expect(page.getByTestId('member-row')).toHaveCount(1);
    await expect(page.getByTestId('member-row').getByTestId('member-role')).toHaveText('建立者');
  });

  test('E2E-TRIP-012: the trip API refuses a request without a session', async ({ request }) => {
    const list = await request.get('/api/trips', { maxRedirects: 0 });
    expect([302, 401, 403]).toContain(list.status());

    const made = await request.post('/api/trips', {
      data: { title: 'Test Trip', startDate: '2027-03-01', endDate: '2027-03-05' },
      maxRedirects: 0,
    });
    expect([401, 403]).toContain(made.status());

    const one = await request.get('/api/trips/00000000-0000-0000-0000-000000000000', { maxRedirects: 0 });
    expect([302, 401, 403]).toContain(one.status());
  });
});
