/**
 * Focus handling for layers that sit on top of the page: sheets, dialogs, the assistant
 * panel (docs/ui-design-guide.md, section 6.4).
 *
 * While a layer is open:
 * - everything else on the page is `inert` (cannot be clicked, focused or read),
 * - Tab moves through the layer and wraps around,
 * - Esc asks the layer to close,
 * and when it closes, focus goes back to the element that opened it.
 *
 * Elements marked `data-layer-keep` are left alone: the notification region and the live
 * region must stay usable while a layer is open.
 *
 * Layers stack. A dialog opened from a sheet makes the sheet inert too; closing the dialog
 * gives the sheet back.
 *
 * The page behind does not scroll while a layer is open.
 *
 * A component that keeps itself `inert` while closed must clear that before calling
 * `openLayer`.
 */

/** What Tab can stop at. A hidden field is not one, whatever its attributes say. */
export const FOCUSABLE = [
  'a[href]',
  'button:not([disabled])',
  'input:not([disabled]):not([type="hidden"])',
  'select:not([disabled])',
  'textarea:not([disabled])',
  '[tabindex]:not([tabindex="-1"])',
].join(',');

/** Open layers, the top one last. */
const stack = [];

/** The elements this module has made inert for the layer that is on top now. */
let inerted = [];

/**
 * The elements inside `container` that Tab stops at, in document order. A group of radio
 * buttons counts as one stop (the checked one, or the first), as it does natively.
 */
export function focusableIn(container) {
  // tabIndex < 0: reachable by script or arrow keys only (menu items, a roving tabindex)
  const visible = [...container.querySelectorAll(FOCUSABLE)].filter(
    (element) => element.tabIndex >= 0 && !element.closest('[inert]') && element.getClientRects().length > 0
  );
  const radioStops = new Map();
  for (const element of visible) {
    if (element.type !== 'radio' || !element.name) continue;
    const key = `${element.form?.id ?? ''}/${element.name}`;
    if (!radioStops.has(key) || element.checked) radioStops.set(key, element);
  }
  return visible.filter(
    (element) =>
      element.type !== 'radio' || !element.name || radioStops.get(`${element.form?.id ?? ''}/${element.name}`) === element
  );
}

/**
 * Isolates the layer that is on top: everything around it becomes inert, the layers under
 * it included. Called after every open and close, so the page always matches the stack —
 * also when layers are closed in another order than they were opened.
 *
 * Only elements this module switched off are switched back on; something another script
 * made inert stays that way.
 */
function applyIsolation() {
  for (const element of inerted) element.inert = false;
  const top = stack[stack.length - 1];
  inerted = top ? isolate(top.element) : [];
  lockScroll(stack.length > 0);
}

let lockedX = 0;
let lockedY = 0;

function holdScroll() {
  if (window.scrollX !== lockedX || window.scrollY !== lockedY) {
    window.scrollTo(lockedX, lockedY);
  }
}

/**
 * The page behind a layer does not scroll (components/base.css reads the attribute). Where
 * the scrollbar takes room, that room is kept, so the page does not jump sideways. iOS
 * WebKit may still scroll the document when a field inside a fixed sheet takes focus, so the
 * scroll offset is held where it stood when the layer opened.
 */
function lockScroll(locked) {
  const root = document.documentElement;
  if (locked === root.hasAttribute('data-layer-open')) return;
  if (locked) {
    lockedX = window.scrollX;
    lockedY = window.scrollY;
    root.style.setProperty('--scrollbar-gap', `${Math.max(0, window.innerWidth - root.clientWidth)}px`);
    root.setAttribute('data-layer-open', '');
    window.addEventListener('scroll', holdScroll, { passive: true });
  } else {
    window.removeEventListener('scroll', holdScroll);
    root.removeAttribute('data-layer-open');
    root.style.removeProperty('--scrollbar-gap');
  }
}

/**
 * Makes the page around `element` inert and returns the elements this call changed.
 * Walks up from the layer to <body>; at each level the siblings are switched off.
 */
function isolate(element) {
  const changed = [];
  let node = element;
  while (node.parentElement && node !== document.body) {
    for (const sibling of node.parentElement.children) {
      if (sibling === node || sibling.inert || sibling.hasAttribute('data-layer-keep')) continue;
      // <script>, <style>, <template>… have nothing to switch off
      if (!(sibling instanceof HTMLElement) || /^(SCRIPT|STYLE|TEMPLATE|LINK)$/.test(sibling.tagName)) continue;
      sibling.inert = true;
      changed.push(sibling);
    }
    node = node.parentElement;
  }
  return changed;
}

