/**
 * The demo trip is read-only (<body data-demo>, set by the layout).
 *
 * Its pages are the product's own templates, so they have the same forms and the same links
 * to adding and editing. Here every one of them is answered with the sign-in prompt before
 * anything is sent: the page stays exactly as it was. The server refuses the same requests
 * (DemoWriteFilter.java) for a browser where this script did not run.
 *
 * What counts as a write:
 * - a form that is not a GET and goes to an address under /demo/;
 * - a link under /demo/ whose address ends in new, create, edit, duplicate, upload or
 *   optimize;
 * - an element marked `data-demo-cta` — on a page that does not carry the older prompt
 *   (templates/demo/fragments/cta-modal.html, static/js/demo.js), which handles those itself.
 */
import { confirm } from '../elements/wego-dialog.js';

const WRITE_ADDRESS = /\/(new|create|edit|duplicate|upload|optimize)\/?$/;

let asking = false;

/**
 * Shows the sign-in prompt; 登入 leads to the login page.
 * @param {Element|null} [from] where focus returns when the prompt is dismissed
 */
export async function promptToSignIn(from = null) {
  if (asking) return;
  asking = true;
  const signIn = await confirm({
    title: '登入之後就能編輯',
    message: '這是範例行程，內容不會被更改。登入之後可以建立自己的行程，邀朋友一起排。',
    confirmLabel: '登入',
    cancelLabel: '繼續看範例',
    from,
  });
  asking = false;
  if (signIn) window.location.assign('/login');
}

function inDemo(address) {
  try {
    const url = new URL(address, window.location.href);
    return url.origin === window.location.origin && url.pathname.startsWith('/demo/') ? url : null;
  } catch {
    return null;
  }
}

function stop(event) {
  event.preventDefault();
  event.stopImmediatePropagation();
}

export function setupDemo() {
  if (!document.body.hasAttribute('data-demo')) return;

  // Capturing, on the document: before htmx or any other script sees the event
  document.addEventListener(
    'submit',
    (event) => {
      const form = event.target;
      if (!(form instanceof HTMLFormElement)) return;
      const submitter = event.submitter;
      const method = (submitter?.getAttribute('formmethod') ?? form.getAttribute('method') ?? 'get').toLowerCase();
      if (method === 'get' || !inDemo(submitter?.getAttribute('formaction') ?? form.action)) return;
      stop(event);
      promptToSignIn(submitter ?? null);
    },
    true
  );

  document.addEventListener(
    'click',
    (event) => {
      const marked = event.target.closest?.('[data-demo-cta]');
      if (marked) {
        if (document.getElementById('cta-modal')) return; // the older prompt is on this page
        stop(event);
        promptToSignIn(marked);
        return;
      }
      const link = event.target.closest?.('a[href]');
      if (!link) return;
      const url = inDemo(link.href);
      if (!url || !WRITE_ADDRESS.test(url.pathname)) return;
      stop(event);
      promptToSignIn(link);
    },
    true
  );

  // The server refused a write that got through (HX-Trigger from DemoWriteFilter)
  document.addEventListener('wego:demo-prompt', () => promptToSignIn());
}
