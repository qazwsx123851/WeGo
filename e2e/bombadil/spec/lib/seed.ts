/**
 * What run.mjs prepared before the campaign: the trips of bombadil/seed.setup.ts and the
 * files an upload may pick. The file is written on every run (bombadil/out/ is not in the
 * repository), so the specifications can only be type-checked after a seed.
 */
import seed from "../../out/seed.json";

export const trips: { tokyo: string; kyoto: string; taipei: string } =
  seed.trips;

/** Absolute paths: Bombadil hands them to the browser as they are */
export const files: { picture: string; text: string } = seed.files;
