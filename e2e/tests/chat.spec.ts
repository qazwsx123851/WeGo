import type { Page, Route } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { apiPost, createTripThroughApi } from '../fixtures/test-setup';
import { appReady, expectAssistantFocus, typesOnScreen } from '../fixtures/page';

/**
 * The travel assistant: a sheet on the pages of a trip, opened from the page header
 * (templates/fragments/assistant.html, js/pages/assistant.js).
 *
 * The model's replies are not part of what is tested: the endpoint is answered here, except
 * in E2E-CHAT-012 and the two cases of the endpoint itself. How a reply is split into
 * blocks, which sources become links, what each failure says and how a stream of events
 * is read are unit tests (src/main/frontend/test/assistant.test.js, sse.test.js).
 *
 * A question goes to `<endpoint>/stream` first (the answer while it is written). Most
 * tests answer that address with a whole reply as JSON, which the page takes as it takes
 * one from the plain endpoint; E2E-CHAT-013 to 015 are about the stream itself.
 *
 * - E2E-CHAT-001: the way in is in the header of every page of a trip, and nowhere else
 * - E2E-CHAT-002: opening and closing: focus, Esc, the ✕, what the button says
 * - E2E-CHAT-003: a question: the waiting state, the reply, what was sent
 * - E2E-CHAT-004: Enter sends, Shift+Enter is a new line, Enter of an input method is neither
 * - E2E-CHAT-005: a question to start with asks itself
 * - E2E-CHAT-006: the count, and a blank question is not sent
 * - E2E-CHAT-007: failures say what happened; asking again where it can help
 * - E2E-CHAT-008: the latest information: the switch, and the sources of a reply
 * - E2E-CHAT-009: a reply is text, whatever it contains
 * - E2E-CHAT-010: the demo trip: three questions, then the way to sign in
 * - E2E-CHAT-011: on a phone it is the whole screen; nothing scrolls sideways
 * - E2E-CHAT-012: the real endpoint answers one way or the other, and the field is usable again
 * - E2E-CHAT-013: a streamed reply is on the page as it arrives, and read out once, when complete
 * - E2E-CHAT-014: a reply that stops half-way stays, marked; asking again replaces it
 * - E2E-CHAT-015: without a stream (turned off, or no such address) the plain endpoint answers
 * - E2E-CHAT-016: a keyboard on the screen: the field stands on it, the head stays, the end of
 *   the conversation stays in view
 * - E2E-CHAT-017: the field moves the moment it is tapped, and back when the question is sent
 * - E2E-CHAT-018: on a phone the page behind is not shown, nothing is dragged, the ✕ closes
 *
 * No project has a keyboard on its screen. E2E-CHAT-016 and 017 put a window in the page
 * that says what an iPhone's says (`withKeyboard`); what the page makes of those readings
 * is a unit test (src/main/frontend/test/keyboard.test.js). How it looks with the real
 * keyboard, moving, is checked on a phone.
 */

const entry = (page: Page) => page.getByTestId('chat-toggle');
const panel = (page: Page) => page.getByTestId('chat-panel').getByRole('dialog');
const log = (page: Page) => page.getByTestId('chat-messages');
const field = (page: Page) => page.getByTestId('chat-input');
const send = (page: Page) => page.getByTestId('chat-send');
const asked = (page: Page) => page.getByTestId('chat-message-user');
const replies = (page: Page) => page.getByTestId('chat-message-bot');
const problem = (page: Page) => page.getByTestId('chat-message-error');

type Sent = { message: string; timezone: string; searchGrounding: boolean };

const reply = (text: string, sources?: { title?: string; url?: string }[]) => ({
  status: 200,
  contentType: 'application/json',
  body: JSON.stringify({ success: true, data: { reply: text, sources } }),
});

const refusal = (status: number, message = 'INTERNAL: stack trace of the server') => ({
  status,
  contentType: 'application/json',
  body: JSON.stringify({ success: false, errorCode: 'X', message }),
});

/** A stream of the assistant's events, as the server writes them. */
const events = (...parts: string[]) => ({ status: 200, contentType: 'text/event-stream', body: parts.join('') });
const piece = (text: string) => `event:delta\ndata:${JSON.stringify({ text })}\n\n`;
const whole = (text: string, sources: { title?: string; url?: string }[] | null = null) =>
  `event:done\ndata:${JSON.stringify({ reply: text, sources })}\n\n`;
const failure = (status: number) => `event:error\ndata:${JSON.stringify({ status })}\n\n`;

const ENDPOINT = /\/api\/(trips\/[^/]+|demo)\/chat(\/stream)?$/;

/** Answers the assistant's endpoint (the stream's address or the plain one); returns what the page sent. */
async function answer(page: Page, respond: (route: Route, sent: Sent, nth: number) => Promise<void> | void): Promise<Sent[]> {
  const seen: Sent[] = [];
  await page.route(ENDPOINT, async (route) => {
    const sent = route.request().postDataJSON() as Sent;
    seen.push(sent);
    await respond(route, sent, seen.length);
  });
  return seen;
}

async function openTrip(page: Page, path = ''): Promise<string> {
  await authenticateTestUser(page, { email: uniqueEmail('chat'), name: '小明' });
  await page.goto('/trips');
  const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: -1, endOffset: 2 });
  await page.goto(`/trips/${tripId}${path}`);
  await appReady(page);
  return tripId;
}

async function openAssistant(page: Page): Promise<void> {
  await entry(page).click();
  await expect(panel(page)).toBeVisible();
}

type Keyboard = (top: number, height: number, event?: 'resize' | 'scroll') => Promise<void>;

/**
 * Gives the pages of this test a window that says what the test tells it to, the way an
 * iPhone's does when its keyboard comes up: the window keeps its height, and the part that
 * can be seen (`visualViewport`) starts `top` px down and is `height` px tall. Call before
 * the page is loaded.
 */
