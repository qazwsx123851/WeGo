import assert from 'node:assert/strict';
import { test } from 'node:test';

import { LEG_HEIGHT, chapterAfter, legPath, legRise } from '../src/js/pages/home.js';

test('the film goes from each chapter to the next, and from the last to the first', () => {
  assert.equal(chapterAfter(0, 5), 1);
  assert.equal(chapterAfter(3, 5), 4);
  assert.equal(chapterAfter(4, 5), 0);
});

test('before any chapter has shown, the first one is next', () => {
  assert.equal(chapterAfter(-1, 5), 0);
});

test('with no chapters there is nothing to go on to', () => {
  assert.equal(chapterAfter(0, 0), 0);
});

/** The numbers of a leg's path: M x0 y0 Q cx cy x1 y1 */
const numbers = (path) => path.match(/-?\d+(\.\d+)?/g).map(Number);

test('a leg of the route goes from the stop at its left to the stop at its right, on the middle of its height', () => {
  const [x0, y0, cx, , x1, y1] = numbers(legPath(110, true));
  assert.deepEqual([x0, y0], [0, LEG_HEIGHT / 2]);
  assert.deepEqual([x1, y1], [110, LEG_HEIGHT / 2]);
  assert.equal(cx, 55);
});

test('a leg goes over the stops or under them, as far either way', () => {
  const over = numbers(legPath(110, true))[3];
  const under = numbers(legPath(110, false))[3];
  assert.ok(over < LEG_HEIGHT / 2);
  assert.ok(under > LEG_HEIGHT / 2);
  assert.ok(Math.abs((LEG_HEIGHT / 2 - over) - (under - LEG_HEIGHT / 2)) < 1e-9);
});

test('legs that go over and under by turns meet without a corner', () => {
  // The slope a leg ends with is the slope the next one starts with
  const [, y0, cx, cy, x1, y1] = numbers(legPath(96.4, true));
  const [, y0next, cxnext, cynext] = numbers(legPath(96.4, false));
  const ends = (y1 - cy) / (x1 - cx);
  const starts = (cynext - y0next) / cxnext;
  assert.ok(Math.abs(ends - starts) < 0.01, `${ends} and ${starts}`);
  assert.equal(y0, y1);
});

test('a wide leg rises more than a narrow one, within limits, and stays inside its height', () => {
  assert.equal(legRise(40), 5);
  assert.equal(legRise(200), 9.5);
  assert.ok(legRise(80) > legRise(64.5));
  for (const width of [40, 62, 96, 110, 240]) {
    const top = numbers(legPath(width, true))[3];
    // The arc reaches halfway to its control point
    const highest = (LEG_HEIGHT / 2 + top) / 2;
    assert.ok(highest >= 4 && highest <= LEG_HEIGHT / 2 - 4, `${width}: ${highest}`);
  }
});

test('coordinates are written to two decimals, and there is no path without a width', () => {
  assert.match(legPath(96.4567, true), /^M0 15Q48\.23 -?\d+(\.\d{1,2})? 96\.46 15$/);
  assert.equal(legPath(0, true), '');
  assert.equal(legPath(Number.NaN, false), '');
});
