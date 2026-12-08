import { addStyles, expect, prepareContext, test, toolMayBeRefused } from '../fixtures/test';
import type { Browser, Page } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { authenticateTestUser, DEFAULT_TEST_USER, uniqueEmail } from '../fixtures/auth-helper';
import type { AuthenticatedUser } from '../fixtures/auth-helper';
import {
  addExpenseThroughApi, addPersonWithoutAccount, addStopThroughForm, apiPost,
  createTripThroughApi, getCSRFToken, joinTrip, localDay, setTripDates,
} from '../fixtures/test-setup';

/**
 * Accessibility (a11y) checks — WCAG 2.2 AA
 *
 * Any violation fails the test.
 *
 * Test ID mapping (an odd number is the light theme, the even number after it the dark one;
 * 001 and 002 were a first pass over the main pages, which 011 and the ones after it scan
 * in more states):
 * - E2E-A11Y-003/004: The component page /dev/ui
 * - E2E-A11Y-005/006: /dev/ui with notifications open, spread out
 * - E2E-A11Y-007/008: /dev/ui with a menu, a sheet, and a dialog open in turn
 * - E2E-A11Y-009/010: /dev/ui with the controls in their other states
 * The pages, each in every state a person meets:
 * - E2E-A11Y-011/012: Todos
 * - E2E-A11Y-013/014: The overview: before, during and after a trip
 * - E2E-A11Y-015/016: The route
 * - E2E-A11Y-017/018: Shared expenses
 * - E2E-A11Y-019/020: The statistics and settling up
 * - E2E-A11Y-021/022: Personal spending and its budget
 * - E2E-A11Y-023/024: Documents
 * - E2E-A11Y-025/026: Members and invitations
 * - E2E-A11Y-027/028: The trip list and the settings of a trip
 * - E2E-A11Y-029/030: The assistant
 * - E2E-A11Y-031/032: Expenses and documents across trips, and the profile
 * - E2E-A11Y-033/034: The landing page, signing in, and the error pages
 * - E2E-A11Y-035/036: A trip shared with a link: for who shares it, and for who reads it without signing in
 *
 * Every title starts with "E2E-A11Y-": on CI that is what gives these checks runners of
 * their own (the e2e job in .github/workflows/ci.yml).
 *
 * Note: axe reports confirmed failures in `violations`. Items in `incomplete`
 * need a manual review and are counted separately; zero violations does not
 * by itself mean a page is accessible.
 */

const WCAG_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

type Theme = 'light' | 'dark';

interface PageResult {
  page: string;
  url: string;
  violations: { id: string; impact: string | null | undefined; nodes: number; help: string }[];
  incomplete: number;
}

async function setTheme(page: Page, theme: Theme): Promise<void> {
  // fragments/head.html reads localStorage.theme before first paint
  await page.addInitScript((value) => {
    try {
      localStorage.setItem('theme', value);
    } catch {
      /* storage unavailable */
    }
  }, theme);
  await page.emulateMedia({ colorScheme: theme });
}

async function scan(page: Page, name: string, path: string): Promise<PageResult> {
  await page.goto(path);
  await page.waitForLoadState('networkidle');

  const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();

  return {
    page: name,
    url: path,
    violations: results.violations.map((v) => ({
      id: v.id,
      impact: v.impact,
      nodes: v.nodes.length,
      help: v.help,
    })),
    incomplete: results.incomplete.length,
  };
}

