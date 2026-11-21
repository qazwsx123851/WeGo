import type { Page } from '@playwright/test';
import { test, expect } from '../fixtures/test';

/**
 * Components of the rebuilt UI, on the component page /dev/ui (UI refactor phase 2).
 *
 * /dev/ui renders every fragment and custom element with the real templates and bundle, so
 * what passes here is what pages get. The page needs no login.
 *
 * Test ID mapping:
 * - E2E-UI-001: the component page renders in the rebuilt UI's scope, without errors
 * - E2E-UI-002: every icon comes from the sprite and is drawn at the three sizes
 * - E2E-UI-010: a layer isolates the page, traps Tab, and gives focus back (lib/focus.js)
 * - E2E-UI-011: layers stack; Esc reaches the top one only
 * - E2E-UI-012: closing a layer whose opener is gone puts focus on the page content
 * - E2E-UI-013: announcements reach the live region, also the same sentence twice
 * - E2E-UI-020: a success notification closes by itself; the pointer on it pauses the countdown
 * - E2E-UI-021: an error stays, is an alert, and closes with its button
 * - E2E-UI-022: notifications stack, spread out on focus, and at most four are kept (errors last)
 * - E2E-UI-023: a notification is swiped away sideways; a short drag springs back
 * - E2E-UI-024: notifications sit top centre on a phone and top right on a desktop
 * - E2E-UI-025: the older `Toast` global shows the same notification and splits its text
 * - E2E-UI-026: with reduced motion a notification is removed at once
 * - E2E-UI-027: notifications stay usable while a layer is open; the demo buttons work
 */

type ToastOptions = {
  type?: 'success' | 'error' | 'warning' | 'info';
  title: string;
  message?: string;
  duration?: number;
};
type Ui = {
  announce: (text: string) => void;
  toast: (options: ToastOptions) => HTMLElement;
  openLayer: (
    element: HTMLElement,
    options?: { onEscape?: () => void; returnTo?: Element | null }
  ) => { close: (options?: { restoreFocus?: boolean }) => void };
};
declare global {
  interface Window {
    WeGo: { ui: Ui };
    Toast: {
      success: (message: string, duration?: number) => HTMLElement;
      error: (message: string, duration?: number) => HTMLElement;
      dismiss: (element: HTMLElement) => void;
    };
    __layers: Record<string, { close: (options?: { restoreFocus?: boolean }) => void }>;
    __escapes: string[];
  }
}

async function openComponentPage(page: Page): Promise<void> {
  await page.goto('/dev/ui');
  await expect(page.locator('html')).toHaveAttribute('data-app-js', 'ready');
}

/** Adds a layer with two buttons to <body> (not opened yet). */
async function addLayer(page: Page, id: string): Promise<void> {
  await page.evaluate((layerId) => {
    const layer = document.createElement('div');
    layer.id = layerId;
    layer.tabIndex = -1;
    layer.setAttribute('role', 'dialog');
    layer.setAttribute('aria-modal', 'true');
    layer.setAttribute('aria-label', `Test layer ${layerId}`);
    layer.style.cssText = 'position:fixed;inset:auto 0 0 0;padding:16px;background:Canvas;z-index:60';
    layer.innerHTML = `<button id="${layerId}-a">A</button><button id="${layerId}-b">B</button>`;
    document.body.appendChild(layer);
  }, id);
}

/** Opens the layer from the element that has focus now; Esc is recorded in window.__escapes. */
async function openLayer(page: Page, id: string): Promise<void> {
  await page.evaluate((layerId) => {
    window.__layers ??= {};
    window.__escapes ??= [];
    window.__layers[layerId] = window.WeGo.ui.openLayer(document.getElementById(layerId)!, {
      onEscape: () => window.__escapes.push(layerId),
    });
  }, id);
}

const activeId = (page: Page) => page.evaluate(() => document.activeElement?.id ?? '');
const isInert = (page: Page, selector: string) =>
  page.evaluate((s) => (document.querySelector(s) as HTMLElement).inert, selector);

