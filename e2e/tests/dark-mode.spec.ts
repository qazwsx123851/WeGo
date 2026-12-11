import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';

/**
 * Light, dark, or as the device: the choice on 「我的」 (js/lib/theme.js), and the theme on
 * every page.
 *
 * Light is the default: nothing stored means light, whatever the device asks for. The
 * other choices are kept in this browser (localStorage `theme`: 'dark' or 'system'). The
 * one script in the head that is not deferred (first-paint.js) reads it before the first
 * paint; the theme is the class `dark` on <html>.
 *
 * The choice is NOT offered for now (2026-12-10): its section on 「我的」 is inside a comment
 * (templates/profile/index.html), so a browser that never chose is light and has nothing to
 * choose with. Everything behind it is unchanged, and a choice stored earlier is still
 * followed. The tests that work the control (001 to 004) are skipped while CHOICE_OFFERED
 * is false; set it to true when the section comes back. 008 says what holds meanwhile.
 *
 * - E2E-DARK-001: the choice changes the page at once and is kept; the keyboard works it
 * - E2E-DARK-002: the choice holds on other pages and after a reload, and the control says so
 * - E2E-DARK-003: nothing chosen: the page is light on a dark device; "as the device" follows it, also when it changes its mind
 * - E2E-DARK-004: a choice wins over the device
 * - E2E-DARK-005: the theme is set by the head, before the bundle runs
 * - E2E-DARK-006: pages without a signed-in user follow the stored choice too, and are light without one
 * - E2E-DARK-007: the colour of the browser's own bars follows the theme that is shown
 * - E2E-DARK-008: the choice is not offered: 「我的」 has no control for it and the page is light
 */

/** Whether 「我的」 shows the choice of look (templates/profile/index.html) */
const CHOICE_OFFERED = false;
const NOT_OFFERED = 'The choice of look is not offered for now: templates/profile/index.html';

const ready = (page: Page) => expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
const isDark = (page: Page) => page.evaluate(() => document.documentElement.classList.contains('dark'));
const stored = (page: Page) => page.evaluate(() => localStorage.getItem('theme'));
const option = (page: Page, value: 'system' | 'light' | 'dark') => page.locator(`#theme-choice [data-value="${value}"]`);
const pageColour = (page: Page) => page.evaluate(() => getComputedStyle(document.body).backgroundColor);

async function openProfile(page: Page): Promise<void> {
  await authenticateTestUser(page, { email: uniqueEmail('theme'), name: '小明' });
  await page.goto('/profile');
  await ready(page);
}

