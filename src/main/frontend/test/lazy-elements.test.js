import assert from 'node:assert/strict';
import { test } from 'node:test';

import { LAZY_ELEMENTS, addressOf, filesNeeded, onceLoader } from '../src/js/lib/lazy-elements.js';

/** A stand-in for a document: which selectors match is all these functions ask. */
function page({ undefinedTags = [], metas = {} } = {}) {
  return {
    querySelector(selector) {
      const tag = /^([a-z-]+):not\(:defined\)$/.exec(selector)?.[1];
      if (tag) return undefinedTags.includes(tag) ? {} : null;
      const name = /meta\[name="([^"]+)"\]/.exec(selector)?.[1];
      return name && name in metas ? { getAttribute: () => metas[name] } : null;
    },
  };
}

test('the two heavy elements each have a file', () => {
  assert.deepEqual(LAZY_ELEMENTS, { 'wego-sortable': 'sortable', 'wego-date-range': 'date-range' });
});

test('a page without the elements needs no file', () => {
  assert.deepEqual(filesNeeded(page()), []);
});

test('a page needs the file of each element it shows that is not defined yet', () => {
  assert.deepEqual(filesNeeded(page({ undefinedTags: ['wego-date-range'] })), ['date-range']);
  assert.deepEqual(filesNeeded(page({ undefinedTags: ['wego-sortable', 'wego-date-range'] })), ['sortable', 'date-range']);
});

test('the address is the one the layout wrote; a page that names none has none', () => {
  const root = page({ metas: { 'wego-module-sortable': '/js/dist/sortable-abc123.js' } });
  assert.equal(addressOf('sortable', root), '/js/dist/sortable-abc123.js');
  assert.equal(addressOf('date-range', root), null);
});

test('a file is fetched once, however often it is asked for', async () => {
  const fetched = [];
  const fetchOnce = onceLoader(async (address) => fetched.push(address), (file) => `/js/${file}.js`);

  assert.deepEqual(await Promise.all([fetchOnce('sortable'), fetchOnce('sortable'), fetchOnce('date-range')]), [true, true, true]);
  assert.equal(await fetchOnce('sortable'), true);
  assert.deepEqual(fetched, ['/js/sortable.js', '/js/date-range.js']);
});

test('a file that failed is not loaded, and is asked for again next time at a new address', async () => {
  let online = false;
  const fetched = [];
  const fetchOnce = onceLoader(
    async (address) => {
      fetched.push(address);
      if (!online) throw new Error('offline');
    },
    (file) => `/js/${file}.js`,
  );

  assert.equal(await fetchOnce('sortable'), false);
  assert.equal(await fetchOnce('sortable'), false);
  online = true;
  assert.equal(await fetchOnce('sortable'), true);
  assert.equal(await fetchOnce('sortable'), true);
  // A browser answers a second import of the same address with the first failure
  assert.deepEqual(fetched, ['/js/sortable.js', '/js/sortable.js?retry=1', '/js/sortable.js?retry=2']);
});

test('another attempt keeps a query the address already has', async () => {
  const fetched = [];
  const fetchOnce = onceLoader(
    async (address) => {
      fetched.push(address);
      if (fetched.length === 1) throw new Error('offline');
    },
    () => '/js/sortable.js?v=3',
  );

  await fetchOnce('sortable');
  await fetchOnce('sortable');
  assert.deepEqual(fetched, ['/js/sortable.js?v=3', '/js/sortable.js?v=3&retry=1']);
});

test('a file the page does not name is not fetched and does not throw', async () => {
  const fetched = [];
  const fetchOnce = onceLoader(async (address) => fetched.push(address), () => null);

  assert.equal(await fetchOnce('sortable'), false);
  assert.deepEqual(fetched, []);
});

test('a loader that throws at once counts as a failure, not as an exception', async () => {
  const fetchOnce = onceLoader(() => {
    throw new Error('blocked');
  }, (file) => `/js/${file}.js`);

  assert.equal(await fetchOnce('sortable'), false);
});
