import type { Locator, Page } from '@playwright/test';
import { test, expect, prepareContext } from '../fixtures/test';
import { authenticateTestUser, uniqueEmail } from '../fixtures/auth-helper';

/**
 * The pages outside the app: the landing page, signing in and the error page
 * (templates/index.html, login.html, error/error.html; components/public.css).
 *
 * Only the landing page has a script of its own: the film of what a trip holds
 * (js/pages/home.js, components/reel.css). What the error page says for each status, and
 * when trying again is offered, are unit tests (ErrorPageTest, HomeControllerTest): a
 * failure on the server's side cannot be caused from here.
 *
 * - E2E-PUB-001: the landing page leads to signing in and to the sample trip
 * - E2E-PUB-002: the name on the board runs to its letters once
 * - E2E-PUB-003: someone signed in is led to their trips
 * - E2E-PUB-004: the landing page at phone and at desktop width
 * - E2E-PUB-005: the landing page loads nothing from outside but its fonts
 * - E2E-PUB-006: the sign-in page says what brought the person there, and which browsers work
 * - E2E-PUB-007: an address that does not exist
 * - E2E-PUB-008: an address in the wrong form
 * - E2E-PUB-009: an address that does not exist, for someone not signed in: 404, not the sign-in page
 * - E2E-PUB-010: the three pages without JavaScript
 * - E2E-PUB-011: an address that has a page still leads to signing in
 * - E2E-PUB-012: the film shows one part at a time, goes on by itself, and a part can be chosen;
 *   under the parts runs one route, and a plane flies the leg of the part that is showing
 * - E2E-PUB-013: the film can be stopped; stopped, nothing on the page moves
 * - E2E-PUB-014: with reduced motion the film is five still pictures and does not go on by itself
 */

const cells = (flap: Locator) =>
  flap.locator('.ui-flap').evaluateAll((all) => all.map((cell) => (cell as HTMLElement).dataset.c).join(''));

async function sideways(page: Page): Promise<number> {
  return page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
}

/** How many keyframe animations the page has (a change of colour is not movement) */
const moving = () => document.getAnimations().filter((animation) => animation instanceof CSSAnimation).length;

