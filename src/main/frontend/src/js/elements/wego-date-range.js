/**
 * <wego-date-range> — the first and last day of a trip, picked on one calendar
 * (docs/ui-design-guide.md, section 6.2). A single date stays a native date input; this is
 * only for ranges.
 *
 *   <wego-date-range today="2026-11-21">
 *     <fieldset class="ui-dates">
 *       <legend class="ui-dates__label">日期</legend>
 *       <div class="ui-dates__fields" data-date-fields>
 *         <label …>出發日 <input type="date" name="startDate" value="2026-04-10" required data-date-start></label>
 *         <label …>回程日 <input type="date" name="endDate" value="2026-04-13" required data-date-end></label>
 *       </div>
 *       <p class="ui-field__msg" role="alert" data-date-error></p>
 *     </fieldset>
 *   </wego-date-range>
 *
 * The two native inputs are the form's fields and the whole control without JavaScript.
 * The element puts a calendar (Cally's <calendar-range>) in their place: tap the first
 * day, then the last. The inputs stay in the form as hidden fields holding what was
 * picked, and under the calendar the range is written out: 「04/10 – 04/13　4 天 3 夜」.
 *
 * Attributes: `today` (ISO date; the server's idea of today, so the highlighted day does
 * not depend on the device's clock), `min`, `max`.
 *
 * Required: when the start input is `required`, a form cannot be sent without a range. The
 * element checks that itself and says so under the calendar (the hidden inputs cannot show
 * the browser's own message).
 *
 * Event: `wego-date-range:change` (bubbles) with `detail.start`, `detail.end` (ISO) and
 * `detail.nights`. The inputs also fire `change`.
 */
import 'cally';

import { icon } from '../lib/icon.js';
import { describeRange, isDate, nightsBetween, parseRange } from '../lib/date-range.js';

const MONTH = new Intl.DateTimeFormat('zh-TW', { year: 'numeric', month: 'long', timeZone: 'UTC' });

export class WegoDateRange extends HTMLElement {
  #start = null;
  #end = null;
  #calendar = null;
  #summary = null;
  #heading = null;
  #error = null;
  #required = false;
  /** What the page arrived with: a hidden field has no default value for a reset to go back to. */
  #initial = { start: '', end: '' };

