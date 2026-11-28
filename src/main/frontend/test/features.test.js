import assert from 'node:assert/strict';
import { test } from 'node:test';

import { enabledFeatures, featureOn } from '../src/js/lib/features.js';

const page = (content) => ({
  querySelector: (selector) =>
    selector === 'meta[name="wego-features"]' && content !== undefined ? { getAttribute: () => content } : null,
});

test('the features the layout lists are on', () => {
  const root = page('assistant-streaming live-updates offline');
  assert.deepEqual([...enabledFeatures(root)], ['assistant-streaming', 'live-updates', 'offline']);
  assert.equal(featureOn('offline', root), true);
});

test('a feature the layout leaves out is off', () => {
  const root = page('assistant-streaming  live-updates');
  assert.equal(featureOn('offline', root), false);
  assert.equal(featureOn('live-updates', root), true);
});

test('a page without the list, or with an empty one, has no feature', () => {
  assert.equal(featureOn('offline', page(undefined)), false);
  assert.equal(featureOn('offline', page(null)), false);
  assert.equal(enabledFeatures(page('')).size, 0);
});
