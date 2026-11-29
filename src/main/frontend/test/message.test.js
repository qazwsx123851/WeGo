/**
 * Unit tests for lib/message.js. Run with `npm test`.
 */
import test from 'node:test';
import assert from 'node:assert/strict';

import { splitMessage } from '../src/js/lib/message.js';

test('splitMessage: one sentence is the title, with nothing after it', () => {
  assert.deepEqual(splitMessage('景點已更新'), { title: '景點已更新', message: '' });
  assert.deepEqual(splitMessage('登入已過期，請重新登入後再試一次。'), {
    title: '登入已過期，請重新登入後再試一次。',
    message: '',
  });
});

test('splitMessage: the first sentence is the title (without its full stop), the rest is the message', () => {
  assert.deepEqual(splitMessage('找不到這筆資料，可能已被其他成員刪除。請重新整理頁面。'), {
    title: '找不到這筆資料，可能已被其他成員刪除',
    message: '請重新整理頁面。',
  });
  assert.deepEqual(splitMessage('無法更新待辦。連線中斷，已還原。請再試一次。'), {
    title: '無法更新待辦',
    message: '連線中斷，已還原。請再試一次。',
  });
  assert.deepEqual(splitMessage('上傳失敗！請稍後再試'), { title: '上傳失敗！', message: '請稍後再試' });
});

test('splitMessage: an ASCII full stop ends a sentence only when a space follows', () => {
  assert.deepEqual(splitMessage('Saved. Reload to see it.'), { title: 'Saved', message: 'Reload to see it.' });
  assert.deepEqual(splitMessage('檔案大小超過 1.5MB 限制'), { title: '檔案大小超過 1.5MB 限制', message: '' });
  assert.deepEqual(splitMessage('report.pdf 已上傳'), { title: 'report.pdf 已上傳', message: '' });
});

test('splitMessage: trims, and copes with empty or missing text', () => {
  assert.deepEqual(splitMessage('  已儲存。  '), { title: '已儲存。', message: '' });
  assert.deepEqual(splitMessage(''), { title: '', message: '' });
  assert.deepEqual(splitMessage(undefined), { title: '', message: '' });
  assert.deepEqual(splitMessage(null), { title: '', message: '' });
});
