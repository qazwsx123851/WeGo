/**
 * @param {MouseEvent} event a click
 * @returns {boolean} whether it is an ordinary click: the main button, no modifier key.
 *          Anything else asks the browser for a new tab or window, or to download, and
 *          the page leaves it alone.
 */
export function isPlainClick(event) {
  return event.button === 0 && !event.metaKey && !event.ctrlKey && !event.shiftKey && !event.altKey;
}
