/**
 * Zone `demo`: someone who is not signed in, on the sample trip. The pages are the
 * product's own and show the ways in to adding and editing; every write is stopped and
 * answered with an invitation to sign in (docs/CONTRIB.md, "demo 行程").
 */
import { zoneActions } from "./lib/actions.ts";

export * from "./lib/properties.ts";
import "./lib/seen.ts";

export const demoActions = zoneActions({
  stay: (path) => path.startsWith("/demo/"),
});
