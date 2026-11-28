/**
 * Page transitions: the part that has to run before the first frame of a page.
 *
 * Part of static/js/dist/first-paint.js (first-paint.entry.js), a classic script loaded
 * from fragments/head.html WITHOUT `defer`: `pagereveal` fires when the page is first drawn,
 * which is before a module or a deferred script has run. It is small on purpose — nothing
 * else belongs in a script that holds up the page.
 *
 * Markup it reads:
 *   <html data-nav-kind="trip" data-nav-item="expenses">   the layout writes these
 *   <a data-vt-card href="/trips/12"> … <h3 data-vt-part="title"> …   a card on a list
 *                                    (the card itself may carry data-vt-part too)
 *   <header data-vt-detail="/trips"> … data-vt-part="cover" … data-vt-part="title"
 *                                                           the page a card leads to
 *
 * Rules: lib/page-transition.js. Styles: src/page-transition.css.
 */
import { navDirection, navScope } from './lib/page-transition.js';

const KEY = 'wego:page-transition-from';

function here() {
  const { navKind: kind, navItem: item } = document.documentElement.dataset;
  return { kind, item, scope: navScope(kind, location.pathname), path: location.pathname };
}

/** The elements of this page that are shared with the page at `otherPath`. */
function sharedParts(otherPath) {
  // This page is the list: the card that leads there (or that we come back from)
  const card = [...document.querySelectorAll('a[data-vt-card]')].find((link) => link.pathname === otherPath);
  // The card itself can be a part (the boarding pass as a whole becomes the trip's board)
  if (card) return [...(card.matches('[data-vt-part]') ? [card] : []), ...card.querySelectorAll('[data-vt-part]')];

  // This page is what a card leads to, and the other page is its list
  const detail = document.querySelector('[data-vt-detail]');
  if (!detail || new URL(detail.dataset.vtDetail, location.href).pathname !== otherPath) return [];
  return [...document.querySelectorAll('[data-vt-part]')].filter((part) => !part.closest('[data-vt-card]'));
}

/** Names the shared parts for one transition; returns the function that takes the names off. */
function nameSharedParts(otherPath) {
  const parts = sharedParts(otherPath);
  for (const part of parts) part.style.viewTransitionName = `shared-${part.dataset.vtPart}`;
  return () => {
    for (const part of parts) part.style.removeProperty('view-transition-name');
  };
}

// Leaving: remember where this page was, and name what the next page shares with it
window.addEventListener('pageswap', (event) => {
  try {
    sessionStorage.setItem(KEY, JSON.stringify(here()));
  } catch {
    /* no storage: the next page cross-fades */
  }
  const destination = event.activation?.entry?.url;
  if (!event.viewTransition || !destination) return;
  const clear = nameSharedParts(new URL(destination).pathname);
  // The page may be kept for the back button: do not leave the names on it
  event.viewTransition.finished.then(clear, clear);
});

// Arriving
window.addEventListener('pagereveal', (event) => {
  let from = null;
  try {
    from = JSON.parse(sessionStorage.getItem(KEY));
    sessionStorage.removeItem(KEY);
  } catch {
    /* no storage */
  }
  if (!event.viewTransition || !from) return;

  const direction = navDirection(from, here());
  if (direction) event.viewTransition.types.add(direction);

  if (typeof from.path === 'string') {
    const clear = nameSharedParts(from.path);
    event.viewTransition.ready.then(clear, clear);
  }
});
