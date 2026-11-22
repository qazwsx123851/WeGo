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
import { defineAmount } from './elements/wego-amount.js';
import { defineDateRange } from './elements/wego-date-range.js';
import { confirm, defineDialog } from './elements/wego-dialog.js';
import { defineFlap } from './elements/wego-flap.js';
import { defineMenu } from './elements/wego-menu.js';
import { defineNav } from './elements/wego-nav.js';
import { defineSegmented } from './elements/wego-segmented.js';
import { defineSheet } from './elements/wego-sheet.js';
import { defineSortable } from './elements/wego-sortable.js';
import { defineToastRegion, toast } from './elements/wego-toast-region.js';
import { setupHtmx } from './htmx-setup.js';
import { installLegacyToast } from './legacy-toast.js';
import { announce } from './lib/announce.js';
import { busy, setButtonState, setupButtons } from './lib/button-state.js';
import { setupCopy } from './lib/copy.js';
import { setupDemo } from './lib/demo.js';
import { setupFields } from './lib/field.js';
import { openLayer } from './lib/focus.js';
import * as motion from './lib/motion.js';
import { setupSheetRoute } from './lib/sheet-route.js';
import { setupTheme } from './lib/theme.js';
import { rememberTimeZone } from './lib/timezone.js';
import { setupAssistant } from './pages/assistant.js';
import { setupDocumentsPage } from './pages/documents.js';
import { setupExpensesPage } from './pages/expenses.js';
import { setupSettlementPage } from './pages/settlement.js';
import { setupRoutePage } from './pages/route.js';
import { setupTodosPage } from './pages/todos.js';

// The shared tools, for the older scripts in static/js (which are not modules and cannot
// import) and for tests: WeGo.ui.announce(…), WeGo.ui.openLayer(…), WeGo.ui.motion.run(…),
// WeGo.ui.toast({ type, title, message }), WeGo.ui.confirm({ title, message }) → Promise,
// WeGo.ui.busy(button, promise)
(window.WeGo ??= {}).ui = { announce, busy, confirm, openLayer, motion, toast };

rememberTimeZone();
motion.installSpringTokens();
defineToastRegion();
defineNav();
defineMenu();
defineSheet();
defineDialog();
defineSegmented();
defineAmount();
defineDateRange();
defineSortable();
defineFlap();
setupButtons();
setupFields();
installLegacyToast();
setupHtmx();
// Before the sheet route: in the demo a link to a form is answered with the sign-in prompt
setupDemo();
setupCopy({ toast, setButtonState });
setupSheetRoute();
// After the elements are defined: the choice on 「我的」 is a <wego-segmented>
setupTheme();
// On the pages of a trip: the assistant's sheet
setupAssistant();
// The pages' own behaviour; each one runs on its page only (<html data-page>)
setupTodosPage();
setupRoutePage();
setupExpensesPage();
setupSettlementPage();
setupDocumentsPage();
markReady();
