import type { Page, Route } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { apiPost, createTripThroughApi } from '../fixtures/test-setup';

/**
 * The travel assistant: a sheet on the pages of a trip, opened from the page header
 * (templates/fragments/assistant.html, js/pages/assistant.js).
 *
 * The model's replies are not part of what is tested: the endpoint is answered here, except
 * in E2E-CHAT-012 and the two cases of the endpoint itself. How a reply is split into
 * blocks, which sources become links and what each failure says are unit tests
 * (src/main/frontend/test/assistant.test.js).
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
 * - E2E-CHAT-011: on a phone it is a sheet from the bottom; nothing scrolls sideways
 * - E2E-CHAT-012: the real endpoint answers one way or the other, and the field is usable again
 */

const ready = (page: Page) => expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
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

/** Answers the assistant's endpoint; returns what the page sent. */
async function answer(page: Page, respond: (route: Route, sent: Sent, nth: number) => Promise<void> | void): Promise<Sent[]> {
  const seen: Sent[] = [];
  await page.route(/\/api\/(trips\/[^/]+|demo)\/chat$/, async (route) => {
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
  await ready(page);
  return tripId;
}

async function openAssistant(page: Page): Promise<void> {
  await entry(page).click();
  await expect(panel(page)).toBeVisible();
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
    await expect(field(page)).toBeFocused();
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

    // Focus stays inside while it is open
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
    await expect(field(page)).toBeFocused();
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
    await expect(field(page)).toBeFocused();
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
    await ready(page);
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
    await ready(page);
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
    await ready(page);
    await openAssistant(page);
    await expect(limit).toContainText('問完了');
    await expect(field(page)).toBeDisabled();
    await expect(page.getByTestId('chat-suggestions')).toBeHidden();
  });

  test('E2E-CHAT-010b: the demo: the server\'s count is the one that holds', async ({ page }) => {
    // This browser thinks it has questions left; the server says it has not
    await answer(page, (route) => route.fulfill(refusal(429, 'Demo 對話次數已達上限')));
    await page.goto('/demo/trip');
    await ready(page);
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

  test('E2E-CHAT-011: on a phone it is a sheet from the bottom; nothing scrolls sideways', async ({ page }) => {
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
    // It comes up from below the screen: measured once it has arrived
    const top = async () => Math.round((await panel(page).boundingBox())!.y);
    await expect.poll(top).toBeLessThan(400);
    await expect.poll(async () => { const first = await top(); await page.waitForTimeout(120); return (await top()) - first; }).toBe(0);
    const sheet = await panel(page).boundingBox();
    expect(sheet!.width).toBe(390);
    expect(sheet!.y).toBeGreaterThan(60);
    expect(Math.round(sheet!.y + sheet!.height)).toBeGreaterThanOrEqual(844);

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
});

test.describe('Assistant: the endpoint', () => {
  test('a question from someone who is not signed in is refused', async ({ request }) => {
    const response = await request.post('/api/trips/00000000-0000-0000-0000-000000000001/chat', {
      data: { message: 'Hello' },
      headers: { 'Content-Type': 'application/json' },
    });
    expect([401, 403]).toContain(response.status());
  });

  test('a blank question is refused', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('chat-api'), name: '小明' });
    await page.goto('/trips');
    const tripId = await createTripThroughApi(page, { title: '東京四天', startOffset: 3, endOffset: 6 });

    const result = await apiPost(page, `/api/trips/${tripId}/chat`, { message: '' });
    expect(result.status).toBe(400);
  });
});
