/**
 * The document page (templates/document/list.html).
 *
 * The upload form in the page's sheet is sent from here, not by htmx: htmx uses fetch,
 * which cannot say how far an upload is. The file is checked before anything is sent (size
 * and format: the same limits and the same words as the server, which checks again), the
 * bar follows the upload, and the answer is placed the way htmx would place it
 * (lib/fragment.js): the form again with what is wrong, or the list with the new document.
 *
 * Without this script the form is an ordinary multipart post.
 *
 * A PDF's preview in a document's details is loaded from here as well, and only in a
 * browser that says it shows PDFs inside a page.
 */
import { notifyError } from '../elements/wego-toast-region.js';
import { messageForStatus } from '../htmx-setup.js';
import { announce } from '../lib/announce.js';
import { setButtonState } from '../lib/button-state.js';
import { csrfHeaders } from '../lib/csrf.js';
import { ownWrite } from '../lib/live.js';
import { tabHeaders } from '../lib/tab.js';
import { placeAnswer } from '../lib/fragment.js';
import { prefersReducedMotion } from '../lib/reduced-motion.js';
import { canShowPdf, percentOf, problemWith, progressText } from '../lib/upload.js';

/** How long 「上傳完成」 and its tick stay before the sheet closes. */
const DONE_MS = 600;

const FORM = 'form[data-upload-form]';

/** Writes what is wrong with the file at the file field, or takes the message away. */
function sayAtFile(form, message) {
  const input = form.querySelector('input[type="file"]');
  const field = input?.closest('.ui-file');
  const place = field?.querySelector('.ui-field__msg');
  if (!input || !field || !place) return;
  place.textContent = message ?? '';
  if (message) {
    field.dataset.invalid = 'true';
    input.setAttribute('aria-invalid', 'true');
  } else {
    delete field.dataset.invalid;
    input.removeAttribute('aria-invalid');
  }
}

/** The message for a problem found before sending; the words are the server's (data-msg-*). */
function messageFor(form, problem) {
  return problem ? form.dataset[`msg${problem[0].toUpperCase()}${problem.slice(1)}`] : null;
}

function showProgress(form, state, percent) {
  const status = form.querySelector('[data-upload-status]');
  if (!status) return;
  status.hidden = false;
  status.dataset.state = state;
  const bar = status.querySelector('progress');
  if (bar) bar.value = state === 'sending' ? percent : 100;
  const text = status.querySelector('[data-upload-text]');
  if (text) text.textContent = progressText(state, percent);
}

function hideProgress(form) {
  const status = form.querySelector('[data-upload-status]');
  if (status) status.hidden = true;
}

/** Sends the form and follows the upload. One upload at a time per form. */
function send(form, button) {
  if (form.dataset.sending) return;
  form.dataset.sending = 'true';
  if (button) setButtonState(button, 'loading');
  showProgress(form, 'sending', 0);
  announce('開始上傳');

  const request = new XMLHttpRequest();
  const over = () => {
    delete form.dataset.sending;
    if (button?.isConnected) setButtonState(button, null);
  };
  const failed = (message) => {
    over();
    if (!form.isConnected) return;
    hideProgress(form);
    sayAtFile(form, message);
    form.querySelector('input[type="file"]')?.focus();
  };

  request.upload.addEventListener('progress', (event) => {
    if (event.lengthComputable) showProgress(form, 'sending', percentOf(event.loaded, event.total));
  });
  request.upload.addEventListener('load', () => showProgress(form, 'storing', 100));

  request.addEventListener('load', async () => {
    // Followed to another address: the session ended and this is the sign-in page
    if (request.responseURL && new URL(request.responseURL).pathname !== new URL(form.action).pathname) {
      window.location.assign(request.responseURL);
      return;
    }
    if (request.status === 413) {
      failed(form.dataset.msgLarge);
      return;
    }
    if (request.status !== 200) {
      failed(null);
      notifyError(messageForStatus(request.status));
      return;
    }
    const uploaded = request.getResponseHeader('HX-Trigger') !== null;
    if (uploaded) {
      showProgress(form, 'done', 100);
      if (!prefersReducedMotion()) await new Promise((resolve) => setTimeout(resolve, DONE_MS));
    }
    over();
    const target = form.closest('#route-sheet-body');
    if (!target) return; // the sheet was closed meanwhile: the list shows the document on the next visit
    await placeAnswer({ text: request.responseText, header: (name) => request.getResponseHeader(name), target });
  });
  request.addEventListener('error', () => failed(form.dataset.msgFailed));
  request.addEventListener('abort', over);

  // Closing the sheet takes the form away: stop sending what nobody waits for
  const sheet = form.closest('wego-sheet');
  sheet?.addEventListener(
    'wego-sheet:close',
    () => {
      if (form.dataset.sending) request.abort();
    },
    { once: true }
  );

  request.open('POST', form.action);
  request.setRequestHeader('HX-Request', 'true');
  for (const [name, value] of Object.entries({ ...csrfHeaders(), ...tabHeaders() })) request.setRequestHeader(name, value);
  ownWrite();
  request.send(new FormData(form));
}

/**
 * Fills the frame of a PDF's preview where the browser can show a PDF inside a page. Where
 * it cannot, the frame stays empty and hidden, and what the sheet says instead stays.
 */
function showPdfPreviews() {
  if (!canShowPdf(navigator)) return;
  for (const frame of document.querySelectorAll('.doc-preview iframe[data-src]')) {
    frame.src = frame.dataset.src;
    frame.removeAttribute('data-src');
    frame.hidden = false;
    const instead = frame.parentElement.querySelector('.doc-preview__none');
    if (instead) instead.hidden = true;
  }
}

export function setupDocumentsPage() {
  if (document.documentElement.dataset.page !== 'documents') return;

  // A document's details arrive with the sheet, or are there already (its address opened directly)
  showPdfPreviews();
  document.addEventListener('htmx:after:swap', showPdfPreviews);

  // The form arrives with the sheet, so listen where it will be
  document.addEventListener('submit', (event) => {
    const form = event.target;
    if (!(form instanceof HTMLFormElement) || !form.matches(FORM) || event.defaultPrevented) return;
    event.preventDefault();
    const input = form.querySelector('input[type="file"]');
    const message = messageFor(form, problemWith(input?.files?.[0]));
    sayAtFile(form, message);
    if (message) {
      input?.focus();
      return;
    }
    send(form, event.submitter?.matches?.('.ui-btn') ? event.submitter : form.querySelector('.ui-btn[type="submit"]'));
  });

  // A file that cannot be sent is said as soon as it is chosen
  document.addEventListener('change', (event) => {
    const input = event.target;
    if (!(input instanceof HTMLInputElement) || input.type !== 'file') return;
    const form = input.closest(FORM);
    if (!form) return;
    const problem = problemWith(input.files?.[0]);
    sayAtFile(form, problem === 'none' ? null : messageFor(form, problem));
  });
}
