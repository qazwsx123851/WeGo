/**
 * `Toast`, the global the older scripts in static/js and the inline scripts in templates
 * call (about 70 places): Toast.success('…'), Toast.error('…'), Toast.warning('…'),
 * Toast.info('…'), Toast.show('…', type).
 *
 * The notifications themselves are <wego-toast-region>; this keeps the old call shape and
 * forwards to it. Being in the bundle, it is there on every page — also on the pages that
 * do not load static/js/app.js, which used to draw notifications of their own.
 *
 * New code in the bundle imports `toast` from elements/wego-toast-region.js instead.
 */
import { toast } from './elements/wego-toast-region.js';
import { splitMessage } from './lib/message.js';

export const Toast = {
  /**
   * @param {string} message one string; its first sentence becomes the title
   * @param {'success'|'error'|'warning'|'info'} [type]
   * @param {number} [duration] ms; 0 keeps it until closed. Errors always stay.
   * @returns {HTMLElement} the notification
   */
  show(message, type = 'info', duration) {
    return toast({ type, ...splitMessage(message), duration });
  },

  dismiss(element) {
    element?.closest('wego-toast-region')?.dismiss(element);
  },

  success(message, duration) {
    return this.show(message, 'success', duration);
  },
  error(message, duration) {
    return this.show(message, 'error', duration);
  },
  warning(message, duration) {
    return this.show(message, 'warning', duration);
  },
  info(message, duration) {
    return this.show(message, 'info', duration);
  },
};

export function installLegacyToast() {
  window.Toast = Toast;
}
