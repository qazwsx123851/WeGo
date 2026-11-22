import assert from 'node:assert/strict';
import { test } from 'node:test';

// The module's other imports touch the page; only the copying itself is tested here
import { copyText } from '../src/js/lib/copy.js';

test('copyText: writes the text and says it was copied', async () => {
  const written = [];
  const clipboard = { writeText: async (text) => void written.push(text) };

  assert.equal(await copyText('https://wego.example/invite/tok', clipboard), true);
  assert.deepEqual(written, ['https://wego.example/invite/tok']);
});

test('copyText: a browser that refuses is not an error, the answer is no', async () => {
  const clipboard = { writeText: async () => { throw new DOMException('denied', 'NotAllowedError'); } };

  assert.equal(await copyText('text', clipboard), false);
});

test('copyText: no clipboard at all (an old browser, a page not served over https)', async () => {
  assert.equal(await copyText('text', undefined), false);
  assert.equal(await copyText('text', {}), false);
});
