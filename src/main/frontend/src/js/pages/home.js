/**
 * The landing page (<html data-page="home">; templates/index.html): the film of what a trip
 * holds.
 *
 * The server writes the five parts as a list (name and sentence) and, above it, a scene for
 * each (templates/fragments/reel.html), not shown. Here the list becomes the film's
 * chapters: each name is a button, one scene shows at a time, and the film goes on to the
 * next by itself.
 *
 * - How a scene moves is all in components/reel.css: showing a scene is giving it
 *   `data-on`. Each scene plays once and stops on its last picture.
 * - Going on by itself is the line under the chapter filling up (a CSS animation): when it
 *   is full, the next chapter shows. So holding it is pausing that animation
 *   (`data-playing` off), and with reduced motion, where the line does not animate,
 *   nothing goes on by itself.
 * - It holds while a control in it has the keyboard's focus or the pointer is over the
 *   chapters, while the page is in the background, and while the film is off screen (a
 *   scene that played to nobody starts over when someone can see it). The pause button
 *   holds it until it is pressed again.
 *
 * The scenes are decoration (aria-hidden); a screen reader has the list: five buttons,
 * each followed by its sentence.
 */
import { onReducedMotionChange, prefersReducedMotion } from '../lib/reduced-motion.js';

/** How long a scene shows (the scenes themselves are over within five seconds) */
const SCENE_MS = 7500;
/** How long the scene that leaves takes (reel-out in components/reel.css) */
const LEAVE_MS = 240;

/**
 * The chapter after `index`, round and round.
 *
 * @param {number} index the chapter showing now
 * @param {number} count how many chapters there are
 * @returns {number}
 */
export function chapterAfter(index, count) {
  return count > 0 ? (index + 1) % count : 0;
}

/** Turns the name of a part into its button; the tile and the name move into it. */
function toButton(plain, part) {
  const tab = document.createElement('button');
  tab.type = 'button';
  tab.className = plain.className;
  tab.dataset.reelTab = '';
  tab.dataset.testid = `home-reel-tab-${part.dataset.part}`;
  tab.append(...plain.childNodes);

  const track = document.createElement('span');
  track.className = 'reel__track';
  track.setAttribute('aria-hidden', 'true');
  const fill = document.createElement('span');
  fill.className = 'reel__fill';
  track.append(fill);
  tab.append(track);

  plain.replaceWith(tab);
  return tab;
}

function startReel(reel) {
  const stage = reel.querySelector('[data-reel-stage]');
  const list = reel.querySelector('[data-reel-parts]');
  const pause = reel.querySelector('[data-reel-pause]');
  if (!stage || !list || !pause || reel.hasAttribute('data-ready')) return;

  const parts = [...list.querySelectorAll('[data-part]')];
  const scenes = parts.map((part) => stage.querySelector(`[data-scene="${part.dataset.part}"]`));
  if (parts.length === 0 || scenes.some((scene) => !scene)) return;

  const tabs = parts.map((part) => toButton(part.querySelector('[data-reel-tab]'), part));
  const pauseLabel = pause.querySelector('[data-reel-pause-label]');

  let current = -1;
  let leaving = 0;
  let stopped = false; // by the pause button
  const holds = new Set(); // 'focus', 'pointer', 'hidden', 'away'

  function sync() {
    const still = prefersReducedMotion();
    reel.toggleAttribute('data-playing', !stopped && holds.size === 0 && !still);
    // With reduced motion nothing goes on by itself, so there is nothing to stop
    pause.hidden = still;
    pause.dataset.state = stopped ? 'paused' : 'playing';
    pauseLabel.textContent = stopped ? '繼續自動播放' : '暫停自動播放';
  }

  function hold(reason, on) {
    const back = !on && holds.has(reason);
    if (on) holds.add(reason);
    else holds.delete(reason);
    sync();
    // Back on screen, or back in front: the scene played to nobody, so it starts over
    if (back && (reason === 'away' || reason === 'hidden') && current >= 0) show(current);
  }

  function show(index) {
    const from = scenes[current];
    const to = scenes[index];

    for (const scene of scenes) scene.removeAttribute('data-out');
    clearTimeout(leaving);
    if (from && from !== to) {
      from.removeAttribute('data-on');
      from.setAttribute('data-out', '');
      leaving = setTimeout(() => from.removeAttribute('data-out'), LEAVE_MS);
    }

    // Off and on again: the scene, and the line under its chapter, start from the beginning
    // (also when the chapter that is showing is chosen again)
    to.removeAttribute('data-on');
    for (const [i, tab] of tabs.entries()) {
      tab.removeAttribute('aria-current');
      parts[i].removeAttribute('data-on');
    }
    // (nothing to start over the first time: the first chapter is already drawn as the one
    // showing, and must not blink off and on)
    if (current >= 0) void to.getBoundingClientRect();
    to.setAttribute('data-on', '');
    tabs[index].setAttribute('aria-current', 'true');
    parts[index].setAttribute('data-on', '');

    current = index;
    reel.dataset.scene = parts[index].dataset.part;
    // A light passes over the screen at every change; the two values are the same
    // animation under two names, so that it runs again each time (components/reel.css)
    stage.dataset.cut = stage.dataset.cut === 'a' ? 'b' : 'a';
  }

  for (const [index, tab] of tabs.entries()) {
    tab.addEventListener('click', () => show(index));
  }

  // The line under the chapter is full: on to the next
  list.addEventListener('animationend', (event) => {
    if (event.animationName === 'reel-fill') show(chapterAfter(current, parts.length));
  });

  pause.addEventListener('click', () => {
    stopped = !stopped;
    sync();
  });

  // Someone at the controls is choosing: do not change the scene under them
  reel.addEventListener('focusin', (event) => {
    if (event.target instanceof Element && event.target.matches(':focus-visible')) hold('focus', true);
  });
  reel.addEventListener('focusout', (event) => {
    if (!(event.relatedTarget instanceof Node) || !reel.contains(event.relatedTarget)) hold('focus', false);
  });
  list.addEventListener('pointerenter', (event) => {
    if (event.pointerType === 'mouse') hold('pointer', true);
  });
  list.addEventListener('pointerleave', () => hold('pointer', false));

  document.addEventListener('visibilitychange', () => hold('hidden', document.hidden));
  if ('IntersectionObserver' in window) {
    new IntersectionObserver(
      (entries) => hold('away', !entries[entries.length - 1].isIntersecting),
      { threshold: 0.25 }
    ).observe(stage);
  }
  onReducedMotionChange(sync);

  reel.style.setProperty('--reel-ms', `${SCENE_MS}ms`);
  reel.setAttribute('data-ready', '');
  if (document.hidden) holds.add('hidden');
  sync();
  show(0);
}

export function setupHomePage() {
  if (document.documentElement.dataset.page !== 'home') return;
  const reel = document.querySelector('[data-reel]');
  if (reel) startReel(reel);
}
