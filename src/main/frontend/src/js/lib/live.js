/**
 * Other people's changes, on a trip page that is open (ADR-008).
 *
 * The page listens to its trip (EventSource; the address is in the layout:
 * <meta name="wego-live" content="/trips/…/events" data-at="k3f9-12">). The server says
 * which part of the trip was changed and by whom, nothing more. When the page shows that
 * part — the element marked
 *   <section id="route-day" data-live-area="route trip" data-live-href="/trips/…/activities?day=2">
 * — it fetches the part again (lib/fragment.js, `refreshRegion`) and puts it in place, so
 * what the page keeps to itself (the day that is open, the filter of the todos, where it
 * is scrolled) stays as it is.
 *
 * The reader's own work comes first. The page is not replaced while
 * - a sheet, dialog or menu is open over it,
 * - a change of the reader's own is on its way to the server,
 * - they are typing in the part, sorting it, or a page module says it is busy
 *   (`holdUpdatesWhile`).
 * In the first two cases the page waits and then updates. In the others it does the same,
 * and when the wait gets long it says "someone just changed this page" with a button that
 * updates now.
 *
 * A change made in this tab is not echoed back: every request the page makes carries the
 * tab's name (lib/tab.js), and the server leaves that tab out.
 *
 * Connections: one per visible page. A page that has been in the background for a minute
 * hangs up (a browser allows few connections to one site, and each open tab would hold
 * one) and connects again when it is looked at. On every connection the server says where
 * the trip stands; if that is not where the page last heard, the page fetches again — so
 * nothing is lost while it was away, or between the page being made and its connecting.
 *
 * With the feature turned off (lib/features.js), without the address in the layout (every
 * page that is not a trip's, and the sample trip), or without EventSource, none of this
 * happens and the page is what it was: up to date when loaded.
 *
 * <html data-live="open|waiting|closed"> says how the connection is, for tests.
 */
import { toast } from '../elements/wego-toast-region.js';
import { announce } from './announce.js';
import { featureOn } from './features.js';
import { hasOpenLayer } from './focus.js';
import { refreshRegion } from './fragment.js';
import {
  areasOf, concerns, createPending, EVERYTHING, missedSomething, noteFor, sentenceFor,
} from './live-core.js';
import { tabId } from './tab.js';

/** A page nobody is looking at keeps listening this long. */
const HIDDEN_MS = 60_000;
/** Changes that come close together are fetched once. */
const SETTLE_MS = 300;
/** How often a held-back update looks whether it can go ahead. */
const RECHECK_MS = 700;
/** The reader is told an update is held back once it has been for this long: a drag or a save is over sooner. */
const NOTE_AFTER_MS = 1200;
/** The waits before fetching again after a fetch that failed; after the last, the reader is asked. */
const RETRY_MS = [2000, 6000];
/** A notification about other people's changes is shown this seldom; in between they are only announced. */
const TOAST_EVERY_MS = 8000;
/** How often a refused connection is tried again when the page comes back into view. */
const MAX_REFUSALS = 3;

const FOCUSABLE = 'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

/** Counts the reader's own changes: a fetch that one of them overtook is thrown away. */
let writes = 0;

/**
 * For a change the page sends itself, without htmx (the route's new order, an upload):
 * call it when the request goes out. htmx's own requests are counted here already.
 */
export function ownWrite() {
  writes += 1;
}

const holds = new Set();

/**
 * A page module is, at times, in the middle of something an update would undo.
 *
 * @param {() => boolean} busy true while the page must not be replaced
 */
export function holdUpdatesWhile(busy) {
  holds.add(busy);
}

function region() {
  return document.querySelector('[data-live-area][data-live-href]');
}

/** The reader is writing in the part of the page that would be replaced. */
function typingIn(part) {
  const active = document.activeElement;
  if (!active || !part.contains(active)) return false;
  if (active.isContentEditable || active instanceof HTMLTextAreaElement || active instanceof HTMLSelectElement) return true;
  return active instanceof HTMLInputElement && !['checkbox', 'radio', 'button', 'submit'].includes(active.type);
}

