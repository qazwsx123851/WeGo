/**
 * Marks the document once the bundle has run and the elements on the page are defined
 * (the lazy ones included, app.entry.js): <html data-app-js="ready">.
 *
 * Tests wait for this before using anything the bundle provides, and it is the quickest way
 * to tell in DevTools whether the bundle loaded (a CSP or caching problem leaves it unset).
 */
export function markReady(root = document.documentElement) {
  root.dataset.appJs = 'ready';
}
