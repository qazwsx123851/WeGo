/**
 * <wego-menu> — a button that opens a short list of actions (docs/ui-design-guide.md,
 * section 6.4): the ⋯ of a row, 「更多」 in a page header.
 *
 * Markup (templates/fragments/ui/menu.html writes it):
 *
 *   <wego-menu>
 *     <button type="button" class="ui-btn ui-btn--icon" aria-haspopup="menu"
 *             aria-expanded="false" aria-label="更多動作" data-menu-button>…</button>
 *     <div class="ui-menu" role="menu" aria-label="更多動作" hidden>
 *       <button type="button" role="menuitem" data-value="edit">編輯</button>
 *       <a role="menuitem" href="…">匯出</a>
 *       <button type="button" role="menuitem" class="ui-menu__danger" data-value="delete">刪除</button>
 *     </div>
 *   </wego-menu>
 *
 * `data-align="end"` on the element lines the list up with the button's right edge.
 *
 * Keyboard: Enter, Space or ↓ on the button opens the list on its first item (↑ on its
 * last); ↑ ↓ move and wrap, Home and End jump, a letter jumps to the next item starting
 * with it; Esc closes and returns to the button; Tab closes and moves on.
 * Pointer: a press outside closes.
 *
 * Choosing an item closes the list and fires `wego-menu:select` (bubbles) with
 * `detail.value` (the item's `data-value`) and `detail.item`. A link item just navigates.
 *
 * Inside a sheet or dialog, Esc closes the menu only: the layer sees the event as handled.
 */
import { prefersReducedMotion } from '../lib/reduced-motion.js';

const CLOSE_MS = 170;

export class WegoMenu extends HTMLElement {
  #button = null;
  #list = null;
  #hideTimer = 0;

  connectedCallback() {
    if (this.hasAttribute('data-ready')) return;
    this.#button = this.querySelector('[data-menu-button]');
    this.#list = this.querySelector('[role="menu"]');
    if (!this.#button || !this.#list) return;
    this.setAttribute('data-ready', '');

    this.#list.hidden = true;
    this.#button.setAttribute('aria-expanded', 'false');
    // Items are reached with the arrow keys, not with Tab
    for (const item of this.#items()) item.tabIndex = -1;

    this.#button.addEventListener('click', () => (this.open ? this.close() : this.show()));
    this.#button.addEventListener('keydown', (event) => {
      if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
        event.preventDefault();
        this.show({ focus: event.key === 'ArrowDown' ? 'first' : 'last' });
      }
    });
    this.#list.addEventListener('keydown', this.#onListKeydown);
    this.#list.addEventListener('click', (event) => {
      const item = event.target.closest('[role="menuitem"]');
      if (!item || item.getAttribute('aria-disabled') === 'true') return;
      this.close();
      this.dispatchEvent(
        new CustomEvent('wego-menu:select', { bubbles: true, detail: { value: item.dataset.value ?? null, item } })
      );
    });
  }

  disconnectedCallback() {
    clearTimeout(this.#hideTimer);
    document.removeEventListener('pointerdown', this.#onOutsidePointer, true);
  }

  get open() {
    return this.hasAttribute('data-open');
  }

  /**
   * Opens the list.
   * @param {{focus?: 'first'|'last'}} [options] which item gets focus
   */
  show({ focus = 'first' } = {}) {
    if (!this.#list) return;
    clearTimeout(this.#hideTimer);
    this.#list.hidden = false;

    // Open upwards when there is no room below the button and more above it. The room
    // ends at the screen edge, or sooner at a scrolling container that would cut the list
    // off (the body of a sheet).
    const button = this.#button.getBoundingClientRect();
    const height = this.#list.offsetHeight;
    const frame = this.#clippingFrame();
    const below = frame.bottom - button.bottom;
    const above = button.top - frame.top;
    this.toggleAttribute('data-up', below < height + 12 && above > below);

    void this.#list.offsetWidth; // commit the closed style before the transition
    this.setAttribute('data-open', '');
    this.#button.setAttribute('aria-expanded', 'true');
    document.addEventListener('pointerdown', this.#onOutsidePointer, true);

    const items = this.#enabledItems();
    (focus === 'last' ? items[items.length - 1] : items[0])?.focus({ preventScroll: true });
  }

  /**
   * Closes the list.
   * @param {{restoreFocus?: boolean}} [options] false when focus is moving elsewhere by
   *        itself (a press outside)
   */
  close({ restoreFocus = true } = {}) {
    if (!this.open) return;
    this.removeAttribute('data-open');
    this.#button.setAttribute('aria-expanded', 'false');
    document.removeEventListener('pointerdown', this.#onOutsidePointer, true);
    if (restoreFocus) this.#button.focus({ preventScroll: true });

    const hide = () => {
      if (!this.open) this.#list.hidden = true;
    };
    if (prefersReducedMotion()) hide();
    else this.#hideTimer = setTimeout(hide, CLOSE_MS);
  }

  #items() {
    return [...this.#list.querySelectorAll('[role="menuitem"]')];
  }

  /** The top and bottom edges past which the list would not be visible. */
  #clippingFrame() {
    let top = 0;
    let bottom = window.innerHeight;
    for (let node = this.parentElement; node && node !== document.body; node = node.parentElement) {
      if (getComputedStyle(node).overflowY === 'visible') continue;
      const rect = node.getBoundingClientRect();
      top = Math.max(top, rect.top);
      bottom = Math.min(bottom, rect.bottom);
    }
    return { top, bottom };
  }

  #enabledItems() {
    return this.#items().filter((item) => !item.disabled && item.getAttribute('aria-disabled') !== 'true');
  }

  #onOutsidePointer = (event) => {
    if (!this.contains(event.target)) this.close({ restoreFocus: false });
  };

  #onListKeydown = (event) => {
    const items = this.#enabledItems();
    const index = items.indexOf(document.activeElement);

    switch (event.key) {
      case 'ArrowDown':
      case 'ArrowUp': {
        event.preventDefault();
        const step = event.key === 'ArrowDown' ? 1 : -1;
        items[(index + step + items.length) % items.length]?.focus();
        return;
      }
      case 'Home':
        event.preventDefault();
        items[0]?.focus();
        return;
      case 'End':
        event.preventDefault();
        items[items.length - 1]?.focus();
        return;
      case 'Escape':
        // Handled here: a sheet or dialog around the menu must not close as well
        event.preventDefault();
        event.stopPropagation();
        this.close();
        return;
      case 'Tab':
        // Back to the button first, so Tab (not prevented) moves on from its place in the
        // page — or in the layer, where lib/focus.js moves focus by hand
        this.close();
        return;
      default:
    }

    // A letter or character: the next item whose label starts with it
    if (event.key.length === 1 && !event.ctrlKey && !event.metaKey && !event.altKey && event.key !== ' ') {
      const wanted = event.key.toLocaleLowerCase();
      const after = [...items.slice(index + 1), ...items.slice(0, index + 1)];
      after.find((item) => item.textContent.trim().toLocaleLowerCase().startsWith(wanted))?.focus();
    }
  };
}

export function defineMenu() {
  if (!customElements.get('wego-menu')) customElements.define('wego-menu', WegoMenu);
}
