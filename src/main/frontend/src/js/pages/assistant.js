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
 * - On a phone the keyboard is the reader's to call: the field does not take the focus on
 *   opening (fragments/assistant.html), sending a question folds the keyboard away so the
 *   arriving answer gets the whole screen, and a question asked with a button leaves the
 *   keyboard down. The dock with the field slides up onto the keyboard and back
 *   (components/assistant.css, lib/keyboard.js). When the end of the conversation was in
 *   view, it moves with the dock and stays in view; when it was not, the messages stay
 *   where they are.
 *
 * This file is the control: what the field, the buttons and the log do. What a reply
 * says is lib/assistant-reply.js, its elements lib/assistant-messages.js, sending and
 * reading lib/assistant-transport.js.
 */
import { MAX_LENGTH, countState, limitNote, problemFor } from '../lib/assistant-reply.js';
import { fillReply, problemMessage, replyMessage, userMessage, waitingMessage } from '../lib/assistant-messages.js';
import { assistantAt } from '../lib/assistant-transport.js';
import { aroundView, placeCursor, typesOnScreen } from '../lib/keyboard.js';
import { animate } from '../lib/motion.js';
import { prefersReducedMotion } from '../lib/reduced-motion.js';

const ASKED_KEY = 'wego_demo_asked';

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
  const thread = sheet.querySelector('[data-chat-thread]');
  const dock = sheet.querySelector('[data-chat-dock]');
  const form = sheet.querySelector('[data-chat-form]');
  const input = sheet.querySelector('[data-chat-input]');
  const send = sheet.querySelector('[data-chat-send]');
  const count = sheet.querySelector('[data-chat-count]');
  const ideas = sheet.querySelector('[data-chat-ideas]');
  const note = sheet.querySelector('[data-chat-limit]');
  const signIn = sheet.querySelector('[data-chat-signin]');
  const latest = sheet.querySelector('[data-chat-latest]');
  if (!log || !thread || !dock || !form || !input || !send) return;

  const endpoint = sheet.dataset.endpoint;
  const limit = Number(sheet.dataset.limit) || 0;
  let asked = limit > 0 ? readAsked() : 0;
  let sending = false;
  let lastQuestion = '';
  const request = assistantAt(endpoint);

  const usedUp = () => limit > 0 && asked >= limit;

  // How far the log can be scrolled. Not from `scrollHeight`: messages that are being moved
  // (`glide`) count in that where they are drawn, not where they will be
  const endOf = () => Math.max(0, thread.offsetHeight - log.clientHeight);
  const toEnd = () => {
    log.scrollTop = endOf();
  };

  // The room for messages gets smaller and larger: the field grows, the keyboard comes and
  // goes, the window is resized. The dock's height is the room the log leaves for it at its
  // end (components/assistant.css). When the end was in view before, it is in view after.
  const roomAtEnd = () => parseFloat(getComputedStyle(thread).paddingBottom) || 0;
  let logHeight = log.clientHeight;
  let room = roomAtEnd();
  const fit = () => {
    sheet.style.setProperty('--dock-height', `${dock.offsetHeight}px`);
    const height = log.clientHeight;
    const now = roomAtEnd();
    if (height === logHeight && now === room) return;
    const below = thread.offsetHeight - now + room - log.scrollTop - logHeight;
    logHeight = height;
    room = now;
    if (below < 24) toEnd();
  };
  if ('ResizeObserver' in window) {
    const sizes = new ResizeObserver(fit);
    sizes.observe(log);
    sizes.observe(dock);
  }

  // What was scrolled by at once is moved there with the dock: same start, duration, curve
  let gliding = null;
  const glide = (by) => {
    const { transitionDuration, transitionTimingFunction } = getComputedStyle(dock);
    const duration = parseFloat(transitionDuration) * 1000;
    // Part of the way of a move that is still running is left
    const left = gliding ? new DOMMatrixReadOnly(getComputedStyle(thread).transform).m42 : 0;
    gliding?.cancel();
    gliding = null;
    if (!duration || prefersReducedMotion() || Math.abs(by + left) < 1) return;
    const move = animate(
      thread,
      [{ transform: `translateY(${by + left}px)` }, { transform: 'translateY(0)' }],
      { duration, easing: transitionTimingFunction }
    );
    gliding = move;
    move.onfinish = () => {
      if (gliding === move) gliding = null;
    };
  };
  aroundView(() => {
    if (!sheet.open) return undefined;
    const before = log.scrollTop;
    return ({ moving }) => {
      fit();
      if (!moving) glide(log.scrollTop - before);
    };
  });
  // The dock has arrived, and the field in it
  dock.addEventListener('transitionend', (event) => {
    if (event.target === dock && event.propertyName === 'transform' && document.activeElement === input) placeCursor(input);
  });

  // After asking a question: with hardware keys, stay in the field so typing goes on; on a
  // touch screen, move focus to the log so the on-screen keyboard folds away over the reply
  // (without an outline: nobody went there with a key).
  const rest = () => {
    if (!typesOnScreen()) input.focus();
    else log.focus({ preventScroll: true, focusVisible: false });
  };

  const refresh = () => {
    const length = input.value.length;
    if (count) {
      count.textContent = `${length}/${MAX_LENGTH}`;
      count.dataset.state = countState(length);
    }
    // The field grows with what is typed, up to the height the stylesheet allows
    input.style.height = 'auto';
    input.style.height = `${input.scrollHeight}px`;
    // Nothing more can be asked: the note with the way to sign in takes the field's place
    form.hidden = usedUp();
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
    fit();
  };

  const add = (item, { top = false } = {}) => {
    thread.appendChild(item);
    if (top) log.scrollTop = Math.max(0, item.offsetTop - 8);
    else toEnd();
    return item;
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
      if (typesOnScreen() && document.activeElement === input) rest();
    }
    const waiting = add(waitingMessage());
    log.setAttribute('aria-busy', 'true');
    refresh();

    // The reply's message, once the first piece is there. Its top is brought into view
    // once; after that the page does not move under the person reading.
    let arriving = null;
    const searchGrounding = latest?.getAttribute('aria-pressed') === 'true';
    const answer = await request(question, { searchGrounding }, (soFar) => {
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

  // On a phone, pressing a button beside the field would take the focus from it, and the
  // keyboard away: switching on the latest information while typing must not
  dock.addEventListener('mousedown', (event) => {
    if (typesOnScreen() && document.activeElement === input && event.target.closest('button')) event.preventDefault();
  });

  latest?.addEventListener('click', () => {
    latest.setAttribute('aria-pressed', String(latest.getAttribute('aria-pressed') !== 'true'));
  });

  sheet.addEventListener('click', (event) => {
    const idea = event.target.closest('[data-chat-ask]');
    if (idea) {
      ask(idea.textContent);
      rest();
      return;
    }
    const again = event.target.closest('[data-chat-again]');
    if (again) {
      const failed = again.closest('.ui-chat__msg');
      // The half of a reply this message is about goes with it: the new answer takes its place
      const before = failed?.previousElementSibling;
      if (before?.dataset.state === 'partial') before.remove();
      failed?.remove();
      rest();
      ask(lastQuestion, { again: true });
    }
  });

  // The buttons that open the sheet say whether it is open
  const openers = () => document.querySelectorAll('[data-sheet-open="assistant"]');
  sheet.addEventListener('wego-sheet:open', () => {
    for (const opener of openers()) opener.setAttribute('aria-expanded', 'true');
    fit();
    toEnd();
    if (usedUp()) signIn?.focus();
  });
  sheet.addEventListener('wego-sheet:close', () => {
    for (const opener of openers()) opener.setAttribute('aria-expanded', 'false');
  });

  refresh();
}