/**
 * Remembers where keyboard focus is inside `part`, which is about to be replaced.
 *
 * @returns {() => void} puts focus back on the same thing in the new part; on the part
 *          itself when that thing is gone, so the reader is not sent to the top of the page
 */
function rememberFocus(part) {
  const active = document.activeElement;
  if (!active || !part.contains(active)) return () => {};
  const id = active.id;
  const row = active.closest('[data-id]');
  const rowId = row && part.contains(row) ? row.dataset.id : null;
  const index = rowId ? [...row.querySelectorAll(FOCUSABLE)].indexOf(active) : -1;
  return () => {
    if (document.activeElement && document.activeElement !== document.body) return;
    const now = region();
    if (!now) return;
    let target = id ? document.getElementById(id) : null;
    if (!target && rowId) {
      const again = now.querySelector(`[data-id="${CSS.escape(rowId)}"]`);
      target = again ? ([...again.querySelectorAll(FOCUSABLE)][index] ?? again.querySelector(FOCUSABLE)) : null;
    }
    if (!target) {
      target = now;
      if (!target.hasAttribute('tabindex')) target.setAttribute('tabindex', '-1');
    }
    target.focus({ preventScroll: true });
  };
}

/**
 * @param {object} [options]
 * @param {(address: string) => EventSource} [options.open] makes the connection
 */
