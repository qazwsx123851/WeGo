/**
 * What can be said about a file before it is sent, about an upload while it runs, and
 * about showing a document. Nothing here touches the page, so it is tested on its own (test/upload.test.js).
 *
 * The limits are the server's (DocumentService): 10 MB; PDF, JPEG, PNG, HEIC. The server
 * checks again, and looks at the content as well.
 */

export const MAX_BYTES = 10 * 1024 * 1024;

const TYPES = new Set(['application/pdf', 'image/jpeg', 'image/png', 'image/heic']);
const EXTENSION = /\.(pdf|jpe?g|png|heic)$/i;

/**
 * @param {{name: string, size: number, type: string}|null|undefined} file what the file input holds
 * @returns {'none'|'large'|'format'|null} what is wrong with it; null when it can be sent
 */
export function problemWith(file) {
  if (!file || file.size === 0) return 'none';
  // Some browsers do not know a HEIC file's type; then its name has to tell
  const known = file.type ? TYPES.has(file.type.toLowerCase()) : EXTENSION.test(file.name ?? '');
  if (!known) return 'format';
  if (file.size > MAX_BYTES) return 'large';
  return null;
}

/**
 * @param {number} sent bytes sent so far
 * @param {number} total bytes to send
 * @returns {number} 0 … 100, whole; 99 at most until everything is sent
 */
export function percentOf(sent, total) {
  if (!(total > 0)) return 0;
  if (sent >= total) return 100;
  return Math.min(99, Math.max(0, Math.floor((sent / total) * 100)));
}

/**
 * @param {'sending'|'storing'|'done'} state
 * @param {number} percent
 * @returns {string} what the form says under the bar
 */
export function progressText(state, percent) {
  if (state === 'done') return '上傳完成';
  if (state === 'storing') return '已經送出，正在存檔…';
  return `上傳中 ${percent}%`;
}

/**
 * Whether the browser shows a PDF inside a page (in a frame).
 *
 * @param {{pdfViewerEnabled?: boolean}} browser `navigator`
 * @returns {boolean} false only when the browser says it has no PDF viewer; a browser too
 *          old to say is taken to have one (desktop browsers of that age did)
 */
export function canShowPdf(browser) {
  return browser?.pdfViewerEnabled !== false;
}
