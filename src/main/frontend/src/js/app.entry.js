/**
 * Entry point of the bundled JavaScript (ES modules, built by esbuild into
 * static/js/dist/app.js and loaded from fragments/head.html with type="module").
 *
 * All of the app's script is here, except what must run before the first paint
 * (first-paint.entry.js) and the two heaviest elements, which most pages do not show:
 * <wego-sortable> and <wego-date-range> are files of their own, fetched when a page has
 * one (lib/lazy-elements.js). A page has no script of its own: the Content-Security-Policy
 * allows scripts from this origin only, so an inline <script> does not run.
 *
 * Loading: a module script runs after the document is parsed and before DOMContentLoaded.
 */
import { markReady } from './boot.js';
import { defineAmount } from './elements/wego-amount.js';
import { confirm, defineDialog } from './elements/wego-dialog.js';
import { defineFlap } from './elements/wego-flap.js';
import { defineMenu } from './elements/wego-menu.js';
import { defineNav } from './elements/wego-nav.js';
import { defineSegmented } from './elements/wego-segmented.js';
import { defineSheet } from './elements/wego-sheet.js';
import { defineToastRegion, toast } from './elements/wego-toast-region.js';
import { setupHtmx } from './htmx-setup.js';
import { announce } from './lib/announce.js';
import { busy, setButtonState, setupButtons } from './lib/button-state.js';
import { setupCopy } from './lib/copy.js';
import { setupDemo } from './lib/demo.js';
import { setupShare } from './lib/share.js';
import { setupFields } from './lib/field.js';
import { openLayer } from './lib/focus.js';
import { followKeyboard } from './lib/keyboard.js';
import { setupLazyElements } from './lib/lazy-elements.js';
import { setupLive } from './lib/live.js';
import * as motion from './lib/motion.js';
import { setupOffline } from './lib/offline.js';
import { setupSheetRoute } from './lib/sheet-route.js';
import { setupTheme } from './lib/theme.js';
import { rememberTimeZone } from './lib/timezone.js';
import { setupAssistant } from './pages/assistant.js';
import { setupDocumentsPage } from './pages/documents.js';
import { setupExpensesPage } from './pages/expenses.js';
import { setupHomePage } from './pages/home.js';
import { setupSettlementPage } from './pages/settlement.js';
import { setupRoutePage } from './pages/route.js';
import { setupTodosPage } from './pages/todos.js';

// The shared tools, for the component page's own bundle (dev-ui.entry.js) and for tests:
// WeGo.ui.announce(…), WeGo.ui.openLayer(…), WeGo.ui.motion.run(…),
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
defineFlap();
setupButtons();
setupFields();
setupHtmx();
// Before the sheet route: in the demo a link to a form is answered with the sign-in prompt
setupDemo();
// Before the sheet route as well: a trip read through its share link cannot be changed
setupShare();
// Before the sheet route as well: without a connection nothing can be changed
setupOffline();
setupCopy({ toast, setButtonState });
setupSheetRoute();
// After the elements are defined: the choice on 「我的」 is a <wego-segmented>
setupTheme();
// What a keyboard on the screen leaves of the window (the assistant stands in it)
followKeyboard();
// On the pages of a trip: the assistant's sheet
setupAssistant();
// The pages' own behaviour; each one runs on its page only (<html data-page>)
setupTodosPage();
setupRoutePage();
setupExpensesPage();
setupSettlementPage();
setupDocumentsPage();
setupHomePage();
// After the pages' own scripts: they say when an update must wait (lib/live.js)
setupLive();
// Ready means: everything this page shows works. So it waits for the files of the lazy
// elements that are on the page now (a file that cannot be fetched does not hold it up:
// the element stays as the server rendered it).
setupLazyElements().then(markReady);
