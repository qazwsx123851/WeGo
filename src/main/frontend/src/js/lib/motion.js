/**
 * Motion: springs and FLIP (replaces anime.js; see docs/ui-design-guide.md, section 8).
 *
 * Three tools:
 * - `spring()` solves a spring once and returns a CSS `linear()` curve plus its duration,
 *   for transitions and Web Animations that start from rest.
 * - `run()` steps a spring frame by frame. Use it when a gesture ends: it continues from
 *   the position and speed the finger had, and can be stopped at any moment.
 * - `flip()` animates elements from where they were to where a DOM change put them.
 *
 * All three do nothing but jump to the end when the reader asked for reduced motion.
 */
import { prefersReducedMotion } from './reduced-motion.js';

/**
 * Solves a damped spring that moves from 0 to 1.
 *
 * @param {{stiffness?: number, damping?: number, mass?: number}} [config]
 * @returns {{seconds: number, duration: number, easing: string, overshoot: number,
 *            pos: (t: number) => number}}
 *   `duration` in ms, `easing` a CSS `linear()` value, `overshoot` how far past 1 it goes,
 *   `pos(t)` the position after `t` seconds.
 */
export function spring({ stiffness = 380, damping = 22, mass = 1 } = {}) {
  const w0 = Math.sqrt(stiffness / mass);
  // Damping ratio, capped at 1: an over-damped spring is treated as critically damped
  const zeta = Math.min(damping / (2 * Math.sqrt(stiffness * mass)), 1);

  const pos = (t) => {
    if (zeta < 1) {
      const wd = w0 * Math.sqrt(1 - zeta * zeta);
      return 1 - Math.exp(-zeta * w0 * t) * (Math.cos(wd * t) + ((zeta * w0) / wd) * Math.sin(wd * t));
    }
    return 1 - Math.exp(-w0 * t) * (1 + w0 * t);
  };

  // Settled = within 0.2% of the target and staying there
  let lastUnsettled = 0;
  for (let t = 0; t <= 3; t += 1 / 120) {
    if (Math.abs(1 - pos(t)) > 0.002) lastUnsettled = t;
  }
  const seconds = Math.min(Math.max(lastUnsettled + 1 / 60, 0.1), 3);

  const steps = Math.max(16, Math.round(seconds * 60));
  const points = [];
  let peak = 1;
  for (let i = 0; i <= steps; i++) {
    const value = i === steps ? 1 : pos((seconds * i) / steps);
    peak = Math.max(peak, value);
    points.push(+value.toFixed(4));
  }

  return {
    seconds,
    duration: Math.round(seconds * 1000),
    easing: `linear(${points.join(',')})`,
    overshoot: peak - 1,
    pos,
  };
}

/**
 * Runs a spring from `from` to `to`, calling `onUpdate(value)` every frame.
 *
 * @param {object} options
 * @param {number} options.from
 * @param {number} options.to
 * @param {number} [options.velocity] starting speed in units per millisecond (what a
 *        pointer gesture measures); the spring carries it on
 * @param {number} [options.stiffness]
 * @param {number} [options.damping]
 * @param {(value: number) => void} options.onUpdate
 * @param {() => void} [options.onDone] called once when the spring has settled; not called
 *        after `stop()`
 * @param {boolean} [options.reduced] override the reduced-motion setting (tests)
 * @param {{now: () => number, request: (cb: (t: number) => void) => number,
 *          cancel: (id: number) => void}} [options.clock] frame source (tests)
 * @returns {{stop: () => void}}
 */
