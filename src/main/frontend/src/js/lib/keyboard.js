/**
 * The keyboard on the screen. It covers the lower part of the window and leaves the window
 * (the layout viewport: what `position: fixed` is placed in) as tall as it was:
 * `interactive-widget=resizes-visual` in fragments/head.html asks every browser for that,
 * and it is the only way iOS does without faults (`resizes-content` came with Safari 27.3
 * and makes the page slide and jump: WebKit bug 332686).
 *
 * This module says what can be seen of the window, on <html>:
 *
 *   data-keyboard    "open" while a keyboard covers part of the window; "held" while the
 *                    window is only being moved under it, so a stylesheet can follow that
 *                    without a transition
 *   --view-top       px from the window's top edge to the part that can be seen
 *   --view-bottom    px from the window's bottom edge to it
 *   --view-height    px the part that can be seen is tall
 *
 * A component that wants to stand in that part reads them (components/assistant.css is
 * the one that does). Nothing else changes: a page that does not read them is as before.
 * `aroundView` lets its script look at the page right before and right after a change.
 *
 * For a field inside an element marked `data-keyboard-fit` two things more:
 *
 * - A tap on it does not reach the browser: the focus is given by script, with
 *   `preventScroll`. When iOS gives the focus itself it always slides the window up until
 *   the field is in the middle of what is left, also when the field could be seen all
 *   along, and the component's head goes out at the top. (WebKit, WKContentViewInteraction:
 *   `_zoomToRevealFocusedElement` returns early only for `preventScroll`.)
 * - iOS reports the new size once the keyboard has arrived. So the size of the last
 *   keyboard is remembered (in this browser, under `wego_keyboard`) and shown at once when
 *   the field gets the focus: the component moves with the keyboard, not after it. On a
 *   phone's first keyboard the size is estimated. The guess stands until the window says
 *   otherwise, at most WAIT_MS; without a keyboard by then (one with keys is attached) it is
 *   taken back and not made again until a keyboard has been seen.
 *
 * The decisions are in `fitOf` and `keyboardState`, which touch nothing (unit tests:
 * test/keyboard.test.js); `followKeyboard` is the part that listens and writes.
 */

/** px the visible part must be shorter than the window: less is a toolbar, not a keyboard. */
const MIN_COVERED = 100;
/** ms a guess stands, and a reading that contradicts it is taken for the way there. */
export const WAIT_MS = 1000;
/** The share of a phone's window, held upright, that its first keyboard is taken to cover. */
const FIRST_GUESS = 0.45;
/** px: a window wider than this is not a phone held upright. */
const PHONE_WIDTH = 640;
/** A touch that moves further (px) or lasts longer (ms) is not a tap. */
const TAP_PX = 10;
const TAP_MS = 500;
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
 * @param {number} view.windowHeight the window's height, keyboard or not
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
 * @param {{covered: number, width: number}|null} [known] the last keyboard seen; `covered`
 *        is 0 when one was expected and none came
 */
export function keyboardState(known = null) {
  /** A change that was announced by the focus and is not measured yet. */
  let expected = null;
  let last = known ? { covered: known.covered, width: known.width } : null;

  /** px the keyboard that is on its way will cover; 0 when there is nothing to go by. */
  const guess = (view) => {
    // A keyboard seen at another width (the device was turned) says nothing about this one
    if (last && last.width === view.windowWidth) return last.covered;
    const upright = view.windowWidth <= PHONE_WIDTH && view.windowHeight > view.windowWidth;
    return upright && last?.covered !== 0 ? Math.round(view.windowHeight * FIRST_GUESS) : 0;
  };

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

    /** A field a keyboard comes for has the focus. The window has not moved: it will cover the bottom. */
    coming(view, now) {
      const fit = fitOf(view);
      if (fit.open) {
        // It is up already (the focus came from another field)
        expected = null;
        return fit;
      }
      expected = { open: true, until: now + WAIT_MS };
      const covered = guess(view);
      const height = Math.floor(view.windowHeight - covered);
      if (covered < MIN_COVERED || height <= 0) return null;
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
      if (expected?.open && !fit.open) last = { covered: 0, width: view.windowWidth };
      expected = null;
      return fit;
    },
  };
}

