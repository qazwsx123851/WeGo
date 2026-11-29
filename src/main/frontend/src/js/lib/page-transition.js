/**
 * Page transitions between documents (docs/ui-design-guide.md, section 8; the styles are in
 * src/page-transition.css). The browser animates from the old page to the new one where it
 * can (cross-document view transitions: Chrome 126, Safari 18.2); elsewhere the page just
 * changes, and nothing here runs.
 *
 * Two things are decided in script, because CSS alone cannot know them:
 *
 * 1. The direction. Going from one item of a navigation bar to a later one, the new page
 *    comes in from the end of the bar and the old one leaves towards its start; going to an
 *    earlier item, the other way round. Any other change of page cross-fades.
 * 2. Which trip card becomes the header of the trip page (and back): of the many cards on
 *    the list, only the one that was pressed may carry the shared names.
 *
 * This file holds the rules as plain functions (tested with `npm test`); the entry file
 * page-transition.entry.js wires them to the `pageswap` and `pagereveal` events.
 */

/** The items of the two navigation bars, in the order templates/fragments/nav.html shows them. */
export const NAV_ORDER = {
  global: ['trips', 'expenses', 'documents', 'profile'],
  trip: ['overview', 'activities', 'expenses', 'documents', 'todos'],
};

/**
 * What a navigation bar belongs to: the trip for the trip bar (「/trips/12」, 「/demo/trip」),
 * the whole site for the global bar. Two pages are neighbours on a bar only inside the same
 * scope.
 *
 * @param {string} kind 'trip' | 'global' | anything else (no bar)
 * @param {string} pathname
 * @returns {string|null}
 */
export function navScope(kind, pathname) {
  if (kind === 'global') return '/';
  if (kind !== 'trip') return null;
  const parts = String(pathname).split('/').filter(Boolean);
  return parts.length >= 2 ? `/${parts[0]}/${parts[1]}` : null;
}

/**
 * The direction of a change of page, as a view transition type.
 *
 * @param {{kind?: string, item?: string, scope?: string|null}|null} from where the old page is on its bar
 * @param {{kind?: string, item?: string, scope?: string|null}|null} to   where the new page is
 * @returns {'nav-forward'|'nav-back'|null} null: not two different items of the same bar
 */
export function navDirection(from, to) {
  if (!from || !to || from.kind !== to.kind || !from.scope || from.scope !== to.scope) return null;
  const order = NAV_ORDER[to.kind];
  if (!order) return null;
  const before = order.indexOf(from.item);
  const after = order.indexOf(to.item);
  if (before < 0 || after < 0 || before === after) return null;
  return after > before ? 'nav-forward' : 'nav-back';
}
