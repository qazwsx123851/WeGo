/**
 * The part of lib/share.js that needs no page: which addresses a share link opens.
 */

/**
 * Whether an address is a trip's: the only addresses a share link opens.
 * @param {string} address
 * @param {string} from the page's own address
 */
export function inSharedTrip(address, from) {
  try {
    const url = new URL(address, from);
    return url.origin === new URL(from).origin && /^\/(api\/)?trips\//.test(url.pathname);
  } catch {
    return false;
  }
}
