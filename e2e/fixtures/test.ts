/**
 * Shared Playwright `test` for all specs.
 *
 * Import `test` and `expect` from here instead of '@playwright/test'.
 *
 * It prepares every browser context so that tests start from a predictable page:
 *
 * - Third-party images are answered locally. The trip overview loads weather icons from
 *   openweathermap.org; when that host is slow or unreachable the page never becomes
 *   network-idle and every test that waits for it times out. The route page's map takes
 *   its tiles from tile.openstreetmap.org: those are answered with an empty picture too,
 *   so no test depends on that host or adds to its load. (A test about tiles that do not
 *   arrive routes them itself: a route of the page comes before this one.) The sample
 *   trip's cover is a photograph on images.unsplash.com, and every page of the sample trip
 *   waits for it: it had no time limit, so a slow answer from that host was a `page.goto`
 *   that timed out. It is answered with the empty picture as well.
 * - Fonts and libraries from other hosts (Google Fonts, jsDelivr) are fetched once per worker
 *   and with a time limit. Every page waits for them before its `load` event; when one of
 *   those requests hung, `page.goto` timed out after 30 seconds on a page that was complete.
 *   A request that takes too long is dropped: the page then loads with its fallback fonts.
 * - A trip's page asks to be told when the trip is changed (live updates: an EventSource on
 *   /trips/{id}/events). That request is answered "nothing here" (204), which tells the
 *   browser not to try again: a connection that stays open would keep every page from ever
 *   being network-idle, and a test's own changes would be fetched a second time behind its
 *   back. The page is then what it is without live updates. A test about live updates lets
 *   the request through with `listenLive(context)`.
 * - The card on the trip list that says what the product is for is marked as closed (the
 *   cookie the server sets when a person closes it), so the list starts with the trips.
 *
 * Nothing in the app is changed.
 *
 * It also watches every page for something the Content-Security-Policy refused (an inline
 * script, a stylesheet from another host …). A test during which that happened fails, on
 * whatever page it happened: the policy has no exceptions, so a refusal is a bug in a
 * template or a script.
 */
import { test as base, expect, BrowserContext, Page, Route } from '@playwright/test';

/** 1×1 transparent PNG */
const TRANSPARENT_PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
  'base64'
);

/**
 * Pictures from other hosts: the weather icons, the tiles of the route page's map, and the
 * sample trip's cover (DemoDataProvider)
 */
const EXTERNAL_IMAGES = /^https?:\/\/(openweathermap\.org\/img\/|tile\.openstreetmap\.org\/|images\.unsplash\.com\/)/;

/** What every page loads from other hosts (templates/fragments/head.html) */
const EXTERNAL_ASSETS = /^https:\/\/(fonts\.googleapis\.com|fonts\.gstatic\.com|cdn\.jsdelivr\.net)\//;
const EXTERNAL_ASSET_TIMEOUT = 8000;

/** Where a trip's page listens for other people's changes (TripEventsController) */
const LIVE_EVENTS = /\/trips\/[0-9a-f-]{36}\/events(\?|$)/;
const noLiveEvents = (route: Route) => route.fulfill({ status: 204 });

/**
 * Answers already fetched in this worker, by browser and address (Google Fonts answers
 * differently per browser).
 */
const keptAssets = new Map<string, { status: number; headers: Record<string, string>; body: Buffer }>();

/**
 * What the Content-Security-Policy refused during the current test, in every context
 * prepared here. One worker runs one test at a time, so one list is enough.
 */
const refused: string[] = [];

/** Refusals the current test said its own tooling causes (see `toolMayBeRefused`) */
const toolRefusals: RegExp[] = [];

/**
 * Refusals that come from the test environment in every spec, not from a page:
 * - the `e2e` profile has no file storage; its stand-in (MockStorageClient) gives a cover
 *   the address `mock://storage/…`, which no browser can load, policy or not.
 */
const ENVIRONMENT_REFUSALS = [/^img-src: mock(:| on )/];

/**
 * For a test whose tooling — not the app — asks for something the policy refuses, such as
 * axe fetching a stylesheet from another host to read its rules. Refusals that match are
 * not held against the test. Lasts until the test ends. Never use it for something a page
 * of the app does: fix the page.
 */
export function toolMayBeRefused(pattern: RegExp): void {
  toolRefusals.push(pattern);
}

