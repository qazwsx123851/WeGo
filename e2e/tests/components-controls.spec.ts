import type { Locator, Page } from '@playwright/test';
import { addStyles, expect, test } from '../fixtures/test';

/**
 * Controls, lists and states of the rebuilt UI, on the component page /dev/ui (UI refactor
 * phase 2, batch 5). The layers, notifications and icons are in components.spec.ts.
 *
 * /dev/ui renders every fragment and custom element with the real templates and bundle, so
 * what passes here is what pages get. The page needs no login.
 *
 * Test ID mapping:
 * - E2E-UI-060: buttons come in five variants and three heights; a small one is still a 44px target
 * - E2E-UI-061: a busy button shows it in place, keeps its width, and ends with a tick or with its label
 * - E2E-UI-062: a submit button goes busy when its form is sent, not when the submission was stopped
 * - E2E-UI-063: a text field keeps its label visible, counts characters, and reports an error
 * - E2E-UI-064: switch, checkbox, radio and category chips are native controls
 * - E2E-UI-065: without JavaScript the native controls are the whole form
 * - E2E-UI-066: a segmented choice is one tab stop; arrows move the selection and the form value
 * - E2E-UI-067: tabs show the panel of the selected tab only
 * - E2E-UI-068: the indicator sits under the selected item, also after the window changes size
 * - E2E-UI-070: the amount is grouped while typing and sent as plain digits
 * - E2E-UI-071: the currency decides the sign, the decimals and the keyboard
 * - E2E-UI-072: the cursor stays behind the typed digit when a separator is added
 * - E2E-UI-073: a date range is picked with two taps on one calendar
 * - E2E-UI-074: the calendar moves by month and by keyboard
 * - E2E-UI-075: a required range that is missing stops the form and says so
 * - E2E-UI-076: a route is reordered with the move buttons, and each move is announced
 * - E2E-UI-077: a route is reordered with the arrow keys on the handle
 * - E2E-UI-078: a route is reordered by dragging the handle
 * - E2E-UI-079: a move that could not be saved is put back
 * - E2E-UI-080: split-flap cells are decoration over real text; a new value flips them
 * - E2E-UI-081: with reduced motion the cells show the value at once
 * - E2E-UI-082: a trip card is one link; the plane shows how far the trip is
 * - E2E-UI-083: rows are links; a long title is cut off instead of pushing the amount away
 * - E2E-UI-084: a todo row is a checkbox button; a settlement card gets its stamp
 * - E2E-UI-085: the budget meter says its level in words; empty, loading and error have their parts
 * - E2E-UI-086: the page header has the page's h1, a named way back and its actions
 */

async function openComponentPage(page: Page): Promise<void> {
  await page.goto('/dev/ui');
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
  // The older base style scrolls the page smoothly. A click or a measurement that follows a
  // scroll must not race that animation (WebKit under load clicks while it still runs).
  await addStyles(page, 'html { scroll-behavior: auto !important; }');
}

const box = async (locator: Locator) => {
  const rect = await locator.boundingBox();
  if (!rect) throw new Error('element has no box');
  return rect;
};

/** Puts an element in the middle of the screen, clear of the navigation bar. */
const centre = (locator: Locator) =>
  locator.evaluate((element) => element.scrollIntoView({ block: 'center', behavior: 'instant' }));

const announced = (page: Page) => page.locator('#live-region');

test.describe('Buttons', () => {
  test('E2E-UI-060: five variants, three heights; a small one is a 44px target', async ({ page }) => {
    await openComponentPage(page);

    for (const variant of ['signal', 'accent', 'plain', 'ghost', 'danger']) {
      for (const [size, height] of [['sm', 36], ['md', 44], ['lg', 52]] as const) {
        const button = page.getByTestId(`dev-btn-${variant}-${size}`);
        await expect(button, `${variant} ${size}`).toHaveCount(1);
        expect((await box(button)).height, `${variant} ${size}`).toBe(height);
      }
    }

    // The 36px button is extended to a 44px target
    const target = await page
      .getByTestId('dev-btn-accent-sm')
      .evaluate((element) => parseFloat(getComputedStyle(element, '::before').height));
    expect(target).toBeGreaterThanOrEqual(44);

    // The five variants do not look alike
    const backgrounds = await Promise.all(
      ['signal', 'accent', 'plain', 'ghost', 'danger'].map((variant) =>
        page.getByTestId(`dev-btn-${variant}-md`).evaluate((element) => getComputedStyle(element).backgroundColor)
      )
    );
    expect(new Set(backgrounds).size).toBe(5);

    // An icon-only button has a name; a link that looks like a button is a link
    await expect(page.getByTestId('dev-btn-icon-only')).toHaveAccessibleName('編輯行程名稱');
    expect((await box(page.getByTestId('dev-btn-icon-only'))).width).toBe(44);
    await expect(page.getByRole('link', { name: '建立行程' })).toHaveAttribute('data-testid', 'dev-btn-link');
    await expect(page.getByTestId('dev-btn-disabled')).toBeDisabled();
  });

  test('E2E-UI-061: a busy button keeps its width and ends with a tick or its label', async ({ page }) => {
    await openComponentPage(page);
    const button = page.getByTestId('dev-btn-busy');
    const neighbour = page.getByTestId('dev-btn-neighbour');
    await centre(button);
    const before = await box(button);
    const neighbourBefore = await box(neighbour);

    // From the keyboard (a press with the pointer does not focus a button in Safari)
    await button.focus();
    await page.keyboard.press('Enter');
    await expect(button).toHaveAttribute('data-state', 'loading');
    await expect(button).toHaveAttribute('aria-busy', 'true');
    await expect(button).toHaveAttribute('aria-disabled', 'true');
    // Nothing moved
    expect((await box(button)).width).toBe(before.width);
    expect((await box(neighbour)).x).toBe(neighbourBefore.x);
    // The label is still what assistive technology reads, and focus did not leave
    await expect(button).toHaveAccessibleName('儲存行程');
    await expect(button).toBeFocused();

    await expect(button).toHaveAttribute('data-state', 'done');
    await expect(announced(page)).toHaveText('已儲存');
    expect((await box(button)).width).toBe(before.width);

    await expect(button).not.toHaveAttribute('data-state', /.+/);
    await expect(button).not.toHaveAttribute('aria-disabled', /.+/);

    // A request that fails: straight back to the label, and the error is said in a notification
    const failing = page.getByTestId('dev-btn-busy-fail');
    await failing.click();
    await expect(failing).toHaveAttribute('data-state', 'loading');
    await expect(page.getByTestId('toast-error')).toContainText('沒有標記成功');
    await expect(failing).not.toHaveAttribute('data-state', /.+/);
  });

  test('E2E-UI-062: a submit button goes busy when its form is sent', async ({ page }) => {
    await openComponentPage(page);
    const submit = page.getByTestId('dev-btn-submit');
    await centre(submit);
    await submit.click();
    await expect(submit).toHaveAttribute('data-state', 'loading');
    // Pressing again while it is busy sends nothing more
    await submit.click({ force: true });
    await expect(submit).toHaveAttribute('data-state', 'done');
    await expect(submit).not.toHaveAttribute('data-state', /.+/);
    expect(new URL(page.url()).pathname).toBe('/dev/ui');
  });
});

