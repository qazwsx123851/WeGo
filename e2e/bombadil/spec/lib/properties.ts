/**
 * What has to hold on every page, whatever was done to get there.
 *
 * Every export is one rule, and Bombadil names a violation by the export. Each rule says
 * where it comes from. Nothing here knows which actions were taken: the rules are about
 * what a page shows.
 *
 * Two kinds:
 *
 * - `always`: must hold in every state Bombadil looks at.
 * - `settles`: may be off for a moment, and must be right again within three seconds. For
 *   rules about two parts of a page that htmx replaces separately (a total in the header
 *   and the list under it): between the two swaps the page is allowed to disagree with
 *   itself.
 *
 * A rule about something a page does not have holds on that page.
 */
import {
  always,
  eventually,
  next,
  now,
  type Formula,
} from "@antithesishq/bombadil";
import { extract } from "@antithesishq/bombadil/browser";
import { lastAction } from "@antithesishq/bombadil/browser/defaults/actions";

// Bombadil's own: an exception nobody caught, a promise nobody handled, something logged
// as an error. Its fourth, `noHttpErrorCodes`, is replaced by the two rules below it.
export {
  noUncaughtExceptions,
  noUnhandledPromiseRejections,
  noConsoleErrors,
} from "@antithesishq/bombadil/browser/defaults/properties";

/** What the server answered when this page was asked for */
const pageStatus = extract((state) => {
  const [page] = state.window.performance.getEntriesByType(
    "navigation",
  ) as PerformanceNavigationTiming[];
  return page?.responseStatus ?? 0;
});

const pageIsThere = () => pageStatus.current < 400;

const cameThroughHistory = () => {
  const action = lastAction.current;
  return action === "Back" || action === "Forward" || action === "Reload";
};

/** A page is never answered with a 5xx, however it was asked for. */
export const noPageFailsOnTheServer = always(() => pageStatus.current < 500);

/**
 * From a page that is there, nothing the page offers leads to one that is not (a 4xx).
 *
 * Bombadil's own rule holds every 4xx against the product. One of them is the right
 * answer: an expense is deleted, and the back button leads to the address it had, which
 * now says 404 (first seen in the campaign of 2026-12-27). So a page that is not there
 * may be reached through the history, and only through it: a link or a button that
 * leads to one is a fault of the page that showed it.
 */
export const whatAPageOffersLeadsToAPageThatIsThere = always(
  now(pageIsThere).implies(next(() => pageIsThere() || cameThroughHistory())),
);

function settles(holds: () => boolean): Formula {
  return always(eventually(holds).within(3, "seconds"));
}

// ---------------------------------------------------------------------------------------
// Every page

const width = extract((state) => {
  const root = state.document.documentElement;
  return { content: root.scrollWidth, window: root.clientWidth };
});

/**
 * docs/ui-design-guide.md, section 4: "頁面本身不能水平捲動". Checked at every width
 * Bombadil sets, with whatever was typed into the page.
 */
export const pageDoesNotScrollSideways = always(
  () => width.current.content <= width.current.window + 1,
);

const failedRequests = extract((state) => {
  const origin = state.window.location.origin;
  const failed: string[] = [];
  for (const entry of state.window.performance.getEntriesByType("resource")) {
    const request = entry as PerformanceResourceTiming;
    if (request.responseStatus >= 500 && request.name.startsWith(origin)) {
      failed.push(
        `${request.responseStatus} ${request.name.slice(origin.length)}`,
      );
    }
  }
  return failed;
});

/**
 * The rules above read the status of the page itself. Most of what this
 * product does after the first page is a request made by htmx or by a script, whose
 * answer replaces a part of the page: those are read here. A 4xx is not held against a
 * page (a form that is refused may answer one); a 5xx is always a fault of the server.
 */
export const noRequestFailsOnTheServer = always(
  () => failedRequests.current.length === 0,
);

const sheet = extract((state) => {
  const element = state.document.querySelector('[data-testid="route-sheet"]');
  const path = state.window.location.pathname;
  return {
    present: element !== null,
    open: element?.hasAttribute("data-open") ?? false,
    // The addresses of forms (docs/CONTRIB.md, "離線可讀" lists the endings)
    formAddress: /\/(new|create|edit|duplicate)$/.test(path),
    path,
  };
});

/**
 * docs/CONTRIB.md, "抽屜有網址": a form lives in the sheet and has an address. Opening the
 * address (a click, a reload, forward) shows the sheet; closing the sheet (✕, Esc, back)
 * leaves the address. So a page at a form's address has its sheet open, however it got
 * there.
 */
export const aFormAddressShowsItsSheet = settles(
  () =>
    !sheet.current.formAddress || !sheet.current.present || sheet.current.open,
);

// ---------------------------------------------------------------------------------------
// Todos

const todos = extract((state) => {
  const list = state.document.querySelector('[data-testid="todo-list"]');
  if (!list) return null;
  const rows = [...list.querySelectorAll('[data-testid="todo-row"]')];
  return {
    said:
      state.document
        .querySelector('[data-testid="todo-progress-count"]')
        ?.textContent?.trim() ?? null,
    rows: rows.length,
    done: rows.filter((row) => row.getAttribute("data-status") === "COMPLETED")
      .length,
  };
});

/**
 * The page's header says how far the todos are as "done/all" (todo.spec.ts reads the same
 * text). It is in another part of the page than the list, and checking a todo off, adding
 * one and deleting one each replace the list: the header has to follow every time.
 */
