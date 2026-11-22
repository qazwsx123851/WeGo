import { test } from 'node:test';
import assert from 'node:assert/strict';
import { choiceOf, isDark } from '../src/js/lib/theme.js';

test('nothing stored, or anything unexpected, means "as the device"', () => {
  for (const stored of [null, undefined, '', 'auto', 'DARK']) {
    assert.equal(choiceOf(stored), 'system', String(stored));
  }
});

test('a stored light or dark is the choice', () => {
  assert.equal(choiceOf('light'), 'light');
  assert.equal(choiceOf('dark'), 'dark');
});

test('a choice of light or dark wins over the device', () => {
  assert.equal(isDark('dark', false), true);
  assert.equal(isDark('light', true), false);
});

test('"as the device" follows the device', () => {
  assert.equal(isDark('system', true), true);
  assert.equal(isDark('system', false), false);
});
