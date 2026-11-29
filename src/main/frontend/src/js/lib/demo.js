/**
 * The demo trip is read-only (<body data-demo>, set by the layout).
 *
 * Its pages are the product's own templates, so they have the same forms and the same links
 * to adding and editing. Here every one of them is answered with the sign-in prompt before
 * anything is sent: the page stays exactly as it was. The server refuses the same requests
 * (DemoWriteFilter.java) for a browser where this script did not run.
 *
 * What counts as a write is lib/block-writes.js's: a form that is not a GET, a link to
 * adding or editing — here, those that lead to an address under /demo/.
 */
import { confirm } from '../elements/wego-dialog.js';
import { blockWrites } from './block-writes.js';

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
    return url.origin === window.location.origin && url.pathname.startsWith('/demo/');
  } catch {
    return false;
  }
}

export function setupDemo() {
  if (!document.body.hasAttribute('data-demo')) return;

  blockWrites({ concerns: inDemo, explain: (from) => promptToSignIn(from) });

  // The server refused a write that got through (HX-Trigger from DemoWriteFilter)
  document.addEventListener('wego:demo-prompt', () => promptToSignIn());
}
