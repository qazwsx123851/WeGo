/**
 * Demos on the component page /dev/ui (templates/dev/ui.html). Built into
 * static/js/dist/dev-ui.js and loaded by that page only, so none of this is in the bundle
 * the app's pages load.
 *
 * Imports nothing from the app's modules: a second copy of a module would have its own
 * state. Everything goes through `WeGo.ui`, as an older script would.
 *
 * A demo is declared in the template:
 *   <button data-dev-toast='{"type":"success","title":"…"}'>   one notification
 *   <button data-dev-toast='[{…},{…}]'>                         several, one after another
 *   <button data-dev-confirm='{"title":"…","message":"…"}'>    asks with WeGo.ui.confirm
 *   <button data-dev-busy="ok|fail">                            a request that takes 1.2 s
 *   <form data-dev-noop-form>                                   a form that goes nowhere
 *
 * The answers of the dialogs and menus are written into the <output> elements next to
 * them, where a person and a test can both read them.
 */

/* global WeGo */

document.addEventListener('click', (event) => {
  const trigger = event.target.closest('[data-dev-toast]');
  if (!trigger) return;
  const spec = JSON.parse(trigger.dataset.devToast);
  for (const options of Array.isArray(spec) ? spec : [spec]) WeGo.ui.toast(options);
});

const output = (testId) => document.querySelector(`[data-testid="${testId}"]`);

document.addEventListener('click', async (event) => {
  const trigger = event.target.closest('[data-dev-confirm]');
  if (!trigger) return;
  const confirmed = await WeGo.ui.confirm({ ...JSON.parse(trigger.dataset.devConfirm), from: trigger });
  output('dev-dialog-output').textContent = confirmed ? '已確認' : '已取消';
});

document.addEventListener('wego-dialog:close', (event) => {
  if (event.target.id !== 'dev-dialog') return;
  output('dev-dialog-output').textContent = event.detail.confirmed ? '已確認' : '已取消';
  if (event.detail.confirmed) WeGo.ui.toast({ type: 'success', title: '已刪除花費', message: '淺草寺周邊午餐 ¥4,500' });
});

document.addEventListener('wego-menu:select', (event) => {
  output('dev-menu-output').textContent = event.detail.item.textContent.trim();
});

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

document.addEventListener('submit', (event) => {
  const form = event.target.closest('[data-dev-sheet-form]');
  if (!form) return;
  event.preventDefault();
  const name = form.elements.name.value.trim() || '新的一站';
  form.closest('wego-sheet').close();
  form.reset();
  WeGo.ui.toast({ type: 'success', title: `已新增「${name}」`, message: '排在第 2 天的最後一站。' });
});

/* ---- Buttons ---- */

document.addEventListener('click', (event) => {
  const button = event.target.closest('[data-dev-busy]');
  if (!button) return;
  const fails = button.dataset.devBusy === 'fail';
  const request = wait(1200).then(() => {
    if (fails) throw new Error('offline');
  });
  WeGo.ui.busy(button, request, { doneText: '已儲存' }).catch(() => {
    WeGo.ui.toast({ type: 'error', title: '沒有標記成功', message: '連線中斷了。這一筆還是「未付」，請再試一次。' });
  });
});

// The forms of this page go nowhere. A submission that was not stopped by its own checks
// (the date range's) shows what the submit button does while a real one is on its way.
document.addEventListener('submit', (event) => {
  const form = event.target.closest('[data-dev-noop-form]');
  if (!form || event.defaultPrevented) return;
  event.preventDefault();
  const submitter = event.submitter ?? form.querySelector('.ui-btn[type="submit"]');
  if (submitter) WeGo.ui.busy(submitter, wait(1200), { doneText: '已儲存' });
});

/* ---- Segmented control, amount, date range: what the form would send ---- */

const sent = (form) => Object.fromEntries(new FormData(form));

document.addEventListener('wego-segmented:change', (event) => {
  if (event.target.id === 'dev-seg') output('dev-seg-output').textContent = event.detail.value;
  if (event.target.id === 'dev-meter-level') showBudget(Number(event.detail.value));
});

