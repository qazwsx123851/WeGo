/**
 * Messages rendered by the server into the notification region
 * (templates/fragments/components.html, `toast-container`): closing and auto-dismissal.
 *
 * - A success message closes by itself after a few seconds.
 * - An error stays until the reader closes it, so it cannot be missed.
 * - Without this script the messages still show; they just stay on screen.
 */

const SUCCESS_VISIBLE_MS = 5000;

/** Removes a message, playing the exit animation when there is one. */
export function dismiss(message) {
  if (!message.isConnected || message.dataset.dismissing) return;
  message.dataset.dismissing = 'true';

  message.classList.remove('animate-slide-in');
  message.classList.add('animate-slide-out');

  // No animation (reduced motion, or the class is missing): remove right away
  const { animationName, animationDuration } = getComputedStyle(message);
  if (animationName === 'none' || parseFloat(animationDuration) === 0) {
    message.remove();
    return;
  }
  message.addEventListener('animationend', () => message.remove(), { once: true });
  // Safety net if the animation is interrupted and never reports its end
  setTimeout(() => message.remove(), 1000);
}

export function initServerMessages(root = document) {
  for (const message of root.querySelectorAll('[data-server-message]')) {
    message.querySelector('[data-toast-close]')?.addEventListener('click', () => dismiss(message));
    if (message.dataset.serverMessage === 'success') {
      setTimeout(() => dismiss(message), SUCCESS_VISIBLE_MS);
    }
  }
}
