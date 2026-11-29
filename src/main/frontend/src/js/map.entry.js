/**
 * The map of the route page, as a file of its own: static/js/dist/map.js. Leaflet is the
 * heaviest thing the app has, and it is wanted on one page, by a reader who is looking at
 * the map — so it is fetched when the map is first shown (pages/route-map.js), never
 * before.
 *
 * Leaflet 1.9 (BSD-2-Clause, © 2010–2023 Volodymyr Agafonkin, © 2010–2011 CloudMade) with
 * the map tiles of OpenStreetMap (© OpenStreetMap contributors, ODbL). The tiles come from
 * tile.openstreetmap.org, whose usage policy asks for the credit on the map and for the
 * page's address as the referrer; both are left as Leaflet does them.
 *
 * Leaflet's stylesheet travels inside this file and is adopted by the document when the
 * first map is made: no second request, and no moment at which the map is measured before
 * its styles are there. It goes into a layer of its own under the app's components
 * (`components.vendor`): above the reset, so Leaflet looks as it means to, and below every
 * rule of the app, so components/map.css can give it the app's fonts, colours and sizes
 * without out-weighing Leaflet's selectors. Outside any layer it would win over all of them.
 *
 * It shares no chunk with the bundle; what it imports from lib/ keeps no state.
 */
import L from 'leaflet';
import leafletStyles from 'leaflet/dist/leaflet.css';
import { prefersReducedMotion } from './lib/reduced-motion.js';

const TILES = 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
const CREDIT =
  '&copy; <a href="https://www.openstreetmap.org/copyright" target="_blank" rel="noopener noreferrer">OpenStreetMap</a> 貢獻者';

/** A single stop is shown at street level, not as close as the tiles go. */
const CLOSEST = 16;
const PIN = 36;
/** How far apart pins at the same position stand, in px. */
const SHIFT = 16;

let adopted = false;

function adoptStyles() {
  if (adopted) return;
  const sheet = new CSSStyleSheet();
  sheet.replaceSync(`@layer components.vendor {${leafletStyles}}`);
  document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
  adopted = true;
}

/** The button that brings every stop back into view. */
const FitControl = L.Control.extend({
  options: { position: 'topleft' },
  onAdd() {
    const button = L.DomUtil.create('button', 'route-map__fit');
    button.type = 'button';
    button.textContent = '全部站點';
    button.dataset.testid = 'route-map-fit';
    L.DomEvent.disableClickPropagation(button);
    L.DomEvent.on(button, 'click', () => this.options.onFit());
    return button;
  },
});

/**
 * @param {HTMLElement} canvas where the map goes; it must have a size
 * @param {object} options
 * @param {(id: string) => void} options.onPick a stop was chosen on the map
 * @returns {{show: Function, highlight: Function, resize: Function, destroy: Function}}
 */
export function createRouteMap(canvas, { onPick }) {
  adoptStyles();
  const still = prefersReducedMotion();
  const map = L.map(canvas, {
    zoomControl: false,
    zoomAnimation: !still,
    fadeAnimation: !still,
    markerZoomAnimation: !still,
    // Half steps: fitting a day's stops wastes less of a small map
    zoomSnap: 0.5,
  });
  map.attributionControl.setPrefix(false);
  canvas.setAttribute('role', 'region');
  canvas.setAttribute('aria-label', '地圖畫面：方向鍵移動，加號與減號縮放');

  const tiles = L.tileLayer(TILES, { maxZoom: 19, attribution: CREDIT });
  // The stops and the lines do not need the tiles. When none arrives the page says so
  // (data-tiles, components/map.css) and the map is what it can be: the stops in place.
  tiles.on('tileload', () => {
    canvas.dataset.tiles = 'ok';
  });
  tiles.on('tileerror', () => {
    if (canvas.dataset.tiles !== 'ok') canvas.dataset.tiles = 'failed';
  });
  tiles.addTo(map);

  const lines = L.layerGroup().addTo(map);
  const pins = L.layerGroup().addTo(map);
  /** @type {Map<string, L.Marker>} */
  const byId = new Map();
  let bounds = null;
  let active = null;
  // Leaflet draws nothing — a pin has no element — until the map has been given a view
  let placed = false;
  // Once the reader has moved the map it is theirs: a new size does not take it back
  let moved = false;

  const fit = () => {
    moved = false;
    placed = true;
    if (bounds) map.fitBounds(bounds, { padding: [PIN, PIN], maxZoom: CLOSEST, animate: false });
    else map.setView([0, 0], 1, { animate: false });
  };

  L.control.zoom({ position: 'topleft', zoomInTitle: '放大', zoomOutTitle: '縮小' }).addTo(map);
  new FitControl({ onFit: fit }).addTo(map);
  // Choosing a stop, or asking for all of them, is not moving the map
  for (const type of ['pointerdown', 'wheel']) {
    canvas.addEventListener(type, (event) => {
      if (!event.target.closest?.('.route-map__fit, .route-map__pin')) moved = true;
    });
  }
  canvas.addEventListener('keydown', (event) => {
    if (event.target === canvas && /^(Arrow|[-+=_]$)/.test(event.key)) moved = true;
  });

  function mark(id, on) {
    const marker = byId.get(id);
    if (!marker) return;
    marker.getElement()?.classList.toggle('is-active', on);
    marker.setZIndexOffset(on ? 1000 : 0);
  }

  return {
    /**
     * @param {ReturnType<import('./lib/route-stops.js').planOf>} plan
     * @param {object} [options]
     * @param {boolean} [options.fit] bring every stop into view
     */
    show(plan, { fit: wanted = false } = {}) {
      lines.clearLayers();
      pins.clearLayers();
      byId.clear();
      bounds = plan.pins.length ? L.latLngBounds(plan.pins.map((pin) => [pin.lat, pin.lng])) : null;
      if (wanted || !placed) fit();

      for (const leg of plan.legs) {
        L.polyline([leg.from, leg.to], {
          className: leg.walk ? 'route-map__leg route-map__leg--walk' : 'route-map__leg',
          interactive: false,
        }).addTo(lines);
      }
      for (const pin of plan.pins) {
        const face = document.createElement('span');
        face.textContent = String(pin.number);
        const marker = L.marker([pin.lat, pin.lng], {
          icon: L.divIcon({
            className: 'route-map__pin',
            html: face,
            iconSize: [PIN, PIN],
            iconAnchor: [PIN / 2 - pin.shift * SHIFT, PIN / 2],
          }),
          // The list is the way to a stop with the keyboard; here a pin is a picture of it
          keyboard: false,
          title: pin.name,
          riseOnHover: true,
        });
        marker.on('click', () => onPick(pin.id));
        marker.addTo(pins);
        const element = marker.getElement();
        element.setAttribute('role', 'img');
        element.setAttribute('aria-label', `第 ${pin.number} 站：${pin.name}`);
        element.dataset.id = pin.id;
        element.dataset.testid = 'route-map-pin';
        byId.set(pin.id, marker);
      }

      if (active) mark(active, true);
      canvas.dataset.pins = String(plan.pins.length);
    },

    /** @param {string|null} id the stop to tell apart, or null for none */
    highlight(id) {
      if (active === id) return;
      if (active) mark(active, false);
      active = id;
      if (active) mark(active, true);
    },

    /** The canvas has another size. */
    resize() {
      map.invalidateSize({ pan: false });
      if (!moved) fit();
    },

    destroy() {
      map.remove();
    },
  };
}