test.describe('Landing page', () => {
  test('E2E-PUB-001: the landing page leads to signing in and to the sample trip', async ({ page }) => {
    await page.goto('/');

    await expect(page).toHaveTitle(/ - Plan Pin$/);
    await expect(page.getByRole('heading', { level: 1 })).toHaveText('一群人出門，看同一份行程');
    // The name is words for a screen reader; the cells are a picture of it, hidden from one
    const brand = page.getByTestId('home-brand');
    await expect(brand.locator(':scope > .sr-only')).toHaveText('Plan Pin');
    await expect(brand.locator(':scope > [aria-hidden="true"] wego-flap')).toHaveAttribute('value', 'PLAN·PIN');
    await expect(page.locator('h1')).toHaveCount(1);

    const signIn = page.getByTestId('auth-google-login');
    await expect(signIn).toHaveText('使用 Google 帳號登入');
    await expect(signIn).toHaveAttribute('href', '/oauth2/authorization/google');
    await expect(page.getByTestId('home-trips')).toHaveCount(0);

    // What a trip holds: five parts, each with a sentence (all five are in the page, also
    // while the film shows one of them)
    await expect(page.getByTestId('home-parts').locator('li')).toHaveCount(5);
    await expect(page.getByTestId('home-parts').locator('li .home-in__text')).toHaveCount(5);
    await expect(page.getByTestId('home-parts')).toContainText('路線');
    await expect(page.getByTestId('home-parts')).toContainText('花費');
    await expect(page.getByTestId('home-parts')).toContainText('待辦');
    await expect(page.getByTestId('home-parts')).not.toContainText(/分帳|代辦/);

    // Beside the board there is the film and nothing else: the sample trip is not shown as
    // a card, the board's link leads to it
    await expect(page.getByTestId('home-sample')).toHaveCount(0);
    await expect(page.locator('.ui-pass')).toHaveCount(0);
    const sample = page.getByTestId('home-demo-link');
    await expect(sample).toHaveText('先看範例行程');
    await expect(sample).toHaveAttribute('href', '/demo/trip');

    await sample.click();
    await expect(page).toHaveURL(/\/demo\/trip$/);
    await expect(page.getByTestId('trip-title')).not.toBeEmpty();
    await expect(page.getByTestId('demo-note')).toBeVisible();
  });

  test('E2E-PUB-002: the name on the board runs to its letters once', async ({ page }) => {
    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');

    await expect(page.locator('wego-flap')).toHaveCount(1);
    await expect(page.locator('wego-flap[autoplay]')).toHaveCount(1);
    const flap = page.getByTestId('home-brand').locator('wego-flap');
    await expect(flap.locator('.ui-flaps')).toHaveAttribute('aria-hidden', 'true');
    await expect(flap.locator('.ui-flap')).toHaveCount(8);
    // The cells run through other letters and stop on the name
    await expect.poll(() => cells(flap)).toBe('PLAN·PIN');
    // Between the two words is the lamp, not a character: both halves of that cell draw it
    const lamp = flap.locator('.ui-flap[data-c="·"]');
    await expect(lamp).toHaveCount(1);
    await expect(lamp.locator('.ui-flap__top > i')).toHaveAttribute('data-lamp', '');
    await expect(lamp.locator('.ui-flap__bottom > i')).toHaveAttribute('data-lamp', '');
    await expect(flap.locator('.ui-flap:not([data-c="·"]) i[data-lamp]')).toHaveCount(0);
  });

  test('E2E-PUB-002b: with reduced motion the name is there at once', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');

    const flap = page.getByTestId('home-brand').locator('wego-flap');
    expect(await cells(flap)).toBe('PLAN·PIN');
    await expect(flap.locator('.ui-flap[data-c="·"] .ui-flap__top > i')).toHaveAttribute('data-lamp', '');
    expect(await flap.locator('.ui-flap [style*="transform"]').count()).toBe(0);
  });

  test('E2E-PUB-012: the film shows one part at a time, goes on by itself, and a part can be chosen', async ({ page }) => {
    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');
    const reel = page.getByTestId('home-reel');
    const stage = page.getByTestId('home-reel-stage');
    const scene = (name: string) => stage.locator(`[data-scene="${name}"]`);
    const sentence = (name: string) => page.locator(`[data-part="${name}"] .home-in__text`);

    // The scenes are decoration: the words are in the list
    await expect(stage).toBeVisible();
    await expect(stage).toHaveAttribute('aria-hidden', 'true');
    await expect(stage.locator('[data-scene]')).toHaveCount(5);
    expect(await stage.locator('[fill^="#"], [stroke^="#"], [style]').count()).toBe(0);

    // Each part is a button; the first one is showing
    const tabs = reel.locator('button[data-reel-tab]');
    await expect(tabs).toHaveCount(5);
    await expect(tabs).toHaveText(['路線', '花費', '文件', '待辦', '助手']);
    for (const box of await tabs.evaluateAll((all) => all.map((tab) => tab.getBoundingClientRect().height))) {
      expect(box).toBeGreaterThanOrEqual(44);
    }
    await expect(reel).toHaveAttribute('data-scene', 'route');
    await expect(page.getByTestId('home-reel-tab-route')).toHaveAttribute('aria-current', 'true');
    await expect(scene('route')).toBeVisible();
    await expect(scene('expense')).toBeHidden();
    await expect(sentence('route')).toHaveCSS('opacity', '1');
    await expect(sentence('expense')).toHaveCSS('opacity', '0');

    // A scene moves: something in it is running shortly after it shows
    expect(await scene('route').evaluate((svg) => svg.getAnimations({ subtree: true }).length)).toBeGreaterThan(5);

    // Under the parts runs one route: a leg for each, every leg starting where the one before
    // ends, drawn in the page's own pixels. It is a picture: the words are the buttons
    const legs = reel.locator('.reel__leg');
    await expect(legs).toHaveCount(5);
    expect(await legs.evaluateAll((all) => all.every((leg) => leg.getAttribute('aria-hidden') === 'true'))).toBe(true);
    const edges = await legs.evaluateAll((all) => all.map((leg) => {
      const box = leg.getBoundingClientRect();
      return [box.left, box.right];
    }));
    for (let index = 0; index < edges.length - 1; index += 1) {
      expect(Math.abs(edges[index][1] - edges[index + 1][0])).toBeLessThan(0.5);
    }
    const drawnAsWide = () => legs.evaluateAll((all) => all.every((leg) => {
      const way = leg.querySelector('.reel__way')?.getAttribute('d') ?? '';
      // M0 y Q cx cy x y: the fourth number is where the leg ends
      const end = Number(way.split(/[ MQ]/).filter(Boolean)[4]);
      return Math.abs(end - leg.getBoundingClientRect().width) < 0.1;
    }));
    expect(await drawnAsWide()).toBe(true);
    // Over and under by turns
    expect(await legs.evaluateAll((all) => all.map((leg) => {
      const numbers = (leg.querySelector('.reel__way')?.getAttribute('d') ?? '').split(/[ MQ]/).filter(Boolean).map(Number);
      return numbers[3] < numbers[1] ? 'over' : 'under';
    }))).toEqual(['over', 'under', 'over', 'under', 'over']);
    // One plane, on the leg of the part that is showing, and it flies
    const shown = (selector: string) => reel.locator(selector).evaluateAll((all) => all.map((one) => getComputedStyle(one).opacity).join(' '));
    await expect.poll(() => shown('.reel__plane')).toBe('1 0 0 0 0');
    await expect.poll(() => shown('.reel__flown')).toBe('1 0 0 0 0');
    const plane = page.getByTestId('home-reel-tab-route').locator('.reel__plane');
    const along = () => plane.evaluate((one) => parseFloat(getComputedStyle(one).offsetDistance));
    const from = await along();
    await expect.poll(async () => (await along()) - from).toBeGreaterThan(0);
    // The plane is where the flown line ends, all the way: at the start, on the way and at
    // the stop it flies to (held at each moment; how far apart they are, in pixels)
    const apart = (part: number) => page.getByTestId('home-reel-tab-route').evaluate((tab, at) => {
      const held = tab.getAnimations({ subtree: true }).filter((one) => /^reel-(fly|flown|climb)$/.test((one as CSSAnimation).animationName));
      for (const one of held) {
        one.pause();
        one.currentTime = Number(one.effect?.getComputedTiming().duration) * at;
      }
      const flown = tab.querySelector('.reel__flown') as SVGPathElement;
      const done = 1 - parseFloat(getComputedStyle(flown).strokeDashoffset);
      const end = flown.getPointAtLength(flown.getTotalLength() * done).matrixTransform(flown.getScreenCTM()!);
      const box = tab.querySelector('.reel__plane')!.getBoundingClientRect();
      const gap = Math.hypot(box.left + box.width / 2 - end.x, box.top + box.height / 2 - end.y);
      for (const one of held) one.play();
      return gap;
    }, part);
    for (const part of [0.02, 0.3, 0.5, 0.85, 0.99]) {
      expect(await apart(part), `at ${part} of the leg`).toBeLessThan(1.5);
    }

    // Choosing a part shows its scene and its sentence
    await page.getByTestId('home-reel-tab-todo').click();
    await expect(reel).toHaveAttribute('data-scene', 'todo');
    await expect(page.getByTestId('home-reel-tab-todo')).toHaveAttribute('aria-current', 'true');
    await expect(reel.locator('[aria-current="true"]')).toHaveCount(1);
    await expect(scene('todo')).toBeVisible();
    await expect(scene('route')).toBeHidden();
    await expect(sentence('todo')).toHaveCSS('opacity', '1');
    await expect(sentence('route')).toHaveCSS('opacity', '0');
    // The route has been flown up to that part; the plane is on its leg
    await expect.poll(() => shown('.reel__flown')).toBe('1 1 1 1 0');
    await expect.poll(() => shown('.reel__plane')).toBe('0 0 0 1 0');

    // It goes on by itself (the pointer leaves the chapters first: over them it waits), and
    // after the last part comes the first. Faster than for a person, so the test is short.
    await page.mouse.move(2, 2);
    await expect(reel).toHaveAttribute('data-playing', '');
    await reel.evaluate((element) => (element as HTMLElement).style.setProperty('--reel-ms', '500ms'));
    await page.getByTestId('home-reel-tab-todo').click();
    await page.mouse.move(2, 2);
    await expect(reel).toHaveAttribute('data-scene', 'assistant');
    await expect(reel).toHaveAttribute('data-scene', 'route');
    expect(await sideways(page)).toBe(0);

    // In a window of another width the route is drawn again: the legs still meet
    const size = page.viewportSize();
    if (size) {
      await page.setViewportSize({ width: size.width - 40, height: size.height });
      await expect.poll(drawnAsWide).toBe(true);
      expect(await sideways(page)).toBe(0);
    }
  });

  test('E2E-PUB-013: the film can be stopped; stopped, nothing on the page moves', async ({ page, browserName }) => {
    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');
    const reel = page.getByTestId('home-reel');
    const pause = page.getByTestId('home-reel-pause');
    // Off screen it waits (on a phone the film is below the first screen)
    await page.getByTestId('home-reel-stage').scrollIntoViewIfNeeded();
    await expect(reel).toHaveAttribute('data-playing', '');
    await expect(pause).toHaveAccessibleName('暫停自動播放');
    const target = (await pause.evaluate((button) => {
      const area = getComputedStyle(button, '::after');
      return parseFloat(area.width);
    }));
    expect(target).toBeGreaterThanOrEqual(44);

    await pause.click();
    await expect(reel).not.toHaveAttribute('data-playing');
    await expect(pause).toHaveAccessibleName('繼續自動播放');
    await page.mouse.move(2, 2);

    // The scene that is showing plays to its end (under five seconds) and then nothing runs;
    // the film has not gone on
    await expect
      .poll(() => page.evaluate(() => document.getAnimations().filter((a) => a.playState === 'running').length), { timeout: 8000 })
      .toBe(0);
    await page.waitForTimeout(3200);
    await expect(reel).toHaveAttribute('data-scene', 'route');

    // A part can still be chosen while it is stopped, and stays
    await page.getByTestId('home-reel-tab-document').click();
    await expect(reel).toHaveAttribute('data-scene', 'document');
    await expect(reel).not.toHaveAttribute('data-playing');

    await pause.click();
    await expect(pause).toHaveAccessibleName('暫停自動播放');
    await page.mouse.move(2, 2);
    await expect(reel).toHaveAttribute('data-playing', '');

    // With the keyboard on one of its controls it waits; it goes on when the focus leaves
    // (Safari's Tab stops only at fields; with Option it stops at every control)
    const tab = browserName === 'webkit' ? 'Alt+Tab' : 'Tab';
    await pause.focus();
    await page.keyboard.press(`Shift+${tab}`);
    await page.keyboard.press(tab);
    await expect(pause).toBeFocused();
    await expect(reel).not.toHaveAttribute('data-playing');
    await pause.evaluate((button) => (button as HTMLElement).blur());
    await expect(reel).toHaveAttribute('data-playing', '');
  });

  test('E2E-PUB-014: with reduced motion the film is five still pictures and does not go on by itself', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');
    const reel = page.getByTestId('home-reel');

    await expect(reel).toHaveAttribute('data-ready', '');
    await expect(reel).not.toHaveAttribute('data-playing');
    // Nothing goes on by itself, so there is nothing to stop
    await expect(page.getByTestId('home-reel-pause')).toBeHidden();
    expect(await page.evaluate(moving)).toBe(0);
    // The picture is the end of the scene: the order after the drag, the line drawn
    const stage = page.getByTestId('home-reel-stage');
    await expect(stage.locator('[data-scene="route"]')).toBeVisible();
    await expect(stage.locator('[data-scene="route"] .rs-route__way--new')).toHaveCSS('stroke-dashoffset', '0px');
    await expect(stage.locator('[data-scene="route"] .rs-route__way--old')).toHaveCSS('opacity', '0');
    // The route under the parts is still too: the plane over the middle of its part, half
    // of that leg flown
    const leg = page.getByTestId('home-reel-tab-route').locator('.reel__leg');
    await expect(leg.locator('.reel__plane')).toHaveCSS('offset-distance', '50%');
    await expect(leg.locator('.reel__plane')).toHaveCSS('opacity', '1');
    await expect(leg.locator('.reel__flown')).toHaveCSS('stroke-dashoffset', /^0\.5(px)?$/);

    await page.waitForTimeout(1200);
    await expect(reel).toHaveAttribute('data-scene', 'route');
    await page.getByTestId('home-reel-tab-expense').click();
    await expect(reel).toHaveAttribute('data-scene', 'expense');
    await expect(stage.locator('[data-scene="expense"]')).toBeVisible();
    expect(await page.evaluate(moving)).toBe(0);
  });

  test('E2E-PUB-003: someone signed in is led to their trips', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('pub-home'), name: '小明' });
    await page.goto('/');

    await expect(page.getByTestId('auth-google-login')).toHaveCount(0);
    const trips = page.getByTestId('home-trips');
    await expect(trips).toHaveText('回到我的行程');
    await trips.click();
    await expect(page).toHaveURL(/\/trips$/);
  });

  test('E2E-PUB-004: the landing page at phone and at desktop width', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 844 });
    await page.goto('/');
    expect(await sideways(page)).toBe(0);
    const board = page.getByTestId('home-board');
    const film = page.getByTestId('home-parts');
    const stage = page.getByTestId('home-reel-stage');
    /** The screen keeps the proportions its scenes are drawn in (360 by 220), at any width */
    const proportions = async () => {
      const box = (await stage.boundingBox())!;
      return box.width / box.height;
    };
    let boardBox = (await board.boundingBox())!;
    let filmBox = (await film.boundingBox())!;
    // One column: the board, then the film. Both ways in are on the first screen
    expect(filmBox.y).toBeGreaterThanOrEqual(boardBox.y + boardBox.height);
    expect(await proportions()).toBeCloseTo(360 / 220, 1);
    for (const id of ['auth-google-login', 'home-demo-link']) {
      const box = (await page.getByTestId(id).boundingBox())!;
      expect(box.y + box.height, id).toBeLessThanOrEqual(844);
      expect(box.height, id).toBeGreaterThanOrEqual(44);
    }

    // Two columns: the film is the whole column beside the board — as wide, as tall, and
    // all of it on the first screen. At 1024px the board is the taller of the two and the
    // film stands in the middle of its card; from 1280px the film's screen sets the height
    for (const [width, height] of [[1024, 768], [1280, 800], [1920, 1080]]) {
      await page.setViewportSize({ width, height });
      expect(await sideways(page), `${width}`).toBe(0);
      boardBox = (await board.boundingBox())!;
      filmBox = (await film.boundingBox())!;
      expect(filmBox.x, `${width}`).toBeGreaterThanOrEqual(boardBox.x + boardBox.width);
      expect(Math.abs(filmBox.y - boardBox.y), `${width}: tops`).toBeLessThan(1);
      expect(Math.abs(filmBox.height - boardBox.height), `${width}: heights`).toBeLessThan(1);
      expect(Math.abs(filmBox.width - boardBox.width), `${width}: widths`).toBeLessThan(1);
      expect(filmBox.y + filmBox.height, `${width}: on the first screen`).toBeLessThanOrEqual(height);
      expect(await proportions(), `${width}`).toBeCloseTo(360 / 220, 1);
      const stageBox = (await stage.boundingBox())!;
      // The screen is as wide as its card allows
      expect(filmBox.width - stageBox.width, `${width}: the screen fills the card`).toBeLessThanOrEqual(34);
      // The name stays on one row of cells
      const rows = await page.getByTestId('home-brand').locator('.ui-flap').evaluateAll(
        (cells) => new Set(cells.map((cell) => Math.round(cell.getBoundingClientRect().y))).size
      );
      expect(rows, `${width}: the name on one row`).toBe(1);
    }
    // The two blocks stand in the middle of a tall window
    const above = boardBox.y;
    const below = 1080 - (await page.getByTestId('home-page').locator('.home-foot').boundingBox())!.y;
    expect(above).toBeGreaterThan(150);
    expect(Math.abs(above - below)).toBeLessThan(80);
  });

  test('E2E-PUB-005: the landing page loads nothing from outside but its fonts', async ({ page, baseURL }) => {
    const own = new URL(baseURL ?? 'http://localhost:8080').host;
    const outside: string[] = [];
    const problems: string[] = [];
    page.on('request', (request) => {
      const url = new URL(request.url());
      if (url.host !== own && !/^fonts\.(googleapis|gstatic)\.com$/.test(url.host)) {
        outside.push(request.url());
      }
    });
    page.on('console', (message) => {
      // WebKit reports the viewport's interactive-widget key, which it does not know, as an error
      if (message.type() === 'error' && !message.text().includes('fonts.g') && !message.text().includes('Viewport argument key')) {
        problems.push(message.text());
      }
    });
    page.on('pageerror', (error) => problems.push(error.message));

    await page.goto('/');
    await page.waitForSelector('html[data-app-js="ready"]');
    await page.waitForLoadState('networkidle');

    expect(outside).toEqual([]);
    expect(problems).toEqual([]);
    // No handlers written into the markup
    expect(await page.locator('[onclick], [onload], [onsubmit]').count()).toBe(0);
  });
});

