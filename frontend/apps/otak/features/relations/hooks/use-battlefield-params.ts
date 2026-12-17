"use client";

import { parseAsStringEnum, useQueryStates } from "nuqs";
import { PipelineStage } from "../schemas";

/**
 * The battlefield's open drawer in the URL, so a reload or a shared link
 * opens the same stage. A value that is no stage parses to null and opens
 * nothing.
 */
export const battlefieldParams = {
  stage: parseAsStringEnum(Object.values(PipelineStage)),
};

/** The stage whose drawer is open, synced with the URL. */
export function useBattlefieldParams() {
  return useQueryStates(battlefieldParams);
}