test.describe('Form controls', () => {
  test('E2E-UI-063: a text field keeps its label, counts characters, reports an error', async ({ page }) => {
    await openComponentPage(page);

    // Filled and empty: the label is on screen either way, and names the input
    const title = page.getByLabel('行程名稱', { exact: true });
    await expect(title).toHaveValue('東京四天三夜自由行');
    await expect(page.locator('label[for="dev-field-title"]')).toBeVisible();
    await expect(page.locator('label[for="dev-field-empty"]')).toBeVisible();
    await expect(page.getByLabel('目的地')).toHaveAttribute('placeholder', ' ');

    // The figure follows the typing
    const count = page.locator('.ui-field', { has: title }).locator('[data-field-count]');
    await expect(count).toHaveText('9/50');
    await title.fill('京都');
    await expect(count).toHaveText('2/50');
    await expect(title).toHaveAttribute('maxlength', '50');

    // Help text is tied to its field
    await expect(page.getByLabel('目的地')).toHaveAccessibleDescription('城市或國家都可以');

    // An error: marked, described, and an alert
    const email = page.getByLabel('朋友的電子郵件');
    await expect(email).toHaveAttribute('aria-invalid', 'true');
    await expect(email).toHaveAccessibleDescription('電子郵件少了網域，例如 mei@example.com');
    await expect(page.locator('#dev-field-invalid-msg')).toHaveAttribute('role', 'alert');
    // …and not by colour alone: the border is thicker or the message is there (it is)
    await expect(page.locator('#dev-field-invalid-msg')).toBeVisible();

    // The other fields are reachable by their labels
    await expect(page.getByLabel('備註', { exact: true }).first()).toHaveJSProperty('tagName', 'TEXTAREA');
    await expect(page.getByLabel('主要幣別')).toHaveValue('JPY');
    await expect(page.getByTestId('dev-file')).toHaveAttribute('accept', 'application/pdf,image/*');
    await expect(page.getByTestId('dev-file')).toHaveAccessibleDescription('PDF、JPG、PNG，最大 10 MB');
  });

  test('E2E-UI-064: switch, checkbox, radio and chips are native controls', async ({ page }) => {
    await openComponentPage(page);

    const notify = page.getByRole('switch', { name: '到期前一天提醒我' });
    await centre(notify);
    await expect(notify).toBeChecked();
    await notify.press('Space');
    await expect(notify).not.toBeChecked();
    // The whole row is the target
    await page.locator('label[for="dev-switch"]').click();
    await expect(notify).toBeChecked();
    expect((await box(page.locator('label[for="dev-switch"]'))).height).toBeGreaterThanOrEqual(44);

    const member = page.getByRole('checkbox', { name: '大雄' });
    await expect(member).not.toBeChecked();
    await page.locator('label[for="dev-check-3"]').click();
    await expect(member).toBeChecked();
    expect((await box(page.locator('label[for="dev-check-3"]'))).height).toBeGreaterThanOrEqual(44);

    const editor = page.getByRole('radio', { name: /編輯者/ });
    const viewer = page.getByRole('radio', { name: /檢視者/ });
    await expect(editor).toBeChecked();
    await page.locator('label[for="dev-radio-viewer"]').click();
    await expect(viewer).toBeChecked();
    await expect(editor).not.toBeChecked();

    // Category chips: one of a group, with a name for the group
    const chips = page.getByRole('group', { name: '花費類別' });
    await expect(chips.getByRole('radio')).toHaveCount(5);
    await expect(chips.getByRole('radio', { name: '餐飲' })).toBeChecked();
    await chips.locator('label', { hasText: '交通' }).click();
    await expect(chips.getByRole('radio', { name: '交通' })).toBeChecked();
    await expect(chips.getByRole('radio', { name: '餐飲' })).not.toBeChecked();
    // The chosen chip is told apart by its filled dot and its border, once the change has settled
    const look = (name: string) =>
      chips.locator('label', { hasText: name }).evaluate((element) => {
        const dot = getComputedStyle(element.querySelector('.ui-chip__dot')!);
        return `${getComputedStyle(element).borderTopColor} ${dot.backgroundColor} ${dot.color}`;
      });
    await expect
      .poll(async () => {
        const [chosen, other] = await Promise.all([look('交通'), look('購物')]);
        // Same line colour family is not the point: the dot of the chosen one is filled
        return chosen.split(' rgb')[1] !== other.split(' rgb')[1];
      })
      .toBe(true);
    // 36px high, 44px to touch
    const target = await chips
      .locator('label', { hasText: '交通' })
      .evaluate((element) => parseFloat(getComputedStyle(element, '::before').height));
    expect(target).toBeGreaterThanOrEqual(44);
  });

  test.describe('without JavaScript', () => {
    test.use({ javaScriptEnabled: false });

    test('E2E-UI-065: the native controls are the whole form', async ({ page }) => {
      await page.goto('/dev/ui');

      // Date range: the two date inputs, labelled and required
      const start = page.getByTestId('dev-dates-range-start');
      const end = page.getByTestId('dev-dates-range-end');
      await expect(start).toBeVisible();
      await expect(end).toBeVisible();
      await expect(start).toHaveValue('2026-04-10');
      await expect(start).toHaveAttribute('required', /.*/);
      await expect(page.getByLabel('出發日')).toHaveAttribute('type', 'date');

      // Amount: a plain text field that carries the name and the value
      const amount = page.getByTestId('dev-amount-input');
      await expect(amount).toHaveAttribute('name', 'amount');
      await expect(amount).toHaveValue('4500');
      await expect(page.getByTestId('dev-amount-input-symbol')).toHaveText('¥');

      // Split-flap: the value is there as text
      await expect(page.getByTestId('dev-flap-days')).toHaveText('12');

      // Switch, checkbox and file are what the browser provides
      await expect(page.getByRole('switch', { name: '到期前一天提醒我' })).toBeChecked();
      await expect(page.getByTestId('dev-file')).toBeVisible();
    });
  });
});

