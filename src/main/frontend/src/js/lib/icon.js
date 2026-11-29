/**
 * Icons for elements built in script. Templates use the `fragments/ui/icon` fragment; both
 * point at the same sprite (static/images/icons.svg).
 */

const SVG_NS = 'http://www.w3.org/2000/svg';

let spriteUrl;

/** The sprite's address. The layout publishes it because the URL carries a content hash. */
function sprite() {
  spriteUrl ??= document.querySelector('meta[name="wego-icons"]')?.content ?? '/images/icons.svg';
  return spriteUrl;
}

/**
 * @param {string} name symbol id without the "i-" prefix
 * @param {16|20|24} [size]
 * @returns {SVGSVGElement} a decorative icon (aria-hidden)
 */
export function icon(name, size = 20) {
  const svg = document.createElementNS(SVG_NS, 'svg');
  svg.setAttribute('class', `ui-icon ui-icon--${size}`);
  svg.setAttribute('aria-hidden', 'true');
  svg.setAttribute('focusable', 'false');
  const use = document.createElementNS(SVG_NS, 'use');
  use.setAttribute('href', `${sprite()}#i-${name}`);
  svg.appendChild(use);
  return svg;
}
