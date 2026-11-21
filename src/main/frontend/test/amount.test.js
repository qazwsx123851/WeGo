/**
 * Unit tests for lib/amount.js. Run with `npm test`.
 */
import test from 'node:test';
import assert from 'node:assert/strict';

import { caretAfter, currencySymbol, fractionDigits, plainValue, whenDone, whileTyping } from '../src/js/lib/amount.js';

test('fractionDigits: follows the currency; TWD is written without decimals', () => {
  assert.equal(fractionDigits('JPY'), 0);
  assert.equal(fractionDigits('KRW'), 0);
  assert.equal(fractionDigits('TWD'), 0);
  assert.equal(fractionDigits('USD'), 2);
  assert.equal(fractionDigits('EUR'), 2);
  assert.equal(fractionDigits('usd'), 2);
  // Unknown or missing: the common case
  assert.equal(fractionDigits('??'), 2);
  assert.equal(fractionDigits(undefined), 2);
});

test('currencySymbol: a short sign where there is one, else the code', () => {
  assert.equal(currencySymbol('TWD'), 'NT$');
  assert.equal(currencySymbol('JPY'), '¥');
  assert.equal(currencySymbol('usd'), '$');
  assert.equal(currencySymbol('CHF'), 'CHF');
});

test('whileTyping: groups thousands and drops what is not part of an amount', () => {
  assert.equal(whileTyping('', 0), '');
  assert.equal(whileTyping('4500', 0), '4,500');
  assert.equal(whileTyping('1234567', 0), '1,234,567');
  assert.equal(whileTyping('4,5abc0 0', 0), '4,500');
  // Full-width digits from a Chinese or Japanese keyboard
  assert.equal(whileTyping('４５００', 0), '4,500');
  assert.equal(whileTyping('１２．５', 2), '12.5');
  assert.equal(whileTyping('-12', 0), '12');
  assert.equal(whileTyping('007', 0), '7');
  assert.equal(whileTyping('0', 0), '0');
});

test('whileTyping: a currency without decimals takes no dot', () => {
  assert.equal(whileTyping('4500.', 0), '4,500');
  assert.equal(whileTyping('4500.75', 0), '4,500');
});

test('whileTyping: with decimals it keeps what was typed and never pads or rounds', () => {
  assert.equal(whileTyping('12', 2), '12');
  assert.equal(whileTyping('12.', 2), '12.');
  assert.equal(whileTyping('12.5', 2), '12.5');
  assert.equal(whileTyping('12.50', 2), '12.50');
  // More decimals than the currency has: cut, not rounded, while typing
  assert.equal(whileTyping('12.509', 2), '12.50');
  assert.equal(whileTyping('1234.5', 2), '1,234.5');
  // A second dot is ignored
  assert.equal(whileTyping('1.2.3', 2), '1.23');
  assert.equal(whileTyping('.', 2), '0.');
  assert.equal(whileTyping('.5', 2), '0.5');
});

test('whenDone: the final form for the currency', () => {
  assert.equal(whenDone('', 0), '');
  assert.equal(whenDone('', 2), '');
  assert.equal(whenDone('4,500', 0), '4,500');
  assert.equal(whenDone('12', 2), '12.00');
  assert.equal(whenDone('12.5', 2), '12.50');
  assert.equal(whenDone('1,234.5', 2), '1,234.50');
  assert.equal(whenDone('0.', 2), '0.00');
});

test('whenDone: rounds half up when more decimals were given than the currency has', () => {
  assert.equal(whenDone('12.505', 2), '12.51');
  assert.equal(whenDone('12.504', 2), '12.50');
  assert.equal(whenDone('0.999', 2), '1.00');
  assert.equal(whenDone('999.995', 2), '1,000.00');
  // Switching from USD to JPY with 12.50 in the field
  assert.equal(whenDone('12.50', 0), '13');
  assert.equal(whenDone('12.49', 0), '12');
  assert.equal(whenDone('999.5', 0), '1,000');
});

test('plainValue: what the server reads', () => {
  assert.equal(plainValue('', 2), '');
  assert.equal(plainValue('4,500', 0), '4500');
  assert.equal(plainValue('1,234.5', 2), '1234.50');
  assert.equal(plainValue('12', 2), '12.00');
  assert.equal(plainValue('.5', 2), '0.50');
  assert.equal(plainValue('007', 0), '7');
});

test('plainValue: exact for amounts a float cannot hold', () => {
  assert.equal(plainValue('0.1', 2), '0.10');
  assert.equal(plainValue('9007199254740993', 0), '9007199254740993');
  assert.equal(plainValue('1.005', 2), '1.01'); // 1.005 as a float rounds to 1.00
  assert.equal(plainValue('99999999999999999.995', 2), '100000000000000000.00');
});

test('caretAfter: the cursor stays behind the same typed characters', () => {
  // "4500|" → "4,500|"
  assert.equal(caretAfter('4,500', 4), 5);
  // "45|00" typed in the middle → "4,5|00"
  assert.equal(caretAfter('4,500', 2), 3);
  // At the very start
  assert.equal(caretAfter('4,500', 0), 0);
  // The dot counts as typed
  assert.equal(caretAfter('1,234.5', 5), 6);
  // More than there is: the end
  assert.equal(caretAfter('12', 9), 2);
});
