/**
 * Amounts of money as people type them (docs/ui-design-guide.md, section 6.2; used by
 * <wego-amount>).
 *
 * Three moments, three functions:
 * - while typing, `whileTyping` only removes what cannot be part of an amount and groups
 *   the thousands; it never rounds or pads, so the text does not jump under the cursor;
 * - on leaving the field, `whenDone` gives the amount its final form for the currency
 *   (¥4,500 · $12.50);
 * - for the server, `plainValue` gives the number without separators ("4500", "12.50").
 *
 * Everything here works on strings. Amounts never pass through a float, so 0.1 + 0.2
 * cannot happen here.
 */

/** Currencies written without decimals although ISO 4217 gives them two. */
const WHOLE_UNITS = new Set(['TWD']);

const SYMBOLS = { TWD: 'NT$', JPY: '¥', USD: '$', EUR: '€', KRW: '₩', GBP: '£', CNY: 'CN¥', HKD: 'HK$', THB: '฿' };

/**
 * How many decimal places amounts in `currency` are written with: 0 for JPY, KRW, TWD …,
 * 2 for USD, EUR …
 *
 * @param {string} currency ISO 4217 code
 * @returns {number}
 */
export function fractionDigits(currency) {
  const code = String(currency ?? '').toUpperCase();
  if (WHOLE_UNITS.has(code)) return 0;
  try {
    return new Intl.NumberFormat('en', { style: 'currency', currency: code }).resolvedOptions().maximumFractionDigits;
  } catch {
    // Not a currency code the runtime knows
    return 2;
  }
}

/**
 * The sign shown in front of the amount: NT$, ¥, $ … ; the code itself for a currency
 * without a short sign.
 *
 * @param {string} currency ISO 4217 code
 * @returns {string}
 */
export function currencySymbol(currency) {
  const code = String(currency ?? '').toUpperCase();
  return SYMBOLS[code] ?? code;
}

/** "1234567" → "1,234,567" */
function group(digits) {
  return digits.replace(/\B(?=(\d{3})+(?!\d))/g, ',');
}

/** Splits what was typed into whole and fraction digits; `fraction` is null without a dot. */
function parts(text) {
  // NFKC turns the full-width digits and dot of a Chinese or Japanese keyboard (４５００．５)
  // into the ordinary ones
  const cleaned = String(text ?? '')
    .normalize('NFKC')
    .replace(/[^\d.]/g, '');
  const dot = cleaned.indexOf('.');
  if (dot === -1) return { whole: cleaned, fraction: null };
  return { whole: cleaned.slice(0, dot), fraction: cleaned.slice(dot + 1).replace(/\./g, '') };
}

/** Removes leading zeros, keeping one digit: "007" → "7", "000" → "0", "" → "". */
function trimZeros(whole) {
  return whole.replace(/^0+(?=\d)/, '');
}

/**
 * The text to show while the amount is being typed.
 *
 * @param {string} text what is in the field now
 * @param {number} digits decimal places of the currency
 * @returns {string} digits grouped by thousands; a dot and at most `digits` decimals when
 *          the currency has decimals; "" when there is nothing
 */
export function whileTyping(text, digits) {
  const { whole, fraction } = parts(text);
  const grouped = group(trimZeros(whole));
  if (digits === 0 || fraction === null) return grouped;
  // "." alone becomes "0." so the amount reads as a number while it is typed
  return `${grouped || '0'}.${fraction.slice(0, digits)}`;
}

/**
 * The text to show once typing is over.
 *
 * @param {string} text what is in the field now
 * @param {number} digits decimal places of the currency
 * @returns {string} the amount with exactly `digits` decimals, rounded half up when more
 *          were typed; "" when there is nothing
 */
export function whenDone(text, digits) {
  const plain = plainValue(text, digits);
  if (plain === '') return '';
  const [whole, fraction] = plain.split('.');
  return fraction === undefined ? group(whole) : `${group(whole)}.${fraction}`;
}

/**
 * The amount as the server reads it: digits and, for a currency with decimals, a dot and
 * exactly that many decimals. No separators, no sign.
 *
 * @param {string} text what is in the field
 * @param {number} digits decimal places of the currency
 * @returns {string} e.g. "4500", "12.50"; "" when there is nothing
 */
export function plainValue(text, digits) {
  const { whole, fraction } = parts(text);
  if (whole === '' && !fraction) return '';

  let units = trimZeros(whole) || '0';
  let decimals = (fraction ?? '').padEnd(digits, '0');
  if (decimals.length > digits) {
    // Round half up on the first digit that is cut off, carrying through the string
    const roundUp = decimals[digits] >= '5';
    decimals = decimals.slice(0, digits);
    if (roundUp) {
      const bumped = (BigInt(units + decimals) + 1n).toString().padStart(digits + 1, '0');
      units = bumped.slice(0, bumped.length - digits);
      decimals = bumped.slice(bumped.length - digits);
    }
  }
  return digits === 0 ? units : `${units}.${decimals}`;
}

/**
 * Where the cursor belongs after the text was reformatted: behind the same number of
 * typed characters (digits and the dot) as before. Separators do not count.
 *
 * @param {string} formatted the text after formatting
 * @param {number} typedBefore how many digits and dots were left of the cursor
 * @returns {number} index in `formatted`
 */
export function caretAfter(formatted, typedBefore) {
  if (typedBefore <= 0) return 0;
  let seen = 0;
  for (let index = 0; index < formatted.length; index++) {
    if (/[\d.]/.test(formatted[index])) seen++;
    if (seen === typedBefore) return index + 1;
  }
  return formatted.length;
}
