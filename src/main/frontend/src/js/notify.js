/**
 * Shows a notification from bundled code.
 *
 * During the refactor the toast implementation still lives in the older app.js (a global
 * `Toast`). Pages that load it get the same toast as everywhere else; a page without it
 * gets a plain message in the notification region, so an error is never silent.
 */

/* global Toast */

export function notifyError(text) {
  if (typeof Toast !== 'undefined' && typeof Toast.error === 'function') {
    // 0 = stays until closed; an error must not disappear before it is read
    Toast.error(text, 0);
    return;
  }

  const region = document.getElementById('toast-container');
  if (!region) {
    console.error(text);
    return;
  }
  const message = document.createElement('div');
  message.dataset.testid = 'toast-error';
  message.setAttribute('role', 'alert');
  message.className =
    'pointer-events-auto flex items-center gap-3 px-4 py-3 rounded-xl shadow-lg max-w-sm ' +
    'bg-error-light text-error-dark border border-error/20 text-body-sm font-medium';
  message.textContent = text;
  region.appendChild(message);
}
