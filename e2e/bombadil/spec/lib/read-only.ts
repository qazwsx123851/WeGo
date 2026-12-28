/**
 * For the zones of someone who may only read a trip: a viewing member, and a person with
 * a share link.
 */
import { always, type Formula } from "@antithesishq/bombadil";
import { extract } from "@antithesishq/bombadil/browser";

/**
 * CLAUDE.md, "核心實體與權限": a viewer may not edit stops or expenses, remove members or
 * delete the trip; a person with a share link may only read. And docs/CONTRIB.md,
 * "分享連結": the ways in to a write are wrapped in `canEdit`／`isOwner`. So the pages of
 * the trip show such a reader no form that writes and no link to a form.
 *
 * `own` lists what the reader may still do, as the endings of addresses under the trip: a
 * viewing member keeps their own expenses and may leave.
 */
export function showsNothingToWriteWith(
  tripId: string,
  own: string[],
): Formula {
  const waysIn = extract((state) => {
    const trip = `/trips/${tripId}`;
    if (!state.window.location.pathname.startsWith(trip)) return [];
    const allowed = (path: string) =>
      own.some((ending) => path.startsWith(trip + ending));
    const pathOf = (address: string | null) =>
      new URL(address ?? "", state.window.location.href).pathname;

    const found: string[] = [];
    for (const form of state.document.querySelectorAll("form")) {
      if (form.method.toLowerCase() !== "post") continue;
      const path = pathOf(form.getAttribute("action"));
      if (path.startsWith(trip) && !allowed(path)) found.push(`form ${path}`);
    }
    for (const link of state.document.querySelectorAll("a[href]")) {
      const path = pathOf(link.getAttribute("href"));
      if (
        path.startsWith(trip) &&
        /\/(new|create|edit|duplicate|upload|optimize)$/.test(path) &&
        !allowed(path)
      ) {
        found.push(`link ${path}`);
      }
    }
    return found;
  });
  return always(() => waysIn.current.length === 0);
}
