/**
 * What a Bombadil campaign starts from: the people, the trips, and the addresses its zones
 * open (run.mjs lists the zones).
 *
 * Bombadil walks at random, and an account with nothing in it spends its time on the trip
 * list and the trip form. So every zone gets a trip that already has stops, expenses,
 * todos, a document and more than one person on it.
 *
 * The trips belong to different people, so that what one zone breaks (it may delete or
 * rename anything it reaches) is not what another zone starts from:
 *
 * - 小明 owns 東京五天: the `owner` zone.
 * - 小芳 owns 京都三天, which 小華 may only read and which has a share link: the `viewer`
 *   and `share` zones. Nothing signed in as 小芳 runs, so the trip stays as it is here.
 * - 小安 owns one small trip and starts on the trip list: the `global` zone, which is where
 *   trips are made and deleted.
 *
 * Written as a Playwright test only to use the suite's fixtures; run.mjs runs it against
 * the server it started and reads `seed.json` afterwards.
 */
import { writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { BrowserContext, Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser } from '../fixtures/auth-helper';
import {
  addExpenseThroughApi,
  addPersonWithoutAccount,
  addStopThroughForm,
  apiPost,
  apiPut,
  ApiResponse,
  createTestTodo,
  createTripThroughApi,
  getCSRFToken,
  joinTrip,
  localDay,
} from '../fixtures/test-setup';

const OUT = process.env.BOMBADIL_OUT;

/** A 1×1 PNG: the server checks that a file's content is what its type says */
const PNG = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
  'base64'
);

/** Stops with a place on the map, so the route page has a map to draw */
const TOKYO = [
  { name: '淺草寺', latitude: 35.7148, longitude: 139.7967, startTime: '09:30', durationMinutes: 90 },
  { name: '上野恩賜公園', latitude: 35.7148, longitude: 139.7745, startTime: '13:00', durationMinutes: 60 },
  { name: '明治神宮', latitude: 35.6764, longitude: 139.6993, startTime: '10:00', durationMinutes: 90 },
  { name: '渋谷 Sky 展望台', latitude: 35.6585, longitude: 139.7022, startTime: '16:30', durationMinutes: 60 },
  { name: '築地場外市場', latitude: 35.6655, longitude: 139.7707, startTime: '08:00', durationMinutes: 120 },
];

async function sessionOf(context: BrowserContext): Promise<string> {
  const cookie = (await context.cookies()).find((c) => c.name === 'JSESSIONID');
  if (!cookie) throw new Error('No session cookie');
  return cookie.value;
}

async function upload(page: Page, tripId: string, name: string): Promise<void> {
  const response = await page.request.post(`/trips/${tripId}/documents`, {
    multipart: {
      file: { name: 'ticket.png', mimeType: 'image/png', buffer: PNG },
      description: name,
      category: 'tickets',
      where: '',
      _csrf: await getCSRFToken(page),
    },
    headers: { 'HX-Request': 'true' },
    maxRedirects: 0,
  });
  if (response.status() !== 200 || !response.headers()['hx-trigger']) {
    throw new Error(`Failed to upload "${name}": status=${response.status()}`);
  }
}

/**
 * Fills a trip that is under way (today is its second day): stops on three days, expenses
 * paid by different people and shared in different ways, todos in every status, a
 * document, and an expense and a budget of the owner's own.
 */
