/**
 * A write a page sends itself, without htmx (the route's new order; the upload, which
 * needs to say how far it is). What every such request has to do is here once:
 *
 * - it carries what htmx's requests carry (js/htmx-setup.js): the CSRF token, this tab's
 *   name, and `HX-Request`, so the controller answers with the fragment alone;
 * - it is counted as the reader's own change, so what someone else changed meanwhile is
 *   not put over it (`ownWrite`, lib/live.js);
 * - an answer that was followed to another address is the sign-in page: go there;
 * - a failure is said in the same words as everywhere else (lib/request-messages.js).
 */
import { notifyError } from '../elements/wego-toast-region.js';
import { csrfHeaders } from './csrf.js';
import { ownWrite } from './live.js';
import { NETWORK_ERROR, messageForStatus } from './request-messages.js';
import { tabHeaders } from './tab.js';

/** The headers of a write the page sends itself. */
export function writeHeaders() {
  return { 'HX-Request': 'true', ...csrfHeaders(), ...tabHeaders() };
}

/**
 * Posts a form's fields and gives back what the server answered.
 *
 * @param {string} url
 * @param {URLSearchParams | FormData} body
 * @returns {Promise<string | null>} the answer's text; null when the write did not go
 *          through — the reader has been told why, or is on the way to the sign-in page
 */
export async function postForm(url, body) {
  let response;
  ownWrite();
  try {
    response = await fetch(url, { method: 'POST', headers: writeHeaders(), body });
  } catch {
    notifyError(NETWORK_ERROR);
    return null;
  }
  if (response.redirected) {
    // Typically the login page, after the session expired
    window.location.assign(response.url);
    return null;
  }
  if (!response.ok) {
    notifyError(messageForStatus(response.status));
    return null;
  }
  return response.text();
}
