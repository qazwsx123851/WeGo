/**
 * The route page (<html data-page="route">; templates/activity/list.html).
 *
 * A stop's details and the form that adds or edits one open in the page's sheet
 * (lib/sheet-route.js), and the server answers every change with the day again. What is
 * left for this file:
 *
 * - the day tabs are links; here a tab fetches its day into the page instead of loading
 *   the page again, and the address follows (?day=2);
 * - a new order of the stops shows at once, is saved, and is taken back if saving fails;
 *   once saved, the travel times between the stops are brought up to date in place, so
 *   the handle a person is using stays where it is;
 * - in the form: places are looked up while the name is typed, and the travel time field
 *   shows only when it has to be filled in.
 *
 * The day's map is route-map.js.
 */
import { notifyError } from '../elements/wego-toast-region.js';
import { messageForStatus } from '../htmx-setup.js';
import { csrfHeaders } from '../lib/csrf.js';
import { holdUpdatesWhile, ownWrite } from '../lib/live.js';
import { tabHeaders } from '../lib/tab.js';
import { replaceWithFragment } from '../lib/fragment.js';
import { setupRouteMap } from './route-map.js';

/* global WeGo */

/** How long typing has to pause before places are looked up. */
const SEARCH_DELAY_MS = 300;
const SEARCH_MIN_LENGTH = 2;
const SEARCH_RADIUS_M = 50000;
const SEARCH_MAX_RESULTS = 6;

/** Arrow keys walk through the tabs: fetch only the day they stop on. */
const DAY_DELAY_MS = 120;

const NETWORK_ERROR = '網路連線有問題，請檢查連線後再試一次。';

function dayRegion() {
  return document.getElementById('route-day');
}

/* ---------- Days ---------- */

/** Brings the selected tab into view in its scrolling row, without moving the page. */
function showSelectedTab() {
  const row = document.querySelector('#route-tabs .ui-tabs');
  const tab = row?.querySelector('[role="tab"][aria-selected="true"]');
  if (!row || !tab) return;
  const left = tab.offsetLeft - (row.clientWidth - tab.offsetWidth) / 2;
  row.scrollLeft = Math.max(0, left);
}

/** Keeps ?day= in step with the day on the page, while the address is the list's own. */
function syncAddress() {
  const day = dayRegion()?.dataset.day;
  if (!day || window.history.state?.wegoSheet) return;
  const url = new URL(window.location.href);
  if (!/\/activities\/?$/.test(url.pathname) || url.searchParams.get('day') === day) return;
  url.searchParams.set('day', day);
  window.history.replaceState(window.history.state, '', url);
}

function setupDays() {
  let timer = 0;
  let latest = 0;

  async function load(href) {
    const mine = ++latest;
    const before = dayRegion();
    before?.setAttribute('aria-busy', 'true');
    await replaceWithFragment(href, '#route-day');
    if (mine !== latest) return;
    const now = dayRegion();
    now?.removeAttribute('aria-busy');
    const tabs = document.getElementById('route-tabs');
    if (now && tabs && tabs.value !== now.dataset.day) {
      if (now === before) {
        // The day did not arrive: the tabs go back to the day that is on the page
        tabs.select?.(now.dataset.day);
      } else {
        // An earlier answer came in last: ask again for the day the tabs show
        const wanted = tabs.querySelector('[role="tab"][aria-selected="true"]');
        if (wanted?.href) load(wanted.href);
        return;
      }
    }
    syncAddress();
  }

  // The tabs are links, so they work before this script runs; from here on a tab fetches
  // its day instead
  document.addEventListener('click', (event) => {
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    if (event.target.closest?.('#route-tabs a[role="tab"]')) event.preventDefault();
  });

  document.addEventListener('wego-segmented:change', (event) => {
    if (event.target.id !== 'route-tabs') return;
    const href = event.detail.item?.href;
    if (!href) return;
    showSelectedTab();
    clearTimeout(timer);
    timer = setTimeout(() => load(href), DAY_DELAY_MS);
  });

  // The day was replaced (a stop was added, moved to another day, deleted …): the tabs may
  // have been replaced with it
  document.addEventListener('htmx:after:swap', () => {
    requestAnimationFrame(() => {
      showSelectedTab();
      syncAddress();
    });
  });
  window.addEventListener('popstate', () => setTimeout(syncAddress));
  document.getElementById('route-sheet')?.addEventListener('wego-sheet:close', () => setTimeout(syncAddress));

  showSelectedTab();
}

