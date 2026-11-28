/**
 * <wego-sortable> with SortableJS, as a file of its own: static/js/dist/sortable.js.
 * Fetched the first time a page shows the element (lib/lazy-elements.js), so the pages
 * without a list to rearrange — most of them — do not pay for dragging.
 *
 * It shares no chunk with the bundle. What the element imports besides SortableJS
 * (announce, flip, reduced motion) is copied into this file; those helpers keep no state,
 * so a second copy behaves as the first. Do not import a module with state from here
 * (the notification region, the layer stack): reach those through `WeGo.ui`.
 */
import { defineSortable } from './elements/wego-sortable.js';

defineSortable();
