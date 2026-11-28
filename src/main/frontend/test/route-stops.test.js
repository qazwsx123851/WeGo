import assert from 'node:assert/strict';
import { test } from 'node:test';

import { nothingToDraw, planOf, readStops } from '../src/js/lib/route-stops.js';

/** A row of the list as the template writes it; `mode` is the way to the next stop. */
function row(id, name, lat, lng, mode) {
  const attributes = { 'data-id': id, 'data-name': name, 'data-lat': lat, 'data-lng': lng };
  return {
    getAttribute: (key) => attributes[key] ?? null,
    querySelector: (selector) => {
      assert.equal(selector, ':scope > .ui-stop__rail--leg');
      return { getAttribute: (key) => (key === 'data-mode' ? (mode ?? null) : null) };
    },
  };
}

const page = (...rows) => ({
  querySelectorAll: (selector) => {
    assert.equal(selector, '.ui-route > .ui-stop[data-id]');
    return rows;
  },
});

const stop = (id, lat, lng, walk = false) => ({ id, name: id, number: 0, lat, lng, walk });
const numbered = (stops) => stops.map((each, index) => ({ ...each, number: index + 1 }));

test('the stops of the list, numbered in its order, each with its position', () => {
  const stops = readStops(page(row('a', '淺草寺', '35.7148', '139.7967', 'walk'), row('b', '晴空塔', '35.71', '139.8107', 'train')));
  assert.deepEqual(stops, [
    { id: 'a', name: '淺草寺', number: 1, lat: 35.7148, lng: 139.7967, walk: true },
    { id: 'b', name: '晴空塔', number: 2, lat: 35.71, lng: 139.8107, walk: false },
  ]);
});

test('a row without a position, or with one that is not a position, has none', () => {
  const stops = readStops(
    page(
      row('a', '巷口的麵店', null, null),
      row('b', 'x', '35.7', null),
      row('c', 'x', '', ''),
      row('d', 'x', 'north', '139'),
      row('e', 'x', '91', '139'),
      row('f', 'x', '35', '181'),
      row('g', '基多', '0', '-78.5'),
    ),
  );
  assert.deepEqual(
    stops.map((each) => [each.lat, each.lng]),
    [[null, null], [null, null], [null, null], [null, null], [null, null], [null, null], [0, -78.5]],
  );
});

test('a line from each stop to the next; on foot where the list says so', () => {
  const plan = planOf(numbered([stop('a', 35.71, 139.79, true), stop('b', 35.72, 139.81), stop('c', 35.73, 139.77)]));
  assert.deepEqual(plan.legs, [
    { from: [35.71, 139.79], to: [35.72, 139.81], walk: true },
    { from: [35.72, 139.81], to: [35.73, 139.77], walk: false },
  ]);
  assert.deepEqual(plan.pins.map((pin) => pin.number), [1, 2, 3]);
  assert.deepEqual(plan.missing, []);
  assert.equal(plan.total, 3);
});

test('a stop without a position is listed apart, keeps its number, and breaks the line', () => {
  const plan = planOf(numbered([stop('a', 35.71, 139.79), stop('b', null, null), stop('c', 35.73, 139.77), stop('d', 35.74, 139.78)]));
  assert.deepEqual(plan.pins.map((pin) => [pin.id, pin.number]), [['a', 1], ['c', 3], ['d', 4]]);
  assert.deepEqual(plan.missing, [{ id: 'b', name: 'b', number: 2 }]);
  assert.deepEqual(plan.legs, [{ from: [35.73, 139.77], to: [35.74, 139.78], walk: false }]);
});

test('stops at the same position stand side by side, with no line between them', () => {
  const plan = planOf(numbered([stop('hotel', 35.7, 139.7), stop('a', 35.71, 139.79), stop('hotel-again', 35.7, 139.7), stop('once-more', 35.7, 139.7)]));
  assert.deepEqual(plan.pins.map((pin) => pin.shift), [0, 0, 1, 2]);
  assert.equal(plan.legs.length, 2);
});

test('the key tells other stops from the same stops in a new order', () => {
  const a = stop('a', 35.71, 139.79);
  const b = stop('b', 35.72, 139.81);
  const c = stop('c', 35.73, 139.77);
  const key = planOf(numbered([a, b])).key;
  assert.equal(planOf(numbered([b, a])).key, key);
  assert.notEqual(planOf(numbered([a, b, c])).key, key);
  assert.notEqual(planOf(numbered([a])).key, key);
  // The same stop somewhere else (its place was changed) is another picture
  assert.notEqual(planOf(numbered([a, { ...b, lat: 35.9 }])).key, key);
});

test('what is said when there is nothing to draw', () => {
  assert.equal(nothingToDraw(planOf([])), '這天還沒有站點。');
  assert.equal(nothingToDraw(planOf(numbered([stop('a', null, null)]))), '這天的站點都沒有位置，沒辦法畫在地圖上。');
  assert.equal(nothingToDraw(planOf(numbered([stop('a', 35.7, 139.7), stop('b', null, null)]))), null);
});
