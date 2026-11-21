/**
 * htmx for WeGo: one place for the behaviour every htmx request shares.
 *
 * htmx sends a request when an element with hx-get / hx-post is used, and puts the HTML the
 * server returns into the page. A template only declares where the response goes; everything
 * below applies to all of them.
 *
 * Rules for templates (see docs/software-design-document.md, ADR-004):
 * - No `hx-on:*`, no `js:` values, no trigger filters. htmx evaluates those with
 *   `new Function`, which the Content-Security-Policy does not allow.
 * - Put hx-* attributes on the element itself. htmx 4 does not inherit them from a parent.
 */
import htmx from 'htmx.org';
import { notifyError } from './elements/wego-toast-region.js';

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

  // CSRF: the same token and header name the other scripts use (WeGo.getCsrfToken)
  document.addEventListener('htmx:config:request', (event) => {
    const { headers } = event.detail.ctx.request;
    headers[WeGo.getCsrfHeader()] = WeGo.getCsrfToken();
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

  // No response at all: offline, timeout, connection dropped
  document.addEventListener('htmx:error', () => {
    notifyError(MESSAGES.network);
  });
}