test.describe('Segmented control and tabs', () => {
  test('E2E-UI-066: one tab stop; arrows move the selection and the form value', async ({ page }) => {
    await openComponentPage(page);
    const control = page.getByTestId('dev-seg');
    const group = control.getByRole('radiogroup', { name: '怎麼分' });
    const items = group.getByRole('radio');
    const value = control.locator('input[type="hidden"]');
    await centre(control);

    await expect(items).toHaveCount(3);
    await expect(items.nth(0)).toHaveAttribute('aria-checked', 'true');
    await expect(value).toHaveValue('EQUAL');
    // Only the selected item is in the tab order
    expect(await items.evaluateAll((all) => all.map((item) => (item as HTMLElement).tabIndex))).toEqual([0, -1, -1]);

    await items.nth(0).focus();
    await page.keyboard.press('ArrowRight');
    await expect(items.nth(1)).toBeFocused();
    await expect(items.nth(1)).toHaveAttribute('aria-checked', 'true');
    await expect(items.nth(0)).toHaveAttribute('aria-checked', 'false');
    await expect(value).toHaveValue('PERCENT');
    await expect(page.getByTestId('dev-seg-output')).toHaveText('PERCENT');

    // The ends wrap around; Home and End jump
    await page.keyboard.press('ArrowRight');
    await page.keyboard.press('ArrowRight');
    await expect(items.nth(0)).toBeFocused();
    await page.keyboard.press('ArrowLeft');
    await expect(items.nth(2)).toBeFocused();
    await expect(value).toHaveValue('EXACT');
    await page.keyboard.press('Home');
    await expect(items.nth(0)).toHaveAttribute('aria-checked', 'true');
    await page.keyboard.press('End');
    await expect(items.nth(2)).toHaveAttribute('aria-checked', 'true');

    // A press selects too
    await items.nth(1).click();
    await expect(value).toHaveValue('PERCENT');
    await expect(page.getByTestId('dev-seg-output')).toHaveText('PERCENT');
    expect(await items.evaluateAll((all) => all.map((item) => (item as HTMLElement).tabIndex))).toEqual([-1, 0, -1]);
  });

  test('E2E-UI-067: tabs show the panel of the selected tab only', async ({ page }) => {
    await openComponentPage(page);
    const tabs = page.getByTestId('dev-tabs').getByRole('tablist', { name: '待辦的狀態' }).getByRole('tab');
    await centre(page.getByTestId('dev-tabs'));

    await expect(tabs).toHaveCount(4);
    await expect(tabs.nth(0)).toHaveAttribute('aria-selected', 'true');
    await expect(page.getByTestId('dev-tab-panel-all')).toBeVisible();
    await expect(page.getByTestId('dev-tab-panel-open')).toBeHidden();

    await tabs.nth(2).click();
    await expect(tabs.nth(2)).toHaveAttribute('aria-selected', 'true');
    await expect(tabs.nth(0)).toHaveAttribute('aria-selected', 'false');
    await expect(page.getByTestId('dev-tab-panel-doing')).toBeVisible();
    await expect(page.getByTestId('dev-tab-panel-all')).toBeHidden();
    // The panel is named by its tab
    await expect(page.getByRole('tabpanel', { name: '進行中' })).toBeVisible();

    await tabs.nth(2).focus();
    await page.keyboard.press('ArrowRight');
    await expect(tabs.nth(3)).toBeFocused();
    await expect(page.getByTestId('dev-tab-panel-done')).toBeVisible();
    await expect(page.getByTestId('dev-tab-panel-doing')).toBeHidden();
  });

  test('E2E-UI-068: the indicator sits under the selected item, also after a resize', async ({ page }) => {
    await openComponentPage(page);
    const control = page.getByTestId('dev-seg');
    const items = control.getByRole('radio');
    const thumb = control.locator('.ui-seg__thumb');
    await centre(control);

    const under = async (index: number) => {
      await expect
        .poll(async () => {
          const [item, mark] = await Promise.all([box(items.nth(index)), box(thumb)]);
          return Math.abs(item.x - mark.x) + Math.abs(item.width - mark.width);
        })
        .toBeLessThan(2);
    };

    await under(0);
    await items.nth(2).click();
    await under(2);

    const size = page.viewportSize()!;
    await page.setViewportSize({ width: size.width - 40, height: size.height });
    await under(2);
  });
});