const watchers = new Set();

/**
 * Lets a component see the page as it is right before what can be seen changes, and again
 * right after.
 *
 * @param {() => (void | ((change: {moving: boolean}) => void))} before called ahead of
 *        every change; what it returns is called once the change is written. `moving` is
 *        true when the window is only being moved under the keyboard (`held`).
 */
export function aroundView(before) {
  watchers.add(before);
}

/**
 * Makes iOS draw the cursor where `field` is now. It draws the cursor itself, over the page,
 * and asks for its place when the selection changes or something scrolls; a field that was
 * moved (a transform) leaves it behind until something is typed. So the field scrolls by a
 * pixel and back, before anything is drawn.
 *
 * @param {HTMLTextAreaElement} field
 */
export function placeCursor(field) {
  const { scrollTop } = field;
  const { paddingBottom } = field.style;
  // Room to scroll in, also when all the text fits
  field.style.paddingBottom = `${field.offsetHeight + 200}px`;
  field.scrollTop = scrollTop + 1;
  field.style.paddingBottom = paddingBottom;
  field.scrollTop = scrollTop;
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
    // Without storage the first keyboard of each page is estimated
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
    // iOS makes `innerHeight` smaller while the window is moved under the keyboard; what
    // `position: fixed` is placed in keeps its height
    windowHeight: Math.max(window.innerHeight, root.clientHeight),
    windowWidth: window.innerWidth,
    top: view.offsetTop,
    height: view.height,
    scale: view.scale,
  });

  /** True for a field of a component that stands in the visible part. */
  const fitting = (field = document.activeElement) =>
    field instanceof Element && field.matches(TYPED_IN) && field.closest(FIT) !== null;

  const write = (fit, moving) => {
    if (!fit.open) {
      root.removeAttribute('data-keyboard');
      for (const name of ['--view-top', '--view-bottom', '--view-height']) root.style.removeProperty(name);
      return;
    }
    root.style.setProperty('--view-top', `${fit.top}px`);
    root.style.setProperty('--view-bottom', `${fit.bottom}px`);
    root.style.setProperty('--view-height', `${fit.height}px`);
    root.setAttribute('data-keyboard', moving ? 'held' : 'open');
  };

  const show = (fit, scrolled = false) => {
    if (!fit) return;
    if (fit.open === shown.open && fit.top === shown.top && fit.bottom === shown.bottom && fit.height === shown.height) return;
    // The window was moved under a keyboard that is up: the component keeps its place on
    // the screen only if it follows at once
    const moving = fit.open && shown.open && (scrolled || fit.top !== shown.top);
    shown = fit;
    const after = [...watchers].map((before) => before());
    write(fit, moving);
    for (const done of after) done?.({ moving });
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

  // A tap on such a field: the focus comes from here, so the window stays where it is. A
  // field that has the focus is left alone (the tap places the cursor), and so are a long
  // press and a drag.
  let touch = null;
  document.addEventListener('touchstart', (event) => {
    const [finger] = event.touches;
    const single = event.touches.length === 1 && fitting(event.target) && !event.target.disabled;
    touch = single ? { field: event.target, x: finger.clientX, y: finger.clientY, at: event.timeStamp } : null;
  }, { passive: true });
  document.addEventListener('touchend', (event) => {
    const began = touch;
    touch = null;
    if (!began || !event.cancelable || !typesOnScreen() || document.activeElement === began.field) return;
    const [finger] = event.changedTouches;
    if (Math.hypot(finger.clientX - began.x, finger.clientY - began.y) > TAP_PX) return;
    if (event.timeStamp - began.at > TAP_MS) return;
    event.preventDefault();
    began.field.focus({ preventScroll: true });
  }, { passive: false });
}
