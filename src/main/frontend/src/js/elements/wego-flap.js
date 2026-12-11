/**
 * <wego-flap> — a row of split-flap cells, as on a departure board: airport codes, days to
 * go, a time (docs/ui-design-guide.md, sections 1 and 8). Decoration with content: the value is
 * always there as text for a screen reader, the cells are hidden from it.
 *
 *   <wego-flap value="NRT">NRT</wego-flap>
 *
 * The server writes the value as text, so it reads without JavaScript. The element turns
 * it into cells and, with the `autoplay` attribute, lets them run to their characters the
 * first time the row comes on screen.
 *
 * Changing the `value` attribute flips the cells that differ. `play()` runs the arrival
 * again. With reduced motion the characters change at once.
 *
 * A middle dot (·) in the value is a lamp: the cell shows the board's signal colour as a
 * round light instead of a character (flap.css draws it on the halves marked `data-lamp`).
 * It is what stands between the two words of the product's name on the landing page.
 *
 * Size and colour: `font-size` of the element; the cells take the flap tokens (--flap, --flap-ink).
 */
import { prefersReducedMotion } from '../lib/reduced-motion.js';

const DIGITS = '0123456789';
const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ';
const STEPS = 7; // characters a cell runs through before it arrives
const STEP_MS = 76;
const STAGGER_MS = 26;
const LAMP = '·';

/** The characters a cell runs through for `character`, or null when it just flips once. */
function reelOf(character) {
  if (DIGITS.includes(character)) return DIGITS;
  if (LETTERS.includes(character)) return LETTERS;
  return null;
}

/** Writes `character` on one half of a cell. */
function put(half, character) {
  const face = half.firstChild;
  face.textContent = character;
  face.toggleAttribute('data-lamp', character === LAMP);
}

function wait(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

export class WegoFlap extends HTMLElement {
  static observedAttributes = ['value'];

  #text = null;
  #row = null;
  #cells = [];
  #observer = null;
  /** Counts runs: a newer run makes the older ones stop at their next step. */
  #run = 0;

  connectedCallback() {
    if (this.hasAttribute('data-ready')) return;
    const value = this.getAttribute('value') ?? this.textContent.trim();

    this.#text = document.createElement('span');
    this.#text.className = 'sr-only';
    this.#row = document.createElement('span');
    this.#row.className = 'ui-flaps';
    this.#row.setAttribute('aria-hidden', 'true');
    this.replaceChildren(this.#text, this.#row);
    this.setAttribute('data-ready', '');
    this.#build(value);

    if (this.hasAttribute('autoplay') && !prefersReducedMotion() && 'IntersectionObserver' in window) {
      this.#observer = new IntersectionObserver((entries) => {
        if (!entries.some((entry) => entry.isIntersecting)) return;
        this.#observer.disconnect();
        this.#observer = null;
        this.play();
      });
      this.#observer.observe(this);
    }
  }

  disconnectedCallback() {
    this.#observer?.disconnect();
    this.#run++;
  }

  attributeChangedCallback(name, before, after) {
    if (name !== 'value' || before === after || !this.hasAttribute('data-ready')) return;
    this.#show(after ?? '');
  }

  get value() {
    return this.#text?.textContent ?? this.getAttribute('value') ?? '';
  }

  set value(text) {
    this.setAttribute('value', text);
  }

  /**
   * Runs every cell to its character again, left to right.
   * @returns {Promise<void>} settles when the last cell has arrived
   */
  async play() {
    if (prefersReducedMotion()) return;
    const run = ++this.#run;
    const targets = [...this.value];
    await Promise.all(
      this.#cells.map(async (cell, index) => {
        await wait(index * STAGGER_MS);
        await this.#runTo(cell, targets[index] ?? ' ', run);
      })
    );
  }

  /** Makes one cell per character of `value`, showing it at once. */
  #build(value) {
    this.#text.textContent = value;
    this.#cells = [...value].map((character) => {
      const cell = document.createElement('span');
      cell.className = 'ui-flap';
      for (const part of ['top', 'bottom', 'fold-top', 'fold-bottom']) {
        const half = document.createElement('span');
        half.className = `ui-flap__${part}`;
        half.appendChild(document.createElement('i'));
        cell.appendChild(half);
      }
      this.#set(cell, character);
      return cell;
    });
    this.#row.replaceChildren(...this.#cells);
  }

  /** Shows `value`: flips the cells that differ; rebuilds the row when its length changes. */
  #show(value) {
    const characters = [...value];
    const run = ++this.#run;
    if (characters.length !== this.#cells.length || prefersReducedMotion()) {
      this.#build(value);
      return;
    }
    this.#text.textContent = value;
    this.#cells.forEach((cell, index) => this.#flip(cell, characters[index], 180, run));
  }

  /** Puts `character` on a cell without moving anything. */
  #set(cell, character) {
    cell.dataset.c = character;
    cell.toggleAttribute('data-narrow', /[:/,.\s]/.test(character));
    cell.toggleAttribute('data-wide', character.codePointAt(0) > 0x2e7f);
    for (const half of cell.children) put(half, character);
  }

  /** One flip: the top half falls away showing the new character behind it. */
  async #flip(cell, character, duration, run) {
    const before = cell.dataset.c;
    if (before === character || run !== this.#run) return;
    const [top, bottom, foldTop, foldBottom] = cell.children;
    cell.dataset.c = character;
    cell.toggleAttribute('data-narrow', /[:/,.\s]/.test(character));
    cell.toggleAttribute('data-wide', character.codePointAt(0) > 0x2e7f);

    put(foldTop, before);
    put(foldBottom, character);
    put(top, character);
    foldTop.style.visibility = 'visible';
    try {
      await foldTop.animate([{ transform: 'rotateX(0deg)' }, { transform: 'rotateX(-90deg)' }], {
        duration: duration / 2,
        easing: 'ease-in',
      }).finished;
      foldTop.style.visibility = '';
      foldBottom.style.visibility = 'visible';
      await foldBottom.animate([{ transform: 'rotateX(90deg)' }, { transform: 'rotateX(0deg)' }], {
        duration: duration / 2,
        easing: 'ease-out',
      }).finished;
    } catch {
      // The animation was cancelled (the element left the page): finish in place
    }
    put(bottom, character);
    foldTop.style.visibility = '';
    foldBottom.style.visibility = '';
  }

  /** Runs a cell through the last few characters of its reel, ending on `target`. */
  async #runTo(cell, target, run) {
    const reel = reelOf(target);
    if (!reel) {
      await this.#flip(cell, ' ', 110, run);
      await this.#flip(cell, target, 220, run);
      return;
    }
    const at = reel.indexOf(target);
    const steps = Math.min(STEPS, reel.length - 1);
    for (let step = steps; step >= 0; step--) {
      if (run !== this.#run) break;
      await this.#flip(cell, reel[(at - step + reel.length * 2) % reel.length], STEP_MS, run);
    }
    // Interrupted by a newer run or not, the cell never rests on a wrong character
    if (run !== this.#run && this.isConnected) return;
    if (cell.dataset.c !== target) this.#set(cell, target);
  }
}

export function defineFlap() {
  if (!customElements.get('wego-flap')) customElements.define('wego-flap', WegoFlap);
}
