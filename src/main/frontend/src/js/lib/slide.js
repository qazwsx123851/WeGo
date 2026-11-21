/**
 * A sliding indicator: one "thumb" that sits behind the selected item of a group and
 * moves to another item when the selection changes. Used by the navigation bar and by the
 * segmented control.
 *
 * Markup the caller provides: the thumb and the items share one positioned ancestor (the
 * group, `position: relative`), and the thumb is absolutely positioned at its top left.
 * The thumb takes the item's size and place, so it works for a row and for a column.
 */
import { prefersReducedMotion } from './reduced-motion.js';

/**
 * @param {HTMLElement} thumb
 * @returns {{place: (item: HTMLElement|null, options?: {animate?: boolean}) => void}}
 */
export function createSlider(thumb) {
  return {
    /**
     * Puts the thumb behind `item`; hides it when there is no item.
     * `animate: false` places it at once (first paint, resize).
     */
    place(item, { animate = true } = {}) {
      if (!item) {
        thumb.hidden = true;
        return;
      }
      const jump = !animate || thumb.hidden || prefersReducedMotion();
      thumb.hidden = false;
      if (jump) thumb.style.transition = 'none';
      thumb.style.width = `${item.offsetWidth}px`;
      thumb.style.height = `${item.offsetHeight}px`;
      thumb.style.transform = `translate(${item.offsetLeft}px, ${item.offsetTop}px)`;
      if (jump) {
        void thumb.offsetWidth; // apply without the transition, then give it back
        thumb.style.transition = '';
      }
    },
  };
}