document.addEventListener('wego-amount:change', (event) => {
  const { amount, currency } = sent(event.target.closest('form'));
  output('dev-amount-output').textContent = `${amount || '（空的）'} ${currency}`;
});

document.addEventListener('wego-date-range:change', (event) => {
  const { startDate, endDate } = sent(event.target.closest('form'));
  output('dev-dates-output').textContent = startDate && endDate ? `${startDate} → ${endDate}` : '（還沒選完）';
});

/* ---- Budget meter ---- */

const BUDGET = 80000;
const yen = (amount) => `¥${amount.toLocaleString('en-US')}`;

function showBudget(percent) {
  const used = Math.round((BUDGET * percent) / 100);
  const level = percent > 100 ? 'over' : percent >= 80 ? 'warn' : null;
  const message =
    level === 'over'
      ? `已用 ${yen(used)}，超出預算 ${yen(used - BUDGET)}。`
      : `已用 ${yen(used)}，還剩 ${yen(BUDGET - used)}。${level === 'warn' ? '快到預算了。' : ''}`;

  const meter = output('dev-meter');
  const bar = meter.querySelector('.ui-meter');
  const text = meter.querySelector('.ui-meter__msg');
  bar.querySelector('i').style.setProperty('--p', String(percent / 100));
  bar.setAttribute('aria-valuenow', String(Math.min(percent, 100)));
  bar.setAttribute('aria-valuetext', message);
  text.textContent = message;
  for (const element of [bar, text]) {
    if (level) element.dataset.level = level;
    else delete element.dataset.level;
  }
}

/* ---- Route ---- */

document.addEventListener('wego-sortable:change', (event) => {
  if (event.target.id !== 'dev-sortable') return;
  const shown = output('dev-sortable-output');
  shown.textContent = event.detail.order.join(', ');
  if (!document.getElementById('dev-sortable-fail').checked) return;

  // The save fails: put the stop back and say so
  wait(400).then(() => {
    event.detail.revert();
    shown.textContent = event.target.order.join(', ');
    WeGo.ui.toast({ type: 'error', title: '順序沒有存到', message: '連線中斷了。路線已經還原成原本的順序。' });
  });
});

/* ---- Todo rows and settlement cards: the screen only ---- */

document.addEventListener('click', (event) => {
  const check = event.target.closest('[data-dev-todos] .ui-todo__check');
  if (check) {
    const done = check.getAttribute('aria-checked') !== 'true';
    check.setAttribute('aria-checked', String(done));
    check.closest('.ui-todo').toggleAttribute('data-done', done);
    return;
  }

  const pay = event.target.closest('[data-dev-settles] [data-dev-pay]');
  if (pay) {
    const card = pay.closest('.ui-settle');
    const paid = card.toggleAttribute('data-paid');
    pay.textContent = paid ? '復原' : '標記已付';
    pay.classList.toggle('ui-btn--accent', !paid);
    pay.classList.toggle('ui-btn--ghost', paid);
    card.querySelector('.ui-settle__flow .sr-only').textContent = paid ? '已付給' : '付給';
    WeGo.ui.announce(paid ? '已標記為已付' : '已改回未付');
  }
});

/* ---- Split-flap ---- */

document.addEventListener('click', (event) => {
  if (event.target.closest('[data-dev-flap-replay]')) {
    for (const flap of document.querySelectorAll('[data-testid="dev-board"] wego-flap')) flap.play();
    return;
  }
  const set = event.target.closest('[data-dev-flap-value]');
  if (set) output('dev-flap-days').setAttribute('value', set.dataset.devFlapValue);
});

/* ---- Error block ---- */

document.addEventListener('click', (event) => {
  if (!event.target.closest('[data-testid="dev-error-retry"]')) return;
  WeGo.ui.toast({ type: 'info', title: '再試了一次', message: '實際的頁面會在這裡重新載入這一區。' });
});
