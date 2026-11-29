import assert from 'node:assert/strict';
import { test } from 'node:test';

import { eventJson, takeEvents } from '../src/js/lib/sse.js';

test('complete events are taken, in order, with their names', () => {
  const { events, rest } = takeEvents('event: delta\ndata: {"text":"你"}\n\nevent: done\ndata: {}\n\n');
  assert.deepEqual(events, [
    { event: 'delta', data: '{"text":"你"}' },
    { event: 'done', data: '{}' },
  ]);
  assert.equal(rest, '');
});

test('an event that is still arriving is kept for the next piece', () => {
  const first = takeEvents('event: delta\ndata: {"text":"A"}\n\nevent: del');
  assert.deepEqual(first.events, [{ event: 'delta', data: '{"text":"A"}' }]);
  assert.equal(first.rest, 'event: del');

  const second = takeEvents(`${first.rest}ta\ndata: {"text":"B"}\n\n`);
  assert.deepEqual(second.events, [{ event: 'delta', data: '{"text":"B"}' }]);
  assert.equal(second.rest, '');
});

test('a piece may end anywhere, even inside a line ending', () => {
  const whole = 'event: delta\r\ndata: one\r\n\r\nevent: delta\r\ndata: two\r\n\r\n';
  for (let cut = 0; cut <= whole.length; cut += 1) {
    const first = takeEvents(whole.slice(0, cut));
    const second = takeEvents(first.rest + whole.slice(cut));
    assert.deepEqual(
      [...first.events, ...second.events].map((event) => event.data),
      ['one', 'two'],
      `cut at ${cut}`,
    );
    assert.equal(second.rest, '', `cut at ${cut}`);
  }
});

test('an event without a name is a message', () => {
  assert.deepEqual(takeEvents('data: hello\n\n').events, [{ event: 'message', data: 'hello' }]);
});

test('several data lines are one value, joined by new lines', () => {
  assert.deepEqual(takeEvents('data: first\ndata: second\ndata:\n\n').events, [{ event: 'message', data: 'first\nsecond\n' }]);
});

test('only one space after the colon belongs to the format', () => {
  assert.deepEqual(takeEvents('data:  two spaces\n\ndata:none\n\n').events.map((event) => event.data), [' two spaces', 'none']);
});

test('a comment is a heartbeat: nothing is delivered', () => {
  const { events, rest } = takeEvents(': keep-alive\n\n:\n\nevent: delta\ndata: x\n\n');
  assert.deepEqual(events, [{ event: 'delta', data: 'x' }]);
  assert.equal(rest, '');
});

test('a name without data is not delivered; unknown fields are ignored', () => {
  assert.deepEqual(takeEvents('event: ping\n\nid: 7\nretry: 100\ndata: x\n\n').events, [{ event: 'message', data: 'x' }]);
});

test('a line with a colon in its value keeps the rest of the line', () => {
  assert.deepEqual(takeEvents('data: {"a":"b: c"}\n\n').events, [{ event: 'message', data: '{"a":"b: c"}' }]);
});

test('the data of an event is read as JSON; anything else is null', () => {
  assert.deepEqual(eventJson({ data: '{"text":"好"}' }), { text: '好' });
  assert.equal(eventJson({ data: 'not json' }), null);
  assert.equal(eventJson({ data: '' }), null);
});
