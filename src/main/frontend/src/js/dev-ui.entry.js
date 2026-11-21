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
 */

/* global WeGo */

document.addEventListener('click', (event) => {
  const trigger = event.target.closest('[data-dev-toast]');
  if (!trigger) return;
  const spec = JSON.parse(trigger.dataset.devToast);
  for (const options of Array.isArray(spec) ? spec : [spec]) WeGo.ui.toast(options);
});
