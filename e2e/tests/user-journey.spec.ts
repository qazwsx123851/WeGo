import { test, expect } from '../fixtures/test';
import { authenticateTestUser, isTestAuthAvailable, uniqueEmail } from '../fixtures/auth-helper';
import { generateRandomTrip } from '../fixtures/test-data';
import {
  addExpenseThroughApi, addPersonWithoutAccount, addStopThroughForm, apiPost, createTripThroughApi, localDay,
  setTripDates,
} from '../fixtures/test-setup';
import type { ApiResponse } from '../fixtures/test-setup';

/**
 * The whole way through the product, in the page, the way a person does it (runs in every
 * engine: playwright.config.ts, CROSS_ENGINE_SPECS):
 *
 *   sign in → make a trip → add a stop to the route → record an expense → upload a
 *   document → add a todo and tick it → settle up → change one's name
 *
 * and the exit condition of phase 3 of the UI refactor (tasks.md 3.11.4): each of the nine
 * addresses of adding and editing, opened directly, is its list with the sheet open.
 */

/** A 1×1 PNG */
const PICTURE = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==',
  'base64'
);

test.describe('User Journey: Complete Happy Path', () => {
  test('full user journey from login to profile', async ({ page }) => {
    // === Step 1: Auth Check ===
    const isAvailable = await isTestAuthAvailable(page);
    if (!isAvailable) {
      test.skip(true, 'Test auth endpoint not available');
      return;
    }

    // === Step 2: Login ===
    const user = await authenticateTestUser(page, {
      email: 'journey-test@wego.test',
      name: 'Journey Tester',
    });
    expect(user.userId).toBeTruthy();

    // === Step 3: Dashboard is Accessible ===
    await page.goto('/trips');
    await expect(page).not.toHaveURL(/login/);
    const homeContent = page.locator('main, [role="main"]').first();
    await expect(homeContent).toBeVisible();

    // === Step 4: Create Trip ===
    const trip = generateRandomTrip();
    // From the list: 新增行程 opens the form in the page's sheet
    await page.getByTestId('trip-create').click();
    await expect(page).toHaveURL(/\/trips\/create$/);
    await page.getByTestId('trip-name').fill(trip.title);
    await setTripDates(page, trip.startDate, trip.endDate);
    await page.getByTestId('trip-save').click();

    // The browser is sent on to the new trip, which says it was made
    await page.waitForURL(/trips\/[a-f0-9-]{36}$/, { timeout: 15000 });
    await expect(page.getByTestId('toast-success')).toContainText('已建立行程');
    const tripUrl = page.url();
    const tripId = tripUrl.match(/trips\/([a-f0-9-]{36})/)?.[1];
    expect(tripId).toBeTruthy();

    // Someone else is coming along (a person without an account), so there is a bill to split
    await addPersonWithoutAccount(page, tripId!, '阿哲');

    // === Step 5: Verify Trip on Dashboard ===
    await page.goto('/trips');
    await page.waitForLoadState('networkidle');
    await expect(page.locator(`text=${trip.title}`).first()).toBeVisible();

    // === Step 6: Add a stop to the route, in the sheet ===
    await page.goto(`/trips/${tripId}/activities`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('route-add-first').click();
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
    await page.getByTestId('stop-name').fill('旅程測試景點');
    await page.getByTestId('stop-save').click();

    // === Step 7: The stop is on the route ===
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('route-stop')).toHaveCount(1);
    await expect(page.getByTestId('route-stop')).toContainText('旅程測試景點');
    await page.reload();
    await expect(page.getByTestId('route-stop')).toContainText('旅程測試景點');

    // === Step 8: Record an expense (the form opens in the expense page's sheet) ===
    await page.goto(`/trips/${tripId}/expenses`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('expense-add-first').click();
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
    await page.getByTestId('expense-amount').fill('1500');
    await page.getByTestId('expense-description').fill('旅程測試支出');
    await page.getByTestId('expense-save').click();
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('expense-row')).toHaveCount(1);
    await expect(page.getByTestId('expense-row')).toContainText('旅程測試支出');
    await expect(page.getByTestId('expense-total')).toContainText('1,500');

    // === Step 9: Upload a document, in the sheet ===
    await page.goto(`/trips/${tripId}/documents`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('document-upload-first').click();
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
    await page.getByTestId('document-file').setInputFiles({ name: 'ticket.png', mimeType: 'image/png', buffer: PICTURE });
    await page.getByTestId('document-name').fill('旅程測試車票');
    await page.getByTestId('document-upload').click();
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('document-row')).toHaveCount(1);
    await expect(page.getByTestId('document-row')).toContainText('旅程測試車票');

    // === Step 10: Add a todo, in the sheet, and tick it ===
    const todoTitle = `旅程待辦 ${Date.now()}`;
    await page.goto(`/trips/${tripId}/todos`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await page.getByTestId('todo-add-first').click();
    await expect(page.getByTestId('route-sheet')).toHaveAttribute('data-open', /.*/);
    await page.getByTestId('todo-title').fill(todoTitle);
    await page.getByTestId('todo-save').click();
    await expect(page.getByTestId('route-sheet')).not.toHaveAttribute('data-open', /.*/);
    await expect(page.getByTestId('todo-progress-count')).toHaveText('0/1');
    await page.getByTestId('todo-toggle').click();
    await expect(page.getByTestId('todo-progress-count')).toHaveText('1/1');
    await page.reload();
    await expect(page.getByTestId('todo-progress-count')).toHaveText('1/1');
    await expect(page.locator(`text=${todoTitle}`)).toBeVisible();

    // === Step 11: Settle up: 阿哲 owes half of the expense; marked as paid, all is settled ===
    await page.goto(`/trips/${tripId}/settlement`);
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
    await expect(page.getByTestId('settle-card')).toHaveCount(1);
    await expect(page.getByTestId('settle-card')).toContainText('阿哲');
    await expect(page.getByTestId('settle-card')).toContainText('750');
    await page.getByRole('button', { name: /^標記已付：阿哲/ }).click();
    await expect(page.getByTestId('settle-heading')).toHaveText('全部結清');
    await expect(page.getByTestId('settle-card')).toHaveCount(0);
    await page.reload();
    await expect(page.getByTestId('settle-heading')).toHaveText('全部結清');

    // === Step 12: View Profile ===
    await page.goto('/profile');
    await page.waitForLoadState('networkidle');
    await expect(page).not.toHaveURL(/login/);
    await expect(page.getByTestId('profile-page')).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');

    // === Step 13: Change the name, in the page's sheet ===
    const newNickname = `旅程測試者 ${Date.now()}`;
    await page.getByTestId('profile-edit').click();
    await expect(page).toHaveURL(/\/profile\/edit$/);
    await page.getByTestId('profile-nickname-input').fill(newNickname);
    await page.getByTestId('profile-form-submit').click();
    await expect(page.getByTestId('profile-name')).toHaveText(newNickname);
    await expect(page).toHaveURL(/\/profile$/);

    // === Final: Verify we can still open the trip list ===
    await page.goto('/trips');
    await expect(page).not.toHaveURL(/login/);
    await expect(page.locator(`text=${trip.title}`).first()).toBeVisible();
  });

  test('the nine addresses of adding and editing open the sheet over their list', async ({ page }) => {
    const isAvailable = await isTestAuthAvailable(page);
    if (!isAvailable) {
      test.skip(true, 'Test auth endpoint not available');
      return;
    }
    const me = await authenticateTestUser(page, { email: uniqueEmail('journey-sheets'), name: '小明' });
    await page.goto('/trips');
    const tripId = await createTripThroughApi(page, { title: '九個網址', startOffset: 3, endOffset: 5 });
    await addStopThroughForm(page, tripId, { name: '淺草寺', date: localDay(3).iso });
    const expenseId = await addExpenseThroughApi(page, tripId, { description: '午餐', amount: 900, paidBy: me.userId });
    const personal = await apiPost<ApiResponse<{ id: string }>>(page, `/api/trips/${tripId}/personal-expenses`, {
      description: '紀念品', amount: 300, currency: 'TWD', category: 'OTHER', expenseDate: localDay(3).iso,
    });
    const personalId = personal.data.data!.id;
    await page.goto(`/trips/${tripId}/activities`);
    const stopId = await page.getByTestId('route-stop').first().getAttribute('data-id');
    expect(stopId).toBeTruthy();

    const trip = `/trips/${tripId}`;
    // address, the page underneath (<html data-page>), something of the form in the sheet
    const addresses: [string, string, string][] = [
      ['/trips/create', 'trips', 'trip-name'],
      [`${trip}/edit`, 'overview', 'trip-name'],
      [`${trip}/activities/new`, 'route', 'stop-name'],
      [`${trip}/activities/${stopId}/edit`, 'route', 'stop-name'],
      [`${trip}/expenses/create`, 'expenses', 'expense-amount'],
      [`${trip}/expenses/${expenseId}/edit`, 'expenses', 'expense-amount'],
      [`${trip}/personal-expenses/create`, 'expenses', 'personal-form'],
      [`${trip}/personal-expenses/${personalId}/edit`, 'expenses', 'personal-form'],
      [`${trip}/documents/new`, 'documents', 'document-upload-form'],
    ];
    for (const [address, under, inside] of addresses) {
      await test.step(address.replace(tripId, '{id}'), async () => {
        const response = await page.goto(address);
        expect(response?.status(), address).toBe(200);
        await expect(page.locator('html')).toHaveAttribute('data-page', under);
        await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
        const sheet = page.getByTestId('route-sheet');
        await expect(sheet).toHaveAttribute('data-open', /.*/);
        await expect(sheet.getByTestId(inside)).toBeVisible();
        // The address is still the form's: reloading it gives the same thing
        expect(new URL(page.url()).pathname).toBe(address);
        // Closing leaves the list, at the list's address
        await page.keyboard.press('Escape');
        await expect(sheet).not.toHaveAttribute('data-open', /.*/);
        await expect.poll(() => new URL(page.url()).pathname).not.toBe(address);
      });
    }
  });
});
