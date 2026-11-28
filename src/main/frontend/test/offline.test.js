import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  FALLBACK_PAGE, FILE_DAYS, isExpired, isFile, isVersioned, KEEP_HEADER, kindOf, markOffline, noteFor, PAGE_DAYS,
  PATIENCE_MS, STORED_HEADER, storedLabel, tripOf,
} from '../src/js/lib/offline-core.js';
import { createWorker, FILES, FROM_DEVICE_HEADER, NOTES, PAGES, PARTS } from '../src/js/lib/offline-worker.js';

const ORIGIN = 'https://wego.test';
const TRIP = '/trips/0b7e0d3a-5c1f-4a53-9f0e-2f1c6a7d8e90';
const DAY = 24 * 60 * 60 * 1000;

const asked = (path, { method = 'GET', mode = 'navigate', headers = {} } = {}) => ({
  method, mode, url: path.startsWith('http') ? path : ORIGIN + path, headers: new Headers(headers),
});
const part = (path) => asked(path, { mode: 'cors', headers: { 'HX-Request': 'true' } });

/* ---------- What a request is ---------- */

test('pages of trips are kept; other pages of the site only get the fallback', () => {
  assert.equal(kindOf(asked('/trips'), ORIGIN), 'page');
  assert.equal(kindOf(asked(`${TRIP}/expenses?tab=team`), ORIGIN), 'page');
  assert.equal(kindOf(asked('/profile'), ORIGIN), 'elsewhere');
  assert.equal(kindOf(asked('/'), ORIGIN), 'elsewhere');
});

test('a piece of a trip page that the page fetches itself is a part', () => {
  assert.equal(kindOf(part(`${TRIP}/activities?day=2`), ORIGIN), 'part');
  // Without htmx's header it is something else's request
  assert.equal(kindOf(asked(`${TRIP}/activities`, { mode: 'cors' }), ORIGIN), null);
});

test('signing in and out, the API, streams, refreshes and other sites are left alone', () => {
  assert.equal(kindOf(asked('/login'), ORIGIN), null);
  assert.equal(kindOf(asked('/oauth2/authorization/google'), ORIGIN), null);
  assert.equal(kindOf(asked('/api/health', { mode: 'cors' }), ORIGIN), null);
  assert.equal(kindOf(asked('/sw.js', { mode: 'same-origin' }), ORIGIN), null);
  assert.equal(kindOf(asked(`${TRIP}/events`, { mode: 'cors', headers: { Accept: 'text/event-stream' } }), ORIGIN), null);
  assert.equal(kindOf(asked(`${TRIP}/todos`, { mode: 'cors', headers: { 'X-WeGo-Refresh': '1' } }), ORIGIN), null);
  assert.equal(kindOf(asked('https://tile.openstreetmap.org/1/2/3.png', { mode: 'no-cors' }), ORIGIN), null);
  assert.equal(kindOf(asked('not an address'), ORIGIN), null);
});

test('nothing that changes anything goes through the worker; signing out is noticed', () => {
  assert.equal(kindOf(asked(`${TRIP}/todos`, { method: 'POST' }), ORIGIN), null);
  assert.equal(kindOf(asked(`${TRIP}/todos/1`, { method: 'DELETE', mode: 'cors' }), ORIGIN), null);
  assert.equal(kindOf(asked('/logout', { method: 'POST' }), ORIGIN), 'signout');
});

test('the site\'s own files, and which of them never go stale', () => {
  assert.equal(kindOf(asked('/js/dist/app-4557bfc8d151f4d9356f91cbacc5ccac.js', { mode: 'cors' }), ORIGIN), 'file');
  assert.equal(kindOf(asked('/favicon.svg', { mode: 'no-cors' }), ORIGIN), 'file');
  assert.equal(isVersioned('/css/styles-9cf6cca3d8f3e3653835fafbfceb2e6a.css'), true);
  assert.equal(isVersioned('/css/styles.css'), false);
  assert.equal(isFile('/images/icons-5686a859cda46328249916686d4438f2.svg', ORIGIN), true);
  assert.equal(isFile('https://elsewhere.test/js/app.js', ORIGIN), false);
  assert.equal(isFile('/trips', ORIGIN), false);
});

