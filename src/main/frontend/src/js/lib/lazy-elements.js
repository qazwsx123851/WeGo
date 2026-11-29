/**
 * Elements whose code is not in the bundle every page loads.
 *
 * Dragging (SortableJS) and the calendar (Cally) are the two heaviest parts of the script
 * and most pages use neither. Each is its own file (sortable.entry.js, date-range.entry.js);
 * it is fetched the first time a page shows the element — when it loads, or when a sheet
 * or an htmx swap brings one in.
 *
 * Where the file is: the layout writes its address in the head, with the content hash
 * Spring adds (fragments/head.html):
 *   <meta name="wego-module-sortable" content="/js/dist/sortable-3f2a….js">
 *
 * When a file cannot be fetched the element stays what the server rendered: two native
 * date fields that work as they are; a list in its order, which cannot be rearranged until
 * the file arrives. The next time such an element appears the file is asked for again.
 */

/** Element name → the file that defines it (the `name` in `wego-module-<name>`). */
export const LAZY_ELEMENTS = Object.freeze({
  'wego-sortable': 'sortable',
  'wego-date-range': 'date-range',
});

/**
 * The files a page needs now: one for each kind of lazy element that is on the page and
 * has not been defined yet.
 *
 * @param {ParentNode} root where to look
 * @param {Record<string, string>} [elements] element name → file name
 * @returns {string[]} file names, each once
 */
export function filesNeeded(root, elements = LAZY_ELEMENTS) {
  return Object.entries(elements)
    .filter(([tag]) => root.querySelector(`${tag}:not(:defined)`))
    .map(([, file]) => file);
}

/**
 * The address of a file, as the layout wrote it.
 *
 * @param {string} file the name, e.g. 'sortable'
 * @param {ParentNode} [root=document]
 * @returns {string|null} null when the page does not name it
 */
export function addressOf(file, root = document) {
  return root.querySelector(`meta[name="wego-module-${file}"]`)?.getAttribute('content') || null;
}

/**
 * Fetches each file once, however many times it is asked for; a file that failed is asked
 * for again the next time.
 *
 * A browser remembers that importing an address failed and answers the next `import()` of
 * the same address with the same failure, without asking the server. So another attempt
 * uses another address: the same file with `?retry=1`, `?retry=2` … (the server ignores it).
 *
 * @param {(address: string) => Promise<unknown>} load fetches and runs a module
 * @param {(file: string) => string|null} address where a file is
 * @returns {(file: string) => Promise<boolean>} resolves to whether the file is loaded
 */
export function onceLoader(load, address) {
  const asked = new Map();
  const failures = new Map();
  return (file) => {
    if (!asked.has(file)) {
      const url = address(file);
      const failed = failures.get(file) ?? 0;
      const attempt = url
        ? Promise.resolve()
            .then(() => load(failed ? `${url}${url.includes('?') ? '&' : '?'}retry=${failed}` : url))
            .then(
              () => true,
              () => {
                asked.delete(file);
                failures.set(file, failed + 1);
                return false;
              },
            )
        : Promise.resolve(false);
      asked.set(file, attempt);
    }
    return asked.get(file);
  };
}

/**
 * Loads what the page needs now and keeps watching for elements that arrive later.
 *
 * @param {object} [options]
 * @param {Document} [options.root=document]
 * @param {(address: string) => Promise<unknown>} [options.load] default: `import()`
 * @param {CustomElementRegistry} [options.registry=customElements]
 * @returns {Promise<void>} settles when the elements on the page now are defined, or their
 *          file failed. Never rejects.
 */
export function setupLazyElements({ root = document, load = (address) => import(address), registry = customElements } = {}) {
  const fetchOnce = onceLoader(load, (file) => addressOf(file, root));
  const check = () => Promise.all(filesNeeded(root).map(fetchOnce)).then(() => {});

  // A sheet's content, an htmx swap, a fragment placed by a page's own script: whatever
  // adds elements, the list of what is needed is read again (one native selector per kind).
  // Once every kind is defined there is nothing left to wait for and the watching stops.
  let queued = false;
  const observer = new MutationObserver(() => {
    if (queued) return;
    queued = true;
    queueMicrotask(async () => {
      await check();
      queued = false;
      if (Object.keys(LAZY_ELEMENTS).every((tag) => registry.get(tag))) observer.disconnect();
    });
  });
  observer.observe(root.documentElement, { childList: true, subtree: true });

  return check();
}
