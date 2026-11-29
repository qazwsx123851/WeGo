import { addStyles, expect, prepareContext, test } from '../fixtures/test';
import type { Page } from '@playwright/test';
import { authenticateTestUser, isTestAuthAvailable } from '../fixtures/auth-helper';
import { createTestTrip, createTestActivity, createTestTodo } from '../fixtures/test-setup';

/**
 * Visual baseline — screenshots of the 12 main pages at 390px, 1280px and 1440px, light and dark.
 *
 * Used by the UI refactor (openspec/changes/ui-refactor/tasks.md 1.1.2, 1.4.8, 1.9.1) to prove
 * that a build change did not alter how pages look.
 *
 * Skipped unless VISUAL_BASELINE=1, so it never runs as part of `npm test`.
 *
 *   # 1. Record (on a freshly started server, nothing else running against it)
 *   VISUAL_BASELINE=1 npx playwright test tests/visual-baseline.spec.ts --project=chromium --update-snapshots
 *
 *   # 2. Compare after a change (restart the server first so the data is the same)
 *   VISUAL_BASELINE=1 npx playwright test tests/visual-baseline.spec.ts --project=chromium
 *
 * Snapshots live in tests/visual-baseline.spec.ts-snapshots/ (git-ignored; regenerate from the
 * baseline commit recorded in openspec/changes/ui-refactor/baseline.md).
 *
 * The H2 database of the e2e profile is in-memory: restart the server before each run, otherwise
 * trips created by earlier runs show up on the trip list.
 *
 * What keeps two runs identical:
 * - Reduced motion is emulated. The landing page plays a looping scene and the theme switch
 *   has a running SVG animation; neither stops for `animations: 'disabled'`, both stop for
 *   reduced motion.
 * - Content that depends on when the test ran is masked: greeting, countdown, forecast,
 *   the invite token, the theme switch and the activity's created/updated times.
 * Pages still show the trip's dates relative to today in places, so record and compare on
 * the same day.
 *
 * VISUAL_HIDE_NAV=1 takes the screenshots without the navigation bar. Use it for a change to
 * the navigation itself: record with it before the change, compare with it after, and what
 * differs is page content the change should not have touched. Then record again without it.
 */

const ENABLED = process.env.VISUAL_BASELINE === '1';
const HIDE_NAV = process.env.VISUAL_HIDE_NAV === '1';
const HIDE_NAV_CSS =
  'wego-nav, [data-testid="nav-global"], [data-testid="nav-trip"] { visibility: hidden !important; }';

const WIDTHS = [
  { name: '390', width: 390, height: 844 },
  { name: '1280', width: 1280, height: 800 },
  // The widest of the widths every page is looked at (docs/ui-design-guide.md); from 1280px
  // the details and the members stand beside the page (dock.spec.ts)
  { name: '1440', width: 1440, height: 900 },
];
const THEMES = ['light', 'dark'] as const;

// Fixed data so two runs render the same content
const TRIP = {
  title: 'Visual Baseline 東京五日',
  description: '截圖基準用的行程',
  startDate: '2027-03-15',
  endDate: '2027-03-19',
};

async function settle(page: Page): Promise<void> {
  await page.waitForLoadState('networkidle');
  await page.evaluate(() => document.fonts.ready);
  // Entrance animations driven by JS are not covered by `animations: 'disabled'`
  await page.waitForTimeout(1200);
}

test.describe('Visual baseline', () => {
  test.skip(!ENABLED, 'Set VISUAL_BASELINE=1 to record or compare screenshots');
  test.describe.configure({ mode: 'serial' });
  test.setTimeout(300000);

  test('main pages at 390px, 1280px and 1440px, light and dark', async ({ browser }, testInfo) => {
    // The spec sets both widths itself, so another project adds nothing. A first run under a
    // new project would also save its own snapshots and later runs would compare against those.
    test.skip(testInfo.project.name !== 'chromium', 'Runs in the chromium project only');

    const context = await browser.newContext({ viewport: { width: 1280, height: 800 } });
    await prepareContext(context);
    const page = await context.newPage();

    if (!(await isTestAuthAvailable(page))) {
      test.skip(true, 'Test auth endpoint not available');
    }

    await authenticateTestUser(page);
    const tripId = await createTestTrip(page, TRIP);
    await createTestActivity(page, tripId, { placeName: '淺草寺', notes: '雷門集合' });
    await createTestTodo(page, tripId, '訂機票');
    await createTestTodo(page, tripId, '換日幣');

    await page.goto(`/trips/${tripId}/activities`);
    await page.waitForLoadState('networkidle');
    const activityId = await page
      .getByTestId('route-stop')
      .first()
      .getAttribute('data-id')
      .catch(() => null);

    const pages: [string, string][] = [
      ['01-landing', '/'],
      ['03-trip-list', '/trips'],
      ['04-trip-overview', `/trips/${tripId}`],
      ['05-activity-list', `/trips/${tripId}/activities`],
      ['06-activity-detail', activityId ? `/trips/${tripId}/activities/${activityId}` : ''],
      ['07-expense-list', `/trips/${tripId}/expenses`],
      ['08-settlement', `/trips/${tripId}/settlement`],
      ['09-todo-list', `/trips/${tripId}/todos`],
      ['10-document-list', `/trips/${tripId}/documents`],
      ['11-members', `/trips/${tripId}/members`],
      ['12-profile', '/profile'],
    ];

    for (const theme of THEMES) {
      await page.emulateMedia({ colorScheme: theme, reducedMotion: 'reduce' });
      await page.goto('/profile');
      await page.evaluate((value) => localStorage.setItem('theme', value), theme);

      for (const size of WIDTHS) {
        await page.setViewportSize({ width: size.width, height: size.height });

        for (const [name, path] of pages) {
          if (!path) continue;
          await test.step(`${name} ${size.name}px ${theme}`, async () => {
            await page.goto(path);
            await settle(page);
            if (HIDE_NAV) await addStyles(page, HIDE_NAV_CSS);
            await expect.soft(page).toHaveScreenshot(`${name}-${size.name}-${theme}.png`, {
              fullPage: true,
              animations: 'disabled',
              // Content that differs between runs (see the file comment)
              mask: [
                page.getByTestId('member-invite-link'),
                page.getByTestId('trip-list-greeting'),
                page.getByTestId('trip-card-tag'),
                // The sample trip on the landing page moves with the day
                page.getByTestId('home-sample-card'),
                page.getByTestId('trip-stat-lead'),
                page.getByTestId('trip-weather'),
                page.getByTestId('route-weather'),
                page.getByTestId('profile-email'),
              ],
              // Two runs of the same build differ by up to ~0.05% of the pixels on a few
              // pages (antialiasing). A real change moves far more.
              maxDiffPixelRatio: 0.001,
            });
          });
        }
      }
    }

    await context.close();
  });
});
