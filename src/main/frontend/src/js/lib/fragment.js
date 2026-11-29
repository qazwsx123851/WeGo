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

/** The header that asks a page's address for the part of the page that shows the data. */
const REFRESH_HEADER = 'X-WeGo-Refresh';

/**
 * Fetches a part of the page again and puts it in place, because the data behind it was
 * changed by someone else (lib/live.js). The page's own address answers this header with
 * the same fragment it answers a save with, so parts marked hx-swap-oob (counters, tabs)
 * go to their own places.
 *
 * Nobody asked for this request, so it fails quietly: no notification, and the page stays
 * as it is. The caller decides what to do about it.
 *
 * @param {string} address the page's own address (data-live-href)
 * @param {Element} target the part the answer replaces (outerHTML)
 * @param {object} [options]
 * @param {() => boolean} [options.unless] asked once the answer is here: true when the page
 *        has moved on (a change of the reader's own) and the answer must not be placed
 * @returns {Promise<'done'|'stale'|'gone'|'failed'>} `gone`: the reader may no longer see
 *          this (signed out, taken off the trip, the trip was deleted); `failed`: no
 *          usable answer this time
 */
export async function refreshRegion(address, target, { unless = () => false } = {}) {
  let response;
  let text;
  try {
    response = await fetch(address, { headers: { [REFRESH_HEADER]: '1' }, credentials: 'same-origin' });
    // A redirect was followed: what came back is another page (sign in, the trip list)
    if (response.redirected || [401, 403, 404].includes(response.status)) return 'gone';
    if (!response.ok) return 'failed';
    text = await response.text();
  } catch {
    return 'failed';
  }
  if (unless() || !target.isConnected) return 'stale';
  await htmx.swap({ text, target, swap: 'outerHTML', sourceElement: target });
  return 'done';
}

/**
 * Places the answer to a request the page sent itself, the way htmx places the answer to
 * one of its own.
 *
 * For the one request htmx cannot send: an upload that shows how far it is (htmx uses
 * fetch, which does not report upload progress; pages/documents.js uses XMLHttpRequest).
 * The server answers it like any other form in a sheet, so the answer is treated the same:
 * it goes to `target` unless the HX-Retarget header names another place, parts marked
 * hx-swap-oob go to their own places, and the events named in HX-Trigger are sent
 * (wego:sheet-done closes the sheet and shows the message).
 *
 * @param {object} answer
 * @param {string} answer.text the response body
 * @param {(name: string) => string|null} answer.header reads a response header
 * @param {Element} answer.target where the answer goes when the server names no other place
 * @returns {Promise<void>} settles when the answer is on the page
 */
export async function placeAnswer({ text, header, target }) {
  const place = header('HX-Retarget');
  await htmx.swap({
    text,
    target: place ? (document.querySelector(place) ?? target) : target,
    swap: header('HX-Reswap') ?? 'innerHTML',
    sourceElement: target,
  });
  const events = header('HX-Trigger');
  if (!events) return;
  if (events.startsWith('{')) {
    for (const [name, detail] of Object.entries(JSON.parse(events))) {
      htmx.trigger(document.body, name, detail !== null && typeof detail === 'object' ? detail : { value: detail });
    }
  } else {
    for (const name of events.split(',')) htmx.trigger(document.body, name.trim(), {});
  }
}
