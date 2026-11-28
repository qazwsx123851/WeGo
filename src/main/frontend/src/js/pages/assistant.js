/**
 * The travel assistant (templates/fragments/assistant.html): a sheet on the pages of a
 * trip, opened from the page header.
 *
 * The same module serves a trip and the demo trip. What differs is on the element:
 * `data-endpoint` (where a question goes) and `data-limit` (the demo answers a fixed number
 * of questions per visit; the server counts them too and answers 429 after that).
 *
 * A conversation lives in the page: it is gone when the page is left.
 *
 * - While a question is on its way the log is `aria-busy` and shows a waiting message; the
 *   field stays usable, a second question waits for the answer to the first.
 * - A reply is shown as it arrives: the server sends it while the model writes it
 *   (`<endpoint>/stream`, server-sent events), and what has arrived is on the page. Nothing
 *   is typed out letter by letter to look busy. The log stays `aria-busy` until the reply
 *   is complete, so a screen reader reads it once, whole.
 * - When the stream cannot be had (the feature is off, the server does not know it, the
 *   browser cannot read one) the question goes to the endpoint that answers in one piece.
 * - A failure is a message in the log that says what happened, with a way to ask again
 *   where asking again can help. The text is ours; the server's is not shown. What had
 *   arrived of a reply stays on the page.
 */
import { csrfHeaders } from '../lib/csrf.js';
import { featureOn } from '../lib/features.js';
import { icon } from '../lib/icon.js';
import { eventJson, takeEvents } from '../lib/sse.js';

export const MAX_LENGTH = 500;
/** The longest wait for the reply to start, and between two pieces of it. */
const IDLE_MS = 35000;
const ASKED_KEY = 'wego_demo_asked';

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

function spoken(text) {
  const span = document.createElement('span');
  span.className = 'sr-only';
  span.textContent = text;
  return span;
}

function withInline(element, line) {
  for (const part of inlineParts(line)) {
    if (part.strong) {
      const strong = document.createElement('strong');
      strong.textContent = part.text;
      element.appendChild(strong);
    } else {
      element.appendChild(document.createTextNode(part.text));
    }
  }
  return element;
}

function message(kind, testid) {
  const item = document.createElement('div');
  item.className = `ui-chat__msg ui-chat__msg--${kind}`;
  item.dataset.testid = testid;
  return item;
}

