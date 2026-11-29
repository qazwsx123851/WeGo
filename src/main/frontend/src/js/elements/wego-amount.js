/**
 * <wego-amount> — the amount of an expense: a large field, typed as a number and shown
 * the way amounts are written (docs/ui-design-guide.md, section 6.2).
 *
 *   <wego-amount currency="JPY">
 *     <label class="ui-field__label" for="expense-amount">金額</label>
 *     <div class="ui-amount">
 *       <span class="ui-amount__symbol" data-amount-symbol aria-hidden="true">¥</span>
 *       <input class="ui-amount__input" id="expense-amount" type="text" inputmode="numeric"
 *              autocomplete="off" data-amount-input value="4500">
 *       <input type="hidden" name="amount" value="4500" data-amount-value>
 *     </div>
 *   </wego-amount>
 *
 * The visible field is what the person reads: thousands grouped while they type, the
 * decimals of the currency once they leave it (lib/amount.js). The hidden field is what
 * the form sends: digits only, with a dot ("4500", "12.50"), "" when nothing was typed.
 * Without JavaScript the visible field carries `name` itself (the fragment swaps the
 * names when the element starts), so the form still works.
 *
 * `currency` (ISO 4217) decides the sign, the number of decimals and the keyboard
 * (`inputmode`); change the attribute and the field follows — 12.50 in USD becomes 13 in
 * JPY. A [data-amount-currency] control inside the element (a <wego-segmented> or a
 * <select>) sets the attribute by itself.
 *
 * Event: `wego-amount:change` (bubbles) with `detail.value` (the plain value) and
 * `detail.currency`, on every change of either.
 */
import { caretAfter, currencySymbol, fractionDigits, plainValue, whenDone, whileTyping } from '../lib/amount.js';
import { prefersReducedMotion } from '../lib/reduced-motion.js';

export class WegoAmount extends HTMLElement {
  static observedAttributes = ['currency'];

  #input = null;
  #value = null;
  #symbol = null;

  connectedCallback() {
    if (this.hasAttribute('data-ready')) return;
    this.#input = this.querySelector('[data-amount-input]');
    if (!this.#input) return;
    this.#value = this.querySelector('[data-amount-value]');
    this.#symbol = this.querySelector('[data-amount-symbol]');

    // The form reads the hidden field from now on
    if (this.#value && this.#input.name) {
      this.#value.name = this.#input.name;
      this.#input.removeAttribute('name');
    }
    this.setAttribute('data-ready', '');
    this.#applyCurrency({ animate: false });

    this.#input.addEventListener('input', this.#onInput);
    this.#input.addEventListener('blur', this.#onBlur);
    this.addEventListener('wego-segmented:change', this.#onCurrencyControl);
    this.addEventListener('change', this.#onCurrencyControl);
    this.#input.form?.addEventListener('reset', this.#onReset);
  }

  disconnectedCallback() {
    this.#input?.form?.removeEventListener('reset', this.#onReset);
  }

  attributeChangedCallback(name, before, after) {
    if (name === 'currency' && before !== after && this.hasAttribute('data-ready')) {
      this.#applyCurrency({ animate: true });
      this.#notify();
    }
  }

  get currency() {
    return (this.getAttribute('currency') || 'TWD').toUpperCase();
  }

  set currency(code) {
    this.setAttribute('currency', code);
  }

  /** The amount as the form sends it: "4500", "12.50", or "" when empty. */
  get value() {
    return plainValue(this.#input?.value ?? '', this.#digits());
  }

  set value(amount) {
    if (!this.#input) return;
    this.#input.value = whenDone(String(amount ?? ''), this.#digits());
    this.#sync();
  }

  #digits() {
    return fractionDigits(this.currency);
  }

  #sync() {
    if (this.#value) this.#value.value = this.value;
  }

  #notify() {
    this.dispatchEvent(
      new CustomEvent('wego-amount:change', { bubbles: true, detail: { value: this.value, currency: this.currency } })
    );
  }

  #applyCurrency({ animate }) {
    const digits = this.#digits();
    this.#input.inputMode = digits > 0 ? 'decimal' : 'numeric';
    this.#input.value = whenDone(this.#input.value, digits);
    this.#sync();

    if (!this.#symbol) return;
    const symbol = currencySymbol(this.currency);
    if (this.#symbol.textContent === symbol) return;
    this.#symbol.textContent = symbol;
    if (animate && !prefersReducedMotion()) {
      this.#symbol.animate(
        [
          { transform: 'translateY(10px)', opacity: 0 },
          { transform: 'none', opacity: 1 },
        ],
        { duration: 240, easing: 'cubic-bezier(0.16, 1, 0.3, 1)' }
      );
    }
  }

  #onInput = () => {
    const input = this.#input;
    // Keep the cursor behind the same typed characters once separators are added or removed
    const typedBefore = input.value.slice(0, input.selectionStart ?? input.value.length).normalize('NFKC').replace(/[^\d.]/g, '').length;
    const formatted = whileTyping(input.value, this.#digits());
    if (formatted !== input.value) {
      input.value = formatted;
      // A currency without decimals drops a typed dot: it does not count any more
      const caret = caretAfter(formatted, Math.min(typedBefore, formatted.replace(/[^\d.]/g, '').length));
      try {
        input.setSelectionRange(caret, caret);
      } catch {
        // Not a text field after all (type="number" in old markup): nothing to place
      }
    }
    this.#sync();
    this.#notify();
  };

  #onBlur = () => {
    this.#input.value = whenDone(this.#input.value, this.#digits());
    this.#sync();
  };

  #onCurrencyControl = (event) => {
    const control = event.target.closest?.('[data-amount-currency]');
    if (!control || !this.contains(control)) return;
    const code = event.type === 'wego-segmented:change' ? event.detail.value : event.target.value;
    if (code) this.currency = code;
  };

  #onReset = () => {
    setTimeout(() => {
      this.#input.value = whenDone(this.#input.value, this.#digits());
      this.#sync();
    });
  };
}

export function defineAmount() {
  if (!customElements.get('wego-amount')) customElements.define('wego-amount', WegoAmount);
}