test('the trip an address belongs to', () => {
  assert.equal(tripOf(`${ORIGIN}${TRIP}/activities/5`), TRIP);
  assert.equal(tripOf(TRIP), TRIP);
  assert.equal(tripOf('/trips'), null);
  assert.equal(tripOf('/trips/create'), null);
});

/* ---------- What the reader is told ---------- */

test('a kept page is marked on <html>, whatever else <html> carries', () => {
  const at = Date.UTC(2026, 10, 22, 2, 0);
  assert.equal(
    markOffline('<!DOCTYPE html>\n<html lang="zh-TW" data-page="route">\n<head>', at),
    '<!DOCTYPE html>\n<html data-offline="2026-11-22T02:00:00.000Z" lang="zh-TW" data-page="route">\n<head>',
  );
  assert.equal(markOffline('<html><head>', at), '<html data-offline="2026-11-22T02:00:00.000Z"><head>');
  // Only the element itself, once
  assert.equal(markOffline('<html><p>&lt;html&gt; <html-thing>', at).match(/data-offline/g).length, 1);
});

test('the note says since when, or that nothing can be changed, or that the connection is back', () => {
  const kept = new Date(2026, 10, 22, 10, 5);
  assert.equal(storedLabel(kept), '11/22 10:05');
  assert.equal(storedLabel(new Date(2027, 0, 3, 9, 0)), '1/3 09:00');
  assert.equal(noteFor({ kept, back: false }), '離線中，這是 11/22 10:05 的內容。');
  assert.equal(noteFor({ kept: null, back: false }), '離線中，恢復連線之前不能修改。');
  assert.equal(noteFor({ kept: new Date('nonsense'), back: false }), '離線中，恢復連線之前不能修改。');
  assert.equal(noteFor({ kept, back: true }), '已恢復連線。');
});

test('how long something is kept', () => {
  const now = 100 * DAY;
  assert.equal(isExpired(now - 13 * DAY, now, PAGE_DAYS), false);
  assert.equal(isExpired(now - 15 * DAY, now, PAGE_DAYS), true);
  assert.equal(isExpired(Number.NaN, now, PAGE_DAYS), true, 'kept without a time: not kept');
  assert.ok(FILE_DAYS > PAGE_DAYS, 'a page\'s files outlive the page');
});

/* ---------- The worker ---------- */

/** Caches made of Maps: enough of CacheStorage for the worker. */
function fakeCaches() {
  const stores = new Map();
  const keyOf = (key) => (typeof key === 'string' ? key : key.url);
  return {
    stores,
    async open(name) {
      if (!stores.has(name)) stores.set(name, new Map());
      const map = stores.get(name);
      return {
        async match(key) {
          return map.get(keyOf(key))?.clone();
        },
        async put(key, response) {
          map.set(keyOf(key), response);
        },
        async delete(key) {
          return map.delete(keyOf(key));
        },
        async keys() {
          return [...map.keys()].map((url) => ({ url }));
        },
      };
    },
    async delete(name) {
      return stores.delete(name);
    },
    async keys() {
      return [...stores.keys()];
    },
  };
}

const page = (body, owner = 'ada') =>
  new Response(body, { status: 200, headers: { 'Content-Type': 'text/html;charset=UTF-8', ...(owner ? { [KEEP_HEADER]: owner } : {}) } });

/**
 * A worker over a network the test controls: `net.answers` maps a path to what it answers
 * (a Response, or a function returning one or a promise of one); `net.down` fails everything.
 */
function setup() {
  const caches = fakeCaches();
  const net = { answers: new Map(), down: false, asked: [] };
  const clock = { now: 50 * DAY, waits: [] };
  const fetch = async (request) => {
    const url = new URL(typeof request === 'string' ? request : request.url, ORIGIN);
    const path = url.pathname + url.search;
    net.asked.push(path);
    if (net.down) throw new TypeError('Failed to fetch');
    const answer = net.answers.get(path);
    if (!answer) return new Response('nothing here', { status: 404 });
    return typeof answer === 'function' ? answer() : answer.clone();
  };
  const wait = (ms) => new Promise((done) => clock.waits.push({ ms, done }));
  const real = createWorker({ caches, fetch, origin: ORIGIN, now: () => clock.now, wait });
  // An answer is kept on the side, after it was given: here that is waited for, so a test
  // can look at what was kept. A test that passes its own `keepAlive` does its own waiting.
  const worker = {
    ...real,
    onFetch(request, options = {}) {
      if (options.keepAlive) return real.onFetch(request, options);
      return (async () => {
        const later = [];
        const answer = await real.onFetch(request, { ...options, keepAlive: (work) => later.push(work) });
        await Promise.all(later);
        return answer;
      })();
    },
  };
  const has = (name, path) => caches.stores.get(name)?.has(path) ?? false;
  return { caches, net, clock, worker, has };
}

