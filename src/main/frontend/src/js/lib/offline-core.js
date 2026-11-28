/**
 * Reading a trip without a connection: what the service worker (sw.entry.js) and the page
 * (lib/offline.js) both need to agree on, without anything of the browser's — so it can be
 * tested by itself (test/offline.test.js).
 *
 * What is kept on the device:
 * - pages of trips, and the parts of them that are fetched on their own (a stop's details,
 *   another day), but only the answers the server marked with `X-WeGo-Offline`
 *   (OfflineReading.java): a page with a form, or with a message that is shown once, is
 *   not one of them;
 * - the files the pages are made of (styles, scripts, icons), which belong to nobody.
 * Nothing that changes anything, nothing from another site, no stream, and none of /api.
 */

/** On an answer that may be kept: whose it is (a name that says nothing about the person). */
export const KEEP_HEADER = 'X-WeGo-Offline';
/** On a kept answer: when it was kept (milliseconds). */
export const STORED_HEADER = 'X-WeGo-Stored';
/** On <html> of a page that came from the device: when it was kept (ISO). */
export const OFFLINE_ATTRIBUTE = 'data-offline';

/** The page shown for an address that was never kept. */
export const FALLBACK_PAGE = '/offline';

/** A kept page is thrown away after this long. */
export const PAGE_DAYS = 14;
/**
 * A kept file, after this long without a page that uses it. Longer than a page lives: the
 * file a kept page was made with is still there for as long as the page is.
 */
export const FILE_DAYS = 21;
/** A file in use is marked as such this often. */
export const TOUCH_AFTER_MS = 24 * 60 * 60 * 1000;
/** With a kept copy at hand, the network is given this long before the copy is shown. */
export const PATIENCE_MS = 4000;

const DAY_MS = 24 * 60 * 60 * 1000;

const TRIP_PATH = /^\/trips(?:\/.*)?$/;
const FILE_PATH = /^\/(?:css|js|images)\/|^\/favicon\.(?:svg|ico)$/;
/** Addresses that are left entirely alone: signing in and out, the API, this worker. */
const UNTOUCHED = /^\/(?:api|oauth2|login|logout|sw\.js)(?:\/|$)/;
const VERSIONED = /-[0-9a-f]{32}\.[a-z0-9]+$/;

/**
 * What a request is to the worker.
 *
 * @param {{method: string, url: string, mode?: string, headers: {get(name: string): string|null}}} request
 * @param {string} origin the site's own origin
 * @returns {'page'|'part'|'file'|'elsewhere'|'signout'|null}
 *   page: a trip's page, kept when the server allows; part: a piece of one, fetched by the
 *   page; file: a stylesheet, script or image of the site; elsewhere: another page of the
 *   site, never kept, but answered with the "not on this device" page when it cannot be
 *   reached; signout: the reader is signing out; null: none of the worker's business
 */
export function kindOf(request, origin) {
  let url;
  try {
    url = new URL(request.url);
  } catch {
    return null;
  }
  if (url.origin !== origin) return null;
  const path = url.pathname;
  if (request.method !== 'GET') return request.method === 'POST' && path === '/logout' ? 'signout' : null;
  if (UNTOUCHED.test(path)) return null;
  if (FILE_PATH.test(path)) return 'file';
  // What a page fetches to bring itself up to date (lib/live.js) is never the kept copy
  if (request.headers.get('X-WeGo-Refresh')) return null;
  if ((request.headers.get('Accept') ?? '').includes('text/event-stream')) return null;
  if (request.mode === 'navigate') return TRIP_PATH.test(path) ? 'page' : 'elsewhere';
  if (TRIP_PATH.test(path) && !path.endsWith('/events') && request.headers.get('HX-Request')) return 'part';
  return null;
}

/** Whether a file's address changes when its content does (so a kept copy is never stale). */
export function isVersioned(address) {
  try {
    return VERSIONED.test(new URL(address, 'http://x').pathname);
  } catch {
    return false;
  }
}

/** Whether `address` is one of the site's own files. */
export function isFile(address, origin) {
  try {
    const url = new URL(address, origin);
    return url.origin === origin && FILE_PATH.test(url.pathname);
  } catch {
    return false;
  }
}

/**
 * @param {number} storedAt when it was kept (ms); NaN or 0 when unknown
 * @param {number} now
 * @param {number} days how long it may be kept
 */
export function isExpired(storedAt, now, days) {
  return !(storedAt > 0) || now - storedAt > days * DAY_MS;
}

/**
 * Marks a kept page as such, so the page knows before its first frame (styles) and its
 * script can say since when.
 *
 * @param {string} html the page as it was kept
 * @param {number} storedAt ms
 * @returns {string} the same page with data-offline="<ISO time>" on <html>
 */
export function markOffline(html, storedAt) {
  const at = new Date(storedAt).toISOString();
  return html.replace(/<html(?=[\s>])/i, `<html ${OFFLINE_ATTRIBUTE}="${at}"`);
}

/**
 * The trip an address belongs to.
 * @returns {string|null} "/trips/<id>", or null for an address that is no trip's
 */
export function tripOf(address) {
  try {
    const found = /^\/trips\/[0-9a-f-]{36}(?=\/|$)/i.exec(new URL(address, 'http://x').pathname);
    return found ? found[0] : null;
  } catch {
    return null;
  }
}

const two = (number) => String(number).padStart(2, '0');

/**
 * When a kept page is from, as the reader is told: 11/22 10:00 (their own clock).
 * @param {Date} date
 */
export function storedLabel(date) {
  return `${date.getMonth() + 1}/${date.getDate()} ${two(date.getHours())}:${two(date.getMinutes())}`;
}

/**
 * What the note at the bottom of the page says.
 *
 * @param {{kept: Date|null, back: boolean}} state kept: when this page was kept, null for
 *        a page that was loaded with a connection and lost it; back: the connection is back
 */
export function noteFor({ kept, back }) {
  if (back) return '已恢復連線。';
  if (kept && !Number.isNaN(kept.getTime())) return `離線中，這是 ${storedLabel(kept)} 的內容。`;
  return '離線中，恢復連線之前不能修改。';
}
