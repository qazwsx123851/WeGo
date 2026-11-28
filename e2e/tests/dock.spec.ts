import AxeBuilder from '@axe-core/playwright';
import type { Page } from '@playwright/test';
import { test, expect, prepareContext, toolMayBeRefused } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { createTestTodo, createTestTrip } from '../fixtures/test-setup';

/**
 * The docked panel (UI refactor 4.4; design.md, 桌機面板停靠; js/lib/dock.js,
 * js/elements/wego-sheet.js, components/sheet.css).
 *
 * From 1280px the sheet whose content has an address and the assistant stand beside the
 * page instead of over it. Tried on the todo page. Each test sets the width it is about,
 * so the same cases run in every project; the desktop projects' own width is 1280px, which
 * is why the other specs meet the docked panel there and the sheet from the bottom on the
 * phone projects. The panel over the page between 1024 and 1279px is only met here.
 *
 * Test ID mapping:
 * - E2E-DOCK-001: at 1280px the panel is beside the page: no scrim, the page is usable and ends where the panel begins
 * - E2E-DOCK-002: at 1100px the same panel is over the page: the page is switched off and focus stays inside
 * - E2E-DOCK-003: another row takes the open panel over in the same history entry; back closes the panel
 * - E2E-DOCK-004: Esc closes the panel, and a dialog on top of it first; focus returns only from inside the panel
 * - E2E-DOCK-005: one panel at a time: the assistant and the details replace each other; the assistant's button closes it again
 * - E2E-DOCK-006: a form with something typed into it is not replaced without asking
 * - E2E-DOCK-007: the window crossing 1280px changes an open panel from one kind to the other where it stands
 * - E2E-DOCK-008: the address of a form opened directly: docked from the first paint, also without JavaScript
 * - E2E-DOCK-009: no accessibility violations beside the page (1280px) and over it (1100px)
 */

const BESIDE = { width: 1280, height: 800 };
const OVER = { width: 1100, height: 800 };
const WCAG_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];

async function openTodos(page: Page, size = BESIDE, titles = ['訂機票', '換日幣']): Promise<{ list: string; ids: string[] }> {
  await page.setViewportSize(size);
  await authenticateTestUser(page, { email: uniqueEmail('dock'), name: '小明' });
  const tripId = await createTestTrip(page);
  const ids: string[] = [];
  for (const title of titles) ids.push((await createTestTodo(page, tripId, title)).id);
  const list = `/trips/${tripId}/todos`;
  await page.goto(list);
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
  return { list, ids };
}

const details = (page: Page) => page.getByTestId('route-sheet');
const assistant = (page: Page) => page.getByTestId('chat-panel');
const row = (page: Page, title: string) => page.getByTestId('todo-edit').filter({ hasText: title });
const titleField = (page: Page) => page.getByTestId('todo-title');
const path = (page: Page) => new URL(page.url()).pathname;
const isOpen = (page: Page, id: 'route-sheet' | 'assistant') =>
  expect(page.locator(`#${id}`)).toHaveAttribute('data-open', /.*/);
const isClosed = (page: Page, id: 'route-sheet' | 'assistant') =>
  expect(page.locator(`#${id}`)).not.toHaveAttribute('data-open', /.*/);
const focusInside = (page: Page, id: string) =>
  page.evaluate((sheetId) => !!document.activeElement?.closest(`#${sheetId}`), id);

/** How the sheet stands in the page. */
const standing = (page: Page, id: 'route-sheet' | 'assistant') =>
  page.evaluate((sheetId) => {
    const sheet = document.getElementById(sheetId)!;
    const panel = sheet.querySelector<HTMLElement>('.ui-sheet__panel')!;
    const main = document.querySelector('main')!;
    return {
      modal: panel.getAttribute('aria-modal'),
      role: panel.getAttribute('role'),
      pageOff: main.closest('[inert]') !== null,
      scrollLocked: document.documentElement.hasAttribute('data-layer-open'),
      scrim: getComputedStyle(sheet.querySelector('.ui-sheet__scrim')!).display !== 'none',
      panelLeft: Math.round(panel.getBoundingClientRect().left),
      pageRight: Math.round(main.getBoundingClientRect().right),
      sideways: document.documentElement.scrollWidth > document.documentElement.clientWidth,
    };
  }, id);

