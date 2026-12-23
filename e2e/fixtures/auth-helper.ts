import { randomUUID } from 'node:crypto';
/**
 * Authentication Helper for the Plan Pin E2E tests
 *
 * Provides utilities for authenticating in E2E tests using the
 * test authentication endpoint (only available in test/e2e profile).
 */

import { Page } from '@playwright/test';

export interface AuthenticatedUser {
  userId: string;
  email: string;
  name: string;
  sessionId: string;
}

/**
 * Default test user credentials
 */
export const DEFAULT_TEST_USER = {
  email: 'e2e-test@wego.test',
  name: 'E2E Test User',
};

/**
 * Authenticates a test user using the test auth endpoint.
 *
 * This method should be called at the beginning of tests that require
 * authentication. It creates/uses a test user and establishes a session.
 *
 * @param page Playwright page instance
 * @param user Optional user info (email, name)
 * @returns Authenticated user info including userId and sessionId
 */
export async function authenticateTestUser(
  page: Page,
  user?: { email?: string; name?: string }
): Promise<AuthenticatedUser> {
  const baseURL = process.env.BASE_URL || 'http://localhost:8080';
  const email = user?.email || DEFAULT_TEST_USER.email;
  const name = user?.name || DEFAULT_TEST_USER.name;

  // Call test auth endpoint.
  // On a fresh database, parallel workers race to create the same test user and the
  // losers get a 500 (unique email). The user exists by then, so a retry succeeds.
  const login = () =>
    page.request.post(`${baseURL}/api/test/auth/login`, {
      data: { email, name },
      headers: {
        'Content-Type': 'application/json',
      },
    });

  let response = await login();
  for (let attempt = 0; attempt < 2 && response.status() >= 500; attempt++) {
    await page.waitForTimeout(250);
    response = await login();
  }

  if (!response.ok()) {
    const text = await response.text();
    throw new Error(`Failed to authenticate test user: ${response.status()} ${text}`);
  }

  const result = await response.json();

  if (!result.success) {
    throw new Error(`Authentication failed: ${JSON.stringify(result)}`);
  }

  return {
    userId: result.userId,
    email: result.email,
    name: result.name,
    sessionId: result.sessionId,
  };
}

/**
 * Logs out the current test session.
 *
 * @param page Playwright page instance
 */
export async function logoutTestUser(page: Page): Promise<void> {
  const baseURL = process.env.BASE_URL || 'http://localhost:8080';

  await page.request.post(`${baseURL}/api/test/auth/logout`, {
    headers: {
      'Content-Type': 'application/json',
    },
  });
}

/**
 * Checks if the test auth endpoint is available.
 *
 * The endpoint is only available when the application is running
 * with the "test" or "e2e" profile.
 *
 * @param page Playwright page instance
 * @returns true if test auth is available
 */
export async function isTestAuthAvailable(page: Page): Promise<boolean> {
  const baseURL = process.env.BASE_URL || 'http://localhost:8080';

  try {
    const response = await page.request.get(`${baseURL}/api/test/auth/health`);
    if (response.ok()) {
      const result = await response.json();
      return result.status === 'ok';
    }
    return false;
  } catch {
    return false;
  }
}

/**
 * An email address no other test has: for a test that needs an account of its own.
 *
 * The clock alone is not enough. Workers run in parallel and often start a test in the same
 * millisecond; two tests with the same address share one account, and each then sees the
 * other's trips.
 *
 * @param prefix names the spec, to tell the accounts apart in the server log: 'nav', 'vt'
 */
export function uniqueEmail(prefix: string): string {
  return `${prefix}-${Date.now()}-${randomUUID().slice(0, 8)}@wego.test`;
}
