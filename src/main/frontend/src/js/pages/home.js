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
 * - Under the chapters runs a route: one leg for each chapter, winding over and under from
 *   stop to stop, and a plane that flies the leg of the chapter that is showing. Going on
 *   by itself is that flight (a CSS animation): when the plane has reached the next stop,
 *   the next chapter shows. So holding it is pausing that animation (`data-playing` off),
 *   and with reduced motion, where the plane does not fly, nothing goes on by itself.
 *   The route is drawn here in the page's own pixels (`legPath`), again whenever the
 *   chapters change width: a plane and a dashed line cannot be stretched like a bar.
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
const SVG = 'http://www.w3.org/2000/svg';
/** How tall a leg of the route is drawn: `.reel__leg` in components/reel.css is as tall */
export const LEG_HEIGHT = 30;
/** A plane seen from above, flying to the right, on a square of 16 */
const PLANE =
  'M15 8c0 .8-.9 1.3-2 1.3h-2.6L7.2 14.5H5.5l1.6-5.2H4.2L2.9 11H1.6l.8-3-.8-3h1.3l1.3 1.7h2.9L5.5 1.5h1.7l3.2 5.2H13c1.1 0 2 .5 2 1.3z';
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

/**
 * How far a leg of the route rises (or dips) from the line its stops are on: more on a
 * wide leg, and never so much that the plane leaves the room the leg has.
 *
 * @param {number} width the leg's width in pixels
 * @returns {number} pixels
 */
export function legRise(width) {
  return Math.min(9.5, Math.max(5, width * 0.085));
}

/**
 * One leg of the route as an SVG path: from the stop at its left to the stop at its right,
 * in one arc over the line the stops are on, or under it.
 *
 * Legs that go over and under by turns meet without a corner: each ends heading the way
 * the next one starts.
 *
 * @param {number} width the leg's width in pixels
 * @param {boolean} over true for the arc above the stops, false for the one below
 * @param {number} [height] the leg's height; the stops are on its middle
 * @returns {string} the path's `d`; empty when there is no width to draw in
 */
export function legPath(width, over, height = LEG_HEIGHT) {
  if (!(width > 0)) return '';
  const round = (value) => Math.round(value * 100) / 100;
  const middle = height / 2;
  // The arc's highest point is halfway to its control point
  const control = middle + (over ? -2 : 2) * legRise(width);
  return `M0 ${round(middle)}Q${round(width / 2)} ${round(control)} ${round(width)} ${round(middle)}`;
}

function drawn(name, attributes = {}) {
  const element = document.createElementNS(SVG, name);
  for (const [key, value] of Object.entries(attributes)) element.setAttribute(key, value);
  return element;
}

/**
 * The leg of the route under one chapter: the way (dashed), the part of it that has been
 * flown, the stop it leaves from, and the plane. The last leg also has the stop the route
 * ends at. Nothing in it has a place yet: `lay` in startReel gives each its coordinates.
 */
function legOf(last) {
  const leg = document.createElement('span');
  leg.className = 'reel__leg';
  leg.setAttribute('aria-hidden', 'true');

  const map = drawn('svg', { class: 'reel__map', focusable: 'false' });
  map.append(
    drawn('path', { class: 'reel__way' }),
    drawn('path', { class: 'reel__flown', pathLength: '1' }),
    drawn('circle', { class: 'reel__stop', r: '2.5' })
  );
  if (last) map.append(drawn('circle', { class: 'reel__stop reel__stop--end', r: '2.5' }));

  const plane = document.createElement('span');
  plane.className = 'reel__plane';
  const shape = drawn('svg', { viewBox: '0 0 16 16', focusable: 'false' });
  shape.append(drawn('path', { d: PLANE }));
  plane.append(shape);

  leg.append(map, plane);
  return leg;
}

/** Turns the name of a part into its button; the tile and the name move into it. */
function toButton(plain, part, last) {
  const tab = document.createElement('button');
  tab.type = 'button';
  tab.className = plain.className;
  tab.dataset.reelTab = '';
  tab.dataset.testid = `home-reel-tab-${part.dataset.part}`;
  tab.append(...plain.childNodes);

  tab.append(legOf(last));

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

  const tabs = parts.map((part, index) =>
    toButton(part.querySelector('[data-reel-tab]'), part, index === parts.length - 1));
  const legs = tabs.map((tab) => tab.querySelector('.reel__leg'));
  const pauseLabel = pause.querySelector('[data-reel-pause-label]');

  // The route in the pixels the chapters have now. The legs are equally wide and go over
  // and under by turns, so two paths are enough: the planes fly them (--reel-over,
  // --reel-under in components/reel.css), the ways and what has been flown are drawn on them
  let laid = 0;
  function lay() {
    const width = legs[0].getBoundingClientRect().width;
    if (!(width > 0) || Math.abs(width - laid) < 0.05) return;
    laid = width;
    const over = legPath(width, true);
    const under = legPath(width, false);
    reel.style.setProperty('--reel-over', `path("${over}")`);
    reel.style.setProperty('--reel-under', `path("${under}")`);
    for (const [index, leg] of legs.entries()) {
      const way = index % 2 === 0 ? over : under;
      leg.querySelector('.reel__way').setAttribute('d', way);
      leg.querySelector('.reel__flown').setAttribute('d', way);
      for (const stop of leg.querySelectorAll('.reel__stop')) {
        stop.setAttribute('cx', stop.classList.contains('reel__stop--end') ? String(Math.round(width * 100) / 100) : '0');
        stop.setAttribute('cy', String(LEG_HEIGHT / 2));
      }
    }
  }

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

  // The plane has flown its leg, to the stop where the next one starts: on to the next
  list.addEventListener('animationend', (event) => {
    if (event.animationName === 'reel-fly') show(chapterAfter(current, parts.length));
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
  // (after data-ready: that is when the chapters get the widths they keep)
  lay();
  if ('ResizeObserver' in window) new ResizeObserver(lay).observe(list);
  else window.addEventListener('resize', lay);
  if (document.hidden) holds.add('hidden');
  sync();
  show(0);
}

export function setupHomePage() {
  if (document.documentElement.dataset.page !== 'home') return;
  const reel = document.querySelector('[data-reel]');
  if (reel) startReel(reel);
}
