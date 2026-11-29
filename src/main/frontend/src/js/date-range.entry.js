/**
 * <wego-date-range> with its calendar (Cally), as a file of its own:
 * static/js/dist/date-range.js. Fetched the first time a page shows the element
 * (lib/lazy-elements.js): only the trip form has one. Until it arrives — or when it cannot
 * be fetched — the two native date fields the server rendered work as they are.
 *
 * It shares no chunk with the bundle; see sortable.entry.js for what may be imported here.
 */
import { defineDateRange } from './elements/wego-date-range.js';

defineDateRange();
