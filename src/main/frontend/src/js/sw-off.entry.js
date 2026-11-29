/**
 * What /sw.js serves while reading without a connection is turned off
 * (wego.features.offline=false; ServiceWorkerController): a worker that takes the place
 * of the real one, throws away everything it kept, and removes itself. A browser looks
 * for a new /sw.js whenever a page of the site is opened, so turning the feature off
 * reaches every device the next time it is used with a connection.
 *
 * It has no `fetch` listener: every request goes to the network as if there were no worker.
 */
self.addEventListener('install', () => {
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    (async () => {
      for (const name of await self.caches.keys()) {
        if (name.startsWith('wego-')) await self.caches.delete(name);
      }
      await self.registration.unregister();
    })(),
  );
});