function userMessage(text) {
  const item = message('user', 'chat-message-user');
  item.appendChild(spoken('你問：'));
  const body = document.createElement('p');
  body.textContent = text;
  item.appendChild(body);
  return item;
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

function replyMessage(text, sources) {
  return fillReply(message('bot', 'chat-message-bot'), text, sources);
}

/** Puts a reply into its message; used again each time more of it has arrived. */
function fillReply(item, text, sources) {
  item.replaceChildren(spoken('助手：'));
  for (const block of replyBlocks(text)) {
    if (block.kind === 'heading') {
      const heading = withInline(document.createElement('p'), block.line);
      heading.className = 'ui-chat__heading';
      item.appendChild(heading);
    } else if (block.kind === 'text') {
      item.appendChild(withInline(document.createElement('p'), block.line));
    } else {
      const list = document.createElement(block.kind === 'steps' ? 'ol' : 'ul');
      for (const line of block.items) list.appendChild(withInline(document.createElement('li'), line));
      item.appendChild(list);
    }
  }
  const links = sourceLinks(sources);
  if (links.length > 0) {
    const list = document.createElement('ul');
    list.className = 'ui-chat__sources';
    list.dataset.testid = 'chat-sources';
    list.setAttribute('aria-label', '資料來源');
    for (const link of links) {
      const anchor = document.createElement('a');
      anchor.href = link.href;
      anchor.target = '_blank';
      anchor.rel = 'noopener noreferrer';
      anchor.textContent = link.title;
      anchor.appendChild(spoken('（另開視窗）'));
      const entry = document.createElement('li');
      entry.appendChild(anchor);
      list.appendChild(entry);
    }
    item.appendChild(list);
  }
  return item;
}

function waitingMessage() {
  const item = message('wait', 'chat-waiting');
  item.appendChild(spoken('助手正在回覆'));
  const dots = document.createElement('span');
  dots.className = 'ui-chat__dots';
  dots.setAttribute('aria-hidden', 'true');
  dots.append(document.createElement('i'), document.createElement('i'), document.createElement('i'));
  item.appendChild(dots);
  return item;
}

function problemMessage(problem) {
  const item = message('error', 'chat-message-error');
  item.appendChild(icon('alert', 20));
  const body = document.createElement('p');
  body.textContent = problem.text;
  item.appendChild(body);
  if (problem.again) {
    const again = document.createElement('button');
    again.type = 'button';
    again.className = 'ui-btn ui-btn--ghost ui-btn--sm';
    again.dataset.chatAgain = '';
    again.dataset.testid = 'chat-again';
    const label = document.createElement('span');
    label.className = 'ui-btn__label';
    label.textContent = '再問一次';
    again.appendChild(label);
    item.appendChild(again);
  }
  return item;
}

function readAsked() {
  try {
    return Number(sessionStorage.getItem(ASKED_KEY)) || 0;
  } catch {
    return 0;
  }
}

function storeAsked(asked) {
  try {
    sessionStorage.setItem(ASKED_KEY, String(asked));
  } catch {
    // Without storage the count starts again on the next page; the server still counts
  }
}

export function setupAssistant() {
  const sheet = document.getElementById('assistant');
  if (!sheet) return;
  const log = sheet.querySelector('[data-chat-log]');
  const form = sheet.querySelector('[data-chat-form]');
  const input = sheet.querySelector('[data-chat-input]');
  const send = sheet.querySelector('[data-chat-send]');
  const count = sheet.querySelector('[data-chat-count]');
  const ideas = sheet.querySelector('[data-chat-ideas]');
  const note = sheet.querySelector('[data-chat-limit]');
  const signIn = sheet.querySelector('[data-chat-signin]');
  const latest = sheet.querySelector('[data-chat-latest]');
  if (!log || !form || !input || !send) return;

  const endpoint = sheet.dataset.endpoint;
  const limit = Number(sheet.dataset.limit) || 0;
  let asked = limit > 0 ? readAsked() : 0;
  let sending = false;
  let lastQuestion = '';
  // Set to false for the rest of the page's life once the server says it has no stream
  let streams = typeof ReadableStream === 'function' && typeof TextDecoder === 'function';

  const usedUp = () => limit > 0 && asked >= limit;

  const refresh = () => {
    const length = input.value.length;
    if (count) {
      count.textContent = `${length}/${MAX_LENGTH}`;
      count.dataset.state = countState(length);
    }
    // The field grows with what is typed, up to the height the stylesheet allows. The log
    // gets shorter by as much: when its end was in view, it stays in view.
    const atEnd = log.scrollHeight - log.scrollTop - log.clientHeight < 24;
    input.style.height = 'auto';
    input.style.height = `${input.scrollHeight}px`;
    // Nothing more can be asked: the note with the way to sign in takes the field's place
    form.hidden = usedUp();
    if (atEnd) log.scrollTop = log.scrollHeight;
    const blocked = sending || usedUp() || input.value.trim() === '';
    // Not `disabled`: a button that loses the focus it has leaves the sheet without one
    send.setAttribute('aria-disabled', String(blocked));
    input.disabled = usedUp();
    if (note) {
      note.hidden = limit === 0;
      note.querySelector('[data-chat-limit-text]').textContent = limitNote(limit, asked);
    }
    if (signIn) signIn.hidden = !usedUp();
    if (ideas && usedUp()) ideas.hidden = true;
  };

  const add = (item, { top = false } = {}) => {
    log.appendChild(item);
    log.scrollTop = top ? Math.max(0, item.offsetTop - 8) : log.scrollHeight;
    return item;
  };

  /** What a response that is not a stream says: a reply, or the status of a failure. */
  const inOnePiece = async (response) => {
    let data = null;
    try {
      data = await response.json();
    } catch {
      // Not JSON (a sign-in page, a proxy's error): handled as the status says
    }
    if (response.ok && data?.success && data.data?.reply) {
      return { reply: data.data.reply, sources: data.data.sources };
    }
    return { status: response.ok ? 500 : response.status };
  };

  /**
   * Reads a streamed reply to its end.
   * @returns the reply, or `{ status, partial }` when it stopped before it was complete
   */
  const whileItArrives = async (response, onText, alive) => {
    const reader = response.body.getReader();
    const decoder = new TextDecoder();
    let buffer = '';
    let text = '';
    try {
      for (;;) {
        const { done, value } = await reader.read();
        if (done) break;
        alive();
        const taken = takeEvents(buffer + decoder.decode(value, { stream: true }));
        buffer = taken.rest;
        const read = readReply({ text }, taken.events);
        if (read.text !== text) {
          text = read.text;
          onText(text);
        }
        if (read.end) {
          reader.cancel().catch(() => {});
          return read.end.reply ? read.end : { status: read.end.status, partial: text };
        }
      }
    } catch (error) {
      return { status: error?.name === 'AbortError' ? 'timeout' : 'offline', partial: text };
    }
    // The connection closed without the stream saying it was over
    return { status: 'offline', partial: text };
  };

  /**
   * @param {string} question
   * @param {(text: string) => void} onText called with the reply so far, each time more arrived
   * @returns {Promise<{ reply: string, sources?: object[] } | { status: number | string, partial?: string }>}
   */
  const request = async (question, onText) => {
    const headers = { 'Content-Type': 'application/json', ...csrfHeaders() };
    const body = JSON.stringify({
      message: question,
      timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
      searchGrounding: latest?.getAttribute('aria-pressed') === 'true',
    });
    const controller = new AbortController();
    let timer;
    // The wait starts again with every piece: an answer may take long, a silence may not
    const alive = () => {
      clearTimeout(timer);
      timer = setTimeout(() => controller.abort(), IDLE_MS);
    };
    alive();
    try {
      if (streams && featureOn('assistant-streaming')) {
        const response = await fetch(`${endpoint}/stream`, {
          method: 'POST',
          headers: { ...headers, Accept: 'text/event-stream, application/json' },
          body,
          signal: controller.signal,
        });
        const isStream = (response.headers.get('Content-Type') ?? '').includes('text/event-stream');
        if (response.ok && isStream && response.body) return await whileItArrives(response, onText, alive);
        // No such address: the server has streaming turned off, or is a version without
        // it. Anything else is this question's answer (a refusal, or a reply in one piece).
        if (response.status !== 404 && response.status !== 405) return await inOnePiece(response);
        streams = false;
        alive();
      }
      const response = await fetch(endpoint, { method: 'POST', headers, body, signal: controller.signal });
      return await inOnePiece(response);
    } catch (error) {
      return { status: error?.name === 'AbortError' ? 'timeout' : 'offline' };
    } finally {
      clearTimeout(timer);
    }
  };

  const ask = async (text, { again = false } = {}) => {
    const question = text.trim().slice(0, MAX_LENGTH);
    if (!question || sending || usedUp()) return;
    sending = true;
    lastQuestion = question;
    if (ideas) ideas.hidden = true;
    if (!again) {
      add(userMessage(question));
      input.value = '';
    }
    const waiting = add(waitingMessage());
    log.setAttribute('aria-busy', 'true');
    refresh();

    // The reply's message, once the first piece is there. Its top is brought into view
    // once; after that the page does not move under the person reading.
    let arriving = null;
    const answer = await request(question, (soFar) => {
      if (arriving) {
        fillReply(arriving, soFar);
      } else {
        waiting.remove();
        arriving = add(replyMessage(soFar), { top: true });
        arriving.dataset.state = 'arriving';
      }
    });

    waiting.remove();
    if (answer.reply) {
      if (limit > 0) storeAsked(++asked);
      if (arriving) {
        fillReply(arriving, answer.reply, answer.sources);
        delete arriving.dataset.state;
      } else {
        add(replyMessage(answer.reply, answer.sources), { top: true });
      }
    } else if (limit > 0 && answer.status === 429) {
      // The server has counted more questions than this page knows of
      asked = limit;
      storeAsked(asked);
    } else if (arriving) {
      // What arrived stays, marked as not the whole answer; asking again replaces it
      arriving.dataset.state = 'partial';
      add(problemMessage(problemFor('interrupted')));
    } else {
      add(problemMessage(problemFor(answer.status)));
    }
    log.setAttribute('aria-busy', 'false');
    sending = false;
    refresh();
    // The field is disabled now: focus goes to what can be done next, not to nowhere
    if (usedUp()) signIn?.focus();
  };

  form.addEventListener('submit', (event) => {
    event.preventDefault();
    ask(input.value);
  });

  input.addEventListener('input', refresh);

  // Enter sends, Shift+Enter is a new line. Enter that ends an input method's composition
  // (choosing a candidate for Chinese text) is not a send.
  input.addEventListener('keydown', (event) => {
    if (event.key !== 'Enter' || event.shiftKey || event.isComposing || event.keyCode === 229) return;
    event.preventDefault();
    ask(input.value);
  });

  latest?.addEventListener('click', () => {
    latest.setAttribute('aria-pressed', String(latest.getAttribute('aria-pressed') !== 'true'));
  });

  sheet.addEventListener('click', (event) => {
    const idea = event.target.closest('[data-chat-ask]');
    if (idea) {
      ask(idea.textContent);
      input.focus();
      return;
    }
    const again = event.target.closest('[data-chat-again]');
    if (again) {
      const failed = again.closest('.ui-chat__msg');
      // The half of a reply this message is about goes with it: the new answer takes its place
      const before = failed?.previousElementSibling;
      if (before?.dataset.state === 'partial') before.remove();
      failed?.remove();
      input.focus();
      ask(lastQuestion, { again: true });
    }
  });

  // The buttons that open the sheet say whether it is open
  const openers = () => document.querySelectorAll('[data-sheet-open="assistant"]');
  sheet.addEventListener('wego-sheet:open', () => {
    for (const opener of openers()) opener.setAttribute('aria-expanded', 'true');
    log.scrollTop = log.scrollHeight;
    if (usedUp()) signIn?.focus();
  });
  sheet.addEventListener('wego-sheet:close', () => {
    for (const opener of openers()) opener.setAttribute('aria-expanded', 'false');
  });

  refresh();
}
