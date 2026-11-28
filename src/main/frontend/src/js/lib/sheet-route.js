/**
 * The sheet whose content has an address (docs/CONTRIB.md, 「抽屜有網址」; design.md,
 * Decision 5).
 *
 * Adding and editing happen in a sheet over the list, and each form keeps the address it
 * always had (…/todos/new, …/todos/{id}/edit). One sheet per page serves them all:
 * `#route-sheet`, placed by the layout (fragments/ui/sheet :: route-sheet).
 *
 *   <a href="/trips/1/todos/new" data-sheet-link>新增</a>
 *
 * - Following the link fetches the address (the controller answers an htmx request with the
 *   form alone), puts it in the sheet, opens the sheet and adds the address to the history.
 * - Closing — ✕, Esc, dragging down, 取消 — goes back in the history: the page underneath
 *   was never left, so it is as it was. The back button therefore closes the sheet and the
 *   forward button opens it again.
 * - Opening the address directly, or reloading, gets the whole page from the server with the
 *   sheet already open. Closing then replaces the address with the page's own
 *   (`data-close-href` on the sheet).
 * - The form in the sheet is sent by htmx into the sheet. With something wrong the server
 *   answers with the form again; when it is saved the server answers with what changed on
 *   the page and the `wego:sheet-done` event (HX-Trigger, BaseWebController#sheetDone): the
 *   sheet closes and the message is shown.
 * - What is in the sheet names it: `data-sheet-title` on the root of the fragment.
 * - A sheet with more than one content (the members: everyone, one person) says where each
 *   lives: `data-sheet-address` on the root of the fragment. When a form's answer puts the
 *   other content in the sheet, the address bar follows — same history entry.
 * - A link inside the sheet that leads to another sheet (a stop's details → 編輯) takes its
 *   place: the address changes, the history gets no new entry, so closing still leads back
 *   to the page.
 * - The same goes for a link on the page while the sheet is open, which can only be
 *   followed beside a docked panel (from 1280px; lib/dock.js): another row of the list
 *   takes the panel over, in the same history entry — so "back" still closes the panel
 *   rather than walking through every row that was looked at. If the panel holds a form
 *   with something typed into it, the reader is asked first.
 *
 * The history is kept here, with pushState and popstate; htmx's own history handling is
 * off (js/htmx-setup.js).
 */
import htmx from 'htmx.org';
import { toast } from '../elements/wego-toast-region.js';
import { setButtonState } from './button-state.js';
import { returnTargetFor } from './focus.js';
import { splitMessage } from './message.js';

export function setupSheetRoute() {
  const sheet = document.getElementById('route-sheet');
  const body = sheet?.querySelector('#route-sheet-body');
  const title = sheet?.querySelector('#route-sheet-title');
  if (!sheet || !body || !title) return;

  /** Counts the loads: an answer that is no longer the newest is dropped. */
  let latest = 0;
  /** The sheet is closing because the reader went back: the history has already moved. */
  let historyMoved = false;

  function nameSheet() {
    const named = body.querySelector('[data-sheet-title]');
    if (named) title.textContent = named.dataset.sheetTitle;
  }

  /**
   * Fetches `address` into the sheet and opens it.
   * @returns {Promise<boolean>} false when nothing came back (the reader has been told)
   */
  async function open(address, { push, replace = false, from }) {
    const load = ++latest;
    const button = from?.closest?.('.ui-btn');
    if (button) setButtonState(button, 'loading');
    if (!sheet.open) body.replaceChildren();
    try {
      await htmx.ajax('GET', address, { target: body, swap: 'innerHTML', source: from?.isConnected ? from : undefined });
    } catch {
      // No answer: js/htmx-setup.js has shown why
    } finally {
      if (button) setButtonState(button, null);
    }
    if (load !== latest || !body.firstElementChild) return false;

    nameSheet();
    if (push) window.history.pushState({ wegoSheet: true, back: window.location.href }, '', address);
    if (replace && sheet.open) {
      // The sheet stays open with something else in it: same history entry, new address
      window.history.replaceState(window.history.state, '', address);
      body.scrollTop = 0;
      (body.querySelector('[data-sheet-focus]') ?? sheet.querySelector('.ui-sheet__panel'))?.focus();
      return true;
    }
    sheet.show({ from: from ? returnTargetFor(from) : null });
    return true;
  }

  document.addEventListener('click', async (event) => {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    const link = event.target.closest?.('a[data-sheet-link][href]');
    if (!link || (link.target && link.target !== '_self')) return;
    event.preventDefault();
    // Open already: what is in the sheet gives way, in the same history entry
    const replace = sheet.open;
    if (replace && !body.contains(link)) {
      // From the page, beside a docked panel
      if (!(await sheet.confirmLeave(link))) return;
      sheet.returnFocusTo(returnTargetFor(link));
    }
    open(link.href, { push: !replace, replace, from: link });
  });

  sheet.addEventListener('wego-sheet:close', () => {
    latest++; // an answer still on its way must not open it again
    if (historyMoved) {
      historyMoved = false;
      return;
    }
    if (window.history.state?.wegoSheet) {
      window.history.back();
      return;
    }
    // Opened by the server: there is no entry underneath, so this one becomes the page
    const page = sheet.dataset.closeHref;
    if (page) window.history.replaceState(window.history.state, '', page);
  });

  window.addEventListener('popstate', (event) => {
    if (event.state?.wegoSheet) {
      open(window.location.href, { push: false, from: null }).then((shown) => {
        // What the entry pointed to is gone (deleted meanwhile): show the page's address
        if (!shown && window.history.state?.wegoSheet) {
          window.history.replaceState(null, '', event.state.back ?? window.location.href);
        }
      });
    } else if (sheet.open) {
      historyMoved = true;
      sheet.close();
    }
  });

  // Saved: what changed is already on the page (the same response carried it)
  document.addEventListener('wego:sheet-done', (event) => {
    if (sheet.open) sheet.close();
    const message = event.detail?.message;
    if (message) toast({ type: 'success', ...splitMessage(message) });
  });

  // Done, and the sheet has more to show (BaseWebController#notice)
  document.addEventListener('wego:notice', (event) => {
    const message = event.detail?.message;
    if (message) toast({ type: 'success', ...splitMessage(message) });
  });

  // The form came back with something wrong: go to the first field that needs attention
  document.addEventListener('htmx:after:swap', (event) => {
    if (event.detail.ctx?.target !== body || !sheet.open) return;
    nameSheet();
    const address = body.querySelector('[data-sheet-address]')?.dataset.sheetAddress;
    if (address && new URL(address, window.location.href).href !== window.location.href) {
      window.history.replaceState(window.history.state, '', address);
    }
    // What had the focus (the form's button) is gone with the old content
    (
      body.querySelector('[aria-invalid="true"]') ??
      body.querySelector('[data-sheet-focus]') ??
      sheet.querySelector('.ui-sheet__panel')
    )?.focus();
  });
}
