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
 * - E2E-UI-030: a menu opens on its first item; arrows wrap and skip disabled items; Home, End, a typed character
 * - E2E-UI-031: choosing an item closes the menu, returns focus and reports the value; a disabled item does nothing
 * - E2E-UI-032: Esc closes a menu and returns focus; a press outside and Tab close it
 * - E2E-UI-033: a menu aligns to the start or the end, stays on screen, and opens upwards without room below
 * - E2E-UI-040: a sheet is a labelled dialog; focus goes to the marked field, stays inside, and returns
 * - E2E-UI-041: a sheet from the bottom on a phone, a panel on the right on a desktop
 * - E2E-UI-042: dragging the head down closes a sheet; a short drag springs back
 * - E2E-UI-043: a long sheet stays within the screen and scrolls inside; the page behind does not scroll
 * - E2E-UI-044: menu and dialog inside a sheet: Esc closes one layer at a time
 * - E2E-UI-045: with reduced motion a sheet opens and closes at once
 * - E2E-UI-050: a dialog is a labelled alert dialog; focus starts on 取消, stays inside, and returns
 * - E2E-UI-051: confirm, cancel, Esc and the scrim each give their answer
 * - E2E-UI-052: WeGo.ui.confirm asks from a script and cleans up after itself
 * - E2E-UI-053: a dialog sits above a sheet and below the notifications
 */