/** What has been refused so far in the current test, for a test about the policy itself */
export function refusedSoFar(): readonly string[] {
  return refused;
}

/** The same address as `use.baseURL` in playwright.config.ts */
const BASE_URL = process.env.BASE_URL || 'http://localhost:8080';

/**
 * Prepares a browser context (see the file comment). The default context gets this
 * automatically; call it yourself for a context made with `browser.newContext()`.
 *
 * Pass `{ intro: true }` to keep the card, for a test about the card itself.
 */
export async function prepareContext(
  context: BrowserContext,
  opts?: { intro?: boolean }
): Promise<void> {
  await context.route(EXTERNAL_IMAGES, (route) =>
    route.fulfill({ status: 200, contentType: 'image/png', body: TRANSPARENT_PNG })
  );

  await context.route(EXTERNAL_ASSETS, async (route) => {
    const request = route.request();
    const key = `${(await request.headerValue('user-agent')) ?? ''} ${request.url()}`;
    try {
      let answer = keptAssets.get(key);
      if (!answer) {
        const response = await route.fetch({ timeout: EXTERNAL_ASSET_TIMEOUT });
        // The body is already decoded: the headers that describe the encoded one must go
        const headers = { ...response.headers() };
        delete headers['content-encoding'];
        delete headers['content-length'];
        answer = { status: response.status(), headers, body: await response.body() };
        if (response.ok()) {
          keptAssets.set(key, answer);
        }
      }
      await route.fulfill(answer);
    } catch {
      // Too slow, unreachable, or the page is gone: the page does without it
      await route.abort().catch(() => {});
    }
  });

  await context.route(LIVE_EVENTS, noLiveEvents);

  if (!opts?.intro) {
    await context.addCookies([{ name: 'wego_intro', value: 'seen', url: BASE_URL }]);
  }

  // The browser reports a refusal as an event on the document; hand it to the test
  await context.exposeBinding('__wegoRefused', (_source, text: string) => {
    refused.push(text);
  });
  await context.addInitScript(() => {
    document.addEventListener('securitypolicyviolation', (event) => {
      const what = event.blockedURI || 'inline';
      // WebKit only: Playwright takes a screenshot at the end of every test (kept when the
      // test fails). To settle animations first it adds an empty <style> from its own
      // script world and removes it again; the policy refuses it. That one is told apart
      // by what a style of the page cannot be: it comes from no file, and by the time the
      // event arrives it is not in the document (the event is on the document itself).
      if (
        event.effectiveDirective === 'style-src-elem' &&
        what === 'inline' &&
        !event.sourceFile &&
        event.target === document
      ) {
        return;
      }
      const where = event.sourceFile ? ` (${event.sourceFile}:${event.lineNumber})` : '';
      (window as unknown as { __wegoRefused?: (text: string) => void }).__wegoRefused?.(
        `${event.effectiveDirective}: ${what} on ${location.pathname}${where}`
      );
    });
  });
}

/**
 * Lets the pages of a prepared context listen for other people's changes (see the file
 * comment). For pages opened after the call.
 */
export async function listenLive(context: BrowserContext): Promise<void> {
  await context.unroute(LIVE_EVENTS, noLiveEvents);
}

/**
 * Adds CSS to the page a test is on (to switch off smooth scrolling, to hide something
 * from a screenshot). Use this instead of `page.addStyleTag`: that makes an inline
 * <style>, which the Content-Security-Policy refuses. A stylesheet made in script is not
 * markup, so the policy has nothing to say about it.
 */
export async function addStyles(page: Page, css: string): Promise<void> {
  await page.evaluate((text) => {
    const sheet = new CSSStyleSheet();
    sheet.replaceSync(text);
    document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
  }, css);
}

export const test = base.extend<{ contentSecurityPolicy: void }>({
  context: async ({ context }, use) => {
    await prepareContext(context);
    await use(context);
  },
  // Runs for every test, also one that makes its own contexts with prepareContext()
  contentSecurityPolicy: [
    async ({}, use) => {
      refused.length = 0;
      toolRefusals.length = 0;
      await use();
      const notThePage = [...ENVIRONMENT_REFUSALS, ...toolRefusals];
      const byTheApp = refused.filter((text) => !notThePage.some((pattern) => pattern.test(text)));
      expect(byTheApp, 'the Content-Security-Policy refused something a page tried to load or run').toEqual([]);
    },
    { auto: true },
  ],
});

export { expect };
