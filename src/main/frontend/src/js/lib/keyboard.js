/**
 * The keyboard on the screen, where it covers the window instead of making it smaller.
 *
 * iOS leaves the window (the layout viewport: what `position: fixed` is placed in) as tall
 * as it was and slides it up behind the keyboard, as far as it takes to show the field
 * that has the focus. A panel at the window's bottom edge keeps its place in the window, so
 * its head is pushed out at the top. `interactive-widget=resizes-content` (fragments/
 * head.html) asks for a window that gets smaller instead; Android does that, iOS does not
 * read it.
 *
 * This module says what can be seen of the window, on <html>:
 *
 *   data-keyboard    "open" while a keyboard covers part of the window; "held" while the
 *                    window is only being moved under it (a finger drags the page), so a
 *                    stylesheet can follow that without a transition
 *   --view-top       px from the window's top edge to the part that can be seen
 *   --view-bottom    px from the window's bottom edge to it
 *   --view-height    px the part that can be seen is tall
 *
 * A component that wants to stand in that part reads them (components/assistant.css is
 * the one that does). Nothing else changes: a page that does not read them is as before.
 *
 * iOS reports the new size once the keyboard has arrived, a moment after it started to
 * move. For a field inside an element marked `data-keyboard-fit` the size of the last
 * keyboard is remembered (in this browser, under `wego_keyboard`) and shown at once when
 * the field gets the focus, so the component moves with the keyboard, not after it. The
 * guess stands until the window says otherwise, at most WAIT_MS; without a keyboard by
 * then (one with keys is attached) it is taken back and not made again.
 *
 * The decisions are in `fitOf` and `keyboardState`, which touch nothing (unit tests:
 * test/keyboard.test.js); `followKeyboard` is the part that listens and writes.
 */

/** px the visible part must be shorter than the window: less is a toolbar, not a keyboard. */
const MIN_COVERED = 100;
/** ms a guess stands, and a reading that contradicts it is taken for the way there. */
export const WAIT_MS = 1000;
const KEY = 'wego_keyboard';
const FIT = '[data-keyboard-fit]';
const TYPED_IN = 'textarea, input, [contenteditable]';

const CLOSED = Object.freeze({ open: false, top: 0, bottom: 0, height: 0 });

/** True where typing brings up a keyboard on the screen: the main way in is a finger. */
export function typesOnScreen(win = window) {
  return win.matchMedia?.('(hover: none) and (pointer: coarse)').matches ?? false;
}

/**
 * What one reading of the window says.
 *
 * @param {object} view
 * @param {number} view.windowHeight the window's height (`innerHeight`)
 * @param {number} view.top how far down the window the visible part starts (`visualViewport.offsetTop`)
 * @param {number} view.height the visible part's height (`visualViewport.height`)
 * @param {number} [view.scale] 1 unless the page is zoomed with two fingers
 * @returns {{open: boolean, top: number, bottom: number, height: number}}
 */
export function fitOf({ windowHeight, top, height, scale = 1 }) {
  // Zoomed in, the visible part is small for another reason
  if (Math.abs(scale - 1) > 0.01 || windowHeight - height < MIN_COVERED) return CLOSED;
  const from = Math.max(0, Math.round(top));
  const tall = Math.floor(height);
  return { open: true, top: from, bottom: Math.max(0, Math.round(windowHeight - from - tall)), height: tall };
}

/**
 * What is shown, from what is measured and what is expected. Each method returns what to
 * show now, or null when what is shown stays.
 *
 * @param {{covered: number, width: number}|null} [known] the last keyboard seen
 */
