/**
 * A button that sends something shows it in place (docs/ui-design-guide.md, section 6.1;
 * components/button.css): its label gives way to a spinner while the request runs and to a
 * tick when it is done. The button keeps its size, and cannot be pressed again meanwhile.
 *
 * The button needs the markup of `fragments/ui/button` (label, spinner, tick).
 */
import { announce } from './announce.js';

const DONE_MS = 900; // how long the tick stays before the label returns

/**
 * @param {HTMLElement} button a `.ui-btn`
 * @param {'loading'|'done'|null} state null puts the label back
 */
export function setButtonState(button, state) {
  if (state) {
    button.dataset.state = state;
    // Not `disabled`: a disabled submit button drops its name and value from the form, and
    // loses focus. Presses are stopped in `setupButtons` instead.
    button.setAttribute('aria-disabled', 'true');
    if (state === 'loading') button.setAttribute('aria-busy', 'true');
    else button.removeAttribute('aria-busy');
  } else {
    delete button.dataset.state;
    button.removeAttribute('aria-disabled');
    button.removeAttribute('aria-busy');
  }
}

/**
 * Shows `button` as busy until `work` settles: a tick for a moment when it succeeds, the
 * label straight away when it fails (the caller reports the error).
 *
 * @template T
 * @param {HTMLElement} button a `.ui-btn`
 * @param {Promise<T>} work
 * @param {{doneText?: string}} [options] `doneText` is announced to screen readers on
 *        success (「已儲存」); the tick alone is not read
 * @returns {Promise<T>} `work`, unchanged
 */
export function busy(button, work, { doneText = '' } = {}) {
  setButtonState(button, 'loading');
  work.then(
    () => {
      setButtonState(button, 'done');
      if (doneText) announce(doneText);
      setTimeout(() => {
        if (button.dataset.state === 'done') setButtonState(button, null);
      }, DONE_MS);
    },
    () => setButtonState(button, null)
  );
  return work;
}

/**
 * Page-wide behaviour of `.ui-btn`:
 * - a button that is busy ignores presses (pointer and keyboard);
 * - the submit button of a form goes busy when the form is really sent as a page load, so
 *   it cannot be sent twice. A submission a script took over (htmx, fetch) is left to that
 *   script — see {@link busy}.
 */
export function setupButtons() {
  document.addEventListener(
    'click',
    (event) => {
      if (!event.target.closest?.('.ui-btn[data-state]')) return;
      event.preventDefault();
      event.stopImmediatePropagation();
    },
    true
  );

  // Decided after the event has run its course: by then every listener, wherever it was
  // registered, has had its chance to stop the submission (a validation script, htmx), and
  // the pressed button's name and value are already in the form data
  document.addEventListener('submit', (event) => {
    const form = event.target;
    const submitter = submitButtonOf(form, event.submitter);
    if (!submitter) return;
    setTimeout(() => {
      if (!event.defaultPrevented) setButtonState(submitter, 'loading');
    });
  });

  // Back from the next page through the back/forward cache: nothing is being sent any more
  window.addEventListener('pageshow', (event) => {
    if (!event.persisted) return;
    for (const button of document.querySelectorAll('.ui-btn[data-state]')) setButtonState(button, null);
  });
}

/**
 * The `.ui-btn` that shows a form is being sent.
 *
 * @param {Element} form
 * @param {Element | null | undefined} submitter the button that sent it, when the event says
 * @returns {Element | null} that button when it is a `.ui-btn`; else the form's own submit button
 */
export function submitButtonOf(form, submitter) {
  if (submitter?.matches?.('.ui-btn')) return submitter;
  return form.querySelector?.('.ui-btn[type="submit"]') ?? null;
}
