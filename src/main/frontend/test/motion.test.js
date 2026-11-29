/**
 * Unit tests for lib/motion.js. Run with `npm test` (Node's built-in test runner).
 *
 * Only logic that needs no browser is tested here. What a component does in the page
 * (focus, layout, animation) is tested with Playwright on /dev/ui.
 */
import test from 'node:test';
import assert from 'node:assert/strict';

import { spring, run } from '../src/js/lib/motion.js';

/** A frame source the test advances by hand, 60 frames per second. */
function manualClock() {
  let now = 0;
  let nextId = 1;
  const pending = new Map();
  return {
    clock: {
      now: () => now,
      request: (callback) => {
        pending.set(nextId, callback);
        return nextId++;
      },
      cancel: (id) => pending.delete(id),
    },
    /** Runs up to `count` frames; stops early when nothing is scheduled. Returns frames run. */
    frames(count) {
      for (let i = 0; i < count; i++) {
        if (pending.size === 0) return i;
        now += 1000 / 60;
        const callbacks = [...pending.values()];
        pending.clear();
        for (const callback of callbacks) callback(now);
      }
      return count;
    },
    get scheduled() {
      return pending.size;
    },
  };
}

test('spring: starts at 0 and settles at 1', () => {
  const s = spring({ stiffness: 380, damping: 22 });
  assert.equal(s.pos(0), 0);
  assert.ok(Math.abs(1 - s.pos(s.seconds)) < 0.005, `not settled at ${s.seconds}s`);
  assert.ok(Math.abs(1 - s.pos(3)) < 0.0001);
});

test('spring: an under-damped spring overshoots, a critically damped one does not', () => {
  assert.ok(spring({ stiffness: 380, damping: 22 }).overshoot > 0.01);
  // damping = 2 * sqrt(stiffness * mass) is critical damping
  assert.equal(spring({ stiffness: 400, damping: 40 }).overshoot, 0);
});

test('spring: more damping settles sooner and never takes longer than 3 seconds', () => {
  const bouncy = spring({ stiffness: 380, damping: 12 });
  const firm = spring({ stiffness: 380, damping: 30 });
  assert.ok(firm.seconds < bouncy.seconds);
  assert.ok(spring({ stiffness: 20, damping: 0.5 }).seconds <= 3);
});

test('spring: the linear() curve starts at 0, ends at exactly 1 and matches the duration', () => {
  const s = spring();
  assert.match(s.easing, /^linear\(0,.*,1\)$/);
  assert.equal(s.duration, Math.round(s.seconds * 1000));
  const points = s.easing.slice('linear('.length, -1).split(',').map(Number);
  assert.ok(points.length >= 17);
  assert.ok(points.every(Number.isFinite));
});

test('run: converges on the target and reports it exactly, once', () => {
  const { clock, frames } = manualClock();
  const seen = [];
  let done = 0;
  run({ from: 0, to: 300, onUpdate: (x) => seen.push(x), onDone: () => done++, reduced: false, clock });

  const used = frames(600);
  assert.ok(used < 600, 'the spring never settled');
  assert.equal(seen.at(-1), 300);
  assert.equal(done, 1);
  // Nothing left scheduled: a settled spring costs no more frames
  assert.equal(frames(10), 0);
});

test('run: carries the starting velocity on', () => {
  // Thrown away from the target at 2 px/ms: the value must first move further away
  const { clock, frames } = manualClock();
  const seen = [];
  run({ from: 100, to: 0, velocity: 2, onUpdate: (x) => seen.push(x), reduced: false, clock });
  frames(3);
  assert.ok(seen[0] > 100, `expected to keep moving away first, got ${seen[0]}`);
  frames(600);
  assert.equal(seen.at(-1), 0);
});

test('run: stop() halts it where it is, without calling onDone', () => {
  const { clock, frames } = manualClock();
  const seen = [];
  let done = 0;
  const handle = run({ from: 0, to: 300, onUpdate: (x) => seen.push(x), onDone: () => done++, reduced: false, clock });

  frames(5);
  const reached = seen.at(-1);
  assert.ok(reached > 0 && reached < 300);

  handle.stop();
  assert.equal(frames(100), 0, 'frames kept running after stop()');
  assert.equal(seen.at(-1), reached);
  assert.equal(done, 0);
});

test('run: a long pause between frames does not fling the value past the target', () => {
  let now = 0;
  let pending = null;
  const clock = { now: () => now, request: (cb) => ((pending = cb), 1), cancel: () => (pending = null) };
  const seen = [];
  run({ from: 0, to: 100, onUpdate: (x) => seen.push(x), reduced: false, clock });

  now += 5000; // the tab was in the background for five seconds
  pending(now);
  assert.ok(seen[0] >= 0 && seen[0] < 100, `one frame moved it to ${seen[0]}`);
});

test('run: with reduced motion it jumps to the end and schedules nothing', () => {
  const m = manualClock();
  const seen = [];
  let done = 0;
  const handle = run({ from: 0, to: 300, onUpdate: (x) => seen.push(x), onDone: () => done++, reduced: true, clock: m.clock });

  assert.deepEqual(seen, [300]);
  assert.equal(done, 1);
  assert.equal(m.scheduled, 0);
  handle.stop(); // must be safe to call
});
