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
import { confirm, defineDialog } from './elements/wego-dialog.js';
import { defineMenu } from './elements/wego-menu.js';
import { defineNav } from './elements/wego-nav.js';
import { defineSheet } from './elements/wego-sheet.js';
import { defineToastRegion, toast } from './elements/wego-toast-region.js';
import { setupHtmx } from './htmx-setup.js';
import { installLegacyToast } from './legacy-toast.js';
import { announce } from './lib/announce.js';
import { openLayer } from './lib/focus.js';
import * as motion from './lib/motion.js';

// The shared tools, for the older scripts in static/js (which are not modules and cannot
// import) and for tests: WeGo.ui.announce(…), WeGo.ui.openLayer(…), WeGo.ui.motion.run(…),
// WeGo.ui.toast({ type, title, message }), WeGo.ui.confirm({ title, message }) → Promise
(window.WeGo ??= {}).ui = { announce, confirm, openLayer, motion, toast };

motion.installSpringTokens();
defineToastRegion();
defineNav();
defineMenu();
defineSheet();
defineDialog();
installLegacyToast();
setupHtmx();
markReady();
