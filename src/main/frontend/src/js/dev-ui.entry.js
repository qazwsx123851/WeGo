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

document.addEventListener('submit', (event) => {
  const form = event.target.closest('[data-dev-sheet-form]');
  if (!form) return;
  event.preventDefault();
  const name = form.elements.name.value.trim() || '新的一站';
  form.closest('wego-sheet').close();
  form.reset();
  WeGo.ui.toast({ type: 'success', title: `已新增「${name}」`, message: '排在第 2 天的最後一站。' });
});
