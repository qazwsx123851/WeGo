/**
 * Reading a trip without a connection, as the page sees it (ADR-009).
 *
 * With a connection, a signed-in page registers the service worker (the address is in the
 * layout: <meta name="wego-offline" content="/sw.js">) and tells it what it is made of,
 * so the files — and the page itself, the first time — are on the device afterwards.
 *
 * Without one, the page is in one of two states:
 * - it came from the device (<html data-offline="…time…">, set by the worker), or
 * - it was loaded normally and the connection went away.
 * Either way a note at the bottom says so, nothing can be changed (lib/block-writes.js;
 * the handles for sorting are hidden by components/offline.css), and what cannot be
 * shown is explained instead of reported as an error (js/htmx-setup.js).
 *
 * When the server answers again (asked now and then, and when the browser says the
 * connection is back): a page that was loaded normally simply works again. A page from
 * the device stays read-only — its content and its CSRF token are old — and offers a
 * link that loads the latest.
 *
 * With the feature turned off, a worker registered earlier is removed here as well (the
 * server also answers /sw.js with one that removes itself).
 */
import { toast } from '../elements/wego-toast-region.js';
import { blockWrites } from './block-writes.js';
import { featureOn } from './features.js';
import { noteFor, OFFLINE_ATTRIBUTE } from './offline-core.js';
import { setOffline } from './offline-state.js';

/** How often a page without a connection asks whether the server is back. */
const ASK_AGAIN_MS = 20_000;
/** An explanation is not repeated more often than this. */
const EXPLAIN_EVERY_MS = 3000;
const HEALTH = '/api/health';

/** The site's own files this page uses: what it has loaded, and what it may load later. */
function filesOfThisPage() {
  const files = new Set();
  const own = (address) => {
    try {
      const url = new URL(address, window.location.href);
      if (url.origin === window.location.origin && /^\/(?:css|js|images)\/|^\/favicon\./.test(url.pathname)) files.add(url.pathname);
    } catch {
      // Not an address
    }
  };
  for (const entry of performance.getEntriesByType?.('resource') ?? []) own(entry.name);
  for (const element of document.querySelectorAll('script[src], link[rel~="stylesheet"][href], link[rel~="icon"][href]')) {
    own(element.src ?? element.href);
  }
  // Fetched on demand (lib/lazy-elements.js, lib/icon.js): a kept page needs them too
  for (const meta of document.querySelectorAll('meta[name^="wego-module-"], meta[name="wego-icons"]')) own(meta.content);
  return [...files];
}

async function forgetWorker() {
  try {
    for (const registration of await navigator.serviceWorker.getRegistrations()) await registration.unregister();
    for (const name of await window.caches.keys()) {
      if (name.startsWith('wego-')) await window.caches.delete(name);
    }
  } catch {
    // The worker served in its place removes itself too
  }
}

/**
 * @param {object} [options]
 * @param {(address: string) => Promise<{ok: boolean}>} [options.ask] asks the server whether it is there
 */