test.describe('Amount', () => {
  test('E2E-UI-070: grouped while typing, sent as plain digits', async ({ page }) => {
    await openComponentPage(page);
    const input = page.getByTestId('dev-amount-input');
    const form = page.locator('form', { has: input });
    const sent = () => form.evaluate((element) => Object.fromEntries(new FormData(element as HTMLFormElement)));
    await centre(input);

    // What the server wrote is grouped; the form still sends the digits
    await expect(input).toHaveValue('4,500');
    await expect(page.getByRole('textbox', { name: '金額', exact: true })).toHaveAttribute('data-testid', 'dev-amount-input');
    expect(await sent()).toEqual({ amount: '4500', currency: 'JPY' });
    // The visible field is not the one that is sent
    await expect(input).not.toHaveAttribute('name', /.+/);

    await input.fill('');
    await input.pressSequentially('1234567');
    await expect(input).toHaveValue('1,234,567');
    expect(await sent()).toEqual({ amount: '1234567', currency: 'JPY' });
    await expect(page.getByTestId('dev-amount-output')).toHaveText('1234567 JPY');

    // Letters are dropped; yen has no decimals, so a dot and what follows are dropped too
    await input.fill('');
    await input.pressSequentially('12a3.75');
    await expect(input).toHaveValue('12,375');

    await input.fill('');
    expect(await sent()).toEqual({ amount: '', currency: 'JPY' });
  });

  test('E2E-UI-071: the currency decides the sign, the decimals and the keyboard', async ({ page }) => {
    await openComponentPage(page);
    const input = page.getByTestId('dev-amount-input');
    const symbol = page.getByTestId('dev-amount-input-symbol');
    const currency = page.getByTestId('dev-amount-currency').getByRole('radio');
    const form = page.locator('form', { has: input });
    const sent = () => form.evaluate((element) => Object.fromEntries(new FormData(element as HTMLFormElement)));
    await centre(input);

    await expect(symbol).toHaveText('¥');
    await expect(input).toHaveAttribute('inputmode', 'numeric');

    await currency.filter({ hasText: 'USD' }).click();
    await expect(symbol).toHaveText('$');
    await expect(input).toHaveAttribute('inputmode', 'decimal');
    await expect(input).toHaveValue('4,500.00');
    expect(await sent()).toEqual({ amount: '4500.00', currency: 'USD' });
    await expect(page.getByTestId('dev-amount-output')).toHaveText('4500.00 USD');

    // Decimals are kept as typed and filled up when the field is left
    await input.fill('');
    await input.pressSequentially('12.5');
    await expect(input).toHaveValue('12.5');
    await input.blur();
    await expect(input).toHaveValue('12.50');
    expect((await sent()).amount).toBe('12.50');

    // Back to a currency without decimals: rounded, not cut
    await currency.filter({ hasText: 'TWD' }).click();
    await expect(symbol).toHaveText('NT$');
    await expect(input).toHaveValue('13');
    expect(await sent()).toEqual({ amount: '13', currency: 'TWD' });
  });

  test('E2E-UI-072: the cursor stays behind the typed digit', async ({ page }) => {
    await openComponentPage(page);
    const input = page.getByTestId('dev-amount-input');
    await centre(input);
    await input.fill('');
    await input.pressSequentially('12345');
    await expect(input).toHaveValue('12,345');

    // Put the cursor after the first digit and type one more: 1|2,345 → 19|2,345
    await input.evaluate((element) => (element as HTMLInputElement).setSelectionRange(1, 1));
    await page.keyboard.type('9');
    await expect(input).toHaveValue('192,345');
    expect(await input.evaluate((element) => (element as HTMLInputElement).selectionStart)).toBe(2);
  });
});

