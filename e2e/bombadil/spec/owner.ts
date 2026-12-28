/**
 * Zone `owner`: 小明 on the trip he owns (東京五天), which has stops, expenses, todos, a
 * document and three people. Everything a trip's owner can do to a trip, short of
 * deleting it.
 */
import { zoneActions } from "./lib/actions.ts";
import { trips } from "./lib/seed.ts";

export * from "./lib/properties.ts";
import "./lib/seen.ts";

export const ownerActions = zoneActions({
  stay: (path) => path.startsWith(`/trips/${trips.tokyo}`),
  // Every run of the zone starts on this trip: with it gone they start on a 404.
  // Deleting a trip is done in the `global` zone, on trips made there.
  never: ["trip-delete"],
});