test('a page the server marked is kept, and shown when the network does not answer — marked as kept', async () => {
  const { net, clock, worker, has } = setup();
  net.answers.set(`${TRIP}/todos`, page('<html lang="zh-TW"><body>待辦</body></html>'));

  const online = await worker.onFetch(asked(`${TRIP}/todos`));
  assert.equal(await online.text(), '<html lang="zh-TW"><body>待辦</body></html>');
  assert.equal(has(PAGES, `${TRIP}/todos`), true);

  net.down = true;
  clock.now += 3 * DAY;
  const offline = await worker.onFetch(asked(`${TRIP}/todos`));
  assert.equal(offline.status, 200);
  assert.equal(offline.headers.get('Content-Type'), 'text/html;charset=UTF-8');
  const keptAt = new Date(clock.now - 3 * DAY).toISOString();
  assert.equal(await offline.text(), `<html data-offline="${keptAt}" lang="zh-TW"><body>待辦</body></html>`);
});

test('a page the server did not mark is not kept: a form, a page with a message', async () => {
  const { net, worker, has, caches } = setup();
  net.answers.set(`${TRIP}/todos/new`, page('<html>form</html>', null));
  await worker.onFetch(asked(`${TRIP}/todos/new`));
  assert.equal(has(PAGES, `${TRIP}/todos/new`), false);

  // Without a connection: the page for what was never kept, when that is on the device
  net.down = true;
  const nothing = await worker.onFetch(asked(`${TRIP}/todos/new`));
  assert.equal(nothing.type, 'error');

  const files = await caches.open(FILES);
  await files.put(FALLBACK_PAGE, new Response('<html>not on this device</html>', { headers: { [STORED_HEADER]: String(50 * DAY) } }));
  const fallback = await worker.onFetch(asked(`${TRIP}/todos/new`));
  assert.equal(await fallback.text(), '<html>not on this device</html>');
  // The same for a page of the site that is never kept
  assert.equal(await (await worker.onFetch(asked('/profile'))).text(), '<html>not on this device</html>');
});

test('a redirect (signed out) or an error keeps nothing and throws nothing away', async () => {
  const { net, worker, has } = setup();
  net.answers.set(`${TRIP}`, page('<html>overview</html>'));
  await worker.onFetch(asked(`${TRIP}`));

  net.answers.set(`${TRIP}`, new Response(null, { status: 302, headers: { Location: '/login' } }));
  const redirect = await worker.onFetch(asked(`${TRIP}`));
  assert.equal(redirect.status, 302);
  net.answers.set(`${TRIP}`, new Response('oops', { status: 500 }));
  assert.equal((await worker.onFetch(asked(`${TRIP}`))).status, 500);

  assert.equal(has(PAGES, `${TRIP}`), true, 'the copy from before is still there for the plane');
});

test('a trip the reader can no longer see is forgotten, pages and parts', async () => {
  const { net, worker, has } = setup();
  const other = '/trips/11111111-2222-3333-4444-555555555555';
  net.answers.set(`${TRIP}`, page('<html>overview</html>'));
  net.answers.set(`${TRIP}/activities?day=2`, page('<section>day 2</section>'));
  net.answers.set(`${other}`, page('<html>another trip</html>'));
  await worker.onFetch(asked(`${TRIP}`));
  await worker.onFetch(part(`${TRIP}/activities?day=2`));
  await worker.onFetch(asked(`${other}`));

  net.answers.delete(`${TRIP}/todos`);
  assert.equal((await worker.onFetch(asked(`${TRIP}/todos`))).status, 404);

  assert.equal(has(PAGES, `${TRIP}`), false);
  assert.equal(has(PARTS, `${TRIP}/activities?day=2`), false);
  assert.equal(has(PAGES, `${other}`), true);
});