async function withKeyboard(page: Page): Promise<Keyboard> {
  await page.addInitScript(() => {
    const seen: { top: number; height: number | null; scale: number } = { top: 0, height: null, scale: 1 };
    const view = Object.defineProperties(new EventTarget(), {
      offsetTop: { get: () => seen.top },
      height: { get: () => seen.height ?? window.innerHeight },
      scale: { get: () => seen.scale },
    });
    Object.defineProperty(window, 'visualViewport', { configurable: true, value: view });
    Object.assign(window, {
      __keyboard: (top: number, height: number, event: string) => {
        seen.top = top;
        seen.height = height;
        view.dispatchEvent(new Event(event));
      },
      __zoom: (scale: number) => {
        seen.scale = scale;
      },
    });
  });
  return (top, height, event = 'resize') =>
    page.evaluate(([at, tall, kind]) => (window as unknown as { __keyboard: (...all: unknown[]) => void }).__keyboard(at, tall, kind),
      [top, height, event] as const);
}

/** Where the head begins and the field ends in the window, once they have stopped moving. */
async function standing(page: Page): Promise<{ head: number; field: number }> {
  const read = () => panel(page).evaluate((box) => ({
    head: Math.round(box.querySelector('.ui-sheet__head')!.getBoundingClientRect().top),
    field: Math.round(box.querySelector('.ui-chat__form')!.getBoundingClientRect().bottom),
  }));
  let last = await read();
  await expect.poll(async () => {
    const before = last;
    await page.waitForTimeout(120);
    last = await read();
    return last.head === before.head && last.field === before.field;
  }).toBe(true);
  return last;
}

