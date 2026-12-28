import AxeBuilder from '@axe-core/playwright';
import type { Page } from '@playwright/test';
import { test, expect, prepareContext, toolMayBeRefused } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { addStopThroughForm, createTripThroughApi, localDay } from '../fixtures/test-setup';
import { appReady, sideways } from '../fixtures/page';

/**
 * The map of the route page (UI refactor 4.5, 4.4.2): the day's stops where they are,
 * numbered as in the list, with a straight line from each to the next.
 *
 * The list is the route and is tested in activity.spec.ts; here: when the map is fetched,
 * what it draws, that it follows the list, and that the page does without it.
 *
 * Tiles never come from the real host: the fixture answers them (fixtures/test.ts).
 *
 * Test ID mapping:
 * - E2E-MAP-001: from 1280px the map stands beside the list: numbered stops, lines, credit
 * - E2E-MAP-002: below 1280px it is closed and nothing is fetched until it is opened
 * - E2E-MAP-003: a pin chosen on the map marks its row; a row marks its pin
 * - E2E-MAP-004: the map follows the list: another day, a new order, a stop removed
 * - E2E-MAP-005: tiles that do not arrive, a file that does not arrive: the stops, the list
 * - E2E-MAP-006: a stop without a position is listed apart; a day with nothing to draw
 * - E2E-MAP-007: a stop's panel comes to stand in front of the map; the list does not move
 * - E2E-MAP-008: without JavaScript there is no map and the list has the page
 * - E2E-MAP-009: accessibility with the map on screen; what the keyboard reaches
 * - E2E-MAP-010: a stop without a position whose name has nowhere to break does not widen the map
 */

const WIDE = { width: 1280, height: 800 };
const PHONE = { width: 390, height: 844 };
const WCAG_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

/** The trip starts this many days from today: far enough that no forecast is asked for. */
const AHEAD = 20;
const dayIso = (day: number) => localDay(AHEAD + day - 1).iso;

type Stop = Parameters<typeof addStopThroughForm>[2];

/** Around Asakusa; the first leg is walked, the second is not. */
const DAY_ONE: Array<Omit<Stop, 'date'> & { day: number }> = [
  { name: '淺草寺', day: 1, latitude: 35.7148, longitude: 139.7967 },
  { name: '晴空塔', day: 1, latitude: 35.7101, longitude: 139.8107, transportMode: 'WALKING' },
  { name: '上野公園', day: 1, latitude: 35.7141, longitude: 139.7741, transportMode: 'TRANSIT' },
];

async function makeTrip(page: Page, stops = DAY_ONE): Promise<string> {
  await authenticateTestUser(page, { email: uniqueEmail('map'), name: '小美' });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: AHEAD, endOffset: AHEAD + 3 });
  for (const { day, ...stop } of stops) {
    await addStopThroughForm(page, tripId, { ...stop, date: dayIso(day) });
  }
  return tripId;
}

async function openRoute(page: Page, tripId: string, day?: number): Promise<void> {
  await page.goto(`/trips/${tripId}/activities${day ? `?day=${day}` : ''}`);
  await appReady(page);
}

/** Requests for the map's file, from now on. */
function mapFileRequests(page: Page): string[] {
  const seen: string[] = [];
  page.on('request', (request) => {
    if (/\/js\/dist\/map[-.]/.test(new URL(request.url()).pathname)) seen.push(request.url());
  });
  return seen;
}

const box = (page: Page) => page.getByTestId('route-map');
const canvas = (page: Page) => page.getByTestId('route-map-canvas');
const toggle = (page: Page) => page.getByTestId('route-map-toggle');
const pins = (page: Page) => page.getByTestId('route-map-pin');
const pinOf = (page: Page, name: string) => page.locator(`[data-testid="route-map-pin"][title="${name}"]`);
const legs = (page: Page) => canvas(page).locator('path.route-map__leg');
const said = (page: Page) => page.getByTestId('route-map-state');
const rows = (page: Page) => page.getByTestId('route-stop');
const rowOf = (page: Page, name: string) => rows(page).filter({ hasText: name });
/** The numbers on the pins, in the order of the stops they stand for. */
const numbers = async (page: Page, names: string[]) =>
  Promise.all(names.map(async (name) => ((await pinOf(page, name).textContent()) ?? '').trim()));

