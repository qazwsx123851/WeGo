/**
 * Features the server can turn off without a deployment (application.yml, `wego.features.*`;
 * docs/RUNBOOK.md): live updates, offline reading, the assistant's streamed answers.
 *
 * The layout lists the ones that are on:
 *   <meta name="wego-features" content="assistant-streaming live-updates offline">
 * A page without the list has none of them.
 */

/**
 * @param {ParentNode} [root=document]
 * @returns {Set<string>} the names of the features that are on
 */
export function enabledFeatures(root = document) {
  const list = root.querySelector('meta[name="wego-features"]')?.getAttribute('content') ?? '';
  return new Set(list.split(/\s+/).filter(Boolean));
}

/**
 * @param {'live-updates'|'offline'|'assistant-streaming'} name
 * @param {ParentNode} [root=document]
 * @returns {boolean}
 */
export function featureOn(name, root = document) {
  return enabledFeatures(root).has(name);
}
