import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';

/**
 * Light, dark, or as the device: the choice on 「我的」 (js/lib/theme.js), and the theme on
 * every page.
 *
 * The choice is kept in this browser (localStorage `theme`; nothing stored means "as the
 * device"). The one script in the head that is not deferred (first-paint.js) reads it
 * before the first paint; the theme is the class `dark` on <html>.
 *
 * - E2E-DARK-001: the choice changes the page at once and is kept; the keyboard works it
 * - E2E-DARK-002: the choice holds on other pages and after a reload, and the control says so
 * - E2E-DARK-003: nothing chosen: the page follows the device, also when the device changes its mind
 * - E2E-DARK-004: a choice wins over the device
 * - E2E-DARK-005: the theme is set by the head, before the bundle runs
 * - E2E-DARK-006: pages without a signed-in user follow the stored choice too
 */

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
    await page.emulateMedia({ colorScheme: 'light' });
    await openProfile(page);

    await expect(option(page, 'system')).toHaveAttribute('aria-checked', 'true');
    expect(await isDark(page)).toBe(false);
    const light = await pageColour(page);

    await option(page, 'dark').click();
    await expect(option(page, 'dark')).toHaveAttribute('aria-checked', 'true');
    expect(await isDark(page)).toBe(true);
    expect(await stored(page)).toBe('dark');
    expect(await pageColour(page)).not.toBe(light);

    await option(page, 'light').click();
    expect(await isDark(page)).toBe(false);
    expect(await stored(page)).toBe('light');
    expect(await pageColour(page)).toBe(light);

    // "As the device" stores nothing
    await option(page, 'system').click();
    expect(await isDark(page)).toBe(false);
    expect(await stored(page)).toBeNull();

    // A group of radio buttons: the arrows move the choice
    await option(page, 'system').focus();
    await page.keyboard.press('ArrowRight');
    await expect(option(page, 'light')).toBeFocused();
    expect(await stored(page)).toBe('light');
    await page.keyboard.press('ArrowRight');
    await expect(option(page, 'dark')).toHaveAttribute('aria-checked', 'true');
    expect(await isDark(page)).toBe(true);
    await page.keyboard.press('ArrowRight');
    await expect(option(page, 'system')).toHaveAttribute('aria-checked', 'true');
    expect(await stored(page)).toBeNull();
  });

  test('E2E-DARK-002: the choice holds on other pages and after a reload', async ({ page }) => {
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

  test('E2E-DARK-003: nothing chosen: the page follows the device, also when it changes', async ({ page }) => {
    await page.emulateMedia({ colorScheme: 'dark' });
    await openProfile(page);

    expect(await stored(page)).toBeNull();
    expect(await isDark(page)).toBe(true);
    await expect(option(page, 'system')).toHaveAttribute('aria-checked', 'true');

    // The device changes its mind while the page is open
    await page.emulateMedia({ colorScheme: 'light' });
    await expect.poll(() => isDark(page)).toBe(false);
    await page.emulateMedia({ colorScheme: 'dark' });
    await expect.poll(() => isDark(page)).toBe(true);

    await page.emulateMedia({ colorScheme: 'light' });
    await page.goto('/trips');
    expect(await isDark(page)).toBe(false);
  });

  test('E2E-DARK-004: a choice wins over the device', async ({ page }) => {
    await page.emulateMedia({ colorScheme: 'dark' });
    await openProfile(page);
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
    await option(page, 'dark').click();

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

    await page.evaluate(() => localStorage.removeItem('theme'));
    await page.emulateMedia({ colorScheme: 'dark' });
    await page.goto('/login');
    expect(await isDark(page)).toBe(true);
  });
});
