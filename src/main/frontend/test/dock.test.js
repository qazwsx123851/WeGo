import assert from 'node:assert/strict';
import { test } from 'node:test';

import { hasUnsavedInput, isDocked } from '../src/js/lib/dock.js';

const sheet = (marked) => ({ hasAttribute: (name) => marked && name === 'data-dock' });
const form = (...fields) => ({
  querySelectorAll: (selector) => {
    assert.equal(selector, 'form input, form textarea, form select');
    return fields;
  },
});
const text = (value, defaultValue = '') => ({ type: 'text', value, defaultValue });
const option = (selected, defaultSelected = false) => ({ selected, defaultSelected });

test('a marked sheet is docked on a wide window, and only there', () => {
  assert.equal(isDocked(sheet(true), { matches: true }), true);
  assert.equal(isDocked(sheet(true), { matches: false }), false);
});

test('a sheet that is not marked is never docked', () => {
  assert.equal(isDocked(sheet(false), { matches: true }), false);
});

test('a form as the page gave it holds nothing unsaved', () => {
  assert.equal(hasUnsavedInput(form()), false);
  assert.equal(
    hasUnsavedInput(
      form(
        text('淺草寺', '淺草寺'),
        { type: 'textarea', value: '', defaultValue: '' },
        { type: 'checkbox', checked: true, defaultChecked: true },
        { type: 'radio', checked: false, defaultChecked: false },
        { type: 'file', files: [] },
        { type: 'select-one', selectedIndex: 1, options: [option(false), option(true, true)] },
        { type: 'select-multiple', options: [option(true, true), option(false)] }
      )
    ),
    false
  );
});

test('typed text, a changed choice or an attached file is unsaved input', () => {
  assert.equal(hasUnsavedInput(form(text('淺草寺 雷門', '淺草寺'))), true);
  assert.equal(hasUnsavedInput(form({ type: 'textarea', value: '記得帶傘', defaultValue: '' })), true);
  assert.equal(hasUnsavedInput(form({ type: 'checkbox', checked: true, defaultChecked: false })), true);
  assert.equal(hasUnsavedInput(form({ type: 'radio', checked: false, defaultChecked: true })), true);
  assert.equal(hasUnsavedInput(form({ type: 'file', files: [{}] })), true);
  assert.equal(hasUnsavedInput(form({ type: 'select-multiple', options: [option(true, true), option(true)] })), true);
});

test('a select without a chosen default starts at its first option', () => {
  const untouched = { type: 'select-one', selectedIndex: 0, options: [option(true), option(false)] };
  const changed = { type: 'select-one', selectedIndex: 1, options: [option(false), option(true)] };
  assert.equal(hasUnsavedInput(form(untouched)), false);
  assert.equal(hasUnsavedInput(form(changed)), true);
});

test('hidden and disabled fields do not count', () => {
  assert.equal(hasUnsavedInput(form({ type: 'hidden', value: 'b', defaultValue: 'a' })), false);
  assert.equal(hasUnsavedInput(form({ ...text('改過', ''), disabled: true })), false);
});

test('one changed field among unchanged ones is enough', () => {
  assert.equal(hasUnsavedInput(form(text('a', 'a'), text('b', 'b'), text('c!', 'c'))), true);
});
