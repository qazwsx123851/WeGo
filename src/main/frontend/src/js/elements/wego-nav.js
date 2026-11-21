/**
 * <wego-nav> — the navigation bar (docs/ui-design-guide.md, section 5).
 *
 * The markup comes from templates/fragments/nav.html and is complete without this script:
 * links, labels and `aria-current="page"` on the item of the page being shown. The element
 * adds two things:
 * - the indicator behind the current item slides to an item when it is tapped, so the tap
 *   is answered before the next page arrives;
 * - below 1024px, where the bar floats at the bottom, it folds to icons while the reader
 *   scrolls down and opens again on the way up.
 *
 * From 1024px the same element is the rail on the left (components/nav.css); it does not
 * fold there.
 */
import { createSlider } from '../lib/slide.js';

const COMPACT_AFTER_PX = 40; // near the top of the page the bar stays open
const SCROLL_STEP_PX = 6; // smaller movements are not a direction

export class WegoNav extends HTMLElement {
  #items = [];
  #slider = null;
  /** The item the indicator is on: the current page's, or the one just tapped. */
  #target = null;
  #lastScrollY = 0;
  #resizeObserver = null;

  connectedCallback() {
    const thumb = this.querySelector('.ui-nav__thumb');
    this.#items = [...this.querySelectorAll('.ui-nav__item')];
    if (!thumb || this.#items.length === 0) return;

    this.#slider = createSlider(thumb);
    this.#moveTo(this.#currentItem(), false);
    this.setAttribute('data-ready', '');

    this.addEventListener('click', this.#onClick);
    window.addEventListener('pageshow', this.#onPageShow);
    window.addEventListener('scroll', this.#onScroll, { passive: true });

    // Item sizes change with the window, the font loading and the bar folding
    this.#resizeObserver = new ResizeObserver(() => this.#slider.place(this.#target, { animate: false }));
    for (const item of this.#items) this.#resizeObserver.observe(item);
  }

  disconnectedCallback() {
    this.removeEventListener('click', this.#onClick);
    window.removeEventListener('pageshow', this.#onPageShow);
    window.removeEventListener('scroll', this.#onScroll);
    this.#resizeObserver?.disconnect();
  }

  #currentItem() {
    return this.#items.find((item) => item.getAttribute('aria-current') === 'page') ?? null;
  }

  #moveTo(item, animate) {
    this.#target = item;
    for (const other of this.#items) other.toggleAttribute('data-on', other === item);
    this.#slider.place(item, { animate });
  }

  #onClick = (event) => {
    const item = event.target.closest('.ui-nav__item');
    if (!item) return;
    // Opening in a new tab or window leaves this page where it is
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    // An item that does not lead to a page (the demo's 文件, which asks to sign up)
    if (item.getAttribute('href') === '#') return;
    this.#moveTo(item, true);
  };

  /** Back from the browser's page cache: the indicator may still be on the tapped item. */
  #onPageShow = (event) => {
    if (event.persisted) this.#moveTo(this.#currentItem(), false);
  };

  #onScroll = () => {
    const y = window.scrollY;
    if (Math.abs(y - this.#lastScrollY) < SCROLL_STEP_PX) return;
    this.toggleAttribute('data-compact', y > this.#lastScrollY && y > COMPACT_AFTER_PX);
    this.#lastScrollY = y;
  };
}

export function defineNav() {
  if (!customElements.get('wego-nav')) customElements.define('wego-nav', WegoNav);
}