test.describe('Sign-in page', () => {
  test('E2E-PUB-006: the sign-in page says what brought the person there, and which browsers work', async ({ page }) => {
    await page.goto('/login');

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('登入 Plan Pin');
    // The mark alone leads back to the landing page: the link has its own name, 44px to touch
    const back = page.getByTestId('auth-back-home');
    await expect(back).toHaveAttribute('href', '/');
    await expect(back).toHaveAccessibleName('Plan Pin 首頁');
    await expect(back.locator('svg.ui-mark')).toHaveAttribute('aria-hidden', 'true');
    const mark = await back.boundingBox();
    expect(mark!.width).toBeGreaterThanOrEqual(44);
    expect(mark!.height).toBeGreaterThanOrEqual(44);
    await expect(page.getByTestId('auth-google-login')).toHaveAttribute('href', '/oauth2/authorization/google');
    await expect(page.getByTestId('login-browsers')).toContainText('Safari 16.4、Chrome 111、Firefox 128');
    await expect(page.getByTestId('login-demo-link')).toHaveAttribute('href', '/demo/trip');
    for (const id of ['login-error', 'login-expired', 'login-demo-note']) {
      await expect(page.getByTestId(id)).toHaveCount(0);
    }
    expect(await sideways(page)).toBe(0);

    await page.goto('/login?error=true');
    await expect(page.getByTestId('login-error')).toHaveAttribute('role', 'alert');
    await expect(page.getByTestId('login-error')).toContainText('沒有登入成功');

    await page.goto('/login?expired=true');
    await expect(page.getByTestId('login-expired')).toHaveAttribute('role', 'alert');
    await expect(page.getByTestId('login-expired')).toContainText('登入已經過期');

    await page.goto('/login?demo');
    await expect(page.getByTestId('login-demo-note')).toHaveAttribute('role', 'status');
    await expect(page.getByTestId('login-demo-note')).toContainText('範例行程只能看');

    // The name leads back to the landing page
    const home = page.getByTestId('auth-back-home');
    const box = (await home.boundingBox())!;
    expect(box.height).toBeGreaterThanOrEqual(44);
    await home.click();
    await expect(page).toHaveURL(/\/$/);
    await expect(page.getByTestId('home-board')).toBeVisible();
  });
});

