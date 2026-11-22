/**
 * <wego-sheet> — where adding and editing happens (docs/ui-design-guide.md, section 6.4).
 * Below 1024px a sheet rising from the bottom edge; from 1024px a panel on the right.
 *
 * Markup (templates/fragments/ui/sheet.html writes it):
 *
 *   <wego-sheet id="add-stop" hidden>
 *     <div class="ui-sheet__scrim" data-sheet-close></div>
 *     <div class="ui-sheet__panel" role="dialog" aria-modal="true" tabindex="-1"
 *          aria-labelledby="add-stop-title">
 *       <div class="ui-sheet__head" data-sheet-grab>
 *         <h2 class="ui-sheet__title" id="add-stop-title">新增一站</h2>
 *         <button type="button" class="ui-btn ui-btn--icon ui-btn--ghost" data-sheet-close
 *                 aria-label="關閉">…</button>
 *       </div>
 *       <div class="ui-sheet__body">…</div>
 *     </div>
 *   </wego-sheet>
 *
 * Opening:  a button with `data-sheet-open="add-stop"`, or `element.show()`. With the `open`
 *           attribute in the markup it is open from the start (the server rendered a form's
 *           address directly; lib/sheet-route.js) — also without this script, where a
 *           `data-sheet-close` that is a link leads back to the page.
 * Closing:  `data-sheet-close` (the scrim, the ✕, a 取消 button), Esc, dragging the head
 *           down, or `element.close()`.
 * Events:   `wego-sheet:open` and `wego-sheet:close` (both bubble). `wego-sheet:close` is
 *           fired when closing starts; the panel is hidden once it has left the screen.
 *
 * The sheet follows the finger while its head is dragged and, when let go, carries on with
 * the speed the finger had (lib/motion.js `run`): a flick down closes it, a short drag
 * springs back. With reduced motion it opens and closes at once.
 *
 * Focus moves to the element marked `data-sheet-focus` (the first field of a form), or
 * else to the panel itself so its title is read; it stays inside, and returns to the
 * button that opened the sheet (lib/focus.js). The body scrolls when the content is long.
 */
import { focusableIn, openLayer, returnTargetFor } from '../lib/focus.js';
import { run } from '../lib/motion.js';

const SIDE_PANEL = '(min-width: 1024px)';
const CLOSE_AT = 0.35; // dragged further than this share of its height: close
const FLICK = 0.5; // px per ms downwards: close, however short the drag
const CLEARANCE_PX = 24; // how far past the edge "closed" is, so the shadow leaves too

export class WegoSheet extends HTMLElement {
  #panel = null;
  #layer = null;
  #animation = null;
  /** Distance from the open position, in px, along the axis the sheet closes on. */
  #offset = null;
  #drag = null;