/* ---------- Order ---------- */

/**
 * Sends the order of a day. Answers with the day as the server now has it (a document), or
 * null when it was not saved (the reader has been told why).
 */
async function sendOrder(list, order) {
  const body = new URLSearchParams({ day: list.dataset.day, ids: order.join(',') });
  let response;
  // What someone else changed must not be put over an order that is on its way (lib/live.js)
  ownWrite();
  try {
    response = await fetch(list.dataset.reorder, {
      method: 'POST',
      // HX-Request: the controller answers with the day alone, as it does for htmx
      headers: { 'HX-Request': 'true', ...csrfHeaders(), ...tabHeaders() },
      body,
    });
  } catch {
    notifyError(NETWORK_ERROR);
    return null;
  }
  if (response.redirected) {
    // Typically the login page, after the session expired
    window.location.assign(response.url);
    return null;
  }
  if (!response.ok) {
    notifyError(messageForStatus(response.status));
    return null;
  }
  return new DOMParser().parseFromString(await response.text(), 'text/html');
}

/** Copies the way from each stop to the next out of the saved day into the list. */
function showLegs(list, saved) {
  for (const fresh of saved.querySelectorAll('#route-day [data-sortable-item][data-id]')) {
    const row = list.querySelector(`[data-sortable-item][data-id="${CSS.escape(fresh.dataset.id)}"]`);
    if (!row) continue;
    for (const part of ['.ui-stop__rail--leg', '.ui-stop__leg']) {
      const from = fresh.querySelector(part);
      const to = row.querySelector(part);
      if (from && to) to.replaceWith(document.importNode(from, true));
    }
  }
}

function setupOrder() {
  /** The moves the server does not have yet, oldest first. */
  let unsaved = [];
  let sending = false;
  // Until the server has the order, the list on the page is the only place it exists
  holdUpdatesWhile(() => sending || unsaved.length > 0);

  async function save(list) {
    if (sending) return;
    sending = true;
    while (unsaved.length > 0 && list.isConnected) {
      // Several moves made while one was being saved go out as one: the order is the whole
      // state, so the last one says it all
      const count = unsaved.length;
      const saved = await sendOrder(list, unsaved[count - 1].order);
      if (!list.isConnected) break;
      if (!saved) {
        // Back to the order the server has: the one before the oldest unsaved move
        unsaved[0].revert();
        unsaved = [];
        break;
      }
      unsaved.splice(0, count);
      if (unsaved.length === 0) showLegs(list, saved);
    }
    if (!list.isConnected) unsaved = [];
    sending = false;
  }

  document.addEventListener('wego-sortable:change', (event) => {
    const list = event.target.closest?.('wego-sortable[data-reorder]');
    if (!list) return;
    unsaved.push({ order: event.detail.order, revert: event.detail.revert });
    save(list);
  });
}

/* ---------- Form ---------- */

function placeFields(box) {
  const fields = {};
  for (const input of box.querySelectorAll('[data-place-field]')) fields[input.dataset.placeField] = input;
  return fields;
}

/** The name was typed over: it is no longer the place that was picked. */
function forgetPlace(box) {
  for (const input of Object.values(placeFields(box))) input.value = '';
  const picked = box.querySelector('[data-place-picked]');
  if (picked) {
    picked.textContent = '';
    picked.hidden = true;
  }
}

function showResults(box, places) {
  const list = box.querySelector('[data-place-results]');
  const status = box.querySelector('[data-place-status]');
  if (!list || !status) return;
  list.replaceChildren();
  for (const place of places.slice(0, SEARCH_MAX_RESULTS)) {
    const item = document.createElement('li');
    const button = document.createElement('button');
    button.type = 'button';
    button.dataset.testid = 'place-result';
    button.dataset.place = JSON.stringify({
      placeId: place.placeId ?? '',
      name: place.name ?? '',
      address: place.address ?? '',
      latitude: place.latitude ?? '',
      longitude: place.longitude ?? '',
    });
    const name = document.createElement('span');
    name.className = 'place-search__name';
    name.textContent = place.name ?? '';
    button.append(name);
    if (place.address) {
      const address = document.createElement('span');
      address.className = 'place-search__address';
      address.textContent = place.address;
      button.append(address);
    }
    item.append(button);
    list.append(item);
  }
  list.hidden = list.childElementCount === 0;
  status.textContent = list.hidden
    ? '找不到符合的地點，可以直接用輸入的名稱。'
    : `找到 ${list.childElementCount} 個地點。選一個會帶入地址，也可以直接用輸入的名稱。`;
}

