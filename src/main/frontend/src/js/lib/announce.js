/**
 * Announcements for screen readers: the result of an action that changes the page without
 * moving focus (a reorder, a save).
 *
 * There is one live region per page, rendered by the layout (`#live-region`). A page
 * without it (a fragment opened on its own, a test page) gets one created on first use.
 */

const REGION_ID = 'live-region';

function region() {
  let element = document.getElementById(REGION_ID);
  if (!element) {
    element = document.createElement('div');
    element.id = REGION_ID;
    element.className = 'sr-only';
    element.setAttribute('aria-live', 'polite');
    element.setAttribute('aria-atomic', 'true');
    // Stays readable while a sheet or dialog makes the rest of the page inert (focus.js)
    element.dataset.layerKeep = '';
    document.body.appendChild(element);
  }
  return element;
}

/**
 * Has the screen reader say `text` when it is next idle.
 *
 * The region is emptied first and filled a moment later: a screen reader only speaks when
 * the content changes, so saying the same sentence twice in a row needs the gap.
 */
export function announce(text) {
  const element = region();
  element.textContent = '';
  setTimeout(() => {
    element.textContent = text;
  }, 40);
}
