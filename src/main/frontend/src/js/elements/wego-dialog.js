/**
 * <wego-dialog> — a question that has to be answered before going on: confirming a delete,
 * leaving a form with changes (docs/ui-design-guide.md, section 6.4).
 *
 * Markup (templates/fragments/ui/dialog.html writes it):
 *
 *   <wego-dialog id="delete-expense" hidden>
 *     <div class="ui-dialog__scrim" data-dialog-close></div>
 *     <div class="ui-dialog__card" role="alertdialog" aria-modal="true" tabindex="-1"
 *          aria-labelledby="delete-expense-title" aria-describedby="delete-expense-text">
 *       <h2 class="ui-dialog__title" id="delete-expense-title">刪除這筆花費？</h2>
 *       <p class="ui-dialog__text" id="delete-expense-text">淺草寺周邊午餐 ¥4,500。刪除後無法復原。</p>
 *       <div class="ui-dialog__actions">
 *         <button type="button" class="ui-btn" data-dialog-close>取消</button>
 *         <button type="button" class="ui-btn ui-btn--danger" data-dialog-confirm>刪除</button>
 *       </div>
 *     </div>
 *   </wego-dialog>
 *
 * Opening:  a button with `data-dialog-open="delete-expense"`, or `element.show()`.
 * Answer:   the event `wego-dialog:close` with `detail.confirmed`; `show()` also returns a
 *           promise of the same boolean. Esc, the scrim and `data-dialog-close` answer no.
 * A form:   a `data-dialog-confirm` button of type "submit" inside a <form> submits it; the
 *           dialog then stays out of the way (it does not close itself before the page leaves).
 *
 * `confirm({ title, message, confirmLabel, danger })` builds a dialog for scripts that have
 * no markup to open — the replacement for `window.confirm()`.
 *
 * Focus starts on the answer that changes nothing (取消), stays inside the dialog, and
 * goes back to the button that opened it (lib/focus.js).
 */
import { openLayer, returnTargetFor } from '../lib/focus.js';
import { prefersReducedMotion } from '../lib/reduced-motion.js';

const CLOSE_MS = 170; // the card's exit transition (--t2), with a margin

export class WegoDialog extends HTMLElement {
  #layer = null;
  #resolve = null;
  #closeTimer = 0;

  connectedCallback() {
    if (this.hasAttribute('data-ready')) return;
    this.setAttribute('data-ready', '');
    if (!this.hasAttribute('data-state')) this.hidden = true;

    this.addEventListener('click', (event) => {
      if (event.target.closest('[data-dialog-close]')) {
        this.close(false);
        return;
      }
      const confirm = event.target.closest('[data-dialog-confirm]');
      if (!confirm) return;
      // A submit button inside a form: the form's submission is the answer
      if (confirm.type === 'submit' && confirm.form) return;
      this.close(true);
    });
  }

  disconnectedCallback() {
    // Removed while open (a list re-rendered): give the page back
    clearTimeout(this.#closeTimer);
    this.#layer?.close({ restoreFocus: false });
    this.#layer = null;
    this.#settle(false);
  }

  get open() {
    return this.getAttribute('data-state') === 'open';
  }

  /**
   * Opens the dialog.
   *
   * @param {object} [options]
   * @param {Element|null} [options.from] the element that asked; the card grows out of it
   *        and focus returns to it. Default: the element that has focus now.
   * @returns {Promise<boolean>} true when confirmed, false for every other way of closing
   */
  show({ from = document.activeElement } = {}) {
    if (this.open) return new Promise((resolve) => this.addEventListener('wego-dialog:close', (event) => resolve(event.detail.confirmed), { once: true }));
    clearTimeout(this.#closeTimer);

    const card = this.#card();
    this.hidden = false;
    this.removeAttribute('data-state');

    // Grow out of the button that was pressed
    if (from instanceof Element && from.getClientRects().length > 0) {
      const opener = from.getBoundingClientRect();
      const box = card.getBoundingClientRect();
      card.style.transformOrigin = `${opener.left + opener.width / 2 - box.left}px ${opener.top + opener.height / 2 - box.top}px`;
    } else {
      card.style.transformOrigin = '';
    }
    void card.offsetWidth; // commit the closed style, so the transition has a start
    this.setAttribute('data-state', 'open');

    this.#layer = openLayer(this, {
      returnTo: from,
      // The answer that changes nothing comes first
      initialFocus: card.querySelector('.ui-dialog__actions [data-dialog-close]') ?? null,
      onEscape: () => this.close(false),
    });

    return new Promise((resolve) => {
      this.#resolve = resolve;
    });
  }

