/**
 * Zone `global`: 小安 on the pages outside a trip (the trip list, all expenses, all
 * documents, the profile), and on the trips made from there. This is the zone that makes
 * trips and deletes them.
 */
import { zoneActions } from "./lib/actions.ts";

export * from "./lib/properties.ts";
import "./lib/seen.ts";

export const globalActions = zoneActions({
  // The sample trip and the pages for people not signed in have zones of their own
  stay: (path) =>
    path !== "/" && !path.startsWith("/demo") && !path.startsWith("/login"),
});
