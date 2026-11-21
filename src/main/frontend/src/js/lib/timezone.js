/**
 * Tells the server which time zone the reader is in, in the cookie `wego_tz`.
 *
 * A trip stores days, not moments, so "today" — has the trip started, is this todo overdue —
 * depends on where the reader is. The server reads the cookie (ViewerTime.java) and falls
 * back to Taipei time without it, which is what the very first page of a visit gets.
 */
const NAME = 'wego_tz';
const ONE_YEAR_S = 365 * 24 * 60 * 60;
/** What an IANA zone name looks like: Asia/Taipei, America/Argentina/Buenos_Aires, Etc/GMT+8 */
const ZONE = /^[A-Za-z0-9_+\-/]{1,64}$/;

/**
 * The cookie to write for a zone, or null when the cookie already says so or the zone is
 * not a zone name.
 *
 * @param {string|undefined} zone the browser's time zone
 * @param {string} cookies the current `document.cookie`
 * @param {boolean} secure the page is served over https
 * @returns {string|null}
 */
export function timeZoneCookie(zone, cookies, secure) {
  if (!zone || !ZONE.test(zone)) return null;
  if (cookies.split('; ').includes(`${NAME}=${zone}`)) return null;
  return `${NAME}=${zone}; Path=/; Max-Age=${ONE_YEAR_S}; SameSite=Lax${secure ? '; Secure' : ''}`;
}

export function rememberTimeZone() {
  let zone;
  try {
    zone = Intl.DateTimeFormat().resolvedOptions().timeZone;
  } catch {
    return;
  }
  const cookie = timeZoneCookie(zone, document.cookie, window.location.protocol === 'https:');
  if (cookie) document.cookie = cookie;
}
