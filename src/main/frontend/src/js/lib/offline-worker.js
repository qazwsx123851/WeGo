/**
 * What the service worker does (sw.entry.js wires it to the worker's events). Everything
 * of the browser's it needs is handed in, so the same code runs in the unit tests with
 * caches made of Maps (test/offline-worker.test.js).
 *
 * Pages and their parts: the network first. An answer the server marked (KEEP_HEADER) is
 * kept; when the network does not answer, the kept one is shown, and a page says so
 * (markOffline). With a kept copy at hand the network gets PATIENCE_MS: a phone with one
 * bar of signal does not fail, it just never answers.
 *
 * Files: one whose address carries its version is taken from the device when it is there.
 * A page tells the worker which files it is made of (`keep`); files no page has used for
 * FILE_DAYS are thrown away, so those of an older release live as long as a kept page
 * that needs them.
 *
 * Whose: kept pages belong to one person at a time. An answer marked with another name
 * throws away everything kept for the one before; so does signing out. Being sent to the
 * sign-in page does not: a session ends every week, and the trip must still be readable on
 * the plane.
 */
import {
  FALLBACK_PAGE, FILE_DAYS, isExpired, isFile, isVersioned, KEEP_HEADER, kindOf, markOffline, PAGE_DAYS,
  PATIENCE_MS, STORED_HEADER, TOUCH_AFTER_MS, tripOf,
} from './offline-core.js';

export const PAGES = 'wego-pages-v1';
export const PARTS = 'wego-parts-v1';
export const FILES = 'wego-files-v1';
export const NOTES = 'wego-notes-v1';
const ALL = [PAGES, PARTS, FILES, NOTES];
const OWNER = '/__owner';

/** On a part that came from the device, for the page's own script. */
export const FROM_DEVICE_HEADER = 'X-WeGo-From-Device';

/**
 * @param {object} env
 * @param {CacheStorage} env.caches
 * @param {typeof fetch} env.fetch
 * @param {string} env.origin
 * @param {() => number} [env.now]
 * @param {(ms: number) => Promise<void>} [env.wait]
 */
