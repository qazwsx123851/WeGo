/**
 * Shared E2E Test Setup Utilities
 *
 * Provides helper functions for creating test data, handling CSRF tokens,
 * and making API calls during E2E tests.
 */

import { Locator, Page } from '@playwright/test';
import { generateRandomTrip, TestTrip } from './test-data';
import { authenticateTestUser, AuthenticatedUser } from './auth-helper';

const BASE_URL = process.env.BASE_URL || 'http://localhost:8080';

/**
 * Fills a date field.
 *
 * Date fields are enhanced by flatpickr with `altInput`: the original input becomes
 * `type="hidden"` and a formatted copy is shown instead, so `page.fill()` can never reach it.
 * This sets the date through the flatpickr instance, which is what picking a day does.
 * A date the picker does not allow (before `minDate`, for example) leaves the field empty,
 * the same as in the browser.
 *
 * `bypassPicker` writes straight to the submitted input. Use it only to check that the
 * server rejects a value the picker would never let a person choose.
 */
export async function fillDate(
  page: Page,
  selector: string,
  value: string,
  opts?: { bypassPicker?: boolean }
): Promise<void> {
  const input = page.locator(selector).first();
  await input.waitFor({ state: 'attached' });

  const bypass = opts?.bypassPicker === true;
  const handled = await input.evaluate(
    async (el, { value, bypass }) => {
      const field = el as HTMLInputElement & {
        _flatpickr?: { setDate: (date: string, triggerChange: boolean) => void };
      };
      if (bypass) {
        field.value = value;
        return true;
      }
      // The picker is attached on DOMContentLoaded; give it a moment on slow loads
      if (field.hasAttribute('data-datepicker')) {
        for (let i = 0; i < 50 && !field._flatpickr; i++) {
          await new Promise((resolve) => setTimeout(resolve, 100));
        }
      }
      if (field._flatpickr) {
        field._flatpickr.setDate(value, true);
        return true;
      }
      return false;
    },
    { value, bypass }
  );

  if (!handled) {
    await input.fill(value);
  }
}

/**
 * Sets the day of an activity. The field is a <select> of the trip's days, so `fill()`
 * does not apply; a date outside the trip keeps the default (the first day).
 */
export async function setActivityDate(field: Locator, value: string): Promise<void> {
  const isSelect = await field.evaluate((el) => el.tagName === 'SELECT');
  if (!isSelect) {
    await field.fill(value);
    return;
  }
  if ((await field.locator(`option[value="${value}"]`).count()) > 0) {
    await field.selectOption(value);
  }
}

/**
 * Creates a trip via the web form and returns the trip ID.
 * This is the most reliable method since the web form handles
 * Place creation and other dependencies automatically.
 */
export async function createTestTrip(
  page: Page,
  trip?: Partial<TestTrip>
): Promise<string> {
  const tripData = { ...generateRandomTrip(), ...trip };

  await page.goto('/trips/create');
  await page.fill('input[name="title"], #title', tripData.title);

  const descField = page.locator('input[name="description"], #description, textarea[name="description"]');
  if (await descField.count() > 0 && tripData.description) {
    await descField.fill(tripData.description);
  }

  await fillDate(page, '#startDate', tripData.startDate);
  await fillDate(page, '#endDate', tripData.endDate);

  await page.click('button[type="submit"], button:has-text("建立")');

  // Wait for redirect to trip detail page. A whole id (36 characters): "/trips/create"
  // itself starts with a hex letter and would pass a looser pattern before the redirect.
  await page.waitForURL(/trips\/[a-f0-9-]{36}/, { timeout: 15000 });

  const url = page.url();
  const match = url.match(/trips\/([a-f0-9-]{36})/);
  if (!match) {
    throw new Error(`Failed to extract tripId from URL: ${url}`);
  }

  return match[1];
}

/**
 * Extracts the CSRF token from the XSRF-TOKEN cookie.
 * Spring Security stores the CSRF token in a cookie named XSRF-TOKEN
 * when using CookieCsrfTokenRepository.
 */