type ToastOptions = {
  type?: 'success' | 'error' | 'warning' | 'info';
  title: string;
  message?: string;
  duration?: number;
};
type Ui = {
  announce: (text: string) => void;
  confirm: (options: {
    title: string;
    message?: string;
    confirmLabel?: string;
    cancelLabel?: string;
    danger?: boolean;
  }) => Promise<boolean>;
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
  // The older base style scrolls the page smoothly. A click or a measurement that follows a
  // scroll must not race that animation (WebKit under load clicks while it still runs).
  await page.addStyleTag({ content: 'html { scroll-behavior: auto !important; }' });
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

const activeTestId = (page: Page) => page.evaluate(() => document.activeElement?.getAttribute('data-testid') ?? '');
const activeText = (page: Page) => page.evaluate(() => document.activeElement?.textContent?.trim() ?? '');
const rect = async (page: Page, testId: string) => {
  const box = await page.getByTestId(testId).boundingBox();
  if (!box) throw new Error(`${testId} has no box`);
  return box;
};
const scrollLocked = (page: Page) => page.evaluate(() => document.documentElement.hasAttribute('data-layer-open'));

test.describe('Menu', () => {
  test('E2E-UI-030: opens on its first item; arrows, Home, End and a typed character move', async ({ page }) => {
    await openComponentPage(page);
    const button = page.getByTestId('dev-menu-button');
    const list = page.getByTestId('dev-menu-list');

    await expect(button).toHaveAttribute('aria-haspopup', 'menu');
    await expect(button).toHaveAttribute('aria-expanded', 'false');
    await expect(list).toBeHidden();

    await button.focus();
    await page.keyboard.press('Enter');
    await expect(list).toBeVisible();
    await expect(button).toHaveAttribute('aria-expanded', 'true');
    await expect(list).toHaveAttribute('role', 'menu');
    expect(await activeText(page)).toBe('編輯');

    await page.keyboard.press('ArrowDown');
    expect(await activeText(page)).toBe('複製');
    // 移到別天 is disabled: skipped
    await page.keyboard.press('ArrowDown');
    expect(await activeText(page)).toBe('刪除');
    // … and wraps
    await page.keyboard.press('ArrowDown');
    expect(await activeText(page)).toBe('編輯');
    await page.keyboard.press('ArrowUp');
    expect(await activeText(page)).toBe('刪除');
    await page.keyboard.press('Home');
    expect(await activeText(page)).toBe('編輯');
    await page.keyboard.press('End');
    expect(await activeText(page)).toBe('刪除');

    // A typed character jumps to the next item starting with it
    await page.evaluate(() =>
      document.activeElement!.dispatchEvent(new KeyboardEvent('keydown', { key: '複', bubbles: true, cancelable: true }))
    );
    expect(await activeText(page)).toBe('複製');

    // ↑ on the button opens on the last item
    await page.keyboard.press('Escape');
    await page.keyboard.press('ArrowUp');
    await expect(list).toBeVisible();
    expect(await activeText(page)).toBe('刪除');
  });

  test('E2E-UI-031: choosing closes, returns focus and reports the value', async ({ page }) => {
    await openComponentPage(page);
    const button = page.getByTestId('dev-menu-button');
    const list = page.getByTestId('dev-menu-list');
    await page.evaluate(() => {
      (window as unknown as { __selected: (string | null)[] }).__selected = [];
      document.addEventListener('wego-menu:select', (event) =>
        (window as unknown as { __selected: (string | null)[] }).__selected.push((event as CustomEvent).detail.value)
      );
    });
    const selected = () => page.evaluate(() => (window as unknown as { __selected: (string | null)[] }).__selected);

    await button.click();
    // A disabled item: nothing happens, the menu stays
    await list.locator('[data-value="move"]').click({ force: true });
    await expect(list).toBeVisible();
    expect(await selected()).toEqual([]);

    await list.locator('[data-value="copy"]').click();
    await expect(list).toBeHidden();
    await expect(button).toHaveAttribute('aria-expanded', 'false');
    expect(await activeTestId(page)).toBe('dev-menu-button');
    expect(await selected()).toEqual(['copy']);
    await expect(page.getByTestId('dev-menu-output')).toHaveText('複製');

    // With the keyboard
    await page.keyboard.press('Enter');
    await expect(list).toBeVisible();
    await page.keyboard.press('End');
    await page.keyboard.press('Enter');
    await expect(list).toBeHidden();
    expect(await selected()).toEqual(['copy', 'delete']);
    expect(await activeTestId(page)).toBe('dev-menu-button');
  });

  test('E2E-UI-032: Esc returns focus; a press outside and Tab close the menu', async ({ page }) => {
    await openComponentPage(page);
    const button = page.getByTestId('dev-menu-button');
    const list = page.getByTestId('dev-menu-list');

    await button.click();
    await expect(list).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(list).toBeHidden();
    expect(await activeTestId(page)).toBe('dev-menu-button');

    // A press outside: closes, and focus is not pulled back to the button
    await button.click();
    await expect(list).toBeVisible();
    await page.locator('#menus-h').click();
    await expect(list).toBeHidden();
    expect(await activeTestId(page)).not.toBe('dev-menu-button');

    // Opening another menu closes this one
    await button.click();
    await page.getByTestId('dev-menu-end-button').click();
    await expect(list).toBeHidden();
    await expect(page.getByTestId('dev-menu-end-list')).toBeVisible();

    // Tab leaves the menu
    await page.keyboard.press('Tab');
    await expect(page.getByTestId('dev-menu-end-list')).toBeHidden();
    expect(await page.evaluate(() => !!document.activeElement?.closest('[role="menu"]'))).toBe(false);
  });

  test('E2E-UI-033: aligns to the start or the end, stays on screen, opens upwards without room', async ({ page }) => {
    await openComponentPage(page);
    const width = page.viewportSize()!.width;

    await page.getByTestId('dev-menu-button').click();
    await expect(page.getByTestId('dev-menu')).toHaveAttribute('data-open', '');
    await page.waitForTimeout(500); // the list grows into place
    let button = await rect(page, 'dev-menu-button');
    let list = await rect(page, 'dev-menu-list');
    expect(Math.abs(list.x - button.x)).toBeLessThan(2);
    expect(list.y).toBeGreaterThanOrEqual(button.y + button.height);
    expect(list.x + list.width).toBeLessThanOrEqual(width);
    // Items are 44px targets
    const item = await page.getByTestId('dev-menu-list').locator('[role="menuitem"]').first().boundingBox();
    expect(item!.height).toBeGreaterThanOrEqual(44);
    await page.keyboard.press('Escape');

    await page.getByTestId('dev-menu-end-button').click();
    await page.waitForTimeout(500);
    button = await rect(page, 'dev-menu-end-button');
    list = await rect(page, 'dev-menu-end-list');
    expect(Math.abs(list.x + list.width - (button.x + button.width))).toBeLessThan(2);
    expect(list.x).toBeGreaterThanOrEqual(0);
    await page.keyboard.press('Escape');

    // No room below: scroll the button to the bottom edge of the screen
    await page.evaluate(() => {
      const target = document.querySelector('[data-testid="dev-menu-button"]')!;
      window.scrollBy({ top: target.getBoundingClientRect().bottom - window.innerHeight + 8, behavior: 'instant' });
    });
    await page.getByTestId('dev-menu-button').focus();
    await page.keyboard.press('Enter');
    await expect(page.getByTestId('dev-menu')).toHaveAttribute('data-up', '');
    await page.waitForTimeout(500);
    button = await rect(page, 'dev-menu-button');
    list = await rect(page, 'dev-menu-list');
    expect(list.y + list.height).toBeLessThanOrEqual(button.y);
    expect(list.y).toBeGreaterThanOrEqual(0);
  });
});

test.describe('Sheet', () => {
  const PHONE = { width: 390, height: 844 };
  const DESKTOP = { width: 1280, height: 800 };
  const sheetState = (page: Page, id = 'dev-sheet') =>
    page.evaluate((sheetId) => {
      const sheet = document.getElementById(sheetId) as HTMLElement & { open: boolean };
      return { open: sheet.open, hidden: sheet.hidden };
    }, id);
  /**
   * Waits until the sheet is open and at rest. The element writes its distance from the open
   * position to `--sheet-offset`; the spring ends on exactly 0. (Comparing two measurements
   * is not enough: with frames dropped under load, a sheet in mid-flight looks still.)
   */
  async function settled(page: Page, id = 'dev-sheet'): Promise<void> {
    await expect
      .poll(() =>
        page.evaluate((sheetId) => {
          const sheet = document.getElementById(sheetId)!;
          return !sheet.hidden && sheet.style.getPropertyValue('--sheet-offset') === '0px';
        }, id)
      )
      .toBe(true);
  }

  test('E2E-UI-040: a labelled dialog; focus goes to the marked field, stays inside, and returns', async ({ page }) => {
    await openComponentPage(page);
    const sheet = page.getByTestId('dev-sheet');
    await expect(sheet).toBeHidden();

    await page.getByTestId('dev-sheet-open').focus();
    await page.keyboard.press('Enter');
    await expect(sheet).toBeVisible();
    await expect(page.getByRole('dialog', { name: '新增一站' })).toBeVisible();
    await expect(sheet.locator('.ui-sheet__panel')).toHaveAttribute('aria-modal', 'true');
    expect(await activeTestId(page)).toBe('dev-sheet-name');

    // The page behind is switched off and does not scroll; notifications stay
    expect(await isInert(page, '#main-content')).toBe(true);
    expect(await isInert(page, 'wego-nav')).toBe(true);
    expect(await isInert(page, 'wego-toast-region')).toBe(false);
    expect(await scrollLocked(page)).toBe(true);

    // Tab goes through the sheet and wraps; menu items are not Tab stops
    const order: string[] = [];
    for (let i = 0; i < 6; i++) {
      await page.keyboard.press('Tab');
      order.push(await activeTestId(page));
    }
    expect(order).toEqual([
      'dev-sheet-note',
      'dev-sheet-menu-button',
      'dev-sheet-cancel',
      'dev-sheet-submit',
      'dev-sheet-close',
      'dev-sheet-name',
    ]);
    await page.keyboard.press('Shift+Tab');
    expect(await activeTestId(page)).toBe('dev-sheet-close');

    await page.keyboard.press('Escape');
    await expect(sheet).toBeHidden();
    expect(await activeTestId(page)).toBe('dev-sheet-open');
    expect(await isInert(page, '#main-content')).toBe(false);
    expect(await scrollLocked(page)).toBe(false);

    // The ✕, 取消 and the scrim close it too; submitting the form closes it and says so
    for (const close of ['dev-sheet-close', 'dev-sheet-cancel']) {
      await page.getByTestId('dev-sheet-open').click();
      await expect(sheet).toBeVisible();
      await settled(page);
      await page.getByTestId(close).click();
      await expect(sheet).toBeHidden();
    }
    await page.getByTestId('dev-sheet-open').click();
    await settled(page);
    await sheet.locator('.ui-sheet__scrim').click({ position: { x: 20, y: 20 } });
    await expect(sheet).toBeHidden();

    await page.getByTestId('dev-sheet-open').click();
    await page.getByTestId('dev-sheet-name').fill('淺草寺');
    await page.keyboard.press('Enter');
    await expect(sheet).toBeHidden();
    await expect(page.getByTestId('toast-region').getByTestId('toast-title')).toHaveText('已新增「淺草寺」');
  });

  test('E2E-UI-041: from the bottom on a phone, a panel on the right on a desktop', async ({ page }) => {
    await page.setViewportSize(PHONE);
    await openComponentPage(page);
    await page.getByTestId('dev-sheet-open').click();
    await settled(page);
    let panel = (await page.locator('#dev-sheet .ui-sheet__panel').boundingBox())!;
    expect(panel.x).toBe(0);
    expect(panel.width).toBe(PHONE.width);
    // Sits on the bottom edge (it extends below it, for the overshoot of the spring)
    expect(panel.y + panel.height).toBeGreaterThanOrEqual(PHONE.height);
    expect(panel.y).toBeGreaterThan(PHONE.height * 0.08 - 1);
    // The buttons are on screen
    const submit = await rect(page, 'dev-sheet-submit');
    expect(submit.y + submit.height).toBeLessThanOrEqual(PHONE.height);
    await page.keyboard.press('Escape');
    await expect(page.getByTestId('dev-sheet')).toBeHidden();

    await page.setViewportSize(DESKTOP);
    await page.getByTestId('dev-sheet-open').click();
    await settled(page);
    panel = (await page.locator('#dev-sheet .ui-sheet__panel').boundingBox())!;
    expect(panel.y).toBe(0);
    expect(panel.height).toBe(DESKTOP.height);
    expect(panel.x).toBeGreaterThanOrEqual(DESKTOP.width - 441);
    expect(panel.x + panel.width).toBeGreaterThanOrEqual(DESKTOP.width);
    // A menu near the end of the form still has room to open
    await page.getByTestId('dev-sheet-menu-button').click();
    await page.waitForTimeout(500);
    const list = await rect(page, 'dev-sheet-menu-list');
    expect(list.y + list.height).toBeLessThanOrEqual(DESKTOP.height);
    await page.getByTestId('dev-sheet-menu-list').locator('[data-value="copy"]').click({ trial: true });
  });

  test('E2E-UI-042: dragging the head down closes; a short drag springs back', async ({ page }) => {
    await page.setViewportSize(PHONE);
    await openComponentPage(page);
    const sheet = page.getByTestId('dev-sheet');
    await page.getByTestId('dev-sheet-open').click();
    await settled(page);

    const title = (await sheet.locator('.ui-sheet__title').boundingBox())!;
    const x = title.x + title.width / 2;
    const y = title.y + title.height / 2;
    const top = async () => (await sheet.locator('.ui-sheet__panel').boundingBox())!.y;
    const openTop = await top();

    // A short drag: follows the pointer, then springs back
    await page.mouse.move(x, y);
    await page.mouse.down();
    await page.mouse.move(x, y + 30, { steps: 3 });
    await page.mouse.move(x, y + 60, { steps: 3 });
    expect(Math.abs((await top()) - (openTop + 60))).toBeLessThan(3);
    await page.waitForTimeout(120); // rest before letting go: not a flick
    await page.mouse.up();
    await settled(page);
    expect(Math.abs((await top()) - openTop)).toBeLessThan(1);
    expect((await sheetState(page)).open).toBe(true);

    // Upwards it resists
    await page.mouse.move(x, y);
    await page.mouse.down();
    await page.mouse.move(x, y - 100, { steps: 4 });
    expect((await top()) - openTop).toBeGreaterThan(-40);
    await page.waitForTimeout(120);
    await page.mouse.up();
    await settled(page);

    // Past a third of its height: closes, and focus returns to the opener
    await page.mouse.move(x, y);
    await page.mouse.down();
    await page.mouse.move(x, y + 150, { steps: 4 });
    await page.mouse.move(x, y + 300, { steps: 4 });
    await page.waitForTimeout(120);
    await page.mouse.up();
    await expect(sheet).toBeHidden();
    expect(await activeTestId(page)).toBe('dev-sheet-open');

    // The ✕ in the head is a button, not a handle: pressing it does not start a drag
    await page.getByTestId('dev-sheet-open').click();
    await settled(page);
    await page.getByTestId('dev-sheet-close').click();
    await expect(sheet).toBeHidden();
  });

  test('E2E-UI-043: a long sheet stays within the screen and scrolls inside', async ({ page, browserName, isMobile }) => {
    await page.setViewportSize(PHONE);
    await openComponentPage(page);
    await page.getByTestId('dev-sheet-long-open').scrollIntoViewIfNeeded();
    const pageScroll = await page.evaluate(() => window.scrollY);
    expect(pageScroll).toBeGreaterThan(0);

    await page.getByTestId('dev-sheet-long-open').click();
    await settled(page, 'dev-sheet-long');
    // Focus is on the panel itself: there is no field to start in
    expect(await page.evaluate(() => document.activeElement?.classList.contains('ui-sheet__panel'))).toBe(true);

    const panel = (await page.locator('#dev-sheet-long .ui-sheet__panel').boundingBox())!;
    expect(panel.y).toBeGreaterThanOrEqual(PHONE.height * 0.08 - 1);

    const body = page.locator('#dev-sheet-long .ui-sheet__body');
    expect(await body.evaluate((element) => element.scrollHeight > element.clientHeight)).toBe(true);
    await page.getByTestId('dev-sheet-long-done').scrollIntoViewIfNeeded();
    expect(await body.evaluate((element) => element.scrollTop)).toBeGreaterThan(0);
    const done = await rect(page, 'dev-sheet-long-done');
    expect(done.y + done.height).toBeLessThanOrEqual(PHONE.height);

    // The page behind does not scroll
    expect(await page.evaluate(() => getComputedStyle(document.documentElement).overflowY)).toBe('hidden');
    // (Playwright's mobile WebKit has no mouse wheel)
    if (!(browserName === 'webkit' && isMobile)) {
      await page.mouse.move(PHONE.width / 2, 40);
      await page.mouse.wheel(0, 400);
      await page.waitForTimeout(200);
    }
    expect(await page.evaluate(() => window.scrollY)).toBe(pageScroll);

    await page.getByTestId('dev-sheet-long-done').click();
    await expect(page.getByTestId('dev-sheet-long')).toBeHidden();
    expect(await page.evaluate(() => window.scrollY)).toBe(pageScroll);

    // Opened again it starts at the top
    await page.getByTestId('dev-sheet-long-open').click();
    await settled(page, 'dev-sheet-long');
    expect(await body.evaluate((element) => element.scrollTop)).toBe(0);
  });

  test('E2E-UI-044: menu and dialog inside a sheet: Esc closes one layer at a time', async ({ page }) => {
    await openComponentPage(page);
    const sheet = page.getByTestId('dev-sheet');
    const dialog = page.getByTestId('dev-dialog');
    await page.getByTestId('dev-sheet-open').click();
    await settled(page);

    // Esc with the menu open closes the menu, not the sheet
    await page.getByTestId('dev-sheet-menu-button').click();
    await expect(page.getByTestId('dev-sheet-menu-list')).toBeVisible();
    await page.keyboard.press('Escape');
    await expect(page.getByTestId('dev-sheet-menu-list')).toBeHidden();
    await expect(sheet).toBeVisible();
    expect(await activeTestId(page)).toBe('dev-sheet-menu-button');

    // 刪除這一站 asks first: the dialog opens over the sheet
    await page.keyboard.press('Enter');
    await page.keyboard.press('End');
    await page.keyboard.press('Enter');
    await expect(dialog).toBeVisible();
    expect(await activeTestId(page)).toBe('dev-dialog-cancel');
    expect(await isInert(page, '#dev-sheet')).toBe(true);
    expect(await isInert(page, '#main-content')).toBe(true);

    // Esc answers the dialog only; the sheet is usable again
    await page.keyboard.press('Escape');
    await expect(dialog).toBeHidden();
    await expect(sheet).toBeVisible();
    expect(await isInert(page, '#dev-sheet')).toBe(false);
    expect(await isInert(page, '#main-content')).toBe(true);
    expect(await scrollLocked(page)).toBe(true);
    // The item that opened the dialog is gone with its menu: focus is on the menu's button
    expect(await activeTestId(page)).toBe('dev-sheet-menu-button');

    await page.keyboard.press('Escape');
    await expect(sheet).toBeHidden();
    expect(await isInert(page, '#main-content')).toBe(false);
    expect(await scrollLocked(page)).toBe(false);
    expect(await activeTestId(page)).toBe('dev-sheet-open');
  });

  test('E2E-UI-045: with reduced motion a sheet opens and closes at once', async ({ page }) => {
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await page.setViewportSize(PHONE);
    await openComponentPage(page);

    const result = await page.evaluate(() => {
      const sheet = document.getElementById('dev-sheet') as HTMLElement & { show: () => void; close: () => void };
      const panel = sheet.querySelector('.ui-sheet__panel') as HTMLElement;
      sheet.show();
      // No frames to wait for: it is in place already
      const openTop = panel.getBoundingClientRect().top;
      const openBottom = panel.getBoundingClientRect().bottom;
      sheet.close();
      return { openTop, openBottom, hiddenAfterClose: sheet.hidden, height: window.innerHeight };
    });
    expect(result.openBottom).toBeGreaterThanOrEqual(result.height);
    expect(result.openTop).toBeLessThan(result.height - 100);
    expect(result.hiddenAfterClose).toBe(true);
  });
});

test.describe('Dialog', () => {
  test('E2E-UI-050: a labelled alert dialog; focus starts on 取消, stays inside, and returns', async ({ page }) => {
    await openComponentPage(page);
    const dialog = page.getByTestId('dev-dialog');
    await expect(dialog).toBeHidden();

    await page.getByTestId('dev-dialog-open').focus();
    await page.keyboard.press('Enter');
    await expect(dialog).toBeVisible();

    const card = page.getByRole('alertdialog', { name: '刪除這筆花費？' });
    await expect(card).toBeVisible();
    await expect(card).toHaveAttribute('aria-modal', 'true');
    await expect(card).toHaveAccessibleDescription(/刪除後無法復原/);
    // The answer that changes nothing has focus
    expect(await activeTestId(page)).toBe('dev-dialog-cancel');
    expect(await isInert(page, '#main-content')).toBe(true);
    expect(await scrollLocked(page)).toBe(true);

    await page.keyboard.press('Tab');
    expect(await activeTestId(page)).toBe('dev-dialog-confirm');
    await page.keyboard.press('Tab');
    expect(await activeTestId(page)).toBe('dev-dialog-cancel');
    await page.keyboard.press('Shift+Tab');
    expect(await activeTestId(page)).toBe('dev-dialog-confirm');

    await page.keyboard.press('Escape');
    await expect(dialog).toBeHidden();
    expect(await activeTestId(page)).toBe('dev-dialog-open');
    expect(await isInert(page, '#main-content')).toBe(false);
    expect(await scrollLocked(page)).toBe(false);
    await expect(page.getByTestId('dev-dialog-output')).toHaveText('已取消');

    // On screen, with room around it, at any width
    await page.getByTestId('dev-dialog-open').click();
    await expect(dialog).toHaveAttribute('data-state', 'open');
    await page.waitForTimeout(500);
    const box = (await dialog.locator('.ui-dialog__card').boundingBox())!;
    const viewport = page.viewportSize()!;
    expect(box.x).toBeGreaterThanOrEqual(16 - 1);
    expect(box.x + box.width).toBeLessThanOrEqual(viewport.width - 16 + 1);
    expect(box.width).toBeLessThanOrEqual(380);
    for (const id of ['dev-dialog-cancel', 'dev-dialog-confirm']) {
      expect((await rect(page, id)).height).toBeGreaterThanOrEqual(44);
    }
  });

  test('E2E-UI-051: confirm, cancel, Esc and the scrim each give their answer', async ({ page }) => {
    await openComponentPage(page);
    const dialog = page.getByTestId('dev-dialog');
    const output = page.getByTestId('dev-dialog-output');
    await page.evaluate(() => {
      (window as unknown as { __answers: boolean[] }).__answers = [];
      document.addEventListener('wego-dialog:close', (event) =>
        (window as unknown as { __answers: boolean[] }).__answers.push((event as CustomEvent).detail.confirmed)
      );
    });
    const open = async () => {
      await page.getByTestId('dev-dialog-open').click();
      await expect(dialog).toHaveAttribute('data-state', 'open');
    };

    await open();
    await page.getByTestId('dev-dialog-confirm').click();
    await expect(dialog).toBeHidden();
    await expect(output).toHaveText('已確認');
    await expect(page.getByTestId('toast-region').getByTestId('toast-title')).toHaveText('已刪除花費');

    await open();
    await page.getByTestId('dev-dialog-cancel').click();
    await expect(dialog).toBeHidden();
    await expect(output).toHaveText('已取消');

    await open();
    await page.getByTestId('dev-dialog-confirm').focus();
    await page.keyboard.press('Escape');
    await expect(dialog).toBeHidden();

    await open();
    await dialog.locator('.ui-dialog__scrim').click({ position: { x: 8, y: 8 } });
    await expect(dialog).toBeHidden();

    expect(await page.evaluate(() => (window as unknown as { __answers: boolean[] }).__answers)).toEqual([
      true,
      false,
      false,
      false,
    ]);

    // show() gives the same answer as a promise
    const answer = page.evaluate(() =>
      (document.getElementById('dev-dialog') as HTMLElement & { show: () => Promise<boolean> }).show()
    );
    await expect(dialog).toBeVisible();
    await page.getByTestId('dev-dialog-confirm').click();
    expect(await answer).toBe(true);
  });

  test('E2E-UI-052: WeGo.ui.confirm asks from a script and cleans up after itself', async ({ page }) => {
    await openComponentPage(page);
    const dialog = page.getByTestId('confirm-dialog');

    await page.getByTestId('dev-confirm-open').click();
    await expect(dialog).toBeVisible();
    const card = page.getByRole('alertdialog', { name: '離開這一頁？' });
    await expect(card).toHaveAccessibleDescription('還沒儲存的修改會消失。');
    await expect(page.getByTestId('confirm-dialog-confirm')).toHaveText('離開');
    await expect(page.getByTestId('confirm-dialog-cancel')).toHaveText('取消');
    expect(await activeTestId(page)).toBe('confirm-dialog-cancel');

    await page.getByTestId('confirm-dialog-confirm').click();
    await expect(page.getByTestId('dev-dialog-output')).toHaveText('已確認');
    await expect(dialog).toHaveCount(0);
    expect(await activeTestId(page)).toBe('dev-confirm-open');

    await page.getByTestId('dev-confirm-open').click();
    await page.keyboard.press('Escape');
    await expect(page.getByTestId('dev-dialog-output')).toHaveText('已取消');
    await expect(dialog).toHaveCount(0);

    // Called directly: a danger action, without a message
    const answer = page.evaluate(() => window.WeGo.ui.confirm({ title: '移除小美？', confirmLabel: '移除', danger: true }));
    await expect(dialog).toBeVisible();
    await expect(page.getByTestId('confirm-dialog-confirm')).toHaveClass(/ui-btn--danger/);
    await expect(dialog.locator('.ui-dialog__text')).toHaveCount(0);
    await page.getByTestId('confirm-dialog-cancel').click();
    expect(await answer).toBe(false);
    await expect(dialog).toHaveCount(0);
  });

  test('E2E-UI-053: above a sheet, below the notifications', async ({ page }) => {
    await openComponentPage(page);
    await page.getByTestId('dev-sheet-open').click();
    await expect(page.getByTestId('dev-sheet')).toBeVisible();
    await page.evaluate(() => {
      // Not returned: the promise settles only when the dialog is answered
      void (document.getElementById('dev-dialog') as HTMLElement & { show: () => Promise<boolean> }).show();
    });
    await expect(page.getByTestId('dev-dialog')).toHaveAttribute('data-state', 'open');
    await page.waitForTimeout(500);

    const order = await page.evaluate(() => {
      const z = (selector: string) => Number(getComputedStyle(document.querySelector(selector)!).zIndex);
      const card = document.querySelector('#dev-dialog .ui-dialog__card')!.getBoundingClientRect();
      const top = document.elementFromPoint(card.left + card.width / 2, card.top + 12);
      return {
        nav: z('wego-nav'),
        sheet: z('#dev-sheet'),
        dialog: z('#dev-dialog'),
        toast: z('wego-toast-region'),
        topIsDialog: !!top?.closest('#dev-dialog'),
      };
    });
    expect(order.nav).toBeLessThan(order.sheet);
    expect(order.sheet).toBeLessThan(order.dialog);
    expect(order.dialog).toBeLessThan(order.toast);
    expect(order.topIsDialog).toBe(true);

    // A notification is still reachable with a dialog open
    await page.evaluate(() => window.WeGo.ui.toast({ type: 'error', title: '無法刪除花費' }));
    await page.getByTestId('toast-region').getByRole('button', { name: '關閉通知' }).click();
    await expect(page.getByTestId('toast-region').getByTestId('toast-error')).toHaveCount(0);
  });
});
