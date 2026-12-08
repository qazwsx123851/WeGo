/**
 * A trip read through its share link can only be read (<body data-share>, set by the
 * layout; ShareViewAdvice.java).
 *
 * The pages leave out what such a reader may not do, and the server refuses whatever is
 * sent anyway (ShareViewerFilter.java). This is for what is left in between: a form or a
 * link to adding or editing that a page still shows is answered here, before anything is
 * sent, with a notification that says why.
 *
 * What counts as a write is lib/block-writes.js's: a form that is not a GET, a link to
 * adding or editing — here, those that lead to a trip's address.
 */
import { toast } from '../elements/wego-toast-region.js';
import { blockWrites } from './block-writes.js';
import { inSharedTrip } from './share-core.js';

function explain() {
  toast({ type: 'warning', title: '這個行程只能看', message: '這是分享給你的行程，不能修改。' });
}

export function setupShare() {
  if (!document.body.hasAttribute('data-share')) return;

  blockWrites({ concerns: (address) => inSharedTrip(address, window.location.href), explain });

  // The server refused a write that got through (HX-Trigger from ShareViewerFilter)
  document.addEventListener('wego:share-prompt', explain);
}