test.describe('Component page', () => {
  test('E2E-UI-001: renders in the rebuilt UI scope, without errors', async ({ page }) => {
    const problems: string[] = [];
    page.on('pageerror', (error) => problems.push(`pageerror: ${error.message}`));
    page.on('console', (msg) => {
      if (msg.type() !== 'error') return;
      // WebKit reports the viewport key `interactive-widget` (fragments/head.html) as
      // unknown. Chrome and Firefox use it to resize the page for the on-screen keyboard;
      // Safari ignores it, which is the intended result there.
      if (/interactive-widget/.test(msg.text())) return;
      problems.push(`console: ${msg.text()}`);
    });

    await openComponentPage(page);

    await expect(page.locator('html')).toHaveAttribute('data-ui', 'v3');
    await expect(page.getByTestId('dev-ui')).toBeVisible();
    await expect(page.getByRole('heading', { level: 1, name: '元件頁' })).toBeVisible();
    // No horizontal scrolling at this width
    expect(await page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth)).toBe(true);
    // Body text is 16px in the new scale
    expect(await page.evaluate(() => getComputedStyle(document.body).fontSize)).toBe('16px');

    expect(problems).toEqual([]);
  });

  test('E2E-UI-002: icons come from the sprite, at three sizes', async ({ page }) => {
    const spriteResponses: number[] = [];
    page.on('response', (response) => {
      if (/\/images\/icons(-[0-9a-f]+)?\.svg/.test(response.url())) spriteResponses.push(response.status());
    });

    await openComponentPage(page);

    const icons = page.getByTestId('dev-icon');
    expect(await icons.count()).toBeGreaterThanOrEqual(30);

    // Every icon is drawn: its <use> resolved to a shape with a size
    const undrawn = await icons.evaluateAll((items) =>
      items
        .filter((item) => {
          const use = item.querySelector('use') as SVGUseElement | null;
          if (!use) return true;
          const box = use.getBBox();
          return box.width === 0 || box.height === 0;
        })
        .map((item) => item.textContent?.trim())
    );
    expect(undrawn).toEqual([]);

    expect(spriteResponses.length).toBeGreaterThan(0);
    expect(spriteResponses.every((status) => status === 200 || status === 304)).toBe(true);

    const sizes = await page
      .locator('#icons p svg.ui-icon')
      .evaluateAll((items) => items.map((item) => Math.round(item.getBoundingClientRect().width)));
    expect(sizes).toEqual([16, 20, 24]);
  });
});

