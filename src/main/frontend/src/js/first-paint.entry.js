/**
 * What has to happen before a page is first drawn. Built into static/js/dist/first-paint.js
 * as a classic script and loaded from fragments/head.html WITHOUT `defer` or `type="module"`:
 * it is the one script that holds up the page, so it stays small and nothing else goes here.
 *
 * 1. The theme. The choice made on 「我的」 is in this browser's storage (lib/theme.js);
 *    putting `dark` on <html> now, before the stylesheet is applied to anything, is what
 *    keeps a dark page from flashing light first. This used to be an inline script; it is
 *    a file so that the Content-Security-Policy can refuse every inline script.
 * 2. Page transitions (page-transition.entry.js): `pagereveal` fires at the first frame,
 *    before a module or a deferred script has run.
 * 3. `js` on <html>: script runs here. The landing page's film is laid out by this before
 *    anything is drawn (components/reel.css); without it the page shows the list it is
 *    without script, and would jump when the module arrives.
 */
import { isDark, storedChoice } from './lib/theme.js';
import './page-transition.entry.js';

if (isDark(storedChoice(), window.matchMedia('(prefers-color-scheme: dark)').matches)) {
  document.documentElement.classList.add('dark');
}

document.documentElement.classList.add('js');