test.describe('Date range', () => {
  const day = (page: Page, number: number) =>
    page.getByTestId('dev-dates-range-calendar').locator('calendar-month button', { hasText: new RegExp(`^${number}$`) });

  test('E2E-UI-073: picked with two taps on one calendar', async ({ page }) => {
    await openComponentPage(page);
    const range = page.getByTestId('dev-dates-range');
    const calendar = page.getByTestId('dev-dates-range-calendar');
    const summary = range.locator('[data-date-summary]');
    await centre(calendar);

    // The calendar stands in for the two inputs, which stay in the form
    await expect(calendar).toBeVisible();
    await expect(page.getByTestId('dev-dates-range-start')).toBeHidden();
    await expect(page.getByTestId('dev-dates-range-start')).toHaveAttribute('type', 'hidden');
    await expect(page.getByTestId('dev-dates-range-start')).toHaveAttribute('name', 'startDate');
    await expect(page.getByTestId('dev-dates-range-start')).toHaveValue('2026-04-10');
    await expect(page.getByTestId('dev-dates-range-end')).toHaveValue('2026-04-13');
    await expect(calendar.locator('[slot="heading"]')).toHaveText('2026年4月');
    await expect(summary).toHaveText('04/10 – 04/13　4 天 3 夜');
    // Sunday first, as calendars in Taiwan are printed
    await expect(calendar.locator('calendar-month th').first()).toContainText('日');

    await day(page, 20).click();
    await expect(summary).toContainText('04/20 出發');
    await day(page, 22).click();
    await expect(page.getByTestId('dev-dates-range-start')).toHaveValue('2026-04-20');
    await expect(page.getByTestId('dev-dates-range-end')).toHaveValue('2026-04-22');
    await expect(summary).toHaveText('04/20 – 04/22　3 天 2 夜');
    await expect(page.getByTestId('dev-dates-output')).toHaveText('2026-04-20 → 2026-04-22');

    // The same day twice is a day trip
    await day(page, 25).click();
    await day(page, 25).click();
    await expect(summary).toHaveText('04/25　當天來回');
    await expect(page.getByTestId('dev-dates-range-end')).toHaveValue('2026-04-25');

    // A script can set the range; the calendar follows
    await range.evaluate((element) => {
      (element as HTMLElement & { value: unknown }).value = { start: '2026-12-30', end: '2027-01-02' };
    });
    await expect(calendar.locator('[slot="heading"]')).toHaveText('2026年12月');
    await expect(summary).toContainText('4 天 3 夜');

    // Resetting the form goes back to what the page arrived with
    await range.evaluate((element) => element.closest('form')!.reset());
    await expect(summary).toHaveText('04/10 – 04/13　4 天 3 夜');
    await expect(page.getByTestId('dev-dates-range-start')).toHaveValue('2026-04-10');
    await expect(calendar.locator('[slot="heading"]')).toHaveText('2026年4月');
  });

  test('E2E-UI-074: moves by month and by keyboard', async ({ page }) => {
    await openComponentPage(page);
    const calendar = page.getByTestId('dev-dates-range-calendar');
    const heading = calendar.locator('[slot="heading"]');
    await centre(calendar);

    const next = calendar.getByRole('button', { name: '下個月' });
    const previous = calendar.getByRole('button', { name: '上個月' });
    expect((await box(next)).width).toBeGreaterThanOrEqual(44);
    await next.click();
    await expect(heading).toHaveText('2026年5月');
    await previous.click();
    await previous.click();
    await expect(heading).toHaveText('2026年3月');
    await next.click();
    await expect(heading).toHaveText('2026年4月');

    // One day is in the tab order: the first day of the range. Arrow keys move from there.
    const entry = calendar.locator('calendar-month button[tabindex="0"]');
    await expect(entry).toHaveCount(1);
    await expect(entry).toHaveText('10');
    await entry.focus();
    await page.keyboard.press('ArrowRight');
    await expect(day(page, 11)).toBeFocused();
    await page.keyboard.press('ArrowDown');
    await expect(day(page, 18)).toBeFocused();

    // PageDown and PageUp change the month and keep the day
    await page.keyboard.press('PageDown');
    await expect(heading).toHaveText('2026年5月');
    await expect(day(page, 18)).toBeFocused();
    await page.keyboard.press('PageUp');
    await expect(heading).toHaveText('2026年4月');
    await expect(day(page, 18)).toBeFocused();

    // Enter picks the focused day. (The calendar moves focus a moment after each key:
    // wait for it, as a person's eyes do.)
    await page.keyboard.press('Enter');
    await page.keyboard.press('ArrowRight');
    await expect(day(page, 19)).toBeFocused();
    await page.keyboard.press('ArrowRight');
    await expect(day(page, 20)).toBeFocused();
    await page.keyboard.press('Enter');
    await expect(page.getByTestId('dev-dates-range-start')).toHaveValue('2026-04-18');
    await expect(page.getByTestId('dev-dates-range-end')).toHaveValue('2026-04-20');
  });

  test('E2E-UI-075: a required range that is missing stops the form and says so', async ({ page }) => {
    await openComponentPage(page);
    const range = page.getByTestId('dev-dates-range');
    const submit = page.getByTestId('dev-dates-submit');
    const error = page.getByTestId('dev-dates-range-error');
    await centre(submit);

    await range.evaluate((element) => {
      (element as HTMLElement & { value: unknown }).value = null;
    });
    await expect(range.locator('[data-date-summary]')).toHaveText('選出發日，再選回程日。');

    await submit.click();
    await expect(error).toHaveText('請在月曆上選出發日與回程日。');
    await expect(range).toHaveAttribute('data-invalid', /.*/);
    // Not sent: the button did not go busy
    await page.waitForTimeout(150);
    await expect(submit).not.toHaveAttribute('data-state', /.+/);

    // Picking a range clears the error, and the form goes through
    await day(page, 10).click();
    await day(page, 12).click();
    await expect(error).toHaveText('');
    await expect(range).not.toHaveAttribute('data-invalid', /.*/);
    await submit.click();
    await expect(submit).toHaveAttribute('data-state', /loading|done/);
  });
});