export function setupLive({ open = (address) => new EventSource(address) } = {}) {
  const meta = document.querySelector('meta[name="wego-live"]');
  const address = meta?.getAttribute('content');
  if (!address || !featureOn('live-updates') || typeof EventSource === 'undefined') return;
  // A page shown from the device (lib/offline.js) is replaced as a whole, by its reader
  if (document.documentElement.getAttribute('data-offline')) return;

  const root = document.documentElement;
  const pending = createPending();
  /** Where the trip stood when the page last heard. */
  let known = meta.dataset.at ?? '';
  let stream = null;
  let refusals = 0;
  let hiddenTimer = 0;
  let timer = 0;
  let fetching = false;
  let failures = 0;
  /** How many of htmx's writes are on their way. */
  let writing = 0;
  /** When the reader's work began to hold an update back; 0 when nothing is held. */
  let heldSince = 0;
  let lastToast = 0;
  let note = null;
  /** Who the note is about, while it shows. */
  let noteBy = '';

  /* ---------- The connection ---------- */

  function hangUp() {
    stream?.close();
    stream = null;
    root.dataset.live = 'closed';
  }

  function connect() {
    if (stream || document.visibilityState === 'hidden' || refusals >= MAX_REFUSALS) return;
    const url = new URL(address, window.location.href);
    url.searchParams.set('tab', tabId());
    const mine = open(url.pathname + url.search);
    stream = mine;
    root.dataset.live = 'waiting';

    mine.addEventListener('hello', (event) => {
      const at = JSON.parse(event.data).at;
      refusals = 0;
      root.dataset.live = 'open';
      const missed = missedSomething(known, at);
      known = at;
      if (missed) changed(EVERYTHING, '');
    });
    mine.addEventListener('changed', (event) => {
      const { area, by, at } = JSON.parse(event.data);
      known = at;
      changed(area, by ?? '');
    });
    mine.addEventListener('error', () => {
      if (stream !== mine) return;
      if (mine.readyState === EventSource.CLOSED) {
        // Refused for good (too many pages listening, signed out, taken off the trip,
        // turned off): the browser does not try again, and neither does this until the
        // page is looked at again
        refusals += 1;
        hangUp();
      } else {
        root.dataset.live = 'waiting';
      }
    });
  }

  document.addEventListener('visibilitychange', () => {
    clearTimeout(hiddenTimer);
    if (document.visibilityState === 'hidden') hiddenTimer = setTimeout(hangUp, HIDDEN_MS);
    else connect();
  });
  // A page kept for the back button must not keep a connection, and gets one again when
  // it is shown
  window.addEventListener('pagehide', hangUp);
  window.addEventListener('pageshow', (event) => {
    if (event.persisted) connect();
  });

  /* ---------- The reader's own changes ---------- */

  const isWrite = (event) => (event.detail?.ctx?.request?.method ?? 'GET').toUpperCase() !== 'GET';
  document.addEventListener('htmx:before:request', (event) => {
    if (!isWrite(event)) return;
    writes += 1;
    writing += 1;
  });
  document.addEventListener('htmx:finally:request', (event) => {
    if (isWrite(event)) writing = Math.max(0, writing - 1);
  });

  /* ---------- Updating ---------- */

  /** What holds an update back without the reader having to be told: it passes by itself. */
  const waiting = () => writing > 0 || hasOpenLayer();
  /** What holds it back for as long as the reader goes on: they are told, and can choose. */
  const working = (part) =>
    typingIn(part) || Boolean(document.querySelector('[data-sorting], [data-moving]')) || [...holds].some((busy) => busy());

  let noteText = null;

  function showNote(by) {
    noteBy = by;
    if (!note) {
      note = document.createElement('div');
      note.className = 'ui-live-note';
      note.setAttribute('role', 'status');
      note.dataset.testid = 'live-note';
      const box = document.createElement('div');
      box.className = 'ui-live-note__box';
      noteText = document.createElement('p');
      noteText.className = 'ui-live-note__text';
      const button = document.createElement('button');
      button.type = 'button';
      button.className = 'ui-btn ui-btn--sm ui-btn--accent';
      button.dataset.testid = 'live-update';
      button.textContent = '更新';
      button.addEventListener('click', () => update({ now: true }));
      box.append(noteText, button);
      note.appendChild(box);
      document.body.appendChild(note);
    }
    const text = noteFor(by);
    // Written only when it differs: a status region says its text again each time it is set
    if (noteText.textContent !== text) noteText.textContent = text;
    note.hidden = false;
  }

  function hideNote() {
    if (note) note.hidden = true;
  }

  function tell(sentence) {
    if (document.visibilityState === 'hidden') return;
    const now = Date.now();
    if (now - lastToast >= TOAST_EVERY_MS) {
      lastToast = now;
      // The notifications are a live region: shown is said
      toast({ type: 'info', title: sentence });
    } else {
      announce(sentence);
    }
  }

  function later(ms) {
    clearTimeout(timer);
    timer = setTimeout(update, ms);
  }

  /**
   * Brings the page up to date if something is pending and nothing is in the way.
   *
   * @param {object} [options]
   * @param {boolean} [options.now] the reader asked for it: only what passes by itself
   *        still holds it back
   */
  async function update({ now = false } = {}) {
    clearTimeout(timer);
    if (pending.empty || fetching) return;
    const part = region();
    if (!part) {
      pending.take();
      hideNote();
      return;
    }
    if (waiting()) {
      later(RECHECK_MS);
      return;
    }
    if (!now && working(part)) {
      heldSince ||= Date.now();
      if (Date.now() - heldSince >= NOTE_AFTER_MS) showNote(noteBy);
      later(RECHECK_MS);
      return;
    }
    heldSince = 0;

    const what = pending.take();
    const before = writes;
    const refocus = rememberFocus(part);
    fetching = true;
    const outcome = await refreshRegion(part.dataset.liveHref, part, { unless: () => writes !== before });
    fetching = false;

    if (outcome === 'done') {
      failures = 0;
      hideNote();
      noteBy = '';
      refocus();
      tell(sentenceFor(what.areas, what.by));
    } else if (outcome === 'gone') {
      // Signed out, taken off the trip, or the trip is gone: nothing more will come
      refusals = MAX_REFUSALS;
      hangUp();
      hideNote();
      toast({ type: 'warning', title: '這一頁可能不是最新的', message: '重新整理頁面看看。', duration: 0 });
      return;
    } else {
      // Overtaken by a change of the reader's own, or not answered: still owed
      for (const area of what.areas) pending.add(area, what.by);
      if (outcome === 'failed') {
        failures += 1;
        if (failures > RETRY_MS.length) {
          showNote(what.by);
          return;
        }
        later(RETRY_MS[failures - 1]);
        return;
      }
    }
    if (!pending.empty) later(SETTLE_MS);
  }

  function changed(area, by) {
    const part = region();
    if (!part || !concerns(areasOf(part.dataset.liveArea), area)) return;
    pending.add(area, by);
    noteBy = by;
    failures = 0;
    later(SETTLE_MS);
  }

  connect();
}
