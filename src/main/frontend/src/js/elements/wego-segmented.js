/**
 * <wego-segmented> — a few choices side by side, one of them selected, with an indicator
 * that slides to the selection (docs/ui-design-guide.md, section 6.2). Two uses, same
 * element:
 *
 * A choice (currency, how to split):
 *
 *   <wego-segmented>
 *     <div class="ui-seg" role="radiogroup" aria-label="幣別">
 *       <span class="ui-seg__thumb" aria-hidden="true"></span>
 *       <button type="button" role="radio" aria-checked="true" data-value="JPY">JPY</button>
 *       <button type="button" role="radio" aria-checked="false" data-value="TWD">TWD</button>
 *     </div>
 *     <input type="hidden" name="currency" value="JPY">
 *   </wego-segmented>
 *
 * Tabs (views of one list):
 *
 *   <wego-segmented>
 *     <div class="ui-tabs" role="tablist" aria-label="待辦的狀態">
 *       <span class="ui-tabs__thumb" aria-hidden="true"></span>
 *       <button type="button" role="tab" aria-selected="true" aria-controls="todo-all" id="…">全部</button>
 *       <button type="button" role="tab" aria-selected="false" aria-controls="todo-open" id="…">未開始</button>
 *     </div>
 *   </wego-segmented>
 *   <div role="tabpanel" id="todo-all" aria-labelledby="…">…</div>
 *   <div role="tabpanel" id="todo-open" aria-labelledby="…" hidden>…</div>
 *
 * The markup (templates/fragments/ui/segmented.html) says which item is selected — by
 * `aria-checked="true"` / `aria-selected="true"` on it, or by the value of the hidden
 * input — and the element keeps it that way from then on: one item selected, only that one in the Tab
 * order, the hidden input (if any) holding its `data-value`, the panels of the other tabs
 * hidden.
 *
 * Keyboard: ← → (and ↑ ↓) move the selection and wrap, Home and End jump. Selection follows
 * focus, as in a group of radio buttons.
 *
 * Event: `wego-segmented:change` (bubbles) with `detail.value`, `detail.index` and
 * `detail.item`, when the person changes the selection; not for `select()` from a script
 * unless asked. A hidden input also gets `input` and `change` events, so a form notices.
 */
import { createSlider } from '../lib/slide.js';

export class WegoSegmented extends HTMLElement {
  #group = null;
  #items = [];
  #slider = null;
  #input = null;
  #initial = null;
  #stateAttribute = 'aria-checked';
  #resizeObserver = null;

  connectedCallback() {
    if (this.hasAttribute('data-ready')) return;
    this.#group = this.querySelector('[role="radiogroup"], [role="tablist"]');
    if (!this.#group) return;
    this.#items = [...this.#group.querySelectorAll('[role="radio"], [role="tab"]')];
    if (this.#items.length === 0) return;

    this.#stateAttribute = this.#group.getAttribute('role') === 'tablist' ? 'aria-selected' : 'aria-checked';
    this.#input = this.querySelector('input[type="hidden"]');
    const thumb = this.#group.querySelector('.ui-seg__thumb, .ui-tabs__thumb');
    this.#slider = thumb ? createSlider(thumb) : null;

    // Selected: the item the markup marks, else the one the hidden input names, else the first
    this.#initial =
      this.#selected() ??
      this.#items.find((item) => this.#input?.value && item.dataset.value === this.#input.value) ??
      this.#items[0];
    this.#apply(this.#initial, { animate: false });
    this.setAttribute('data-ready', '');

    this.#group.addEventListener('click', this.#onClick);
    this.#group.addEventListener('keydown', this.#onKeydown);
    this.#input?.form?.addEventListener('reset', this.#onReset);

    // Item sizes change with the window and when the web font arrives
    this.#resizeObserver = new ResizeObserver(() => this.#slider?.place(this.#selected(), { animate: false }));
    this.#resizeObserver.observe(this.#group);
    for (const item of this.#items) this.#resizeObserver.observe(item);
  }

  disconnectedCallback() {
    this.#resizeObserver?.disconnect();
    this.#input?.form?.removeEventListener('reset', this.#onReset);
  }

  /** The `data-value` of the selected item (null when it has none). */
  get value() {
    return this.#selected()?.dataset.value ?? null;
  }

  /** The position of the selected item. */
  get index() {
    return this.#items.indexOf(this.#selected());
  }

  /**
   * Selects an item from a script.
   *
   * @param {number|string} which the item's position, or its `data-value`
   * @param {object} [options]
   * @param {boolean} [options.notify] also fire `wego-segmented:change`. Default false:
   *        the script that asked knows already.
   * @param {boolean} [options.animate] slide the indicator there. Default true; false when
   *        the page is only being shown the way it should have been rendered.
   */
  select(which, { notify = false, animate = true } = {}) {
    const item = typeof which === 'number' ? this.#items[which] : this.#items.find((other) => other.dataset.value === which);
    if (!item || item === this.#selected()) return;
    this.#apply(item, { animate });
    if (notify) this.#notify(item);
  }

  #selected() {
    return this.#items.find((item) => item.getAttribute(this.#stateAttribute) === 'true') ?? null;
  }

  #apply(item, { animate }) {
    for (const other of this.#items) {
      const on = other === item;
      other.setAttribute(this.#stateAttribute, String(on));
      other.tabIndex = on ? 0 : -1;
      const panel = other.getAttribute('aria-controls');
      if (panel) document.getElementById(panel)?.toggleAttribute('hidden', !on);
    }
    if (this.#input && item.dataset.value !== undefined) this.#input.value = item.dataset.value;
    this.#slider?.place(item, { animate });
  }

  #choose(item, { focus = false } = {}) {
    if (!item || item.disabled) return;
    if (focus) item.focus();
    if (item === this.#selected()) return;
    this.#apply(item, { animate: true });
    this.#notify(item);
  }

  #notify(item) {
    if (this.#input) {
      this.#input.dispatchEvent(new Event('input', { bubbles: true }));
      this.#input.dispatchEvent(new Event('change', { bubbles: true }));
    }
    this.dispatchEvent(
      new CustomEvent('wego-segmented:change', {
        bubbles: true,
        detail: { value: item.dataset.value ?? null, index: this.#items.indexOf(item), item },
      })
    );
  }

  #onClick = (event) => {
    const item = event.target.closest('[role="radio"], [role="tab"]');
    if (item && this.#items.includes(item)) this.#choose(item);
  };

  #onKeydown = (event) => {
    const enabled = this.#items.filter((item) => !item.disabled);
    const index = enabled.indexOf(document.activeElement);
    if (index === -1) return;

    let next = null;
    if (event.key === 'ArrowRight' || event.key === 'ArrowDown') next = enabled[(index + 1) % enabled.length];
    else if (event.key === 'ArrowLeft' || event.key === 'ArrowUp') next = enabled[(index - 1 + enabled.length) % enabled.length];
    else if (event.key === 'Home') next = enabled[0];
    else if (event.key === 'End') next = enabled[enabled.length - 1];
    if (!next) return;

    event.preventDefault();
    this.#choose(next, { focus: true });
  };

  #onReset = () => {
    // The form puts its fields back after this event: follow in the next task
    setTimeout(() => this.#apply(this.#initial, { animate: false }));
  };
}

export function defineSegmented() {
  if (!customElements.get('wego-segmented')) customElements.define('wego-segmented', WegoSegmented);
}
