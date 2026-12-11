/**
 * Light, dark, or as the device: the choice on 「我的」 (templates/profile/index.html).
 *
 * The choice is not offered for now (2026-12-10: its section in the template is inside a
 * comment), so every browser that never chose is light. This module is unchanged: a
 * choice a browser stored earlier is still followed, and `setupTheme` finds no control.
 *
 * Light is the default: a browser that has chosen nothing shows the light theme, whatever
 * the device asks for. The choice is kept in this browser's localStorage under `theme`
 * ('dark' or 'system'; nothing stored means light, and so does a stored 'light').
 * first-paint.entry.js reads the same key before the first paint, so a page never shows
 * the other theme first. The theme itself is the class `dark` on <html> (tokens.css).
 */
const KEY = 'theme';
const CONTROL = 'theme-choice';

/**
 * What a stored value means.
 *
 * @param {string|null|undefined} stored the value under `theme`
 * @returns {'system'|'light'|'dark'} 'light' for nothing and for anything unexpected
 */
export function choiceOf(stored) {
  return stored === 'dark' || stored === 'system' ? stored : 'light';
}

/**
 * Whether a choice shows the dark theme.
 *
 * @param {string} choice 'system', 'light' or 'dark'
 * @param {boolean} deviceIsDark the device asks for dark
 * @returns {boolean}
 */
export function isDark(choice, deviceIsDark) {
  return choice === 'dark' || (choice === 'system' && deviceIsDark);
}

/**
 * The choice this browser has kept.
 *
 * @returns {'system'|'light'|'dark'} 'light' also when storage cannot be read
 */
export function storedChoice() {
  try {
    return choiceOf(window.localStorage.getItem(KEY));
  } catch {
    // Storage is blocked: the page is light
    return 'light';
  }
}

/**
 * Show a theme: the class on <html>, and the colour a phone's browser gives its own bars
 * (the one <meta name="theme-color"> in fragments/head.html, which carries both values).
 *
 * @param {boolean} dark show the dark theme
 */
export function applyTheme(dark) {
  document.documentElement.classList.toggle('dark', dark);
  const bars = document.querySelector('meta[name="theme-color"]');
  const colour = bars?.getAttribute(dark ? 'data-dark' : 'data-light');
  if (colour) bars.setAttribute('content', colour);
}

function keep(choice) {
  try {
    // The default is not stored: a browser that never chose and one that chose light are the same
    if (choice === 'light') window.localStorage.removeItem(KEY);
    else window.localStorage.setItem(KEY, choice);
  } catch {
    // The choice holds for this page only
  }
}

export function setupTheme() {
  const device = window.matchMedia('(prefers-color-scheme: dark)');
  let choice = storedChoice();
  const paint = () => applyTheme(isDark(choice, device.matches));

  // The control is rendered as light; show what this browser has kept. It is
  // rendered again when the page's content is replaced (after the name is saved).
  const show = () => document.getElementById(CONTROL)?.select?.(choice, { animate: false });

  document.addEventListener('wego-segmented:change', (event) => {
    if (event.target.id !== CONTROL) return;
    choice = choiceOf(event.detail.value);
    keep(choice);
    paint();
  });
  // The device changes its mind (sunset, a system setting) while the page is open
  device.addEventListener('change', () => {
    if (choice === 'system') paint();
  });
  document.addEventListener('htmx:after:swap', show);
  show();
}
