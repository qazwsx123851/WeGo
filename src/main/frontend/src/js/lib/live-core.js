/**
 * Other people's changes on an open page: the parts that need no page (lib/live.js has the
 * rest). A trip page is told "this part of the trip was changed" (ADR-008); these say
 * whether that concerns the page, and what to tell the reader.
 */

/** The header that names the tab a request comes from (TripEventsController.TAB_HEADER). */
export const TAB_HEADER = 'X-WeGo-Tab';

/** Every part of the page: said when the page finds it has missed something. */
export const EVERYTHING = '*';

const NAMES = {
  route: '路線',
  expenses: '花費',
  todos: '待辦',
  documents: '文件',
  members: '成員',
  trip: '行程',
};

/**
 * A name for this tab, so the server can leave it out when it tells the others about a
 * change this tab made.
 *
 * @param {(bytes: Uint8Array) => Uint8Array} [fill] fills the array with random bytes
 * @returns {string} 16 characters out of 0-9 and a-f
 */
export function newTabId(fill = (bytes) => globalThis.crypto.getRandomValues(bytes)) {
  return [...fill(new Uint8Array(8))].map((byte) => byte.toString(16).padStart(2, '0')).join('');
}

/**
 * @param {string|null|undefined} text the value of data-live-area: "route trip"
 * @returns {Set<string>}
 */
export function areasOf(text) {
  return new Set((text ?? '').split(/\s+/).filter(Boolean));
}

/**
 * @param {Set<string>} shown the parts a page shows
 * @param {string} area the part that was changed, or EVERYTHING
 * @returns {boolean} the page shows it
 */
export function concerns(shown, area) {
  return shown.size > 0 && (area === EVERYTHING || shown.has(area));
}

/**
 * @param {string|null|undefined} known the trip's position the page last heard of
 * @param {string|null|undefined} now the position the server just said
 * @returns {boolean} something changed that the page was not told about
 */
export function missedSomething(known, now) {
  return Boolean(known) && Boolean(now) && known !== now;
}

/**
 * The changes a page has been told about and has not yet fetched.
 */
export function createPending() {
  let areas = new Set();
  let names = new Set();
  let unnamed = false;
  return {
    /**
     * @param {string} area
     * @param {string} [by] who changed it; '' when not known
     */
    add(area, by = '') {
      areas.add(area);
      if (by) names.add(by);
      else unnamed = true;
    },
    get empty() {
      return areas.size === 0;
    },
    /**
     * Hands over what has gathered, and starts again from nothing.
     *
     * @returns {{areas: string[], by: string}} `by` is a name only when one person, and
     *          nobody unknown, made all of the changes
     */
    take() {
      const taken = { areas: [...areas], by: names.size === 1 && !unnamed ? [...names][0] : '' };
      areas = new Set();
      names = new Set();
      unnamed = false;
      return taken;
    },
  };
}

/**
 * What to tell the reader after the page has been brought up to date.
 *
 * @param {string[]} areas what was changed
 * @param {string} by who changed it, or ''
 * @returns {string} 「阿哲剛改了路線」「有人剛改了花費、待辦」「這一頁剛更新了」
 */
export function sentenceFor(areas, by) {
  const parts = [...new Set(areas)].map((area) => NAMES[area]).filter(Boolean);
  if (parts.length === 0 || areas.includes(EVERYTHING)) return '這一頁剛更新了';
  return `${by || '有人'}剛改了${parts.join('、')}`;
}

/**
 * What to tell the reader while the page is not brought up to date, because they are in
 * the middle of something.
 *
 * @param {string} by who changed it, or ''
 * @returns {string}
 */
export function noteFor(by) {
  return `${by || '有人'}剛改過這一頁。`;
}