test.describe('Assistant', () => {
  test('E2E-CHAT-001: the way in is in the header of every page of a trip, and nowhere else', async ({ page }) => {
    const tripId = await openTrip(page);

    for (const path of ['', '/activities', '/expenses', '/expenses?tab=personal', '/settlement', '/documents', '/todos']) {
      await page.goto(`/trips/${tripId}${path}`);
      await expect(page.getByTestId('page-header').getByTestId('chat-toggle'), path).toBeVisible();
      await expect(entry(page), path).toHaveAccessibleName('旅遊助手');
      await expect(entry(page), path).toHaveAttribute('aria-expanded', 'false');
      // One way in: no button floating over the page
      await expect(entry(page), path).toHaveCount(1);
      await expect(page.getByTestId('chat-panel'), path).toBeHidden();
    }

    for (const path of ['/trips', '/expenses', '/documents', '/profile']) {
      await page.goto(path);
      await expect(entry(page), path).toHaveCount(0);
      await expect(page.getByTestId('chat-panel'), path).toHaveCount(0);
    }
  });

  test('E2E-CHAT-002: opening and closing: focus, Esc, the close button, what the button says', async ({ page }) => {
    await openTrip(page);

    await openAssistant(page);
    await expect(entry(page)).toHaveAttribute('aria-expanded', 'true');
    await expect(panel(page)).toHaveAccessibleName('旅遊助手');
    // With keys the field is ready to type in; on a phone the keyboard waits to be asked for
    await expectAssistantFocus(page);
    await expect(replies(page)).toHaveCount(1);
    await expect(replies(page)).toContainText('可以問我吃什麼、怎麼走、下雨怎麼辦');
    await expect(page.getByTestId('chat-suggestion')).toHaveCount(3);
    await expect(log(page)).toHaveAttribute('aria-busy', 'false');
    // A trip has no count of questions
    await expect(page.getByTestId('chat-limit')).toBeHidden();

    await page.keyboard.press('Escape');
    await expect(panel(page)).toBeHidden();
    await expect(entry(page)).toHaveAttribute('aria-expanded', 'false');
    await expect(entry(page)).toBeFocused();

    // What was typed is still there when it opens again
    await openAssistant(page);
    await field(page).fill('還沒問完');
    await page.getByTestId('chat-close').click();
    await expect(panel(page)).toBeHidden();
    await expect(entry(page)).toBeFocused();
    await openAssistant(page);
    await expect(field(page)).toHaveValue('還沒問完');

    // Over the page, focus stays inside while it is open. From 1280px (the desktop projects'
    // width) the panel is beside the page and focus is free: dock.spec.ts
    if ((page.viewportSize()?.width ?? 0) >= 1280) return;
    for (let i = 0; i < 12; i++) {
      await page.keyboard.press('Tab');
      expect(await page.evaluate(() => !!document.activeElement?.closest('#assistant'))).toBe(true);
    }
  });

  test('E2E-CHAT-003: a question: the waiting state, the reply, what was sent', async ({ page }) => {
    await openTrip(page);
    let release: () => void = () => {};
    const held = new Promise<void>((resolve) => { release = resolve; });
    const sent = await answer(page, async (route) => {
      await held;
      await route.fulfill(reply('## 午餐\n附近有**兩家**：\n- 一蘭拉麵\n- 敘敘苑\n\n1. 出站右轉\n2. 過馬路'));
    });

    await openAssistant(page);
    await expect(send(page)).toHaveAttribute('aria-disabled', 'true');
    await field(page).fill('  推薦一家好吃的餐廳  ');
    await expect(send(page)).toHaveAttribute('aria-disabled', 'false');
    await send(page).click();

    // On its way
    await expect(asked(page)).toHaveText(/推薦一家好吃的餐廳/);
    await expect(page.getByTestId('chat-waiting')).toBeVisible();
    await expect(log(page)).toHaveAttribute('aria-busy', 'true');
    await expect(field(page)).toHaveValue('');
    await expect(page.getByTestId('chat-suggestions')).toBeHidden();
    // The field stays usable, but a second question waits for the answer to the first
    await expect(field(page)).toBeEnabled();
    await field(page).fill('第二個問題');
    await expect(send(page)).toHaveAttribute('aria-disabled', 'true');
    await field(page).press('Enter');
    expect(sent).toHaveLength(1);

    release();
    const answered = replies(page).nth(1);
    await expect(answered).toBeVisible();
    await expect(page.getByTestId('chat-waiting')).toHaveCount(0);
    await expect(log(page)).toHaveAttribute('aria-busy', 'false');
    // The reply's small Markdown is shown as structure
    await expect(answered.locator('.ui-chat__heading')).toHaveText('午餐');
    await expect(answered.locator('strong')).toHaveText('兩家');
    await expect(answered.locator('ul > li')).toHaveText(['一蘭拉麵', '敘敘苑']);
    await expect(answered.locator('ol > li')).toHaveText(['出站右轉', '過馬路']);
    await expect(answered).not.toContainText('**');
    await expect(answered).not.toContainText('##');

    expect(sent[0].message).toBe('推薦一家好吃的餐廳');
    expect(sent[0].searchGrounding).toBe(false);
    expect(sent[0].timezone).toBe(await page.evaluate(() => Intl.DateTimeFormat().resolvedOptions().timeZone));

    // What was typed meanwhile is kept and can be sent now
    await expect(field(page)).toHaveValue('第二個問題');
    await expect(send(page)).toHaveAttribute('aria-disabled', 'false');
    await send(page).click();
    await expect(asked(page)).toHaveCount(2);
    expect(sent).toHaveLength(2);
  });

  test('E2E-CHAT-004: Enter sends, Shift+Enter is a new line, Enter of an input method is neither', async ({ page }) => {
    await openTrip(page);
    const sent = await answer(page, (route) => route.fulfill(reply('好。')));
    await openAssistant(page);

    await field(page).fill('第一行');
    await field(page).press('Shift+Enter');
    await field(page).pressSequentially('second');
    await expect(field(page)).toHaveValue('第一行\nsecond');
    expect(sent).toHaveLength(0);

    // Choosing a candidate while composing Chinese text ends with Enter
    await field(page).evaluate((input) => {
      input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', isComposing: true, bubbles: true, cancelable: true }));
    });
    await expect(field(page)).toHaveValue('第一行\nsecond');
    expect(sent).toHaveLength(0);

    await field(page).press('Enter');
    await expect(replies(page)).toHaveCount(2);
    expect(sent).toHaveLength(1);
    expect(sent[0].message).toBe('第一行\nsecond');
    await expect(asked(page)).toHaveText(/第一行\s*second/);
    await expect(field(page)).toHaveValue('');
    await expect((await typesOnScreen(page)) ? log(page) : field(page)).toBeFocused();
  });

  test('E2E-CHAT-005: a question to start with asks itself', async ({ page }) => {
    await openTrip(page);
    const sent = await answer(page, (route) => route.fulfill(reply('今天排了三站，順路。')));
    await openAssistant(page);

    await page.getByTestId('chat-suggestion').nth(1).click();

    await expect(asked(page)).toHaveText(/附近有什麼好吃的？/);
    await expect(replies(page).nth(1)).toContainText('今天排了三站，順路。');
    expect(sent.map((one) => one.message)).toEqual(['附近有什麼好吃的？']);
    await expect(page.getByTestId('chat-suggestions')).toBeHidden();
    // Back to typing; on a phone to the log, so that no keyboard comes up over the answer
    await expect((await typesOnScreen(page)) ? log(page) : field(page)).toBeFocused();
  });

  test('E2E-CHAT-006: the count, and a blank question is not sent', async ({ page }) => {
    await openTrip(page);
    const sent = await answer(page, (route) => route.fulfill(reply('好。')));
    await openAssistant(page);
    const count = page.getByTestId('chat-char-count');

    await expect(count).toHaveText('0/500');
    await expect(count).toHaveAttribute('data-state', 'normal');
    await field(page).fill('Hello');
    await expect(count).toHaveText('5/500');
    await field(page).fill('a'.repeat(350));
    await expect(count).toHaveAttribute('data-state', 'warning');
    await field(page).fill('a'.repeat(460));
    await expect(count).toHaveText('460/500');
    await expect(count).toHaveAttribute('data-state', 'limit');
    // The field stops at the longest a question can be
    await field(page).fill('a'.repeat(520));
    expect((await field(page).inputValue()).length).toBe(500);

    await field(page).fill('   \n ');
    await expect(send(page)).toHaveAttribute('aria-disabled', 'true');
    // A forced click does not wait for the panel to stop moving, and everything above takes
    // less time than the panel takes to come in (the spring ends on exactly 0)
    await expect
      .poll(() => page.locator('#assistant').evaluate((sheet: HTMLElement) => sheet.style.getPropertyValue('--sheet-offset')))
      .toBe('0px');
    await send(page).click({ force: true });
    await field(page).press('Enter');
    await expect(asked(page)).toHaveCount(0);
    expect(sent).toHaveLength(0);
  });

  test('E2E-CHAT-007: failures say what happened; asking again where it can help', async ({ page }) => {
    await openTrip(page);
    const outcomes = [
      (route: Route) => route.fulfill(refusal(500)),
      (route: Route) => route.fulfill(reply('現在可以了。')),
      (route: Route) => route.fulfill(refusal(429, 'RATE')),
      (route: Route) => route.fulfill(refusal(403)),
      (route: Route) => route.abort('internetdisconnected'),
      (route: Route) => route.fulfill({ status: 200, contentType: 'text/html', body: '<html>login</html>' }),
    ];
    const sent = await answer(page, (route, _sent, nth) => outcomes[nth - 1](route));
    await openAssistant(page);

    await field(page).fill('雨天備案');
    await field(page).press('Enter');
    await expect(problem(page)).toContainText('助手現在沒辦法回答，等一下再試。');
    // Ours, not the server's
    await expect(log(page)).not.toContainText('INTERNAL');
    await expect(log(page)).toHaveAttribute('aria-busy', 'false');
    await expect(asked(page)).toHaveCount(1);

    // Asking again sends the same question; it is not shown twice
    await page.getByTestId('chat-again').click();
    await expect(replies(page).nth(1)).toContainText('現在可以了。');
    await expect(problem(page)).toHaveCount(0);
    await expect(asked(page)).toHaveCount(1);
    expect(sent.map((one) => one.message)).toEqual(['雨天備案', '雨天備案']);

    await field(page).fill('太快');
    await field(page).press('Enter');
    await expect(problem(page).last()).toContainText('問得太快了，等一下再問。');
    await expect(problem(page).last().getByTestId('chat-again')).toBeVisible();

    await field(page).fill('不是成員');
    await field(page).press('Enter');
    await expect(problem(page).last()).toContainText('你不在這個行程裡');
    await expect(problem(page).last().getByTestId('chat-again')).toHaveCount(0);

    await field(page).fill('沒有網路');
    await field(page).press('Enter');
    await expect(problem(page).last()).toContainText('連不上網路，問題沒有送出去。');

    // An answer that is not the endpoint's (a sign-in page after the session ended)
    await field(page).fill('不是 JSON');
    await field(page).press('Enter');
    await expect(problem(page).last()).toContainText('助手現在沒辦法回答');
    await expect(field(page)).toBeEnabled();
  });

  test('E2E-CHAT-008: the latest information: the switch, and the sources of a reply', async ({ page }) => {
    await openTrip(page);
    const sent = await answer(page, (route) =>
      route.fulfill(
        reply('晴空塔今天開到 21:00。', [
          { title: '東京晴空塔', url: 'https://www.tokyo-skytree.jp/' },
          { title: '', url: 'https://example.com/hours' },
          { title: '不能點的', url: 'javascript:alert(1)' },
        ])
      )
    );
    await openAssistant(page);
    const latest = page.getByTestId('chat-search-toggle');

    await expect(latest).toHaveAttribute('aria-pressed', 'false');
    await latest.click();
    await expect(latest).toHaveAttribute('aria-pressed', 'true');

    await field(page).fill('晴空塔今天開到幾點');
    await field(page).press('Enter');
    const links = replies(page).nth(1).getByTestId('chat-sources').getByRole('link');
    await expect(links).toHaveCount(2);
    await expect(links.nth(0)).toContainText('東京晴空塔');
    await expect(links.nth(0)).toHaveAttribute('href', 'https://www.tokyo-skytree.jp/');
    await expect(links.nth(0)).toHaveAttribute('target', '_blank');
    await expect(links.nth(0)).toHaveAttribute('rel', 'noopener noreferrer');
    await expect(links.nth(1)).toContainText('example.com');
    expect(sent[0].searchGrounding).toBe(true);

    // It stays on until it is switched off
    await latest.click();
    await expect(latest).toHaveAttribute('aria-pressed', 'false');
    await field(page).fill('再問一個');
    await field(page).press('Enter');
    await expect(asked(page)).toHaveCount(2);
    await expect.poll(() => sent.length).toBe(2);
    expect(sent[1].searchGrounding).toBe(false);
  });

  test('E2E-CHAT-009: a reply is text, whatever it contains', async ({ page }) => {
    await openTrip(page);
    await answer(page, (route) =>
      route.fulfill(reply('<img src=x onerror="window.hacked=1"> <script>window.hacked=2</script> **<b>粗</b>**'))
    );
    await openAssistant(page);

    await field(page).fill('<i>我的問題</i>');
    await field(page).press('Enter');
    const answered = replies(page).nth(1);
    await expect(answered).toContainText('<img src=x onerror="window.hacked=1">');
    await expect(answered.locator('strong')).toHaveText('<b>粗</b>');
    await expect(asked(page)).toHaveText(/<i>我的問題<\/i>/);
    await expect(log(page).locator('img, script, i:not(.ui-chat__dots i), b')).toHaveCount(0);
    expect(await page.evaluate(() => (window as unknown as { hacked?: number }).hacked)).toBeUndefined();
  });

  test('E2E-CHAT-010: the demo trip: three questions, then the way to sign in', async ({ page }) => {
    const sent = await answer(page, (route, _sent, nth) => route.fulfill(reply(`第 ${nth} 個回答`)));

    for (const path of ['/demo/trip', '/demo/trip/activities', '/demo/trip/expenses', '/demo/trip/personal-expenses', '/demo/trip/settlement', '/demo/trip/documents', '/demo/trip/todos']) {
      await page.goto(path);
      await expect(entry(page), path).toHaveCount(1);
    }
    await page.goto('/demo/trip');
    await appReady(page);
    await openAssistant(page);
    const limit = page.getByTestId('chat-limit');

    await expect(limit).toContainText('範例行程可以問 3 個問題，還剩 3 個。');
    await expect(page.getByTestId('chat-limit-signin')).toBeHidden();
    // The demo does not search the web
    await expect(page.getByTestId('chat-search-toggle')).toHaveCount(0);

    await field(page).fill('第一個問題');
    await field(page).press('Enter');
    await expect(replies(page).nth(1)).toContainText('第 1 個回答');
    await expect(limit).toContainText('還剩 2 個');

    // The count goes with the visitor to the next page
    await page.goto('/demo/trip/activities');
    await appReady(page);
    await openAssistant(page);
    await expect(limit).toContainText('還剩 2 個');
    await page.getByTestId('chat-suggestion').first().click();
    await expect(replies(page).nth(1)).toContainText('第 2 個回答');
    await field(page).fill('第三個問題');
    await field(page).press('Enter');
    await expect(replies(page).nth(2)).toContainText('第 3 個回答');

    await expect(limit).toContainText('範例行程的 3 個問題問完了。登入之後可以繼續問');
    await expect(page.getByTestId('chat-limit-signin')).toBeVisible();
    await expect(page.getByTestId('chat-limit-signin')).toHaveAttribute('href', '/login');
    await expect(field(page)).toBeDisabled();
    await expect(send(page)).toHaveAttribute('aria-disabled', 'true');
    expect(sent).toHaveLength(3);
    // The conversation is still there to read
    await expect(replies(page)).toHaveCount(3);

    await page.reload();
    await appReady(page);
    await openAssistant(page);
    await expect(limit).toContainText('問完了');
    await expect(field(page)).toBeDisabled();
    await expect(page.getByTestId('chat-suggestions')).toBeHidden();
  });

  test('E2E-CHAT-010b: the demo: the server\'s count is the one that holds', async ({ page }) => {
    // This browser thinks it has questions left; the server says it has not
    await answer(page, (route) => route.fulfill(refusal(429, 'Demo 對話次數已達上限')));
    await page.goto('/demo/trip');
    await appReady(page);
    await openAssistant(page);
    await expect(page.getByTestId('chat-limit')).toContainText('還剩 3 個');

    await field(page).fill('還能問嗎');
    await field(page).press('Enter');

    await expect(page.getByTestId('chat-limit')).toContainText('問完了');
    await expect(page.getByTestId('chat-limit-signin')).toBeVisible();
    await expect(field(page)).toBeDisabled();
    await expect(problem(page)).toHaveCount(0);
    await expect(log(page)).not.toContainText('Demo 對話次數');
  });

  test('E2E-CHAT-011: on a phone it is the whole screen; nothing scrolls sideways', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await openTrip(page, '/expenses');
    await answer(page, (route) =>
      route.fulfill(reply(`${'很長的回答，'.repeat(40)}\n- ${'沒有空白的很長一串'.repeat(12)}`, [{ title: '標題很長很長很長很長很長很長很長很長很長很長的來源', url: 'https://example.com/' }]))
    );
    const sideways = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);

    // Heights are rounded: Firefox measures a 44px button as 43.99994
    const toggle = await entry(page).boundingBox();
    expect(Math.round(toggle!.height)).toBeGreaterThanOrEqual(44);
    expect(Math.round(toggle!.width)).toBeGreaterThanOrEqual(44);
    expect(toggle!.x + toggle!.width).toBeLessThanOrEqual(390);

    await openAssistant(page);
    // Measured once it has arrived
    const top = async () => Math.round((await panel(page).boundingBox())!.y);
    await expect.poll(top).toBeLessThan(400);
    await expect.poll(async () => { const first = await top(); await page.waitForTimeout(120); return (await top()) - first; }).toBe(0);
    const sheet = await panel(page).boundingBox();
    expect(sheet!.width).toBe(390);
    expect(Math.round(sheet!.y)).toBe(0);
    expect(Math.round(sheet!.height)).toBe(844);

    for (const id of ['chat-close', 'chat-send', 'chat-search-toggle', 'chat-input']) {
      const box = await page.getByTestId(id).boundingBox();
      expect(Math.round(box!.height), id).toBeGreaterThanOrEqual(44);
      expect(box!.y + box!.height, id).toBeLessThanOrEqual(844);
    }
    for (const idea of await page.getByTestId('chat-suggestion').all()) {
      expect(Math.round((await idea.boundingBox())!.height)).toBeGreaterThanOrEqual(44);
    }

    await field(page).fill('給我一個很長的回答');
    await field(page).press('Enter');
    await expect(replies(page).nth(1)).toBeVisible();
    expect(await sideways()).toBeLessThanOrEqual(0);
    // The log scrolls, the page and the sheet do not grow; the field stays in view
    expect(await log(page).evaluate((box) => box.scrollHeight > box.clientHeight && box.scrollWidth <= box.clientWidth)).toBe(true);
    const input = await field(page).boundingBox();
    expect(input!.y + input!.height).toBeLessThanOrEqual(844);
    // The reply starts where it can be read from its first line
    await expect(replies(page).nth(1).locator('p').first()).toBeInViewport();
  });

  test('E2E-CHAT-012: the real endpoint answers one way or the other, and the field is usable again', async ({ page }) => {
    await openTrip(page);
    await openAssistant(page);

    await field(page).fill('推薦一家好吃的餐廳');
    await field(page).press('Enter');

    await expect(asked(page)).toHaveCount(1);
    await expect(replies(page).nth(1).or(problem(page))).toBeVisible({ timeout: 40000 });
    await expect(log(page)).toHaveAttribute('aria-busy', 'false');
    await expect(field(page)).toBeEnabled();
    await expect(field(page)).toHaveValue('');
  });

  test('E2E-CHAT-013: a streamed reply is on the page as it arrives, and read out once, when complete', async ({ page }) => {
    // The stream is fed from here, piece by piece (a faked route can only answer all at once)
    await page.addInitScript(() => {
      const real = window.fetch.bind(window);
      const state = window as unknown as { __asked: { url: string; accept: string | null }[]; __feed?: ReadableStreamDefaultController<Uint8Array> };
      state.__asked = [];
      window.fetch = (input, init) => {
        const url = String(input instanceof Request ? input.url : input);
        if (!url.endsWith('/chat/stream')) return real(input, init);
        state.__asked.push({ url, accept: new Headers(init?.headers).get('Accept') });
        const body = new ReadableStream<Uint8Array>({ start: (controller) => { state.__feed = controller; } });
        return Promise.resolve(new Response(body, { status: 200, headers: { 'Content-Type': 'text/event-stream' } }));
      };
    });
    const feed = (text: string) =>
      page.evaluate((part) => (window as unknown as { __feed: ReadableStreamDefaultController<Uint8Array> }).__feed.enqueue(new TextEncoder().encode(part)), text);

    await openTrip(page);
    await openAssistant(page);
    await field(page).fill('午餐吃什麼');
    await field(page).press('Enter');
    await expect(page.getByTestId('chat-waiting')).toBeVisible();
    await expect(log(page)).toHaveAttribute('aria-busy', 'true');

    // The first piece: the waiting message gives way to the reply, which is not complete yet
    await feed(piece('## 午餐\n附近有'));
    const arriving = replies(page).nth(1);
    await expect(arriving).toContainText('附近有');
    await expect(arriving).toHaveAttribute('data-state', 'arriving');
    await expect(arriving.locator('.ui-chat__heading')).toHaveText('午餐');
    await expect(page.getByTestId('chat-waiting')).toHaveCount(0);
    // Still busy: a screen reader is not read every piece
    await expect(log(page)).toHaveAttribute('aria-busy', 'true');
    await expect(send(page)).toHaveAttribute('aria-disabled', 'true');

    // A piece of the stream may end anywhere, here in the middle of an event
    const next = piece('**兩家**：\n- 一蘭拉麵\n');
    await feed(next.slice(0, 17));
    await expect(arriving).not.toContainText('兩家');
    await feed(next.slice(17));
    await expect(arriving.locator('strong')).toHaveText('兩家');
    await expect(arriving.locator('ul > li')).toHaveText(['一蘭拉麵']);
    await expect(replies(page)).toHaveCount(2);

    // A heartbeat changes nothing; the end brings the whole reply and its sources
    await feed(': keep-alive\n\n');
    await feed(piece('- 敘敘苑') + whole('## 午餐\n附近有**兩家**：\n- 一蘭拉麵\n- 敘敘苑', [{ title: '一蘭', url: 'https://example.com/ichiran' }]));
    // The page stops reading at the end it was told of; it does not wait for the connection to close
    await expect(arriving.locator('ul:not([data-testid="chat-sources"]) > li')).toHaveText(['一蘭拉麵', '敘敘苑']);
    await expect(arriving.getByTestId('chat-sources').getByRole('link')).toHaveText(/一蘭/);
    await expect(arriving).not.toHaveAttribute('data-state');
    await expect(log(page)).toHaveAttribute('aria-busy', 'false');
    await expect(problem(page)).toHaveCount(0);
    await expect(replies(page)).toHaveCount(2);

    const sentTo = await page.evaluate(() => (window as unknown as { __asked: { url: string; accept: string | null }[] }).__asked);
    expect(sentTo).toHaveLength(1);
    expect(sentTo[0].url).toMatch(/\/api\/trips\/[^/]+\/chat\/stream$/);
    expect(sentTo[0].accept).toBe('text/event-stream, application/json');
  });

  test('E2E-CHAT-014: a reply that stops half-way stays, marked; asking again replaces it', async ({ page }) => {
    await openTrip(page);
    const outcomes = [
      // The model failed after two pieces
      (route: Route) => route.fulfill(events(piece('先去淺草，'), piece('再去'), failure(504))),
      // The connection closed without the stream saying it was over
      (route: Route) => route.fulfill(events(piece('先去淺草，'))),
      (route: Route) => route.fulfill(events(piece('先去淺草，'), piece('再去上野。'), whole('先去淺草，再去上野。'))),
      // Failed before anything arrived: an ordinary failure, nothing to keep
      (route: Route) => route.fulfill(events(failure(503))),
    ];
    const sent = await answer(page, (route, _sent, nth) => outcomes[nth - 1](route));
    await openAssistant(page);

    await field(page).fill('第二天怎麼排');
    await field(page).press('Enter');
    const half = replies(page).nth(1);
    await expect(half).toHaveText(/先去淺草，再去$/);
    await expect(half).toHaveAttribute('data-state', 'partial');
    await expect(problem(page)).toContainText('回覆到一半就斷了，上面不是完整的回答。');
    await expect(log(page)).toHaveAttribute('aria-busy', 'false');
    await expect(field(page)).toBeEnabled();

    // Asking again: the half and the message about it go, the question is not shown twice
    await page.getByTestId('chat-again').click();
    await expect(replies(page).nth(1)).toHaveText(/先去淺草，$/);
    await expect(replies(page).nth(1)).toHaveAttribute('data-state', 'partial');
    await expect(replies(page)).toHaveCount(2);
    await expect(problem(page)).toHaveCount(1);
    await expect(asked(page)).toHaveCount(1);

    await page.getByTestId('chat-again').click();
    await expect(replies(page).nth(1)).toHaveText(/先去淺草，再去上野。$/);
    await expect(replies(page).nth(1)).not.toHaveAttribute('data-state');
    await expect(replies(page)).toHaveCount(2);
    await expect(problem(page)).toHaveCount(0);
    await expect(asked(page)).toHaveCount(1);
    expect(sent.map((one) => one.message)).toEqual(['第二天怎麼排', '第二天怎麼排', '第二天怎麼排']);

    await field(page).fill('再一題');
    await field(page).press('Enter');
    await expect(problem(page)).toContainText('助手現在沒辦法回答，等一下再試。');
    await expect(replies(page)).toHaveCount(2);
  });

  test('E2E-CHAT-015: without a stream the plain endpoint answers', async ({ page }) => {
    await openTrip(page);
    const asks: string[] = [];
    await page.route(ENDPOINT, async (route) => {
      const stream = route.request().url().endsWith('/stream');
      asks.push(stream ? 'stream' : 'plain');
      // A server that does not know the stream's address (an older version, or turned off there)
      await route.fulfill(stream ? refusal(404) : reply(`第 ${asks.filter((one) => one === 'plain').length} 個回答`));
    });
    await openAssistant(page);

    await field(page).fill('第一題');
    await field(page).press('Enter');
    await expect(replies(page).nth(1)).toHaveText(/第 1 個回答/);
    await expect(problem(page)).toHaveCount(0);
    expect(asks).toEqual(['stream', 'plain']);

    // Found out once: the rest of the page's questions go straight to the plain endpoint
    await field(page).fill('第二題');
    await field(page).press('Enter');
    await expect(replies(page).nth(2)).toHaveText(/第 2 個回答/);
    expect(asks).toEqual(['stream', 'plain', 'plain']);

    // Turned off on the server: the page says so in its list of features, and the stream is not tried
    await page.reload();
    await appReady(page);
    await page.evaluate(() => document.querySelector('meta[name="wego-features"]')!.setAttribute('content', 'live-updates offline'));
    asks.length = 0;
    await openAssistant(page);
    await field(page).fill('第三題');
    await field(page).press('Enter');
    await expect(replies(page).nth(1)).toHaveText(/第 1 個回答/);
    expect(asks).toEqual(['plain']);
  });

  test('E2E-CHAT-016: a keyboard on the screen: the field stands on it, the head stays', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const keyboard = await withKeyboard(page);
    await openTrip(page);
    await answer(page, (route, sent) =>
      route.fulfill(reply(`${sent.message}：五行的回答。\n第二行。\n第三行。\n第四行。\n第五行。`))
    );
    const root = page.locator('html');
    const within = async (id: string, from: number, to: number) => {
      const box = (await page.getByTestId(id).boundingBox())!;
      expect(Math.round(box.y), id).toBeGreaterThanOrEqual(from);
      expect(Math.round(box.y + box.height), id).toBeLessThanOrEqual(to);
    };

    await openAssistant(page);
    await expect(root).not.toHaveAttribute('data-keyboard', /.*/);
    const resting = await standing(page);
    expect(resting).toEqual({ head: 0, field: 828 });
    await expect(page.getByTestId('chat-suggestions')).toBeVisible();

    // The keyboard covers the lower 444px; the window stays where it is
    await keyboard(0, 400);
    await expect(root).toHaveAttribute('data-keyboard', 'open');
    expect(await standing(page)).toEqual({ head: 0, field: 392 });
    for (const id of ['chat-close', 'chat-input', 'chat-send']) await within(id, 0, 400);
    // The questions to start with make room for the conversation, which is still all there
    await expect(page.getByTestId('chat-suggestions')).toBeHidden();
    await within('chat-message-bot', 0, 400);

    // Should the browser move the window under the keyboard all the same, head and field are
    // where the reader can see them, at once
    await keyboard(200, 400, 'scroll');
    await expect(root).toHaveAttribute('data-keyboard', 'held');
    expect(await page.locator('.ui-chat__dock').evaluate((box) => parseFloat(getComputedStyle(box).transitionDuration))).toBe(0);
    expect(await standing(page)).toEqual({ head: 200, field: 592 });
    await keyboard(444, 400, 'scroll');
    expect(await standing(page)).toEqual({ head: 444, field: 836 });
    await keyboard(0, 844);
    await expect(root).not.toHaveAttribute('data-keyboard', /.*/);
    expect(await standing(page)).toEqual(resting);

    // A conversation longer than the room it has: its end is in view, and stays in view
    // when the keyboard comes and goes
    for (const question of ['第一題', '第二題', '第三題', '第四題', '第五題']) {
      const before = await replies(page).count();
      await field(page).fill(question);
      await field(page).press('Enter');
      await expect(replies(page)).toHaveCount(before + 1);
    }
    const last = replies(page).last();
    // px between the last message and what stands under it
    const gap = async () => {
      const message = (await last.boundingBox())!;
      const dock = (await page.locator('.ui-chat__dock').boundingBox())!;
      return Math.round(dock.y - message.y - message.height);
    };
    await log(page).evaluate((box) => box.scrollTo(0, box.scrollHeight));
    expect(await log(page).evaluate((box) => box.scrollHeight > box.clientHeight)).toBe(true);
    await expect.poll(gap).toBe(8);
    await field(page).focus();
    await keyboard(0, 400);
    expect(await standing(page)).toEqual({ head: 0, field: 392 });
    await expect.poll(gap).toBe(8);
    await field(page).blur();
    await keyboard(0, 844);
    expect(await standing(page)).toEqual(resting);
    await expect.poll(gap).toBe(8);

    // Someone reading further up stays where they are
    await log(page).evaluate((box) => box.scrollTo(0, 40));
    await field(page).focus();
    await keyboard(0, 400);
    expect(await standing(page)).toEqual({ head: 0, field: 392 });
    expect(await log(page).evaluate((box) => Math.round(box.scrollTop))).toBe(40);
    await field(page).blur();
    await keyboard(0, 844);
    expect(await standing(page)).toEqual(resting);

    // A page zoomed with two fingers shows less of the window too: not a keyboard
    await page.evaluate(() => (window as unknown as { __zoom: (scale: number) => void }).__zoom(2));
    await keyboard(100, 422);
    await expect(root).not.toHaveAttribute('data-keyboard', /.*/);
  });

  test('E2E-CHAT-017: the field moves the moment it is tapped, and back when the question is sent', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    const keyboard = await withKeyboard(page);
    // How the field gets its focus: iOS slides the window up unless it is by script, with this
    await page.addInitScript(() => {
      const given: unknown[] = [];
      Object.assign(window, { __given: given });
      const focus = HTMLTextAreaElement.prototype.focus;
      HTMLTextAreaElement.prototype.focus = function (options) {
        given.push(options?.preventScroll ?? false);
        focus.call(this, options);
      };
    });
    await openTrip(page);
    // Only where typing brings a keyboard up; with keys the field has the focus from the start
    test.skip(!(await typesOnScreen(page)), 'no keyboard on the screen here');
    const root = page.locator('html');
    const kept = () => page.evaluate(() => JSON.parse(window.localStorage.getItem('wego_keyboard') ?? 'null'));

    await openAssistant(page);
    const resting = await standing(page);
    await expect(root).not.toHaveAttribute('data-keyboard', /.*/);

    // The first time nothing is known: it moves by an estimate (45% of 844), then to the measure
    await field(page).tap();
    await expect(field(page)).toBeFocused();
    expect(await page.evaluate(() => (window as unknown as { __given: unknown[] }).__given)).toEqual([true]);
    await expect(root).toHaveAttribute('data-keyboard', 'open');
    expect(await root.evaluate((html) => html.style.getPropertyValue('--view-bottom'))).toBe('380px');
    await keyboard(0, 400);
    expect(await standing(page)).toEqual({ head: 0, field: 392 });
    expect(await kept()).toEqual({ covered: 444, width: 390 });

    // Switching on the latest information does not take the keyboard away
    await page.getByTestId('chat-search-toggle').tap();
    await expect(page.getByTestId('chat-search-toggle')).toHaveAttribute('aria-pressed', 'true');
    await expect(field(page)).toBeFocused();

    // Sending folds the keyboard away: the field goes back at once, while the window still
    // says "keyboard"
    await answer(page, (route) => route.fulfill(reply('好。')));
    await field(page).fill('送出後收起鍵盤');
    await page.getByTestId('chat-send').tap();
    await expect(log(page)).toBeFocused();
    await expect(root).not.toHaveAttribute('data-keyboard', /.*/);
    expect(await standing(page)).toEqual(resting);
    await keyboard(0, 844);
    expect(await standing(page)).toEqual(resting);

    // The second time it is known: right at once
    await field(page).tap();
    expect(await root.evaluate((html) => html.style.getPropertyValue('--view-bottom'))).toBe('444px');
    expect(await standing(page)).toEqual({ head: 0, field: 392 });

    // No keyboard comes (one with keys is attached): back, and no guess the next time
    await expect(root).not.toHaveAttribute('data-keyboard', /.*/, { timeout: 3000 });
    expect(await standing(page)).toEqual(resting);
    expect(await kept()).toEqual({ covered: 0, width: 390 });
    await field(page).blur();
    await field(page).tap();
    await page.waitForTimeout(200);
    await expect(root).not.toHaveAttribute('data-keyboard', /.*/);
  });

  test('E2E-CHAT-018: on a phone the page behind is not shown, nothing is dragged, the close button closes', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 700 });
    await openTrip(page);
    const root = page.locator('html');
    const heading = page.locator('main').getByRole('heading').first();
    await expect(heading).toBeVisible();

    await openAssistant(page);
    await expect(root).toHaveAttribute('data-page-covered', '');
    await expect(heading).toBeHidden();
    await expect(page.getByTestId('chat-panel').locator('.ui-sheet__scrim')).toBeHidden();

    // Pulling the head down moves nothing
    const head = (await page.locator('.ui-assistant .ui-sheet__head').boundingBox())!;
    await page.mouse.move(120, head.y + 20);
    await page.mouse.down();
    await page.mouse.move(120, head.y + 320, { steps: 6 });
    expect(await standing(page)).toEqual({ head: 0, field: 684 });
    await page.mouse.up();
    expect(await standing(page)).toEqual({ head: 0, field: 684 });

    // A finger scrolls what can scroll in the panel, and nothing else: the page's own answer
    // to a moving finger is taken away everywhere but there
    const refused = (selector: string) => page.locator(selector).first().evaluate((box) => {
      const move = new Event('touchmove', { bubbles: true, cancelable: true });
      Object.defineProperty(move, 'touches', { value: [{}] });
      box.dispatchEvent(move);
      return move.defaultPrevented;
    });
    expect(await refused('.ui-assistant .ui-sheet__title')).toBe(true);
    expect(await refused('.ui-chat__thread')).toBe(true);
    // The row of questions is wider than the screen
    expect(await refused('.ui-chat__idea')).toBe(false);
    await answer(page, (route) => route.fulfill(reply(Array.from({ length: 30 }, (_, i) => `第 ${i + 1} 行。`).join('\n'))));
    await field(page).fill('給我一個很長的回答');
    await field(page).press('Enter');
    await expect(replies(page)).toHaveCount(2);
    expect(await refused('.ui-chat__thread')).toBe(false);

    // A question on top of it (js/elements/wego-dialog.js) does not hide it
    await page.evaluate(() => {
      void (window as unknown as { WeGo: { ui: { confirm: (o: object) => Promise<boolean> } } }).WeGo.ui.confirm({ title: '測試', confirmLabel: '好' });
    });
    await expect(page.getByRole('alertdialog').or(page.getByRole('dialog', { name: '測試' }))).toBeVisible();
    await expect(page.locator('.ui-assistant .ui-sheet__title')).toBeVisible();
    await expect(heading).toBeHidden();
    await page.keyboard.press('Escape');

    await page.getByTestId('chat-close').click();
    await expect(root).not.toHaveAttribute('data-page-covered', /.*/);
    await expect(heading).toBeVisible();
    await expect(panel(page)).toBeHidden();
    await expect(entry(page)).toBeFocused();
  });
});