export function setupOffline({ ask = (address) => fetch(address, { cache: 'no-store', credentials: 'omit' }) } = {}) {
  const root = document.documentElement;
  const workerAddress = document.querySelector('meta[name="wego-offline"]')?.getAttribute('content');
  const canWork = 'serviceWorker' in navigator;

  if (!featureOn('offline')) {
    if (canWork) forgetWorker();
    return;
  }

  /** When this page was kept on the device; null for a page that came from the server. */
  const kept = root.hasAttribute(OFFLINE_ATTRIBUTE) && root.getAttribute(OFFLINE_ATTRIBUTE)
    ? new Date(root.getAttribute(OFFLINE_ATTRIBUTE))
    : null;
  // Only a page that could have been kept, or was, has anything to say about connections
  if (!kept && !workerAddress) return;

  /** null: connected. Otherwise whether the server has been heard from again. */
  let state = null;
  let note = null;
  let noteText = null;
  let reload = null;
  let timer = 0;
  let lastExplained = 0;

  function show() {
    if (!note) {
      note = document.createElement('div');
      note.className = 'ui-offline-note';
      note.setAttribute('role', 'status');
      note.dataset.testid = 'offline-note';
      const box = document.createElement('div');
      box.className = 'ui-offline-note__box';
      noteText = document.createElement('p');
      noteText.className = 'ui-offline-note__text';
      reload = document.createElement('a');
      reload.className = 'ui-btn ui-btn--sm ui-btn--accent';
      reload.dataset.testid = 'offline-reload';
      reload.textContent = '載入最新內容';
      box.append(noteText, reload);
      note.appendChild(box);
      document.body.appendChild(note);
    }
    const text = noteFor({ kept, back: state.back });
    if (noteText.textContent !== text) noteText.textContent = text;
    // The address as it is now: a sheet may have changed it since the page was loaded
    reload.href = window.location.href;
    reload.hidden = !state.back;
    note.dataset.state = state.back ? 'back' : 'offline';
    note.hidden = false;
  }

  function enter() {
    if (state) return;
    state = { back: false };
    setOffline(true);
    if (!kept) root.setAttribute(OFFLINE_ATTRIBUTE, '');
    show();
    askLater();
  }

  function leave() {
    clearTimeout(timer);
    if (!state || state.back) return;
    if (kept) {
      // Still the old page: it says the connection is back and how to get the latest
      state.back = true;
      show();
      return;
    }
    state = null;
    setOffline(false);
    root.removeAttribute(OFFLINE_ATTRIBUTE);
    note.hidden = true;
    toast({ type: 'success', title: '已恢復連線' });
  }

  async function askNow() {
    clearTimeout(timer);
    if (!state || state.back) return;
    let there = false;
    if (navigator.onLine !== false) {
      try {
        there = (await ask(HEALTH)).ok;
      } catch {
        there = false;
      }
    }
    if (there) leave();
    else askLater();
  }

  function askLater() {
    clearTimeout(timer);
    if (document.visibilityState !== 'hidden') timer = setTimeout(askNow, ASK_AGAIN_MS);
  }

  window.addEventListener('offline', enter);
  window.addEventListener('online', askNow);
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') askNow();
    else clearTimeout(timer);
  });

  blockWrites({
    concerns: (address) => {
      if (!state) return false;
      try {
        return new URL(address, window.location.href).origin === window.location.origin;
      } catch {
        return false;
      }
    },
    explain: () => {
      const now = Date.now();
      if (now - lastExplained < EXPLAIN_EVERY_MS) return;
      lastExplained = now;
      if (state.back) {
        toast({ type: 'warning', title: '先載入最新內容', message: '這一頁是離線時存下來的，載入最新內容之後才能修改。' });
      } else {
        toast({ type: 'warning', title: '離線中，這個動作做不了', message: '連上網路之後再試一次。' });
      }
    },
  });

  if (kept || navigator.onLine === false) enter();
  // A page that came from the device may have done so because the network was only slow
  if (kept) askNow();

  if (!canWork || !workerAddress) return;

  // A part of this page was answered from the device: the server is not reachable
  navigator.serviceWorker.addEventListener('message', (event) => {
    if (event.data?.type === 'wego-offline') enter();
  });

  if (kept) return;
  const controlled = Boolean(navigator.serviceWorker.controller);
  const register = async () => {
    try {
      await navigator.serviceWorker.register(workerAddress, { scope: '/' });
      const registration = await navigator.serviceWorker.ready;
      registration.active?.postMessage({
        type: 'keep',
        files: filesOfThisPage(),
        // Loaded before there was a worker to keep it: the worker fetches it once more
        page: controlled ? null : window.location.href,
      });
      root.dataset.offlineReady = '';
    } catch {
      // No worker (private window, storage refused): the page is what it was
    }
  };
  // After the page has loaded: the worker's work must not compete with it
  if (document.readyState === 'complete') register();
  else window.addEventListener('load', register, { once: true });
}