test.describe('Layers (lib/focus.js)', () => {
  test('E2E-UI-010: isolates the page, traps Tab, gives focus back', async ({ page }) => {
    await openComponentPage(page);
    await addLayer(page, 'layer1');

    const opener = page.getByTestId('dev-link-colours');
    await opener.focus();
    await openLayer(page, 'layer1');

    // Focus moved in; the page behind cannot be used; notifications and announcements can
    expect(await activeId(page)).toBe('layer1-a');
    expect(await isInert(page, '#main-content')).toBe(true);
    expect(await isInert(page, '#toast-container')).toBe(false);
    expect(await isInert(page, '#live-region')).toBe(false);
    expect(await isInert(page, '#layer1')).toBe(false);

    // Tab wraps in both directions
    await page.keyboard.press('Tab');
    expect(await activeId(page)).toBe('layer1-b');
    await page.keyboard.press('Tab');
    expect(await activeId(page)).toBe('layer1-a');
    await page.keyboard.press('Shift+Tab');
    expect(await activeId(page)).toBe('layer1-b');

    // Esc asks the layer to close; it does not close by itself
    await page.keyboard.press('Escape');
    expect(await page.evaluate(() => window.__escapes)).toEqual(['layer1']);
    expect(await isInert(page, '#main-content')).toBe(true);

    await page.evaluate(() => window.__layers.layer1.close());
    expect(await isInert(page, '#main-content')).toBe(false);
    await expect(opener).toBeFocused();

    // Closing twice is harmless, and Esc no longer reaches the closed layer
    await page.evaluate(() => window.__layers.layer1.close());
    await page.keyboard.press('Escape');
    expect(await page.evaluate(() => window.__escapes)).toEqual(['layer1']);
  });

  test('E2E-UI-011: layers stack', async ({ page }) => {
    await openComponentPage(page);
    await addLayer(page, 'layer1');
    await addLayer(page, 'layer2');

    await page.getByTestId('dev-link-type').focus();
    await openLayer(page, 'layer1');
    await page.locator('#layer1-b').focus();
    await openLayer(page, 'layer2');

    // The second layer is on top: the first one is switched off with the rest of the page
    expect(await activeId(page)).toBe('layer2-a');
    expect(await isInert(page, '#layer1')).toBe(true);
    expect(await isInert(page, '#main-content')).toBe(true);

    await page.keyboard.press('Escape');
    expect(await page.evaluate(() => window.__escapes)).toEqual(['layer2']);

    // Closing the top layer gives the first one back, with focus where it was
    await page.evaluate(() => window.__layers.layer2.close());
    expect(await isInert(page, '#layer1')).toBe(false);
    expect(await isInert(page, '#main-content')).toBe(true);
    expect(await activeId(page)).toBe('layer1-b');

    await page.keyboard.press('Escape');
    expect(await page.evaluate(() => window.__escapes)).toEqual(['layer2', 'layer1']);

    await page.evaluate(() => window.__layers.layer1.close());
    expect(await isInert(page, '#main-content')).toBe(false);
    await expect(page.getByTestId('dev-link-type')).toBeFocused();
  });

  test('E2E-UI-012: when the opener is gone, focus lands on the page content', async ({ page }) => {
    await openComponentPage(page);
    await addLayer(page, 'layer1');

    // The opener is removed while the layer is open (its row was replaced by a new one)
    await page.evaluate(() => {
      const opener = document.createElement('button');
      opener.id = 'temporary-opener';
      opener.textContent = 'open';
      document.getElementById('main-content')!.prepend(opener);
      opener.focus();
    });
    await openLayer(page, 'layer1');
    await page.evaluate(() => {
      document.getElementById('temporary-opener')!.remove();
      window.__layers.layer1.close();
    });

    expect(await activeId(page)).toBe('main-content');
  });

  test('E2E-UI-013: announcements reach the live region', async ({ page }) => {
    await openComponentPage(page);
    const region = page.locator('#live-region');
    await expect(region).toHaveAttribute('aria-live', 'polite');
    await expect(region).toHaveText('');

    await page.evaluate(() => window.WeGo.ui.announce('淺草寺移到第 2 站，共 5 站'));
    await expect(region).toHaveText('淺草寺移到第 2 站，共 5 站');

    // The same sentence again: the region is emptied first, so a screen reader speaks it again
    const texts = await page.evaluate(
      () =>
        new Promise<string[]>((resolve) => {
          const seen: string[] = [];
          const target = document.getElementById('live-region')!;
          new MutationObserver(() => seen.push(target.textContent ?? '')).observe(target, {
            childList: true,
            characterData: true,
            subtree: true,
          });
          window.WeGo.ui.announce('淺草寺移到第 2 站，共 5 站');
          setTimeout(() => resolve(seen), 200);
        })
    );
    expect(texts).toEqual(['', '淺草寺移到第 2 站，共 5 站']);
  });
});

const showToast = (page: Page, options: ToastOptions) =>
  page.evaluate((o) => {
    window.WeGo.ui.toast(o);
  }, options);