export async function getCSRFToken(page: Page): Promise<string> {
  // Read the token the way the app does: from <meta name="_csrf">.
  // The XSRF-TOKEN cookie holds the raw token, which Spring Security 6 rejects in a
  // header (it expects the masked token that pages render), so the cookie is not used.
  const readMeta = () =>
    page
      .evaluate(() => document.querySelector('meta[name="_csrf"]')?.getAttribute('content') ?? null)
      .catch(() => null);

  let token = await readMeta();

  if (!token) {
    // The current page has no token (about:blank, an error page): load one that does
    await page.goto('/trips');
    token = await readMeta();
  }

  if (!token) {
    throw new Error('CSRF token not found in <meta name="_csrf">');
  }

  return token;
}

/**
 * Makes an authenticated POST request with CSRF token.
 */
export async function apiPost<T = unknown>(
  page: Page,
  url: string,
  data: Record<string, unknown>
): Promise<{ status: number; data: T }> {
  const csrfToken = await getCSRFToken(page);

  const response = await page.request.post(`${BASE_URL}${url}`, {
    data,
    headers: {
      'Content-Type': 'application/json',
      'X-XSRF-TOKEN': csrfToken,
    },
  });

  const status = response.status();
  let body: T;

  try {
    body = await response.json();
  } catch {
    body = (await response.text()) as unknown as T;
  }

  return { status, data: body };
}

/**
 * Makes an authenticated PUT request with CSRF token.
 */
export async function apiPut<T = unknown>(
  page: Page,
  url: string,
  data: Record<string, unknown>
): Promise<{ status: number; data: T }> {
  const csrfToken = await getCSRFToken(page);

  const response = await page.request.put(`${BASE_URL}${url}`, {
    data,
    headers: {
      'Content-Type': 'application/json',
      'X-XSRF-TOKEN': csrfToken,
    },
  });

  const status = response.status();
  let body: T;

  try {
    body = await response.json();
  } catch {
    body = (await response.text()) as unknown as T;
  }

  return { status, data: body };
}

/**
 * Makes an authenticated DELETE request with CSRF token.
 */
export async function apiDelete<T = unknown>(
  page: Page,
  url: string
): Promise<{ status: number; data: T | null }> {
  const csrfToken = await getCSRFToken(page);

  const response = await page.request.delete(`${BASE_URL}${url}`, {
    headers: {
      'X-XSRF-TOKEN': csrfToken,
    },
  });

  const status = response.status();

  if (status === 204) {
    return { status, data: null };
  }

  let body: T | null;
  try {
    body = await response.json();
  } catch {
    body = null;
  }

  return { status, data: body };
}

/**
 * Standard API response wrapper from WeGo backend.
 */
export interface ApiResponse<T> {
  success: boolean;
  data?: T;
  error?: string;
}

/**
 * Creates a todo via the API and returns the created todo.
 */
export async function createTestTodo(
  page: Page,
  tripId: string,
  title: string
): Promise<{ id: string; title: string }> {
  const result = await apiPost<ApiResponse<{ id: string; title: string }>>(
    page,
    `/api/trips/${tripId}/todos`,
    { title }
  );

  if (result.status !== 201 || !result.data.data) {
    throw new Error(`Failed to create todo: status=${result.status}, body=${JSON.stringify(result.data)}`);
  }

  return result.data.data;
}

/**
 * Creates an activity via the web form endpoint (bypasses Place API dependency).
 * The web form automatically creates a Place entity.
 */
