/**
 * <wego-toast-region> — the one place notifications appear (docs/ui-design-guide.md, 6.5).
 *
 * The layout renders the element on every page (fragments/components.html,
 * `toast-container`). Messages come from three sources and all look and behave the same:
 * - the server: `success` / `error` set by a controller are rendered inside the element
 *   and taken over here when the page loads;
 * - bundled code: `toast({ type, title, message })` from this module;
 * - the older scripts in static/js and inline scripts: `Toast.success('…')`
 *   (legacy-toast.js forwards here).
 *
 * Behaviour:
 * - success, info and warning close by themselves after 4.5 s; the countdown pauses while
 *   the pointer or keyboard focus is on the notifications;
 * - an error never closes by itself and is announced at once (`role="alert"`);
 * - several notifications stack; hovering, focusing or tapping the stack spreads it out;
 * - a notification can be swiped away sideways, or closed with its button.
 *
 * Without this script the server's messages still show; they just stay on screen.
 */
import { icon } from '../lib/icon.js';
import { splitMessage } from '../lib/message.js';
import { prefersReducedMotion } from '../lib/reduced-motion.js';

const TYPES = {
  success: { tone: 'pos', icon: 'check' },
  error: { tone: 'neg', icon: 'alert' },
  warning: { tone: 'warn', icon: 'alert' },
  info: { tone: 'info', icon: 'info' },
};

const VISIBLE_MS = 4500;
const MAX_NOTIFICATIONS = 4;
const REMOVE_AFTER_MS = 420; // the exit transition, with a margin
const COLLAPSE_DELAY_MS = 260;

const NO_TIMER = { cancel() {}, pause() {}, play() {} };

export class WegoToastRegion extends HTMLElement {
  /** Notifications on screen, the newest first. */
  #items = [];
  /** Spread out (and countdowns paused) because the reader is looking at them. */
  #open = false;
  #collapseTimer = 0;

