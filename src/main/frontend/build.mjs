/**
 * Frontend build: CSS (Tailwind) and JS (esbuild) in one command.
 *
 *   npm run build   one production build of both
 *   npm run dev     the same, not minified
 *   npm run watch   rebuild both on change
 *
 * Output goes straight into the Spring static folder, where the app serves it:
 *   src/main/resources/static/css/styles.css
 *   src/main/resources/static/js/dist/app.js       the bundle every page loads
 *   src/main/resources/static/js/dist/sortable.js  <wego-sortable> with SortableJS, and
 *   src/main/resources/static/js/dist/date-range.js  <wego-date-range> with its calendar:
 *                                                  fetched when a page shows the element
 *   src/main/resources/static/js/dist/map.js       the route page's map with Leaflet: fetched
 *                                                  when the map is first on screen
 *   src/main/resources/static/js/dist/dev-ui.js    the demos on /dev/ui, loaded by that page only
 *   src/main/resources/static/js/dist/first-paint.js   a classic script that runs before
 *                                                  the first frame (see its entry file)
 *   src/main/resources/static/js/dist/sw.js        the service worker, and
 *   src/main/resources/static/js/dist/sw-off.js    the one that removes it: served at /sw.js
 *                                                  (ServiceWorkerController), never from here
 *
 * The output is committed, so a build without Node (`./mvnw … -Dskip.frontend=true`) still
 * works. Run `npm run build` before committing a change to templates, scripts or anything
 * under src/; CI fails when the committed files are stale.
 *
 * File names carry no hash: Spring adds a content hash to every `@{/css/…}` and `@{/js/…}`
 * URL (WebConfig, VersionResourceResolver), so a changed file gets a new URL by itself.
 */
import { spawn } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import path from 'node:path';
import * as esbuild from 'esbuild';

const root = path.dirname(fileURLToPath(import.meta.url));
const staticDir = path.resolve(root, '../resources/static');

const watch = process.argv.includes('--watch');
const dev = watch || process.argv.includes('--dev');

// Browser floor of the UI refactor (docs/ui-design-guide.md, appendix)
const TARGET = ['chrome111', 'firefox128', 'safari16.4'];

const jsOptions = {
  // Separate files with no shared chunk (`splitting` stays off: it cuts the shared modules
  // into small files of their own and the first load becomes two rounds of requests).
  // What two entries both import is copied into both, so an entry other than `app` imports
  // only modules without state; the rest it reaches through `WeGo.ui`.
  entryPoints: {
    app: path.join(root, 'src/js/app.entry.js'),
    sortable: path.join(root, 'src/js/sortable.entry.js'),
    'date-range': path.join(root, 'src/js/date-range.entry.js'),
    map: path.join(root, 'src/js/map.entry.js'),
    'dev-ui': path.join(root, 'src/js/dev-ui.entry.js'),
  },
  outdir: path.join(staticDir, 'js/dist'),
  bundle: true,
  format: 'esm',
  // A stylesheet imported by a script is its text (map.entry.js adopts Leaflet's); the
  // app's own styles are built by Tailwind below, never imported
  loader: { '.css': 'text' },
  target: TARGET,
  minify: !dev,
  // Inline source maps only while developing; the committed build has none
  sourcemap: watch ? 'inline' : false,
  legalComments: 'none',
  logLevel: 'info',
};

// The one script that must run before a page is first drawn (the theme, page transitions):
// a classic script (no `defer`, no module), so it cannot share the module build above
const headOptions = {
  ...jsOptions,
  entryPoints: { 'first-paint': path.join(root, 'src/js/first-paint.entry.js') },
  format: 'iife',
};

// The service worker and the one that removes it (served as /sw.js by
// ServiceWorkerController): classic scripts, like the one above
const workerOptions = {
  ...jsOptions,
  entryPoints: {
    sw: path.join(root, 'src/js/sw.entry.js'),
    'sw-off': path.join(root, 'src/js/sw-off.entry.js'),
  },
  format: 'iife',
};

function tailwind() {
  const bin = path.join(root, 'node_modules/@tailwindcss/cli/dist/index.mjs');
  const args = [bin, '-i', path.join(root, 'src/input.css'), '-o', path.join(staticDir, 'css/styles.css')];
  if (!dev) args.push('--minify');
  if (watch) args.push('--watch');

  return new Promise((resolve, reject) => {
    const child = spawn(process.execPath, args, { cwd: root, stdio: 'inherit' });
    child.on('error', reject);
    child.on('exit', (code) => (code === 0 ? resolve() : reject(new Error(`tailwindcss exited with ${code}`))));
  });
}

async function javascript() {
  if (!watch) {
    await Promise.all([esbuild.build(jsOptions), esbuild.build(headOptions), esbuild.build(workerOptions)]);
    return;
  }
  for (const options of [jsOptions, headOptions, workerOptions]) {
    const ctx = await esbuild.context(options);
    await ctx.watch();
  }
}

try {
  // In watch mode both keep running; otherwise this resolves when both are done
  await Promise.all([javascript(), tailwind()]);
} catch (err) {
  console.error(err.message ?? err);
  process.exit(1);
}