test('what is kept belongs to one person: another person\'s page throws it away', async () => {
  const { net, worker, has, caches } = setup();
  net.answers.set('/trips', page('<html>Ada\'s trips</html>', 'ada'));
  net.answers.set(`${TRIP}`, page('<html>Ada\'s trip</html>', 'ada'));
  await worker.onFetch(asked('/trips'));
  await worker.onFetch(asked(`${TRIP}`));

  net.answers.set('/trips', page('<html>Bo\'s trips</html>', 'bo'));
  await worker.onFetch(asked('/trips'));

  assert.equal(has(PAGES, `${TRIP}`), false);
  net.down = true;
  assert.match(await (await worker.onFetch(asked('/trips'))).text(), /Bo's trips/);
  assert.equal(await (await (await caches.open(NOTES)).match('/__owner')).text(), 'bo');
});

test('signing out throws away the pages, not the files', async () => {
  const { net, worker, has } = setup();
  net.answers.set('/trips', page('<html>trips</html>'));
  net.answers.set('/css/styles-9cf6cca3d8f3e3653835fafbfceb2e6a.css', new Response('body{}'));
  await worker.onFetch(asked('/trips'));
  await worker.onFetch(asked('/css/styles-9cf6cca3d8f3e3653835fafbfceb2e6a.css', { mode: 'no-cors' }));

  const later = [];
  const answer = worker.onFetch(asked('/logout', { method: 'POST' }), { keepAlive: (work) => later.push(work) });
  assert.equal(answer, null, 'the request itself goes to the network untouched');
  await Promise.all(later);

  assert.equal(has(PAGES, '/trips'), false);
  assert.equal(has(FILES, '/css/styles-9cf6cca3d8f3e3653835fafbfceb2e6a.css'), true);
});

test('a kept page is thrown away after two weeks', async () => {
  const { net, clock, worker, has } = setup();
  net.answers.set('/trips', page('<html>trips</html>'));
  await worker.onFetch(asked('/trips'));

  net.down = true;
  clock.now += (PAGE_DAYS + 1) * DAY;
  const answer = await worker.onFetch(asked('/trips'));
  assert.equal(answer.type, 'error');
  assert.equal(has(PAGES, '/trips'), false);
});

test('a part from the device says so to the page that asked', async () => {
  const { net, worker } = setup();
  net.answers.set(`${TRIP}/activities?day=2`, page('<section>day 2</section>'));
  const told = [];
  await worker.onFetch(part(`${TRIP}/activities?day=2`), { tell: (message) => told.push(message) });
  assert.deepEqual(told, []);

  net.down = true;
  const answer = await worker.onFetch(part(`${TRIP}/activities?day=2`), { tell: (message) => told.push(message) });
  assert.equal(await answer.text(), '<section>day 2</section>', 'a part is not a document: nothing is added to it');
  assert.ok(answer.headers.get(FROM_DEVICE_HEADER));
  assert.deepEqual(told, [{ type: 'wego-offline' }]);

  // A part that was never kept: the request fails, and the page says why (js/htmx-setup.js)
  const missing = await worker.onFetch(part(`${TRIP}/activities?day=3`), { tell: (message) => told.push(message) });
  assert.equal(missing.type, 'error');
});

test('a network that does not answer in time: the kept page is shown, and what comes late is kept', async () => {
  const { net, clock, worker, caches } = setup();
  net.answers.set('/trips', page('<html>old</html>'));
  await worker.onFetch(asked('/trips'));

  let arrive;
  net.answers.set('/trips', () => new Promise((done) => { arrive = () => done(page('<html>new</html>')); }));
  const later = [];
  const answering = worker.onFetch(asked('/trips'), { keepAlive: (work) => later.push(work) });
  // Let the worker reach the point where it waits
  while (clock.waits.length === 0) await new Promise((tick) => setImmediate(tick));
  assert.equal(clock.waits[0].ms, PATIENCE_MS);
  clock.waits[0].done();
  assert.match(await (await answering).text(), /data-offline.*old/);

  arrive();
  // The late answer, then the keeping of it (which starts only when it has arrived)
  await Promise.all(later);
  await Promise.all(later);
  assert.match(await (await (await caches.open(PAGES)).match('/trips')).text(), /new/);
});

test('without a kept copy the network is waited for, however long', async () => {
  const { net, clock, worker } = setup();
  net.answers.set('/trips', page('<html>first visit</html>'));
  assert.match(await (await worker.onFetch(asked('/trips'))).text(), /first visit/);
  assert.equal(clock.waits.length, 0);
});

test('a file whose address carries its version comes from the device; any other from the network first', async () => {
  const { net, worker } = setup();
  const versioned = '/js/dist/app-4557bfc8d151f4d9356f91cbacc5ccac.js';
  net.answers.set(versioned, new Response('app'));
  net.answers.set('/favicon.svg', new Response('icon 1'));
  await worker.onFetch(asked(versioned, { mode: 'cors' }));
  await worker.onFetch(asked('/favicon.svg', { mode: 'no-cors' }));

  net.asked.length = 0;
  net.answers.set('/favicon.svg', new Response('icon 2'));
  assert.equal(await (await worker.onFetch(asked(versioned, { mode: 'cors' }))).text(), 'app');
  assert.equal(await (await worker.onFetch(asked('/favicon.svg', { mode: 'no-cors' }))).text(), 'icon 2');
  assert.deepEqual(net.asked, ['/favicon.svg']);

  net.down = true;
  assert.equal(await (await worker.onFetch(asked('/favicon.svg', { mode: 'no-cors' }))).text(), 'icon 2');
  await assert.rejects(worker.onFetch(asked('/js/dist/never-seen.js', { mode: 'cors' })));
});

test('a page says what it is made of: its files, the fallback page and itself are kept', async () => {
  const { net, worker, has } = setup();
  const styles = '/css/styles-9cf6cca3d8f3e3653835fafbfceb2e6a.css';
  net.answers.set(styles, new Response('body{}'));
  net.answers.set(FALLBACK_PAGE, new Response('<html>not on this device</html>'));
  net.answers.set(`${TRIP}`, page('<html>overview</html>'));

  await worker.keep({
    files: [ORIGIN + styles, styles, 'https://fonts.googleapis.com/css2?family=x', '/trips'],
    page: `${ORIGIN}${TRIP}`,
  });

  assert.equal(has(FILES, styles), true);
  assert.equal(has(FILES, FALLBACK_PAGE), true);
  assert.equal(has(PAGES, `${TRIP}`), true);
  assert.deepEqual(net.asked.sort(), [styles, FALLBACK_PAGE, TRIP].sort(), 'each once; nothing from elsewhere, no page as a file');

  // Again a moment later: everything is there
  net.asked.length = 0;
  await worker.keep({ files: [styles] });
  assert.deepEqual(net.asked, []);
});

test('a form\'s address is not kept as "the page itself", and neither is one that redirects', async () => {
  const { net, worker, has } = setup();
  net.answers.set(FALLBACK_PAGE, new Response('<html>not on this device</html>'));
  net.answers.set('/profile', page('<html>me</html>'));
  await worker.keep({ page: '/profile' });
  assert.equal(has(PAGES, '/profile'), false);
});

test('files in use stay; files no page has used for three weeks go', async () => {
  const { net, clock, worker, has } = setup();
  const current = '/js/dist/app-4557bfc8d151f4d9356f91cbacc5ccac.js';
  const old = '/js/dist/app-00000000000000000000000000000000.js';
  net.answers.set(current, new Response('new app'));
  net.answers.set(old, new Response('old app'));
  net.answers.set(FALLBACK_PAGE, new Response('<html>not on this device</html>'));
  await worker.keep({ files: [old] });

  // A release later, pages use the new file; the old one is still there for kept pages
  clock.now += 10 * DAY;
  await worker.keep({ files: [current] });
  assert.equal(has(FILES, old), true);

  clock.now += 12 * DAY;
  await worker.keep({ files: [current] });
  await worker.sweep();
  assert.equal(has(FILES, old), false, '22 days without a page that uses it');
  assert.equal(has(FILES, current), true, 'marked again each day it is used');
});

test('a new release of the worker removes caches of an older layout', async () => {
  const { caches, worker } = setup();
  await caches.open('wego-pages-v0');
  await caches.open('someone-elses');
  await caches.open(PAGES);
  await worker.onActivate();
  const left = await caches.keys();
  assert.equal(left.includes('wego-pages-v0'), false);
  assert.equal(left.includes('someone-elses'), true);
  assert.equal(left.includes(PAGES), true);
});
