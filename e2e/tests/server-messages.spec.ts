import { test, expect } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';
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
 * - E2E-MSG-003: an error message shows on a page of another controller (the trip list)
 * - E2E-MSG-004: saving the profile shows its success message (it was written by a script on
 *                the wrong page and never appeared)
 * - E2E-MSG-005: what is wrong with a field is said at the field, not in the region — the upload
 *                form, which used to draw notifications of its own for a wrong file type
 */
test.describe('Server messages', () => {
  /** Posts a form the way a browser without scripts does: the answer is a redirect. */
  async function postForm(page: import('@playwright/test').Page, action: string, fields: Record<string, string>): Promise<void> {
    const csrf = await getCSRFToken(page);
    await page.evaluate(
      ({ action, fields }) => {
        const form = document.createElement('form');
        form.method = 'post';
        form.action = action;
        for (const [name, value] of Object.entries(fields)) {
          const input = document.createElement('input');
          input.type = 'hidden';
          input.name = name;
          input.value = value;
          form.appendChild(input);
        }
        document.body.appendChild(form);
        form.submit();
      },
      { action, fields: { ...fields, _csrf: csrf } }
    );
  }

  test('E2E-MSG-001: success message after saving a stop', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('msg-1'), name: 'Msg One' });
    const tripId = await createTestTrip(page);
    await createTestActivity(page, tripId, { placeName: '淺草寺' });
    await page.goto(`/trips/${tripId}/activities`);
    const stopId = await page.getByTestId('route-stop').first().getAttribute('data-id');
    expect(stopId).toBeTruthy();
    // The form's day is a date: the trip's first day
    const trip = await (await page.request.get(`/api/trips/${tripId}`)).json();
    const date: string = trip.data.startDate;

    await postForm(page, `/trips/${tripId}/activities/${stopId}`, {
      placeName: '淺草寺・雷門',
      activityDate: date,
      transportMode: 'WALKING',
    });
    await page.waitForURL(new RegExp(`/trips/${tripId}/activities\\?day=1$`));

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-success"]');
    await expect(message).toBeVisible();
    await expect(message).toContainText('已儲存這一站');
    await expect(page.getByTestId('route-stop')).toContainText('淺草寺・雷門');

    // Closing it removes it; a reload does not bring it back (flash messages show once)
    await message.locator('[data-testid="toast-close"]').click();
    await expect(message).toHaveCount(0);
    await page.reload();
    await expect(page.locator('[data-testid="toast-success"]')).toHaveCount(0);
  });

  test('E2E-MSG-002: error message when the trip was deleted meanwhile', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('msg-2'), name: 'Msg Two' });
    const tripId = await createTestTrip(page);
    await page.goto(`/trips/${tripId}/activities`);
    await expect(page.getByTestId('route-day')).toBeVisible();

    // The trip is deleted while its route is open
    const deleted = await apiDelete(page, `/api/trips/${tripId}`);
    expect(deleted.status).toBeLessThan(300);

    await page.reload();
    await page.waitForURL(/\/trips$/);

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-error"]');
    await expect(message).toBeVisible();
    await expect(message).toHaveAttribute('role', 'alert');
    await expect(message).toContainText('找不到這個行程');
    // The text is written for the reader, not copied from an exception
    await expect(message).not.toContainText('not found');

    // An error does not disappear by itself (a success message would be gone by now)
    await page.waitForTimeout(6000);
    await expect(message).toBeVisible();
    await message.locator('[data-testid="toast-close"]').click();
    await expect(message).toHaveCount(0);
  });

  test('E2E-MSG-003: error message on the trip list for a malformed invite link', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('msg-3'), name: 'Msg Three' });
    // Accepting an invite is a form post; post a token the server rejects by its format
    await postForm(page, '/invite/bad!token/accept', {});
    await page.waitForURL(/\/trips$/);

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-error"]');
    await expect(message).toBeVisible();
    await expect(message).toContainText('邀請連結無效');
  });

  test('E2E-MSG-004: success message after saving the profile', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('msg-4'), name: 'Msg Four' });
    await page.goto('/profile/edit');

    await page.locator('[data-testid="profile-form"] input[name="nickname"]').fill('新的暱稱');
    await page.locator('[data-testid="profile-form-submit"]').click();
    await page.waitForURL(/\/profile$/);

    const message = page.locator('[data-testid="toast-region"] [data-testid="toast-success"]');
    await expect(message).toBeVisible();
    await expect(message).toContainText('個人檔案已更新');
  });

  test('E2E-MSG-005: the upload form says a wrong file type at the file field, not in a notification', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('msg-5'), name: 'Msg Five' });
    const tripId = await createTestTrip(page);
    await page.goto(`/trips/${tripId}/documents/new`);
    await expect(page.locator('[data-testid="document-upload-form"]')).toBeVisible();

    await page.locator('[data-testid="document-file"]').setInputFiles({
      name: 'notes.txt',
      mimeType: 'text/plain',
      buffer: Buffer.from('not a document type the app accepts'),
    });

    // What is wrong with a field is said at the field (docs/ui-design-guide.md §11); the
    // region for notifications stays empty
    const message = page.locator('[data-testid="document-file-error"]');
    await expect(message).toHaveText('只能上傳 PDF、JPG、PNG、HEIC。');
    await expect(message).toHaveAttribute('role', 'alert');
    await expect(page.locator('[data-testid="document-file"]')).toHaveAttribute('aria-invalid', 'true');
    await expect(page.locator('[data-testid="toast-region"] [data-testid="toast-error"]')).toHaveCount(0);
  });
});
