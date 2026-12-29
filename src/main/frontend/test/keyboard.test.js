import { test } from 'node:test';
import assert from 'node:assert/strict';
import { WAIT_MS, fitOf, keyboardState, typesOnScreen } from '../src/js/lib/keyboard.js';

// An iPhone in Chrome: a window 672px tall, of which a keyboard leaves 339px
const FULL = { windowHeight: 672, windowWidth: 393, top: 0, height: 672, scale: 1 };
const UP = { ...FULL, top: 333, height: 339 };
const CLOSED = { open: false, top: 0, bottom: 0, height: 0 };

test('a window seen whole has no keyboard; neither has one a toolbar made shorter', () => {
  assert.deepEqual(fitOf(FULL), CLOSED);
  assert.deepEqual(fitOf({ ...FULL, height: 590 }), CLOSED);
});

test('a keyboard: the part that can be seen, from the window\'s edges', () => {
  assert.deepEqual(fitOf(UP), { open: true, top: 333, bottom: 0, height: 339 });
  // The window was moved only as far as the field needed
  assert.deepEqual(fitOf({ ...UP, top: 270 }), { open: true, top: 270, bottom: 63, height: 339 });
  // Fractions: never taller than what can be seen
  assert.deepEqual(fitOf({ ...UP, top: 332.6, height: 339.67 }), { open: true, top: 333, bottom: 0, height: 339 });
});

test('a page zoomed with two fingers shows less of the window for another reason', () => {
  assert.deepEqual(fitOf({ ...FULL, height: 336, scale: 2 }), CLOSED);
});

test('a phone\'s first keyboard is estimated, and measured when it is there', () => {
  const state = keyboardState();
  // 45% of 672
  assert.deepEqual(state.coming(FULL, 0), { open: true, top: 0, bottom: 302, height: 370 });
  assert.equal(state.measured(FULL, 50), null);
  assert.deepEqual(state.measured({ ...FULL, height: 339 }, 400, true), { open: true, top: 0, bottom: 333, height: 339 });
  assert.deepEqual(state.known, { covered: 333, width: 393 });
  // The next time it is known
  state.going(1000);
  state.measured(FULL, 1400);
  assert.deepEqual(state.coming(FULL, 5000), { open: true, top: 0, bottom: 333, height: 339 });
});

test('where nothing says how tall the first keyboard will be, the window is waited for', () => {
  const state = keyboardState();
  // A tablet: its keyboard covers a much smaller share
  const tablet = { ...FULL, windowWidth: 820, windowHeight: 1100, height: 1100 };
  assert.equal(state.coming(tablet, 0), null);
  // On the way up the window is moved, not yet shorter: nothing to show
  assert.equal(state.measured({ ...tablet, top: 120 }, 100), null);
  assert.deepEqual(state.measured({ ...tablet, height: 760 }, 400, true), { open: true, top: 0, bottom: 340, height: 760 });
  assert.deepEqual(state.known, { covered: 340, width: 820 });
});

test('a keyboard seen before is shown in the unobscured upper part the moment the field gets the focus', () => {
  const state = keyboardState({ covered: 333, width: 393 });
  // The focus does not move the window, so the keyboard will cover the bottom 333px
  assert.deepEqual(state.coming(FULL, 0), { open: true, top: 0, bottom: 333, height: 339 });
  // The window still says "none" while the keyboard is on its way: the guess stands
  assert.equal(state.measured(FULL, 50), null);
  assert.equal(state.measured({ ...FULL, top: 200 }, 150), null);
  // What arrives is another keyboard (a row of suggestions more): that one holds
  assert.deepEqual(state.measured({ ...FULL, top: 378, height: 294 }, 400, true), { open: true, top: 378, bottom: 0, height: 294 });
  assert.deepEqual(state.known, { covered: 378, width: 393 });
});

test('the guess follows the window\'s height and current offsetTop of the moment', () => {
  const state = keyboardState({ covered: 333, width: 393 });
  // The browser's toolbar is folded away: the window is taller than when the keyboard was seen
  assert.deepEqual(state.coming({ ...FULL, windowHeight: 740, height: 740, top: 70 }, 0), { open: true, top: 70, bottom: 263, height: 407 });
});

test('a keyboard seen at another width says nothing: the device was turned', () => {
  const state = keyboardState({ covered: 333, width: 393 });
  assert.equal(state.coming({ ...FULL, windowWidth: 852, windowHeight: 340, height: 340 }, 0), null);
});

test('a keyboard only this component did not ask for is not remembered', () => {
  const state = keyboardState();
  state.measured(UP, 0);
  assert.equal(state.known, null);
});

test('the focus coming from another field finds the keyboard up: what is measured', () => {
  const state = keyboardState({ covered: 300, bottom: 0, width: 393 });
  assert.deepEqual(state.coming(UP, 0), { open: true, top: 333, bottom: 0, height: 339 });
  // Nothing is expected after that: the window is followed as it is
  assert.deepEqual(state.measured(FULL, 10), CLOSED);
});

test('the focus leaving closes at once; the window catches up', () => {
  const state = keyboardState();
  state.measured(UP, 0, true);
  assert.deepEqual(state.going(1000), CLOSED);
  // Still up for a moment
  assert.equal(state.measured({ ...UP, top: 150 }, 1100), null);
  assert.deepEqual(state.measured(FULL, 1400), CLOSED);
  // And from then on the window is believed again
  assert.deepEqual(state.measured(UP, 1500), { open: true, top: 333, bottom: 0, height: 339 });
});

test('a reading against what is expected holds once the wait is over', () => {
  const state = keyboardState();
  state.measured(UP, 0, true);
  state.going(1000);
  assert.equal(state.measured(UP, 1000 + WAIT_MS - 1), null);
  assert.deepEqual(state.measured(UP, 1000 + WAIT_MS), { open: true, top: 333, bottom: 0, height: 339 });
});

test('no keyboard came (one with keys is attached): the guess is taken back, and not made again', () => {
  const state = keyboardState({ covered: 333, width: 393 });
  assert.ok(state.coming(FULL, 0).open);
  assert.deepEqual(state.settled(FULL), CLOSED);
  assert.deepEqual(state.known, { covered: 0, width: 393 });
  assert.equal(state.coming(FULL, 5000), null);
  // Nor on the next page, which only knows what was kept
  assert.equal(keyboardState(state.known).coming(FULL, 0), null);
  // The one with keys is gone again: the keyboard on the screen is seen, and expected from then on
  assert.deepEqual(state.measured({ ...FULL, height: 339 }, 5400, true), { open: true, top: 0, bottom: 333, height: 339 });
  assert.deepEqual(state.known, { covered: 333, width: 393 });
});

test('the wait ending with the keyboard up changes nothing', () => {
  const state = keyboardState({ covered: 333, width: 393 });
  state.coming(FULL, 0);
  state.measured(UP, 400, true);
  assert.deepEqual(state.settled(UP), { open: true, top: 333, bottom: 0, height: 339 });
  assert.deepEqual(state.known, { covered: 333, width: 393 });
});

test('typing brings up a keyboard where the main way in is a finger', () => {
  const device = (matches) => ({ matchMedia: (query) => ({ matches: matches && query === '(hover: none) and (pointer: coarse)' }) });
  assert.equal(typesOnScreen(device(true)), true);
  assert.equal(typesOnScreen(device(false)), false);
  assert.equal(typesOnScreen({}), false);
});
