import { test } from 'node:test';
import assert from 'node:assert/strict';
import {
  MAX_LENGTH, countState, inlineParts, limitNote, problemFor, readReply, replyBlocks, sourceLinks,
} from '../src/js/lib/assistant-reply.js';

test('strong text is separated from the text around it', () => {
  assert.deepEqual(inlineParts('先去**淺草寺**再去**晴空塔**。'), [
    { text: '先去', strong: false },
    { text: '淺草寺', strong: true },
    { text: '再去', strong: false },
    { text: '晴空塔', strong: true },
    { text: '。', strong: false },
  ]);
  assert.deepEqual(inlineParts('沒有強調'), [{ text: '沒有強調', strong: false }]);
  assert.deepEqual(inlineParts('**只有一半'), [{ text: '**只有一半', strong: false }]);
  assert.deepEqual(inlineParts(''), []);
});

test('a reply is split into headings, paragraphs and lists', () => {
  const reply = ['## 午餐', '附近有兩家：', '- 一蘭拉麵', '* 敘敘苑', '', '走法', '1. 出站右轉', '2) 過馬路', '最後一行', '接著的一行'].join('\n');
  assert.deepEqual(replyBlocks(reply), [
    { kind: 'heading', line: '午餐' },
    { kind: 'text', line: '附近有兩家：' },
    { kind: 'bullets', items: ['一蘭拉麵', '敘敘苑'] },
    { kind: 'text', line: '走法' },
    { kind: 'steps', items: ['出站右轉', '過馬路'] },
    { kind: 'text', line: '最後一行\n接著的一行' },
  ]);
});

test('a blank line starts a new paragraph; nothing gives no blocks', () => {
  assert.deepEqual(replyBlocks('第一段\n\n\n第二段'), [
    { kind: 'text', line: '第一段' },
    { kind: 'text', line: '第二段' },
  ]);
  assert.deepEqual(replyBlocks(''), []);
  assert.deepEqual(replyBlocks(null), []);
});

test('markup in a reply stays text', () => {
  assert.deepEqual(replyBlocks('<img src=x onerror=alert(1)>'), [{ kind: 'text', line: '<img src=x onerror=alert(1)>' }]);
});

test('only http and https sources become links; a source without a title shows its host', () => {
  assert.deepEqual(
    sourceLinks([
      { title: '淺草寺', url: 'https://www.senso-ji.jp/about/' },
      { title: '', url: 'http://example.com/a?b=1' },
      { title: '壞的', url: 'javascript:alert(1)' },
      { title: '沒有網址' },
      { title: '不是網址', url: 'not a url' },
    ]),
    [
      { title: '淺草寺', href: 'https://www.senso-ji.jp/about/' },
      { title: 'example.com', href: 'http://example.com/a?b=1' },
    ]
  );
  assert.deepEqual(sourceLinks(null), []);
  assert.deepEqual(sourceLinks(undefined), []);
});

test('each failure says what happened; asking again is offered where it can help', () => {
  assert.equal(problemFor(429).again, true);
  assert.equal(problemFor('timeout').again, true);
  assert.equal(problemFor('offline').again, true);
  assert.equal(problemFor(500).again, true);
  assert.equal(problemFor(503).again, true);
  assert.equal(problemFor(403).again, false);
  assert.equal(problemFor(401).again, false);
  assert.equal(problemFor(400).again, false);
  const texts = [429, 'timeout', 'offline', 500, 403, 401, 400].map((status) => problemFor(status).text);
  assert.equal(new Set(texts).size, texts.length);
  assert.equal(problemFor(502).text, problemFor(500).text);
  // The server says so when the model took too long: the same words as our own timeout
  assert.deepEqual(problemFor(504), problemFor('timeout'));
  assert.equal(problemFor(503).text, problemFor(500).text);
});

test('the count warns from 70% and is at its limit from 90%', () => {
  assert.equal(countState(0), 'normal');
  assert.equal(countState(MAX_LENGTH * 0.7 - 1), 'normal');
  assert.equal(countState(MAX_LENGTH * 0.7), 'warning');
  assert.equal(countState(MAX_LENGTH * 0.9 - 1), 'warning');
  assert.equal(countState(MAX_LENGTH * 0.9), 'limit');
  assert.equal(countState(MAX_LENGTH), 'limit');
});

test('the demo says how many questions are left, and what to do when none are', () => {
  assert.equal(limitNote(3, 0), '範例行程可以問 3 個問題，還剩 3 個。');
  assert.equal(limitNote(3, 2), '範例行程可以問 3 個問題，還剩 1 個。');
  assert.match(limitNote(3, 3), /問完了。登入之後可以繼續問/);
  assert.match(limitNote(3, 7), /問完了/);
});

const delta = (text) => ({ event: 'delta', data: JSON.stringify({ text }) });

test('a streamed reply grows with each piece, in order', () => {
  const first = readReply({ text: '' }, [delta('午餐'), delta('可以去')]);
  assert.deepEqual(first, { text: '午餐可以去', end: null });

  const second = readReply(first, [delta('一蘭。\n')]);
  assert.deepEqual(second, { text: '午餐可以去一蘭。\n', end: null });
});

test('the end of a stream carries the whole reply and its sources', () => {
  const sources = [{ title: '一蘭', url: 'https://example.com/' }];
  const read = readReply({ text: '午餐' }, [delta('可以去一蘭。'), { event: 'done', data: JSON.stringify({ reply: '午餐可以去一蘭。', sources }) }]);
  assert.deepEqual(read.end, { reply: '午餐可以去一蘭。', sources });
});

test('an end that names no reply means: what arrived is the reply', () => {
  const read = readReply({ text: '好。' }, [{ event: 'done', data: '{}' }]);
  assert.equal(read.end.reply, '好。');
  assert.equal(readReply({ text: '好。' }, [{ event: 'done', data: 'not json' }]).end.reply, '好。');
});

test('a failure in the stream ends it with a status; what arrived is kept', () => {
  const read = readReply({ text: '午餐' }, [delta('可以'), { event: 'error', data: '{"status":504}' }, delta('不會讀到')]);
  assert.deepEqual(read, { text: '午餐可以', end: { status: 504 } });
  assert.equal(readReply({ text: '' }, [{ event: 'error', data: '' }]).end.status, 503);
});

test('events the page does not know, and pieces that are not text, change nothing', () => {
  const read = readReply({ text: '好' }, [{ event: 'ping', data: '{}' }, { event: 'delta', data: '{"text":7}' }, { event: 'delta', data: 'x' }]);
  assert.deepEqual(read, { text: '好', end: null });
});

test('a reply that stopped half-way says so, and can be asked again', () => {
  const problem = problemFor('interrupted');
  assert.equal(problem.again, true);
  assert.match(problem.text, /一半/);
  assert.notEqual(problem.text, problemFor('timeout').text);
});