  connectedCallback() {
    if (this.hasAttribute('data-ready')) return;
    this.#panel = this.querySelector('.ui-sheet__panel');
    if (!this.#panel) return;
    this.setAttribute('data-ready', '');
    // `open`: the server rendered it open (see below)
    const renderedOpen = this.hasAttribute('open');
    if (!renderedOpen) this.hidden = true;

    this.addEventListener('click', (event) => {
      const closer = event.target.closest('[data-sheet-close]');
      if (!closer) return;
      // A link, so the page works without this script: with it, close instead of leaving
      if (closer.tagName === 'A') event.preventDefault();
      this.close();
    });

    const grab = this.querySelector('[data-sheet-grab]');
    if (grab) {
      grab.addEventListener('pointerdown', this.#onGrab);
      grab.addEventListener('pointermove', this.#onDrag);
      grab.addEventListener('pointerup', this.#onRelease);
      grab.addEventListener('pointercancel', this.#onRelease);
    }

    if (renderedOpen) {
      // Already in place (components/sheet.css): take over where it stands, without a move
      this.#place(0);
      this.removeAttribute('open');
      this.show({ from: null });
    }
  }

  disconnectedCallback() {
    this.#animation?.stop();
    this.#layer?.close({ restoreFocus: false });
    this.#layer = null;
  }

  get open() {
    return this.hasAttribute('data-open');
  }

  /**
   * Opens the sheet.
   *
   * @param {object} [options]
   * @param {Element|null} [options.from] where focus returns on close. Default: the
   *        element that has focus now.
   */
  show({ from = document.activeElement } = {}) {
    if (this.open) return;
    this.hidden = false;
    this.setAttribute('data-open', '');
    const body = this.querySelector('.ui-sheet__body');
    if (body) {
      body.scrollTo(0, 0);
      // Content with nothing to focus (figures, a chart) must still scroll from the keyboard
      if (focusableIn(body).some((element) => element !== body)) body.removeAttribute('tabindex');
      else body.tabIndex = 0;
    }

    this.#layer = openLayer(this, {
      returnTo: from,
      initialFocus: this.querySelector('[data-sheet-focus]') ?? this.#panel,
      onEscape: () => this.close(),
    });

    if (this.#offset === null) this.#offset = this.#size() + CLEARANCE_PX;
    this.#moveTo(0, 0);
    this.dispatchEvent(new CustomEvent('wego-sheet:open', { bubbles: true }));
  }

  /**
   * Closes the sheet.
   * @param {object} [options]
   * @param {number} [options.velocity] px per ms the sheet is already moving at (a drag)
   */
  close({ velocity = 0 } = {}) {
    if (!this.open) return;
    this.removeAttribute('data-open');
    this.#layer?.close();
    this.#layer = null;
    this.#moveTo(this.#size() + CLEARANCE_PX, velocity);
    this.dispatchEvent(new CustomEvent('wego-sheet:close', { bubbles: true }));
  }

  /** The panel's extent along the closing axis: its height as a sheet, its width as a panel. */
  #size() {
    return window.matchMedia(SIDE_PANEL).matches ? this.#panel.offsetWidth : this.#panel.offsetHeight;
  }

  /** Places the panel `offset` px from its open position and fades the scrim to match. */
  #place(offset) {
    this.#offset = offset;
    this.style.setProperty('--sheet-offset', `${offset}px`);
    this.style.setProperty('--sheet-shown', String(Math.max(0, Math.min(1, 1 - offset / this.#size()))));
  }

  #moveTo(target, velocity) {
    this.#animation?.stop();
    const opening = target === 0;
    this.#animation = run({
      from: this.#offset,
      to: target,
      velocity,
      stiffness: opening ? 300 : 240,
      damping: opening ? 27 : 30,
      onUpdate: (value) => this.#place(value),
      onDone: () => {
        this.#animation = null;
        if (opening) return;
        // Off screen now: take it out of the page and forget the position
        this.hidden = true;
        this.#offset = null;
        this.style.removeProperty('--sheet-offset');
        this.style.removeProperty('--sheet-shown');
      },
    });
  }

  #onGrab = (event) => {
    // The side panel is not dragged; neither is a press on the ✕
    if (!this.open || window.matchMedia(SIDE_PANEL).matches || event.target.closest('button, a, input')) return;
    this.#animation?.stop();
    this.#drag = {
      id: event.pointerId,
      origin: event.clientY - (this.#offset ?? 0),
      lastY: event.clientY,
      lastTime: performance.now(),
      velocity: 0,
    };
    event.currentTarget.setPointerCapture(event.pointerId);
  };

  #onDrag = (event) => {
    const drag = this.#drag;
    if (!drag || event.pointerId !== drag.id) return;
    let offset = event.clientY - drag.origin;
    // Upwards there is nowhere to go: resist
    if (offset < 0) offset = -Math.pow(-offset, 0.7);

    const now = performance.now();
    const elapsed = Math.max(now - drag.lastTime, 1);
    drag.velocity = 0.7 * ((event.clientY - drag.lastY) / elapsed) + 0.3 * drag.velocity;
    drag.lastY = event.clientY;
    drag.lastTime = now;
    this.#place(offset);
  };

  #onRelease = (event) => {
    const drag = this.#drag;
    if (!drag || event.pointerId !== drag.id) return;
    this.#drag = null;
    // A finger that rested before lifting is not a flick
    const velocity = performance.now() - drag.lastTime > 80 ? 0 : drag.velocity;
    if (this.#offset > this.#size() * CLOSE_AT || velocity > FLICK) this.close({ velocity });
    else this.#moveTo(0, velocity);
  };
}

export function defineSheet() {
  if (!customElements.get('wego-sheet')) customElements.define('wego-sheet', WegoSheet);

  // <button data-sheet-open="id">: opens that sheet, wherever the button is
  document.addEventListener('click', (event) => {
    const opener = event.target.closest?.('[data-sheet-open]');
    if (!opener) return;
    const sheet = document.getElementById(opener.getAttribute('data-sheet-open'));
    if (sheet instanceof WegoSheet) sheet.show({ from: returnTargetFor(opener) });
  });
}
