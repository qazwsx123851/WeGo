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
 * `data-sheet-focus="keys"` is a field that gets the focus only where typing needs no
 * keyboard on the screen: on a phone that keyboard would cover half of what the sheet was
 * opened to show (the assistant's conversation), so there the panel gets the focus and the
 * keyboard comes when the field is touched.
 *
 * Docked (`data-dock` on the element, from 1280px; lib/dock.js): the panel stands beside
 * the page instead of over it. No scrim; the page is not switched off and scrolls; the
 * panel is a dialog that is not modal (no `aria-modal`). Focus still moves in on opening
 * and Tab goes on into the page. Esc closes it unless something else used the key (a menu,
 * a dialog on top). One docked panel is open at a time: opening one closes the other. The
 * button that opens a docked panel closes it when pressed again. When the window crosses
 * 1280px with the panel open, it changes from one kind to the other where it stands.
 *
 * Full screen (`data-full` on the element, below 1024px; the assistant): a screen of its own
 * instead of a sheet. It fades in where it stands; its head is not dragged (it has no
 * `data-sheet-grab`) and there is no scrim to press, so its ✕ closes it (and Esc, for who has the key). Once it has arrived the page
 * behind is not shown at all (`data-page-covered` on <html>, components/sheet.css): iOS moves
 * the window under a finger or a keyboard whatever a page says, and then there is nothing to
 * be seen moving. For the same reason a finger only scrolls what can scroll in the panel.
 */
import { confirm } from './wego-dialog.js';
import { DOCK_FROM, hasUnsavedInput, isDocked } from '../lib/dock.js';
import { fallbackFocus, focusableIn, hasOpenLayer, openLayer, returnTargetFor } from '../lib/focus.js';
import { typesOnScreen } from '../lib/keyboard.js';
import { run } from '../lib/motion.js';

const SIDE_PANEL = '(min-width: 1024px)';
const CLOSE_AT = 0.35; // dragged further than this share of its height: close
const FLICK = 0.5; // px per ms downwards: close, however short the drag
const CLEARANCE_PX = 24; // how far past the edge "closed" is, so the shadow leaves too
const FULL_TRAVEL_PX = 24; // full screen: how far it moves while it fades

/** True when a finger moving on `target` scrolls something between it and `root`. */
function scrollsWithin(target, root) {
  for (let box = target; box instanceof Element && box !== root; box = box.parentElement) {
    // The cursor and the selection are dragged in the field that has the focus
    if (box === document.activeElement && box.matches('textarea, input')) return true;
    const { overflowX, overflowY } = getComputedStyle(box);
    if (/auto|scroll/.test(overflowY) && box.scrollHeight > box.clientHeight) return true;
    if (/auto|scroll/.test(overflowX) && box.scrollWidth > box.clientWidth) return true;
  }
  return false;
}

export class WegoSheet extends HTMLElement {
  #panel = null;
  #layer = null;
  /** Where focus goes when the sheet closes. */
  #returnTo = null;
  /** The width's media query, for a sheet that docks. */
  #dockMedia = null;
  /** The width's media query, for a sheet that is a full screen below it. */
  #sideMedia = null;
  /** Where the page stood when the full screen covered it. */
  #pageAt = null;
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

    if (this.hasAttribute('data-dock')) {
      this.#dockMedia = window.matchMedia(DOCK_FROM);
      this.#dockMedia.addEventListener('change', this.#onDockChange);
    }
    if (this.hasAttribute('data-full')) {
      this.#sideMedia = window.matchMedia(SIDE_PANEL);
      this.#sideMedia.addEventListener('change', this.#onSideChange);
      this.addEventListener('touchmove', this.#onTouchMove, { passive: false });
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
    this.#uncoverPage();
    this.#leave({ restoreFocus: false });
    this.#dockMedia?.removeEventListener('change', this.#onDockChange);
    this.#dockMedia = null;
    this.#sideMedia?.removeEventListener('change', this.#onSideChange);
    this.#sideMedia = null;
  }

  get open() {
    return this.hasAttribute('data-open');
  }

  /** True when the sheet stands beside the page at this width (lib/dock.js). */
  get docked() {
    return isDocked(this);
  }

  /** True when the sheet is a screen of its own at this width. */
  get #full() {
    return this.hasAttribute('data-full') && !window.matchMedia(SIDE_PANEL).matches;
  }

  /**
   * Names where focus goes when the sheet closes, for a sheet that is open already and
   * was given other content from the page (a docked panel: another row of the list).
   * @param {Element|null} element
   */
  returnFocusTo(element) {
    this.#returnTo = element;
  }

  /**
   * Asks before what was typed into the sheet is thrown away by doing something else
   * (opening another row in a docked panel, opening the other panel).
   *
   * @param {Element|null} [from] where focus returns after the question
   * @returns {Promise<boolean>} true when nothing unsaved is in the sheet, or the reader
   *          chose to give it up
   */
  async confirmLeave(from = null) {
    if (!this.open || !hasUnsavedInput(this)) return true;
    const title = this.querySelector('.ui-sheet__title')?.textContent.trim();
    return confirm({
      title: '要放棄還沒儲存的內容嗎？',
      message: title ? `「${title}」裡填的內容還沒儲存。` : '填的內容還沒儲存。',
      confirmLabel: '放棄',
      cancelLabel: '繼續編輯',
      danger: true,
      from,
    });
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

    this.#returnTo = from;
    this.#enter(this.#firstFocus() ?? this.#panel);

    if (this.#offset === null) this.#offset = this.#away();
    this.#moveTo(0, 0);
    this.dispatchEvent(new CustomEvent('wego-sheet:open', { bubbles: true }));
  }

  /**
   * Closes the sheet.
   * @param {object} [options]
   * @param {number} [options.velocity] px per ms the sheet is already moving at (a drag)
   * @param {boolean} [options.restoreFocus] false when something else takes the focus next
   */
  close({ velocity = 0, restoreFocus = true } = {}) {
    if (!this.open) return;
    this.removeAttribute('data-open');
    // The page first: the focus goes back to something on it
    this.#uncoverPage();
    this.#leave({ restoreFocus });
    this.#moveTo(this.#away(), velocity);
    this.dispatchEvent(new CustomEvent('wego-sheet:close', { bubbles: true }));
  }

  /** The field that gets the focus on opening, if this sheet names one for this device. */
  #firstFocus() {
    const field = this.querySelector('[data-sheet-focus]');
    return field?.dataset.sheetFocus === 'keys' && typesOnScreen() ? null : field;
  }

  /**
   * Takes its place among the page's layers: beside the page when docked, over it otherwise.
   * @param {HTMLElement|null} focus what gets the focus; null leaves the focus where it is
   */
  #enter(focus) {
    if (this.docked) {
      // One panel beside the page at a time
      for (const other of document.querySelectorAll('wego-sheet[data-dock][data-open]')) {
        if (other !== this) other.close({ restoreFocus: false });
      }
      this.#panel.removeAttribute('aria-modal');
      document.addEventListener('keydown', this.#onDockedKey);
      focus?.focus({ preventScroll: true });
      return;
    }
    this.#panel.setAttribute('aria-modal', 'true');
    this.#layer = openLayer(this, {
      returnTo: this.#returnTo,
      initialFocus: focus ?? this.#panel,
      onEscape: () => this.close(),
    });
  }

  /** Gives that place up again. */
  #leave({ restoreFocus = true } = {}) {
    document.removeEventListener('keydown', this.#onDockedKey);
    if (this.#layer) {
      this.#layer.close({ restoreFocus });
      this.#layer = null;
      return;
    }
    // Docked: the page was never switched off. Focus goes back to the opener from in here,
    // or from nowhere (Safari leaves it on <body> after a click on a button); a reader who
    // has moved on to something on the page stays there.
    const active = document.activeElement;
    const onThePage = active && active !== document.body && !this.contains(active);
    if (!restoreFocus || onThePage) return;
    const back = this.#returnTo;
    if (back instanceof HTMLElement && back.isConnected && back.getClientRects().length > 0) {
      back.focus({ preventScroll: true });
    } else {
      fallbackFocus();
    }
  }

  /** Esc closes a docked panel, unless the key was something else's (a menu, a layer on top). */
  #onDockedKey = (event) => {
    if (event.key !== 'Escape' || event.defaultPrevented || hasOpenLayer()) return;
    event.preventDefault();
    this.close();
  };

  /** The window crossed the width where the sheet docks: change kind where it stands. */
  #onDockChange = () => {
    if (!this.open) return;
    const inside = this.contains(document.activeElement) ? document.activeElement : null;
    this.#leave({ restoreFocus: false });
    // Over the page, the page cannot keep the focus; beside it, it may
    this.#enter(inside ?? (this.docked ? null : this.#panel));
  };

  /** The window crossed the width where the full screen becomes a panel on the right. */
  #onSideChange = () => {
    if (!this.open) return;
    if (this.#full) this.#coverPage();
    else this.#uncoverPage();
  };

  /** Full screen: a finger scrolls what can scroll in the panel, and never the window. */
  #onTouchMove = (event) => {
    if (!this.#full || !event.cancelable || event.touches.length > 1) return;
    if (!scrollsWithin(event.target, this)) event.preventDefault();
  };

  #coverPage() {
    if (this.#pageAt) return;
    this.#pageAt = { left: window.scrollX, top: window.scrollY };
    document.documentElement.setAttribute('data-page-covered', '');
  }

  /** The page is shown again, where it was: a keyboard may have scrolled it meanwhile. */
  #uncoverPage() {
    if (!this.#pageAt) return;
    document.documentElement.removeAttribute('data-page-covered');
    window.scrollTo({ ...this.#pageAt, behavior: 'instant' });
    this.#pageAt = null;
  }

  /** How far from its open position the panel is when closed. */
  #away() {
    return this.#full ? FULL_TRAVEL_PX : this.#size() + CLEARANCE_PX;
  }

  /** The panel's extent along the closing axis: its height as a sheet, its width as a panel. */
  #size() {
    if (this.#full) return FULL_TRAVEL_PX;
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
    // A sheet lands with a little spring; a screen that fades in has nothing to spring from
    const damping = this.#full ? 36 : 27;
    this.#animation = run({
      from: this.#offset,
      to: target,
      velocity,
      stiffness: opening ? 300 : 240,
      damping: opening ? damping : 30,
      onUpdate: (value) => this.#place(value),
      onDone: () => {
        this.#animation = null;
        if (opening) {
          if (this.#full) this.#coverPage();
          return;
        }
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
  document.addEventListener('click', async (event) => {
    const opener = event.target.closest?.('[data-sheet-open]');
    if (!opener) return;
    const sheet = document.getElementById(opener.getAttribute('data-sheet-open'));
    if (!(sheet instanceof WegoSheet)) return;
    if (sheet.open) {
      // Beside the page its button stays in reach: pressed again, it closes the panel
      if (sheet.docked) sheet.close();
      return;
    }
    if (sheet.docked) {
      // It takes the place of the panel that is open: not over something unsaved, unasked
      for (const other of document.querySelectorAll('wego-sheet[data-dock][data-open]')) {
        if (other instanceof WegoSheet && !(await other.confirmLeave(opener))) return;
      }
    }
    sheet.show({ from: returnTargetFor(opener) });
  });
}
