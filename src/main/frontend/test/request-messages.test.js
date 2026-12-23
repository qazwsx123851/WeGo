/**
 * Unit tests for lib/request-messages.js. Run with `npm test`.
 */
import test from 'node:test';
import assert from 'node:assert/strict';

import { NETWORK_ERROR, messageForStatus } from '../src/js/lib/request-messages.js';

test('messageForStatus: the statuses a reader can do something about have their own words', () => {
  assert.match(messageForStatus(401), /登入已過期/);
  assert.match(messageForStatus(403), /沒有權限/);
  assert.match(messageForStatus(404), /找不到這筆資料/);
});

test('messageForStatus: any 5xx is the server\'s fault; anything else did not finish', () => {
  assert.equal(messageForStatus(500), messageForStatus(503));
  assert.match(messageForStatus(502), /伺服器發生錯誤/);
  assert.match(messageForStatus(409), /操作沒有完成/);
  assert.match(messageForStatus(422), /操作沒有完成/);
});

test('no answer at all is said as a connection problem', () => {
  assert.match(NETWORK_ERROR, /網路連線有問題/);
});
