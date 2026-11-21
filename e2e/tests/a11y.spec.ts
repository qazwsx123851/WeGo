import { test, expect } from '../fixtures/test';
import type { Page, TestInfo } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
import { authenticateTestUser, isTestAuthAvailable } from '../fixtures/auth-helper';
import { createTestTrip, createTestActivity } from '../fixtures/test-setup';

/**
 * Accessibility (a11y) checks — WCAG 2.2 AA
 *
 * Test ID mapping:
 * - E2E-A11Y-001: Main pages have no WCAG 2.2 AA violations (light theme)
 * - E2E-A11Y-002: Main pages have no WCAG 2.2 AA violations (dark theme)
 * - E2E-A11Y-003: The component page /dev/ui has no violations (light theme) — always strict
 * - E2E-A11Y-004: The component page /dev/ui has no violations (dark theme) — always strict
 * - E2E-A11Y-005: /dev/ui with notifications open, spread out (light theme) — always strict
 * - E2E-A11Y-006: /dev/ui with notifications open, spread out (dark theme) — always strict
 * - E2E-A11Y-007: /dev/ui with a menu, a sheet, and a dialog open in turn (light theme) — always strict
 * - E2E-A11Y-008: /dev/ui with a menu, a sheet, and a dialog open in turn (dark theme) — always strict
 *
 * Mode:
 * - Default is report-only: violations are printed and attached to the report,
 *   the test does not fail. This records the baseline before the UI refactor.
 * - Set A11Y_STRICT=1 to fail on any violation (turned on at the end of phase 3
 *   of openspec/changes/ui-refactor/tasks.md).
 *
 * Note: axe reports confirmed failures in `violations`. Items in `incomplete`
 * need a manual review and are counted separately; zero violations does not
 * by itself mean a page is accessible.
 */

const WCAG_TAGS = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'];
const STRICT = process.env.A11Y_STRICT === '1';

type Theme = 'light' | 'dark';

interface PageResult {
  page: string;
  url: string;
  violations: { id: string; impact: string | null | undefined; nodes: number; help: string }[];
  incomplete: number;
}

async function setTheme(page: Page, theme: Theme): Promise<void> {
  // fragments/head.html reads localStorage.theme before first paint
  await page.addInitScript((value) => {
    try {
      localStorage.setItem('theme', value);
    } catch {
      /* storage unavailable */
    }
  }, theme);
  await page.emulateMedia({ colorScheme: theme });
}

async function scan(page: Page, name: string, path: string): Promise<PageResult> {
  await page.goto(path);
  await page.waitForLoadState('networkidle');

  const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();

  return {
    page: name,
    url: path,
    violations: results.violations.map((v) => ({
      id: v.id,
      impact: v.impact,
      nodes: v.nodes.length,
      help: v.help,
    })),
    incomplete: results.incomplete.length,
  };
}

async function runSuite(page: Page, testInfo: TestInfo, theme: Theme): Promise<void> {
  await setTheme(page, theme);

  const results: PageResult[] = [];

  // Public page
  results.push(await scan(page, 'landing', '/'));

  // Authenticated pages need a trip with at least one activity
  await authenticateTestUser(page);
  const tripId = await createTestTrip(page);
  await createTestActivity(page, tripId, { placeName: '無障礙檢查景點' });

  await page.goto(`/trips/${tripId}/activities`);
  await page.waitForLoadState('networkidle');
  const activityId = await page
    .getByTestId('activity-card')
    .first()
    .getAttribute('data-activity-id')
    .catch(() => null);

  const pages: [string, string][] = [
    ['trip-list', '/trips'],
    ['trip-overview', `/trips/${tripId}`],
    ['activity-list', `/trips/${tripId}/activities`],
    ['expense-list', `/trips/${tripId}/expenses`],
    ['settlement', `/trips/${tripId}/settlement`],
    ['todo-list', `/trips/${tripId}/todos`],
    ['document-list', `/trips/${tripId}/documents`],
    ['members', `/trips/${tripId}/members`],
    ['profile', '/profile'],
  ];
  if (activityId) {
    pages.splice(4, 0, ['activity-detail', `/trips/${tripId}/activities/${activityId}`]);
  }

  for (const [name, path] of pages) {
    await test.step(`${name} (${theme})`, async () => {
      results.push(await scan(page, name, path));
    });
  }

  const totalViolations = results.reduce((sum, r) => sum + r.violations.length, 0);
  const totalNodes = results.reduce(
    (sum, r) => sum + r.violations.reduce((n, v) => n + v.nodes, 0),
    0
  );

  await testInfo.attach(`a11y-${theme}.json`, {
    body: JSON.stringify({ theme, tags: WCAG_TAGS, totalViolations, totalNodes, results }, null, 2),
    contentType: 'application/json',
  });

  // Human-readable summary in the list reporter
  console.log(`\n[a11y] theme=${theme} pages=${results.length} rules violated=${totalViolations} nodes=${totalNodes}`);
  for (const r of results) {
    const detail = r.violations.map((v) => `${v.id}(${v.impact ?? 'n/a'})x${v.nodes}`).join(', ');
    console.log(`[a11y]   ${r.page}: ${r.violations.length} violation(s), ${r.incomplete} to review${detail ? ' — ' + detail : ''}`);
  }

  if (STRICT) {
    expect(totalViolations, 'WCAG 2.2 AA violations (see attached a11y JSON)').toBe(0);
  }
}

