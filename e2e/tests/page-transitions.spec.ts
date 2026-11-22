import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { createTestTrip } from '../fixtures/test-setup';

/**
 * Page transitions between documents (UI refactor 2.5; docs/ui-design-guide.md, section 8;
 * src/main/frontend/src/page-transition.css and js/page-transition.entry.js).
 *
 * A browser with cross-document view transitions (Chrome 126, Safari 18.2) animates a
 * change of page; any other browser just changes the page. Both are correct, so each test
 * asks the browser what it can do and checks the matching behaviour.
 *
 * Test ID mapping:
 * - E2E-VT-001: pages opt in with CSS; the old <meta name="view-transition"> is gone
 * - E2E-VT-002: between items of the trip bar the content moves forward or back; the bar stays
 * - E2E-VT-003: between items of the global bar likewise; between the two bars it cross-fades
 * - E2E-VT-004: a trip card and the header of its trip page are shared, there and back
 * - E2E-VT-005: with reduced motion the page just changes
 * - E2E-VT-006: the page is usable as soon as it has arrived
 */

type Seen = { transition: boolean; types: string[]; layers: string[] };

declare global {
  interface Window {
    __vt?: { transition: ViewTransition | null; layers: string[] };
  }
}

/** Records, on every page of this tab, whether it arrived with a transition and what moved. */
async function watchTransitions(page: Page): Promise<void> {
  await page.addInitScript(() => {
    window.addEventListener('pagereveal', (event) => {
      const transition = (event as Event & { viewTransition: ViewTransition | null }).viewTransition;
      window.__vt = { transition, layers: [] };
      // The layers exist once the transition is ready: read which elements got one
      transition?.ready.then(
        () => {
          window.__vt!.layers = document
            .getAnimations()
            .map((animation) => (animation.effect as KeyframeEffect | null)?.pseudoElement ?? '')
            .filter((name) => name.startsWith('::view-transition'));
        },
        () => {}
      );
    });
  });
}

/** What the page that is showing now arrived with (after its transition has ended). */
async function seen(page: Page): Promise<Seen> {
  // `pagereveal` comes with the first frame, which can be later than the scripts and even
  // than `load` when the machine is busy
  // (a browser without the event never gets there: it has no transitions either)
  await page.waitForFunction(() => window.__vt !== undefined || !('onpagereveal' in window));
  return page.evaluate(async () => {
    const record = window.__vt;
    if (!record?.transition) return { transition: false, types: [], layers: [] };
    await record.transition.finished.catch(() => {});
    return { transition: true, types: [...record.transition.types], layers: record.layers };
  });
}

const canTransition = (page: Page) =>
  page.evaluate(() => 'CSSViewTransitionRule' in window && 'onpagereveal' in window);

async function signInWithTrip(page: Page): Promise<string> {
  await authenticateTestUser(page, { email: uniqueEmail('vt'), name: 'Transition Tester' });
  return createTestTrip(page);
}