export const todoProgressCountsTheList = settles(() => {
  const now = todos.current;
  return (
    now === null || now.said === null || now.said === `${now.done}/${now.rows}`
  );
});

// ---------------------------------------------------------------------------------------
// Lists that say how long they are

function saidAndShown(list: string, rows: string[]) {
  return extract((state) => {
    const element = state.document.querySelector(`[data-testid="${list}"]`);
    const said = element?.getAttribute("data-count");
    if (!element || said === null || said === undefined) return null;
    const selector = rows.map((row) => `[data-testid="${row}"]`).join(",");
    return {
      said: Number(said),
      rows: element.querySelectorAll(selector).length,
    };
  });
}

const expenseList = saidAndShown("expense-list", ["expense-row"]);
const personalList = saidAndShown("personal-list", [
  "personal-row",
  "personal-row-shared",
]);

/**
 * The list of a trip's expenses carries how many it holds (`data-count`), which the page
 * uses to choose between the list and the empty state. An ordinary expectation: a list
 * that says four shows four.
 */
export const expenseListCountsItsRows = settles(
  () =>
    expenseList.current === null ||
    expenseList.current.said === expenseList.current.rows,
);

/** The same for a person's own expenses, their part of the shared ones included */
export const personalListCountsItsRows = settles(
  () =>
    personalList.current === null ||
    personalList.current.said === personalList.current.rows,
);

const documents = extract((state) => {
  const list = state.document.querySelector('[data-testid="document-list"]');
  const said = state.document
    .querySelector('[data-testid="document-count"]')
    ?.textContent?.match(/(\d+) 份文件/);
  if (!list || !said) return null;
  return {
    said: Number(said[1]),
    rows: list.querySelectorAll('[data-testid="document-row"]').length,
  };
});

/** The documents page says "N 份文件" above the list: N is the number of rows under it */
export const documentCountIsTheList = settles(
  () =>
    documents.current === null ||
    documents.current.said === documents.current.rows,
);

const routeDay = extract((state) => {
  const day = state.document.querySelector('[data-testid="route-day"]');
  const said = day
    ?.querySelector('[data-testid="route-day-summary"]')
    ?.textContent?.match(/(\d+) 站/);
  if (!day || !said) return null;
  return {
    said: Number(said[1]),
    stops: day.querySelectorAll('[data-testid="route-stop"]').length,
  };
});

/**
 * A day of the route says "N 站" next to its title. Adding, deleting and moving a stop to
 * another day each replace the day's list, and the map is drawn from the same list.
 */
export const routeDayCountsItsStops = settles(
  () =>
    routeDay.current === null ||
    routeDay.current.said === routeDay.current.stops,
);

// ---------------------------------------------------------------------------------------
// Money

/** The number in "¥17,695"; nothing for a sum of two currencies ("NT$1,200＋¥6,000") */
function amountIn(text: string | null | undefined): number | null {
  if (!text || /[＋+]/.test(text)) return null;
  const digits = text.replace(/,/g, "").match(/\d+(\.\d+)?/);
  return digits ? Number(digits[0]) : null;
}

const personal = extract((state) => {
  const total = amountIn(
    state.document.querySelector('[data-testid="personal-total"]')?.textContent,
  );
  const days = [
    ...state.document.querySelectorAll(
      '[data-testid="personal-group-subtotal"]',
    ),
  ].map((day) => amountIn(day.textContent));
  if (total === null || days.length === 0 || days.includes(null)) return null;
  return {
    total,
    days: days.length,
    sum: (days as number[]).reduce((sum, day) => sum + day, 0),
  };
});

/**
 * A person's own page shows what they spent in all, and under it the same expenses by
 * day, each day with its sum, all in the trip's currency. The days add up to the total.
 * Each sum is rounded for display, so they may be off by a unit per day.
 */
export const personalTotalIsTheSumOfItsDays = settles(() => {
  const now = personal.current;
  return now === null || Math.abs(now.total - now.sum) <= now.days;
});

const settlement = extract((state) => {
  const board = state.document.querySelector('[data-testid="settle-board"]');
  if (!board) return null;
  const said = board
    .querySelector('[data-testid="settle-heading"]')
    ?.textContent?.match(/還有 (\d+) 筆要付/);
  const value = (form: Element, name: string) =>
    form.querySelector<HTMLInputElement>(`input[name="${name}"]`)?.value ?? "";
  const payments = [
    ...board.querySelectorAll('form[action$="/settlement/settle"]'),
  ].map((form) => ({
    from: value(form, "from"),
    to: value(form, "to"),
    amount: Number(value(form, "amount")),
  }));
  return {
    said: said ? Number(said[1]) : null,
    cards: board.querySelectorAll(
      '[data-testid="settle-open"] [data-testid="settle-card"]',
    ).length,
    payments,
  };
});

/**
 * The settlement page says "還有 N 筆要付" and lists the payments that would settle the
 * trip (settlement.spec.ts). Marking one as paid takes it off the list, and the heading
 * counts what is left.
 */
export const settlementHeadingCountsWhatIsLeft = settles(() => {
  const now = settlement.current;
  return now === null || now.said === null || now.said === now.cards;
});

/**
 * A payment that settles something goes from one person to another and is of more than
 * nothing: what the 標記已付 button of a card sends is what the card says.
 */
export const aPaymentIsBetweenTwoPeople = settles(() =>
  (settlement.current?.payments ?? []).every(
    (payment) =>
      payment.from !== "" &&
      payment.to !== "" &&
      payment.from !== payment.to &&
      payment.amount > 0,
  ),
);
