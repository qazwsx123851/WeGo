/**
 * Date ranges as text: what <wego-date-range> shows under the calendar. Dates are ISO
 * strings (YYYY-MM-DD) and are never turned into local `Date`s, so a time zone cannot move
 * a day.
 */

const ISO = /^(\d{4})-(\d{2})-(\d{2})$/;

/** Days since 1970-01-01 for an ISO date, or NaN when the text is not a real date. */
function dayNumber(iso) {
  const match = ISO.exec(String(iso ?? ''));
  if (!match) return NaN;
  const [year, month, day] = [Number(match[1]), Number(match[2]), Number(match[3])];
  const time = Date.UTC(year, month - 1, day);
  const date = new Date(time);
  // Date.UTC rolls 02-30 over to March: that is not a date someone meant
  if (date.getUTCFullYear() !== year || date.getUTCMonth() !== month - 1 || date.getUTCDate() !== day) return NaN;
  return time / 86400000;
}

/**
 * @param {string} iso
 * @returns {boolean} true for a real calendar date written YYYY-MM-DD
 */
export function isDate(iso) {
  return !Number.isNaN(dayNumber(iso));
}

/**
 * The number of nights between two dates: 0 for the same day.
 *
 * @param {string} start ISO date
 * @param {string} end ISO date
 * @returns {number|null} null when either is not a date or the end is before the start
 */
export function nightsBetween(start, end) {
  const nights = dayNumber(end) - dayNumber(start);
  return Number.isNaN(nights) || nights < 0 ? null : nights;
}

/** "2026-04-10" → "04/10"; with the year: "2026/04/10" */
function short(iso, withYear) {
  const [, year, month, day] = ISO.exec(iso);
  return withYear ? `${year}/${month}/${day}` : `${month}/${day}`;
}

/**
 * A range the way the product writes it: 「04/10 – 04/13　4 天 3 夜」.
 *
 * @param {string} start ISO date
 * @param {string} end ISO date
 * @returns {string} "" when the range is not valid. The year is written when the range
 *          crosses into another year. One day is 「04/10　當天來回」.
 */
export function describeRange(start, end) {
  const nights = nightsBetween(start, end);
  if (nights === null) return '';
  const withYear = start.slice(0, 4) !== end.slice(0, 4);
  if (nights === 0) return `${short(start, withYear)}　當天來回`;
  return `${short(start, withYear)} – ${short(end, withYear)}　${nights + 1} 天 ${nights} 夜`;
}

/**
 * Splits the value of a range calendar ("2026-04-10/2026-04-13").
 *
 * @param {string} value
 * @returns {{start: string, end: string}|null} null unless both are dates in order
 */
export function parseRange(value) {
  const [start, end] = String(value ?? '').split('/');
  return nightsBetween(start, end) === null ? null : { start, end };
}
