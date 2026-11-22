import type { Browser, Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import {
  addExpenseThroughApi,
  addPersonWithoutAccount,
  createTripThroughApi,
  joinTrip,
  transitionOver,
} from '../fixtures/test-setup';

/**
 * The members of a trip (UI refactor 3.6): a sheet over the trip's overview with everyone,
 * the invite link and — for the owner — each person's role and the way out; and the page
 * an invite link leads to.
 *
 * How the sheet and its address behave in general is in sheet-route.spec.ts; what each role
 * may ask for and every message are checked on the server (MemberWebControllerTest,
 * MemberViewHelperTest, InviteControllerTest).
 *
 * Test ID mapping:
 * - E2E-MEM-001: the avatars in the overview's header open the sheet; closing leads back
 * - E2E-MEM-002: the invite link: made in the sheet, kept, and copied
 * - E2E-MEM-003: someone without an account gets a place; the overview under the sheet follows
 * - E2E-MEM-004: the invite's own page: which trip, what one may do; joining leads to the trip
 * - E2E-MEM-005: the owner changes a role in the person's sheet; the member's own pages follow
 * - E2E-MEM-006: taking a member out asks first; the sheet and the header follow, the member loses the trip
 * - E2E-MEM-007: someone without an account who has expenses cannot be removed, and can be merged into a member
 * - E2E-MEM-008: a member sees everyone, manages nobody, and can leave
 * - E2E-MEM-009: the sheet's addresses: opened directly, reloaded, the back button
 * - E2E-MEM-010: without JavaScript: the sheet is the page, every form redirects
 * - E2E-MEM-011: demo: the members can be read, asking for an invite link asks to sign in and sends nothing
 * - E2E-MEM-012: on a phone nothing scrolls sideways and what can be pressed is large enough
 * - E2E-MEM-013: an invite link that cannot be used says so; someone already in the trip is sent to it
 */

const sheet = (page: Page) => page.getByTestId('route-sheet');
const sheetTitle = (page: Page) => page.locator('#route-sheet-title');
const everyone = (page: Page) => page.getByTestId('member-sheet');
const person = (page: Page) => page.getByTestId('member-person');
const rows = (page: Page) => page.getByTestId('member-row');
const row = (page: Page, name: string) => rows(page).filter({ hasText: name });
const count = (page: Page) => page.getByTestId('member-count');
const avatars = (page: Page) => page.getByTestId('trip-members-link');
const success = (page: Page) => page.locator('[data-testid="toast-region"] [data-testid="toast-success"]');
const failure = (page: Page) => page.locator('[data-testid="toast-region"] [data-testid="toast-error"]');
const confirmDialog = (page: Page) => page.getByTestId('confirm-dialog');
const path = (page: Page) => new URL(page.url()).pathname;

/** The sheet is open or closed for the reader: its panel is what is seen. */
const expectOpen = (page: Page) => expect(sheet(page).getByRole('dialog')).toBeVisible();
const expectClosed = (page: Page) => expect(sheet(page).getByRole('dialog')).toBeHidden();

/** Signs in as 小明 and makes a trip that starts in twelve days (the overview shows who has not joined). */
async function makeTrip(page: Page): Promise<string> {
  await authenticateTestUser(page, { email: uniqueEmail('member'), name: '小明' });
  await page.goto('/trips');
  return createTripThroughApi(page, { title: '東京四天', startOffset: 12, endOffset: 15, baseCurrency: 'JPY' });
}

async function openSheet(page: Page, tripId: string): Promise<void> {
  await page.goto(`/trips/${tripId}`);
  await avatars(page).click();
  await expect(everyone(page)).toBeVisible();
}

/** Someone with an account of their own, not in any trip yet. */
async function newPerson(browser: Browser, baseURL: string | undefined, name: string) {
  const context = await browser.newContext({ baseURL });
  await prepareContext(context);
  const page = await context.newPage();
  await authenticateTestUser(page, { email: uniqueEmail('member-guest'), name });
  return { context, page };
}

test.describe('Members sheet', () => {
  test('E2E-MEM-001: the avatars in the header open the sheet over the overview; closing leads back', async ({ page }) => {
    const tripId = await makeTrip(page);
    await page.goto(`/trips/${tripId}`);
    await expect(avatars(page)).toHaveAccessibleName('成員：小明。查看成員與邀請');

    await avatars(page).click();
    await expectOpen(page);
    await expect(sheetTitle(page)).toHaveText('成員');
    expect(path(page)).toBe(`/trips/${tripId}/members`);
    // The overview is still there underneath
    await expect(page.getByTestId('trip-overview-page')).toBeAttached();

    await expect(count(page)).toHaveText('1 人');
    await expect(rows(page)).toHaveCount(1);
    await expect(rows(page).getByTestId('member-name')).toHaveText('小明（你）');
    await expect(rows(page).getByTestId('member-role')).toHaveText('建立者');
    // Oneself is not managed, and the owner cannot leave
    await expect(page.locator('a[data-testid="member-row"]')).toHaveCount(0);
    await expect(page.getByTestId('member-leave')).toHaveCount(0);

    await page.getByTestId('route-sheet-close').click();
    await expectClosed(page);
    expect(path(page)).toBe(`/trips/${tripId}`);
    await expect(avatars(page)).toBeFocused();
  });

  test('E2E-MEM-002: the invite link is made in the sheet, kept, and copied', async ({ page, context, browserName }) => {
    const tripId = await makeTrip(page);
    await openSheet(page, tripId);
    const invite = page.getByTestId('member-invite');
    await expect(invite).toContainText('7 天內有效，用連結加入的人是編輯者。');

    await page.getByTestId('member-invite-create').click();
    const link = page.getByTestId('member-invite-link');
    await expect(link).toHaveValue(/\/invite\/[A-Za-z0-9_-]{20,}$/);
    await expect(link).toHaveAttribute('readonly', '');
    await expect(page.getByTestId('member-invite-until')).toHaveText(/\d\d\/\d\d 週. \d\d:\d\d 前有效，用連結加入的人是編輯者。/);
    await expect(success(page)).toContainText('邀請連結好了');
    await expect(page.getByTestId('member-invite-create')).toHaveCount(0);
    // The sheet did not close and the address is still its own
    await expectOpen(page);
    expect(path(page)).toBe(`/trips/${tripId}/members`);
    const address = await link.inputValue();

    // Copying: the browser's clipboard where the page may write to it, otherwise the
    // address is selected for the reader to copy
    if (browserName === 'chromium') await context.grantPermissions(['clipboard-read', 'clipboard-write']);
    await page.getByTestId('member-invite-copy').click();
    if (browserName === 'chromium') {
      await expect(success(page).filter({ hasText: '已複製邀請連結' })).toBeVisible();
      expect(await page.evaluate(() => navigator.clipboard.readText())).toBe(address);
    } else {
      await expect(page.locator('[data-testid="toast-region"]')).toContainText(/已複製邀請連結|已選取，請自己按複製/);
    }

    // The same link is there the next time
    await page.reload();
    await expect(page.getByTestId('member-invite-link')).toHaveValue(address);
  });

  test('E2E-MEM-003: someone without an account gets a place; the overview under the sheet follows', async ({ page }) => {
    const tripId = await makeTrip(page);
    await openSheet(page, tripId);
    const form = page.getByTestId('member-waiting');
    await expect(page.getByTestId('member-waiting-form')).toBeHidden();

    // No name: said at the field, the form stays open, nobody is added
    await page.getByTestId('member-waiting-open').click();
    await page.getByTestId('member-waiting-note').fill('大學同學');
    await page.getByTestId('member-waiting-add').click();
    const name = page.getByTestId('member-waiting-name');
    await expect(name).toHaveAttribute('aria-invalid', 'true');
    await expect(name).toBeFocused();
    await expect(page.locator('#member-waiting-name-msg')).toHaveText('寫上名字。');
    await expect(page.getByTestId('member-waiting-note')).toHaveValue('大學同學');
    await expect(form).toHaveJSProperty('open', true);
    await expect(rows(page)).toHaveCount(1);

    await name.fill('阿哲');
    await page.getByTestId('member-waiting-add').click();
    await expect(rows(page)).toHaveCount(2);
    await expect(row(page, '阿哲').getByTestId('member-role')).toHaveText('還沒加入');
    await expect(count(page)).toHaveText('2 人，1 位還沒加入');
    await expect(success(page)).toContainText('已加入：阿哲');
    // The form is folded again and empty
    await expect(page.getByTestId('member-waiting-form')).toBeHidden();

    // The same name again is refused, with what was typed kept
    await page.getByTestId('member-waiting-open').click();
    await page.getByTestId('member-waiting-name').fill('阿哲');
    await page.getByTestId('member-waiting-add').click();
    await expect(page.locator('#member-waiting-name-msg')).toHaveText('已經有人叫這個名字了，換一個寫法。');
    await expect(page.getByTestId('member-waiting-name')).toHaveValue('阿哲');
    await expect(rows(page)).toHaveCount(2);

    // Under the sheet the overview already shows them: no reload happened
    await page.getByTestId('route-sheet-close').click();
    await expect(page.getByTestId('overview-waiting')).toContainText('阿哲');
    await expect(page.getByTestId('overview-waiting')).toContainText('1 位還沒加入');
    await expect(avatars(page)).toHaveAccessibleName('成員：小明、阿哲。查看成員與邀請');
  });

  test('E2E-MEM-004: the invite page says which trip and what one may do; joining leads to the trip', async ({ page, browser, baseURL }) => {
    const tripId = await makeTrip(page);
    await openSheet(page, tripId);
    await page.getByTestId('member-invite-create').click();
    const address = await page.getByTestId('member-invite-link').inputValue();

    const guest = await newPerson(browser, baseURL, '美香');
    try {
      await guest.page.goto(new URL(address).pathname);
      await expect(guest.page.locator('html')).toHaveAttribute('data-ui', 'v3');
      await expect(guest.page.getByTestId('invite-trip-title')).toHaveText('東京四天');
      await expect(guest.page.getByTestId('invite-members')).toHaveText('1 人');
      await expect(guest.page.getByTestId('invite-dates')).toHaveText(/^\d{4}\/\d\d\/\d\d – \d\d\/\d\d$/);
      await expect(guest.page.getByTestId('invite-role')).toHaveText('加入後你是編輯者：可以排路線、記花費、上傳文件。');
      await expect(guest.page.getByTestId('invite-until')).toHaveText(/這個邀請 \d\d\/\d\d 週. \d\d:\d\d 前有效/);
      // A page of its own: no navigation
      await expect(guest.page.getByTestId('nav-trip')).toHaveCount(0);

      await guest.page.getByTestId('invite-accept').click();
      await guest.page.waitForURL(new RegExp(`/trips/${tripId}$`));
      await expect(success(guest.page)).toContainText('已加入行程');
      await expect(guest.page.getByTestId('trip-title')).toHaveText('東京四天');

      // The link again: already in the trip, straight to it
      await guest.page.goto(new URL(address).pathname);
      await guest.page.waitForURL(new RegExp(`/trips/${tripId}$`));
    } finally {
      await guest.context.close();
    }

    await page.reload();
    await expect(rows(page)).toHaveCount(2);
    await expect(row(page, '美香').getByTestId('member-role')).toHaveText('編輯者');
    await expect(count(page)).toHaveText('2 人');
  });

  test('E2E-MEM-005: the owner changes a role in the person\'s sheet; the member\'s own pages follow', async ({ page, browser }) => {
    const tripId = await makeTrip(page);
    const meika = await joinTrip(browser, page, tripId, { name: '美香' });
    try {
      // An editor can add to the trip; its settings are the owner's alone
      await meika.page.goto(`/trips/${tripId}/documents`);
      await expect(meika.page.getByTestId('document-upload-open')).toBeVisible();
      await meika.page.goto(`/trips/${tripId}`);
      await expect(meika.page.getByTestId('trip-title')).toHaveText('東京四天');
      await expect(meika.page.getByTestId('trip-edit')).toHaveCount(0);

      await openSheet(page, tripId);
      await row(page, '美香').click();
      await expect(person(page)).toBeVisible();
      await expect(sheetTitle(page)).toHaveText('美香');
      expect(path(page)).toBe(`/trips/${tripId}/members/${meika.userId}`);
      await expect(page.getByTestId('member-role-editor')).toBeChecked();

      await page.getByTestId('member-role-viewer').check({ force: true });
      await page.getByTestId('member-role-save').click();

      // Everyone again, at everyone's address, with the new role
      await expect(everyone(page)).toBeVisible();
      await expect(sheetTitle(page)).toHaveText('成員');
      expect(path(page)).toBe(`/trips/${tripId}/members`);
      await expect(row(page, '美香').getByTestId('member-role')).toHaveText('檢視者');
      await expect(success(page)).toContainText('已把美香改成檢視者');

      // One step back closes the sheet: the person's sheet took no entry of its own
      await page.goBack();
      await expectClosed(page);
      expect(path(page)).toBe(`/trips/${tripId}`);

      // 美香 can look and no longer change
      await meika.page.reload();
      await expect(meika.page.getByTestId('trip-title')).toHaveText('東京四天');
      await meika.page.goto(`/trips/${tripId}/documents`);
      await expect(meika.page.getByTestId('document-list')).toBeVisible();
      await expect(meika.page.getByTestId('document-upload-open')).toHaveCount(0);
      await expect(meika.page.getByTestId('document-upload-first')).toHaveCount(0);
      // The upload form's address leads back to the page, which says why
      await meika.page.goto(`/trips/${tripId}/documents/new`);
      await meika.page.waitForURL(new RegExp(`/trips/${tripId}/documents$`));
      await expect(failure(meika.page)).toContainText('你在這個行程只能檢視，不能上傳文件。');
    } finally {
      await meika.context.close();
    }
  });

  test('E2E-MEM-006: taking a member out asks first; the sheet and the header follow, the member loses the trip', async ({ page, browser }) => {
    const tripId = await makeTrip(page);
    const meika = await joinTrip(browser, page, tripId, { name: '美香' });
    try {
      await openSheet(page, tripId);
      await row(page, '美香').click();
      await expect(person(page)).toBeVisible();

      // 取消: nothing happens
      await page.getByTestId('member-remove').click();
      await expect(confirmDialog(page)).toContainText('把美香移出行程？');
      await expect(confirmDialog(page)).toContainText('已經記的花費與分攤不會變');
      await page.getByTestId('confirm-dialog-cancel').click();
      await expect(confirmDialog(page)).toBeHidden();
      await expect(person(page)).toBeVisible();

      await page.getByTestId('member-remove').click();
      await page.getByTestId('confirm-dialog-confirm').click();
      await expect(confirmDialog(page)).toBeHidden();
      await expect(everyone(page)).toBeVisible();
      await expect(rows(page)).toHaveCount(1);
      await expect(count(page)).toHaveText('1 人');
      await expect(success(page)).toContainText('已移出行程：美香');
      expect(path(page)).toBe(`/trips/${tripId}/members`);
      await expect(avatars(page)).toHaveAccessibleName('成員：小明。查看成員與邀請');

      // For 美香 the trip is gone, and the trip list says so
      await meika.page.goto(`/trips/${tripId}`);
      await meika.page.waitForURL(/\/trips$/);
      await expect(failure(meika.page)).toContainText('找不到這個行程');
    } finally {
      await meika.context.close();
    }
  });

  test('E2E-MEM-007: someone without an account who has expenses cannot be removed, and can be merged into a member', async ({ page, browser }) => {
    const tripId = await makeTrip(page);
    await page.goto(`/trips/${tripId}`);
    const zhe = await addPersonWithoutAccount(page, tripId, '阿哲');
    await addExpenseThroughApi(page, tripId, { description: '機場接送', amount: 9000, paidBy: zhe });
    const meika = await joinTrip(browser, page, tripId, { name: '美香' });
    await meika.context.close();

    await openSheet(page, tripId);
    await row(page, '阿哲').click();
    await expect(person(page)).toBeVisible();
    expect(path(page)).toBe(`/trips/${tripId}/members/${zhe}`);
    await expect(page.getByTestId('member-waiting-about')).toBeVisible();
    await expect(page.getByTestId('member-role-form')).toHaveCount(0);

    // Removing is refused while expenses are in their name; the person stays in front
    await page.getByTestId('member-remove').click();
    await expect(confirmDialog(page)).toContainText('把阿哲從行程移除？');
    await page.getByTestId('confirm-dialog-confirm').click();
    await expect(confirmDialog(page)).toBeHidden();
    await expect(page.getByTestId('member-error')).toHaveText(/有花費記在這個人身上，不能直接移除。/);
    await expect(page.getByTestId('member-error')).toHaveAttribute('role', 'alert');
    await expect(person(page)).toBeVisible();

    // The owner cannot take the records over; 美香 can
    const target = page.getByTestId('member-merge-target');
    await expect(target.locator('option')).toHaveText(['美香']);
    await page.getByTestId('member-merge').click();
    await expect(confirmDialog(page)).toContainText('把阿哲的紀錄併給選的成員？');
    await expect(confirmDialog(page)).toContainText('合併之後無法復原');
    await page.getByTestId('confirm-dialog-confirm').click();
    await expect(confirmDialog(page)).toBeHidden();

    await expect(everyone(page)).toBeVisible();
    await expect(row(page, '阿哲')).toHaveCount(0);
    await expect(count(page)).toHaveText('2 人');
    await expect(success(page)).toContainText('已把阿哲的紀錄併給美香');
    // The overview under the sheet no longer waits for anyone
    await expect(page.getByTestId('overview-waiting')).toHaveCount(0);

    // What 阿哲 paid is 美香's now
    await page.goto(`/trips/${tripId}/expenses`);
    await page.getByTestId('expense-row').filter({ hasText: '機場接送' }).click();
    await expect(page.getByTestId('expense-detail-payer')).toContainText('美香');
  });

  test('E2E-MEM-008: a member sees everyone, manages nobody, and can leave', async ({ page, browser }) => {
    const tripId = await makeTrip(page);
    await page.goto(`/trips/${tripId}`);
    await addPersonWithoutAccount(page, tripId, '阿哲');
    const dahui = await joinTrip(browser, page, tripId, { name: '大輝', role: 'VIEWER' });
    try {
      const guest = dahui.page;
      await openSheet(guest, tripId);
      await expect(rows(guest)).toHaveCount(3);
      await expect(row(guest, '大輝').getByTestId('member-name')).toHaveText('大輝（你）');
      await expect(row(guest, '大輝').getByTestId('member-role')).toHaveText('檢視者');
      // The owner first, then who has joined, then who is waiting
      await expect(rows(guest).getByTestId('member-name')).toHaveText(['小明', '大輝（你）', '阿哲']);
      // Nobody to manage, nothing to invite with, nobody to add
      await expect(guest.locator('a[data-testid="member-row"]')).toHaveCount(0);
      await expect(guest.getByTestId('member-invite')).toHaveCount(0);
      await expect(guest.getByTestId('member-waiting')).toHaveCount(0);
      // A person's address leads back to everyone
      await guest.goto(`/trips/${tripId}/members/${dahui.userId}`);
      await guest.waitForURL(new RegExp(`/trips/${tripId}/members$`));
      await expect(everyone(guest)).toBeVisible();

      await guest.getByTestId('member-leave').click();
      await expect(confirmDialog(guest)).toContainText('離開「東京四天」？');
      await guest.getByTestId('confirm-dialog-cancel').click();
      await expect(confirmDialog(guest)).toBeHidden();
      await expect(everyone(guest)).toBeVisible();

      await guest.getByTestId('member-leave').click();
      await guest.getByTestId('confirm-dialog-confirm').click();
      await expect(confirmDialog(guest)).toBeHidden();
      await guest.waitForURL(/\/trips$/);
      // The message came with the page, although the request was htmx's
      await expect(success(guest)).toContainText('已離開：東京四天');
      await expect(guest.getByTestId('trip-card')).toHaveCount(0);
    } finally {
      await dahui.context.close();
    }

    await openSheet(page, tripId);
    await expect(rows(page)).toHaveCount(2);
    await expect(row(page, '大輝')).toHaveCount(0);
  });

  test('E2E-MEM-009: the sheet\'s addresses: opened directly, reloaded, the back button', async ({ page }) => {
    const tripId = await makeTrip(page);
    await page.goto(`/trips/${tripId}`);
    const zhe = await addPersonWithoutAccount(page, tripId, '阿哲');

    // Opened directly: the overview with the sheet open; closing makes the address the overview's
    await page.goto(`/trips/${tripId}/members`);
    await expectOpen(page);
    await expect(everyone(page)).toBeVisible();
    await expect(page.getByTestId('trip-title')).toHaveText('東京四天');
    await page.keyboard.press('Escape');
    await expectClosed(page);
    expect(path(page)).toBe(`/trips/${tripId}`);

    // A person's address, opened directly and reloaded
    await page.goto(`/trips/${tripId}/members/${zhe}`);
    await expect(person(page)).toBeVisible();
    await expect(sheetTitle(page)).toHaveText('阿哲');
    await page.reload();
    await expect(person(page)).toBeVisible();
    // 所有成員 leads to everyone in the same sheet
    await page.getByTestId('member-back').click();
    await expect(everyone(page)).toBeVisible();
    expect(path(page)).toBe(`/trips/${tripId}/members`);

    // Opened from the page: back closes, forward opens again
    await page.goto(`/trips/${tripId}`);
    await avatars(page).click();
    await expect(everyone(page)).toBeVisible();
    await row(page, '阿哲').click();
    await expect(person(page)).toBeVisible();
    await page.goBack();
    await expectClosed(page);
    expect(path(page)).toBe(`/trips/${tripId}`);
    await page.goForward();
    await expectOpen(page);
    await expect(person(page)).toBeVisible();

    // Someone who is not in the trip: everyone
    await page.goto(`/trips/${tripId}/members/00000000-0000-0000-0000-000000000000`);
    await page.waitForURL(new RegExp(`/trips/${tripId}/members$`));
    await expect(everyone(page)).toBeVisible();
  });

  test('E2E-MEM-010: without JavaScript: the sheet is the page, every form redirects', async ({ page, browser, baseURL }) => {
    const tripId = await makeTrip(page);
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, storageState: await page.context().storageState() });
    await prepareContext(plain);
    try {
      const noJs = await plain.newPage();
      await noJs.goto(`/trips/${tripId}`);
      await transitionOver(noJs);
      await avatars(noJs).click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/members$`));
      await expect(everyone(noJs)).toBeVisible();
      await transitionOver(noJs);

      // The invite link
      await noJs.getByTestId('member-invite-create').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/members$`));
      await expect(noJs.getByTestId('member-invite-link')).toHaveValue(/\/invite\//);
      await expect(noJs.locator('[data-server-message]')).toContainText('邀請連結好了');
      await transitionOver(noJs);

      // Someone without an account: no name comes back with the form open and why
      await noJs.getByTestId('member-waiting-open').click();
      await noJs.getByTestId('member-waiting-add').click();
      await expect(noJs.locator('#member-waiting-name-msg')).toHaveText('寫上名字。');
      await expect(noJs.getByTestId('member-waiting')).toHaveAttribute('open', /.*/);
      await transitionOver(noJs);
      await noJs.getByTestId('member-waiting-name').fill('阿哲');
      await noJs.getByTestId('member-waiting-add').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/members$`));
      await expect(rows(noJs)).toHaveCount(2);
      await expect(noJs.locator('[data-server-message]')).toContainText('已加入：阿哲');
      await transitionOver(noJs);

      // The person is a page; removing leads back to everyone
      await row(noJs, '阿哲').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/members/[0-9a-f-]{36}$`));
      await expect(person(noJs)).toBeVisible();
      await transitionOver(noJs);
      await noJs.getByTestId('member-remove').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}/members$`));
      await expect(rows(noJs)).toHaveCount(1);
      await expect(noJs.locator('[data-server-message]')).toContainText('已移出行程：阿哲');
      await transitionOver(noJs);

      // ✕ is a link back to the overview
      await noJs.getByTestId('route-sheet-close').click();
      await noJs.waitForURL(new RegExp(`/trips/${tripId}$`));
    } finally {
      await plain.close();
    }
  });

  test('E2E-MEM-011: demo: the members can be read, asking for an invite link asks to sign in and sends nothing', async ({ page }) => {
    const writes: string[] = [];
    const failed: string[] = [];
    page.on('request', (request) => {
      if (request.method() !== 'GET') writes.push(`${request.method()} ${request.url()}`);
    });
    page.on('response', (response) => {
      if (response.status() >= 400) failed.push(`${response.status()} ${response.url()}`);
    });

    await page.goto('/demo/trip');
    await avatars(page).click();
    await expect(everyone(page)).toBeVisible();
    expect(path(page)).toBe('/demo/trip/members');
    await expect(rows(page).getByTestId('member-name').first()).toHaveText('小明（你）');
    await expect(rows(page).first().getByTestId('member-role')).toHaveText('建立者');
    expect(await rows(page).count()).toBeGreaterThanOrEqual(3);
    // Nobody is managed and nobody leaves the sample trip
    await expect(page.locator('a[data-testid="member-row"]')).toHaveCount(0);
    await expect(page.getByTestId('member-leave')).toHaveCount(0);

    await page.getByTestId('member-invite-create').click();
    await expect(confirmDialog(page)).toContainText('登入之後就能編輯');
    await page.getByTestId('confirm-dialog-cancel').click();
    await expect(confirmDialog(page)).toBeHidden();
    await expect(everyone(page)).toBeVisible();

    // Opened directly
    await page.goto('/demo/trip/members');
    await expectOpen(page);
    await expect(everyone(page)).toBeVisible();

    expect(writes).toEqual([]);
    expect(failed).toEqual([]);
  });

  test('E2E-MEM-012: on a phone nothing scrolls sideways and what can be pressed is large enough', async ({ page, browser }) => {
    await page.setViewportSize({ width: 375, height: 740 });
    const tripId = await makeTrip(page);
    await page.goto(`/trips/${tripId}`);
    await addPersonWithoutAccount(page, tripId, '名字很長很長很長很長很長很長很長很長很長的朋友');
    const meika = await joinTrip(browser, page, tripId, { name: '美香' });
    await meika.context.close();

    // The link 美香 joined with is still in use
    await openSheet(page, tripId);
    await expect(page.getByTestId('member-invite-link')).toBeVisible();
    await page.getByTestId('member-waiting-open').click();

    const sideways = () => page.evaluate(() => {
      const body = document.querySelector('#route-sheet-body') as HTMLElement;
      return {
        page: document.documentElement.scrollWidth - document.documentElement.clientWidth,
        sheet: body.scrollWidth - body.clientWidth,
      };
    });
    expect(await sideways()).toEqual({ page: 0, sheet: 0 });

    // Firefox measures a 44px box as 43.99994
    const height = async (testId: string, nth = 0) =>
      Math.round((await page.getByTestId(testId).nth(nth).boundingBox())?.height ?? 0);
    // 複製 is a small button: 36px to look at, with a 44px target of its own (components.spec.ts)
    for (const id of ['member-invite-link', 'member-waiting-open', 'member-waiting-add', 'route-sheet-close']) {
      expect(await height(id), id).toBeGreaterThanOrEqual(44);
    }
    expect(await height('member-row', 1), 'a row that is a link').toBeGreaterThanOrEqual(44);

    await row(page, '美香').click();
    await expect(person(page)).toBeVisible();
    expect(await sideways()).toEqual({ page: 0, sheet: 0 });
    for (const id of ['member-back', 'member-role-save', 'member-remove']) {
      expect(await height(id), id).toBeGreaterThanOrEqual(44);
    }
    for (const id of ['member-role-editor', 'member-role-viewer']) {
      const label = page.locator(`label[for="${id}"]`);
      expect(Math.round((await label.boundingBox())?.height ?? 0), id).toBeGreaterThanOrEqual(44);
    }
  });
});

test.describe('Invite page', () => {
  test('E2E-MEM-013: a link that cannot be used says so; someone already in the trip is sent to it', async ({ page }) => {
    const tripId = await makeTrip(page);

    // A token nobody made
    await page.goto('/invite/there-is-no-such-invite-0123456789');
    await expect(page.locator('html')).toHaveAttribute('data-ui', 'v3');
    const problem = page.getByTestId('invite-problem');
    await expect(problem.getByRole('heading', { level: 1 })).toHaveText('邀請連結無效或已過期');
    await expect(problem).toContainText('請邀你的人再給你一個新的連結。');
    await expect(page.getByTestId('invite-accept')).toHaveCount(0);
    // What is wrong is the page's content, not a notification as well
    await expect(failure(page)).toHaveCount(0);
    await page.getByTestId('invite-home').click();
    await page.waitForURL(/\/trips$/);

    // The owner follows their own link: they are in the trip already
    await openSheet(page, tripId);
    await page.getByTestId('member-invite-create').click();
    const address = await page.getByTestId('member-invite-link').inputValue();
    await page.goto(new URL(address).pathname);
    await page.waitForURL(new RegExp(`/trips/${tripId}$`));
  });
});
