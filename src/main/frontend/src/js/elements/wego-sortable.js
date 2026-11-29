/**
 * <wego-sortable> — a list whose order people change: the stops of a day
 * (docs/ui-design-guide.md, sections 6.3 and 7). Three ways to move an item, because
 * dragging alone leaves people out:
 *
 * - drag it by its handle (SortableJS: touch, mouse, scrolling the page at the edges);
 * - tap the handle: 上移 and 下移 buttons appear on that item;
 * - focus the handle and press ↑ or ↓.
 *
 * Every move is announced: 「淺草寺，移到第 2 站，共 5 站」.
 *
 *   <wego-sortable data-unit="站">
 *     <ol data-sortable-list>
 *       <li data-sortable-item data-id="42" data-name="淺草寺">
 *         …
 *         <span class="ui-sort__move">
 *           <button type="button" data-sortable-up aria-label="上移：淺草寺">…</button>
 *           <button type="button" data-sortable-down aria-label="下移：淺草寺">…</button>
 *         </span>
 *         <button type="button" class="ui-sort__grip" data-sortable-handle aria-pressed="false"
 *                 aria-label="調整順序：淺草寺">…</button>
 *       </li>
 *     </ol>
 *   </wego-sortable>
 *
 * Event: `wego-sortable:change` (bubbles) after each move, with
 *   detail.item, detail.id       the item that moved and its `data-id`
 *   detail.from, detail.to       its old and new position (0-based)
 *   detail.order                 the `data-id` of every item, in the new order
 *   detail.revert()              puts the order back as it was before this move — for when
 *                                saving fails (the page shows the change first, then sends it)
 *
 * State for styling: `data-sorting` on the element while an item is dragged, `data-dragging`
 * on that item, `data-moving` on the item whose 上移／下移 buttons are showing.
 */
import Sortable, { AutoScroll } from 'sortablejs/modular/sortable.core.esm.js';

import { announce } from '../lib/announce.js';
import { flip } from '../lib/motion.js';
import { prefersReducedMotion } from '../lib/reduced-motion.js';

let mounted = false;

export class WegoSortable extends HTMLElement {
  #list = null;
  #sortable = null;
  /** True from the start of a drag until the click that ends it has passed. */
  #dragged = false;

  connectedCallback() {
    if (this.#sortable) return;
    this.#list = this.querySelector('[data-sortable-list]');
    if (!this.#list) return;
    this.setAttribute('data-ready', '');

    let orderBefore = [];
    this.#sortable = Sortable.create(this.#list, {
      draggable: '[data-sortable-item]',
      handle: '[data-sortable-handle]',
      dataIdAttr: 'data-id',
      animation: prefersReducedMotion() ? 0 : 200,
      easing: 'cubic-bezier(0.2, 0, 0, 1)',
      // The same drag in every browser and input: no native drag image, pointer events only
      forceFallback: true,
      fallbackTolerance: 4, // below this a press on the handle is a tap, not a drag
      fallbackOnBody: true,
      ghostClass: 'ui-sort__gap',
      chosenClass: 'ui-sort__chosen',
      fallbackClass: 'ui-sort__lifted',
      scroll: true,
      onStart: (event) => {
        this.#dragged = true;
        orderBefore = this.#items();
        // Sortable has already put the placeholder class on the item: undo is by element
        this.#setMoving(null);
        this.setAttribute('data-sorting', '');
        event.item.setAttribute('data-dragging', '');
      },
      onEnd: (event) => {
        this.removeAttribute('data-sorting');
        event.item.removeAttribute('data-dragging');
        // The click that follows the release must not open the move buttons
        setTimeout(() => {
          this.#dragged = false;
        });
        this.#syncButtons();
        if (event.oldDraggableIndex !== event.newDraggableIndex) {
          this.#report(event.item, event.oldDraggableIndex, orderBefore);
        }
      },
    });

    this.#list.addEventListener('click', this.#onClick);
    this.#list.addEventListener('keydown', this.#onKeydown);
    this.#syncButtons();
  }