function hideResults(box, message = '') {
  const list = box.querySelector('[data-place-results]');
  const status = box.querySelector('[data-place-status]');
  if (list) {
    list.replaceChildren();
    list.hidden = true;
  }
  if (status) status.textContent = message;
}

/** Shows the travel time field only when it has to be filled in, or already is. */
function syncManualMinutes(form) {
  const box = form.querySelector('[data-manual-minutes]');
  const mode = form.elements.transportMode;
  const minutes = form.elements.manualTransportMinutes;
  if (!box || !mode || !minutes) return;
  const needed = mode.selectedOptions[0]?.hasAttribute('data-manual') ?? false;
  box.hidden = !needed && minutes.value === '' && !box.querySelector('[data-invalid]');
}

function setupForm() {
  const sheetBody = document.getElementById('route-sheet-body');
  if (!sheetBody) return;

  let timer = 0;
  let search = null;
  /** Set while a picked place is written into the name field: that is not typing. */
  let picking = false;

  async function lookUp(box, query) {
    search?.abort();
    search = new AbortController();
    const form = box.closest('form');
    const address =
      `/api/places/search?query=${encodeURIComponent(query)}` +
      `&lat=${encodeURIComponent(form.dataset.searchLat)}&lng=${encodeURIComponent(form.dataset.searchLng)}` +
      `&radius=${SEARCH_RADIUS_M}`;
    const status = box.querySelector('[data-place-status]');
    if (status) status.textContent = '正在找地點…';
    try {
      const response = await fetch(address, { signal: search.signal, headers: { Accept: 'application/json' } });
      if (response.status === 429) {
        hideResults(box, '搜尋得太頻繁了。等一下再試，或直接用輸入的名稱。');
        return;
      }
      if (!response.ok) throw new Error(`place search answered ${response.status}`);
      const answer = await response.json();
      if (!box.isConnected) return;
      showResults(box, Array.isArray(answer?.data) ? answer.data : []);
    } catch (error) {
      if (error.name === 'AbortError' || !box.isConnected) return;
      hideResults(box, '現在找不到地點，可以直接用輸入的名稱。');
    }
  }

  function typed(input) {
    const box = input.closest('[data-place-search]');
    if (!box || picking) return;
    forgetPlace(box);
    clearTimeout(timer);
    search?.abort();
    const query = input.value.trim();
    if (query.length < SEARCH_MIN_LENGTH) {
      hideResults(box);
      return;
    }
    timer = setTimeout(() => lookUp(box, query), SEARCH_DELAY_MS);
  }

  const isName = (target) => target.matches?.('[data-place-search] input[name="placeName"]');

  sheetBody.addEventListener('input', (event) => {
    // While an input method is composing (注音, 拼音) the text is not what will be searched
    if (isName(event.target) && !event.isComposing) typed(event.target);
  });
  sheetBody.addEventListener('compositionend', (event) => {
    if (isName(event.target)) typed(event.target);
  });

  sheetBody.addEventListener('click', (event) => {
    const button = event.target.closest?.('[data-place-results] button[data-place]');
    if (!button) return;
    const box = button.closest('[data-place-search]');
    const place = JSON.parse(button.dataset.place);
    const fields = placeFields(box);
    for (const key of ['address', 'placeId', 'latitude', 'longitude']) {
      if (fields[key]) fields[key].value = place[key];
    }
    const name = box.querySelector('input[name="placeName"]');
    picking = true;
    name.value = place.name;
    name.dispatchEvent(new Event('input', { bubbles: true })); // the field's character count
    picking = false;
    const picked = box.querySelector('[data-place-picked]');
    if (picked) {
      picked.textContent = place.address;
      picked.hidden = !place.address;
    }
    hideResults(box, place.address ? '已帶入這個地點的地址。' : '');
    name.focus();
  });

  sheetBody.addEventListener('change', (event) => {
    if (event.target.name === 'transportMode') syncManualMinutes(event.target.form);
  });

  const ready = () => {
    const form = sheetBody.querySelector('[data-stop-form]');
    if (form) syncManualMinutes(form);
  };
  document.addEventListener('htmx:after:swap', (event) => {
    if (event.detail.ctx?.target === sheetBody) ready();
  });
  ready();
}

export function setupRoutePage() {
  if (document.documentElement.dataset.page !== 'route') return;
  setupDays();
  setupOrder();
  setupForm();
  setupRouteMap();
}
