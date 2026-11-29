/**
 * The stops of the day on the route page, as the map needs them. No map here: these read
 * the list the server rendered and say what to draw, so they can be tested without one.
 *
 * A stop's position is on its row (templates/fragments/ui/list.html):
 *   <li class="ui-stop" data-id="…" data-name="淺草寺" data-lat="35.71" data-lng="139.79">
 * A row without both has no position (no place, or a place typed by hand).
 */

/**
 * @typedef {object} Stop
 * @property {string} id
 * @property {string} name
 * @property {number} number its place in the day, from 1 — the number on its row
 * @property {number|null} lat
 * @property {number|null} lng
 * @property {boolean} walk the way to the next stop is on foot
 */

function coordinate(text, limit) {
  if (text === null || text === undefined || text.trim() === '') return null;
  const value = Number(text);
  return Number.isFinite(value) && Math.abs(value) <= limit ? value : null;
}

/**
 * @param {ParentNode} root where the day's list is
 * @returns {Stop[]} the day's stops in the order of the list
 */
export function readStops(root) {
  return [...root.querySelectorAll('.ui-route > .ui-stop[data-id]')].map((row, index) => {
    const lat = coordinate(row.getAttribute('data-lat'), 90);
    const lng = coordinate(row.getAttribute('data-lng'), 180);
    const placed = lat !== null && lng !== null;
    return {
      id: row.getAttribute('data-id'),
      name: row.getAttribute('data-name') ?? '',
      number: index + 1,
      lat: placed ? lat : null,
      lng: placed ? lng : null,
      walk: row.querySelector(':scope > .ui-stop__rail--leg')?.getAttribute('data-mode') === 'walk',
    };
  });
}

/**
 * What to draw for a day.
 *
 * - `pins`: the stops that have a position. Stops at the same position (a hotel left in
 *   the morning and come back to at night) get `shift` 0, 1, 2 …, so one does not hide
 *   the other.
 * - `legs`: a straight line from each stop to the next, where both have a position. A stop
 *   without one breaks the line: nothing is known about the way through it.
 * - `missing`: the stops that cannot be drawn.
 * - `key`: the same for two plans of the same stops, whatever their order. A new order
 *   leaves the map where the reader put it; other stops bring them all into view.
 *
 * @param {Stop[]} stops
 */
export function planOf(stops) {
  const pins = [];
  const missing = [];
  const seen = new Map();
  for (const stop of stops) {
    if (stop.lat === null) {
      missing.push({ id: stop.id, name: stop.name, number: stop.number });
      continue;
    }
    const where = `${stop.lat.toFixed(5)},${stop.lng.toFixed(5)}`;
    const shift = seen.get(where) ?? 0;
    seen.set(where, shift + 1);
    pins.push({ id: stop.id, name: stop.name, number: stop.number, lat: stop.lat, lng: stop.lng, shift });
  }

  const legs = [];
  for (let i = 0; i + 1 < stops.length; i++) {
    const from = stops[i];
    const to = stops[i + 1];
    if (from.lat === null || to.lat === null) continue;
    if (from.lat === to.lat && from.lng === to.lng) continue;
    legs.push({ from: [from.lat, from.lng], to: [to.lat, to.lng], walk: from.walk });
  }

  const key = stops
    .map((stop) => `${stop.id}@${stop.lat ?? ''},${stop.lng ?? ''}`)
    .sort()
    .join('|');
  return { pins, legs, missing, key, total: stops.length };
}

/**
 * What the map says in words when there is nothing to draw, or null when there is.
 *
 * @param {{pins: unknown[], total: number}} plan
 * @returns {string|null}
 */
export function nothingToDraw(plan) {
  if (plan.pins.length > 0) return null;
  return plan.total === 0 ? '這天還沒有站點。' : '這天的站點都沒有位置，沒辦法畫在地圖上。';
}
