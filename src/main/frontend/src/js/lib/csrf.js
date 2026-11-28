/**
 * The CSRF token of this page, for requests made in script.
 *
 * The layout writes it into the head (fragments/head.html):
 *   <meta name="_csrf" content="…">  <meta name="_csrf_header" content="X-XSRF-TOKEN">
 * A page that failed before it reached the security filters has neither; a request from
 * such a page goes out without the header and the server refuses it, which is the right
 * outcome there.
 */
const read = (name, root) => root.querySelector(`meta[name="${name}"]`)?.getAttribute('content') || null;

/**
 * The header to send with a request that changes something.
 *
 * @param {ParentNode} [root=document] where to look for the two meta elements
 * @returns {Record<string, string>} `{ [headerName]: token }`, or `{}` when the page has no token
 */
export function csrfHeaders(root = document) {
  const token = read('_csrf', root);
  if (!token) return {};
  return { [read('_csrf_header', root) || 'X-CSRF-TOKEN']: token };
}
