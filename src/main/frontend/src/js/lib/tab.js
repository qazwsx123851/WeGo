/**
 * This tab's name, sent with every request the page makes that changes something (htmx's:
 * js/htmx-setup.js; the page's own: the route's new order, a document's upload).
 *
 * The server uses it for one thing: when it tells the pages open on a trip that the trip
 * was changed (lib/live.js, ADR-008), it leaves out the tab the change came from — that
 * tab has the result already, in the answer to its own request.
 *
 * A new name with every page load. It says nothing about the person or the browser.
 */
import { newTabId, TAB_HEADER } from './live-core.js';

let tab = null;

/** The same for as long as the page lives. */
export function tabId() {
  tab ??= newTabId();
  return tab;
}

/** @returns {Record<string, string>} the header to add to a request */
export function tabHeaders() {
  return { [TAB_HEADER]: tabId() };
}
