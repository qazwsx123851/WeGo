/**
 * The service worker: trips that were opened before can be read without a connection
 * (ADR-009; what it does is in lib/offline-worker.js, what it keeps in lib/offline-core.js).
 *
 * Served as /sw.js by ServiceWorkerController, so that it covers the whole site; when the
 * feature is turned off the same address serves sw-off.entry.js, which removes this one.
 * Built as a classic script (build.mjs): a worker cannot be a module in every browser the
 * app supports.
 *
 * A new release takes over at once (skipWaiting, claim): the worker keeps nothing in
 * memory that an open page depends on.
 */
import { createWorker } from './lib/offline-worker.js';

const worker = createWorker({ caches: self.caches, fetch: (...args) => self.fetch(...args), origin: self.location.origin });

self.addEventListener('install', () => {
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(worker.onActivate().then(() => self.clients.claim()));
});

self.addEventListener('fetch', (event) => {
  const answer = worker.onFetch(event.request, {
    keepAlive: (later) => event.waitUntil(later),
    tell: (message) => {
      event.waitUntil(
        self.clients.get(event.clientId).then((client) => client?.postMessage(message)).catch(() => {}),
      );
    },
  });
  if (answer) event.respondWith(answer);
});

self.addEventListener('message', (event) => {
  if (event.data?.type === 'keep') event.waitUntil(worker.keep(event.data));
});