test.describe('Accessibility', () => {
  // Scans a dozen pages in one test
  test.setTimeout(180000);

  test.beforeEach(async ({ page }) => {
    const isAvailable = await isTestAuthAvailable(page);
    if (!isAvailable) {
      test.skip(true, 'Test auth endpoint not available');
    }
  });

  test('E2E-A11Y-001: main pages, light theme', async ({ page }, testInfo) => {
    await runSuite(page, testInfo, 'light');
  });

  test('E2E-A11Y-002: main pages, dark theme', async ({ page }, testInfo) => {
    await runSuite(page, testInfo, 'dark');
  });
});

/**
 * The component page holds every component of the rebuilt UI, so it is held to the final
 * standard from the start: any violation fails, whatever A11Y_STRICT says. A component that
 * passes here does not add violations to the pages that use it.
 */
test.describe('Accessibility: component page', () => {
  for (const [id, theme] of [['003', 'light'], ['004', 'dark']] as const) {
    test(`E2E-A11Y-${id}: /dev/ui, ${theme} theme`, async ({ page }, testInfo) => {
      await setTheme(page, theme);
      const result = await scan(page, 'component-page', '/dev/ui');

      await testInfo.attach(`a11y-dev-ui-${theme}.json`, {
        body: JSON.stringify(result, null, 2),
        contentType: 'application/json',
      });
      const detail = result.violations.map((v) => `${v.id}(${v.impact ?? 'n/a'})x${v.nodes}: ${v.help}`);
      expect(detail, 'WCAG 2.2 AA violations on /dev/ui').toEqual([]);
    });
  }

  // Components that only exist after an action are scanned in that state
  for (const [id, theme] of [['005', 'light'], ['006', 'dark']] as const) {
    test(`E2E-A11Y-${id}: /dev/ui with notifications open, ${theme} theme`, async ({ page }) => {
      await setTheme(page, theme);
      await page.goto('/dev/ui');
      await page.waitForLoadState('networkidle');

      // One of each kind; keyboard focus spreads the stack out so every one is readable
      await page.getByTestId('dev-toast-warning').click();
      await page.getByTestId('dev-toast-many').click();
      const region = page.getByTestId('toast-region');
      await expect(region.getByTestId('toast-title')).toHaveCount(4);
      await region.getByRole('button', { name: '關閉通知' }).first().focus();
      await page.waitForTimeout(800);

      const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();
      const detail = results.violations.map((v) => `${v.id}(${v.impact ?? 'n/a'})x${v.nodes.length}: ${v.help}`);
      expect(detail, 'WCAG 2.2 AA violations on /dev/ui with notifications').toEqual([]);
    });
  }

  for (const [id, theme] of [['007', 'light'], ['008', 'dark']] as const) {
    test(`E2E-A11Y-${id}: /dev/ui with a menu, a sheet and a dialog open, ${theme} theme`, async ({ page }) => {
      await setTheme(page, theme);
      await page.goto('/dev/ui');
      await page.waitForLoadState('networkidle');
      const violations = async (state: string) => {
        await page.waitForTimeout(700); // arrival transitions: colours are scanned at rest
        const results = await new AxeBuilder({ page }).withTags(WCAG_TAGS).analyze();
        return results.violations.map((v) => `${state}: ${v.id}(${v.impact ?? 'n/a'})x${v.nodes.length}: ${v.help}`);
      };
      const found: string[] = [];

      await page.getByTestId('dev-menu-button').click();
      await expect(page.getByTestId('dev-menu-list')).toBeVisible();
      found.push(...(await violations('menu open')));
      await page.keyboard.press('Escape');

      await page.getByTestId('dev-sheet-open').click();
      await expect(page.getByTestId('dev-sheet')).toBeVisible();
      found.push(...(await violations('sheet open')));

      // The dialog over the sheet, as when deleting from an edit form
      await page.getByTestId('dev-sheet-menu-button').click();
      await page.getByTestId('dev-sheet-menu-list').locator('[data-value="delete"]').click();
      await expect(page.getByTestId('dev-dialog')).toHaveAttribute('data-state', 'open');
      found.push(...(await violations('dialog over sheet')));

      expect(found, 'WCAG 2.2 AA violations on /dev/ui with layers open').toEqual([]);
    });
  }
});
