/**
 * The messages of a conversation with the assistant, as elements for the log
 * (templates/fragments/assistant.html; styles in components/chat.css).
 *
 * A reply is built node by node from its blocks (lib/assistant-reply.js): nothing the
 * model or a person wrote is ever treated as HTML.
 */
import { icon } from './icon.js';
import { inlineParts, replyBlocks, sourceLinks } from './assistant-reply.js';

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

export function userMessage(text) {
  const item = message('user', 'chat-message-user');
  item.appendChild(spoken('你問：'));
  const body = document.createElement('p');
  body.textContent = text;
  item.appendChild(body);
  return item;
}

export function replyMessage(text, sources) {
  return fillReply(message('bot', 'chat-message-bot'), text, sources);
}

/** Puts a reply into its message; used again each time more of it has arrived. */
export function fillReply(item, text, sources) {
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

export function waitingMessage() {
  const item = message('wait', 'chat-waiting');
  item.appendChild(spoken('助手正在回覆'));
  const dots = document.createElement('span');
  dots.className = 'ui-chat__dots';
  dots.setAttribute('aria-hidden', 'true');
  dots.append(document.createElement('i'), document.createElement('i'), document.createElement('i'));
  item.appendChild(dots);
  return item;
}

export function problemMessage(problem) {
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
