/**
 * Light, dark, or as the device: the choice on 「我的」 (templates/profile/index.html).
 *
 * The choice is kept in this browser's localStorage under `theme` ('light' or 'dark';
 * nothing stored means "as the device"). first-paint.entry.js reads the same key before
 * the first paint, so a page never shows the other theme first. The theme itself is the
 * class `dark` on <html> (tokens.css).
 */
const KEY = 'theme';
const CONTROL = 'theme-choice';

/**
 * What a stored value means.
 *
 * @param {string|null|undefined} stored the value under `theme`
 * @returns {'system'|'light'|'dark'}
 */
export function choiceOf(stored) {
  return stored === 'light' || stored === 'dark' ? stored : 'system';
}

/**
 * Whether a choice shows the dark theme.
 *
 * @param {string} choice 'system', 'light' or 'dark'
 * @param {boolean} deviceIsDark the device asks for dark
 * @returns {boolean}
 */
export function isDark(choice, deviceIsDark) {
  return choice === 'dark' || (choice !== 'light' && deviceIsDark);
}

/**
 * The choice this browser has kept.
 *
 * @returns {'system'|'light'|'dark'} 'system' also when storage cannot be read
 */
export function storedChoice() {
  try {
    return choiceOf(window.localStorage.getItem(KEY));
  } catch {
    // Storage is blocked: the page follows the device
    return 'system';
  }
}

function keep(choice) {
  try {
    if (choice === 'system') window.localStorage.removeItem(KEY);
    else window.localStorage.setItem(KEY, choice);
  } catch {
    // The choice holds for this page only
  }
}

export function setupTheme() {
  const device = window.matchMedia('(prefers-color-scheme: dark)');
  let choice = storedChoice();
  const paint = () => document.documentElement.classList.toggle('dark', isDark(choice, device.matches));

  // The control is rendered as "as the device"; show what this browser has kept. It is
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
