/**
 * For the coverage report only (bombadil/coverage.mjs): what a person could have acted on
 * in each state, by `data-testid`. The report compares it with what Bombadil did act on,
 * and with the ids the templates have: "on screen and never touched" and "never on
 * screen" are different things to do something about.
 *
 * Not a rule, and kept out of what Bombadil takes two states to be the same by.
 */
import { extract } from "@antithesishq/bombadil/browser";

export const offered = extract((state) => {
  const ids = new Set<string>();
  const acted =
    "a[data-testid], button[data-testid], input[data-testid], select[data-testid], textarea[data-testid], summary[data-testid], [role][data-testid]";
  for (const element of state.document.querySelectorAll(acted)) {
    const box = element.getBoundingClientRect();
    if (box.width > 0 && box.height > 0) {
      ids.add(element.getAttribute("data-testid")!);
    }
  }
  return [...ids].sort();
}).setStateKeyBehavior("excluded");
