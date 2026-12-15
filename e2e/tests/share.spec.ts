import type { Browser, BrowserContext, Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import {
  addExpenseThroughApi,
  apiDelete,
  apiPost,
  createTestActivity,
  createTestTodo,
  createTripThroughApi,
  getCSRFToken,
  joinTrip,
  transitionOver,
} from '../fixtures/test-setup';

/**
 * Sharing a trip with a link (ADR-011): someone who may invite turns sharing on in the
 * members sheet; whoever holds the link reads every page of the trip without signing in,
 * and can change nothing; turning sharing off ends it at once.
 *
 * Who may share, what a reader is refused and every message are checked on the server
 * (ShareLinkServiceTest, ShareViewerFilterTest, ShareLinkIntegrationTest,
 * MemberWebControllerTest). Here: that it holds together in a browser, on every page.
 *
 * Test ID mapping:
 * - E2E-SHARE-001: sharing is turned on in the members sheet; the address is kept and copied; the overview says so
 * - E2E-SHARE-002: the link leads straight to the trip; every page can be read without signing in, and offers nothing to change
 * - E2E-SHARE-003: a reader changes nothing — the page explains, the server refuses — and the link opens that trip only
 * - E2E-SHARE-004: stopping asks first; the reader's next page says the link no longer works; sharing again is a new link
 * - E2E-SHARE-005: an editor may share and stop; a viewing member sees nothing of it
 * - E2E-SHARE-006: without JavaScript: sharing and stopping redirect, and the reader's pages are whole
 * - E2E-SHARE-007: on a phone nothing scrolls sideways and what can be pressed is large enough
 * - E2E-SHARE-008: what the owner noted about people not yet joined is for members: not for a reader, not for someone who was removed
 */

const everyone = (page: Page) => page.getByTestId('member-sheet');
const avatars = (page: Page) => page.getByTestId('trip-members-link');
const shareBox = (page: Page) => page.getByTestId('member-share');
const shareLink = (page: Page) => page.getByTestId('member-share-link');
const note = (page: Page) => page.getByTestId('share-note');
const success = (page: Page) => page.locator('[data-testid="toast-region"] [data-testid="toast-success"]');
const warning = (page: Page) => page.locator('[data-testid="toast-region"] [data-testid="toast-warning"]');
const confirmDialog = (page: Page) => page.getByTestId('confirm-dialog');
const path = (page: Page) => new URL(page.url()).pathname;

/** Signs in as 小明 and makes a trip with something on every page. */
async function makeTrip(page: Page): Promise<{ tripId: string; userId: string }> {
  const user = await authenticateTestUser(page, { email: uniqueEmail('share'), name: '小明' });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: 12, endOffset: 15, baseCurrency: 'JPY' });
  await createTestActivity(page, tripId, { placeName: '淺草寺' });
  await createTestTodo(page, tripId, '訂機票');
  await addExpenseThroughApi(page, tripId, { description: '機場快線', amount: 3000, paidBy: user.userId });
  return { tripId, userId: user.userId };
}

async function openSheet(page: Page, tripId: string): Promise<void> {
  await page.goto(`/trips/${tripId}`);
  await avatars(page).click();
  await expect(everyone(page)).toBeVisible();
}

/** Turns sharing on in the members sheet; the address of the link, as a path. */
async function share(page: Page, tripId: string): Promise<string> {
  await openSheet(page, tripId);
  await page.getByTestId('member-share-start').click();
  await expect(shareLink(page)).toBeVisible();
  return new URL(await shareLink(page).inputValue()).pathname;
}

/** A browser of someone who is not signed in. */
async function stranger(browser: Browser, baseURL: string | undefined, options: { javaScriptEnabled?: boolean } = {}) {
  const context: BrowserContext = await browser.newContext({ baseURL, ...options });
  await prepareContext(context);
  return { context, page: await context.newPage() };
}

