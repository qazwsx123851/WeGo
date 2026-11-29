/**
 * Text of a notification.
 *
 * A message is written as "what happened. What to do next." (docs/ui-design-guide.md, 6.5).
 * Most of the app hands the notification one string; splitting it here lets the first
 * sentence stand out as the title without every caller passing two strings.
 */

/** Sentence ends, full-width and ASCII. A full stop inside a number (1.5) is not one. */
const SENTENCE_END = /[。！？]|[.!?](?=\s)/;

/**
 * Splits a message into its first sentence and the rest.
 *
 * @param {string} text
 * @returns {{title: string, message: string}} `message` is empty when the text is one
 *          sentence (or empty), and the title is then the text unchanged
 */
export function splitMessage(text) {
  const whole = String(text ?? '').trim();
  const match = SENTENCE_END.exec(whole);
  if (!match) return { title: whole, message: '' };

  const end = match.index + match[0].length;
  const rest = whole.slice(end).trim();
  if (!rest) return { title: whole, message: '' };
  // A title standing on its own line needs no full stop; ！ and ？ carry meaning and stay
  const title = whole.slice(0, end).replace(/[。.]$/, '');
  return { title, message: rest };
}
