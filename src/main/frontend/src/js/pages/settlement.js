/**
 * The settling page (templates/expense/settlement.html).
 *
 * Marking a payment as paid shows at once: the card is stamped while the request is on its
 * way. The answer replaces the whole board with what the server now has; when the server
 * says no, or does not answer, the board was not replaced and the stamp is taken off again
 * (the error itself is shown by htmx-setup.js).
 *
 * Taking a payment back works the same way round.
 */

/** The card and the way it is going, for a request sent by one of the board's forms. */
function cardOf(event) {
  const form = event.detail.ctx?.sourceElement;
  if (!(form instanceof HTMLFormElement) || !form.dataset.settle) return null;
  const card = form.closest('.ui-settle');
  return card ? { card, paying: form.dataset.settle === 'pay' } : null;
}

/**
 * Shows a card as paid or as open.
 *
 * @param {HTMLElement} card
 * @param {boolean} paid
 */
export function setPaid(card, paid) {
  if (paid) card.setAttribute('data-paid', 'true');
  else card.removeAttribute('data-paid');
}

export function setupSettlementPage() {
  if (document.documentElement.dataset.page !== 'settlement') return;

  // The board is replaced as a whole, so listen where it lives
  document.addEventListener('htmx:before:request', (event) => {
    const found = cardOf(event);
    if (found) setPaid(found.card, found.paying);
  });

  const takeBack = (event) => {
    const found = cardOf(event);
    if (found?.card.isConnected) setPaid(found.card, !found.paying);
  };
  document.addEventListener('htmx:response:error', takeBack);
  document.addEventListener('htmx:error', takeBack);
}
