import type { Locator, Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { createTestTodo, createTestTrip } from '../fixtures/test-setup';

/**
 * The two navigation bars (UI refactor 2.4; docs/ui-design-guide.md, section 5).
 *
 * Every signed-in page shows one of two bars, rendered by the layout
 * (templates/fragments/nav.html, <wego-nav>):
 *   global   行程 · 花費 · 文件 · 我的
 *   trip     總覽 · 路線 · 花費 · 文件 · 待辦
 *
 * Test ID mapping:
 * - E2E-NAV-001: from each of the five trip pages the bar leads to the other four
 * - E2E-NAV-002: every page marks exactly one item as current, sub-pages the one they belong to
 * - E2E-NAV-003: the global bar leads to its four pages
 * - E2E-NAV-004: the trip page's back button leads to the trip list; /dashboard leads there too
 * - E2E-NAV-005: a bar floating at the bottom on a phone, a rail on the left on a desktop
 * - E2E-NAV-006: the bar never covers the end of a page or a form's buttons
 * - E2E-NAV-007: the indicator moves to the tapped item before the next page arrives
 * - E2E-NAV-008: on a phone the bar folds to icons while scrolling down and opens on the way up
 * - E2E-NAV-009: pages outside the product have no bar; the demo trip's bar stays in the demo
 * - E2E-NAV-010: without JavaScript the links and the current item still show
 * - E2E-NAV-011: what the product is for is said in a card on the trip list until it is closed
 */

const PHONE = { width: 390, height: 844 };
const DESKTOP = { width: 1280, height: 800 };

const TRIP_ITEMS = ['overview', 'activities', 'expenses', 'documents', 'todos'] as const;
type TripItem = (typeof TRIP_ITEMS)[number];

const tripPath = (tripId: string, item: TripItem) => (item === 'overview' ? `/trips/${tripId}` : `/trips/${tripId}/${item}`);

async function signIn(page: Page): Promise<void> {
  await authenticateTestUser(page, { email: uniqueEmail('nav'), name: 'Nav Tester' });
}

async function signInWithTrip(page: Page): Promise<string> {
  await signIn(page);
  return createTestTrip(page);
}

/** The items marked as current on the page: there must be exactly one. */
async function currentItems(page: Page): Promise<string[]> {
  return page
    .locator('wego-nav .ui-nav__item[aria-current="page"]')
    .evaluateAll((items) => items.map((item) => item.getAttribute('data-testid') ?? ''));
}

async function expectCurrent(page: Page, kind: 'global' | 'trip', item: string): Promise<void> {
  await expect(page.locator('wego-nav')).toHaveCount(1);
  await expect(page.getByTestId(`nav-${kind}`)).toBeVisible();
  expect(await currentItems(page)).toEqual([`nav-${kind}-${item}`]);
}

const box = async (locator: Locator) => {
  const rect = await locator.boundingBox();
  if (!rect) throw new Error('element has no box');
  return rect;
};

test.describe('Navigation', () => {
  test('E2E-NAV-001: each trip page leads to the other four', async ({ page }) => {
    test.slow(); // 20 page loads
    const tripId = await signInWithTrip(page);

    for (const from of TRIP_ITEMS) {
      for (const to of TRIP_ITEMS) {
        if (to === from) continue;
        await page.goto(tripPath(tripId, from));
        await page.getByTestId(`nav-trip-${to}`).click();
        await page.waitForURL((url) => url.pathname === tripPath(tripId, to));
        await expectCurrent(page, 'trip', to);
      }
    }
  });

  test('E2E-NAV-002: one current item on every page; a sub-page marks the item it belongs to', async ({ page }) => {
    const tripId = await signInWithTrip(page);

    const pages: [string, 'global' | 'trip', string][] = [
      ['/trips', 'global', 'trips'],
      ['/trips/create', 'global', 'trips'],
      ['/expenses', 'global', 'expenses'],
      ['/documents', 'global', 'documents'],
      ['/profile', 'global', 'profile'],
      ['/profile/edit', 'global', 'profile'],
      [`/trips/${tripId}`, 'trip', 'overview'],
      [`/trips/${tripId}/edit`, 'trip', 'overview'],
      [`/trips/${tripId}/members`, 'trip', 'overview'],
      [`/trips/${tripId}/activities`, 'trip', 'activities'],
      [`/trips/${tripId}/activities/new`, 'trip', 'activities'],
      [`/trips/${tripId}/expenses`, 'trip', 'expenses'],
      [`/trips/${tripId}/expenses/create`, 'trip', 'expenses'],
      [`/trips/${tripId}/expenses/statistics`, 'trip', 'expenses'],
      [`/trips/${tripId}/settlement`, 'trip', 'expenses'],
      [`/trips/${tripId}/personal-expenses/create`, 'trip', 'expenses'],
      [`/trips/${tripId}/documents`, 'trip', 'documents'],
      [`/trips/${tripId}/documents/new`, 'trip', 'documents'],
      [`/trips/${tripId}/todos`, 'trip', 'todos'],
    ];

    for (const [path, kind, item] of pages) {
      await page.goto(path);
      await expect(page, `${path} must not redirect`).toHaveURL(new RegExp(`${path.replace(/[/]/g, '\\/')}$`));
      await expectCurrent(page, kind, item);
      // The bar is a landmark with a name, and the items are named by their labels
      await expect(page.getByRole('navigation', { name: kind === 'trip' ? '行程內導覽' : '全站導覽' })).toBeVisible();
    }

    // The labels use the product's words
    await page.goto(`/trips/${tripId}`);
    await expect(page.getByTestId('nav-trip').locator('.ui-nav__label')).toHaveText(['總覽', '路線', '花費', '文件', '待辦']);
    await page.goto('/trips');
    await expect(page.getByTestId('nav-global').locator('.ui-nav__label')).toHaveText(['行程', '花費', '文件', '我的']);
  });

  test('E2E-NAV-003: the global bar leads to its four pages', async ({ page }) => {
    await signIn(page);
    await page.goto('/profile');

    for (const [item, path] of [['trips', '/trips'], ['expenses', '/expenses'], ['documents', '/documents'], ['profile', '/profile']]) {
      await page.getByTestId(`nav-global-${item}`).click();
      await page.waitForURL((url) => url.pathname === path);
      await expectCurrent(page, 'global', item);
    }

    // Keyboard: Enter on a focused item follows it
    await page.getByTestId('nav-global-trips').focus();
    await page.keyboard.press('Enter');
    await page.waitForURL((url) => url.pathname === '/trips');
  });

  test('E2E-NAV-004: back from a trip leads to the trip list; /dashboard leads there too', async ({ page }) => {
    const tripId = await signInWithTrip(page);

    await page.goto(`/trips/${tripId}`);
    await page.getByTestId('nav-back').click();
    await page.waitForURL((url) => url.pathname === '/trips');
    await expect(page.getByTestId('trip-list-page')).toBeVisible();
    await expect(page.getByTestId('trip-list-greeting')).toContainText('Nav Tester');
    await expect(page.getByTestId('trip-card').first()).toBeVisible();

    // The dashboard was merged into the trip list; old links and bookmarks still arrive
    await page.goto('/dashboard');
    await expect(page).toHaveURL(/\/trips$/);
    await expectCurrent(page, 'global', 'trips');
  });

  test('E2E-NAV-005: a bar at the bottom on a phone, a rail on the left on a desktop', async ({ page }) => {
    const tripId = await signInWithTrip(page);

    // Phone
    await page.setViewportSize(PHONE);
    await page.goto(`/trips/${tripId}/todos`);
    await expect(page.locator('wego-nav')).toHaveAttribute('data-ready', '');
    let bar = await box(page.getByTestId('nav-trip'));
    expect(bar.y + bar.height).toBeGreaterThan(PHONE.height - 40);
    expect(bar.y + bar.height).toBeLessThanOrEqual(PHONE.height);
    // Centred, inside the screen
    expect(Math.abs(bar.x + bar.width / 2 - PHONE.width / 2)).toBeLessThan(2);
    expect(bar.x).toBeGreaterThanOrEqual(0);
    expect(bar.x + bar.width).toBeLessThanOrEqual(PHONE.width);
    await expect(page.getByTestId('nav-trip-brand')).toBeHidden();
    // Every item is a touch target of at least 44px, with its label showing
    for (const item of TRIP_ITEMS) {
      const rect = await box(page.getByTestId(`nav-trip-${item}`));
      expect(rect.height).toBeGreaterThanOrEqual(44);
      expect(rect.width).toBeGreaterThanOrEqual(44);
      await expect(page.getByTestId(`nav-trip-${item}`).locator('.ui-nav__label')).toBeVisible();
    }
    // The page does not scroll sideways
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(PHONE.width);

    // Desktop
    await page.setViewportSize(DESKTOP);
    await page.goto(`/trips/${tripId}/todos`);
    const rail = await box(page.locator('wego-nav'));
    expect(rail.x).toBe(0);
    expect(rail.y).toBe(0);
    expect(rail.height).toBe(DESKTOP.height);
    expect(rail.width).toBeLessThan(220);
    // The mark and the name: the name is the link's text, the mark is decoration
    const brand = page.getByTestId('nav-trip-brand');
    await expect(brand).toBeVisible();
    await expect(brand).toHaveText('Plan Pin');
    await expect(brand).toHaveAccessibleName('Plan Pin');
    await expect(brand.locator('svg.ui-mark')).toHaveAttribute('aria-hidden', 'true');
    const brandBox = await box(brand);
    expect(brandBox.height).toBeGreaterThanOrEqual(44);
    // Items are stacked
    const first = await box(page.getByTestId('nav-trip-overview'));
    const second = await box(page.getByTestId('nav-trip-activities'));
    expect(second.y).toBeGreaterThanOrEqual(first.y + first.height);
    // The page content starts to the right of the rail
    const main = await box(page.locator('#main-content'));
    expect(main.x).toBeGreaterThanOrEqual(rail.x + rail.width);
    bar = await box(page.getByTestId('nav-trip'));
    expect(bar.x + bar.width).toBeLessThanOrEqual(rail.width);
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(DESKTOP.width);
  });

  test('E2E-NAV-006: the bar does not cover the end of a page or a form\'s buttons', async ({ page }) => {
    const tripId = await signInWithTrip(page);
    for (let i = 1; i <= 12; i++) {
      await createTestTodo(page, tripId, `待辦 ${i}`);
    }
    await page.setViewportSize(PHONE);

    // A long list: scrolled to the end, the last row is above the bar
    await page.goto(`/trips/${tripId}/todos`);
    await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight));
    await expect.poll(() => page.evaluate(() => Math.ceil(window.scrollY + window.innerHeight) >= document.documentElement.scrollHeight)).toBe(true);
    const lastRow = await box(page.getByTestId('todo-row').last());
    const bar = await box(page.getByTestId('nav-trip'));
    expect(lastRow.y + lastRow.height).toBeLessThanOrEqual(bar.y);

    // A form is in a sheet that lies over the bar: its buttons can be pressed, on a phone …
    await page.goto(`/trips/${tripId}/personal-expenses/create`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expect(page.locator('#route-sheet')).toHaveAttribute('data-open', '');
    const save = page.getByTestId('personal-save');
    await save.scrollIntoViewIfNeeded();
    const saveBox = await box(save);
    expect(saveBox.y + saveBox.height).toBeLessThanOrEqual(PHONE.height);
    await save.click({ trial: true });
    // … no page has a bar of its own fixed to the bottom edge any more
    await expect(page.locator('.ui-page-bar')).toHaveCount(0);

    // … and on a desktop, where the sheet is a panel on the other side from the rail
    await page.setViewportSize(DESKTOP);
    await page.goto(`/trips/${tripId}/personal-expenses/create`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    const rail = await box(page.locator('wego-nav'));
    const panel = await box(page.locator('#route-sheet .ui-sheet__panel'));
    expect(panel.x).toBeGreaterThanOrEqual(rail.x + rail.width);
    await page.getByTestId('personal-save').click({ trial: true });
  });

  test('E2E-NAV-007: the indicator moves to the tapped item before the next page arrives', async ({ page }) => {
    const tripId = await signInWithTrip(page);
    await page.setViewportSize(PHONE);
    await page.goto(`/trips/${tripId}`);
    await expect(page.locator('wego-nav')).toHaveAttribute('data-ready', '');

    const thumb = page.locator('wego-nav .ui-nav__thumb');
    const overview = await box(page.getByTestId('nav-trip-overview'));
    const start = await box(thumb);
    // The indicator starts on the current item
    expect(Math.abs(start.x - overview.x)).toBeLessThan(2);
    expect(Math.abs(start.width - overview.width)).toBeLessThan(2);
    await expect(page.getByTestId('nav-trip-overview')).toHaveAttribute('data-on', '');

    // Stop the first tap from leaving the page, so what the bar does by itself can be seen.
    // The listener is on the document: it runs after the bar's own.
    await page.evaluate(() => {
      document.addEventListener('click', (event) => event.preventDefault(), { once: true });
    });
    await page.getByTestId('nav-trip-expenses').click();
    await expect(page.getByTestId('nav-trip-expenses')).toHaveAttribute('data-on', '');
    await expect(page.getByTestId('nav-trip-overview')).not.toHaveAttribute('data-on', '');
    const expenses = await box(page.getByTestId('nav-trip-expenses'));
    await expect.poll(async () => Math.abs((await box(thumb)).x - expenses.x)).toBeLessThan(2);
    // Still on the first page, whose item is still the current one for assistive technology
    expect(new URL(page.url()).pathname).toBe(`/trips/${tripId}`);
    expect(await currentItems(page)).toEqual(['nav-trip-overview']);

    // A tap that opens a new tab leaves the indicator where it is
    await page.evaluate(() => {
      document.addEventListener('click', (event) => event.preventDefault(), { once: true });
    });
    await page.getByTestId('nav-trip-todos').click({ modifiers: ['ControlOrMeta'] });
    await expect(page.getByTestId('nav-trip-expenses')).toHaveAttribute('data-on', '');

    // The second tap goes through
    await page.getByTestId('nav-trip-expenses').click();
    await page.waitForURL((url) => url.pathname === `/trips/${tripId}/expenses`);
    await expectCurrent(page, 'trip', 'expenses');
  });

  test('E2E-NAV-008: on a phone the bar folds while scrolling down and opens on the way up', async ({ page }) => {
    const tripId = await signInWithTrip(page);
    for (let i = 1; i <= 12; i++) {
      await createTestTodo(page, tripId, `待辦 ${i}`);
    }
    const nav = page.locator('wego-nav');
    const label = page.getByTestId('nav-trip-todos').locator('.ui-nav__label');
    const scrollTo = (y: number) => page.evaluate((top) => window.scrollTo(0, top), y);

    await page.setViewportSize(PHONE);
    await page.goto(`/trips/${tripId}/todos`);
    await expect(nav).toHaveAttribute('data-ready', '');
    await expect(nav).not.toHaveAttribute('data-compact', '');
    await expect(label).toBeVisible();

    await scrollTo(300);
    await expect(nav).toHaveAttribute('data-compact', '');
    await expect(label).toBeHidden();
    // Folded, an item is still a 44px target and still named
    const folded = await box(page.getByTestId('nav-trip-todos'));
    expect(folded.height).toBeGreaterThanOrEqual(44);
    expect(folded.width).toBeGreaterThanOrEqual(44);
    await expect(page.getByRole('link', { name: '待辦', exact: true })).toBeVisible();
    // The indicator follows the smaller item
    const thumb = page.locator('wego-nav .ui-nav__thumb');
    await expect.poll(async () => Math.abs((await box(thumb)).x - (await box(page.getByTestId('nav-trip-todos'))).x)).toBeLessThan(2);

    await scrollTo(120);
    await expect(nav).not.toHaveAttribute('data-compact', '');
    await expect(label).toBeVisible();

    // The rail on a desktop does not fold
    await page.setViewportSize({ width: DESKTOP.width, height: 500 });
    await page.goto(`/trips/${tripId}/todos`);
    await scrollTo(300);
    await page.waitForTimeout(150);
    await expect(label).toBeVisible();
  });

  test('E2E-NAV-009: no bar outside the product; the demo bar stays in the demo', async ({ page }) => {
    for (const path of ['/', '/login']) {
      await page.goto(path);
      await expect(page.locator('wego-nav')).toHaveCount(0);
      await expect(page.locator('body')).toHaveAttribute('data-nav', 'none');
    }

    await page.goto('/demo/trip');
    await expectCurrent(page, 'trip', 'overview');
    for (const [item, path] of [['activities', '/demo/trip/activities'], ['expenses', '/demo/trip/expenses'], ['documents', '/demo/trip/documents'], ['todos', '/demo/trip/todos'], ['overview', '/demo/trip']]) {
      await page.getByTestId(`nav-trip-${item}`).click();
      await page.waitForURL((url) => url.pathname === path);
      await expectCurrent(page, 'trip', item);
    }
  });

  test('E2E-NAV-010: without JavaScript the links and the current item still show', async ({ browser, baseURL }) => {
    const context = await browser.newContext({ javaScriptEnabled: false, viewport: PHONE, baseURL });
    await prepareContext(context);
    const page = await context.newPage();
    try {
      // The component page wears the demo trip's bar and needs no login
      await page.goto('/dev/ui');
      await expect(page.locator('wego-nav')).not.toHaveAttribute('data-ready', '');
      await expect(page.getByTestId('nav-trip').locator('.ui-nav__item')).toHaveCount(5);
      expect(await currentItems(page)).toEqual(['nav-trip-overview']);

      // The current item is told apart by more than the script's indicator
      const colours = await page.evaluate(() => {
        const background = (id: string) =>
          getComputedStyle(document.querySelector(`[data-testid="${id}"]`) as Element).backgroundColor;
        return { current: background('nav-trip-overview'), other: background('nav-trip-activities') };
      });
      expect(colours.current).not.toBe(colours.other);

      await page.getByTestId('nav-trip-activities').click();
      await page.waitForURL((url) => url.pathname === '/demo/trip/activities');
      expect(await currentItems(page)).toEqual(['nav-trip-activities']);
    } finally {
      await context.close();
    }
  });

  test('E2E-NAV-011: what the product is for is said on the trip list until it is closed', async ({ browser, baseURL }) => {
    // This used to be a three-step tour over the page; it is a card in the page now, and
    // the server remembers that it was closed (trip.spec.ts has the same without JavaScript)
    const context = await browser.newContext({ viewport: PHONE, baseURL });
    await prepareContext(context, { intro: true });
    const page = await context.newPage();
    try {
      await signIn(page);
      await page.goto('/trips');
      const card = page.getByTestId('trip-intro');
      await expect(card).toBeVisible();
      await expect(card).toContainText('路線');
      await expect(card).toContainText('花費');
      // A card in the page, not a layer over it: the bar and the page's button work at once
      await page.getByTestId('nav-global-profile').click({ trial: true });
      await page.getByTestId('trip-create').click({ trial: true });

      const close = page.getByTestId('trip-intro-close');
      await expect(close).toHaveAccessibleName('關閉說明');
      const size = await box(close);
      expect(Math.round(size.width)).toBeGreaterThanOrEqual(36);
      await close.click();
      await expect(card).toHaveCount(0);
      // Closing it did not load the page again
      await expect(page).toHaveURL(/\/trips$/);

      // Closed once: it does not come back
      await page.reload();
      await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
      await expect(page.getByTestId('trip-list-page')).toBeVisible();
      await expect(card).toHaveCount(0);
    } finally {
      await context.close();
    }
  });
});