export function keyboardState(known = null) {
  /** A change that was announced by the focus and is not measured yet. */
  let expected = null;
  let last = known ? { covered: known.covered, width: known.width } : null;

  return {
    /** The last keyboard seen, to keep for the next visit. */
    get known() {
      return last;
    },

    /**
     * The window was measured.
     * @param {object} view see `fitOf`; with `windowWidth`
     * @param {number} now ms
     * @param {boolean} [keep] remember this keyboard for the next guess
     */
    measured(view, now, keep = false) {
      const fit = fitOf(view);
      // On the way to what is expected the window still says the opposite
      if (expected && now < expected.until && fit.open !== expected.open) return null;
      expected = null;
      if (fit.open && keep) {
        last = { covered: Math.round(view.windowHeight - fit.height), width: view.windowWidth };
      }
      return fit;
    },

    /**
     * A field a keyboard comes for has the focus.
     *
     * At this instant iOS has not yet panned `visualViewport.offsetTop` (`view.top` is
     * usually 0), so the rising keyboard covers the bottom `last.covered` px of the part
     * currently on screen (`[view.top, view.top + height]`), leaving the top `height` px
     * starting at `view.top` unobscured. Moving the field into that upper band immediately
     * also keeps iOS from needing to pan the window; if it still pans later, `followKeyboard`
     * hands over `top`/`bottom` without a transition so nothing jumps on screen.
     */
    coming(view, now) {
      const fit = fitOf(view);
      if (fit.open) {
        // It is up already (the focus came from another field)
        expected = null;
        return fit;
      }
      expected = { open: true, until: now + WAIT_MS };
      // A keyboard seen at another width (the device was turned) says nothing about this one
      if (!last || last.width !== view.windowWidth) return null;
      const height = Math.floor(view.windowHeight - last.covered);
      if (height <= 0) return null;
      const top = Math.max(0, Math.round(view.top));
      return { open: true, top, bottom: Math.max(0, Math.round(view.windowHeight - top - height)), height };
    },

    /** The focus left for something no keyboard comes for. */
    going(now) {
      expected = { open: false, until: now + WAIT_MS };
      return CLOSED;
    },

    /** The wait is over: what is measured holds. */
    settled(view) {
      const fit = fitOf(view);
      // No keyboard came: no guess the next time
      if (expected?.open && !fit.open) last = null;
      expected = null;
      return fit;
    },
  };
}

function recall() {
  try {
    const kept = JSON.parse(window.localStorage.getItem(KEY));
    const whole = kept && [kept.covered, kept.width].every(Number.isFinite);
    return whole ? { covered: kept.covered, width: kept.width } : null;
  } catch {
    return null;
  }
}

function store(known) {
  try {
    if (known) window.localStorage.setItem(KEY, JSON.stringify(known));
    else window.localStorage.removeItem(KEY);
  } catch {
    // Without storage the first keyboard of each page is followed a moment late
  }
}

/** Starts saying on <html> what can be seen of the window. */
export function followKeyboard() {
  const view = window.visualViewport;
  if (!view) return;
  const root = document.documentElement;
  const state = keyboardState(recall());
  let kept = state.known;
  let shown = CLOSED;
  let frame = 0;
  let resized = false;
  let timer = 0;

  const reading = () => ({
    windowHeight: window.innerHeight,
    windowWidth: window.innerWidth,
    top: view.offsetTop,
    height: view.height,
    scale: view.scale,
  });

  /** True when the focus is in a field of a component that stands in the visible part. */
  const fitting = (field = document.activeElement) =>
    field instanceof Element && field.matches(TYPED_IN) && field.closest(FIT) !== null;

  const show = (fit, moving = false) => {
    if (!fit) return;
    if (!fit.open) {
      shown = CLOSED;
      root.removeAttribute('data-keyboard');
      for (const name of ['--view-top', '--view-bottom', '--view-height']) root.style.removeProperty(name);
      return;
    }
    // If the keyboard was already open and `top` shifted (`visualViewport.offsetTop` panned),
    // compensate immediately (`held`) so the panel stays motionless in screen coordinates.
    const panned = shown.open && fit.top !== shown.top;
    shown = fit;
    root.style.setProperty('--view-top', `${fit.top}px`);
    root.style.setProperty('--view-bottom', `${fit.bottom}px`);
    root.style.setProperty('--view-height', `${fit.height}px`);
    root.setAttribute('data-keyboard', (moving || panned) && root.hasAttribute('data-keyboard') ? 'held' : 'open');
  };

  const remember = () => {
    if (state.known === kept) return;
    kept = state.known;
    store(kept);
  };

  // Several events arrive for one change: read once, before the next frame is drawn
  const onView = (event) => {
    resized ||= event.type === 'resize';
    if (frame) return;
    frame = requestAnimationFrame(() => {
      frame = 0;
      show(state.measured(reading(), performance.now(), fitting()), !resized);
      resized = false;
      remember();
    });
  };
  view.addEventListener('resize', onView);
  view.addEventListener('scroll', onView);

  const settleLater = () => {
    clearTimeout(timer);
    timer = setTimeout(() => {
      show(state.settled(reading()));
      remember();
    }, WAIT_MS);
  };

  document.addEventListener('focusin', (event) => {
    if (!typesOnScreen() || !fitting(event.target)) return;
    show(state.coming(reading(), performance.now()));
    settleLater();
  });

  document.addEventListener('focusout', (event) => {
    if (!root.hasAttribute('data-keyboard') || !fitting(event.target)) return;
    // To another field: the keyboard stays
    if (event.relatedTarget instanceof Element && event.relatedTarget.matches(TYPED_IN)) return;
    show(state.going(performance.now()));
    settleLater();
  });
}
