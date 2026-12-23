/**
 * What a reply of the assistant says, and what to say about a question: text in, plain
 * values out. Nothing here touches the page, so it is tested on its own
 * (test/assistant.test.js). The page is lib/assistant-messages.js; sending is
 * lib/assistant-transport.js.
 */
import { eventJson } from './sse.js';

export const MAX_LENGTH = 500;

/**
 * A line of a reply as runs of plain and strong text (`**strong**`).
 *
 * @param {string} line
 * @returns {{ text: string, strong: boolean }[]}
 */
export function inlineParts(line) {
  const parts = [];
  let rest = line;
  for (;;) {
    const found = /\*\*(.+?)\*\*/.exec(rest);
    if (!found) break;
    if (found.index > 0) parts.push({ text: rest.slice(0, found.index), strong: false });
    parts.push({ text: found[1], strong: true });
    rest = rest.slice(found.index + found[0].length);
  }
  if (rest) parts.push({ text: rest, strong: false });
  return parts;
}

/**
 * A reply as blocks: the model answers in a small part of Markdown (headings, lists,
 * strong text). Nothing of the reply is ever treated as HTML.
 *
 * @param {string} text
 * @returns {({ kind: 'heading' | 'text', line: string } | { kind: 'bullets' | 'steps', items: string[] })[]}
 */
export function replyBlocks(text) {
  const blocks = [];
  let list = null;
  let paragraph = null;
  for (const raw of String(text ?? '').split('\n')) {
    const line = raw.trimEnd();
    const bullet = /^\s*[-*]\s+(.*)$/.exec(line);
    const step = /^\s*\d+[.)]\s+(.*)$/.exec(line);
    if (bullet || step) {
      const kind = bullet ? 'bullets' : 'steps';
      if (list?.kind !== kind) {
        list = { kind, items: [] };
        blocks.push(list);
      }
      list.items.push((bullet ?? step)[1]);
      paragraph = null;
      continue;
    }
    list = null;
    if (line.trim() === '') {
      paragraph = null;
      continue;
    }
    const heading = /^#{1,6}\s+(.*)$/.exec(line);
    if (heading) {
      blocks.push({ kind: 'heading', line: heading[1] });
      paragraph = null;
    } else if (paragraph) {
      paragraph.line += `\n${line}`;
    } else {
      paragraph = { kind: 'text', line };
      blocks.push(paragraph);
    }
  }
  return blocks;
}

/**
 * The sources of a reply that can be linked to: http and https only.
 *
 * @param {{ title?: string, url?: string }[] | null | undefined} sources
 * @returns {{ title: string, href: string }[]}
 */
export function sourceLinks(sources) {
  const links = [];
  for (const source of sources ?? []) {
    let url;
    try {
      url = new URL(source?.url ?? '');
    } catch {
      continue;
    }
    if (url.protocol !== 'http:' && url.protocol !== 'https:') continue;
    links.push({ title: source.title?.trim() || url.hostname, href: url.href });
  }
  return links;
}

/**
 * What to say when a question got no reply, and whether asking again can help.
 *
 * @param {number | 'timeout' | 'offline' | 'interrupted'} status the response's status, or
 *        why there was none; 'interrupted' when a reply stopped half-way
 * @returns {{ text: string, again: boolean }}
 */
export function problemFor(status) {
  if (status === 'interrupted') return { text: '回覆到一半就斷了，上面不是完整的回答。', again: true };
  if (status === 'timeout' || status === 504) return { text: '等了很久都沒有回覆。', again: true };
  if (status === 'offline') return { text: '連不上網路，問題沒有送出去。', again: true };
  if (status === 429) return { text: '問得太快了，等一下再問。', again: true };
  if (status === 403) return { text: '你不在這個行程裡，助手沒辦法回答。', again: false };
  if (status === 401) return { text: '登入已經過期，重新登入之後再問。', again: false };
  if (status === 400) return { text: '這個問題送不出去。換個說法，或寫短一點。', again: false };
  return { text: '助手現在沒辦法回答，等一下再試。', again: true };
}

/**
 * How close the text is to the longest a question can be.
 *
 * @param {number} length
 * @returns {'normal' | 'warning' | 'limit'}
 */
export function countState(length) {
  if (length >= MAX_LENGTH * 0.9) return 'limit';
  if (length >= MAX_LENGTH * 0.7) return 'warning';
  return 'normal';
}

/**
 * What the demo says about its questions.
 *
 * @param {number} limit how many the demo answers
 * @param {number} asked how many were answered
 */
export function limitNote(limit, asked) {
  const left = Math.max(0, limit - asked);
  return left > 0
    ? `範例行程可以問 ${limit} 個問題，還剩 ${left} 個。`
    : `範例行程的 ${limit} 個問題問完了。登入之後可以繼續問，助手會依你自己的行程回答。`;
}

/**
 * What a streamed reply says so far, from the events that have arrived.
 *
 * @param {{ text: string }} state the text so far
 * @param {{ event: string, data: string }[]} events in order
 * @returns {{ text: string, end: null | { reply: string, sources?: object[] } | { status: number } }}
 *          the text with the new pieces; `end` once the stream said it is over — with the
 *          whole reply, or with the status of a failure
 */
export function readReply(state, events) {
  let text = state.text;
  for (const event of events) {
    const data = eventJson(event);
    if (event.event === 'delta' && typeof data?.text === 'string') {
      text += data.text;
    } else if (event.event === 'done') {
      return { text, end: { reply: typeof data?.reply === 'string' && data.reply ? data.reply : text, sources: data?.sources } };
    } else if (event.event === 'error') {
      return { text, end: { status: Number(data?.status) || 503 } };
    }
  }
  return { text, end: null };
}
