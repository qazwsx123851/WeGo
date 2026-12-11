import { test } from 'node:test';
import assert from 'node:assert/strict';
import { choiceOf, isDark } from '../src/js/lib/theme.js';

test('nothing stored, or anything unexpected, means light: the default', () => {
  for (const stored of [null, undefined, '', 'auto', 'DARK', 'light']) {
    assert.equal(choiceOf(stored), 'light', String(stored));
  }
});

test('a stored dark or "as the device" is the choice', () => {
  assert.equal(choiceOf('dark'), 'dark');
  assert.equal(choiceOf('system'), 'system');
});

test('light and dark do not ask the device', () => {
  assert.equal(isDark('dark', false), true);
  assert.equal(isDark('light', true), false);
  assert.equal(isDark('light', false), false);
});

test('"as the device" follows the device', () => {
  assert.equal(isDark('system', true), true);
  assert.equal(isDark('system', false), false);
});
