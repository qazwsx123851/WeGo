/**
 * Shared E2E Test Setup Utilities
 *
 * Provides helper functions for creating test data, handling CSRF tokens,
 * and making API calls during E2E tests.
 */

import { Browser, BrowserContext, expect, Page } from '@playwright/test';
import { generateRandomTrip, TestTrip } from './test-data';
import { authenticateTestUser, AuthenticatedUser, uniqueEmail } from './auth-helper';
import { prepareContext } from './test';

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
 * Adds a stop to a trip by posting the product's own form (which also creates the place),
 * without opening the page. Without a date the stop goes to the trip's first day.
 *
 * The page stays where it is; open the route page afterwards to see the stop.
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
  let date = opts?.activityDate;
  if (!date) {
    const trip = await page.request.get(`${BASE_URL}/api/trips/${tripId}`);
    date = ((await trip.json()) as ApiResponse<{ startDate: string }>).data?.startDate;
    if (!date) {
      throw new Error(`Failed to read the trip's first day: status=${trip.status()}`);
    }
  }
  await addStopThroughForm(page, tripId, {
    name: opts?.placeName ?? '測試地點',
    date,
    startTime: opts?.startTime,
    notes: opts?.notes,
  });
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
 *
 * Posted the way the page's sheet posts it (as htmx), so the answer is the day's fragment
 * and no message is left waiting for the next page load. A form the server does not accept
 * comes back 200 with the form again and without the "sheet done" event: that is an error
 * here.
 */
export async function addStopThroughForm(
  page: Page,
  tripId: string,
  stop: {
    name: string;
    date: string;
    startTime?: string;
    durationMinutes?: number;
    type?: string;
    notes?: string;
    latitude?: number;
    longitude?: number;
    transportMode?: string;
    manualTransportMinutes?: number;
  }
): Promise<void> {
  const form: Record<string, string> = {
    placeName: stop.name,
    activityDate: stop.date,
    type: stop.type ?? 'ATTRACTION',
    transportMode: stop.transportMode ?? 'WALKING',
    _csrf: await getCSRFToken(page),
  };
  if (stop.startTime) form.startTime = stop.startTime;
  if (stop.durationMinutes) form.durationMinutes = String(stop.durationMinutes);
  if (stop.notes) form.notes = stop.notes;
  if (stop.latitude !== undefined && stop.longitude !== undefined) {
    form.latitude = String(stop.latitude);
    form.longitude = String(stop.longitude);
  }
  if (stop.manualTransportMinutes) form.manualTransportMinutes = String(stop.manualTransportMinutes);
  const response = await page.request.post(`${BASE_URL}/trips/${tripId}/activities`, {
    form,
    headers: { 'HX-Request': 'true' },
    maxRedirects: 0,
  });
  if (response.status() !== 200 || !response.headers()['hx-trigger']) {
    throw new Error(`Failed to add stop "${stop.name}": status=${response.status()}`);
  }
}

/**
 * Adds someone to a trip who has no account (a "ghost" member): a person expenses can be
 * paid by and shared with.
 *
 * The page must be on a page of the product (the CSRF token is read from it).
 *
 * @returns the id expenses name this person by
 */
export async function addPersonWithoutAccount(page: Page, tripId: string, name: string): Promise<string> {
  const result = await apiPost<ApiResponse<{ id: string }>>(page, `/api/trips/${tripId}/ghost-members`, { displayName: name });
  if (result.status >= 300 || !result.data.data) {
    throw new Error(`Failed to add ${name}: status=${result.status}, body=${JSON.stringify(result.data)}`);
  }
  return result.data.data.id;
}

/**
 * Records an expense through the API. Shared equally by everyone on the trip unless
 * `splits` names the people (and, for CUSTOM or PERCENTAGE, their parts).
 *
 * The page must be on a page of the product (the CSRF token is read from it).
 *
 * @returns the expense's id
 */
export async function addExpenseThroughApi(
  page: Page,
  tripId: string,
  expense: {
    description: string;
    amount: number;
    paidBy: string;
    currency?: string;
    category?: string;
    /** Days from today; without it the expense has no date */
    dayOffset?: number;
    splitType?: 'EQUAL' | 'PERCENTAGE' | 'CUSTOM';
    splits?: Array<{ userId: string; amount?: number; percentage?: number }>;
    note?: string;
    activityId?: string;
  }
): Promise<string> {
  const { dayOffset, ...rest } = expense;
  const result = await apiPost<ApiResponse<{ id: string }>>(page, `/api/trips/${tripId}/expenses`, {
    currency: 'JPY',
    splitType: 'EQUAL',
    category: 'OTHER',
    ...rest,
    ...(dayOffset !== undefined ? { expenseDate: localDay(dayOffset).iso } : {}),
  });
  if (result.status >= 300 || !result.data.data) {
    throw new Error(`Failed to record "${expense.description}": status=${result.status}, body=${JSON.stringify(result.data)}`);
  }
  return result.data.data.id;
}

/**
 * Waits until the cross-fade between two documents is over. For pages without JavaScript:
 * there a click during the transition never gets through (Playwright keeps finding the
 * page itself in the way until it gives up; a person's click is not held back like this).
 *
 * Two quiet readings a moment apart are needed: right after the new document's content can
 * be read, its transition has not started yet, and one reading of "nothing is moving" would
 * be taken just before it does.
 */
export async function transitionOver(page: Page): Promise<void> {
  const moving = () => page.evaluate(() => document.getAnimations().length);
  await expect
    .poll(async () => {
      const first = await moving();
      await page.waitForTimeout(150);
      return first + (await moving());
    })
    .toBe(0);
}

/** Someone else on a trip: their own browser context, signed in. */
export interface Companion {
  context: BrowserContext;
  page: Page;
  userId: string;
}

/**
 * Brings a second person into a trip, the way it happens: the owner makes an invite link
 * and the other person, signed in with an account of their own, accepts it.
 *
 * For what a viewer or an editor sees and may do. The person gets a browser context of
 * their own (close it when the test is over); their page is left on the trip list.
 *
 * @param owner a page of the trip's owner, on a page of the product (its CSRF token is used)
 * @param who the person's name, and what the invite lets them do (EDITOR unless said)
 */
export async function joinTrip(
  browser: Browser,
  owner: Page,
  tripId: string,
  who: { name: string; role?: 'EDITOR' | 'VIEWER' }
): Promise<Companion> {
  const invite = await apiPost<ApiResponse<{ token: string }>>(owner, `/api/trips/${tripId}/invites`, {
    role: who.role ?? 'EDITOR',
    expiryDays: 1,
  });
  const token = invite.data.data?.token;
  if (invite.status >= 300 || !token) {
    throw new Error(`No invite link: status=${invite.status}, body=${JSON.stringify(invite.data)}`);
  }

  const context = await browser.newContext({ baseURL: BASE_URL });
  await prepareContext(context);
  const page = await context.newPage();
  const user = await authenticateTestUser(page, { email: uniqueEmail('companion'), name: who.name });
  await page.goto('/trips');
  const accepted = await apiPost(page, `/api/invites/${token}/accept`, {});
  if (accepted.status >= 300) {
    throw new Error(`${who.name} could not join: status=${accepted.status}, body=${JSON.stringify(accepted.data)}`);
  }
  return { context, page, userId: user.userId };
}
