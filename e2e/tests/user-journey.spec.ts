import { test, expect } from '../fixtures/test';
import { authenticateTestUser, isTestAuthAvailable } from '../fixtures/auth-helper';
import { generateRandomTrip } from '../fixtures/test-data';
import { createTestTodo, apiPost, getCSRFToken, setTripDates } from '../fixtures/test-setup';

/**
 * Complete User Journey E2E Test
 *
 * Tests the full happy path:
 * Login -> Create Trip -> Dashboard -> Add Activity -> Add Expense ->
 * View Settlement -> Add Todo -> View Todos -> View Profile -> Edit Nickname
 */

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

    // === Step 9: View Settlement ===
    await page.goto(`/trips/${tripId}/settlement`);
    await page.waitForLoadState('networkidle');
    const settlementPage = page.locator('main, [role="main"]').first();
    await expect(settlementPage).toBeVisible();

    // === Step 10: Add Todo via API ===
    const todoTitle = `旅程待辦 ${Date.now()}`;
    const todo = await createTestTodo(page, tripId!, todoTitle);
    expect(todo.id).toBeTruthy();

    // === Step 11: View Todos Page ===
    await page.goto(`/trips/${tripId}/todos`);
    await page.waitForLoadState('networkidle');
    await expect(page.locator(`text=${todoTitle}`)).toBeVisible();

    // === Step 12: View Profile ===
    await page.goto('/profile');
    await page.waitForLoadState('networkidle');
    await expect(page).not.toHaveURL(/login/);
    const profileContent = page.locator('main, [role="main"]').first();
    await expect(profileContent).toBeVisible();

    // === Step 13: Edit Nickname ===
    await page.goto('/profile/edit');
    await page.waitForLoadState('networkidle');

    const nicknameInput = page.locator('input[name="nickname"], #nickname').first();
    if (await nicknameInput.count() > 0) {
      const newNickname = `旅程測試者 ${Date.now()}`;
      await nicknameInput.fill(newNickname);
      await page.click('button[type="submit"], button:has-text("儲存"), button:has-text("更新")');

      // Should redirect to the profile page. `/profile/edit` must not match, and the wait
      // ends at DOM ready: the page's third-party scripts and fonts can be slow to finish.
      await page.waitForURL(/\/profile(\?.*)?$/, { timeout: 10000, waitUntil: 'domcontentloaded' });
    }

    // === Final: Verify we can still open the trip list ===
    await page.goto('/trips');
    await expect(page).not.toHaveURL(/login/);
    await expect(page.locator(`text=${trip.title}`).first()).toBeVisible();
  });
});