  disconnectedCallback() {
    this.#sortable?.destroy();
    this.#sortable = null;
    this.#list?.removeEventListener('click', this.#onClick);
    this.#list?.removeEventListener('keydown', this.#onKeydown);
  }

  /** The `data-id` of every item, in the order shown. */
  get order() {
    return this.#items().map((item) => item.dataset.id ?? '');
  }

  /**
   * Call after items were added or removed (a fragment swapped in): the 上移／下移 buttons
   * of the first and last item are brought up to date.
   */
  refresh() {
    this.#syncButtons();
  }

  #items() {
    return [...this.#list.querySelectorAll(':scope > [data-sortable-item]')];
  }

  #syncButtons() {
    const items = this.#items();
    items.forEach((item, index) => {
      const up = item.querySelector('[data-sortable-up]');
      const down = item.querySelector('[data-sortable-down]');
      if (up) up.disabled = index === 0;
      if (down) down.disabled = index === items.length - 1;
    });
  }

  /** Shows the move buttons on `item` and on no other; null hides them everywhere. */
  #setMoving(item) {
    for (const other of this.#items()) {
      const on = other === item;
      other.toggleAttribute('data-moving', on);
      other.querySelector('[data-sortable-handle]')?.setAttribute('aria-pressed', String(on));
    }
  }

  /** Moves `item` one place up (-1) or down (1). Returns false at the end of the list. */
  #step(item, direction) {
    const items = this.#items();
    const from = items.indexOf(item);
    const neighbour = items[from + direction];
    if (!neighbour) return false;
    flip(items, () => {
      if (direction < 0) neighbour.before(item);
      else neighbour.after(item);
    });
    this.#syncButtons();
    this.#report(item, from, items);
    return true;
  }

  #report(item, from, orderBefore) {
    const items = this.#items();
    const to = items.indexOf(item);
    const unit = this.dataset.unit ?? '項';
    const name = item.dataset.name ?? '';
    announce(`${name ? `${name}，` : ''}移到第 ${to + 1} ${unit}，共 ${items.length} ${unit}`);

    this.dispatchEvent(
      new CustomEvent('wego-sortable:change', {
        bubbles: true,
        detail: {
          item,
          id: item.dataset.id ?? null,
          from,
          to,
          order: this.order,
          revert: () => {
            flip(this.#items(), () => this.#list.append(...orderBefore.filter((other) => other.isConnected)));
            this.#syncButtons();
          },
        },
      })
    );
  }

  #onClick = (event) => {
    const handle = event.target.closest('[data-sortable-handle]');
    if (handle) {
      if (this.#dragged) return;
      const item = handle.closest('[data-sortable-item]');
      this.#setMoving(item.hasAttribute('data-moving') ? null : item);
      return;
    }

    const button = event.target.closest('[data-sortable-up], [data-sortable-down]');
    if (!button) return;
    const item = button.closest('[data-sortable-item]');
    const up = button.hasAttribute('data-sortable-up');
    this.#step(item, up ? -1 : 1);
    // At the end of the list the pressed button is disabled now: hand focus to the other
    if (button.disabled) item.querySelector(up ? '[data-sortable-down]' : '[data-sortable-up]')?.focus();
    else button.focus();
  };

  #onKeydown = (event) => {
    const handle = event.target.closest('[data-sortable-handle]');
    if (!handle) return;
    const item = handle.closest('[data-sortable-item]');

    if (event.key === 'Escape' && item.hasAttribute('data-moving')) {
      // Only this: a sheet around the list stays open
      event.preventDefault();
      event.stopPropagation();
      this.#setMoving(null);
      return;
    }
    if (event.key !== 'ArrowUp' && event.key !== 'ArrowDown') return;
    event.preventDefault();
    this.#step(item, event.key === 'ArrowUp' ? -1 : 1);
    handle.focus();
  };
}

export function defineSortable() {
  if (!mounted) {
    // The core build leaves plugins out; this one scrolls the page while dragging near an edge
    Sortable.mount(new AutoScroll());
    mounted = true;
  }
  if (!customElements.get('wego-sortable')) customElements.define('wego-sortable', WegoSortable);
}