test.describe('Sortable route', () => {
  const order = (page: Page) =>
    page.getByTestId('dev-sortable').evaluate((element) => (element as HTMLElement & { order: string[] }).order);
  const stop = (page: Page, id: string) => page.getByTestId(`dev-stop-${id}`);
  const handle = (page: Page, id: string) => stop(page, id).locator('[data-sortable-handle]');

  test('E2E-UI-076: reordered with the move buttons; each move is announced', async ({ page }) => {
    await openComponentPage(page);
    await centre(stop(page, 'daikokuya'));
    expect(await order(page)).toEqual(['narita', 'sensoji', 'daikokuya', 'ueno', 'ameyoko']);

    const grip = handle(page, 'sensoji');
    const up = stop(page, 'sensoji').locator('[data-sortable-up]');
    const down = stop(page, 'sensoji').locator('[data-sortable-down]');
    await expect(grip).toHaveAccessibleName('調整順序：淺草寺・雷門');
    await expect(grip).toHaveAttribute('aria-pressed', 'false');
    await expect(down).toBeHidden();
    expect((await box(grip)).width).toBeGreaterThanOrEqual(44);

    // A tap on the handle shows the buttons of this stop only
    await grip.click();
    await expect(grip).toHaveAttribute('aria-pressed', 'true');
    await expect(up).toBeVisible();
    await expect(down).toHaveAccessibleName('下移：淺草寺・雷門');
    expect((await box(down)).width).toBeGreaterThanOrEqual(44);
    await expect(stop(page, 'ueno').locator('[data-sortable-down]')).toBeHidden();

    await down.click();
    expect(await order(page)).toEqual(['narita', 'daikokuya', 'sensoji', 'ueno', 'ameyoko']);
    await expect(announced(page)).toHaveText('淺草寺・雷門，移到第 3 站，共 5 站');
    await expect(page.getByTestId('dev-sortable-output')).toHaveText('narita, daikokuya, sensoji, ueno, ameyoko');
    await expect(down).toBeFocused();

    // To the end: the button that cannot be used any more hands focus to the other
    await down.click();
    await down.click();
    expect(await order(page)).toEqual(['narita', 'daikokuya', 'ueno', 'ameyoko', 'sensoji']);
    await expect(down).toBeDisabled();
    await expect(up).toBeFocused();
    await expect(announced(page)).toHaveText('淺草寺・雷門，移到第 5 站，共 5 站');

    // Another handle takes the buttons over; the same handle again puts them away
    await handle(page, 'narita').click();
    await expect(up).toBeHidden();
    await expect(stop(page, 'narita').locator('[data-sortable-up]')).toBeDisabled();
    await handle(page, 'narita').click();
    await expect(handle(page, 'narita')).toHaveAttribute('aria-pressed', 'false');
    await expect(stop(page, 'narita').locator('[data-sortable-down]')).toBeHidden();
  });

  test('E2E-UI-077: reordered with the arrow keys on the handle', async ({ page }) => {
    await openComponentPage(page);
    await centre(stop(page, 'daikokuya'));
    const grip = handle(page, 'ueno');

    await grip.focus();
    await page.keyboard.press('ArrowUp');
    expect(await order(page)).toEqual(['narita', 'sensoji', 'ueno', 'daikokuya', 'ameyoko']);
    await expect(grip).toBeFocused();
    await expect(announced(page)).toHaveText('上野公園，移到第 3 站，共 5 站');

    await page.keyboard.press('ArrowDown');
    await page.keyboard.press('ArrowDown');
    expect(await order(page)).toEqual(['narita', 'sensoji', 'daikokuya', 'ameyoko', 'ueno']);
    // At the end nothing more happens
    await page.keyboard.press('ArrowDown');
    expect(await order(page)).toEqual(['narita', 'sensoji', 'daikokuya', 'ameyoko', 'ueno']);
    await expect(grip).toBeFocused();

    // Enter shows the move buttons; Esc puts them away and keeps focus on the handle
    await page.keyboard.press('Enter');
    await expect(grip).toHaveAttribute('aria-pressed', 'true');
    await page.keyboard.press('Escape');
    await expect(grip).toHaveAttribute('aria-pressed', 'false');
    await expect(grip).toBeFocused();
  });

  test('E2E-UI-078: reordered by dragging the handle', async ({ page }) => {
    await openComponentPage(page);
    await centre(stop(page, 'daikokuya'));

    const from = await box(handle(page, 'narita'));
    const target = await box(stop(page, 'daikokuya').locator('.ui-stop__card'));
    const startX = from.x + from.width / 2;
    const startY = from.y + from.height / 2;
    const endY = target.y + target.height * 0.8;

    await page.mouse.move(startX, startY);
    await page.mouse.down();
    for (let step = 1; step <= 12; step++) {
      await page.mouse.move(startX, startY + ((endY - startY) * step) / 12);
      await page.waitForTimeout(30);
    }
    await expect(page.getByTestId('dev-sortable')).toHaveAttribute('data-sorting', /.*/);
    await page.mouse.up();

    await expect(page.getByTestId('dev-sortable')).not.toHaveAttribute('data-sorting', /.*/);
    const after = await order(page);
    expect(after.indexOf('narita')).toBeGreaterThanOrEqual(1);
    expect(after[0]).toBe('sensoji');
    await expect(announced(page)).toHaveText(/^成田機場抵達，移到第 [23] 站，共 5 站$/);
    await expect(page.getByTestId('dev-sortable-output')).toHaveText(after.join(', '));
    // The release is not a tap: the move buttons stay away
    await expect(handle(page, 'narita')).toHaveAttribute('aria-pressed', 'false');
    // First and last are worked out again
    await expect(stop(page, 'sensoji').locator('[data-sortable-up]')).toBeDisabled();
    await expect(stop(page, 'narita').locator('[data-sortable-up]')).toBeEnabled();
  });

  test('E2E-UI-079: a move that could not be saved is put back', async ({ page }) => {
    await openComponentPage(page);
    await centre(stop(page, 'daikokuya'));
    await page.locator('label[for="dev-sortable-fail"]').click();
    await expect(page.getByTestId('dev-sortable-fail')).toBeChecked();

    await handle(page, 'sensoji').focus();
    await page.keyboard.press('ArrowDown');
    expect(await order(page)).toEqual(['narita', 'daikokuya', 'sensoji', 'ueno', 'ameyoko']);

    await expect(page.getByTestId('toast-error')).toContainText('順序沒有存到');
    expect(await order(page)).toEqual(['narita', 'sensoji', 'daikokuya', 'ueno', 'ameyoko']);
    await expect(page.getByTestId('dev-sortable-output')).toHaveText('narita, sensoji, daikokuya, ueno, ameyoko');
    await expect(stop(page, 'narita').locator('[data-sortable-up]')).toBeDisabled();
  });
});

test.describe('Split-flap', () => {
  const cells = (flap: Locator) =>
    flap.locator('.ui-flap').evaluateAll((all) => all.map((cell) => (cell as HTMLElement).dataset.c).join(''));

  test('E2E-UI-080: decoration over real text; a new value flips the cells', async ({ page }) => {
    await openComponentPage(page);
    const days = page.getByTestId('dev-flap-days');
    await centre(days);

    // Read as text; the cells are hidden from assistive technology
    await expect(days.locator('.sr-only')).toHaveText('12');
    await expect(days.locator('.ui-flaps')).toHaveAttribute('aria-hidden', 'true');
    await expect(days.locator('.ui-flap')).toHaveCount(2);
    expect(await cells(days)).toBe('12');
    // Light characters on the dark board
    const [ink, board] = await days.evaluate((element) => [
      getComputedStyle(element).color,
      getComputedStyle(element.closest('.ui-board')!).backgroundColor,
    ]);
    expect(ink).not.toBe(board);

    await page.getByTestId('dev-flap-minus').click();
    await expect(days.locator('.sr-only')).toHaveText('11');
    await expect.poll(() => cells(days)).toBe('11');

    // A value of another length: the row is built again
    await days.evaluate((element) => element.setAttribute('value', '9'));
    await expect(days.locator('.ui-flap')).toHaveCount(1);
    await expect(days.locator('.sr-only')).toHaveText('9');

    // Replay ends on the value
    await page.getByTestId('dev-flap-reset').click();
    await page.getByTestId('dev-flap-replay').click();
    await expect.poll(() => cells(days), { timeout: 8000 }).toBe('12');
    await expect(days.locator('.sr-only')).toHaveText('12');
  });

  test('E2E-UI-081: with reduced motion the cells show the value at once', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await openComponentPage(page);
    const days = page.getByTestId('dev-flap-days');
    await centre(days);

    await page.getByTestId('dev-flap-minus').click();
    expect(await cells(days)).toBe('11');
    await page.getByTestId('dev-flap-replay').click();
    expect(await cells(days)).toBe('11');
    expect(await days.locator('.ui-flap [style*="transform"]').count()).toBe(0);
  });

  test('E2E-UI-081b: a middle dot in the value is the lamp; the mark and the name', async ({ page }) => {
    await openComponentPage(page);
    const flap = page.getByTestId('dev-brand-flap');
    await centre(flap);

    expect(await cells(flap)).toBe('PLAN·PIN');
    // The lamp is drawn on the halves of its cell; it is not a character of the face
    const lamp = flap.locator('.ui-flap[data-c="·"]');
    await expect(lamp.locator('i[data-lamp]')).toHaveCount(4);
    await expect(flap.locator('i[data-lamp]')).toHaveCount(4);
    const face = lamp.locator('.ui-flap__top > i');
    expect(await face.evaluate((el) => getComputedStyle(el).backgroundImage)).toContain('radial-gradient');
    // A cell that turns from the lamp to a letter loses it
    await flap.evaluate((el) => el.setAttribute('value', 'PLANNPIN'));
    await expect.poll(() => cells(flap), { timeout: 8000 }).toBe('PLANNPIN');
    await expect(flap.locator('.ui-flap__top > i[data-lamp], .ui-flap__bottom > i[data-lamp]')).toHaveCount(0);

    // The mark: decoration beside the name, the same drawing at every size
    const lockup = page.getByTestId('dev-brand-lockup');
    await expect(lockup).toHaveText('Plan Pin');
    await expect(lockup.locator('svg.ui-mark')).toHaveAttribute('aria-hidden', 'true');
    await expect(page.getByTestId('dev-brand-marks').locator('svg.ui-mark')).toHaveCount(4);
    // The words for a screen reader are beside the cells, which are hidden from it
    await expect(page.getByTestId('dev-brand-board').locator('p > .sr-only')).toHaveText('Plan Pin');
  });
});

