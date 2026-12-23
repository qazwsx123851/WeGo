/**
 * Sends a question to the assistant and reads the answer.
 *
 * The reply is read as it arrives (`<endpoint>/stream`, server-sent events) when the
 * browser can read a stream and the feature is on; otherwise, and once the server has said
 * it has no stream, the question goes to the endpoint that answers in one piece.
 *
 * Nothing here touches the page. Whatever goes wrong comes back as a status
 * (`problemFor` in lib/assistant-reply.js has the words), never as an exception.
 */
import { csrfHeaders } from './csrf.js';
import { featureOn } from './features.js';
import { takeEvents } from './sse.js';
import { readReply } from './assistant-reply.js';

/** The longest wait for the reply to start, and between two pieces of it. */
const IDLE_MS = 35000;

/** What a response that is not a stream says: a reply, or the status of a failure. */
async function inOnePiece(response) {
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
}

/**
 * Reads a streamed reply to its end.
 * @returns the reply, or `{ status, partial }` when it stopped before it was complete
 */
async function whileItArrives(response, onText, alive) {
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
}

/**
 * @param {string} endpoint where a question goes (the trip's, or the demo's)
 * @returns {(question: string, options: { searchGrounding: boolean }, onText: (text: string) => void) =>
 *           Promise<{ reply: string, sources?: object[] } | { status: number | string, partial?: string }>}
 *          asks one question; `onText` is called with the reply so far, each time more arrived
 */
export function assistantAt(endpoint) {
  // Set to false for the rest of the page's life once the server says it has no stream
  let streams = typeof ReadableStream === 'function' && typeof TextDecoder === 'function';

  return async (question, { searchGrounding }, onText) => {
    const headers = { 'Content-Type': 'application/json', ...csrfHeaders() };
    const body = JSON.stringify({
      message: question,
      timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
      searchGrounding,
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
}