// axe reads the rules of every stylesheet; for one from another host it fetches the file
// itself, which `connect-src 'self'` refuses. The check then goes without those rules (it
// always has). The app itself never fetches a stylesheet.
test.beforeEach(() => {
  toolMayBeRefused(/^connect-src: https:\/\/fonts\.googleapis\.com\//);
});

/**
 * The component page holds every component of the UI. A component that passes here does
 * not add violations to the pages that use it.
 */
test.describe('Accessibility: component page', () => {
  for (const [id, theme] of [['003', 'light'], ['004', 'dark']] as const) {
    test(`E2E-A11Y-${id}: /dev/ui, ${theme} theme`, async ({ page }, testInfo) => {
      await setTheme(page, theme);
      const result = await scan(page, 'component-page', '/dev/ui');

      await testInfo.attach(`a11y-dev-ui-${theme}.json`, {
        body: JSON.stringify(result, null, 2),
        contentType: 'application/json',
      });
      const detail = result.violations.map((v) => `${v.id}(${v.impact ?? 'n/a'})x${v.nodes}: ${v.help}`);
      expect(detail, 'WCAG 2.2 AA violations on /dev/ui').toEqual([]);
    });
  }

  // Components that only exist after an action are scanned in that state
  for (const [id, theme] of [['005', 'light'], ['006', 'dark']] as const) {
    test(`E2E-A11Y-${id}: /dev/ui with notifications open, ${theme} theme`, async ({ page }) => {
      await setTheme(page, theme);
      await page.goto('/dev/ui');
      await page.waitForLoadState('networkidle');

      // One of each kind; keyboard focus spreads the stack out so every one is readable
      await page.getByTestId('dev-toast-warning').click();
      await page.getByTestId('dev-toast-many').click();
      const region = page.getByTestId('toast-region');
      await expect(region.getByTestId('toast-title')).toHaveCount(4);
      await region.getByRole('button', { name: '關閉通知' }).first().focus();
      await page.waitForTimeout(800);

      const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();
      const detail = results.violations.map((v) => `${v.id}(${v.impact ?? 'n/a'})x${v.nodes.length}: ${v.help}`);
      expect(detail, 'WCAG 2.2 AA violations on /dev/ui with notifications').toEqual([]);
    });
  }

  for (const [id, theme] of [['007', 'light'], ['008', 'dark']] as const) {
    test(`E2E-A11Y-${id}: /dev/ui with a menu, a sheet and a dialog open, ${theme} theme`, async ({ page }) => {
      await setTheme(page, theme);
      await page.goto('/dev/ui');
      await page.waitForLoadState('networkidle');
      const violations = async (state: string) => {
        await page.waitForTimeout(700); // arrival transitions: colours are scanned at rest
        const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();
        return results.violations.map((v) => `${state}: ${v.id}(${v.impact ?? 'n/a'})x${v.nodes.length}: ${v.help}`);
      };
      const found: string[] = [];

      await page.getByTestId('dev-menu-button').click();
      await expect(page.getByTestId('dev-menu-list')).toBeVisible();
      found.push(...(await violations('menu open')));
      await page.keyboard.press('Escape');

      await page.getByTestId('dev-sheet-open').click();
      await expect(page.getByTestId('dev-sheet')).toBeVisible();
      found.push(...(await violations('sheet open')));

      // The dialog over the sheet, as when deleting from an edit form
      await page.getByTestId('dev-sheet-menu-button').click();
      await page.getByTestId('dev-sheet-menu-list').locator('[data-value="delete"]').click();
      await expect(page.getByTestId('dev-dialog')).toHaveAttribute('data-state', 'open');
      found.push(...(await violations('dialog over sheet')));

      expect(found, 'WCAG 2.2 AA violations on /dev/ui with layers open').toEqual([]);
    });
  }

  // The controls in the states they are not in when the page arrives
  for (const [id, theme] of [['009', 'light'], ['010', 'dark']] as const) {
    test(`E2E-A11Y-${id}: /dev/ui with the controls in their other states, ${theme} theme`, async ({ page }) => {
      await setTheme(page, theme);
      await page.goto('/dev/ui');
      await page.waitForLoadState('networkidle');
      await addStyles(page, 'html { scroll-behavior: auto !important; }');
      const centre = (testId: string) =>
        page.getByTestId(testId).evaluate((element) => element.scrollIntoView({ block: 'center', behavior: 'instant' }));

      // A busy button (it stays busy for 1.2 s: scanned on its own, straight away)
      await centre('dev-btn-busy');
      await page.getByTestId('dev-btn-busy').click();
      await expect(page.getByTestId('dev-btn-busy')).toHaveAttribute('data-state', 'loading');
      const busy = await new AxeBuilder({ page }).include('[data-testid="dev-buttons"]').withTags(WCAG_TAGS).analyze();
      const found = busy.violations.map((v) => `busy button: ${v.id}(${v.impact ?? 'n/a'})x${v.nodes.length}: ${v.help}`);

      // Another segment and tab, another chip, a currency with decimals
      await centre('dev-tabs');
      await page.getByTestId('dev-seg').getByRole('radio').nth(2).click();
      await page.getByTestId('dev-tabs').getByRole('tab').nth(3).click();
      await page.getByTestId('dev-chips').locator('label', { hasText: '住宿' }).click();
      await page.getByTestId('dev-amount-currency').getByRole('radio').filter({ hasText: 'USD' }).click();

      // A date range that is missing, with its message
      await page.getByTestId('dev-dates-range').evaluate((element) => {
        (element as HTMLElement & { value: unknown }).value = null;
      });
      await centre('dev-dates-submit');
      await page.getByTestId('dev-dates-submit').click();
      await expect(page.getByTestId('dev-dates-range-error')).not.toHaveText('');

      // A stop with its move buttons, a ticked todo, a settled payment, a budget that is over
      await centre('dev-stop-daikokuya');
      await page.getByTestId('dev-stop-sensoji').locator('[data-sortable-handle]').click();
      await centre('dev-todo-1');
      await page.getByTestId('dev-todo-1').getByRole('checkbox').click();
      await page.getByTestId('dev-settle-1').getByRole('button', { name: '標記已付' }).click();
      await centre('dev-meter');
      await page.getByTestId('dev-meter-level').getByRole('radio', { name: '超支' }).click();
      await expect(page.getByTestId('dev-meter').getByRole('progressbar')).toHaveAttribute('data-level', 'over');

      await page.waitForTimeout(900); // transitions: colours are scanned at rest
      const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();
      found.push(...results.violations.map((v) => `other states: ${v.id}(${v.impact ?? 'n/a'})x${v.nodes.length}: ${v.help}`));

      expect(found, 'WCAG 2.2 AA violations on /dev/ui with the controls in their other states').toEqual([]);
    });
  }
});

/**
 * Colours are scanned at rest. A fixed wait is not enough when the machine is busy (a full
 * run of five projects): a sheet that is still fading in is measured with half its colour.
 * So: until what was just set in motion has started, then until nothing that ends is still
 * moving.
 *
 * The first part is two frames and a moment, not a wait as long as the longest transition:
 * a transition starts with the frame after the change that causes it, and from then on the
 * second part sees it. (It was 700 ms before every scan, which was a third of the time the
 * scans of the pages took.)
 */
async function atRest(page: Page): Promise<void> {
  await page
    .evaluate(() => new Promise<void>((resolve) => requestAnimationFrame(() => requestAnimationFrame(() => resolve()))))
    .catch(() => undefined); // the page was replaced meanwhile: the next two waits are for the new one
  await page.waitForTimeout(100);
  await page
    .waitForFunction(
      () =>
        document.getAnimations().every((animation) => {
          const timing = animation.effect?.getComputedTiming();
          return animation.playState !== 'running' || timing?.iterations === Infinity;
        }),
      null,
      { timeout: 5000 }
    )
    .catch(() => undefined);
}

/** Which elements a violation is about, and for a contrast the colours that were measured. */
function where(violation: { nodes: { html: string; any: { data?: unknown }[] }[] }): string {
  return violation.nodes
    .map((node) => {
      const data = node.any.map((one) => one.data).find((one) => one && typeof one === 'object') as
        | { fgColor?: string; bgColor?: string; contrastRatio?: number }
        | undefined;
      const colours = data?.contrastRatio ? ` [${data.fgColor} on ${data.bgColor}, ${data.contrastRatio}]` : '';
      return `\n      ${node.html.slice(0, 160)}${colours}`;
    })
    .join('');
}

/**
 * Every page in the states a person meets: with content, empty, with its sheet open, with an
 * error at a field, and its copy in the demo trip. Any violation fails. When a page gains a
 * state, add it to the test of its part of the product.
 *
 * One test for each part of the product, in both themes, and not one test for all of them:
 * they run side by side (on CI on two runners as well), so the checks take as long as the
 * longest part and not as long as all of them together. Each test signs in with an account
 * of its own and makes what it needs.
 */
interface Scene {
  page: Page;
  browser: Browser;
  theme: Theme;
  /** Scans a page as it is, once it is at rest; what is wrong is kept under this name */
  check: (state: string, target?: Page) => Promise<void>;
  /** What the scans have found so far: for a state that cannot wait for `check` */
  found: string[];
  /** The page's script has started */
  ready: () => Promise<void>;
}

/** The same test in the light theme (`first`) and in the dark one (the number after it) */
function everyState(first: number, what: string, scans: (scene: Scene) => Promise<void>): void {
  for (const [id, theme] of [[first, 'light'], [first + 1, 'dark']] as const) {
    test(`E2E-A11Y-${String(id).padStart(3, '0')}: ${what} in every state, ${theme} theme`, async ({ page, browser }) => {
      await setTheme(page, theme);
      const found: string[] = [];
      const check = async (state: string, target: Page = page) => {
        await atRest(target);
        const results = await new AxeBuilder({ page: target }).withTags(WCAG_TAGS).analyze();
        found.push(...results.violations.map((v) => `${state}: ${v.id}(${v.impact ?? 'n/a'})x${v.nodes.length}: ${v.help}${where(v)}`));
      };
      const ready = () => expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

      await scans({ page, browser, theme, check, found, ready });

      expect(found, `WCAG 2.2 AA violations: ${what}`).toEqual([]);
    });
  }
}

/** An account no other test has (they run at the same time), under the usual name */
function signIn(page: Page, name: string = DEFAULT_TEST_USER.name): Promise<AuthenticatedUser> {
  return authenticateTestUser(page, { email: uniqueEmail('a11y'), name });
}

/** A trip that starts in a week, with nothing in it */
const COMING_UP = { title: '下週的沖繩', description: '這是一個自動產生的測試行程', startOffset: 7, endOffset: 10 };

/**
 * Two people without an account and three expenses in two currencies, shared in two ways,
 * for a trip in yen.
 *
 * @returns the id of the first of the two people
 */
async function shareExpenses(page: Page, trip: string, payer: string): Promise<string> {
  const mika = await addPersonWithoutAccount(page, trip, '美香');
  await addPersonWithoutAccount(page, trip, '大輝');
  await addExpenseThroughApi(page, trip, { description: '飯店三晚', amount: 96000, paidBy: mika, dayOffset: -1, category: 'ACCOMMODATION' });
  await addExpenseThroughApi(page, trip, { description: '一蘭拉麵', amount: 4500, paidBy: payer, dayOffset: 0, category: 'FOOD', note: '含加麵' });
  await addExpenseThroughApi(page, trip, {
    description: '藥妝', amount: 60, currency: 'USD', paidBy: payer, dayOffset: 0, category: 'SHOPPING',
    splitType: 'CUSTOM', splits: [{ userId: payer, amount: 40 }, { userId: mika, amount: 20 }],
  });
  return mika;
}

/** On a trip's settling page: marks the payments still to be made as paid, one by one */
async function payTheRest(page: Page): Promise<void> {
  for (let left = await page.getByTestId('settle-pay').count(); left > 0; left = await page.getByTestId('settle-pay').count()) {
    const before = await page.getByTestId('settle-card-paid').count();
    await page.getByTestId('settle-pay').first().click();
    await expect(page.getByTestId('settle-card-paid')).not.toHaveCount(before);
  }
  await expect(page.getByTestId('settle-board')).toHaveAttribute('data-state', 'done');
}

/** Settles a trip: every payment marked as paid */
async function payEverything(page: Page, trip: string): Promise<void> {
  await page.goto(`/trips/${trip}/settlement`);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
  await expect(page.getByTestId('settle-card').first()).toBeVisible();
  await payTheRest(page);
}

test.describe('Accessibility: pages in every state', () => {
  // The longest scans some twenty states
  test.setTimeout(120000);

  everyState(11, 'todos', async ({ page, check, ready }) => {
    await signIn(page);
    const tripId = await createTripThroughApi(page, COMING_UP);
    const todos = `/trips/${tripId}/todos`;

    // --- 待辦 ---
    await page.goto(todos);
    await ready();
    await check('todos, empty');

    const late = new Date(Date.now() - 3 * 86400000).toISOString().slice(0, 10);
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '換日圓', dueDate: late });
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '預訂晴空塔門票', description: '線上買比現場便宜' });
    const third = await apiPost<{ data: { id: string } }>(page, `/api/trips/${tripId}/todos`, { title: '買旅遊平安險' });
    await page.goto(todos);
    await ready();
    await page.getByTestId('todo-toggle').nth(1).click();
    await expect(page.getByTestId('todo-progress-count')).toHaveText('1/3');
    await check('todos, with content');

    await page.getByTestId('todo-filter-in-progress').click();
    await expect(page.getByTestId('todo-none')).toBeVisible();
    await check('todos, a tab with nothing in it');
    await page.getByTestId('todo-filter-all').click();

    await page.getByTestId('todo-add').click();
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
    await check('todos, the sheet for a new one');
    await page.getByTestId('todo-save').click();
    await expect(page.getByTestId('todo-title')).toHaveAttribute('aria-invalid', 'true');
    await check('todos, the sheet with an error');
    await page.keyboard.press('Escape');

    // Opened directly: the sheet for editing, then the question before deleting
    await page.goto(`${todos}/${third.data.data.id}/edit`);
    await ready();
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
    await check('todos, the sheet for editing');
    await page.getByTestId('todo-delete').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('todos, the question before deleting');

    // The same page in the demo trip, and its prompt
    await page.goto('/demo/trip/todos');
    await ready();
    await check('demo todos');
    await page.getByTestId('todo-add').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('demo todos, the sign-in prompt');
  });

  everyState(13, 'the overview', async ({ page, check, ready }) => {
    const me = await signIn(page);

    // A trip a week away with three things to do: one late, one done
    const tripId = await createTripThroughApi(page, COMING_UP);
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '換日圓', dueDate: localDay(-3).iso });
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '預訂晴空塔門票', description: '線上買比現場便宜' });
    await apiPost(page, `/api/trips/${tripId}/todos`, { title: '買旅遊平安險' });
    await page.goto(`/trips/${tripId}/todos`);
    await ready();
    await page.getByTestId('todo-toggle').nth(1).click();
    await expect(page.getByTestId('todo-progress-count')).toHaveText('1/3');

    // --- 總覽：出發前（空的、有內容）、旅途中、回程後、demo ---
    await page.goto(`/trips/${tripId}`);
    await ready();
    await check('overview, before the trip');

    const ahead = await createTripThroughApi(page, { title: '東京四天三夜', startOffset: 12, endOffset: 15, baseCurrency: 'JPY' });
    await page.goto(`/trips/${ahead}`);
    await ready();
    await check('overview, before the trip, nothing yet');
    await apiPost(page, `/api/trips/${ahead}/todos`, { title: '換日圓', dueDate: localDay(-2).iso });
    await addStopThroughForm(page, ahead, { name: '淺草寺', date: localDay(12).iso, startTime: '11:30', durationMinutes: 90 });
    await apiPost(page, `/api/trips/${ahead}/ghost-members`, { displayName: '阿哲' });
    await page.goto(`/trips/${ahead}`);
    await ready();
    await expect(page.getByTestId('overview-waiting')).toBeVisible();
    await check('overview, before the trip, with content');

    const underWay = await createTripThroughApi(page, { title: '台南三日', startOffset: -1, endOffset: 1 });
    await page.goto(`/trips/${underWay}`);
    await ready();
    await check('overview, during the trip, nothing planned');
    await addStopThroughForm(page, underWay, { name: '赤崁樓', date: localDay(0).iso, startTime: '00:00' });
    await addStopThroughForm(page, underWay, { name: '度小月', date: localDay(0).iso, startTime: '23:59', type: 'RESTAURANT' });
    await apiPost(page, `/api/trips/${underWay}/expenses`, {
      description: '牛肉湯', amount: 360, currency: 'TWD', paidBy: me.userId, splitType: 'EQUAL', category: 'FOOD',
      expenseDate: localDay(0).iso,
    });
    await page.goto(`/trips/${underWay}`);
    await ready();
    await expect(page.getByTestId('overview-stop-now')).toBeVisible();
    await check('overview, during the trip');

    const over = await createTripThroughApi(page, { title: '京都賞楓', startOffset: -20, endOffset: -16, baseCurrency: 'JPY' });
    await page.goto(`/trips/${over}`);
    await ready();
    await check('overview, after the trip, nothing recorded');
    await apiPost(page, `/api/trips/${over}/ghost-members`, { displayName: '美香' });
    for (const [description, amount, category] of [
      ['旅館三晚', 90000, 'ACCOMMODATION'], ['懷石料理', 24000, 'FOOD'], ['嵐山小火車', 3600, 'TRANSPORT'],
      ['伴手禮', 8400, 'SHOPPING'], ['門票', 2000, 'ENTERTAINMENT'], ['藥妝', 300, 'HEALTH'], ['寄物', 500, 'OTHER'],
    ] as const) {
      await apiPost(page, `/api/trips/${over}/expenses`, {
        description, amount, currency: 'JPY', paidBy: me.userId, splitType: 'EQUAL', category, expenseDate: localDay(-18).iso,
      });
    }
    await page.goto(`/trips/${over}`);
    await ready();
    await expect(page.getByTestId('overview-share')).toHaveCount(7);
    await check('overview, after the trip');

    await page.goto('/demo/trip');
    await ready();
    await check('demo overview');
    await page.getByTestId('overview-add-expense').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('demo overview, the sign-in prompt');
  });

  everyState(15, 'the route', async ({ page, check, ready }) => {
    await signIn(page);
    const underWay = await createTripThroughApi(page, { title: '台南三日', startOffset: -1, endOffset: 1 });
    await addStopThroughForm(page, underWay, { name: '赤崁樓', date: localDay(0).iso, startTime: '00:00' });
    await addStopThroughForm(page, underWay, { name: '度小月', date: localDay(0).iso, startTime: '23:59', type: 'RESTAURANT' });

    // --- 路線：空的一天、排好的一天（含預報）、站點、表單、錯誤、最短順序、demo ---
    const route = `/trips/${underWay}/activities`;
    await addStopThroughForm(page, underWay, { name: '安平古堡', date: localDay(0).iso, latitude: 23.0015, longitude: 120.1606, durationMinutes: 60 });
    await addStopThroughForm(page, underWay, { name: '神農街', date: localDay(0).iso, latitude: 22.9977, longitude: 120.1966, transportMode: 'TRANSIT' });
    await addStopThroughForm(page, underWay, { name: '林百貨', date: localDay(0).iso, latitude: 22.9918, longitude: 120.2023 });
    await page.goto(`${route}?day=3`);
    await ready();
    await check('route, a day without stops');

    await page.goto(route);
    await ready();
    await expect(page.getByTestId('route-weather')).toHaveAttribute('data-state', /.+/);
    await check('route, a day with stops');

    await page.locator('[data-sortable-handle]').first().click();
    await expect(page.locator('[data-sortable-handle]').first()).toHaveAttribute('aria-pressed', 'true');
    await check('route, the move buttons of a stop');
    await page.keyboard.press('Escape');

    await page.getByTestId('route-stop').nth(2).locator('a').click();
    await expect(page.getByTestId('stop-detail')).toBeVisible();
    await check('route, a stop in the sheet');
    await page.getByTestId('stop-edit').click();
    await expect(page.getByTestId('stop-form')).toBeVisible();
    await check('route, the sheet for editing');
    await page.getByTestId('stop-name').fill('');
    await page.getByTestId('stop-transport').selectOption('FLIGHT');
    await page.getByTestId('stop-save').click();
    await expect(page.getByTestId('stop-name')).toHaveAttribute('aria-invalid', 'true');
    await check('route, the sheet with errors');
    await page.getByTestId('stop-name').fill('台南');
    await expect(page.getByTestId('place-result').first()).toBeVisible();
    await check('route, the places found for a name');
    await page.keyboard.press('Escape');

    await page.goto(`${route}/optimize?day=2`);
    await ready();
    await expect(page.getByTestId('shorter')).toBeVisible();
    await check('route, a shorter order');

    await page.goto('/demo/trip/activities');
    await ready();
    await expect(page.getByTestId('route-weather')).toHaveAttribute('data-state', /.+/);
    await check('demo route');
    await page.getByTestId('route-stop').first().locator('a').click();
    await expect(page.getByTestId('stop-detail')).toBeVisible();
    await check('demo route, a stop in the sheet');
    await page.getByTestId('stop-edit').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('demo route, the sign-in prompt');
  });

  everyState(17, 'shared expenses', async ({ page, check, ready }) => {
    const me = await signIn(page);

    // --- 花費：空的、有內容（兩種幣別）、一筆、表單、分攤方式、錯誤、刪除前、demo ---
    const money = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
    const expenses = `/trips/${money}/expenses`;
    await page.goto(expenses);
    await ready();
    await check('expenses, empty');

    await shareExpenses(page, money, me.userId);
    await page.goto(expenses);
    await ready();
    await expect(page.getByTestId('expense-row')).toHaveCount(3);
    await check('expenses, with content');

    await page.getByTestId('expense-row').filter({ hasText: '一蘭拉麵' }).click();
    await expect(page.getByTestId('expense-detail')).toBeVisible();
    await check('expenses, an expense in the sheet');
    await page.getByTestId('expense-delete').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('expenses, the question before deleting');
    await page.getByTestId('confirm-dialog-cancel').click();
    await page.getByTestId('expense-edit').click();
    await expect(page.getByTestId('expense-form')).toBeVisible();
    await check('expenses, the sheet for editing');

    // Opened directly: the form for a new one, each way of sharing, and what the server says
    await page.goto(`${expenses}/create`);
    await ready();
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
    await check('expenses, the sheet for a new one');
    await page.getByTestId('expense-split-summary').click();
    await expect(page.getByTestId('expense-split-equal')).toBeVisible();
    await check('expenses, sharing equally');
    await page.locator('#split-mode [data-value="PERCENTAGE"]').click();
    await page.getByTestId('expense-share-percent').first().fill('50');
    await expect(page.getByTestId('expense-split-sum')).toHaveAttribute('data-state', 'off');
    await check('expenses, sharing by percentage');
    await page.locator('#split-mode [data-value="CUSTOM"]').click();
    await expect(page.getByTestId('expense-split-custom')).toBeVisible();
    await check('expenses, sharing by amount');
    await page.getByTestId('expense-save').click();
    await expect(page.getByTestId('expense-amount')).toHaveAttribute('aria-invalid', 'true');
    await check('expenses, the sheet with an error at the amount');
    await page.getByTestId('expense-amount').fill('10000');
    await page.getByTestId('expense-share-amount').first().fill('6000');
    await page.getByTestId('expense-save').click();
    await expect(page.getByTestId('expense-split-error')).toBeVisible();
    await check('expenses, the sheet with an error at the shares');

    await page.goto('/demo/trip/expenses');
    await ready();
    await check('demo expenses');
    await page.getByTestId('expense-row').first().click();
    await expect(page.getByTestId('expense-detail')).toBeVisible();
    await check('demo expenses, an expense in the sheet');
    await page.getByTestId('expense-edit').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('demo expenses, the sign-in prompt');
  });

  everyState(19, 'the statistics and settling up', async ({ page, check, ready }) => {
    const me = await signIn(page);
    const money = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
    await shareExpenses(page, money, me.userId);
    const expenses = `/trips/${money}/expenses`;
    const tripId = await createTripThroughApi(page, COMING_UP);

    // --- 統計（抽屜）與結算：要付的、標記一筆之後（含說明）、沒有帳、demo ---
    await page.goto(`${expenses}/statistics`);
    await ready();
    await expect(page.getByTestId('daily-chart')).toBeVisible();
    await check('expenses, the statistics in the sheet');

    const settlement = `/trips/${money}/settlement`;
    await page.goto(settlement);
    await ready();
    await expect(page.getByTestId('settle-card').first()).toBeVisible();
    await check('settlement, payments to make');
    await page.getByTestId('settle-pay').first().click();
    await expect(page.getByTestId('settle-card-paid').first()).toBeVisible();
    await check('settlement, one marked as paid');
    await payTheRest(page);
    await check('settlement, everything paid');

    await page.goto(`/trips/${tripId}/settlement`);
    await ready();
    await expect(page.getByTestId('settle-board')).toHaveAttribute('data-state', 'none');
    await check('settlement, nothing recorded');

    await page.goto('/demo/trip/settlement');
    await ready();
    await check('demo settlement');
    await page.getByTestId('settle-pay').first().click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('demo settlement, the sign-in prompt');
    await page.goto('/demo/trip/expenses/statistics');
    await ready();
    await expect(page.getByTestId('daily-chart')).toBeVisible();
    await check('demo expenses, the statistics in the sheet');
  });

  everyState(21, 'personal spending', async ({ page, check, ready }) => {
    const me = await signIn(page);
    const tripId = await createTripThroughApi(page, COMING_UP);
    const money = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
    await shareExpenses(page, money, me.userId);
    await payEverything(page, money);

    // --- 個人花費：空的、表單、表單有錯、有內容與圖、預算（表單、快到上限、超出）、編輯、demo ---
    const personal = `/trips/${tripId}/expenses?tab=personal`;
    await page.goto(personal);
    await ready();
    await expect(page.getByTestId('empty-state')).toBeVisible();
    await check('personal spending, nothing yet');
    await page.getByTestId('personal-add-first').click();
    await expect(page.getByTestId('personal-form')).toBeVisible();
    await check('personal spending, the sheet for a new one');
    await page.getByTestId('personal-save').click();
    await expect(page.getByTestId('personal-amount')).toHaveAttribute('aria-invalid', 'true');
    await check('personal spending, the sheet with an error at the amount');
    await page.getByTestId('personal-amount').fill('4500');
    await page.getByTestId('personal-description').fill('一蘭拉麵');
    await page.getByTestId('personal-save').click();
    await expect(page.getByTestId('personal-row')).toHaveCount(1);
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await check('personal spending, one recorded, the pictures');
    await page.getByTestId('personal-budget-edit').click();
    await expect(page.getByTestId('budget-form')).toBeVisible();
    await check('personal spending, the budget in the sheet');
    await page.getByTestId('budget-save').click();
    await expect(page.getByTestId('budget-amount')).toHaveAttribute('aria-invalid', 'true');
    await check('personal spending, the budget with an error');
    await page.getByTestId('budget-amount').fill('50000');
    await page.getByTestId('budget-save').click();
    await expect(page.getByTestId('personal-budget')).toHaveAttribute('data-level', 'ok');
    await check('personal spending, inside the budget');
    await page.getByTestId('personal-budget-edit').click();
    await page.getByTestId('budget-amount').fill('5000');
    await page.getByTestId('budget-save').click();
    await expect(page.getByTestId('personal-budget')).toHaveAttribute('data-level', 'warn');
    await check('personal spending, near the budget');
    await page.getByTestId('personal-budget-edit').click();
    await page.getByTestId('budget-amount').fill('3000');
    await page.getByTestId('budget-save').click();
    await expect(page.getByTestId('personal-budget')).toHaveAttribute('data-level', 'over');
    await check('personal spending, over the budget');
    await page.getByTestId('personal-row').first().click();
    await expect(page.getByTestId('personal-delete')).toBeVisible();
    await check('personal spending, editing one');
    await page.getByTestId('personal-delete').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('personal spending, the question before deleting');

    await page.goto(`/trips/${money}/expenses?tab=personal`);
    await ready();
    await expect(page.getByTestId('personal-row-shared').first()).toBeVisible();
    await check('personal spending, parts of shared expenses');

    await page.goto('/demo/trip/personal-expenses');
    await ready();
    await expect(page.getByTestId('daily-chart')).toBeVisible();
    await check('demo personal spending');
    await page.getByTestId('personal-add').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('demo personal spending, the sign-in prompt');
  });

  everyState(23, 'documents', async ({ page, check, ready }) => {
    await signIn(page);
    const money = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });

    // --- 文件：空的、表單、表單有錯、依站點分組、圖片與 PDF 的細節、刪除前的確認、demo ---
    const documents = `/trips/${money}/documents`;
    await addStopThroughForm(page, money, { name: '晴空塔', date: localDay(0).iso, startTime: '10:00' });
    await page.goto(documents);
    await ready();
    await expect(page.getByTestId('empty-state')).toBeVisible();
    await check('documents, nothing yet');
    await page.getByTestId('document-upload-first').click();
    await expect(page.getByTestId('document-upload-form')).toBeVisible();
    await check('documents, the upload form in the sheet');
    await page.getByTestId('document-upload').click();
    await expect(page.getByTestId('document-file')).toHaveAttribute('aria-invalid', 'true');
    await check('documents, the form with an error at the file');
    const picture = Buffer.from(
      'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
      'base64'
    );
    await page.getByTestId('document-file').setInputFiles({ name: 'ticket.png', mimeType: 'image/png', buffer: picture });
    await page.getByTestId('document-name').fill('晴空塔門票');
    await page.getByTestId('document-where').selectOption({ label: '10:00　晴空塔' });
    await page.getByTestId('document-upload').click();
    await expect(page.getByTestId('document-row')).toHaveCount(1);
    await page.getByTestId('document-upload-open').click();
    await expect(page.getByTestId('document-upload-form')).toBeVisible();
    await page.getByTestId('document-file').setInputFiles({
      name: 'eticket.pdf',
      mimeType: 'application/pdf',
      buffer: Buffer.from('%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n'),
    });
    await page.getByTestId('document-upload').click();
    await expect(page.getByTestId('document-row')).toHaveCount(2);
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await check('documents, listed under a stop and before the trip');
    await page.getByTestId('document-row').filter({ hasText: '晴空塔門票' }).click();
    await expect(page.getByTestId('document-preview-image')).toBeVisible();
    await check('documents, an image in the sheet');
    await page.getByTestId('document-delete').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('documents, the question before deleting');
    await page.getByTestId('confirm-dialog-cancel').click();
    await page.getByTestId('route-sheet-close').click();
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await page.getByTestId('document-row').filter({ hasText: 'eticket.pdf' }).click();
    await expect(page.getByTestId('document-detail')).toBeVisible();
    await check('documents, a PDF in the sheet');

    await page.goto('/demo/trip/documents');
    await ready();
    await expect(page.getByTestId('document-row')).toHaveCount(4);
    await check('demo documents');
    await page.getByTestId('document-row').first().click();
    await expect(page.getByTestId('document-detail')).toBeVisible();
    await check('demo documents, a sample document in the sheet');
    await page.getByTestId('route-sheet-close').click();
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await page.getByTestId('document-upload-open').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('demo documents, the sign-in prompt');
  });

  everyState(25, 'members and invitations', async ({ page, browser, theme, check, ready }) => {
    const me = await signIn(page);
    const money = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
    await shareExpenses(page, money, me.userId);
    await payEverything(page, money);

    // --- 成員：抽屜、連結與表單有錯、建立者看一位成員與一位還沒加入的人、移出前的確認、
    //     不是建立者看到的、demo；邀請頁：不能用的連結、可以加入 ---
    const members = `/trips/${money}/members`;
    await page.goto(members);
    await ready();
    await expect(page.getByTestId('member-sheet')).toBeVisible();
    await check('members, the sheet opened by its address');
    await page.getByTestId('member-invite-create').click();
    await expect(page.getByTestId('member-invite-link')).toBeVisible();
    const invitation = new URL(await page.getByTestId('member-invite-link').inputValue()).pathname;
    await page.getByTestId('member-waiting-open').click();
    await page.getByTestId('member-waiting-add').click();
    await expect(page.getByTestId('member-waiting-name')).toHaveAttribute('aria-invalid', 'true');
    await check('members, a link in use, a notification, and the form with an error at the name');

    const friend = await joinTrip(browser, page, money, { name: '阿哲', role: 'VIEWER' });
    try {
      await page.reload();
      await ready();
      await page.getByTestId('member-row').filter({ hasText: '阿哲' }).click();
      await expect(page.getByTestId('member-role-form')).toBeVisible();
      await check('members, a member the owner manages');
      await page.getByTestId('member-remove').click();
      await expect(page.getByTestId('confirm-dialog')).toBeVisible();
      await check('members, the question before taking someone out');
      await page.getByTestId('confirm-dialog-cancel').click();
      await expect(page.getByTestId('confirm-dialog')).toBeHidden();
      await page.getByTestId('member-back').click();
      await page.getByTestId('member-row').filter({ hasText: '大輝' }).click();
      await expect(page.getByTestId('member-merge-form')).toBeVisible();
      await check('members, someone who has not joined, with who can take their records over');

      await setTheme(friend.page, theme);
      await friend.page.goto(members);
      await expect(friend.page.locator('html')).toHaveAttribute('data-app-js', 'ready');
      await expect(friend.page.getByTestId('member-leave')).toBeVisible();
      await check('members, for someone who can only look', friend.page);
    } finally {
      await friend.context.close();
    }

    await page.goto('/demo/trip/members');
    await ready();
    await expect(page.getByTestId('member-sheet')).toBeVisible();
    await check('demo members');

    await page.goto('/invite/there-is-no-such-invite-0123456789');
    await ready();
    await expect(page.getByTestId('invite-problem')).toBeVisible();
    await check('invite, a link that cannot be used');
    // Someone else's account: the owner is sent straight to the trip
    await authenticateTestUser(page, { email: uniqueEmail('a11y-invited'), name: '小綠' });
    await page.goto(invitation);
    await ready();
    await expect(page.getByTestId('invite-accept')).toBeVisible();
    await check('invite, a trip one can join');
  });

  everyState(27, 'the trip list and the settings of a trip', async ({ page, check, ready }) => {
    await signIn(page, '小綠');

    // --- 行程清單與行程表單：沒有行程（含說明卡）、新增的抽屜與有錯、三組都有、
    //     行程設定與有錯、刪除前的確認 ---
    await page.context().clearCookies({ name: 'wego_intro' });
    await page.goto('/trips');
    await ready();
    await expect(page.getByTestId('trip-intro')).toBeVisible();
    await expect(page.getByTestId('empty-state')).toBeVisible();
    await check('trip list, no trips yet, with the card that says what the product is for');
    await page.getByTestId('trip-create').click();
    await expect(page.getByTestId('trip-form')).toBeVisible();
    await check('trip list, the sheet for a new trip');
    await page.getByTestId('trip-save').click();
    await expect(page.getByTestId('trip-dates-error')).toBeVisible();
    await check('trip list, the sheet with errors at the name and the days');
    await page.getByTestId('trip-cover').setInputFiles({ name: 'notes.txt', mimeType: 'text/plain', buffer: Buffer.from('x') });
    await page.getByTestId('trip-name').fill('東京四天');
    await setTripDates(page, localDay(12).iso, localDay(15).iso);
    await page.getByTestId('trip-save').click();
    await expect(page.getByTestId('trip-cover-error')).toBeVisible();
    await check('trip list, the sheet with an error at the cover');

    await createTripThroughApi(page, { title: '這幾天的首爾', startOffset: -1, endOffset: 1 });
    const mine = await createTripThroughApi(page, { title: '下個月的東京', startOffset: 12, endOffset: 15 });
    await createTripThroughApi(page, { title: '名字很長很長的北海道道東冬季流冰與溫泉十日', startOffset: 400, endOffset: 409 });
    await createTripThroughApi(page, { title: '去年的大阪', startOffset: -40, endOffset: -36 });
    await page.goto('/trips');
    await ready();
    await expect(page.locator('[data-testid^="trip-group-"]')).toHaveCount(3);
    await check('trip list, trips under way, coming up and over');

    await page.goto(`/trips/${mine}/edit`);
    await ready();
    await expect(page.getByTestId('trip-form')).toBeVisible();
    await check('trip settings in the sheet');
    await page.getByTestId('trip-name').fill('');
    await page.getByTestId('trip-save').click();
    await expect(page.getByTestId('trip-name')).toHaveAttribute('aria-invalid', 'true');
    await check('trip settings with an error at the name');
    await page.getByTestId('trip-delete').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('trip settings, the question before deleting the trip');
  });

  everyState(29, 'the assistant', async ({ page, check, found, ready }) => {
    await signIn(page, '小綠');
    const mine = await createTripThroughApi(page, { title: '下個月的東京', startOffset: 12, endOffset: 15 });

    // --- 助手：剛打開（建議問題）、等待回覆、有回覆（標題、清單、來源）與查最新資訊打開、
    //     回覆失敗、字數到上限、回覆到一半中斷；範例行程還有問題可以問、問完了 ---
    //     （問題先送到串流的網址；用一整份 JSON 回它，頁面照樣收）
    let chatCalls = 0;
    await page.route(/\/api\/(trips\/[^/]+|demo)\/chat(\/stream)?$/, async (route) => {
      chatCalls += 1;
      const ok = (reply: string, sources?: object[]) =>
        route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify({ success: true, data: { reply, sources } }) });
      if (route.request().url().includes('/api/demo/')) return ok('淺草寺到晴空塔搭東武晴空塔線，一站就到。');
      if (chatCalls === 1) {
        await new Promise((resolve) => setTimeout(resolve, 2500));
        return ok('## 午餐\n附近有**兩家**：\n- 一蘭拉麵\n- 大黑家天婦羅\n\n1. 從雷門出來右轉\n2. 過兩個路口', [
          { title: '一蘭 淺草店', url: 'https://example.com/ichiran' },
        ]);
      }
      if (chatCalls === 2) return route.fulfill({ status: 500, contentType: 'application/json', body: '{"success":false}' });
      // A stream that fails after its first piece
      return route.fulfill({
        status: 200,
        contentType: 'text/event-stream',
        body: `event:delta\ndata:${JSON.stringify({ text: '## 晚餐\n可以去**大黑家**，' })}\n\nevent:error\ndata:{"status":504}\n\n`,
      });
    });
    await page.goto(`/trips/${mine}/todos`);
    await ready();
    await page.getByTestId('chat-toggle').click();
    await expect(page.getByTestId('chat-suggestion')).toHaveCount(3);
    await check('assistant, just opened');
    await page.getByTestId('chat-search-toggle').click();
    await page.getByTestId('chat-input').fill('淺草附近午餐吃什麼？');
    await page.getByTestId('chat-input').press('Enter');
    await expect(page.getByTestId('chat-waiting')).toBeVisible();
    // No wait here: the reply is two and a half seconds away
    found.push(...(await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze()).violations.map((v) => `assistant, waiting: ${v.id}${where(v)}`));
    await expect(page.getByTestId('chat-sources')).toBeVisible();
    await check('assistant, a reply with a list and sources');
    await page.getByTestId('chat-input').fill('那晚餐呢');
    await page.getByTestId('chat-input').press('Enter');
    await expect(page.getByTestId('chat-message-error')).toBeVisible();
    await page.getByTestId('chat-input').fill('a'.repeat(470));
    await check('assistant, a failure with the way to ask again, and the count at its limit');
    await page.getByTestId('chat-input').fill('晚餐吃什麼');
    await page.getByTestId('chat-input').press('Enter');
    await expect(page.locator('[data-testid="chat-message-bot"][data-state="partial"]')).toBeVisible();
    await expect(page.getByTestId('chat-message-error')).toHaveCount(2);
    await check('assistant, a reply that stopped half-way');
    await page.keyboard.press('Escape');

    await page.goto('/demo/trip/todos');
    await ready();
    await page.getByTestId('chat-toggle').click();
    await expect(page.getByTestId('chat-limit')).toContainText('還剩');
    await check('assistant in the demo, questions left');
    for (let asked = 1; asked <= 3; asked++) {
      await page.getByTestId('chat-input').fill(`第 ${asked} 個問題`);
      await page.getByTestId('chat-input').press('Enter');
      await expect(page.getByTestId('chat-message-bot')).toHaveCount(asked + 1);
    }
    await expect(page.getByTestId('chat-limit-signin')).toBeVisible();
    await check('assistant in the demo, no questions left');
    await page.evaluate(() => sessionStorage.clear());
    await page.unroute(/\/api\/(trips\/[^/]+|demo)\/chat(\/stream)?$/);
  });

  everyState(31, 'expenses and documents across trips, and the profile', async ({ page, check, ready }) => {
    // --- 全站花費、全站文件、我的：有資料、搜尋有結果與沒有結果、修改暱稱的抽屜與有錯、
    //     另一個還沒有任何東西的人看到的空狀態 ---
    const reader = await authenticateTestUser(page, { email: uniqueEmail('a11y-all'), name: '小明' });
    await page.goto('/trips');
    for (const [title, currency, paidByReader] of [['東京四天', 'JPY', true], ['台南兩天', 'TWD', false], ['宜蘭一天', 'TWD', null]] as const) {
      const trip = await createTripThroughApi(page, { title, startOffset: -1, endOffset: 2, baseCurrency: currency });
      const other = await addPersonWithoutAccount(page, trip, '美香');
      if (paidByReader === null) {
        // Each paid the same: nothing either way
        await addExpenseThroughApi(page, trip, { description: '午餐', amount: 800, paidBy: reader.userId, currency });
        await addExpenseThroughApi(page, trip, { description: '門票', amount: 800, paidBy: other, currency });
      } else {
        await addExpenseThroughApi(page, trip, { description: '住宿', amount: 9000, paidBy: paidByReader ? reader.userId : other, currency });
      }
      const sent = await page.request.post(`/trips/${trip}/documents`, {
        multipart: {
          file: { name: 'ticket.png', mimeType: 'image/png', buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64') },
          description: `${title}的車票`, category: 'tickets', where: '', _csrf: await getCSRFToken(page),
        },
        headers: { 'HX-Request': 'true' },
        maxRedirects: 0,
      });
      expect(sent.status()).toBe(200);
    }
    await page.goto('/expenses');
    await ready();
    await expect(page.getByTestId('expense-overview-figure')).toHaveCount(2);
    await expect(page.getByTestId('expense-overview-trip')).toHaveCount(3);
    await check('expenses across trips: to get back, to pay, and neither');
    await page.goto('/documents');
    await ready();
    await expect(page.getByTestId('document-overview-row').first()).toBeVisible();
    await check('documents across trips');
    await page.getByTestId('document-search-input').fill('車票');
    await page.getByTestId('document-search-submit').click();
    await expect(page.getByTestId('document-overview-found')).toBeVisible();
    await check('documents across trips, a search with results');
    await page.goto(`/documents?search=${encodeURIComponent('沒有這份文件')}`);
    await ready();
    await expect(page.getByTestId('empty-state')).toBeVisible();
    await check('documents across trips, a search without results');

    await page.goto('/profile');
    await ready();
    await check('profile');
    await page.getByTestId('profile-edit').click();
    await expect(page.getByTestId('profile-form')).toBeVisible();
    await check('profile, the sheet that changes the name');
    await page.getByTestId('profile-nickname-input').fill('');
    await page.getByTestId('profile-form-submit').click();
    await expect(page.getByTestId('profile-nickname-input')).toHaveAttribute('aria-invalid', 'true');
    await check('profile, the sheet with an error at the name');

    await authenticateTestUser(page, { email: uniqueEmail('a11y-new'), name: '新來的人' });
    await page.goto('/expenses');
    await ready();
    await expect(page.getByTestId('empty-state')).toBeVisible();
    await check('expenses across trips, nothing yet');
    await page.goto('/documents');
    await ready();
    await expect(page.getByTestId('empty-state')).toBeVisible();
    await check('documents across trips, nothing yet');
  });

  everyState(33, 'the landing page, signing in, and the error pages', async ({ page, check, ready }) => {
    await signIn(page, '新來的人');

    // --- 首頁、登入、錯誤頁 ---
    await page.goto('/');
    await ready();
    await expect(page.getByTestId('home-trips')).toBeVisible();
    await check('landing page, signed in');
    await page.goto('/no-such-page-here');
    await expect(page.getByTestId('error-title')).toBeVisible();
    await check('error page, an address that does not exist');
    await page.goto('/trips/not-an-id');
    await expect(page.getByTestId('error-title')).toBeVisible();
    await check('error page, an address in the wrong form');

    await page.context().clearCookies({ name: 'JSESSIONID' });
    await page.goto('/');
    await ready();
    await expect(page.getByTestId('auth-google-login')).toBeVisible();
    await check('landing page');
    await page.goto('/login');
    await expect(page.getByTestId('login-browsers')).toBeVisible();
    await check('sign-in page');
    await page.goto('/login?error=true&expired=true&demo');
    await expect(page.getByTestId('login-demo-note')).toBeVisible();
    await check('sign-in page with every message');
  });

  everyState(35, 'a trip shared with a link', async ({ page, browser, theme, check, ready }) => {
    const me = await signIn(page);
    const trip = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2, baseCurrency: 'JPY' });
    await shareExpenses(page, trip, me.userId);
    await addStopThroughForm(page, trip, { name: '淺草寺', date: localDay(0).iso, startTime: '10:00' });
    await apiPost(page, `/api/trips/${trip}/todos`, { title: '訂機票' });

    // --- 分享的人：分享中的成員抽屜、停止前的確認、看板上的「連結分享中」 ---
    await page.goto(`/trips/${trip}/members`);
    await ready();
    await page.getByTestId('member-share-start').click();
    await expect(page.getByTestId('member-share-link')).toBeVisible();
    const link = new URL(await page.getByTestId('member-share-link').inputValue()).pathname;
    await check('members, a trip that is shared, and the notification');
    await page.getByTestId('member-share-stop').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    await check('members, the question before sharing stops');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(page.getByTestId('confirm-dialog')).toBeHidden();
    await page.goto(`/trips/${trip}`);
    await ready();
    await expect(page.getByTestId('trip-shared')).toBeVisible();
    await check('the overview of a trip that is shared');

    // --- 沒有登入、拿著連結的人：每一頁、成員抽屜、失效頁 ---
    const reader = await browser.newContext({ baseURL: process.env.BASE_URL || 'http://localhost:8080' });
    await prepareContext(reader);
    try {
      const view = await reader.newPage();
      await setTheme(view, theme);
      await view.goto(link);
      await view.waitForURL(new RegExp(`/trips/${trip}$`));
      const pages: Array<[string, string]> = [
        ['', 'trip-overview-page'], ['/activities', 'route-page'], ['/expenses', 'expense-page'],
        ['/expenses/statistics', 'share-note'], ['/settlement', 'settlement-page'],
        ['/documents', 'document-page'], ['/todos', 'todo-page'], ['/members', 'member-sheet'],
      ];
      for (const [address, shown] of pages) {
        await view.goto(`/trips/${trip}${address}`);
        await expect(view.locator('html')).toHaveAttribute('data-app-js', 'ready');
        await expect(view.getByTestId(shown)).toBeVisible();
        await expect(view.getByTestId('share-note')).toBeVisible();
        await check(`a shared trip read without signing in: ${address || 'the overview'}`, view);
      }
      await view.goto('/share');
      await expect(view.getByTestId('share-ended')).toBeVisible();
      await check('a share link that no longer works', view);
    } finally {
      await reader.close();
    }
  });
});
