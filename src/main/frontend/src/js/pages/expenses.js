/**
 * The expense page (<html data-page="expenses">; templates/expense/list.html).
 *
 * Recording, editing and deleting are forms in the page's sheet (lib/sheet-route.js); the
 * server answers each with the list and the summary. What is left for this file is the
 * part of the form about sharing:
 *
 * - the fields of the chosen way of sharing are the ones shown;
 * - while the form is filled in, it says what the choice comes to — what each person pays,
 *   or how far the percentages and the amounts are from adding up.
 *
 * The server checks all of it again (ExpenseForm#splitProblem): what is said here is a
 * help, not the rule. When the server sent the form back with what is wrong about the
 * sharing, its message stands alone until the person changes something.
 *
 * The two views (the trip's expenses, the viewer's own) are links; moving between them
 * with the arrow keys follows the link as a click does.
 */
import { currencySymbol, fractionDigits, whenDone } from '../lib/amount.js';

const CLOSE_ENOUGH = 0.005;

function money(value, currency) {
  const digits = fractionDigits(currency);
  return currencySymbol(currency) + whenDone(value.toFixed(digits), digits);
}

/** 33.333 → "33.33", 50 → "50" */
function plain(value) {
  return String(Math.round(value * 100) / 100);
}

function sumOf(form, selector) {
  let total = 0;
  for (const field of form.querySelectorAll(selector)) {
    const value = Number(field.value.replace(/,/g, '').trim());
    if (Number.isFinite(value)) total += value;
  }
  return total;
}

/**
 * What the form's way of sharing comes to.
 *
 * @param {{ method: string, amount: number, currency: string, people: number, ticked: number,
 *           percent: number, shared: number }} form the form's values
 * @returns {{ word: string, note: string, off: boolean }} the choice in a word, what it
 *          comes to, and whether it cannot be saved as it is
 */
export function sharing({ method, amount, currency, people, ticked, percent, shared }) {
  if (method === 'PERCENTAGE') {
    const rest = 100 - percent;
    if (Math.abs(rest) < CLOSE_ENOUGH) return { word: '依百分比', note: '加起來剛好 100%。', off: false };
    const gap = rest > 0 ? `還差 ${plain(rest)}%` : `多了 ${plain(-rest)}%`;
    return { word: '依百分比', note: `現在加起來 ${plain(percent)}%，${gap}。`, off: true };
  }
  if (method === 'CUSTOM') {
    if (!(amount > 0)) return { word: '各自金額', note: '', off: false };
    const rest = amount - shared;
    if (Math.abs(rest) < CLOSE_ENOUGH) return { word: '各自金額', note: `加起來剛好 ${money(amount, currency)}。`, off: false };
    const gap = rest > 0 ? `還差 ${money(rest, currency)}` : `多了 ${money(-rest, currency)}`;
    return { word: '各自金額', note: `已經分了 ${money(shared, currency)}，${gap}。`, off: true };
  }
  if (ticked === 0) return { word: '還沒選人', note: '至少選一個人來分攤。', off: true };
  const word = ticked === people ? '全員均分' : `${ticked} 人均分`;
  if (!(amount > 0)) return { word, note: '', off: false };
  if (ticked === 1) return { word, note: `一個人負擔 ${money(amount, currency)}。`, off: false };
  const each = amount / ticked;
  const exact = Math.abs(Number(each.toFixed(fractionDigits(currency))) * ticked - amount) < CLOSE_ENOUGH;
  return { word, note: `每人${exact ? ' ' : '約 '}${money(each, currency)}。`, off: false };
}

function refresh(form) {
  const box = form.querySelector('[data-split]');
  if (!box) return;
  const field = form.querySelector('wego-amount');
  const method = form.elements.splitMethod?.value || 'EQUAL';

  box.dataset.method = method;
  for (const panel of box.querySelectorAll('[data-split-panel]')) {
    panel.hidden = panel.dataset.splitPanel !== method;
  }

  const { word, note, off } = sharing({
    method,
    amount: Number(field?.value) || 0,
    currency: field?.currency ?? 'TWD',
    people: Number(form.dataset.people) || 0,
    ticked: form.querySelectorAll('input[name="participantIds"]:checked').length,
    percent: sumOf(form, '[data-share-percent]'),
    shared: sumOf(form, '[data-share-amount]'),
  });
  const now = box.querySelector('[data-split-now]');
  const sum = box.querySelector('[data-split-sum]');
  if (now) now.textContent = word;
  if (!sum) return;
  // The server's message already says it: not twice
  const shown = box.querySelector('[data-split-error]') ? '' : note;
  if (sum.textContent !== shown) sum.textContent = shown;
  sum.dataset.state = off ? 'off' : 'ok';
}

function refreshAll() {
  for (const form of document.querySelectorAll('[data-expense-form]')) refresh(form);
}

export function setupExpensesPage() {
  if (document.documentElement.dataset.page !== 'expenses') return;

  // The form arrives in the sheet after the page has loaded: listen on the document
  const onChange = (event) => {
    const form = event.target.closest?.('[data-expense-form]');
    if (!form) return;
    // What the server said about the sharing was about the values before this change
    form.querySelector('[data-split-error]')?.remove();
    refresh(form);
  };
  document.addEventListener('input', onChange);
  document.addEventListener('change', onChange);
  document.addEventListener('htmx:after:swap', refreshAll);
  refreshAll();

  document.getElementById('expense-tabs')?.addEventListener('wego-segmented:change', (event) => {
    const address = event.detail.item?.getAttribute('href');
    if (address) window.location.assign(address);
  });
}