  connectedCallback() {
    if (this.hasAttribute('data-ready')) return;

    // Take over what the server rendered. The server writes the whole message as the
    // title; give it the same two lines a notification made here has.
    for (const element of this.querySelectorAll(':scope > .ui-toast')) {
      const title = element.querySelector('.ui-toast__title');
      if (title && !element.querySelector('.ui-toast__msg')) {
        const parts = splitMessage(title.textContent);
        if (parts.message) {
          title.textContent = parts.title;
          title.after(messageLine(parts.message));
        }
      }
      this.#adopt(element, element.querySelector('.ui-toast__bar') ? VISIBLE_MS : 0);
    }

    this.addEventListener('pointerover', (event) => {
      if (event.pointerType !== 'mouse') return;
      clearTimeout(this.#collapseTimer);
      this.#setOpen(true);
    });
    this.addEventListener('pointerout', (event) => {
      if (event.pointerType !== 'mouse' || this.contains(event.relatedTarget)) return;
      this.#collapseLater();
    });
    this.addEventListener('focusin', () => {
      clearTimeout(this.#collapseTimer);
      this.#setOpen(true);
    });
    this.addEventListener('focusout', (event) => {
      if (!this.contains(event.relatedTarget)) this.#collapseLater();
    });
    // A touch outside the stack folds it again
    document.addEventListener('pointerdown', (event) => {
      if (this.#open && event.pointerType !== 'mouse' && !this.contains(event.target)) this.#setOpen(false);
    });

    this.setAttribute('data-ready', '');
    this.#layout();
  }

  /**
   * Shows a notification.
   *
   * @param {object} options
   * @param {'success'|'error'|'warning'|'info'} [options.type]
   * @param {string} options.title what happened, in one sentence
   * @param {string} [options.message] a second line: what to do next
   * @param {number} [options.duration] ms before it closes; 0 keeps it until closed.
   *        Default 4500. Ignored for errors, which always stay.
   * @returns {HTMLElement} the notification
   */
  show({ type = 'info', title, message = '', duration } = {}) {
    const kind = TYPES[type] ? type : 'info';
    const { tone, icon: iconName } = TYPES[kind];
    const ms = kind === 'error' ? 0 : (duration ?? VISIBLE_MS);

    const element = document.createElement('div');
    element.className = 'ui-toast';
    element.dataset.type = tone;
    element.dataset.testid = `toast-${kind}`;
    if (kind === 'error') element.setAttribute('role', 'alert');

    const iconBox = document.createElement('span');
    iconBox.className = 'ui-toast__icon';
    iconBox.appendChild(icon(iconName, 16));

    const text = document.createElement('span');
    text.className = 'ui-toast__text';
    const titleElement = document.createElement('span');
    titleElement.className = 'ui-toast__title';
    titleElement.dataset.testid = 'toast-title';
    titleElement.textContent = title ?? '';
    text.appendChild(titleElement);
    if (message) text.appendChild(messageLine(message));

    const close = document.createElement('button');
    close.type = 'button';
    close.className = 'ui-toast__close';
    close.dataset.toastClose = '';
    close.dataset.testid = 'toast-close';
    close.setAttribute('aria-label', '關閉通知');
    close.appendChild(icon('x', 16));

    element.append(iconBox, text, close);
    if (ms > 0) {
      const bar = document.createElement('i');
      bar.className = 'ui-toast__bar';
      element.appendChild(bar);
    }

    // Start above its place and let the layout bring it in
    element.style.opacity = '0';
    element.style.transform = 'translateY(-18px) scale(.92)';
    this.appendChild(element);
    this.#adopt(element, ms);

    if (this.#items.length > MAX_NOTIFICATIONS) {
      // Make room: drop the oldest one that is not an error; errors go last
      const oldestFirst = [...this.#items].reverse();
      const victim = oldestFirst.find((item) => item.element.dataset.type !== 'neg') ?? oldestFirst[0];
      this.dismiss(victim.element);
    }

    void element.offsetHeight; // commit the starting style before the layout changes it
    this.#layout();
    return element;
  }

  /**
   * Closes a notification.
   * @param {HTMLElement} element
   * @param {-1|0|1} [direction] the side it leaves to after a swipe; 0 shrinks it in place
   */
  dismiss(element, direction = 0) {
    const item = this.#items.find((candidate) => candidate.element === element);
    if (!item) {
      // Not one of ours any more (already closing) or never was: nothing to do
      return;
    }
    item.timer.cancel();
    this.#items = this.#items.filter((candidate) => candidate !== item);

    // Keyboard focus was on this notification: move it to the next one instead of losing it
    if (element.contains(document.activeElement)) {
      this.#items[0]?.element.querySelector('.ui-toast__close')?.focus();
    }

    element.style.pointerEvents = 'none';
    element.style.opacity = '0';
    element.style.transform = direction
      ? `${item.base} translateX(${direction * 120}%)`
      : `${item.base} scale(.9)`;
    if (prefersReducedMotion()) {
      element.remove();
    } else {
      setTimeout(() => element.remove(), REMOVE_AFTER_MS);
    }

    // With one notification left there is nothing to spread out. Also covers the case
    // where the pointer was on the closed one and no "pointer left" event will come.
    if (this.#items.length < 2 && this.#open) {
      this.#open = false;
      for (const other of this.#items) other.timer.play();
    }
    this.#layout();
  }

  #adopt(element, ms) {
    const item = { element, base: '', timer: NO_TIMER };
    this.#items.unshift(item);

    if (ms > 0) {
      const bar = element.querySelector('.ui-toast__bar');
      // The bar's animation is the countdown: pausing it pauses the notification, and a
      // tab in the background does not use up the time.
      item.timer = bar.animate([{ transform: 'scaleX(1)' }, { transform: 'scaleX(0)' }], {
        duration: ms,
        easing: 'linear',
        fill: 'forwards',
      });
      item.timer.finished.then(() => this.dismiss(element)).catch(() => {});
      if (this.#open) item.timer.pause();
    }

    element.querySelector('[data-toast-close]')?.addEventListener('click', () => this.dismiss(element));
    this.#enableSwipe(item);
  }

  #enableSwipe(item) {
    const { element } = item;
    let pointerId = null;
    let startX = 0;
    let startTime = 0;
    let dx = 0;

    element.addEventListener('pointerdown', (event) => {
      if (event.target.closest('button')) return;
      pointerId = event.pointerId;
      startX = event.clientX;
      startTime = performance.now();
      dx = 0;
      element.setPointerCapture(pointerId);
      element.style.transition = 'none';
    });
    element.addEventListener('pointermove', (event) => {
      if (event.pointerId !== pointerId) return;
      dx = event.clientX - startX;
      element.style.transform = `${item.base} translateX(${dx}px)`;
      element.style.opacity = String(1 - Math.min(Math.abs(dx) / 260, 0.6));
    });
    const release = (event) => {
      if (event.pointerId !== pointerId) return;
      pointerId = null;
      element.style.transition = '';
      const speed = dx / Math.max(performance.now() - startTime, 1);
      // Far enough, or a quick flick
      if (Math.abs(dx) > 90 || (Math.abs(speed) > 0.6 && Math.abs(dx) > 20)) {
        this.dismiss(element, Math.sign(dx));
        return;
      }
      element.style.transform = item.base;
      element.style.opacity = '1';
      // A tap (touch has no hover): spread the stack out, or fold it
      const tap = Math.abs(dx) < 6 && event.type === 'pointerup' && event.pointerType !== 'mouse';
      if (tap && this.#items.length > 1) this.#setOpen(!this.#open);
    };
    element.addEventListener('pointerup', release);
    element.addEventListener('pointercancel', release);
  }

  #collapseLater() {
    clearTimeout(this.#collapseTimer);
    this.#collapseTimer = setTimeout(() => this.#setOpen(false), COLLAPSE_DELAY_MS);
  }

  #setOpen(open) {
    if (this.#open === open) return;
    this.#open = open;
    for (const item of this.#items) {
      if (open) item.timer.pause();
      else item.timer.play();
    }
    this.#layout();
  }

  /** Folded: a stack with the newest in front. Open: a column, every one readable. */
  #layout() {
    let y = 0;
    this.#items.forEach((item, index) => {
      item.base = this.#open
        ? `translateY(${y}px)`
        : `translateY(${index * 10}px) scale(${1 - index * 0.05})`;
      item.element.style.transform = item.base;
      item.element.style.opacity = !this.#open && index > 2 ? '0' : '1';
      item.element.style.zIndex = String(50 - index);
      y += item.element.offsetHeight + 8;
    });
    const folded = this.#items.length ? this.#items[0].element.offsetHeight + 24 : 0;
    this.style.height = `${this.#open ? y : folded}px`;
  }
}

function messageLine(text) {
  const element = document.createElement('span');
  element.className = 'ui-toast__msg';
  element.dataset.testid = 'toast-message';
  element.textContent = text;
  return element;
}

/**
 * Shows a notification from anywhere in bundled code.
 * @see WegoToastRegion#show
 */
export function toast(options) {
  return region().show(options);
}

/** An error that stays until the reader closes it. `text` is one string (see splitMessage). */
export function notifyError(text) {
  return toast({ type: 'error', ...splitMessage(text) });
}

/** The page's notification region; created when a page has none (a bare test page). */
function region() {
  let element = document.querySelector('wego-toast-region');
  if (!element) {
    element = document.createElement('wego-toast-region');
    element.id = 'toast-container';
    element.dataset.testid = 'toast-region';
    element.dataset.ui = 'v3';
    element.dataset.layerKeep = '';
    element.setAttribute('role', 'status');
    element.setAttribute('aria-live', 'polite');
    document.body.appendChild(element);
  }
  return element;
}

export function defineToastRegion() {
  if (!customElements.get('wego-toast-region')) {
    customElements.define('wego-toast-region', WegoToastRegion);
  }
}
