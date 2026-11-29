import type { Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
import { createTripThroughApi } from '../fixtures/test-setup';

/**
 * 「我的」: who is signed in, changing the name, signing out. The choice of light or dark
 * on the same page is dark-mode.spec.ts.
 *
 * The name is changed in a sheet with an address, /profile/edit (how such a sheet behaves
 * in general is sheet-route.spec.ts). Every message of the form is checked on the server
 * (ProfileControllerTest).
 *
 * - E2E-PROFILE-001: the page says who is signed in and counts what they have made
 * - E2E-PROFILE-002: the name is changed in the sheet; the page follows without loading again, and so do other pages
 * - E2E-PROFILE-003: a blank name and one that is too long are refused at the field; nothing changes
 * - E2E-PROFILE-004: the sheet's address: opened directly, closed with Esc, the back button
 * - E2E-PROFILE-005: without JavaScript: the form is the page with its sheet open; saving and signing out redirect
 * - E2E-PROFILE-006: signing out ends the session
 * - E2E-PROFILE-007: on a phone nothing scrolls sideways and what can be pressed is large enough
 */

const ready = (page: Page) => expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
const sheet = (page: Page) => page.getByTestId('route-sheet').getByRole('dialog');
const field = (page: Page) => page.getByTestId('profile-nickname-input');
const fieldMessage = (page: Page) => page.locator('#profile-nickname-msg');
const shownName = (page: Page) => page.getByTestId('profile-name');
const success = (page: Page) => page.locator('[data-testid="toast-region"] [data-testid="toast-success"]');
const path = (page: Page) => new URL(page.url()).pathname;

/** A user of this test's own: a changed name then belongs to this test alone. */
async function signIn(page: Page, name = '小明'): Promise<string> {
  const email = uniqueEmail('profile');
  await authenticateTestUser(page, { email, name });
  await page.goto('/profile');
  await ready(page);
  return email;
}

async function openEditor(page: Page): Promise<void> {
  await page.getByTestId('profile-edit').click();
  await expect(sheet(page)).toBeVisible();
  await expect(page.getByTestId('profile-form')).toBeVisible();
}

test.describe('Profile', () => {
  test('E2E-PROFILE-001: the page says who is signed in and counts what they have made', async ({ page }) => {
    const email = await signIn(page);
    await createTripThroughApi(page, { title: '東京四天', startOffset: 3, endOffset: 6 });
    await page.reload();

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('我的');
    await expect(page.getByTestId('nav-global-profile')).toHaveAttribute('aria-current', 'page');
    await expect(shownName(page)).toHaveText('小明');
    await expect(page.getByTestId('profile-email')).toHaveText(email);
    await expect(page.getByTestId('profile-trip-count')).toHaveText('1');
    await expect(page.getByTestId('profile-document-count')).toHaveText('0');
    await expect(page.getByTestId('profile-expense-count')).toHaveText('0');
    await expect(page.getByTestId('profile-look')).toBeVisible();
    await expect(page.getByTestId('auth-logout')).toBeVisible();
    // The sheet is there, closed
    await expect(sheet(page)).toBeHidden();
  });

  test('E2E-PROFILE-002: the name is changed in the sheet; the page and other pages follow', async ({ page }) => {
    await signIn(page);
    // Something a reload would lose
    await page.evaluate(() => { (window as unknown as { kept: boolean }).kept = true; });

    await openEditor(page);
    expect(path(page)).toBe('/profile/edit');
    await expect(page.locator('#route-sheet-title')).toHaveText('修改暱稱');
    await expect(field(page)).toHaveValue('小明');
    await expect(field(page)).toBeFocused();

    await field(page).fill('小明（領隊）');
    await page.getByTestId('profile-form-submit').click();

    await expect(sheet(page)).toBeHidden();
    await expect(shownName(page)).toHaveText('小明（領隊）');
    await expect(success(page)).toContainText('已更新暱稱');
    expect(path(page)).toBe('/profile');
    expect(await page.evaluate(() => (window as unknown as { kept?: boolean }).kept)).toBe(true);

    // The signed-in user is kept in the session: other pages greet by the new name at once
    await page.goto('/trips');
    await expect(page.getByTestId('trip-list-greeting')).toContainText('小明（領隊）');
    await page.goto('/profile');
    await expect(shownName(page)).toHaveText('小明（領隊）');

    // Enter in the field saves as well
    await openEditor(page);
    await field(page).fill('阿明');
    await field(page).press('Enter');
    await expect(sheet(page)).toBeHidden();
    await expect(shownName(page)).toHaveText('阿明');
  });

  test('E2E-PROFILE-003: a blank name and one that is too long are refused at the field', async ({ page }) => {
    await signIn(page);
    await openEditor(page);

    await field(page).fill('   ');
    await page.getByTestId('profile-form-submit').click();
    await expect(fieldMessage(page)).toHaveText('寫上暱稱。');
    await expect(field(page)).toHaveAttribute('aria-invalid', 'true');
    await expect(sheet(page)).toBeVisible();

    // The field stops at 50 characters…
    await field(page).fill('a'.repeat(60));
    expect((await field(page).inputValue()).length).toBe(50);
    // …and the server refuses a longer one that gets past it
    await field(page).evaluate((input, value) => {
      input.removeAttribute('maxlength');
      (input as HTMLInputElement).value = value;
    }, 'a'.repeat(51));
    await page.getByTestId('profile-form-submit').click();
    await expect(fieldMessage(page)).toHaveText('暱稱最多 50 個字。');
    await expect(field(page)).toHaveValue('a'.repeat(51));

    // Nothing was changed; cancelling leaves the page as it was
    await page.getByTestId('profile-form-cancel').click();
    await expect(sheet(page)).toBeHidden();
    expect(path(page)).toBe('/profile');
    await expect(shownName(page)).toHaveText('小明');
    await page.reload();
    await expect(shownName(page)).toHaveText('小明');
  });

  test('E2E-PROFILE-004: the sheet\'s address: opened directly, closed with Esc, the back button', async ({ page }) => {
    await signIn(page);

    // Opened directly: the page with the sheet open; closing leads to the page
    await page.goto('/profile/edit');
    await ready(page);
    await expect(sheet(page)).toBeVisible();
    await expect(page.getByTestId('profile-page')).toBeVisible();
    await expect(field(page)).toHaveValue('小明');
    await page.keyboard.press('Escape');
    await expect(sheet(page)).toBeHidden();
    expect(path(page)).toBe('/profile');

    // Opened from the page: the back button closes it, forward opens it again
    await openEditor(page);
    expect(path(page)).toBe('/profile/edit');
    await page.goBack();
    await expect(sheet(page)).toBeHidden();
    expect(path(page)).toBe('/profile');
    await page.goForward();
    await expect(sheet(page)).toBeVisible();
    await expect(field(page)).toHaveValue('小明');
  });

  test('E2E-PROFILE-005: without JavaScript: the form is the page with its sheet open', async ({ page, browser, baseURL }) => {
    await signIn(page);
    // No transitions: a click begun during one never arrives on a page without scripts
    // (see transitionOver in fixtures/test-setup.ts)
    const plain = await browser.newContext({
      baseURL, javaScriptEnabled: false, reducedMotion: 'reduce', storageState: await page.context().storageState(),
    });
    await prepareContext(plain);
    try {
      const bare = await plain.newPage();
      await bare.goto('/profile');
      await expect(bare.getByTestId('profile-name')).toHaveText('小明');
      // There is nothing to choose a look with: the choice is not shown
      await expect(bare.getByTestId('profile-look')).toBeHidden();

      await bare.getByTestId('profile-edit').click();
      await expect(bare).toHaveURL(/\/profile\/edit$/);
      await expect(bare.getByTestId('profile-form')).toBeVisible();
      await expect(bare.getByTestId('profile-page')).toBeVisible();
      await expect(bare.getByTestId('profile-form-cancel')).toHaveAttribute('href', '/profile');

      // Refused: the same page again, with the reason and what was typed
      await bare.getByTestId('profile-nickname-input').fill('  ');
      await bare.getByTestId('profile-form-submit').click();
      await expect(bare).toHaveURL(/\/profile\/edit$/);
      await expect(bare.locator('#profile-nickname-msg')).toHaveText('寫上暱稱。');

      await bare.getByTestId('profile-nickname-input').fill('沒有腳本的小明');
      await bare.getByTestId('profile-form-submit').click();
      await expect(bare).toHaveURL(/\/profile$/);
      await expect(bare.getByTestId('profile-name')).toHaveText('沒有腳本的小明');
      await expect(bare.locator('[data-testid="toast-region"] [data-testid="toast-success"]')).toContainText('已更新暱稱');
      await expect(bare.getByTestId('profile-form')).toHaveCount(0);

      // Signing out is a form of its own
      await bare.getByTestId('auth-logout').click();
      await expect(bare).not.toHaveURL(/\/profile/);
      await bare.goto('/profile');
      await expect(bare).toHaveURL(/\/login/);
    } finally {
      await plain.close();
    }
  });

  test('E2E-PROFILE-006: signing out ends the session', async ({ page }) => {
    await signIn(page);

    await page.getByTestId('auth-logout').click();
    await expect(page).not.toHaveURL(/\/profile/);

    await page.goto('/profile');
    await expect(page).toHaveURL(/\/login/);
    await page.goto('/trips');
    await expect(page).toHaveURL(/\/login/);
  });

  test('E2E-PROFILE-007: on a phone nothing scrolls sideways and what can be pressed is large enough', async ({ page }) => {
    await signIn(page, '名字很長很長很長很長很長很長很長很長很長很長很長很長很長很長很長的人');
    await page.setViewportSize({ width: 390, height: 844 });
    await page.reload();
    await ready(page);

    // Heights are rounded: Firefox measures a 44px button as 43.99994
    const sideways = () => page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
    expect(await sideways()).toBeLessThanOrEqual(0);
    for (const id of ['profile-edit', 'auth-logout']) {
      const box = await page.getByTestId(id).boundingBox();
      expect(Math.round(box!.height), id).toBeGreaterThanOrEqual(44);
      expect(box!.x + box!.width, id).toBeLessThanOrEqual(390);
    }
    for (const item of await page.locator('#theme-choice [role="radio"]').all()) {
      const box = await item.boundingBox();
      expect(Math.round(box!.height)).toBeGreaterThanOrEqual(40);
    }

    await openEditor(page);
    expect(await sideways()).toBeLessThanOrEqual(0);
    for (const id of ['profile-nickname-input', 'profile-form-cancel', 'profile-form-submit']) {
      const box = await page.getByTestId(id).boundingBox();
      expect(Math.round(box!.height), id).toBeGreaterThanOrEqual(44);
    }
  });
});
