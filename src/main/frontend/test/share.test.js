import assert from 'node:assert/strict';
import { test } from 'node:test';

import { inSharedTrip } from '../src/js/lib/share-core.js';

const PAGE = 'https://planpin.example/trips/3f0c2f4e-2f5b-4d0e-9a53-0d6a1b1f6c11/expenses';

test('inSharedTrip: the addresses of a trip, pages and API alike', () => {
  assert.equal(inSharedTrip('/trips/3f0c2f4e-2f5b-4d0e-9a53-0d6a1b1f6c11/members/leave', PAGE), true);
  assert.equal(inSharedTrip('/api/trips/3f0c2f4e-2f5b-4d0e-9a53-0d6a1b1f6c11/chat', PAGE), true);
  assert.equal(inSharedTrip(`${PAGE}/create`, PAGE), true);
});

test('inSharedTrip: nothing else on this site, and no other site', () => {
  assert.equal(inSharedTrip('/logout', PAGE), false);
  assert.equal(inSharedTrip('/tripsters', PAGE), false);
  assert.equal(inSharedTrip('https://elsewhere.example/trips/1/expenses', PAGE), false);
});

test('inSharedTrip: an address that cannot be read is not one', () => {
  assert.equal(inSharedTrip('http://[', PAGE), false);
});