export async function createTestActivity(
  page: Page,
  tripId: string,
  opts?: {
    placeName?: string;
    activityDate?: string;
    startTime?: string;
    notes?: string;
  }
): Promise<void> {
  await page.goto(`/trips/${tripId}/activities/new`);

  // Fill place name
  const placeInput = page.locator('input[name="placeName"], #placeName, [data-place-search]').first();
  await placeInput.fill(opts?.placeName ?? '測試地點');

  // Pick the date. It is required and starts empty, so without a date from the caller
  // the first day of the trip is used; otherwise the form is rejected and nothing is created.
  const dateInput = page.locator('input[name="activityDate"], #activityDate').first();
  if (await dateInput.count() > 0) {
    if (opts?.activityDate) {
      await setActivityDate(dateInput, opts.activityDate);
    }
    if ((await dateInput.inputValue()) === '') {
      const firstDay = await dateInput
        .locator('option:not([value=""])')
        .first()
        .getAttribute('value')
        .catch(() => null);
      if (firstDay) {
        await dateInput.selectOption(firstDay);
      }
    }
  }

  // Fill start time if provided (a time picker replaces the field with a hidden one)
  if (opts?.startTime) {
    await fillDate(page, '#startTime', opts.startTime);
  }

  // Fill notes if provided
  if (opts?.notes) {
    const notesInput = page.locator('textarea[name="notes"], #notes, input[name="notes"]').first();
    if (await notesInput.count() > 0) {
      await notesInput.fill(opts.notes);
    }
  }

  // Submit form
  await page.click('button[type="submit"], button:has-text("新增"), button:has-text("建立")');

  // Wait for the redirect away from the form. `/activities/new` must not match:
  // staying on the form means the activity was rejected.
  await page.waitForURL(/trips\/[a-f0-9-]{36}(\/activities)?\/?(\?.*)?$/, { timeout: 10000 });
}

/**
 * Authenticates and creates a trip, returning both user info and trip ID.
 * Common setup pattern for tests that need both auth + trip.
 */
export async function setupAuthenticatedTrip(
  page: Page,
  user?: { email?: string; name?: string },
  trip?: Partial<TestTrip>
): Promise<{ user: AuthenticatedUser; tripId: string }> {
  const authUser = await authenticateTestUser(page, user);
  const tripId = await createTestTrip(page, trip);
  return { user: authUser, tripId };
}

/**
 * A day `offset` days from today in the browser's (and this machine's) own time zone, as
 * the API takes it (`iso`) and as the pages show it (`shown`, MM/dd).
 *
 * Not `toISOString()`: that is the UTC day, which is yesterday for the first hours of a
 * day east of Greenwich.
 */
export function localDay(offset: number): { iso: string; shown: string } {
  const date = new Date();
  date.setDate(date.getDate() + offset);
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return { iso: `${date.getFullYear()}-${month}-${day}`, shown: `${month}/${day}` };
}

/**
 * Creates a trip through the API. Unlike the form, the API takes dates in the past, so a
 * trip can be under way or over: `startOffset` and `endOffset` are days from today.
 *
 * The page must be on a page of the product (the CSRF token is read from it).
 */
export async function createTripThroughApi(
  page: Page,
  trip: { title: string; description?: string; startOffset: number; endOffset: number; baseCurrency?: string }
): Promise<string> {
  const result = await apiPost<ApiResponse<{ id: string }>>(page, '/api/trips', {
    title: trip.title,
    description: trip.description,
    startDate: localDay(trip.startOffset).iso,
    endDate: localDay(trip.endOffset).iso,
    baseCurrency: trip.baseCurrency ?? 'TWD',
  });
  if (result.status !== 201 || !result.data.data) {
    throw new Error(`Failed to create trip: status=${result.status}, body=${JSON.stringify(result.data)}`);
  }
  return result.data.data.id;
}

/**
 * Adds a stop to a day of a trip by posting the product's own form (which also creates
 * the place), without opening the form page.
 */
export async function addStopThroughForm(
  page: Page,
  tripId: string,
  stop: { name: string; date: string; startTime?: string; durationMinutes?: number; type?: string }
): Promise<void> {
  const form: Record<string, string> = {
    placeName: stop.name,
    activityDate: stop.date,
    type: stop.type ?? 'ATTRACTION',
    transportMode: 'WALKING',
    _csrf: await getCSRFToken(page),
  };
  if (stop.startTime) form.startTime = stop.startTime;
  if (stop.durationMinutes) form.durationMinutes = String(stop.durationMinutes);
  const response = await page.request.post(`${BASE_URL}/trips/${tripId}/activities`, { form, maxRedirects: 0 });
  if (response.status() >= 400) {
    throw new Error(`Failed to add stop: status=${response.status()}`);
  }
}
