/**
 * Zone `public`: someone who is not signed in, on the pages without a trip: the landing
 * page with its reel, and signing in.
 */
import { zoneActions } from "./lib/actions.ts";

export * from "./lib/properties.ts";
import "./lib/seen.ts";

export const publicActions = zoneActions({
  stay: (path) => path === "/" || path.startsWith("/login"),
});