test.describe('Cards, rows and states', () => {
  test('E2E-UI-082: a trip card is one link; the plane shows how far the trip is', async ({ page }) => {
    await openComponentPage(page);
    const upcoming = page.getByTestId('dev-pass-upcoming');
    await centre(upcoming);

    // Named by what it shows, title first; the airport codes are decoration
    const link = page.getByRole('link', { name: /^東京四天三夜自由行/ });
    await expect(link).toHaveAttribute('data-testid', 'dev-pass-upcoming');
    await expect(link).toHaveAccessibleName(/04\/10 – 04\/13.*4 天 3 夜.*台北到東京.*成員：小明、小美、大雄.*還有 12 天/);
    await expect(upcoming).not.toHaveAttribute('aria-label', /.*/);
    await expect(upcoming.locator('.ui-pass__route')).toHaveAttribute('aria-hidden', 'true');
    // Nothing else to press inside the card
    await expect(upcoming.locator('a, button')).toHaveCount(0);
    await expect(upcoming.getByRole('img', { name: '成員：小明、小美、大雄' })).toBeVisible();
    // Five members: three faces and the rest as a number
    const ended = page.getByTestId('dev-pass-ended');
    await expect(ended.locator('.ui-avatar')).toHaveCount(3);
    await expect(ended.locator('.ui-avatars__more')).toHaveText('+2');

    // The plane: at the start, on the way, arrived
    const along = async (card: Locator) => {
      const [track, plane] = await Promise.all([
        box(card.locator('.ui-pass__track')),
        box(card.locator('.ui-pass__plane .ui-icon')),
      ]);
      return (plane.x + plane.width / 2 - track.x) / track.width;
    };
    await page.mouse.move(0, 0);
    await expect.poll(() => along(upcoming)).toBeLessThan(0.25);
    const middle = await along(page.getByTestId('dev-pass-ongoing'));
    expect(middle).toBeGreaterThan(0.35);
    expect(middle).toBeLessThan(0.65);
    expect(await along(ended)).toBeGreaterThan(0.75);

    // The card never makes the page wider
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);

    // Tags and avatars
    await expect(page.getByTestId('dev-tags').locator('.ui-tag')).toHaveCount(7);
  });

  test('E2E-UI-083: rows are links; a long title is cut off', async ({ page }) => {
    await openComponentPage(page);
    const row = page.getByTestId('dev-expense-2');
    await centre(row);

    await expect(row).toHaveJSProperty('tagName', 'A');
    await expect(row).toContainText('淺草寺周邊午餐');
    await expect(row.locator('.ui-row__amount')).toHaveText('¥4,500');
    expect((await box(row)).height).toBeGreaterThanOrEqual(56);

    // Amounts line up on the right edge, whatever the title's length
    const rights = await Promise.all(
      ['dev-expense-1', 'dev-expense-2', 'dev-expense-3'].map(async (id) => {
        const amount = await box(page.getByTestId(id).locator('.ui-row__amount'));
        return Math.round(amount.x + amount.width);
      })
    );
    expect(new Set(rights).size).toBe(1);
    // …and stay inside the row
    const rowBox = await box(row);
    expect(rights[0]).toBeLessThanOrEqual(Math.round(rowBox.x + rowBox.width));

    await expect(page.getByTestId('dev-doc-1')).toContainText('PDF');
    await expect(page.getByRole('list', { name: '文件' }).getByRole('link')).toHaveCount(2);

    // A stop of the route: the way to the next one, and what is only an estimate
    await expect(page.getByTestId('dev-stop-sensoji').locator('.ui-stop__leg')).toContainText('步行 5 分，400 m');
    await expect(page.getByTestId('dev-stop-daikokuya').locator('.ui-stop__leg .ui-tag')).toHaveText('估算');
    await expect(page.getByTestId('dev-stop-ameyoko').locator('.ui-stop__leg')).toHaveText('');
    await expect(page.getByRole('list', { name: '第 1 天的路線' }).getByRole('listitem')).toHaveCount(5);
  });

  test('E2E-UI-084: a todo row is a checkbox button; a settlement card gets its stamp', async ({ page }) => {
    await openComponentPage(page);
    const todo = page.getByTestId('dev-todo-1');
    const check = todo.getByRole('checkbox', { name: '預訂晴空塔門票' });
    await centre(todo);

    await expect(check).toHaveAttribute('aria-checked', 'false');
    expect((await box(check)).width).toBeGreaterThanOrEqual(44);
    expect((await box(check)).height).toBeGreaterThanOrEqual(44);
    await check.click();
    await expect(check).toHaveAttribute('aria-checked', 'true');
    await expect(todo).toHaveAttribute('data-done', /.*/);
    // Struck through: the line is drawn across the title (it grows from the left)
    await expect
      .poll(() => todo.locator('.ui-todo__title').evaluate((element) => getComputedStyle(element).backgroundSize))
      .toMatch(/^100% /);
    await check.press('Space');
    await expect(check).toHaveAttribute('aria-checked', 'false');
    // Overdue is said in words, not only in red
    await expect(page.getByTestId('dev-todo-2')).toContainText('過期 04/02');

    const card = page.getByTestId('dev-settle-1');
    const stamp = card.locator('.ui-settle__stamp');
    await centre(card);
    await expect(card).toContainText('小美');
    await expect(card.locator('.ui-settle__amount')).toHaveText('¥12,400');
    await expect(stamp).toHaveCSS('opacity', '0');
    await card.getByRole('button', { name: '標記已付' }).click();
    await expect(card).toHaveAttribute('data-paid', /.*/);
    await expect(stamp).toHaveCSS('opacity', '1');
    await expect(announced(page)).toHaveText('已標記為已付');
    // The direction is in the text for those who do not see the arrow
    await expect(card.locator('.ui-settle__flow .sr-only')).toHaveText('已付給');
    await card.getByRole('button', { name: '復原' }).click();
    await expect(stamp).toHaveCSS('opacity', '0');
  });

  test('E2E-UI-085: the meter says its level in words; empty, loading and error have their parts', async ({ page }) => {
    await openComponentPage(page);
    const meter = page.getByTestId('dev-meter');
    const bar = meter.getByRole('progressbar', { name: '個人預算使用比例' });
    await centre(meter);

    await expect(bar).toHaveAttribute('aria-valuenow', '62');
    await expect(meter.locator('.ui-meter__msg')).toHaveText('已用 ¥49,600，還剩 ¥30,400。');
    const normal = await bar.locator('i').evaluate((element) => getComputedStyle(element).backgroundColor);

    await page.getByTestId('dev-meter-level').getByRole('radio', { name: '超支' }).click();
    await expect(bar).toHaveAttribute('data-level', 'over');
    await expect(bar).toHaveAttribute('aria-valuenow', '100');
    await expect(meter.locator('.ui-meter__msg')).toHaveText('已用 ¥89,600，超出預算 ¥9,600。');
    await expect(bar).toHaveAttribute('aria-valuetext', '已用 ¥89,600，超出預算 ¥9,600。');
    await expect
      .poll(() => bar.locator('i').evaluate((element) => getComputedStyle(element).backgroundColor))
      .not.toBe(normal);
    // The bar never grows past its track
    const [track, fill] = await Promise.all([box(bar), box(bar.locator('i'))]);
    expect(fill.x + fill.width).toBeLessThanOrEqual(track.x + track.width + 1);

    await expect(page.getByTestId('dev-summary')).toContainText('¥149,400');
    await expect(page.getByTestId('dev-summary').locator('dt')).toHaveCount(3);

    // Empty: what is missing, what to do, and the button that does it
    const empty = page.getByTestId('dev-states').getByTestId('empty-state');
    await centre(empty);
    await expect(empty).toContainText('這天還沒排景點');
    await expect(empty.getByRole('button', { name: '加第一站' })).toBeVisible();
    await expect(empty.locator('svg').first()).toHaveAttribute('aria-hidden', 'true');

    // Loading: shapes, hidden from assistive technology, inside a busy region
    const skeleton = page.getByTestId('dev-states').getByTestId('skeleton');
    await expect(skeleton).toHaveAttribute('aria-hidden', 'true');
    await expect(skeleton.locator('i')).toHaveCount(3);
    await expect(page.locator('[aria-busy="true"]', { has: page.getByTestId('skeleton') })).toHaveCount(1);

    // Error: says which part, and offers to try again
    const error = page.getByRole('group', { name: '花費沒有載入' });
    await expect(error).toContainText('你記的帳都還在');
    await error.getByRole('button', { name: '再試一次' }).click();
    await expect(page.getByTestId('toast-info')).toContainText('再試了一次');
  });

  test('E2E-UI-086: the page header has the h1, a named way back and its actions', async ({ page }) => {
    await openComponentPage(page);
    const headers = page.getByTestId('dev-page-header').getByTestId('page-header');
    await centre(headers.first());
    await expect(headers).toHaveCount(2);

    const inner = headers.nth(0);
    await expect(inner.getByRole('heading', { level: 1, name: '花費' })).toBeVisible();
    await expect(inner).toContainText('東京四天三夜自由行');
    const back = inner.getByRole('link', { name: '返回行程總覽' });
    await expect(back).toHaveAttribute('data-testid', 'page-header-back');
    expect((await box(back)).width).toBeGreaterThanOrEqual(44);
    await expect(inner.getByRole('link', { name: '記一筆' })).toBeVisible();

    // A top-level page: no way back
    const root = headers.nth(1);
    await expect(root.getByRole('heading', { level: 1, name: '我的行程' })).toBeVisible();
    await expect(root.getByTestId('page-header-back')).toHaveCount(0);
    await expect(root.getByRole('img', { name: /成員/ })).toBeVisible();

    // A long title is cut off, the action keeps its place
    await inner.getByTestId('page-title').evaluate((element) => {
      element.textContent = '東京四天三夜自由行與大阪京都奈良神戶七日行程的全部花費總覽';
    });
    const [headerBox, action] = await Promise.all([box(inner), box(inner.getByRole('link', { name: '記一筆' }))]);
    expect(action.x + action.width).toBeLessThanOrEqual(headerBox.x + headerBox.width);
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
  });
});