test.describe('Route map', () => {
  test('E2E-MAP-001: from 1280px the map stands beside the list: numbered stops, lines, credit', async ({ page }) => {
    await page.setViewportSize(WIDE);
    const tripId = await makeTrip(page);
    const asked = mapFileRequests(page);

    // Another page of the trip does not fetch the map
    await page.goto(`/trips/${tripId}`);
    await appReady(page);
    await page.waitForLoadState('networkidle');
    expect(asked).toHaveLength(0);

    await openRoute(page, tripId);
    await expect(pins(page)).toHaveCount(3);
    expect(asked).toHaveLength(1);
    expect(await numbers(page, ['淺草寺', '晴空塔', '上野公園'])).toEqual(['1', '2', '3']);
    await expect(pinOf(page, '晴空塔')).toHaveAttribute('aria-label', '第 2 站：晴空塔');

    // A line to the next stop; the walked one is dashed, as on the list's rail
    await expect(legs(page)).toHaveCount(2);
    await expect(canvas(page).locator('path.route-map__leg--walk')).toHaveCount(1);
    expect(await canvas(page).locator('path.route-map__leg--walk').evaluate((path) => getComputedStyle(path).strokeDasharray)).not.toBe('none');
    await expect(page.getByTestId('route-map-note')).toHaveText('連線是站與站之間的直線，不是實際走的路線。');

    // Every stop is in view, and the tiles are credited
    for (const name of ['淺草寺', '晴空塔', '上野公園']) await expect(pinOf(page, name)).toBeInViewport();
    await expect(canvas(page)).toHaveAttribute('data-tiles', 'ok');
    await expect(canvas(page).locator('.leaflet-control-attribution')).toContainText('OpenStreetMap');
    await expect(canvas(page).locator('.leaflet-control-attribution a')).toHaveAttribute('href', 'https://www.openstreetmap.org/copyright');
    await expect(page.getByTestId('route-map-tiles-note')).toBeHidden();

    // At the right edge, as wide as a panel; the page keeps clear of it and does not scroll sideways
    const place = (await box(page).boundingBox())!;
    expect(Math.round(place.x)).toBe(WIDE.width - 400);
    expect(Math.round(place.height)).toBe(WIDE.height);
    const main = (await page.getByTestId('route-day').boundingBox())!;
    expect(main.x + main.width).toBeLessThanOrEqual(place.x);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    await expect(toggle(page)).toBeHidden();
  });

  test('E2E-MAP-002: below 1280px it is closed and nothing is fetched until it is opened', async ({ page }) => {
    await page.setViewportSize(PHONE);
    const tripId = await makeTrip(page);
    const asked = mapFileRequests(page);
    const tiles: string[] = [];
    page.on('request', (request) => {
      if (request.url().includes('tile.openstreetmap.org')) tiles.push(request.url());
    });

    await openRoute(page, tripId);
    await page.waitForLoadState('networkidle');
    await expect(toggle(page)).toBeVisible();
    await expect(toggle(page)).toHaveAttribute('aria-expanded', 'false');
    await expect(canvas(page)).toBeHidden();
    expect(asked).toHaveLength(0);
    expect(tiles).toHaveLength(0);
    // Above the day's stops
    expect((await box(page).boundingBox())!.y).toBeLessThan((await page.getByTestId('route-day').boundingBox())!.y);

    await toggle(page).click();
    await expect(toggle(page)).toHaveAttribute('aria-expanded', 'true');
    await expect(pins(page)).toHaveCount(3);
    expect(asked).toHaveLength(1);
    // The pins are drawn before the box has its size; the tiles are asked for once it has one
    await expect.poll(() => tiles.length).toBeGreaterThan(0);
    for (const name of ['淺草寺', '晴空塔', '上野公園']) await expect(pinOf(page, name)).toBeInViewport();
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);

    await toggle(page).click();
    await expect(canvas(page)).toBeHidden();
    await toggle(page).click();
    await expect(pins(page)).toHaveCount(3);
    expect(asked).toHaveLength(1);

    // Left open: open on the next page of this tab too
    await page.reload();
    await appReady(page);
    await expect(toggle(page)).toHaveAttribute('aria-expanded', 'true');
    await expect(pins(page)).toHaveCount(3);
  });

  test('E2E-MAP-003: a pin chosen on the map marks its row; a row marks its pin', async ({ page }) => {
    await page.setViewportSize(WIDE);
    const tripId = await makeTrip(page);
    await openRoute(page, tripId);
    await expect(pins(page)).toHaveCount(3);

    await pinOf(page, '晴空塔').click();
    const row = rowOf(page, '晴空塔');
    await expect(row).toHaveAttribute('data-picked', '');
    await expect(row).toBeInViewport();
    await expect(row.locator('a.ui-stop__text')).toBeFocused();
    // The row has focus, so its pin stands out too
    await expect(pinOf(page, '晴空塔')).toHaveClass(/is-active/);
    // The mark is for a moment; the address and the sheet are untouched
    await expect(row).not.toHaveAttribute('data-picked', /.*/);
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);

    // Focus on another row
    await rowOf(page, '上野公園').locator('a.ui-stop__text').focus();
    await expect(pinOf(page, '上野公園')).toHaveClass(/is-active/);
    await expect(pinOf(page, '晴空塔')).not.toHaveClass(/is-active/);

    // The pointer over a row (not on touch screens, which have none)
    await rowOf(page, '淺草寺').hover();
    await expect(pinOf(page, '淺草寺')).toHaveClass(/is-active/);
    await expect(pinOf(page, '上野公園')).not.toHaveClass(/is-active/);
  });

  test('E2E-MAP-004: the map follows the list: another day, a new order, a stop removed', async ({ page }) => {
    await page.setViewportSize(WIDE);
    const tripId = await makeTrip(page, [...DAY_ONE, { name: '築地市場', day: 2, latitude: 35.6655, longitude: 139.7707 }]);
    const asked = mapFileRequests(page);
    await openRoute(page, tripId);
    await expect(pins(page)).toHaveCount(3);

    // Another day: its stops, brought into view
    await page.locator('#route-tab-2').click();
    await expect(pins(page)).toHaveCount(1);
    await expect(pinOf(page, '築地市場')).toHaveText('1');
    await expect(pinOf(page, '築地市場')).toBeInViewport();
    await expect(legs(page)).toHaveCount(0);

    await page.locator('#route-tab-1').click();
    await expect(pins(page)).toHaveCount(3);
    await expect(legs(page)).toHaveCount(2);

    // A new order: the numbers follow at once; the walked leg now starts somewhere else
    // (the handle shows 上移／下移)
    await rowOf(page, '淺草寺').locator('[data-sortable-handle]').click();
    await rowOf(page, '淺草寺').locator('[data-sortable-down]').click();
    await expect(pinOf(page, '淺草寺')).toHaveText('2');
    await expect(pinOf(page, '晴空塔')).toHaveText('1');
    await expect(pinOf(page, '上野公園')).toHaveText('3');
    await expect(legs(page)).toHaveCount(2);

    // A stop removed (htmx replaces the day)
    await rowOf(page, '上野公園').locator('a.ui-stop__text').click();
    await page.getByTestId('stop-delete').click();
    await page.getByTestId('confirm-dialog-confirm').click();
    await expect(rows(page)).toHaveCount(2);
    await expect(pins(page)).toHaveCount(2);
    await expect(legs(page)).toHaveCount(1);
    await expect(pinOf(page, '上野公園')).toHaveCount(0);

    // One file, one map, all along
    expect(asked).toHaveLength(1);
    await expect(canvas(page).locator('.leaflet-map-pane')).toHaveCount(1);
  });

  test('E2E-MAP-005: tiles that do not arrive, a file that does not arrive: the stops, the list', async ({ page }) => {
    await page.setViewportSize(WIDE);
    const tripId = await makeTrip(page);

    // No tile arrives: the stops and the lines are drawn all the same, and the page says so
    await page.route(/^https:\/\/tile\.openstreetmap\.org\//, (route) => route.abort());
    await openRoute(page, tripId);
    await expect(pins(page)).toHaveCount(3);
    await expect(legs(page)).toHaveCount(2);
    await expect(canvas(page)).toHaveAttribute('data-tiles', 'failed');
    await expect(page.getByTestId('route-map-tiles-note')).toHaveText('底圖載入不了。站點的相對位置仍然是對的。');
    for (const name of ['淺草寺', '晴空塔', '上野公園']) await expect(pinOf(page, name)).toBeInViewport();
    await page.unroute(/^https:\/\/tile\.openstreetmap\.org\//);

    // The map's file does not arrive: said in words, with a way to ask again; the list is whole
    let refuse = true;
    await page.route(/\/js\/dist\/map[-.][^/]*$/, (route) => (refuse ? route.abort() : route.continue()));
    await openRoute(page, tripId);
    await expect(said(page)).toHaveText('地圖載入不了。這天的站點都在清單裡。');
    await expect(page.getByTestId('route-map-retry')).toBeVisible();
    await expect(pins(page)).toHaveCount(0);
    await expect(rows(page)).toHaveCount(3);
    await rowOf(page, '淺草寺').locator('a.ui-stop__text').click();
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
    await page.keyboard.press('Escape');
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);

    refuse = false;
    await page.getByTestId('route-map-retry').click();
    await expect(pins(page)).toHaveCount(3);
    await expect(said(page)).toBeHidden();
    await expect(page.getByTestId('route-map-retry')).toBeHidden();
  });

  // Found by the Bombadil campaign of 2026-12-27: it named a stop without a space
  test('E2E-MAP-010: a stop without a position and with a name that cannot break does not widen the map', async ({ page }) => {
    const name = `p4LLR84~:Xiqo/TFq-${'t5sm7dP=20}m317r4uE8X4sj77CFC1JB9bW'.repeat(2)}`;
    await page.setViewportSize({ width: 320, height: 740 });
    const tripId = await makeTrip(page, [
      { name: '淺草寺', day: 1, latitude: 35.7148, longitude: 139.7967 },
      { name, day: 1 },
    ]);
    await openRoute(page, tripId);
    await toggle(page).click();

    await expect(page.getByTestId('route-map-missing')).toContainText(name);
    expect(await sideways(page)).toBe(0);
    const [frame, card] = [await canvas(page).boundingBox(), await box(page).boundingBox()];
    expect(frame!.x + frame!.width).toBeLessThanOrEqual(card!.x + card!.width);
  });

  test('E2E-MAP-006: a stop without a position is listed apart; a day with nothing to draw', async ({ page }) => {
    await page.setViewportSize(WIDE);
    const tripId = await makeTrip(page, [
      { name: '淺草寺', day: 1, latitude: 35.7148, longitude: 139.7967 },
      { name: '巷口的麵店', day: 1 },
      { name: '晴空塔', day: 1, latitude: 35.7101, longitude: 139.8107 },
      { name: '上野公園', day: 1, latitude: 35.7141, longitude: 139.7741 },
      { name: '朋友家', day: 2 },
    ]);
    const asked = mapFileRequests(page);

    // A day whose stops have no position: said in words, and no map is fetched for it
    await openRoute(page, tripId, 2);
    await expect(said(page)).toHaveText('這天的站點都沒有位置，沒辦法畫在地圖上。');
    await expect(page.getByTestId('route-map-missing')).toBeHidden();
    // No line is drawn, so nothing is said about lines
    await expect(page.getByTestId('route-map-note')).toBeHidden();
    // A day without stops
    await page.locator('#route-tab-3').click();
    await expect(said(page)).toHaveText('這天還沒有站點。');
    await page.waitForLoadState('networkidle');
    expect(asked).toHaveLength(0);

    // A day with both: the stop keeps its number and is named under the map; the line
    // does not pass through a stop whose place is unknown
    await page.locator('#route-tab-1').click();
    await expect(pins(page)).toHaveCount(3);
    await expect(said(page)).toBeHidden();
    expect(await numbers(page, ['淺草寺', '晴空塔', '上野公園'])).toEqual(['1', '3', '4']);
    await expect(page.getByTestId('route-map-missing')).toBeVisible();
    await expect(page.getByTestId('route-map-missing').locator('li')).toHaveText(['第 2 站　巷口的麵店']);
    await expect(legs(page)).toHaveCount(1);

    // Back to the day with nothing to draw: the map stays, empty, and says why
    await page.locator('#route-tab-2').click();
    await expect(pins(page)).toHaveCount(0);
    await expect(said(page)).toHaveText('這天的站點都沒有位置，沒辦法畫在地圖上。');
  });

  test('E2E-MAP-007: a stop\'s panel comes to stand in front of the map; the list does not move', async ({ page }) => {
    await page.setViewportSize(WIDE);
    const tripId = await makeTrip(page);
    await openRoute(page, tripId);
    await expect(pins(page)).toHaveCount(3);
    const row = rowOf(page, '淺草寺');
    const before = (await row.boundingBox())!;

    await row.locator('a.ui-stop__text').click();
    const sheet = page.getByTestId('route-sheet');
    await expect(sheet).toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('stop-detail')).toBeVisible();
    await expect.poll(() => sheet.evaluate((el: HTMLElement) => el.style.getPropertyValue('--sheet-offset'))).toBe('0px');
    const during = (await row.boundingBox())!;
    expect(during).toEqual(before);
    // The panel is where the map is
    const panel = (await sheet.locator('.ui-sheet__panel').boundingBox())!;
    expect(Math.round(panel.x)).toBe(Math.round((await box(page).boundingBox())!.x));
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);

    await page.keyboard.press('Escape');
    await expect(sheet).not.toHaveAttribute('data-open', /.*/);
    await expect(sheet).toBeHidden();
    expect((await row.boundingBox())!).toEqual(before);
    await expect(pinOf(page, '淺草寺')).toBeInViewport();

    // Narrower than 1280px: the map is a block above the list, opened by the reader, and
    // keeps its stops when the window changes
    await page.setViewportSize({ width: 1100, height: 800 });
    await expect(toggle(page)).toBeVisible();
    await expect(canvas(page)).toBeHidden();
    await toggle(page).click();
    await expect(pins(page)).toHaveCount(3);
    for (const name of ['淺草寺', '晴空塔', '上野公園']) await expect(pinOf(page, name)).toBeInViewport();
    await page.setViewportSize(WIDE);
    await expect(toggle(page)).toBeHidden();
    for (const name of ['淺草寺', '晴空塔', '上野公園']) await expect(pinOf(page, name)).toBeInViewport();
  });

  test('E2E-MAP-008: without JavaScript there is no map and the list has the page', async ({ page, browser, baseURL }) => {
    const tripId = await makeTrip(page);
    const plain = await browser.newContext({
      baseURL,
      viewport: WIDE,
      javaScriptEnabled: false,
      storageState: await page.context().storageState(),
    });
    await prepareContext(plain);
    try {
      const plainPage = await plain.newPage();
      await plainPage.goto(`/trips/${tripId}/activities`);
      await expect(plainPage.getByTestId('route-stop')).toHaveCount(3);
      await expect(plainPage.getByTestId('route-map')).toBeHidden();
      expect(await plainPage.evaluate(() => getComputedStyle(document.body).paddingRight)).toBe('0px');
    } finally {
      await plain.close();
    }
  });

  test('E2E-MAP-009: accessibility with the map on screen; what the keyboard reaches', async ({ page }) => {
    // axe fetches the stylesheet of the fonts itself, which the policy refuses
    toolMayBeRefused(/^connect-src: https:\/\/fonts\.googleapis\.com\//);
    await page.setViewportSize(WIDE);
    const tripId = await makeTrip(page);
    await openRoute(page, tripId);
    await expect(pins(page)).toHaveCount(3);
    await expect(canvas(page)).toHaveAttribute('data-tiles', 'ok');

    const violations = async (state: string) =>
      (await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze()).violations.map(
        (v) => `${state}: ${v.id} ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`
      );
    const found = await violations('beside the list');

    // The controls say what they do, in the page's language, and are large enough to press
    const zoomIn = canvas(page).locator('.leaflet-control-zoom-in');
    await expect(zoomIn).toHaveAccessibleName('放大');
    await expect(canvas(page).locator('.leaflet-control-zoom-out')).toHaveAccessibleName('縮小');
    await expect(page.getByTestId('route-map-fit')).toHaveText('全部站點');
    const size = (await zoomIn.boundingBox())!;
    expect(Math.min(size.width, size.height)).toBeGreaterThanOrEqual(44);
    await expect(canvas(page)).toHaveAttribute('role', 'region');
    await expect(canvas(page)).toHaveAttribute('aria-label', /地圖/);
    await expect(box(page)).toHaveAccessibleName('地圖');
    // A pin is a picture of a stop, not a control: the list is the way to a stop
    expect(await pins(page).evaluateAll((all) => all.every((pin) => (pin as HTMLElement).tabIndex < 0))).toBe(true);

    // Moved away with the keyboard, 全部站點 brings every stop back
    await canvas(page).focus();
    for (let i = 0; i < 12; i++) await page.keyboard.press('ArrowRight');
    await expect(pinOf(page, '上野公園')).not.toBeInViewport();
    await page.getByTestId('route-map-fit').click();
    for (const name of ['淺草寺', '晴空塔', '上野公園']) await expect(pinOf(page, name)).toBeInViewport();

    await page.emulateMedia({ colorScheme: 'dark' });
    await page.evaluate(() => localStorage.setItem('theme', 'dark'));
    await page.reload();
    await expect(pins(page)).toHaveCount(3);
    await expect(canvas(page)).toHaveAttribute('data-tiles', 'ok');
    found.push(...(await violations('dark')));

    await page.setViewportSize(PHONE);
    await toggle(page).click();
    await expect(pins(page)).toHaveCount(3);
    found.push(...(await violations('opened on a phone')));
    expect(found).toEqual([]);
  });
});
