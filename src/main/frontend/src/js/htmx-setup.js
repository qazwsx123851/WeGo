/**
 * htmx for Plan Pin: one place for the behaviour every htmx request shares.
 *
 * htmx sends a request when an element with hx-get / hx-post is used, and puts the HTML the
 * server returns into the page. A template only declares where the response goes; everything
 * below applies to all of them.
 *
 * Rules for templates (see docs/software-design-document.md, ADR-004):
 * - No `hx-on:*`, no `js:` values, no trigger filters. htmx evaluates those with
 *   `new Function`, which the Content-Security-Policy does not allow.
 * - Put hx-* attributes on the element itself. htmx 4 does not inherit them from a parent.
 *
 * History: htmx's own history handling is switched off (fragments/head.html, the
 * `htmx-config` meta — it has to be set before htmx starts, which is when this file is
 * imported). With it on, htmx marks the history entry after every swap and fetches the whole
 * page again when the reader goes back to it. The one place that changes the address without
 * a page load is the sheet (lib/sheet-route.js), and it keeps its own history.
 */
import htmx from 'htmx.org';
import { confirm } from './elements/wego-dialog.js';
import { notifyError, toast } from './elements/wego-toast-region.js';
import { setButtonState } from './lib/button-state.js';
import { csrfHeaders } from './lib/csrf.js';
import { isOffline } from './lib/offline-state.js';
import { tabHeaders } from './lib/tab.js';

/* global WeGo */

const MESSAGES = {
  401: '登入已過期，請重新登入後再試一次。',
  403: '沒有權限執行這個操作，或登入已過期。請重新整理頁面後再試一次。',
  404: '找不到這筆資料，可能已被其他成員刪除。請重新整理頁面。',
  server: '伺服器發生錯誤，請稍後再試。',
  other: '操作沒有完成，請重新整理頁面後再試一次。',
  network: '網路連線有問題，請檢查連線後再試一次。',
};

export function messageForStatus(status) {
  if (MESSAGES[status]) return MESSAGES[status];
  return status >= 500 ? MESSAGES.server : MESSAGES.other;
}

export function setupHtmx() {
  // An error response is an error page, not a fragment: leave the page as it is.
  // (htmx 4 swaps 4xx and 5xx bodies by default; htmx 2 did not.)
  htmx.config.noSwap = [204, 304, '4xx', '5xx'];

  // No "settle" step. With a delay, htmx gives an element that arrives with the id of one
  // already on the page its attributes back a moment after it was placed (a hook for CSS
  // transitions we do not use). That undoes whatever a custom element set on it when it
  // connected: <wego-amount> moves `name` from the visible field to the hidden one, and the
  // form then sent the amount twice.
  htmx.config.defaultSettleDelay = 0;

  // On every request htmx makes: the CSRF token of this page, and this tab's name (the
  // server does not tell a tab about its own changes: lib/tab.js)
  document.addEventListener('htmx:config:request', (event) => {
    Object.assign(event.detail.ctx.request.headers, csrfHeaders(), tabHeaders());
  });

  // The server answered with a redirect and the browser followed it, so what came back is a
  // whole other page — typically the login page after the session expired. Go there instead
  // of placing that page inside the current one.
  document.addEventListener('htmx:before:response', (event) => {
    const response = event.detail.ctx.response.raw;
    if (response.redirected) {
      event.preventDefault();
      window.location.assign(response.url);
    }
  });

  document.addEventListener('htmx:response:error', (event) => {
    notifyError(messageForStatus(event.detail.ctx.response.status));
  });

  // hx-confirm="刪除這項待辦？": asked in the page's own dialog, not window.confirm. More
  // about it comes from the element: data-confirm-text (what happens, can it be undone),
  // data-confirm-label (the verb on the button), data-confirm-danger (it deletes something).
  document.addEventListener('htmx:confirm', (event) => {
    event.preventDefault();
    const { ctx, issueRequest, dropRequest } = event.detail;
    const source = ctx.sourceElement;
    confirm({
      title: ctx.confirm,
      message: source.dataset.confirmText ?? '',
      confirmLabel: source.dataset.confirmLabel ?? '確定',
      danger: source.hasAttribute('data-confirm-danger'),
      from: ctx.request?.submitter ?? source,
    }).then((yes) => (yes ? issueRequest() : dropRequest()));
  });

  // A form sent by htmx: its button shows that it is being sent, and cannot be pressed twice
  document.addEventListener('htmx:before:request', (event) => {
    const button = submitButtonOf(event.detail.ctx);
    if (button) setButtonState(button, 'loading');
  });
  document.addEventListener('htmx:finally:request', (event) => {
    const button = submitButtonOf(event.detail.ctx);
    if (button?.isConnected) setButtonState(button, null);
  });

  // No response at all: offline, timeout, connection dropped
  document.addEventListener('htmx:error', (event) => {
    if (isOffline() || navigator.onLine === false) {
      // Known and already said (lib/offline.js). What the page fetches by itself (the
      // forecast) fails without a word; what the reader asked for was never kept.
      const source = event.detail?.ctx?.sourceElement;
      if ((source?.getAttribute?.('hx-trigger') ?? '').includes('load')) return;
      toast({ type: 'warning', title: '這一筆還沒在這台裝置上開過', message: '離線中只看得到開過的內容。' });
      return;
    }
    notifyError(MESSAGES.network);
  });
}

/** The `.ui-btn` that sent the form of this request, if a form sent it. */
function submitButtonOf(ctx) {
  const source = ctx.sourceElement;
  if (!(source instanceof HTMLFormElement)) return null;
  const submitter = ctx.request?.submitter;
  if (submitter?.matches?.('.ui-btn')) return submitter;
  return source.querySelector('.ui-btn[type="submit"]');
}