  connectedCallback() {
    if (this.hasAttribute('data-ready')) return;
    this.#start = this.querySelector('[data-date-start]');
    this.#end = this.querySelector('[data-date-end]');
    const fields = this.querySelector('[data-date-fields]');
    if (!this.#start || !this.#end || !fields) return;
    this.#error = this.querySelector('[data-date-error]');

    // The calendar takes over from the two inputs, their validation included. They become
    // plain hidden fields: a date input that is out of sight still takes part in the
    // browser's validation, and nobody would see what it complains about (WebKit reports
    // one as invalid after it was emptied by script, and the form then never leaves).
    this.#required = this.#start.required || this.#end.required;
    this.#initial = { start: this.#start.value, end: this.#end.value };
    for (const input of [this.#start, this.#end]) {
      const value = input.value;
      input.required = false;
      input.type = 'hidden';
      input.value = value;
    }
    fields.hidden = true;

    this.#summary = document.createElement('p');
    this.#summary.className = 'ui-dates__summary';
    this.#summary.setAttribute('aria-live', 'polite');
    this.#summary.dataset.dateSummary = '';

    this.#calendar = this.#buildCalendar();
    fields.after(this.#calendar, this.#summary);
    this.setAttribute('data-ready', '');
    this.#showRange();

    this.#calendar.addEventListener('change', this.#onPick);
    this.#calendar.addEventListener('focusday', (event) => this.#showMonth(event.detail));
    this.#calendar.addEventListener('rangestart', this.#onRangeStart);
    this.#start.form?.addEventListener('submit', this.#onSubmit);
    this.#start.form?.addEventListener('reset', this.#onReset);
  }

  disconnectedCallback() {
    this.#start?.form?.removeEventListener('submit', this.#onSubmit);
    this.#start?.form?.removeEventListener('reset', this.#onReset);
  }

  /** The picked range: `{ start, end }` as ISO dates, or null when it is not complete. */
  get value() {
    return parseRange(`${this.#start?.value ?? ''}/${this.#end?.value ?? ''}`);
  }

  /**
   * Sets the range from a script.
   * @param {{start: string, end: string}|null} range null clears it
   */
  set value(range) {
    if (!this.#start) return;
    const valid = range && nightsBetween(range.start, range.end) !== null;
    this.#start.value = valid ? range.start : '';
    this.#end.value = valid ? range.end : '';
    this.#showRange();
  }

  #buildCalendar() {
    const calendar = document.createElement('calendar-range');
    calendar.className = 'ui-dates__calendar';
    calendar.setAttribute('locale', 'zh-TW');
    calendar.setAttribute('first-day-of-week', '0'); // calendars in Taiwan start on Sunday
    calendar.setAttribute('page-by', 'single');
    for (const name of ['today', 'min', 'max']) {
      const value = this.getAttribute(name);
      if (isDate(value)) calendar.setAttribute(name, value);
    }
    const testId = this.dataset.testid;
    if (testId) calendar.dataset.testid = `${testId}-calendar`;

    for (const [slot, name, label] of [
      ['previous', 'left', '上個月'],
      ['next', 'right', '下個月'],
    ]) {
      const text = document.createElement('span');
      text.className = 'sr-only';
      text.slot = slot;
      text.textContent = label;
      const image = icon(name, 20);
      image.setAttribute('slot', slot);
      calendar.append(image, text);
    }
    // Cally's own header names the year only and leaves the month to each <calendar-month>.
    // One month is shown here, so the header names both: 「2026年4月」. It is for the eye;
    // the calendar announces the month it shows by itself.
    this.#heading = document.createElement('span');
    this.#heading.slot = 'heading';
    this.#heading.setAttribute('aria-hidden', 'true');
    calendar.append(this.#heading, document.createElement('calendar-month'));
    return calendar;
  }

  /** Brings the calendar and the summary in line with the two inputs. */
  #showRange() {
    const range = this.value;
    this.#calendar.value = range ? `${range.start}/${range.end}` : '';
    if (range) this.#calendar.focusedDate = range.start;
    const shown = range?.start ?? this.#calendar.focusedDate ?? this.#calendar.getAttribute('today');
    this.#showMonth(isDate(shown) ? new Date(`${shown}T00:00:00Z`) : new Date());
    this.#summary.textContent = range ? describeRange(range.start, range.end) : '選出發日，再選回程日。';
    this.#summary.toggleAttribute('data-empty', !range);
    if (range) this.#setError('');
  }

  /** Names the month the calendar shows. @param {Date} day a day of that month (UTC) */
  #showMonth(day) {
    if (day instanceof Date && !Number.isNaN(day.getTime())) this.#heading.textContent = MONTH.format(day);
  }

  #setError(message) {
    this.toggleAttribute('data-invalid', message !== '');
    if (this.#error) this.#error.textContent = message;
  }

  #onRangeStart = (event) => {
    const day = event.detail;
    // Cally gives a UTC date for the tapped day
    const iso = day instanceof Date ? day.toISOString().slice(0, 10) : '';
    if (isDate(iso)) this.#summary.textContent = `${iso.slice(5).replace('-', '/')} 出發，再選回程日。`;
  };

  #onPick = () => {
    const range = parseRange(this.#calendar.value);
    if (!range) return;
    this.#start.value = range.start;
    this.#end.value = range.end;
    this.#showRange();

    for (const input of [this.#start, this.#end]) input.dispatchEvent(new Event('change', { bubbles: true }));
    this.dispatchEvent(
      new CustomEvent('wego-date-range:change', {
        bubbles: true,
        detail: { ...range, nights: nightsBetween(range.start, range.end) },
      })
    );
  };

  #onSubmit = (event) => {
    if (!this.#required || this.value) return;
    event.preventDefault();
    this.#setError('請在月曆上選出發日與回程日。');
    this.#calendar.focus();
  };

  #onReset = () => {
    setTimeout(() => {
      this.#start.value = this.#initial.start;
      this.#end.value = this.#initial.end;
      this.#showRange();
      this.#setError('');
    });
  };
}

export function defineDateRange() {
  if (!customElements.get('wego-date-range')) customElements.define('wego-date-range', WegoDateRange);
}
