/**
 * Unit tests for lib/date-range.js. Run with `npm test`.
 */
import test from 'node:test';
import assert from 'node:assert/strict';

import { describeRange, isDate, nightsBetween, parseRange } from '../src/js/lib/date-range.js';

test('isDate: real calendar dates in ISO form only', () => {
  assert.equal(isDate('2026-04-10'), true);
  assert.equal(isDate('2028-02-29'), true);
  assert.equal(isDate('2026-02-29'), false);
  assert.equal(isDate('2026-13-01'), false);
  assert.equal(isDate('2026/04/10'), false);
  assert.equal(isDate(''), false);
  assert.equal(isDate(undefined), false);
});

test('nightsBetween: counts nights, across months, years and clock changes', () => {
  assert.equal(nightsBetween('2026-04-10', '2026-04-13'), 3);
  assert.equal(nightsBetween('2026-04-10', '2026-04-10'), 0);
  assert.equal(nightsBetween('2026-12-30', '2027-01-02'), 3);
  assert.equal(nightsBetween('2028-02-28', '2028-03-01'), 2);
  // The night the clocks change in Europe is still one night
  assert.equal(nightsBetween('2026-03-28', '2026-03-30'), 2);
});

test('nightsBetween: null for an end before the start or for something that is not a date', () => {
  assert.equal(nightsBetween('2026-04-13', '2026-04-10'), null);
  assert.equal(nightsBetween('2026-04-10', ''), null);
  assert.equal(nightsBetween('', '2026-04-10'), null);
});

test('describeRange: days and nights; the year only when the range crosses it', () => {
  assert.equal(describeRange('2026-04-10', '2026-04-13'), '04/10 – 04/13　4 天 3 夜');
  assert.equal(describeRange('2026-04-10', '2026-04-11'), '04/10 – 04/11　2 天 1 夜');
  assert.equal(describeRange('2026-04-10', '2026-04-10'), '04/10　當天來回');
  assert.equal(describeRange('2026-12-30', '2027-01-02'), '2026/12/30 – 2027/01/02　4 天 3 夜');
  assert.equal(describeRange('2026-04-13', '2026-04-10'), '');
  assert.equal(describeRange('', ''), '');
});

test('parseRange: both dates, in order', () => {
  assert.deepEqual(parseRange('2026-04-10/2026-04-13'), { start: '2026-04-10', end: '2026-04-13' });
  assert.equal(parseRange('2026-04-13/2026-04-10'), null);
  assert.equal(parseRange('2026-04-10'), null);
  assert.equal(parseRange(''), null);
  assert.equal(parseRange(undefined), null);
});