async function fillTrip(page: Page, tripId: string, owner: string, others: string[]): Promise<void> {
  const stops = [
    [TOKYO[0], -1], [TOKYO[1], -1],
    [TOKYO[2], 0], [TOKYO[3], 0],
    [TOKYO[4], 1],
  ] as const;
  for (const [stop, day] of stops) {
    await addStopThroughForm(page, tripId, { ...stop, date: localDay(day).iso });
  }

  const everyone = [owner, ...others];
  await addExpenseThroughApi(page, tripId, { description: '拉麵', amount: 4200, paidBy: owner, category: 'FOOD', dayOffset: -1 });
  await addExpenseThroughApi(page, tripId, { description: '地鐵一日券', amount: 1800, paidBy: others[0], category: 'TRANSPORT', dayOffset: -1 });
  await addExpenseThroughApi(page, tripId, {
    description: '展望台門票', amount: 6000, paidBy: owner, category: 'ACTIVITY', dayOffset: 0,
    splitType: 'CUSTOM',
    splits: everyone.map((userId, index) => ({ userId, amount: index === 0 ? 6000 - 1500 * others.length : 1500 })),
  });
  await addExpenseThroughApi(page, tripId, { description: '機場接送', amount: 1200, currency: 'TWD', paidBy: others[others.length - 1], dayOffset: 0 });

  const todos = ['換日幣', '訂餐廳', '買交通卡'];
  const made = [];
  for (const title of todos) made.push(await createTestTodo(page, tripId, title));
  await apiPut(page, `/api/trips/${tripId}/todos/${made[1].id}`, { status: 'IN_PROGRESS' });
  await apiPut(page, `/api/trips/${tripId}/todos/${made[2].id}`, { status: 'COMPLETED' });

  await upload(page, tripId, '機票');

  const own = await apiPost<ApiResponse<{ id: string }>>(page, `/api/trips/${tripId}/personal-expenses`, {
    description: '伴手禮', amount: 3000, currency: 'JPY', category: 'SHOPPING', expenseDate: localDay(0).iso,
  });
  expect(own.status, JSON.stringify(own.data)).toBeLessThan(300);
}

test('the people and the trips a campaign starts from', async ({ page, browser }) => {
  test.setTimeout(120_000);
  if (!OUT) throw new Error('BOMBADIL_OUT is not set: run this through bombadil/run.mjs');

  // 小明's trip: the owner zone
  const ming = await authenticateTestUser(page, { email: 'bombadil-owner@wego.test', name: '小明' });
  await page.goto('/trips');
  const tokyo = await createTripThroughApi(page, { title: '東京五天', description: '淺草、上野、渋谷', startOffset: -1, endOffset: 3, baseCurrency: 'JPY' });
  const an = await addPersonWithoutAccount(page, tokyo, '阿安');
  const mei = await joinTrip(browser, page, tokyo, { name: '小美', role: 'EDITOR' });
  await mei.context.close();
  await fillTrip(page, tokyo, ming.userId, [mei.userId, an]);
  const owner = await sessionOf(page.context());

  // 小芳's trip: read by 小華 (the viewer zone) and through a share link (the share zone)
  const hostContext = await browser.newContext({ baseURL: process.env.BASE_URL });
  const host = await hostContext.newPage();
  const fang = await authenticateTestUser(host, { email: 'bombadil-host@wego.test', name: '小芳' });
  await host.goto('/trips');
  const kyoto = await createTripThroughApi(host, { title: '京都三天', description: '清水寺、嵐山', startOffset: -1, endOffset: 1, baseCurrency: 'JPY' });
  const hua = await joinTrip(browser, host, kyoto, { name: '小華', role: 'VIEWER' });
  await fillTrip(host, kyoto, fang.userId, [hua.userId]);
  const viewer = await sessionOf(hua.context);
  await hua.context.close();

  await host.goto(`/trips/${kyoto}/members`);
  await host.getByTestId('member-share-start').click();
  await expect(host.getByTestId('member-share-link')).toBeVisible();
  const share = new URL(await host.getByTestId('member-share-link').inputValue()).pathname;
  // Not for a zone: run.mjs reads the trip as 小芳 before and after the campaign, to see
  // that the people who may only read it changed nothing
  const hostSession = await sessionOf(hostContext);
  await hostContext.close();

  // 小安 has one small trip and starts on the list: the global zone
  const explorerContext = await browser.newContext({ baseURL: process.env.BASE_URL });
  const explorer = await explorerContext.newPage();
  const anAn = await authenticateTestUser(explorer, { email: 'bombadil-explorer@wego.test', name: '小安' });
  await explorer.goto('/trips');
  const taipei = await createTripThroughApi(explorer, { title: '台北兩天', startOffset: 7, endOffset: 8 });
  await addStopThroughForm(explorer, taipei, { name: '台北 101', date: localDay(7).iso, startTime: '10:00' });
  await addExpenseThroughApi(explorer, taipei, { description: '午餐', amount: 480, currency: 'TWD', paidBy: anAn.userId, dayOffset: 0 });
  const global = await sessionOf(explorerContext);
  await explorerContext.close();

  writeFileSync(
    join(OUT, 'seed.json'),
    JSON.stringify({ sessions: { owner, viewer, global, host: hostSession }, trips: { tokyo, kyoto, taipei }, share }, null, 2)
  );
});