  /**
   * Closes the dialog with an answer.
   * @param {boolean} [confirmed]
   */
  close(confirmed = false) {
    if (!this.open) return;
    this.setAttribute('data-state', 'closing');
    this.#layer?.close();
    this.#layer = null;

    const finish = () => {
      this.hidden = true;
      this.removeAttribute('data-state');
    };
    if (prefersReducedMotion()) finish();
    else this.#closeTimer = setTimeout(finish, CLOSE_MS);

    this.#settle(confirmed);
    this.dispatchEvent(new CustomEvent('wego-dialog:close', { bubbles: true, detail: { confirmed } }));
  }

  #settle(confirmed) {
    this.#resolve?.(confirmed);
    this.#resolve = null;
  }

  #card() {
    return this.querySelector('.ui-dialog__card');
  }
}

let sequence = 0;

/**
 * Asks a yes/no question in a dialog built for the occasion, and removes it afterwards.
 *
 * @param {object} options
 * @param {string} options.title the question, e.g. 「刪除這筆花費？」
 * @param {string} [options.message] what will happen, and whether it can be undone
 * @param {string} [options.confirmLabel] the verb of the action, e.g. 「刪除」. Default 「確定」
 * @param {string} [options.cancelLabel] default 「取消」
 * @param {boolean} [options.danger] the action deletes or removes something
 * @param {Element|null} [options.from] see {@link WegoDialog#show}
 * @returns {Promise<boolean>}
 */
export function confirm({ title, message = '', confirmLabel = '確定', cancelLabel = '取消', danger = false, from } = {}) {
  const id = `wego-confirm-${++sequence}`;
  const dialog = document.createElement('wego-dialog');
  dialog.id = id;
  dialog.dataset.ui = 'v3';
  dialog.dataset.testid = 'confirm-dialog';
  dialog.hidden = true;

  const scrim = document.createElement('div');
  scrim.className = 'ui-dialog__scrim';
  scrim.dataset.dialogClose = '';

  const card = document.createElement('div');
  card.className = 'ui-dialog__card';
  card.setAttribute('role', 'alertdialog');
  card.setAttribute('aria-modal', 'true');
  card.setAttribute('aria-labelledby', `${id}-title`);
  card.tabIndex = -1;

  const heading = document.createElement('h2');
  heading.className = 'ui-dialog__title';
  heading.id = `${id}-title`;
  heading.textContent = title ?? '';
  card.appendChild(heading);

  if (message) {
    const text = document.createElement('p');
    text.className = 'ui-dialog__text';
    text.id = `${id}-text`;
    text.textContent = message;
    card.setAttribute('aria-describedby', text.id);
    card.appendChild(text);
  }

  const actions = document.createElement('div');
  actions.className = 'ui-dialog__actions';
  actions.append(
    button(cancelLabel, 'ui-btn', 'dialogClose', 'confirm-dialog-cancel'),
    button(confirmLabel, danger ? 'ui-btn ui-btn--danger' : 'ui-btn ui-btn--accent', 'dialogConfirm', 'confirm-dialog-confirm')
  );
  card.appendChild(actions);

  dialog.append(scrim, card);
  document.body.appendChild(dialog);

  return dialog.show({ from }).then((confirmed) => {
    // Leave it in the page until its exit has played
    setTimeout(() => dialog.remove(), prefersReducedMotion() ? 0 : CLOSE_MS + 30);
    return confirmed;
  });
}

function button(label, className, dataKey, testId) {
  const element = document.createElement('button');
  element.type = 'button';
  element.className = className;
  element.dataset[dataKey] = '';
  element.dataset.testid = testId;
  element.textContent = label;
  return element;
}

export function defineDialog() {
  if (!customElements.get('wego-dialog')) customElements.define('wego-dialog', WegoDialog);

  // <button data-dialog-open="id">: opens that dialog, wherever the button is
  document.addEventListener('click', (event) => {
    const opener = event.target.closest?.('[data-dialog-open]');
    if (!opener) return;
    const dialog = document.getElementById(opener.getAttribute('data-dialog-open'));
    if (dialog instanceof WegoDialog) dialog.show({ from: returnTargetFor(opener) });
  });
}
