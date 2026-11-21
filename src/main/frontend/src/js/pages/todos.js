/**
 * The todo page (<html data-page="todos">; templates/todo/list.html).
 *
 * Adding, editing and deleting are forms in the page's sheet (lib/sheet-route.js) and
 * ticking is a form on each row (htmx); the server answers each with the list and its
 * counters. What is left for this file:
 *
 * - the tabs filter the list (data-filter on the board; components/list.css does the rest);
 * - a tick shows at once, before the server has answered, and is taken back if the server
 *   refuses (js/htmx-setup.js says why);
 * - when the new list arrives, the todos that changed place slide to where they now are.
 */
import { animate, ease } from '../lib/motion.js';
import { prefersReducedMotion } from '../lib/reduced-motion.js';

function setTick(row, done) {
  row.toggleAttribute('data-done', done);
  if (done) row.setAttribute('data-done', 'true');
  row.querySelector('.ui-todo__check')?.setAttribute('aria-checked', String(done));
}

/** The row of the tick form a request came from, or null for any other request. */
function tickedRow(event) {
  const form = event.detail.ctx?.sourceElement;
  if (!(form instanceof HTMLFormElement) || !form.matches('.ui-todo__form')) return null;
  return form.closest('.ui-todo');
}

export function setupTodosPage() {
  if (document.documentElement.dataset.page !== 'todos') return;
  const board = document.getElementById('todo-board');
  if (!board) return;

  document.getElementById('todo-filter')?.addEventListener('wego-segmented:change', (event) => {
    board.dataset.filter = event.detail.value ?? 'all';
  });

  // Ticking: show it now
  board.addEventListener('htmx:before:request', (event) => {
    const row = tickedRow(event);
    if (!row) return;
    const form = event.detail.ctx.sourceElement;
    setTick(row, form.elements.status.value === 'COMPLETED');
  });

  // The server said no, or did not answer: the list was not replaced, so put the tick back
  const takeBack = (event) => {
    const row = tickedRow(event);
    if (!row?.isConnected) return;
    const form = event.detail.ctx.sourceElement;
    setTick(row, form.elements.status.value !== 'COMPLETED');
  };
  board.addEventListener('htmx:response:error', takeBack);
  board.addEventListener('htmx:error', takeBack);

  // The list is replaced as a whole. Remember where each todo was, and let the ones that
  // moved (a ticked todo goes to the end) slide from there.
  let before = null;
  document.addEventListener('htmx:before:swap', (event) => {
    before = null;
    if (event.detail.ctx?.target?.id !== 'todo-list' || prefersReducedMotion()) return;
    before = new Map();
    for (const row of board.querySelectorAll('.ui-todo')) {
      const box = row.getBoundingClientRect();
      if (box.height > 0) before.set(row.dataset.id, box);
    }
  });
  document.addEventListener('htmx:after:swap', () => {
    const was = before;
    before = null;
    if (!was) return;
    for (const row of board.querySelectorAll('.ui-todo')) {
      const old = was.get(row.dataset.id);
      const box = row.getBoundingClientRect();
      if (!old || box.height === 0) continue;
      const dy = old.top - box.top;
      if (Math.abs(dy) < 1) continue;
      animate(row, [{ transform: `translateY(${dy}px)` }, { transform: 'translateY(0)' }], {
        duration: ease.softMs,
        easing: ease.soft,
      });
    }
  });
}
