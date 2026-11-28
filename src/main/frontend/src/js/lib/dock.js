/**
 * A panel that stands beside the page instead of over it (docs/ui-design-guide.md, 斷點與
 * 版面; openspec/changes/ui-refactor/design.md, 桌機面板停靠).
 *
 * From 1280px the two sheets marked `data-dock` — the one whose content has an address
 * (#route-sheet) and the assistant — are docked: no scrim, the page stays usable and gives
 * the panel's width away (components/sheet.css). Below that, and for every other sheet,
 * nothing changes: the sheet covers the page and holds the focus.
 *
 * 1280 and not 1024: beside the navigation (176px) and the panel (440px) a page 1024px
 * wide would keep about 408px.
 */
export const DOCK_FROM = '(min-width: 1280px)';

/**
 * @param {Element} sheet
 * @param {{ matches: boolean }} [media] the width's media query; default: the window's
 * @returns {boolean} true when `sheet` stands beside the page at this width
 */
export function isDocked(sheet, media = window.matchMedia(DOCK_FROM)) {
  return sheet.hasAttribute('data-dock') && media.matches;
}

/**
 * Whether a form under `root` holds something the reader typed, chose or attached and has
 * not sent: a field that differs from what the page gave it.
 *
 * Hidden fields are not looked at (their value and their default are the same thing to the
 * browser), nor are disabled ones, nor fields outside a form (a filter, a search).
 *
 * @param {ParentNode} root
 * @returns {boolean}
 */
export function hasUnsavedInput(root) {
  for (const field of root.querySelectorAll('form input, form textarea, form select')) {
    if (field.disabled || field.type === 'hidden') continue;
    if (field.type === 'checkbox' || field.type === 'radio') {
      if (field.checked !== field.defaultChecked) return true;
    } else if (field.type === 'file') {
      if (field.files?.length > 0) return true;
    } else if (field.type === 'select-one') {
      // Without a `selected` attribute the first option is the default
      const initial = Math.max(0, [...field.options].findIndex((option) => option.defaultSelected));
      if (field.selectedIndex !== initial) return true;
    } else if (field.type === 'select-multiple') {
      if ([...field.options].some((option) => option.selected !== option.defaultSelected)) return true;
    } else if (field.value !== field.defaultValue) {
      return true;
    }
  }
  return false;
}
