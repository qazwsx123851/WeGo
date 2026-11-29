import assert from 'node:assert/strict';
import { test } from 'node:test';

import { chapterAfter } from '../src/js/pages/home.js';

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
