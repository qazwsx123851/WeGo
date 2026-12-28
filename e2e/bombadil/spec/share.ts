/**
 * Zone `share`: someone who is not signed in and opened the share link of 小芳's trip
 * (京都三天). They read the trip's own pages and are not a member.
 */
import { zoneActions } from "./lib/actions.ts";
import { showsNothingToWriteWith } from "./lib/read-only.ts";
import { trips } from "./lib/seed.ts";

export * from "./lib/properties.ts";
import "./lib/seen.ts";

export const shareActions = zoneActions({
  stay: (path) => path.startsWith(`/trips/${trips.kyoto}`),
});

export const aShareLinkShowsNothingToWriteWith = showsNothingToWriteWith(
  trips.kyoto,
  [],
);