export function createWorker({ caches, fetch, origin, now = () => Date.now(), wait = (ms) => new Promise((done) => setTimeout(done, ms)) }) {
  const key = (address) => {
    const url = new URL(address, origin);
    return url.pathname + url.search;
  };

  const storedAt = (response) => Number(response.headers.get(STORED_HEADER));

  /** A copy that can be kept: the same answer, marked with the time. */
  async function stamped(response) {
    const headers = new Headers(response.headers);
    headers.set(STORED_HEADER, String(now()));
    return new Response(await response.blob(), { status: response.status, statusText: response.statusText, headers });
  }

  async function put(cacheName, address, response) {
    const cache = await caches.open(cacheName);
    await cache.put(key(address), await stamped(response));
  }

  /** The kept answer for `address`, unless it has been kept too long. */
  async function kept(cacheName, address, days) {
    const cache = await caches.open(cacheName);
    const found = await cache.match(key(address), { ignoreVary: true });
    if (!found) return null;
    if (isExpired(storedAt(found), now(), days)) {
      await cache.delete(key(address));
      return null;
    }
    return found;
  }

  async function ownerNow() {
    const note = await (await caches.open(NOTES)).match(OWNER);
    return note ? note.text() : null;
  }

  /** Everything kept for a person; the files stay, they are nobody's. */
  async function forgetPerson() {
    await Promise.all([caches.delete(PAGES), caches.delete(PARTS), caches.delete(NOTES)]);
  }

  /** Everything kept of one trip: the reader can no longer see it. */
  async function forgetTrip(address) {
    const trip = tripOf(address);
    if (!trip) return;
    for (const name of [PAGES, PARTS]) {
      const cache = await caches.open(name);
      for (const request of await cache.keys()) {
        const path = new URL(request.url, origin).pathname;
        if (path === trip || path.startsWith(`${trip}/`)) await cache.delete(request);
      }
    }
  }

  /** Keeps an answer when the server said it may be kept; forgets what it says is gone. */
  async function consider(cacheName, address, response) {
    if ([403, 404, 410].includes(response.status)) {
      await forgetTrip(address);
      return;
    }
    const owner = response.headers.get(KEEP_HEADER);
    if (!response.ok || !owner) return;
    if ((await ownerNow()) !== owner) {
      await forgetPerson();
      await (await caches.open(NOTES)).put(OWNER, new Response(owner));
    }
    await put(cacheName, address, response);
  }

  /** The kept page as the reader gets it: marked, so it says it is not the latest. */
  async function asKeptPage(found) {
    const headers = new Headers(found.headers);
    headers.delete('Content-Length');
    headers.delete('Content-Encoding');
    return new Response(markOffline(await found.text(), storedAt(found)), { status: 200, headers });
  }

  function asKeptPart(found) {
    const headers = new Headers(found.headers);
    headers.set(FROM_DEVICE_HEADER, new Date(storedAt(found)).toISOString());
    return new Response(found.body, { status: 200, headers });
  }

  async function fallbackPage() {
    return (await kept(FILES, FALLBACK_PAGE, FILE_DAYS)) ?? Response.error();
  }

  /**
   * The network, then the device.
   *
   * @param {Request} request
   * @param {string} cacheName
   * @param {(found: Response) => Response|Promise<Response>} fromDevice
   * @param {(later: Promise<unknown>) => void} keepAlive for work that outlasts the answer:
   *        keeping it, and waiting for one that comes late
   * @returns {Promise<{response: Response, device: boolean}|null>} null: no answer, nothing kept
   */
  async function networkFirst(request, cacheName, fromDevice, keepAlive) {
    // Asked at once; whether there is a kept copy is looked up meanwhile
    const asked = fetch(request).then((response) => {
      // Kept on the side, from a copy: the answer itself goes to the page as it arrives.
      // What cannot be kept (no room on the device) is still the answer.
      keepAlive(consider(cacheName, request.url, response.clone()).catch(() => {}));
      return response;
    });
    asked.catch(() => {});
    const found = await kept(cacheName, request.url, PAGE_DAYS);
    if (!found) {
      try {
        return { response: await asked, device: false };
      } catch {
        return null;
      }
    }
    const late = Symbol('late');
    try {
      const first = await Promise.race([asked, wait(PATIENCE_MS).then(() => late)]);
      if (first !== late) return { response: first, device: false };
      // Still on its way: what comes is kept for next time
      keepAlive(asked.catch(() => {}));
    } catch {
      // No network
    }
    return { response: await fromDevice(found), device: true };
  }

  async function file(request) {
    const versioned = isVersioned(request.url);
    if (versioned) {
      const found = await kept(FILES, request.url, FILE_DAYS);
      if (found) return found;
    }
    try {
      const response = await fetch(request);
      if (response.ok && response.type !== 'opaque') await put(FILES, request.url, response.clone());
      return response;
    } catch (error) {
      const found = versioned ? null : await kept(FILES, request.url, FILE_DAYS);
      if (found) return found;
      throw error;
    }
  }

  /**
   * @param {Request} request
   * @param {object} [options]
   * @param {(later: Promise<unknown>) => void} [options.keepAlive]
   * @param {(message: object) => void} [options.tell] says something to the page that asked
   * @returns {Promise<Response>|null} null: the browser handles the request as if there
   *          were no worker
   */
  function onFetch(request, { keepAlive = () => {}, tell = () => {} } = {}) {
    switch (kindOf(request, origin)) {
      case 'signout':
        keepAlive(forgetPerson());
        return null;
      case 'file':
        return file(request);
      case 'page':
        return networkFirst(request, PAGES, asKeptPage, keepAlive).then((answer) => answer?.response ?? fallbackPage());
      case 'part':
        return networkFirst(request, PARTS, asKeptPart, keepAlive).then((answer) => {
          if (!answer) return Response.error();
          if (answer.device) tell({ type: 'wego-offline' });
          return answer.response;
        });
      case 'elsewhere':
        return fetch(request).catch(() => fallbackPage());
      default:
        return null;
    }
  }

  /** Throws away what has been kept too long. */
  async function sweep() {
    for (const [name, days] of [[PAGES, PAGE_DAYS], [PARTS, PAGE_DAYS], [FILES, FILE_DAYS]]) {
      const cache = await caches.open(name);
      for (const request of await cache.keys()) {
        const found = await cache.match(request, { ignoreVary: true });
        if (found && isExpired(storedAt(found), now(), days)) await cache.delete(request);
      }
    }
  }

  let swept = false;

  /**
   * A page that has a connection says what it is made of.
   *
   * @param {object} message
   * @param {string[]} [message.files] the site's own files the page uses
   * @param {string|null} [message.page] the page's own address, when it was loaded before
   *        this worker was there to keep it
   */
  async function keep({ files = [], page = null } = {}) {
    const cache = await caches.open(FILES);
    const wanted = [...new Set(files.filter((address) => isFile(address, origin)).map(key))];
    await Promise.all(wanted.map(async (address) => {
      const found = await cache.match(address, { ignoreVary: true });
      // In use: marked again now and then, so it is not thrown away as forgotten
      if (found && now() - storedAt(found) < TOUCH_AFTER_MS) return;
      try {
        if (found) {
          await put(FILES, address, found);
        } else {
          const response = await fetch(address, { credentials: 'same-origin' });
          if (response.ok) await put(FILES, address, response);
        }
      } catch {
        // Next page
      }
    }));

    // The page for what was never kept: made with the files of the current release, and
    // asked for as nobody — it outlives signing out, so it must not be anyone's page
    const fallback = await cache.match(FALLBACK_PAGE, { ignoreVary: true });
    if (!fallback || now() - storedAt(fallback) >= TOUCH_AFTER_MS) {
      try {
        const response = await fetch(FALLBACK_PAGE, { credentials: 'omit' });
        if (response.ok && !response.redirected) await put(FILES, FALLBACK_PAGE, response);
      } catch {
        // Next page
      }
    }

    if (page && kindOf({ method: 'GET', url: new URL(page, origin).href, mode: 'navigate', headers: new Headers() }, origin) === 'page') {
      try {
        const response = await fetch(key(page), { credentials: 'same-origin', headers: { Accept: 'text/html' } });
        if (!response.redirected) await consider(PAGES, page, response);
      } catch {
        // Next page
      }
    }

    if (!swept) {
      swept = true;
      await sweep();
    }
  }

  /** A new release of the worker: caches of an older layout go. */
  async function onActivate() {
    for (const name of await caches.keys()) {
      if (name.startsWith('wego-') && !ALL.includes(name)) await caches.delete(name);
    }
    await sweep();
  }

  return { onFetch, keep, onActivate, sweep };
}
