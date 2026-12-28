/**
 * Zone `viewer`: 小華, who may only read 小芳's trip (京都三天). The trip has everything
 * the owner zone's has.
 */
import { zoneActions } from "./lib/actions.ts";
import { showsNothingToWriteWith } from "./lib/read-only.ts";
import { trips } from "./lib/seed.ts";

export * from "./lib/properties.ts";
import "./lib/seen.ts";

export const viewerActions = zoneActions({
  stay: (path) => path.startsWith(`/trips/${trips.kyoto}`),
  // Having left, 小華 cannot open the trip, and every later run starts on a refusal.
  // Leaving is in member.spec.ts.
  never: ["member-leave"],
});

/** A viewing member keeps a list of their own expenses, and may leave */
export const aViewerIsShownNothingToWriteWith = showsNothingToWriteWith(
  trips.kyoto,
  ["/personal-expenses", "/members/leave"],
);
