/**
 * Entry point of the bundled JavaScript (ES modules, built by esbuild into
 * static/js/dist/app.js and loaded from fragments/head.html with type="module").
 *
 * Code written during the UI refactor goes here as modules. The older scripts in
 * static/js/ are not part of this bundle; they keep loading with `defer` and move over
 * page by page in phase 3 (openspec/changes/ui-refactor/tasks.md).
 *
 * Loading order: a module script runs after the document is parsed, in document order
 * together with `defer` scripts, and before DOMContentLoaded. The bundle is listed after
 * common.js in the head, so the `WeGo` global is available to everything imported here.
 */
import { markReady } from './boot.js';
import { setupHtmx } from './htmx-setup.js';
import { announce } from './lib/announce.js';
import { openLayer } from './lib/focus.js';
import * as motion from './lib/motion.js';
import { initServerMessages } from './server-messages.js';

// The shared tools, for the older scripts in static/js (which are not modules and cannot
// import) and for tests: WeGo.ui.announce(…), WeGo.ui.openLayer(…), WeGo.ui.motion.run(…)
(window.WeGo ??= {}).ui = { announce, openLayer, motion };

motion.installSpringTokens();
setupHtmx();
initServerMessages();
markReady();
