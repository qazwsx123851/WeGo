import { test } from 'node:test';
import assert from 'node:assert/strict';
import { timeZoneCookie } from '../src/js/lib/timezone.js';

test('writes the zone for a year, for the whole site', () => {
  assert.equal(timeZoneCookie('Asia/Tokyo', '', false), 'wego_tz=Asia/Tokyo; Path=/; Max-Age=31536000; SameSite=Lax');
});

test('marks the cookie Secure on https', () => {
  assert.match(timeZoneCookie('Asia/Tokyo', '', true), /; Secure$/);
});

test('writes nothing when the cookie already says so', () => {
  assert.equal(timeZoneCookie('Asia/Tokyo', 'theme=dark; wego_tz=Asia/Tokyo', false), null);
});

test('writes again when the reader has moved', () => {
  assert.match(timeZoneCookie('Europe/Paris', 'wego_tz=Asia/Tokyo', false), /^wego_tz=Europe\/Paris;/);
});

test('accepts the shapes zone names come in', () => {
  for (const zone of ['UTC', 'Etc/GMT+8', 'America/Argentina/Buenos_Aires', 'America/Port-au-Prince']) {
    assert.ok(timeZoneCookie(zone, '', false), zone);
  }
});

test('writes nothing for something that is not a zone name', () => {
  for (const zone of [undefined, '', 'Asia/Tokyo; Path=/evil', 'a b', 'x'.repeat(65)]) {
    assert.equal(timeZoneCookie(zone, '', false), null);
  }
});