test.describe('Assistant: the endpoint', () => {
  test('a question from someone who is not signed in is refused', async ({ request }) => {
    const response = await request.post('/api/trips/00000000-0000-0000-0000-000000000001/chat', {
      data: { message: 'Hello' },
      headers: { 'Content-Type': 'application/json' },
    });
    expect([401, 403]).toContain(response.status());
  });

  test('the stream\'s address refuses the same way, as JSON and before any stream starts', async ({ page, request }) => {
    const signedOut = await request.post('/api/trips/00000000-0000-0000-0000-000000000001/chat/stream', {
      data: { message: 'Hello' },
      headers: { 'Content-Type': 'application/json' },
    });
    expect([401, 403]).toContain(signedOut.status());

    await authenticateTestUser(page, { email: uniqueEmail('chat-stream-api'), name: '小明' });
    await page.goto('/trips');
    const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: 3, endOffset: 6 });
    const blank = await apiPost(page, `/api/trips/${tripId}/chat/stream`, { message: '' });
    expect(blank.status).toBe(400);
  });

  test('the stream\'s address answers in events: pieces, then the whole reply', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('chat-stream-real'), name: '小明' });
    await page.goto('/trips');
    const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: 3, endOffset: 6 });
    await appReady(page);

    const answered = await page.evaluate(async (url) => {
      const token = document.querySelector('meta[name="_csrf"]')!.getAttribute('content')!;
      const header = document.querySelector('meta[name="_csrf_header"]')!.getAttribute('content')!;
      const response = await fetch(url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'text/event-stream, application/json', [header]: token },
        body: JSON.stringify({ message: '午餐吃什麼' }),
      });
      return { status: response.status, type: response.headers.get('Content-Type'), buffering: response.headers.get('X-Accel-Buffering'), body: await response.text() };
    }, `/api/trips/${tripId}/chat/stream`);

    expect(answered.status).toBe(200);
    expect(answered.type).toContain('text/event-stream');
    expect(answered.buffering).toBe('no');
    const names = answered.body.split('\n\n').filter(Boolean).map((one) => one.split('\n')[0]);
    expect(names.length).toBeGreaterThan(2);
    expect(names.slice(0, -1).every((name) => name === 'event:delta')).toBe(true);
    expect(names[names.length - 1]).toBe('event:done');
  });

  test('a blank question is refused', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('chat-api'), name: '小明' });
    await page.goto('/trips');
    const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: 3, endOffset: 6 });

    const result = await apiPost(page, `/api/trips/${tripId}/chat`, { message: '' });
    expect(result.status).toBe(400);
  });
});
