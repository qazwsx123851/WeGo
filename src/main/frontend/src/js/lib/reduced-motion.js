/**
 * The reader's "reduce motion" setting, in one place.
 *
 * Every component asks here, so a change in how the setting is read (or a way to force it
 * in a test) is made once. With the setting on, components switch state directly: nothing
 * moves, and nothing stops working.
 */

const QUERY = '(prefers-reduced-motion: reduce)';

// No matchMedia outside a browser (unit tests run in Node)
const media = typeof matchMedia === 'function' ? matchMedia(QUERY) : null;

export function prefersReducedMotion() {
  return media !== null && media.matches;
}

/**
 * Calls `listener(reduced)` whenever the setting changes.
 * @returns {() => void} stops listening
 */
export function onReducedMotionChange(listener) {
  if (media === null) return () => {};
  const handler = (event) => listener(event.matches);
  media.addEventListener('change', handler);
  return () => media.removeEventListener('change', handler);
}
