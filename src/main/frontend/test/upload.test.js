/**
 * Unit tests for what the upload form checks before sending and says while sending
 * (lib/upload.js). Run with `npm test`.
 */
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { MAX_BYTES, canShowPdf, percentOf, problemWith, progressText } from '../src/js/lib/upload.js';

test('no file, or an empty one: nothing to send', () => {
  assert.equal(problemWith(null), 'none');
  assert.equal(problemWith(undefined), 'none');
  assert.equal(problemWith({ name: 'a.pdf', size: 0, type: 'application/pdf' }), 'none');
});

test('the four formats the server takes can be sent', () => {
  for (const [name, type] of [['a.pdf', 'application/pdf'], ['a.jpg', 'image/jpeg'], ['a.png', 'image/png'], ['a.heic', 'image/heic']]) {
    assert.equal(problemWith({ name, size: 1000, type }), null, name);
  }
});

test('another format is refused, whatever the file is called', () => {
  assert.equal(problemWith({ name: 'a.gif', size: 1000, type: 'image/gif' }), 'format');
  assert.equal(problemWith({ name: 'a.webp', size: 1000, type: 'image/webp' }), 'format');
  assert.equal(problemWith({ name: 'ticket.pdf', size: 1000, type: 'text/html' }), 'format');
});

test('a file whose type the browser does not know goes by its name', () => {
  assert.equal(problemWith({ name: 'IMG_0012.HEIC', size: 1000, type: '' }), null);
  assert.equal(problemWith({ name: 'notes.txt', size: 1000, type: '' }), 'format');
  assert.equal(problemWith({ name: 'noextension', size: 1000, type: '' }), 'format');
});

test('exactly 10 MB can be sent, one byte more cannot', () => {
  assert.equal(problemWith({ name: 'a.pdf', size: MAX_BYTES, type: 'application/pdf' }), null);
  assert.equal(problemWith({ name: 'a.pdf', size: MAX_BYTES + 1, type: 'application/pdf' }), 'large');
});

test('a wrong format is said before a wrong size', () => {
  assert.equal(problemWith({ name: 'a.gif', size: MAX_BYTES + 1, type: 'image/gif' }), 'format');
});

test('the share sent is whole, and 100 only when everything is sent', () => {
  assert.equal(percentOf(0, 1000), 0);
  assert.equal(percentOf(425, 1000), 42);
  assert.equal(percentOf(999, 1000), 99);
  assert.equal(percentOf(1000, 1000), 100);
  assert.equal(percentOf(10, 0), 0);
});

test('what the form says under the bar', () => {
  assert.equal(progressText('sending', 42), '上傳中 42%');
  assert.equal(progressText('storing', 100), '已經送出，正在存檔…');
  assert.equal(progressText('done', 100), '上傳完成');
});

test('a PDF is shown in the page unless the browser says it has no viewer', () => {
  assert.equal(canShowPdf({ pdfViewerEnabled: true }), true);
  assert.equal(canShowPdf({ pdfViewerEnabled: false }), false);
  assert.equal(canShowPdf({}), true);
});
