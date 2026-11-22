/**
 * Unit tests for what the expense form says about sharing (pages/expenses.js). Run with
 * `npm test`.
 */
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { sharing } from '../src/js/pages/expenses.js';

const base = { method: 'EQUAL', amount: 4500, currency: 'JPY', people: 3, ticked: 3, percent: 0, shared: 0 };

test('everyone, equally: says what each person pays', () => {
  assert.deepEqual(sharing(base), { word: '全員均分', note: '每人 ¥1,500。', off: false });
});

test('an amount that does not divide evenly is marked as approximate', () => {
  assert.deepEqual(sharing({ ...base, amount: 1000 }), { word: '全員均分', note: '每人約 ¥333。', off: false });
});

test('a currency with decimals divides to the cent', () => {
  assert.deepEqual(sharing({ ...base, amount: 10, currency: 'USD', ticked: 4, people: 4 }), {
    word: '全員均分',
    note: '每人 $2.50。',
    off: false,
  });
});

test('some of the people: says how many', () => {
  assert.deepEqual(sharing({ ...base, ticked: 2 }), { word: '2 人均分', note: '每人 ¥2,250。', off: false });
});

test('one person carries the whole amount', () => {
  assert.deepEqual(sharing({ ...base, ticked: 1 }), { word: '1 人均分', note: '一個人負擔 ¥4,500。', off: false });
});

test('nobody ticked cannot be saved', () => {
  assert.deepEqual(sharing({ ...base, ticked: 0 }), { word: '還沒選人', note: '至少選一個人來分攤。', off: true });
});

test('without an amount there is nothing to work out yet', () => {
  assert.deepEqual(sharing({ ...base, amount: 0 }), { word: '全員均分', note: '', off: false });
});

test('percentages that add up to 100', () => {
  assert.deepEqual(sharing({ ...base, method: 'PERCENTAGE', percent: 100 }), {
    word: '依百分比',
    note: '加起來剛好 100%。',
    off: false,
  });
});

test('percentages short of 100 say how much is missing', () => {
  assert.deepEqual(sharing({ ...base, method: 'PERCENTAGE', percent: 66.67 }), {
    word: '依百分比',
    note: '現在加起來 66.67%，還差 33.33%。',
    off: true,
  });
});

test('percentages over 100 say how much is too much', () => {
  assert.deepEqual(sharing({ ...base, method: 'PERCENTAGE', percent: 120 }), {
    word: '依百分比',
    note: '現在加起來 120%，多了 20%。',
    off: true,
  });
});

test('amounts that add up to the expense', () => {
  assert.deepEqual(sharing({ ...base, method: 'CUSTOM', shared: 4500 }), {
    word: '各自金額',
    note: '加起來剛好 ¥4,500。',
    off: false,
  });
});

test('amounts short of the expense say how much is left', () => {
  assert.deepEqual(sharing({ ...base, method: 'CUSTOM', shared: 4000 }), {
    word: '各自金額',
    note: '已經分了 ¥4,000，還差 ¥500。',
    off: true,
  });
});

test('amounts over the expense say how much is too much', () => {
  assert.deepEqual(sharing({ ...base, method: 'CUSTOM', shared: 5000 }), {
    word: '各自金額',
    note: '已經分了 ¥5,000，多了 ¥500。',
    off: true,
  });
});
