/**
 * Whether the page is, right now, one that cannot reach the server: shown from the device,
 * or left without a connection (lib/offline.js decides; this only holds the answer, so
 * that modules which must not depend on that one can ask).
 */
let offline = false;

/** @returns {boolean} */
export function isOffline() {
  return offline;
}

/** @param {boolean} value */
export function setOffline(value) {
  offline = value;
}
