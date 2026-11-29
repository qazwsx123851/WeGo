/**
 * Reads a `text/event-stream` body that arrives in pieces (a fetch response's reader).
 * `EventSource` cannot be used for the assistant: it only sends GET requests.
 *
 * The format (https://html.spec.whatwg.org/multipage/server-sent-events.html): events are
 * separated by an empty line; a line is `field: value`; `data` may repeat (the values are
 * joined with a new line); a line that starts with a colon is a comment (a heartbeat).
 */

/**
 * Takes the complete events out of what has arrived so far.
 *
 * @param {string} buffer the text received and not yet used
 * @returns {{ events: { event: string, data: string }[], rest: string }} the events that
 *          are complete, in order (`event` is 'message' when the stream names none), and
 *          the text of the event that is still arriving — to be put in front of the next piece
 */
export function takeEvents(buffer) {
  // A piece can end between the two characters of a line ending (\r\n). A last \r waits
  // for the next piece, so the \n that follows it is not read as a second, empty line.
  const held = buffer.endsWith('\r') ? '\r' : '';
  const text = buffer.slice(0, buffer.length - held.length).replace(/\r\n?/g, '\n');
  const events = [];
  let from = 0;
  for (;;) {
    const end = text.indexOf('\n\n', from);
    if (end === -1) break;
    const event = readEvent(text.slice(from, end));
    if (event) events.push(event);
    from = end + 2;
  }
  return { events, rest: text.slice(from) + held };
}

function readEvent(block) {
  let name = 'message';
  const data = [];
  for (const line of block.split('\n')) {
    if (line === '' || line.startsWith(':')) continue;
    const colon = line.indexOf(':');
    const field = colon === -1 ? line : line.slice(0, colon);
    let value = colon === -1 ? '' : line.slice(colon + 1);
    if (value.startsWith(' ')) value = value.slice(1);
    if (field === 'event') name = value;
    else if (field === 'data') data.push(value);
  }
  // An event without data (only a comment, or only a name) is not delivered
  return data.length > 0 ? { event: name, data: data.join('\n') } : null;
}

/**
 * The data of an event as JSON.
 *
 * @param {{ data: string }} event
 * @returns {unknown} null when it is not JSON
 */
export function eventJson(event) {
  try {
    return JSON.parse(event.data);
  } catch {
    return null;
  }
}