test.describe('Error page', () => {
  test('E2E-PUB-007: an address that does not exist', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('pub-404'), name: '小明' });
    const response = await page.goto('/no-such-page-here');

    expect(response?.status()).toBe(404);
    await expect(page.getByTestId('error-page')).toBeVisible();
    await expect(page.getByTestId('error-title')).toHaveText('找不到這一頁');
    await expect(page.getByTestId('error-text')).not.toBeEmpty();
    await expect(page.getByTestId('error-status')).toHaveText('代碼 404');
    await expect(page).toHaveTitle(/找不到這一頁/);
    // A mistake in the address cannot be tried again; there is no handler in the markup
    await expect(page.getByTestId('error-retry')).toHaveCount(0);
    await expect(page.getByTestId('error-login')).toHaveCount(0);
    expect(await page.locator('[onclick]').count()).toBe(0);
    expect(await sideways(page)).toBe(0);
    // No navigation on this page: the way on is the button
    await expect(page.locator('wego-nav')).toHaveCount(0);

    await page.getByTestId('error-home').click();
    await expect(page).toHaveURL(/\/trips$/);
  });

  test('E2E-PUB-008: an address in the wrong form', async ({ page }) => {
    await authenticateTestUser(page, { email: uniqueEmail('pub-400'), name: '小明' });
    const response = await page.goto('/trips/not-an-id/expenses');

    expect(response?.status()).toBe(400);
    await expect(page.getByTestId('error-title')).toHaveText('這個網址打不開');
    await expect(page.getByTestId('error-status')).toHaveText('代碼 400');
    await expect(page.getByTestId('error-retry')).toHaveCount(0);
    // Nothing from the exception is on the page
    await expect(page.getByTestId('error-page')).not.toContainText(/Exception|UUID|java\.|Failed to convert/);
    await expect(page.getByTestId('error-home')).toHaveAttribute('href', '/trips');
  });

  test('E2E-PUB-009: an address that does not exist, for someone not signed in', async ({ page }) => {
    const response = await page.goto('/no-such-page-here');

    // Told straight away, not after signing in
    expect(response?.status()).toBe(404);
    await expect(page).toHaveURL(/\/no-such-page-here$/);
    await expect(page.getByTestId('error-title')).toHaveText('找不到這一頁');
    await expect(page.getByTestId('error-status')).toHaveText('代碼 404');

    // The way on leads to the sign-in page, and from there nowhere unexpected:
    // the address that failed was not kept as the place to return to
    await expect(page.getByTestId('error-home')).toHaveAttribute('href', '/trips');
    await page.getByTestId('error-home').click();
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByTestId('auth-google-login')).toBeVisible();
  });

  test('E2E-PUB-011: an address that has a page still leads to signing in', async ({ page }) => {
    // Whether or not this trip exists is not something a visitor is told
    for (const path of [
      '/trips',
      '/trips/00000000-0000-0000-0000-000000000000',
      '/trips/00000000-0000-0000-0000-000000000000/expenses',
      '/invite/not-a-real-token',
      '/profile',
    ]) {
      const response = await page.goto(path);
      expect(response?.status(), path).toBe(200);
      await expect(page, path).toHaveURL(/\/login$/);
      await expect(page.getByTestId('auth-google-login')).toBeVisible();
    }
  });
});

