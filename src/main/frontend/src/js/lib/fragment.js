/**
 * Fetches a part of a page and puts it in the place of the part that is there.
 *
 * For a page's own script that has to load a fragment when no link or form was used: the
 * days of the route are chosen with the arrow keys as well as by a click, so a tab cannot
 * simply carry hx-get. The request goes through htmx, so it has the HX-Request header
 * (the controller answers with the fragment alone), and a failure is reported the way
 * every other htmx request's is (js/htmx-setup.js).
 *
 * Page scripts call this, not htmx: htmx is called from here, js/htmx-setup.js and
 * lib/sheet-route.js only (ADR-004).
 */
import htmx from 'htmx.org';

/**
 * @param {string} address what to fetch
 * @param {string} target selector of the element the answer replaces (outerHTML)
 * @returns {Promise<void>} settles when the request is over, whether or not it was answered
 */
export async function replaceWithFragment(address, target) {
  try {
    await htmx.ajax('GET', address, { target, swap: 'outerHTML' });
  } catch {
    // No answer: js/htmx-setup.js has shown why
  }
}
