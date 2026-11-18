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
 */

type Ui = {
  announce: (text: string) => void;
  openLayer: (
    element: HTMLElement,
    options?: { onEscape?: () => void; returnTo?: Element | null }
  ) => { close: (options?: { restoreFocus?: boolean }) => void };
};
declare global {
  interface Window {
    WeGo: { ui: Ui };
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