function onKeydown(event) {
  const layer = stack[stack.length - 1];
  if (!layer) return;

  if (event.key === 'Escape') {
    // A menu or a date picker inside the layer may have used Esc for itself
    if (event.defaultPrevented) return;
    event.preventDefault();
    layer.onEscape?.();
    return;
  }
  if (event.key !== 'Tab') return;

  // Tab is moved by hand rather than left to the browser. Safari on macOS does not stop at
  // buttons and links by default, so the browser's own order would skip most of a dialog
  // and then leave it.
  event.preventDefault();
  const items = focusableIn(layer.element);
  if (items.length === 0) {
    layer.element.focus({ preventScroll: true });
    return;
  }
  const index = items.indexOf(document.activeElement);
  let next;
  if (index === -1) {
    // Focus is on the layer itself or was lost: start from the matching end
    next = event.shiftKey ? items.length - 1 : 0;
  } else {
    next = (index + (event.shiftKey ? -1 : 1) + items.length) % items.length;
  }
  items[next].focus();
}

/**
 * Opens a layer: isolates it, moves focus into it and starts handling Tab and Esc.
 *
 * @param {HTMLElement} element the layer (give it `tabindex="-1"` so it can take focus
 *        when it has nothing focusable inside)
 * @param {object} [options]
 * @param {Element|null} [options.returnTo] where focus goes on close; default: the element
 *        that has focus now
 * @param {HTMLElement|null} [options.initialFocus] what to focus inside; default: the
 *        first focusable element, or the layer itself
 * @param {() => void} [options.onEscape] called when Esc is pressed while this layer is
 *        on top; the layer decides whether and how to close
 * @returns {{close: (options?: {restoreFocus?: boolean}) => void}}
 */
export function openLayer(element, { returnTo = document.activeElement, initialFocus = null, onEscape } = {}) {
  const layer = { element, returnTo, onEscape };
  if (stack.length === 0) document.addEventListener('keydown', onKeydown);
  stack.push(layer);
  applyIsolation();

  const target = initialFocus ?? focusableIn(element)[0] ?? element;
  target.focus({ preventScroll: true });

  let closed = false;
  return {
    close({ restoreFocus = true } = {}) {
      if (closed) return;
      closed = true;

      const index = stack.indexOf(layer);
      if (index !== -1) stack.splice(index, 1);
      if (stack.length === 0) document.removeEventListener('keydown', onKeydown);
      applyIsolation();

      if (!restoreFocus) return;
      const back = layer.returnTo;
      if (back instanceof HTMLElement && back.isConnected && back.getClientRects().length > 0) {
        back.focus({ preventScroll: true });
      } else {
        // The opener is gone (its row was replaced, the list re-rendered): land on the
        // page content rather than on <body>, so the next Tab starts somewhere sensible
        fallbackFocus();
      }
    },
  };
}

/**
 * Puts focus somewhere sensible when the element it should return to is gone: the layer
 * underneath if there is one, else the page's content.
 */
export function fallbackFocus() {
  // Another layer is still open underneath: stay in it (the page content is inert)
  const below = stack[stack.length - 1];
  if (below) {
    (focusableIn(below.element)[0] ?? below.element).focus({ preventScroll: true });
    return;
  }
  const main = document.getElementById('main-content') ?? document.querySelector('main');
  if (!main) return;
  if (!main.hasAttribute('tabindex')) main.setAttribute('tabindex', '-1');
  main.focus({ preventScroll: true });
}

/**
 * Where focus should return when `trigger` opened a layer. Usually the trigger itself. An
 * item of a menu is gone by then (the menu closes when an item is chosen), so for an item
 * it is the button of its menu.
 *
 * @param {Element} trigger
 * @returns {Element}
 */
export function returnTargetFor(trigger) {
  if (!trigger.closest('[role="menu"]')) return trigger;
  return trigger.closest('wego-menu')?.querySelector('[data-menu-button]') ?? trigger;
}

/** True while at least one layer is open. */
export function hasOpenLayer() {
  return stack.length > 0;
}