test.describe('Notifications', () => {
  test('E2E-UI-020: a success closes by itself; the pointer on it pauses the countdown', async ({ page }) => {
    await openComponentPage(page);
    const region = page.getByTestId('toast-region');
    await expect(region).toHaveAttribute('role', 'status');

    // Left alone, it goes
    await showToast(page, { type: 'success', title: '已儲存花費', duration: 800 });
    const toast = region.getByTestId('toast-success');
    await expect(toast).toBeVisible();
    await expect(toast.getByTestId('toast-title')).toHaveText('已儲存花費');
    await expect(toast).toHaveCount(0, { timeout: 4000 });

    // With the pointer on it, it stays past its time; it goes after the pointer leaves
    await showToast(page, { type: 'success', title: '已新增景點', duration: 2500 });
    await toast.hover();
    await page.waitForTimeout(3500);
    await expect(toast).toBeVisible();
    await page.mouse.move(5, 700);
    await expect(toast).toHaveCount(0, { timeout: 6000 });
  });

  test('E2E-UI-021: an error stays, is an alert, and closes with its button', async ({ page }) => {
    await openComponentPage(page);
    const region = page.getByTestId('toast-region');

    // A duration is ignored for an error
    await showToast(page, { type: 'error', title: '無法更新待辦', message: '連線中斷，請再試一次。', duration: 300 });
    const toast = region.getByTestId('toast-error');
    await expect(toast).toHaveAttribute('role', 'alert');
    await expect(toast.getByTestId('toast-title')).toHaveText('無法更新待辦');
    await expect(toast.getByTestId('toast-message')).toHaveText('連線中斷，請再試一次。');

    await page.waitForTimeout(1500);
    await expect(toast).toBeVisible();

    const close = toast.getByRole('button', { name: '關閉通知' });
    // Large enough to hit: the button plus its invisible margin is at least 44px
    const box = await close.boundingBox();
    expect(box!.width).toBeGreaterThanOrEqual(36);
    await close.click();
    await expect(toast).toHaveCount(0);
    // The region takes no room when empty, so it cannot cover the page
    expect(await region.evaluate((element) => element.getBoundingClientRect().height)).toBe(0);
  });

  test('E2E-UI-022: notifications stack, spread out on focus, at most four are kept', async ({ page }) => {
    await openComponentPage(page);
    const region = page.getByTestId('toast-region');

    await showToast(page, { type: 'error', title: '收據上傳失敗' });
    for (const title of ['第一則', '第二則', '第三則']) await showToast(page, { type: 'info', title, duration: 0 });
    await expect(region.getByTestId('toast-info')).toHaveCount(3);

    const tops = () =>
      region.evaluate((element) =>
        [...element.children].map((child) => {
          const rect = child.getBoundingClientRect();
          return { title: child.querySelector('[data-testid="toast-title"]')!.textContent, top: rect.top, bottom: rect.bottom };
        })
      );
    const settled = async () => {
      // Positions are animated: wait until two readings agree
      let previous = '';
      await expect(async () => {
        const now = JSON.stringify(await tops());
        const same = now === previous;
        previous = now;
        expect(same).toBe(true);
      }).toPass({ timeout: 5000, intervals: [150] });
      return (await tops()).sort((a, b) => a.top - b.top);
    };

    // Folded: one stack, the newest in front and on top, the others tucked behind it
    const folded = await settled();
    expect(folded[0].title).toBe('第三則');
    expect(folded[1].top).toBeLessThan(folded[0].bottom);

    // Keyboard focus spreads the stack out: nothing overlaps, the newest first
    await region.getByTestId('toast-info').last().getByRole('button', { name: '關閉通知' }).focus();
    const open = await settled();
    expect(open.map((item) => item.title)).toEqual(['第三則', '第二則', '第一則', '收據上傳失敗']);
    for (let i = 1; i < open.length; i++) expect(open[i].top).toBeGreaterThanOrEqual(open[i - 1].bottom);

    // Closing the one that has focus moves focus to the next notification, not to <body>
    await page.keyboard.press('Enter');
    await expect(region.getByTestId('toast-info')).toHaveCount(2);
    expect(await page.evaluate(() => document.activeElement?.closest('[data-testid="toast-info"]') !== null)).toBe(true);

    // A fifth one pushes out the oldest that is not an error
    for (const title of ['第四則', '第五則', '第六則']) await showToast(page, { type: 'info', title, duration: 0 });
    await expect(region.getByTestId('toast-info')).toHaveCount(3);
    await expect(region.getByTestId('toast-error')).toHaveCount(1);
    await expect(region.getByTestId('toast-title')).toHaveText(['收據上傳失敗', '第四則', '第五則', '第六則']);
  });

  test('E2E-UI-023: swiped away sideways; a short drag springs back', async ({ page }) => {
    await openComponentPage(page);
    const region = page.getByTestId('toast-region');
    await showToast(page, { type: 'info', title: '小美加入了行程', duration: 0 });
    const toast = region.getByTestId('toast-info');
    await expect(toast).toBeVisible();

    const drag = async (distance: number) => {
      const box = (await toast.boundingBox())!;
      const x = box.x + 60;
      const y = box.y + box.height / 2;
      await page.mouse.move(x, y);
      await page.mouse.down();
      await page.mouse.move(x + distance, y, { steps: 12 });
      // Hold for a moment, so it is the distance that decides and not the speed
      await page.waitForTimeout(400);
      await page.mouse.up();
    };

    await drag(40);
    await page.waitForTimeout(600);
    await expect(toast).toBeVisible();

    await drag(160);
    await expect(toast).toHaveCount(0);
  });

  test('E2E-UI-024: top centre on a phone, top right on a desktop', async ({ page }) => {
    await page.setViewportSize({ width: 390, height: 800 });
    await openComponentPage(page);
    const toast = page.getByTestId('toast-region').getByTestId('toast-info');
    const place = () =>
      toast.evaluate((element) => {
        const rect = element.getBoundingClientRect();
        return { left: rect.left, right: rect.right, top: rect.top, page: document.documentElement.clientWidth };
      });

    await showToast(page, { type: 'info', title: '小美加入了行程', duration: 0 });
    await expect(toast).toBeVisible();
    await page.waitForTimeout(600);
    const phone = await place();
    expect(Math.abs((phone.left + phone.right) / 2 - phone.page / 2)).toBeLessThanOrEqual(1);
    expect(phone.left).toBeGreaterThanOrEqual(16);
    expect(phone.top).toBeLessThan(40);

    await page.setViewportSize({ width: 1280, height: 800 });
    await page.waitForTimeout(600);
    const desktop = await place();
    expect(Math.abs(desktop.page - desktop.right - 16)).toBeLessThanOrEqual(1);
    expect(desktop.right - desktop.left).toBeLessThanOrEqual(360);
    expect(desktop.top).toBeLessThan(40);
  });

  test('E2E-UI-025: the older Toast global shows the same notification', async ({ page }) => {
    await openComponentPage(page);
    const region = page.getByTestId('toast-region');

    // One string in; the first sentence is the title (without its full stop)
    await page.evaluate(() => {
      window.Toast.error('收據上傳失敗。檔案超過 10MB，請壓縮後再試一次。');
    });
    const error = region.getByTestId('toast-error');
    await expect(error).toHaveAttribute('role', 'alert');
    await expect(error.getByTestId('toast-title')).toHaveText('收據上傳失敗');
    await expect(error.getByTestId('toast-message')).toHaveText('檔案超過 10MB，請壓縮後再試一次。');

    // Text is text: markup in a message is shown, not run
    await page.evaluate(() => {
      window.Toast.success('<img src=x onerror="window.__xss = true">已儲存', 0);
    });
    const success = region.getByTestId('toast-success');
    await expect(success.getByTestId('toast-title')).toHaveText('<img src=x onerror="window.__xss = true">已儲存');
    expect(await success.locator('img').count()).toBe(0);

    // Toast.dismiss closes the notification it returned
    await page.evaluate(() => {
      const element = window.Toast.success('暫時的訊息', 0);
      window.Toast.dismiss(element);
    });
    await expect(region.getByTestId('toast-success')).toHaveCount(1);
  });

  test('E2E-UI-026: with reduced motion a notification is removed at once', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await openComponentPage(page);

    const left = await page.evaluate(() => {
      const element = window.WeGo.ui.toast({ type: 'info', title: '小美加入了行程', duration: 0 });
      (element.querySelector('[data-testid="toast-close"]') as HTMLElement).click();
      // No exit animation to wait for
      return document.querySelectorAll('[data-testid="toast-info"]').length;
    });
    expect(left).toBe(0);
  });

  test('E2E-UI-027: usable while a layer is open; the demo buttons work', async ({ page }) => {
    await openComponentPage(page);
    const region = page.getByTestId('toast-region');

    // The buttons on the page (what a person looking at /dev/ui uses)
    await page.getByTestId('dev-toast-many').click();
    await expect(region.getByTestId('toast-success')).toHaveCount(1);
    await expect(region.getByTestId('toast-info')).toHaveCount(1);
    await expect(region.getByTestId('toast-error')).toHaveCount(1);

    // A layer makes the page inert, not the notifications
    await addLayer(page, 'layer1');
    await openLayer(page, 'layer1');
    expect(await isInert(page, '#main-content')).toBe(true);
    await region.getByTestId('toast-error').getByRole('button', { name: '關閉通知' }).click();
    await expect(region.getByTestId('toast-error')).toHaveCount(0);
  });
});
