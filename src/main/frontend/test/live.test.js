import assert from 'node:assert/strict';
import { test } from 'node:test';

import {
  areasOf, concerns, createPending, EVERYTHING, missedSomething, newTabId, noteFor, sentenceFor,
} from '../src/js/lib/live-core.js';

test('a tab is named with 16 characters the server accepts', () => {
  const id = newTabId((bytes) => bytes.fill(171));
  assert.equal(id, 'abababababababab');
  assert.match(newTabId(), /^[0-9a-f]{16}$/);
  assert.notEqual(newTabId(), newTabId());
});

test('a page is concerned by the parts it shows, and by everything', () => {
  const route = areasOf('route  trip');
  assert.deepEqual([...route], ['route', 'trip']);
  assert.equal(concerns(route, 'route'), true);
  assert.equal(concerns(route, 'trip'), true);
  assert.equal(concerns(route, 'todos'), false);
  assert.equal(concerns(route, EVERYTHING), true);
});

test('a page that shows no part of the trip is concerned by nothing', () => {
  assert.equal(areasOf(null).size, 0);
  assert.equal(areasOf('  ').size, 0);
  assert.equal(concerns(areasOf(undefined), EVERYTHING), false);
});

test('something was missed when the position moved without the page hearing of it', () => {
  assert.equal(missedSomething('k3-4', 'k3-5'), true);
  assert.equal(missedSomething('k3-4', 'zz-0'), true, 'the server started again');
  assert.equal(missedSomething('k3-4', 'k3-4'), false);
});

test('without a position on either side nothing can be said to be missed', () => {
  assert.equal(missedSomething('', 'k3-5'), false);
  assert.equal(missedSomething(undefined, 'k3-5'), false);
  assert.equal(missedSomething('k3-4', ''), false);
});

test('changes gather until they are taken, then start again from nothing', () => {
  const pending = createPending();
  assert.equal(pending.empty, true);
  pending.add('route', '阿哲');
  pending.add('route', '阿哲');
  pending.add('trip', '阿哲');
  assert.equal(pending.empty, false);
  assert.deepEqual(pending.take(), { areas: ['route', 'trip'], by: '阿哲' });
  assert.equal(pending.empty, true);
  assert.deepEqual(pending.take(), { areas: [], by: '' });
});

test('a name is given only when one person made all the changes', () => {
  const two = createPending();
  two.add('todos', '阿哲');
  two.add('todos', '美香');
  assert.equal(two.take().by, '');

  const unknown = createPending();
  unknown.add('todos', '阿哲');
  unknown.add('todos', '');
  assert.equal(unknown.take().by, '');
});

test('the reader is told who changed what', () => {
  assert.equal(sentenceFor(['route'], '阿哲'), '阿哲剛改了路線');
  assert.equal(sentenceFor(['expenses', 'todos', 'expenses'], ''), '有人剛改了花費、待辦');
  assert.equal(sentenceFor(['members'], '美香'), '美香剛改了成員');
});

test('when it is not known what changed, the reader is told the page was updated', () => {
  assert.equal(sentenceFor([EVERYTHING], '阿哲'), '這一頁剛更新了');
  assert.equal(sentenceFor(['route', EVERYTHING], ''), '這一頁剛更新了');
  assert.equal(sentenceFor(['something-new'], '阿哲'), '這一頁剛更新了');
  assert.equal(sentenceFor([], ''), '這一頁剛更新了');
});

test('while the update is held back, the reader is told someone changed the page', () => {
  assert.equal(noteFor('阿哲'), '阿哲剛改過這一頁。');
  assert.equal(noteFor(''), '有人剛改過這一頁。');
});