test.describe('Theme', () => {
  test('E2E-DARK-001: the choice changes the page at once and is kept; the keyboard works it', async ({ page }) => {
    test.skip(!CHOICE_OFFERED, NOT_OFFERED);
    await page.emulateMedia({ colorScheme: 'light' });
    await openProfile(page);

    await expect(option(page, 'light')).toHaveAttribute('aria-checked', 'true');
    expect(await isDark(page)).toBe(false);
    expect(await stored(page)).toBeNull();
    const light = await pageColour(page);

    await option(page, 'dark').click();
    await expect(option(page, 'dark')).toHaveAttribute('aria-checked', 'true');
    expect(await isDark(page)).toBe(true);
    expect(await stored(page)).toBe('dark');
    expect(await pageColour(page)).not.toBe(light);

    // "As the device" is a choice like the others, and is kept
    await option(page, 'system').click();
    expect(await isDark(page)).toBe(false);
    expect(await stored(page)).toBe('system');

    // Light is the default: it stores nothing
    await option(page, 'light').click();
    expect(await isDark(page)).toBe(false);
    expect(await stored(page)).toBeNull();
    expect(await pageColour(page)).toBe(light);

    // A group of radio buttons: the arrows move the choice
    await option(page, 'light').focus();
    await page.keyboard.press('ArrowRight');
    await expect(option(page, 'dark')).toBeFocused();
    await expect(option(page, 'dark')).toHaveAttribute('aria-checked', 'true');
    expect(await isDark(page)).toBe(true);
    expect(await stored(page)).toBe('dark');
    await page.keyboard.press('ArrowRight');
    await expect(option(page, 'system')).toHaveAttribute('aria-checked', 'true');
    expect(await stored(page)).toBe('system');
    expect(await isDark(page)).toBe(false);
    await page.keyboard.press('ArrowRight');
    await expect(option(page, 'light')).toHaveAttribute('aria-checked', 'true');
    expect(await stored(page)).toBeNull();
  });

  test('E2E-DARK-002: the choice holds on other pages and after a reload', async ({ page }) => {
    test.skip(!CHOICE_OFFERED, NOT_OFFERED);
    await page.emulateMedia({ colorScheme: 'light' });
    await openProfile(page);
    await option(page, 'dark').click();
    expect(await isDark(page)).toBe(true);

    for (const address of ['/trips', '/expenses', '/documents']) {
      await page.goto(address);
      expect(await isDark(page), address).toBe(true);
    }

    await page.goto('/profile');
    await ready(page);
    await expect(option(page, 'dark')).toHaveAttribute('aria-checked', 'true');
    await page.reload();
    await ready(page);
    expect(await isDark(page)).toBe(true);
    await expect(option(page, 'dark')).toHaveAttribute('aria-checked', 'true');

    // After the name is saved the page's content is replaced: the control still says dark
    await page.getByTestId('profile-edit').click();
    await page.getByTestId('profile-nickname-input').fill('阿明');
    await page.getByTestId('profile-form-submit').click();
    await expect(page.getByTestId('profile-name')).toHaveText('阿明');
    await expect(option(page, 'dark')).toHaveAttribute('aria-checked', 'true');
    expect(await isDark(page)).toBe(true);
  });

  test('E2E-DARK-003: nothing chosen: light on a dark device; "as the device" follows it, also when it changes', async ({ page }) => {
    test.skip(!CHOICE_OFFERED, NOT_OFFERED);
    await page.emulateMedia({ colorScheme: 'dark' });
    await openProfile(page);

    // The default does not ask the device
    expect(await stored(page)).toBeNull();
    expect(await isDark(page)).toBe(false);
    await expect(option(page, 'light')).toHaveAttribute('aria-checked', 'true');
    await page.emulateMedia({ colorScheme: 'light' });
    await page.emulateMedia({ colorScheme: 'dark' });
    expect(await isDark(page)).toBe(false);

    await option(page, 'system').click();
    expect(await isDark(page)).toBe(true);

    // The device changes its mind while the page is open
    await page.emulateMedia({ colorScheme: 'light' });
    await expect.poll(() => isDark(page)).toBe(false);
    await page.emulateMedia({ colorScheme: 'dark' });
    await expect.poll(() => isDark(page)).toBe(true);

    // Kept: the next page follows the device too, and the control says so after a reload
    await page.goto('/trips');
    expect(await isDark(page)).toBe(true);
    await page.emulateMedia({ colorScheme: 'light' });
    await page.goto('/profile');
    await ready(page);
    expect(await isDark(page)).toBe(false);
    await expect(option(page, 'system')).toHaveAttribute('aria-checked', 'true');
  });

  test('E2E-DARK-004: a choice wins over the device', async ({ page }) => {
    test.skip(!CHOICE_OFFERED, NOT_OFFERED);
    await page.emulateMedia({ colorScheme: 'dark' });
    await openProfile(page);
    await option(page, 'light').click();
    expect(await isDark(page)).toBe(false);

    await option(page, 'system').click();
    expect(await isDark(page)).toBe(true);
    await option(page, 'light').click();
    expect(await isDark(page)).toBe(false);

    await page.reload();
    await ready(page);
    expect(await isDark(page)).toBe(false);
    await expect(option(page, 'light')).toHaveAttribute('aria-checked', 'true');

    // The device changing does not move a page that was told what to be
    await page.emulateMedia({ colorScheme: 'light' });
    await page.emulateMedia({ colorScheme: 'dark' });
    expect(await isDark(page)).toBe(false);

    await page.emulateMedia({ colorScheme: 'light' });
    await option(page, 'dark').click();
    await page.goto('/trips');
    expect(await isDark(page)).toBe(true);
  });

  test('E2E-DARK-005: the theme is set by the head, before the bundle runs', async ({ page }) => {
    await page.emulateMedia({ colorScheme: 'light' });
    await openProfile(page);
    await page.evaluate(() => localStorage.setItem('theme', 'dark'));

    // Without the bundle the page is dark all the same: no flash of the other theme
    // The bundle's address carries a hash of its content
    await page.route(/\/js\/dist\/app[^/]*\.js/, (route) => route.abort());
    await page.goto('/trips');
    await expect(page.getByTestId('trip-list-page')).toBeVisible();
    expect(await page.locator('html').getAttribute('data-app-js')).not.toBe('ready');
    expect(await isDark(page)).toBe(true);
  });

  test('E2E-DARK-006: pages without a signed-in user follow the stored choice too', async ({ page }) => {
    await page.emulateMedia({ colorScheme: 'light' });
    await page.goto('/login');
    expect(await isDark(page)).toBe(false);
    await page.evaluate(() => localStorage.setItem('theme', 'dark'));

    for (const address of ['/login', '/', '/no-such-page']) {
      await page.goto(address);
      expect(await isDark(page), address).toBe(true);
    }

    // Nothing stored: light, also on a device that asks for dark
    await page.evaluate(() => localStorage.removeItem('theme'));
    await page.emulateMedia({ colorScheme: 'dark' });
    for (const address of ['/login', '/', '/no-such-page']) {
      await page.goto(address);
      expect(await isDark(page), address).toBe(false);
    }

    await page.evaluate(() => localStorage.setItem('theme', 'system'));
    await page.goto('/login');
    expect(await isDark(page)).toBe(true);
  });

  test("E2E-DARK-007: the colour of the browser's own bars follows the theme that is shown", async ({ page }) => {
    const bars = () => page.locator('meta[name="theme-color"]');
    await page.emulateMedia({ colorScheme: 'dark' });
    await openProfile(page);

    // One value, and it is the light one: the device asking for dark changes nothing
    await expect(bars()).toHaveCount(1);
    const light = await bars().getAttribute('data-light');
    const dark = await bars().getAttribute('data-dark');
    expect(light).not.toBe(dark);
    await expect(bars()).toHaveAttribute('content', light!);

    await page.evaluate(() => localStorage.setItem('theme', 'dark'));
    await page.reload();
    await expect(bars()).toHaveAttribute('content', dark!);

    // Before the bundle runs, on the next page
    await page.route(/\/js\/dist\/app[^/]*\.js/, (route) => route.abort());
    await page.goto('/trips');
    await expect(bars()).toHaveAttribute('content', dark!);
  });

  test('E2E-DARK-008: the choice is not offered: 「我的」 has no control for it and the page is light', async ({ page }) => {
    test.skip(CHOICE_OFFERED, 'The choice is offered: tests 001 to 004 cover it');
    await page.emulateMedia({ colorScheme: 'dark' });
    await openProfile(page);

    await expect(page.getByTestId('profile-look')).toHaveCount(0);
    await expect(page.locator('#theme-choice')).toHaveCount(0);
    await expect(page.getByText('外觀')).toHaveCount(0);

    // Light, on a device that asks for dark, here and on the pages around it
    expect(await stored(page)).toBeNull();
    expect(await isDark(page)).toBe(false);
    for (const address of ['/trips', '/expenses', '/documents', '/']) {
      await page.goto(address);
      expect(await isDark(page), address).toBe(false);
    }

    // The rest of the page is as it was
    await page.goto('/profile');
    await ready(page);
    await expect(page.getByTestId('profile-edit')).toBeVisible();
    await expect(page.getByTestId('auth-logout')).toBeVisible();
  });
});
