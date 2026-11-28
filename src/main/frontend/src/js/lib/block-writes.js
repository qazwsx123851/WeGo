/**
 * Answers every attempt to change something with an explanation, before anything is sent:
 * the page stays exactly as it was. Used where a page is shown that cannot be written to —
 * the sample trip (lib/demo.js) and a page read without a connection (lib/offline.js).
 *
 * What counts as a write:
 * - a form that is not a GET;
 * - a link whose address ends in new, create, edit, duplicate, upload or optimize.
 * Nothing is marked in the templates: a new form or a new link to adding or editing is
 * covered because of what it is and where it leads.
 */

export const WRITE_ADDRESS = /\/(new|create|edit|duplicate|upload|optimize)\/?$/;

function stop(event) {
  event.preventDefault();
  event.stopImmediatePropagation();
}

/**
 * @param {object} options
 * @param {(address: string) => boolean} options.concerns whether a write to this address
 *        is refused now (asked each time: the answer may change while the page is open)
 * @param {(from: Element|null) => void} options.explain tells the reader why; `from` is
 *        what they used
 */
export function blockWrites({ concerns, explain }) {
  // Capturing, on the document: before htmx or any other script sees the event
  document.addEventListener(
    'submit',
    (event) => {
      const form = event.target;
      if (!(form instanceof HTMLFormElement)) return;
      const submitter = event.submitter;
      const method = (submitter?.getAttribute('formmethod') ?? form.getAttribute('method') ?? 'get').toLowerCase();
      if (method === 'get' || !concerns(submitter?.getAttribute('formaction') ?? form.action)) return;
      stop(event);
      explain(submitter ?? null);
    },
    true,
  );

  document.addEventListener(
    'click',
    (event) => {
      const link = event.target.closest?.('a[href]');
      if (!link) return;
      let path;
      try {
        path = new URL(link.href, window.location.href).pathname;
      } catch {
        return;
      }
      if (!WRITE_ADDRESS.test(path) || !concerns(link.href)) return;
      stop(event);
      explain(link);
    },
    true,
  );
}
