/**
 * The map of the route page (templates/activity/list.html, #route-map): where the day's
 * stops are, numbered as in the list, with a straight line from each to the next.
 *
 * The list is the route; the map is a picture of it. So everything here is extra: the map
 * is fetched only once it is on screen (map.entry.js — below 1280px that is when the
 * reader opens it; from 1280px it stands at the side of the page), and when it cannot be
 * fetched, or its tiles cannot, the page says so and the list is as it was.
 *
 * What is drawn is read from the list itself (lib/route-stops.js), whenever the list
 * changes: another day, a stop added or removed, a new order. The list changes in several
 * ways — htmx, the day tabs, dragging — so this watches the page rather than waiting to be
 * told.
 *
 * Both ways round: a pin chosen on the map brings its row into view and marks it; a row
 * under the pointer or with focus marks its pin.
 */
import { addressOf, onceLoader } from '../lib/lazy-elements.js';
import { prefersReducedMotion } from '../lib/reduced-motion.js';
import { nothingToDraw, planOf, readStops } from '../lib/route-stops.js';

/** How long a row chosen on the map stays marked. */
const PICKED_MS = 1800;
const OPEN_KEY = 'wego-route-map';

const LOADING = '正在載入地圖…';
const FAILED = '地圖載入不了。這天的站點都在清單裡。';

/** Whether the reader left the map open in this tab (below 1280px it starts closed). */
function leftOpen() {
  try {
    return window.sessionStorage.getItem(OPEN_KEY) === '1';
  } catch {
    return false;
  }
}

function rememberOpen(open) {
  try {
    if (open) window.sessionStorage.setItem(OPEN_KEY, '1');
    else window.sessionStorage.removeItem(OPEN_KEY);
  } catch {
    // Storage is off: the map starts closed next time
  }
}

/**
 * @param {object} [options]
 * @param {(address: string) => Promise<{createRouteMap: Function}>} [options.load]
 *        fetches the map's file; default: `import()`
 */
export function setupRouteMap({ load = (address) => import(address) } = {}) {
  const box = document.getElementById('route-map');
  const page = document.getElementById('main-content');
  if (!box || !page) return;
  const toggle = box.querySelector('[data-map-toggle]');
  const canvas = box.querySelector('[data-map-canvas]');
  const state = box.querySelector('[data-map-state]');
  const retry = box.querySelector('[data-map-retry]');
  const missing = box.querySelector('[data-map-missing]');

  let module = null;
  const fetchOnce = onceLoader(async (address) => {
    module = await load(address);
  }, addressOf);
  let map = null;
  let loading = false;
  let drawn = null;

  const onScreen = () => canvas.offsetWidth > 0 && canvas.offsetHeight > 0;

  function say(text, { failed = false } = {}) {
    state.textContent = text ?? '';
    state.hidden = !text;
    retry.hidden = !failed;
    box.toggleAttribute('data-failed', failed);
  }

  function rowOf(id) {
    return page.querySelector(`.ui-stop[data-id="${CSS.escape(id)}"]`);
  }

  /** A stop was chosen on the map: its row comes into view, is marked, and gets focus. */
  function pick(id) {
    const row = rowOf(id);
    if (!row) return;
    for (const other of page.querySelectorAll('.ui-stop[data-picked]')) other.removeAttribute('data-picked');
    row.setAttribute('data-picked', '');
    row.scrollIntoView({ block: 'center', behavior: prefersReducedMotion() ? 'auto' : 'smooth' });
    row.querySelector('a.ui-stop__text')?.focus({ preventScroll: true });
    window.setTimeout(() => row.removeAttribute('data-picked'), PICKED_MS);
  }

  function listMissing(plan) {
    const list = missing.querySelector('ul');
    list.replaceChildren(
      ...plan.missing.map((stop) => {
        const item = document.createElement('li');
        item.textContent = `第 ${stop.number} 站　${stop.name}`;
        return item;
      }),
    );
    // With no pin at all the sentence above already says it
    missing.hidden = plan.missing.length === 0 || plan.pins.length === 0;
  }

  /** Draws the day that is on the page now, if it is not what the map already shows. */
  function draw() {
    const plan = planOf(readStops(page));
    const day = document.getElementById('route-day')?.dataset.day ?? '';
    const now = JSON.stringify([day, plan.pins, plan.legs, plan.missing]);
    if (now === drawn?.now) return;
    listMissing(plan);
    box.dataset.pins = String(plan.pins.length);
    box.dataset.legs = String(plan.legs.length);

    const nothing = nothingToDraw(plan);
    if (!map) {
      // Nothing to show: no reason to fetch a map for it
      if (nothing) {
        say(nothing);
        return;
      }
      // On its way, or it failed and the reader has 再試一次: leave what is said
      if (loading || box.hasAttribute('data-failed')) return;
      say(null);
      if (onScreen()) start();
      return;
    }
    say(nothing);
    // Other stops, or another day: bring them all into view. The same stops in a new
    // order: the map stays where the reader put it.
    map.show(plan, { fit: drawn?.key !== `${day}|${plan.key}` });
    drawn = { now, key: `${day}|${plan.key}` };
  }

  async function start() {
    if (map || loading) return;
    loading = true;
    canvas.setAttribute('aria-busy', 'true');
    say(LOADING);
    const loaded = await fetchOnce('map');
    loading = false;
    canvas.removeAttribute('aria-busy');
    if (!loaded || !module?.createRouteMap) {
      say(FAILED, { failed: true });
      return;
    }
    say(null);
    // The reader may have closed it while it was on its way
    if (!onScreen()) return;
    map = module.createRouteMap(canvas, { onPick: pick });
    box.setAttribute('data-ready', '');
    draw();
  }

  /** The map came on screen, or has another size. */
  function sized() {
    if (!onScreen()) return;
    if (map) map.resize();
    else if (!box.hasAttribute('data-failed')) draw();
  }

  toggle.addEventListener('click', () => {
    const open = !box.hasAttribute('data-open');
    box.toggleAttribute('data-open', open);
    toggle.setAttribute('aria-expanded', String(open));
    rememberOpen(open);
  });
  if (leftOpen()) {
    box.setAttribute('data-open', '');
    toggle.setAttribute('aria-expanded', 'true');
  }

  retry.addEventListener('click', () => {
    box.removeAttribute('data-failed');
    start();
  });

  new ResizeObserver(sized).observe(canvas);

  // The list: whatever changes it, read it again (once per frame)
  let queued = false;
  new MutationObserver((records) => {
    // The map is inside the page too, and changes all the time (tiles, pins)
    if (queued || records.every((record) => box.contains(record.target))) return;
    queued = true;
    requestAnimationFrame(() => {
      queued = false;
      draw();
    });
  }).observe(page, {
    childList: true,
    subtree: true,
    attributes: true,
    attributeFilter: ['data-lat', 'data-lng', 'data-mode', 'data-day'],
  });

  // A row under the pointer or with focus: its pin stands out
  const point = (event) => map?.highlight(event.target.closest?.('.ui-stop[data-id]')?.dataset.id ?? null);
  page.addEventListener('pointerover', point);
  page.addEventListener('focusin', point);
  page.addEventListener('pointerleave', () => map?.highlight(null));
  page.addEventListener('focusout', (event) => {
    if (!event.relatedTarget?.closest?.('.ui-stop[data-id]')) map?.highlight(null);
  });

  draw();
}