export function run({
  from,
  to,
  velocity = 0,
  stiffness = 340,
  damping = 32,
  onUpdate,
  onDone,
  reduced = prefersReducedMotion(),
  clock = browserClock(),
}) {
  if (reduced) {
    onUpdate(to);
    onDone?.();
    return { stop() {} };
  }

  let x = from;
  let v = velocity * 1000; // per second from here on
  let last = clock.now();
  let frame = 0;
  let live = true;

  const tick = (now) => {
    if (!live) return;
    // A long gap (tab in the background) must not fling the value: cap the step at two frames
    const dt = Math.min((now - last) / 1000, 0.034);
    last = now;

    // Four sub-steps per frame keep stiff springs stable
    const h = dt / 4;
    for (let i = 0; i < 4; i++) {
      v += (-stiffness * (x - to) - damping * v) * h;
      x += v * h;
    }

    if (Math.abs(v) < 4 && Math.abs(x - to) < 0.4) {
      live = false;
      onUpdate(to);
      onDone?.();
      return;
    }
    onUpdate(x);
    frame = clock.request(tick);
  };
  frame = clock.request(tick);

  return {
    stop() {
      live = false;
      clock.cancel(frame);
    },
  };
}

function browserClock() {
  return {
    now: () => performance.now(),
    request: (callback) => requestAnimationFrame(callback),
    cancel: (id) => cancelAnimationFrame(id),
  };
}

// The two springs the design uses (docs/ui-design-guide.md, section 8)
const BOUNCY = spring({ stiffness: 380, damping: 22 });
const SOFT = spring({ stiffness: 300, damping: 30 });

const supportsLinear =
  typeof CSS !== 'undefined' && CSS.supports('transition-timing-function', 'linear(0, 1)');

/**
 * Curves and durations (ms) for Web Animations. Where the browser has no `linear()`
 * (Safari before 17.2) the springs fall back to the cubic-bezier approximations that
 * tokens.css also uses.
 */
export const ease = {
  standard: 'cubic-bezier(.2,0,0,1)',
  spring: supportsLinear ? BOUNCY.easing : 'cubic-bezier(.34,1.56,.64,1)',
  springMs: supportsLinear ? BOUNCY.duration : 420,
  soft: supportsLinear ? SOFT.easing : 'cubic-bezier(.22,1.15,.36,1)',
  softMs: supportsLinear ? SOFT.duration : 380,
};

/**
 * Gives the CSS spring tokens the real spring curves where the browser can express them.
 * tokens.css holds the cubic-bezier fallback, so this is an upgrade, not a requirement.
 */
export function installSpringTokens(root = document.documentElement) {
  if (!supportsLinear) return;
  root.style.setProperty('--spring', ease.spring);
  root.style.setProperty('--spring-t', `${ease.springMs}ms`);
  root.style.setProperty('--spring-soft', ease.soft);
  root.style.setProperty('--spring-soft-t', `${ease.softMs}ms`);
}

/**
 * `element.animate()` that survives an easing the browser cannot parse: it retries with
 * the standard curve instead of throwing.
 */
export function animate(element, keyframes, options) {
  try {
    return element.animate(keyframes, options);
  } catch {
    return element.animate(keyframes, { ...options, easing: ease.standard });
  }
}

/**
 * FLIP: measures `elements`, runs `mutate` (which moves them in the DOM), then animates
 * each one from its old place to its new one. A flip that is still running on an element
 * is cancelled first, so repeated reorders do not stack.
 *
 * @param {Element[]} elements
 * @param {() => void} mutate
 * @param {{duration?: number, easing?: string, reduced?: boolean}} [options]
 */
export function flip(elements, mutate, { duration, easing, reduced = prefersReducedMotion() } = {}) {
  const first = elements.map((element) => element.getBoundingClientRect());
  mutate();
  if (reduced) return;

  for (const element of elements) {
    for (const animation of element.getAnimations()) {
      if (animation.id === 'flip') animation.cancel();
    }
  }
  elements.forEach((element, i) => {
    const last = element.getBoundingClientRect();
    const dx = first[i].left - last.left;
    const dy = first[i].top - last.top;
    if (!dx && !dy) return;
    animate(
      element,
      [{ transform: `translate(${dx}px,${dy}px)` }, { transform: 'translate(0,0)' }],
      { duration: duration ?? ease.softMs, easing: easing ?? ease.soft }
    ).id = 'flip';
  });
}