test.describe('Sharing a trip with a link', () => {
  test('E2E-SHARE-001: sharing is turned on in the members sheet; the address is kept and copied; the overview says so', async ({ page, context, browserName }) => {
    const { tripId } = await makeTrip(page);
    await openSheet(page, tripId);

    await expect(shareBox(page)).toContainText('拿到連結的人不用登入，就能看這個行程的全部內容，包含花費與文件，但不能修改。');
    await expect(page.getByTestId('member-share-on')).toHaveCount(0);
    await expect(page.getByTestId('trip-shared')).toHaveCount(0);

    await page.getByTestId('member-share-start').click();
    await expect(shareLink(page)).toHaveValue(/\/share\/[A-Za-z0-9_-]{20,}$/);
    await expect(page.getByTestId('member-share-on')).toHaveText('分享中');
    await expect(success(page).filter({ hasText: '分享連結好了' })).toBeVisible();
    await expect(page.getByTestId('member-share-start')).toHaveCount(0);
    // The sheet did not close, and the overview underneath already says it
    expect(path(page)).toBe(`/trips/${tripId}/members`);
    await expect(page.getByTestId('trip-shared')).toHaveText('連結分享中');
    const address = await shareLink(page).inputValue();

    if (browserName === 'chromium') await context.grantPermissions(['clipboard-read', 'clipboard-write']);
    await page.getByTestId('member-share-copy').click();
    if (browserName === 'chromium') {
      await expect(success(page).filter({ hasText: '已複製分享連結' })).toBeVisible();
      expect(await page.evaluate(() => navigator.clipboard.readText())).toBe(address);
    } else {
      await expect(page.locator('[data-testid="toast-region"]')).toContainText(/已複製分享連結|已選取，請自己按複製/);
    }

    // The same link is there the next time; it is not the invite link
    await page.reload();
    await expect(shareLink(page)).toHaveValue(address);
    await expect(page.getByTestId('trip-shared')).toBeVisible();
    await expect(page.getByTestId('member-invite-create')).toBeVisible();
  });

  test('E2E-SHARE-002: the link leads straight to the trip; every page can be read without signing in, and offers nothing to change', async ({ page, browser, baseURL }) => {
    const { tripId } = await makeTrip(page);
    const link = await share(page, tripId);

    const reader = await stranger(browser, baseURL);
    try {
      const view = reader.page;
      // Without the link: the sign-in page
      await view.goto(`/trips/${tripId}`);
      await expect(view.getByTestId('login-page')).toBeVisible();

      await view.goto(link);
      await view.waitForURL(new RegExp(`/trips/${tripId}$`));
      await expect(view.getByTestId('trip-title')).toHaveText('東京四天');
      await expect(note(view)).toHaveText('這是分享給你的行程，只能看，不能修改。');
      // The overview: no settings, no assistant, and the way back is the home page
      await expect(view.getByTestId('trip-edit')).toHaveCount(0);
      await expect(view.getByTestId('chat-toggle')).toHaveCount(0);
      await expect(view.getByTestId('nav-back')).toHaveAttribute('href', '/');
      await expect(view.getByTestId('nav-back')).toHaveAccessibleName('返回首頁');
      await expect(view.getByTestId('trip-shared')).toHaveCount(0);

      // Every page of the trip, through the trip's own navigation
      const pages: Array<[string, string, string, string[]]> = [
        ['activities', 'route-page', '淺草寺', ['route-add', 'route-add-first', 'stop-edit']],
        ['expenses', 'expense-page', '機場快線', ['expense-add', 'expense-add-first', 'expense-tab-personal']],
        ['documents', 'document-page', '', ['document-upload-open']],
        ['todos', 'todo-page', '訂機票', ['todo-add']],
      ];
      for (const [item, pageId, text, absent] of pages) {
        await view.getByTestId(`nav-trip-${item}`).click();
        await view.waitForURL(new RegExp(`/trips/${tripId}/${item}$`));
        await expect(view.getByTestId(pageId)).toBeVisible();
        if (text) await expect(view.getByTestId(pageId)).toContainText(text);
        await expect(note(view), item).toBeVisible();
        await expect(view.getByTestId('chat-toggle'), item).toHaveCount(0);
        for (const id of absent) {
          await expect(view.getByTestId(id), `${item}: ${id}`).toHaveCount(0);
        }
      }

      // The settling page and the figures, which the expense page leads to
      await view.goto(`/trips/${tripId}/settlement`);
      await expect(view.getByTestId('settlement-page')).toBeVisible();
      await expect(note(view)).toBeVisible();
      await view.goto(`/trips/${tripId}/expenses/statistics`);
      await expect(note(view)).toBeVisible();

      // The members: who is in the trip, and nothing to hand out or to leave
      await view.goto(`/trips/${tripId}`);
      await avatars(view).click();
      await expect(everyone(view)).toBeVisible();
      await expect(view.getByTestId('member-name')).toHaveText('小明');
      for (const id of ['member-invite', 'member-share', 'member-waiting', 'member-leave']) {
        await expect(view.getByTestId(id), id).toHaveCount(0);
      }

      // The brand leads home: a reader has no trip list
      await expect(view.getByTestId('nav-trip-brand')).toHaveAttribute('href', '/');
    } finally {
      await reader.context.close();
    }
  });

  test('E2E-SHARE-003: a reader changes nothing — the page explains, the server refuses — and the link opens that trip only', async ({ page, browser, baseURL }) => {
    const { tripId } = await makeTrip(page);
    const link = await share(page, tripId);
    const other = await createTripThroughApi(page, { title: '大阪三天', startOffset: 30, endOffset: 32 });

    const reader = await stranger(browser, baseURL);
    try {
      const view = reader.page;
      await view.goto(link);
      await view.waitForURL(new RegExp(`/trips/${tripId}$`));
      await view.goto(`/trips/${tripId}/todos`);
      await expect(view.getByTestId('todo-page')).toContainText('訂機票');

      // A form that a page might still show: answered before anything is sent
      const sent: string[] = [];
      view.on('request', (request) => {
        if (request.method() !== 'GET') sent.push(`${request.method()} ${new URL(request.url()).pathname}`);
      });
      await view.evaluate((address) => {
        const form = document.createElement('form');
        form.method = 'post';
        form.action = address;
        const button = document.createElement('button');
        button.type = 'submit';
        button.textContent = '加一項';
        button.dataset.testid = 'stray-write';
        form.append(button);
        document.querySelector('main')?.append(form);
      }, `/trips/${tripId}/todos`);
      await view.getByTestId('stray-write').click();
      await expect(warning(view)).toContainText('這個行程只能看');
      await expect(warning(view)).toContainText('這是分享給你的行程，不能修改。');
      expect(sent).toEqual([]);
      expect(path(view)).toBe(`/trips/${tripId}/todos`);

      // Sent anyway: refused before it reaches a controller
      const token = await getCSRFToken(view);
      const plain = await view.request.post(`/trips/${tripId}/todos`, { form: { _csrf: token, title: '多帶一把傘' }, maxRedirects: 0 });
      expect(plain.status()).toBe(403);
      const htmx = await view.request.post(`/trips/${tripId}/todos`, {
        form: { _csrf: token, title: '多帶一把傘' },
        headers: { 'HX-Request': 'true' },
        maxRedirects: 0,
      });
      expect(htmx.status()).toBe(200);
      expect(htmx.headers()['hx-trigger']).toBe('wego:share-prompt');
      const api = await view.request.post(`/api/trips/${tripId}/todos`, {
        data: { title: '多帶一把傘' },
        headers: { 'X-XSRF-TOKEN': token },
        maxRedirects: 0,
      });
      expect(api.status()).toBe(403);
      await view.reload();
      await expect(view.getByTestId('todo-page')).not.toContainText('多帶一把傘');

      // Everything else still asks to sign in
      for (const address of ['/trips', '/profile', `/trips/${other}`]) {
        await view.goto(address);
        await expect(view.getByTestId('login-page'), address).toBeVisible();
      }
    } finally {
      await reader.context.close();
    }
  });

  test('E2E-SHARE-004: stopping asks first; the reader\'s next page says the link no longer works; sharing again is a new link', async ({ page, browser, baseURL }) => {
    const { tripId } = await makeTrip(page);
    const link = await share(page, tripId);

    const reader = await stranger(browser, baseURL);
    try {
      const view = reader.page;
      await view.goto(link);
      await view.waitForURL(new RegExp(`/trips/${tripId}$`));

      // Changing one's mind: nothing happens
      await page.getByTestId('member-share-stop').click();
      await expect(confirmDialog(page)).toContainText('停止分享？');
      await expect(confirmDialog(page)).toContainText('現在的連結會失效，拿到連結的人不能再看。之後要再分享，會是一個新的連結。');
      await page.getByTestId('confirm-dialog-cancel').click();
      // The dialog leaves the page when its exit has played
      await expect(confirmDialog(page)).toHaveCount(0);
      await expect(shareLink(page)).toBeVisible();

      await page.getByTestId('member-share-stop').click();
      await page.getByTestId('confirm-dialog-confirm').click();
      await expect(success(page).filter({ hasText: '已停止分享，原本的連結不能用了。' })).toBeVisible();
      await expect(page.getByTestId('member-share-start')).toBeVisible();
      await expect(page.getByTestId('member-share-on')).toHaveCount(0);
      await expect(page.getByTestId('trip-shared')).toHaveCount(0);

      // The reader, on their next page
      await view.getByTestId('nav-trip-todos').click();
      await view.waitForURL(/\/share$/);
      await expect(view.getByTestId('share-ended')).toContainText('這個分享連結已經停止');
      await expect(view.getByTestId('share-ended')).toContainText('請分享的人再給你一個新的連結。');
      await expect(view.getByTestId('nav-trip')).toHaveCount(0);
      // The old link, and the trip's own address
      await view.goto(link);
      await expect(view.getByTestId('share-ended')).toBeVisible();
      await expect(view.locator('body')).not.toContainText('東京四天');
      await view.goto(`/trips/${tripId}`);
      await expect(view.getByTestId('login-page')).toBeVisible();

      // Sharing again: another link, and it works
      await page.getByTestId('member-share-start').click();
      await expect(shareLink(page)).toBeVisible();
      const next = new URL(await shareLink(page).inputValue()).pathname;
      expect(next).not.toBe(link);
      await view.goto(next);
      await view.waitForURL(new RegExp(`/trips/${tripId}$`));
      await expect(note(view)).toBeVisible();
    } finally {
      await reader.context.close();
    }
  });

  test('E2E-SHARE-005: an editor may share and stop; a viewing member sees nothing of it', async ({ page, browser }) => {
    const { tripId } = await makeTrip(page);
    const editor = await joinTrip(browser, page, tripId, { name: '美香' });
    const viewer = await joinTrip(browser, page, tripId, { name: '大輝', role: 'VIEWER' });
    try {
      const link = await share(editor.page, tripId);
      expect(link).toMatch(/^\/share\//);

      // A member who opens the link is themselves, with everything they may do
      await editor.page.goto(link);
      await editor.page.waitForURL(new RegExp(`/trips/${tripId}$`));
      await expect(note(editor.page)).toHaveCount(0);
      await expect(editor.page.getByTestId('trip-shared')).toBeVisible();

      // The viewer knows the trip is shared, and is given no link
      await openSheet(viewer.page, tripId);
      await expect(viewer.page.getByTestId('trip-shared')).toBeVisible();
      await expect(shareBox(viewer.page)).toHaveCount(0);
      await expect(viewer.page.getByTestId('member-leave')).toBeVisible();

      await openSheet(editor.page, tripId);
      await editor.page.getByTestId('member-share-stop').click();
      await editor.page.getByTestId('confirm-dialog-confirm').click();
      await expect(editor.page.getByTestId('member-share-start')).toBeVisible();
    } finally {
      await editor.context.close();
      await viewer.context.close();
    }
  });

  test('E2E-SHARE-006: without JavaScript: sharing and stopping redirect, and the reader\'s pages are whole', async ({ page, browser, baseURL }) => {
    const { tripId } = await makeTrip(page);
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, storageState: await page.context().storageState() });
    await prepareContext(plain);
    const reader = await stranger(browser, baseURL, { javaScriptEnabled: false });
    try {
      const noJs = await plain.newPage();
      await noJs.goto(`/trips/${tripId}/members`);
      await expect(everyone(noJs)).toBeVisible();
      await transitionOver(noJs);
      await noJs.getByTestId('member-share-start').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/members$`));
      await expect(shareLink(noJs)).toBeVisible();
      await expect(noJs.locator('body')).toContainText('分享連結好了');
      const link = new URL(await shareLink(noJs).inputValue()).pathname;

      const view = reader.page;
      await view.goto(link);
      await view.waitForURL(new RegExp(`/trips/${tripId}$`));
      await expect(note(view)).toBeVisible();
      for (const [address, pageId] of [['activities', 'route-page'], ['expenses', 'expense-page'], ['documents', 'document-page'], ['todos', 'todo-page']]) {
        await view.goto(`/trips/${tripId}/${address}`);
        await expect(view.getByTestId(pageId)).toBeVisible();
        await expect(note(view), address).toBeVisible();
      }

      await transitionOver(noJs);
      await noJs.getByTestId('member-share-stop').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/members$`));
      await expect(noJs.getByTestId('member-share-start')).toBeVisible();
      await expect(noJs.locator('body')).toContainText('已停止分享');

      await view.goto(`/trips/${tripId}/todos`);
      await expect(view.getByTestId('share-ended')).toBeVisible();
    } finally {
      await plain.close();
      await reader.context.close();
    }
  });

  test('E2E-SHARE-007: on a phone nothing scrolls sideways and what can be pressed is large enough', async ({ page, browser, baseURL }) => {
    await page.setViewportSize({ width: 375, height: 740 });
    const { tripId } = await makeTrip(page);
    const link = await share(page, tripId);

    const sideways = (of: Page) => of.evaluate(() => {
      const body = document.querySelector('#route-sheet-body') as HTMLElement | null;
      return {
        page: document.documentElement.scrollWidth - document.documentElement.clientWidth,
        sheet: body ? body.scrollWidth - body.clientWidth : 0,
      };
    });
    expect(await sideways(page)).toEqual({ page: 0, sheet: 0 });
    // Firefox measures a 44px box as 43.99994
    const height = async (testId: string) => Math.round((await page.getByTestId(testId).boundingBox())?.height ?? 0);
    for (const id of ['member-share-link', 'member-share-stop']) {
      expect(await height(id), id).toBeGreaterThanOrEqual(44);
    }

    const reader = await stranger(browser, baseURL);
    try {
      const view = reader.page;
      await view.setViewportSize({ width: 375, height: 740 });
      await view.goto(link);
      await view.waitForURL(new RegExp(`/trips/${tripId}$`));
      await expect(note(view)).toBeVisible();
      expect(await sideways(view)).toEqual({ page: 0, sheet: 0 });

      await view.goto('/share');
      await expect(view.getByTestId('share-ended')).toBeVisible();
      expect(await sideways(view)).toEqual({ page: 0, sheet: 0 });
      const home = Math.round((await view.getByTestId('share-home').boundingBox())?.height ?? 0);
      expect(home).toBeGreaterThanOrEqual(44);
    } finally {
      await reader.context.close();
    }
  });

  test('E2E-SHARE-008: what the owner noted about people not yet joined is for members: not for a reader, not for someone who was removed', async ({ page, browser, baseURL }) => {
    const { tripId } = await makeTrip(page);
    const added = await apiPost(page, `/api/trips/${tripId}/ghost-members`, { displayName: '阿嬤', note: '坐輪椅，電話問小明' });
    expect(added.status).toBe(201);
    const link = await share(page, tripId);
    const notes = `/api/trips/${tripId}/ghost-members`;

    // A member reads it
    const meika = await joinTrip(browser, page, tripId, { name: '美香', role: 'VIEWER' });
    const reader = await stranger(browser, baseURL);
    try {
      const asMember = await meika.page.request.get(notes);
      expect(asMember.status()).toBe(200);
      expect(await asMember.text()).toContain('坐輪椅');

      // Whoever holds the link reads the trip and who is in it, without the notes
      const view = reader.page;
      await view.goto(link);
      await view.waitForURL(new RegExp(`/trips/${tripId}$`));
      const people = await view.request.get(`/api/trips/${tripId}/members`);
      expect(people.status()).toBe(200);
      expect(await people.text()).toContain('阿嬤');
      const asReader = await view.request.get(notes);
      expect(asReader.status()).toBe(403);
      expect(await asReader.text()).not.toContain('坐輪椅');

      // Removed from the trip: still signed in, still knows the trip's id, gets nothing
      await page.goto(`/trips/${tripId}`);
      const removed = await apiDelete(page, `/api/trips/${tripId}/members/${meika.userId}`);
      expect(removed.status).toBeLessThan(300);
      const afterwards = await meika.page.request.get(notes);
      expect(afterwards.status()).toBe(403);
      expect(await afterwards.text()).not.toContain('阿嬤');
      expect((await meika.page.request.get(`/api/trips/${tripId}/members`)).status()).toBe(403);
    } finally {
      await reader.context.close();
      await meika.context.close();
    }
  });
});
