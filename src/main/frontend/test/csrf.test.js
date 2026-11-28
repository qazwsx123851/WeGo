import assert from 'node:assert/strict';
import { test } from 'node:test';

import { csrfHeaders } from '../src/js/lib/csrf.js';

/** A stand-in for the document: only what csrfHeaders reads. */
function page(metas) {
  return {
    querySelector(selector) {
      const name = /name="([^"]+)"/.exec(selector)?.[1];
      return name in metas ? { getAttribute: () => metas[name] } : null;
    },
  };
}

test('the header carries the page’s token under the name the page gives', () => {
  assert.deepEqual(csrfHeaders(page({ _csrf: 'abc', _csrf_header: 'X-XSRF-TOKEN' })), { 'X-XSRF-TOKEN': 'abc' });
});

test('without a header name the usual one is used', () => {
  assert.deepEqual(csrfHeaders(page({ _csrf: 'abc' })), { 'X-CSRF-TOKEN': 'abc' });
});

test('a page without a token sends no header rather than an empty one', () => {
  assert.deepEqual(csrfHeaders(page({})), {});
  assert.deepEqual(csrfHeaders(page({ _csrf: '', _csrf_header: 'X-XSRF-TOKEN' })), {});
});