/** Follows a link of the page and waits for the next page. */
async function follow(page: Page, testId: string, url: string | RegExp): Promise<void> {
  await page.getByTestId(testId).first().click();
  await page.waitForURL(url);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

/**
 * Follows a link from the page at `from` and reports what the next page arrived with.
 *
 * A browser may skip a transition when it is short of time (it gives up when taking the
 * picture of the old page or drawing the new one takes too long, which happens while the
 * whole suite runs). That is allowed, and the page still changes; to check the transition
 * itself the step is then taken again from the same page, up to twice.
 */
async function travel(page: Page, from: string, testId: string, url: string, supported: boolean): Promise<Seen> {
  for (let attempt = 0; ; attempt++) {
    if (attempt > 0 || new URL(page.url()).pathname !== from) await page.goto(from);
    await follow(page, testId, url);
    const arrival = await seen(page);
    if (arrival.transition || !supported || attempt === 2) return arrival;
  }
}

test.describe('Page transitions', () => {
  test('E2E-VT-001: pages opt in with CSS; the old meta tag is gone', async ({ page }) => {
    await page.goto('/login');
    await expect(page.locator('meta[name="view-transition"]')).toHaveCount(0);
    // The script that decides direction is in the head and does not wait for the page
    const script = page.locator('head script[src*="page-transition"]');
    await expect(script).toHaveCount(1);
    expect(await script.evaluate((element: HTMLScriptElement) => element.defer || element.async || element.type === 'module')).toBe(false);

    if (!(await canTransition(page))) return;
    const optedIn = await page.evaluate(() =>
      [...document.styleSheets].some((sheet) => {
        const find = (rules: CSSRuleList): boolean =>
          [...rules].some((rule) => rule.constructor.name === 'CSSViewTransitionRule' || ('cssRules' in rule && find((rule as CSSGroupingRule).cssRules)));
        try {
          return find(sheet.cssRules);
        } catch {
          return false; // a style sheet from another origin
        }
      })
    );
    expect(optedIn).toBe(true);
  });

  test('E2E-VT-002: between items of the trip bar the content moves forward or back', async ({ page }) => {
    await watchTransitions(page);
    const tripId = await signInWithTrip(page);
    const trip = `/trips/${tripId}`;
    await page.goto(trip);
    const supported = await canTransition(page);

    // 總覽 → 花費: a later item
    let arrival = await travel(page, trip, 'nav-trip-expenses', `**${trip}/expenses`, supported);
    expect(arrival.transition).toBe(supported);
    if (supported) {
      expect(arrival.types).toEqual(['nav-forward']);
      // The bar is its own layer, apart from the content
      expect(arrival.layers).toContain('::view-transition-group(site-nav)');
      expect(arrival.layers).toContain('::view-transition-new(root)');
    }
    await expect(page.getByTestId('nav-trip-expenses')).toHaveAttribute('aria-current', 'page');

    // 花費 → 路線: an earlier item
    arrival = await travel(page, `${trip}/expenses`, 'nav-trip-activities', `**${trip}/activities`, supported);
    expect(arrival.transition).toBe(supported);
    if (supported) expect(arrival.types).toEqual(['nav-back']);

    // A page inside an item counts as that item: 結算 (花費) → 待辦 is forward.
    // (Not a form's address: those open a sheet over the list, and the bar behind an open
    // sheet cannot be reached.)
    arrival = await travel(page, `${trip}/settlement`, 'nav-trip-todos', `**${trip}/todos`, supported);
    expect(arrival.transition).toBe(supported);
    if (supported) expect(arrival.types).toEqual(['nav-forward']);

    // Back with the browser's button: the way we came, reversed
    await page.goBack();
    await page.waitForURL(`**${trip}/settlement`);
    arrival = await seen(page);
    if (arrival.transition) expect(arrival.types).toEqual(['nav-back']);
  });

  test('E2E-VT-003: the global bar has a direction; between the two bars the page cross-fades', async ({ page }) => {
    await watchTransitions(page);
    const tripId = await signInWithTrip(page);
    await page.goto('/trips');
    const supported = await canTransition(page);

    let arrival = await travel(page, '/trips', 'nav-global-profile', '**/profile', supported);
    expect(arrival.transition).toBe(supported);
    if (supported) expect(arrival.types).toEqual(['nav-forward']);

    arrival = await travel(page, '/profile', 'nav-global-expenses', '**/expenses', supported);
    expect(arrival.transition).toBe(supported);
    if (supported) expect(arrival.types).toEqual(['nav-back']);

    // From the global bar into a trip: a transition, without a direction
    arrival = await travel(page, '/trips', 'trip-card', `**/trips/${tripId}`, supported);
    expect(arrival.transition).toBe(supported);
    expect(arrival.types).toEqual([]);
  });

  test('E2E-VT-004: a trip card and the header of its trip page are shared, there and back', async ({ page }) => {
    await watchTransitions(page);
    const tripId = await signInWithTrip(page);
    await page.goto('/trips');
    const supported = await canTransition(page);
    test.skip(!supported, 'this browser changes pages without a transition');

    const shared = ['::view-transition-group(shared-cover)', '::view-transition-group(shared-title)'];
    const bothSides = (layers: string[], part: string) =>
      layers.includes(`::view-transition-old(shared-${part})`) && layers.includes(`::view-transition-new(shared-${part})`);

    // There: the card that was pressed becomes the header
    let arrival = await travel(page, '/trips', 'trip-card', `**/trips/${tripId}`, supported);
    expect(arrival.layers).toEqual(expect.arrayContaining(shared));
    expect(bothSides(arrival.layers, 'cover'), 'cover on both pages').toBe(true);
    expect(bothSides(arrival.layers, 'title'), 'title on both pages').toBe(true);
    // The names are taken off again: nothing stays named for the next change of page
    expect(await page.locator('[style*="view-transition-name"]').count()).toBe(0);

    // …and back: the header becomes the card again
    arrival = await travel(page, `/trips/${tripId}`, 'nav-back', '**/trips', supported);
    expect(arrival.layers).toEqual(expect.arrayContaining(shared));
    expect(bothSides(arrival.layers, 'title'), 'title on both pages, on the way back').toBe(true);
    expect(await page.locator('[style*="view-transition-name"]').count()).toBe(0);

    // To another page of the trip the header is not shared with anything
    arrival = await travel(page, `/trips/${tripId}`, 'nav-trip-todos', `**/trips/${tripId}/todos`, supported);
    expect(arrival.transition).toBe(true);
    expect(arrival.layers.filter((name) => name.includes('shared-'))).toEqual([]);
  });

  test('E2E-VT-005: with reduced motion the page just changes', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await watchTransitions(page);
    const tripId = await signInWithTrip(page);
    await page.goto(`/trips/${tripId}`);

    await follow(page, 'nav-trip-expenses', `**/trips/${tripId}/expenses`);
    expect((await seen(page)).transition).toBe(false);
    await follow(page, 'nav-trip-overview', `**/trips/${tripId}`);
    expect((await seen(page)).transition).toBe(false);
    await expect(page.getByTestId('trip-title')).toBeVisible();
  });

  test('E2E-VT-006: the page is usable as soon as it has arrived', async ({ page }) => {
    const tripId = await signInWithTrip(page);
    await page.goto(`/trips/${tripId}`);

    // Five changes of page in a row, without waiting for anything but the address
    for (const item of ['activities', 'expenses', 'documents', 'todos'] as const) {
      await page.getByTestId(`nav-trip-${item}`).click();
      await page.waitForURL(`**/trips/${tripId}/${item}`);
    }
    await page.getByTestId('nav-trip-overview').click();
    await page.waitForURL(`**/trips/${tripId}`);
    await expect(page.getByTestId('trip-title')).toBeVisible();
    await expect(page.getByTestId('nav-trip-overview')).toHaveAttribute('aria-current', 'page');
    // Nothing of a transition is left over the page
    await expect.poll(() => page.evaluate(() => document.getAnimations().filter((a) => ((a.effect as KeyframeEffect | null)?.pseudoElement ?? '').startsWith('::view-transition')).length)).toBe(0);
  });
});
