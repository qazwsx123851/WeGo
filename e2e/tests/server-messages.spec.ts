import { test, expect } from '../fixtures/test';
import { authenticateTestUser } from '../fixtures/auth-helper';
import { apiDelete, createTestActivity, createTestTrip, getCSRFToken } from '../fixtures/test-setup';

/**
 * Messages from the server (UI refactor 1.7)
 *
 * A controller sets `success` or `error` before a redirect; the page layout shows it in the
 * notification region. Before the refactor these messages were set and never displayed.
 *
 * Test ID mapping:
 * - E2E-MSG-001: a success message shows after a redirect and can be closed
 * - E2E-MSG-002: an error message shows after a redirect and stays until closed
 * - E2E-MSG-003: an error message shows on a page of another controller (dashboard)
 * - E2E-MSG-004: saving the profile shows its success message (it was written by a script on
 *                the wrong page and never appeared)
 * - E2E-MSG-005: a page's own script reports through the same region — the upload page, which
 *                used to draw notifications of its own
 */
test.describe('Server messages', () => {
  /** Opens the edit form of the trip's only activity and returns the activity id. */
  async function openEditForm(page: import('@playwright/test').Page, tripId: string): Promise<string> {
    await page.goto(`/trips/${tripId}/activities`);
    const activityId = await page.locator('[data-testid="activity-card"]').first().getAttribute('data-activity-id');
    expect(activityId).toBeTruthy();
    await page.goto(`/trips/${tripId}/activities/${activityId}/edit`);
    await expect(page.locator('[data-testid="activity-form"]')).toBeVisible();
    return activityId as string;
  }

  test('E2E-MSG-001: success message after saving an activity', async ({ page }) => {
    await authenticateTestUser(page, { email: `msg-1-${Date.now()}@wego.test`, name: 'Msg One' });
    const tripId = await createTestTrip(page);
    await createTestActivity(page, tripId, { placeName: '淺草寺' });
    await openEditForm(page, tripId);

    await page.locator('[data-testid="activity-form-submit"]').click();
    await page.waitForURL(new RegExp(`/trips/${tripId}/activities$`));

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-success"]');
    await expect(message).toBeVisible();
    await expect(message).toContainText('景點已更新');

    // Closing it removes it; a reload does not bring it back (flash messages show once)
    await message.locator('[data-testid="toast-close"]').click();
    await expect(message).toHaveCount(0);
    await page.reload();
    await expect(page.locator('[data-testid="toast-success"]')).toHaveCount(0);
  });

  test('E2E-MSG-002: error message when the activity was deleted meanwhile', async ({ page }) => {
    await authenticateTestUser(page, { email: `msg-2-${Date.now()}@wego.test`, name: 'Msg Two' });
    const tripId = await createTestTrip(page);
    await createTestActivity(page, tripId, { placeName: '東京鐵塔' });
    const activityId = await openEditForm(page, tripId);

    // Someone else deletes the activity while the form is open
    const deleted = await apiDelete(page, `/api/activities/${activityId}`);
    expect(deleted.status).toBeLessThan(300);

    await page.locator('[data-testid="activity-form-submit"]').click();
    await page.waitForURL(new RegExp(`/trips/${tripId}/activities$`));

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-error"]');
    await expect(message).toBeVisible();
    await expect(message).toHaveAttribute('role', 'alert');
    await expect(message).toContainText('找不到這個景點');
    // The text is written for the reader, not copied from an exception
    await expect(message).not.toContainText('not found');

    // An error does not disappear by itself (a success message would be gone by now)
    await page.waitForTimeout(6000);
    await expect(message).toBeVisible();
    await message.locator('[data-testid="toast-close"]').click();
    await expect(message).toHaveCount(0);
  });

  test('E2E-MSG-003: error message on the dashboard for a malformed invite link', async ({ page }) => {
    await authenticateTestUser(page, { email: `msg-3-${Date.now()}@wego.test`, name: 'Msg Three' });
    const csrf = await getCSRFToken(page);

    // Accepting an invite is a form post; post a token the server rejects by its format
    await page.evaluate((token) => {
      const form = document.createElement('form');
      form.method = 'post';
      form.action = '/invite/bad!token/accept';
      const input = document.createElement('input');
      input.type = 'hidden';
      input.name = '_csrf';
      input.value = token;
      form.appendChild(input);
      document.body.appendChild(form);
      form.submit();
    }, csrf);
    await page.waitForURL(/\/dashboard$/);

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-error"]');
    await expect(message).toBeVisible();
    await expect(message).toContainText('邀請連結無效');
  });

  test('E2E-MSG-004: success message after saving the profile', async ({ page }) => {
    await authenticateTestUser(page, { email: `msg-4-${Date.now()}@wego.test`, name: 'Msg Four' });
    await page.goto('/profile/edit');

    await page.locator('[data-testid="profile-form"] input[name="nickname"]').fill('新的暱稱');
    await page.locator('[data-testid="profile-form-submit"]').click();
    await page.waitForURL(/\/profile$/);

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-success"]');
    await expect(message).toBeVisible();
    await expect(message).toContainText('個人檔案已更新');
  });

  test('E2E-MSG-005: the upload page reports a wrong file type as a notification', async ({ page }) => {
    await authenticateTestUser(page, { email: `msg-5-${Date.now()}@wego.test`, name: 'Msg Five' });
    const tripId = await createTestTrip(page);
    await page.goto(`/trips/${tripId}/documents/new`);
    await expect(page.locator('[data-testid="document-upload-page"]')).toBeVisible();

    await page.locator('[data-testid="document-file-input"]').setInputFiles({
      name: 'notes.txt',
      mimeType: 'text/plain',
      buffer: Buffer.from('not a document type the app accepts'),
    });

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-error"]');
    await expect(message).toBeVisible();
    await expect(message).toHaveAttribute('role', 'alert');
    await expect(message).toContainText('不支援此檔案類型');
  });
});
