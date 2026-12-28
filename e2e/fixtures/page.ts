/**
 * What the specs ask of a page over and over: are its scripts running, is the sheet open,
 * is this still the document that was loaded, what is in the address bar.
 */
import { expect, type Locator, type Page } from '@playwright/test';

/**
 * The page's scripts have started (app.entry.js sets `data-app-js="ready"` on <html>).
 * Wait for it before the first click that a script has to answer.
 */
export const appReady = (page: Page) => expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

/**
 * True where typing brings up a keyboard on the screen (js/lib/keyboard.js asks the same
 * question): the projects that stand in for a phone. There the assistant's field does not
 * take the focus by itself.
 */
export const typesOnScreen = (page: Page): Promise<boolean> =>
  page.evaluate(() => window.matchMedia('(hover: none) and (pointer: coarse)').matches);

/**
 * The assistant is open and ready: with keys the field has the focus; on a phone the panel
 * has it, and the keyboard stays down until the field is touched.
 */
export async function expectAssistantFocus(page: Page): Promise<void> {
  const target = (await typesOnScreen(page)) ? page.getByTestId('chat-panel').getByRole('dialog') : page.getByTestId('chat-input');
  await expect(target).toBeFocused();
}

/** The sheet whose content has an address (fragments/ui/sheet :: route-sheet). */
export const routeSheet = (page: Page): Locator => page.getByTestId('route-sheet');

/** The sheet is open: <wego-sheet> has `data-open` while it is, whatever its value. */
export const expectOpen = (page: Page) => expect(routeSheet(page)).toHaveAttribute('data-open', /.*/);
export const expectClosed = (page: Page) => expect(routeSheet(page)).not.toHaveAttribute('data-open', /.*/);

/**
 * Marks the document that is loaded now. After a full page load the mark is gone
 * (`isSameDocument` answers false): how a spec tells "the page was updated in place" from
 * "the page was loaded again".
 */
export async function markDocument(page: Page): Promise<void> {
  await page.evaluate(() => {
    (window as unknown as { __sameDocument?: boolean }).__sameDocument = true;
  });
}

export const isSameDocument = (page: Page): Promise<boolean> =>
  page.evaluate(() => (window as unknown as { __sameDocument?: boolean }).__sameDocument === true);

/** The address without its query: /trips/…/todos */
export const path = (page: Page): string => new URL(page.url()).pathname;

/** The address with its query: /trips/…/activities?day=2 */
export const pathAndQuery = (page: Page): string => {
  const url = new URL(page.url());
  return url.pathname + url.search;
};

/** How much wider than the window the page is: 0 when nothing scrolls sideways. */
export const sideways = (page: Page): Promise<number> =>
  page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

/**
 * How many lines each amount of a sum of several currencies stands on (fragments/ui/list ::
 * sums): 「¥4,500＋NT$1,200」 may break between two amounts, never inside one. All ones when
 * no amount is cut in two.
 */
export const linesOfEachAmount = (sums: Locator): Promise<number[]> =>
  sums.locator('.ui-sum').evaluateAll((amounts) =>
    amounts.map((amount) => new Set([...amount.getClientRects()].map((box) => Math.round(box.top))).size));