async function expectBeside(page: Page, id: 'route-sheet' | 'assistant'): Promise<void> {
  await isOpen(page, id);
  await expect
    .poll(() => standing(page, id))
    .toMatchObject({ modal: null, role: 'dialog', pageOff: false, scrollLocked: false, scrim: false, sideways: false });
  const now = await standing(page, id);
  expect(now.pageRight, 'the page ends where the panel begins').toBeLessThanOrEqual(now.panelLeft);
}

async function expectOver(page: Page, id: 'route-sheet' | 'assistant'): Promise<void> {
  await isOpen(page, id);
  await expect
    .poll(() => standing(page, id))
    .toMatchObject({ modal: 'true', role: 'dialog', pageOff: true, scrollLocked: true, scrim: true, sideways: false });
}

test.describe('Docked panel', () => {
  test('E2E-DOCK-001: at 1280px the panel is beside the page', async ({ page }) => {
    await openTodos(page);
    const widthBefore = (await page.locator('main').boundingBox())!.width;

    await page.getByTestId('todo-add').click();
    await expectBeside(page, 'route-sheet');
    await expect(details(page).getByRole('dialog')).toHaveAccessibleName('新增待辦');
    await expect(titleField(page)).toBeFocused();
    expect((await page.locator('main').boundingBox())!.width, 'the page gave room').toBeLessThan(widthBefore);

    // The page is usable: a todo can be ticked with the panel open, and the panel stays
    const tick = page.getByRole('checkbox', { name: '訂機票' });
    await tick.click();
    await expect(page.getByRole('checkbox', { name: '訂機票' })).toHaveAttribute('aria-checked', 'true');
    await isOpen(page, 'route-sheet');

    // …and reached with the keyboard: focus is not held in the panel. Backwards from the
    // first field, past the ✕ (where the browser stops at buttons and links), out of it.
    await titleField(page).focus();
    let left = false;
    for (let i = 0; i < 4 && !left; i++) {
      await page.keyboard.press('Shift+Tab');
      left = !(await focusInside(page, 'route-sheet'));
    }
    expect(left, 'Shift+Tab leaves the panel').toBe(true);

    // Focusing a field while the panel was still on its way in has not moved it off its place
    await expect.poll(async () => (await standing(page, 'route-sheet')).panelLeft).toBe(BESIDE.width - 400);
    expect(await page.locator('#route-sheet').evaluate((sheet) => sheet.scrollLeft)).toBe(0);

    // The assistant docks the same way
    await page.getByTestId('chat-toggle').click();
    await expectBeside(page, 'assistant');
    await expect(page.getByTestId('chat-input')).toBeFocused();
  });

  test('E2E-DOCK-002: at 1100px the same panel is over the page', async ({ page }) => {
    await openTodos(page, OVER);

    await page.getByTestId('todo-add').click();
    await expectOver(page, 'route-sheet');
    await expect(titleField(page)).toBeFocused();
    for (let i = 0; i < 12; i++) {
      await page.keyboard.press('Tab');
      expect(await focusInside(page, 'route-sheet')).toBe(true);
    }
    await page.keyboard.press('Escape');
    await isClosed(page, 'route-sheet');
    await expect(page.getByTestId('todo-add')).toBeFocused();

    await page.getByTestId('chat-toggle').click();
    await expectOver(page, 'assistant');
    for (let i = 0; i < 12; i++) {
      await page.keyboard.press('Tab');
      expect(await focusInside(page, 'assistant')).toBe(true);
    }
  });

  test('E2E-DOCK-003: another row takes the open panel over in the same history entry', async ({ page }) => {
    const { list, ids } = await openTodos(page);
    const entries = () => page.evaluate(() => window.history.length);
    const before = await entries();

    await row(page, '訂機票').click();
    await expectBeside(page, 'route-sheet');
    await expect(titleField(page)).toHaveValue('訂機票');
    expect(path(page)).toBe(`${list}/${ids[0]}/edit`);
    expect(await entries()).toBe(before + 1);

    // From the page, with the panel open
    await row(page, '換日幣').click();
    await expect(titleField(page)).toHaveValue('換日幣');
    await expect(titleField(page)).toBeFocused();
    expect(path(page)).toBe(`${list}/${ids[1]}/edit`);
    expect(await entries(), 'no entry for each row looked at').toBe(before + 1);

    // One step back closes the panel instead of walking through the rows
    await page.goBack();
    await isClosed(page, 'route-sheet');
    expect(path(page)).toBe(list);
    await page.goForward();
    await isOpen(page, 'route-sheet');
    await expect(titleField(page)).toHaveValue('換日幣');

    // Closed with ✕, focus returns to the row that was opened last
    await page.getByTestId('route-sheet-close').click();
    await isClosed(page, 'route-sheet');
    expect(path(page)).toBe(list);
  });

  test('E2E-DOCK-004: Esc closes the panel, and a dialog on top of it first', async ({ page }) => {
    await openTodos(page);

    await row(page, '訂機票').focus();
    await page.keyboard.press('Enter');
    await expectBeside(page, 'route-sheet');
    await expect(titleField(page)).toBeFocused();
    await page.keyboard.press('Escape');
    await isClosed(page, 'route-sheet');
    await expect(row(page, '訂機票')).toBeFocused();

    // A question on top: Esc answers that, the panel stays
    await row(page, '訂機票').click();
    await isOpen(page, 'route-sheet');
    await page.getByTestId('todo-delete').click();
    await expect(page.getByTestId('confirm-dialog')).toBeVisible();
    // While it asks, everything else is switched off — the panel too
    expect(await page.locator('#route-sheet').evaluate((sheet) => (sheet as HTMLElement).inert)).toBe(true);
    await page.keyboard.press('Escape');
    await expect(page.getByTestId('confirm-dialog')).toHaveCount(0);
    await isOpen(page, 'route-sheet');
    await expect(row(page, '訂機票')).toHaveCount(1);
    expect(await page.locator('#route-sheet').evaluate((sheet) => (sheet as HTMLElement).inert)).toBe(false);

    // A reader who has moved on to the page keeps their place when the panel closes
    const tick = page.getByRole('checkbox', { name: '換日幣' });
    await tick.focus();
    await page.keyboard.press('Escape');
    await isClosed(page, 'route-sheet');
    await expect(tick).toBeFocused();
  });

  test('E2E-DOCK-005: one panel at a time', async ({ page }) => {
    const { list } = await openTodos(page);
    const toggle = page.getByTestId('chat-toggle');

    await row(page, '訂機票').click();
    await expectBeside(page, 'route-sheet');

    await toggle.click();
    await expectBeside(page, 'assistant');
    await isClosed(page, 'route-sheet');
    await expect(details(page)).toBeHidden();
    await expect(toggle).toHaveAttribute('aria-expanded', 'true');
    // The details' address went with them
    await expect.poll(() => path(page)).toBe(list);

    await row(page, '換日幣').click();
    await expectBeside(page, 'route-sheet');
    await isClosed(page, 'assistant');
    await expect(assistant(page)).toBeHidden();
    await expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await expect(titleField(page)).toHaveValue('換日幣');

    // Its button is in reach beside the page: it opens the assistant and closes it again
    await toggle.click();
    await expectBeside(page, 'assistant');
    await toggle.click();
    await isClosed(page, 'assistant');
    await expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await expect(toggle).toBeFocused();
  });

  test('E2E-DOCK-006: a form with something typed into it is not replaced without asking', async ({ page }) => {
    const { list } = await openTodos(page);
    const question = page.getByTestId('confirm-dialog');

    await page.getByTestId('todo-add').click();
    await expectBeside(page, 'route-sheet');
    await titleField(page).fill('買 SIM 卡');

    await row(page, '訂機票').click();
    await expect(question).toBeVisible();
    await expect(question).toContainText('要放棄還沒儲存的內容嗎？');
    await expect(question).toContainText('「新增待辦」裡填的內容還沒儲存。');
    await question.getByRole('button', { name: '繼續編輯' }).click();
    await expect(question).toHaveCount(0);
    await expect(titleField(page)).toHaveValue('買 SIM 卡');
    expect(path(page)).toBe(`${list}/new`);

    await row(page, '訂機票').click();
    await question.getByRole('button', { name: '放棄' }).click();
    await expect(titleField(page)).toHaveValue('訂機票');
    await expect(question).toHaveCount(0);

    // The other panel asks the same
    await titleField(page).fill('訂機票（改）');
    await page.getByTestId('chat-toggle').click();
    await expect(question).toBeVisible();
    await question.getByRole('button', { name: '繼續編輯' }).click();
    await isClosed(page, 'assistant');
    await expect(titleField(page)).toHaveValue('訂機票（改）');

    await page.getByTestId('chat-toggle').click();
    await question.getByRole('button', { name: '放棄' }).click();
    await expectBeside(page, 'assistant');
    await isClosed(page, 'route-sheet');

    // Nothing was saved, and a form as it came is replaced without a question
    await expect(row(page, '訂機票')).toHaveCount(1);
    await expect(row(page, '買 SIM 卡')).toHaveCount(0);
    await row(page, '訂機票').click();
    await expect(titleField(page)).toHaveValue('訂機票');
    await row(page, '換日幣').click();
    await expect(titleField(page)).toHaveValue('換日幣');
    await expect(question).toHaveCount(0);
  });

  test('E2E-DOCK-007: the window crossing 1280px changes an open panel where it stands', async ({ page }) => {
    await openTodos(page);

    await row(page, '訂機票').click();
    await expectBeside(page, 'route-sheet');
    await titleField(page).fill('訂機票 來回');

    await page.setViewportSize(OVER);
    await expectOver(page, 'route-sheet');
    await expect(titleField(page)).toBeFocused();
    await expect(titleField(page)).toHaveValue('訂機票 來回');

    await page.setViewportSize(BESIDE);
    await expectBeside(page, 'route-sheet');
    await expect(titleField(page)).toBeFocused();

    // Focus that was on the page comes into the panel when the page is switched off
    await page.getByRole('checkbox', { name: '換日幣' }).focus();
    await page.setViewportSize(OVER);
    await expectOver(page, 'route-sheet');
    await expect.poll(() => focusInside(page, 'route-sheet')).toBe(true);

    await page.keyboard.press('Escape');
    await isClosed(page, 'route-sheet');
    await expect.poll(() => standing(page, 'route-sheet')).toMatchObject({ pageOff: false, scrollLocked: false });
  });

  test('E2E-DOCK-008: the address of a form opened directly', async ({ page, browser, baseURL }) => {
    const { list } = await openTodos(page);

    await page.goto(`${list}/new`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expectBeside(page, 'route-sheet');
    await expect(titleField(page)).toBeVisible();
    await page.getByTestId('route-sheet-close').click();
    await isClosed(page, 'route-sheet');
    expect(path(page)).toBe(list);

    // Without JavaScript the same: the form beside the page, the page not under it
    const plain = await browser.newContext({
      baseURL,
      viewport: BESIDE,
      javaScriptEnabled: false,
      storageState: await page.context().storageState(),
    });
    await prepareContext(plain);
    try {
      const plainPage = await plain.newPage();
      await plainPage.goto(`${list}/new`);
      await expect(plainPage.getByTestId('todo-title')).toBeVisible();
      const panel = (await plainPage.locator('#route-sheet .ui-sheet__panel').boundingBox())!;
      const main = (await plainPage.locator('main').boundingBox())!;
      expect(Math.round(main.x + main.width)).toBeLessThanOrEqual(Math.round(panel.x));
      await expect(plainPage.locator('#route-sheet .ui-sheet__scrim')).toBeHidden();
      // The list beside it is a list of links that work
      await expect(plainPage.getByTestId('todo-edit').first()).toBeVisible();
      await plainPage.getByTestId('todo-cancel').click();
      await expect(plainPage).toHaveURL(new RegExp(`${list}$`));
    } finally {
      await plain.close();
    }
  });

  test('E2E-DOCK-009: no accessibility violations beside the page and over it', async ({ page }) => {
    // axe fetches the font stylesheet itself to read its rules; the page does not
    toolMayBeRefused(/^connect-src: https:\/\/fonts\.googleapis\.com\//);
    await openTodos(page);
    const violations = async (state: string) =>
      (await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze()).violations.map((v) => `${state}: ${v.id} ${v.nodes.map((n) => n.target.join(' ')).join(', ')}`);
    const found: string[] = [];

    await row(page, '訂機票').click();
    await expectBeside(page, 'route-sheet');
    found.push(...(await violations('details beside the page')));
    await page.getByTestId('chat-toggle').click();
    await expectBeside(page, 'assistant');
    found.push(...(await violations('assistant beside the page')));

    await page.setViewportSize(OVER);
    await expectOver(page, 'assistant');
    found.push(...(await violations('assistant over the page')));
    await page.keyboard.press('Escape');
    await row(page, '訂機票').click();
    await expectOver(page, 'route-sheet');
    found.push(...(await violations('details over the page')));

    expect(found).toEqual([]);
  });
});