test.describe('Without JavaScript', () => {
  test('E2E-PUB-010: the three pages without JavaScript', async ({ browser, baseURL }) => {
    const plain = await browser.newContext({ baseURL, javaScriptEnabled: false, reducedMotion: 'reduce' });
    await prepareContext(plain);
    const page = await plain.newPage();
    try {
      await page.goto('/');
      // The name is plain text in the same place
      await expect(page.getByTestId('home-brand').locator('wego-flap')).toHaveText('PLAN·PIN');
      await expect(page.getByTestId('home-brand').locator(':scope > .sr-only')).toHaveText('Plan Pin');
      await expect(page.getByTestId('home-brand')).toBeVisible();
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      await expect(page.getByTestId('home-demo-link')).toBeVisible();
      // What a trip holds is the list of its five parts: no film, nothing to press
      await expect(page.getByTestId('home-reel-stage')).toBeHidden();
      await expect(page.getByTestId('home-reel-pause')).toBeHidden();
      await expect(page.getByTestId('home-parts').locator('button:visible')).toHaveCount(0);
      for (const part of ['route', 'expense', 'document', 'todo', 'assistant']) {
        await expect(page.locator(`[data-part="${part}"] .home-in__name`)).toBeVisible();
        await expect(page.locator(`[data-part="${part}"] .home-in__text`)).toBeVisible();
      }
      await page.getByTestId('home-demo-link').click();
      await expect(page).toHaveURL(/\/demo\/trip$/);
      await expect(page.getByTestId('trip-title')).toBeVisible();

      await page.goto('/login?expired=true');
      await expect(page.getByTestId('login-expired')).toBeVisible();
      await expect(page.getByTestId('auth-google-login')).toBeVisible();

      // An address with nothing behind it: the error page, and its way on works
      // (no session id is written into the link)
      await page.goto('/no-such-page-here');
      await expect(page.getByTestId('error-title')).toHaveText('找不到這一頁');
      await expect(page.getByTestId('error-home')).toHaveAttribute('href', '/trips');
      await page.getByTestId('error-home').click();
      await expect(page).toHaveURL(/\/login$/);
    } finally {
      await plain.close();
    }
  });
});
