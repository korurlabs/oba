"use client";

import { parseAsString, parseAsStringEnum, useQueryStates } from "nuqs";
import { BATTLEFIELD_SIGNALS } from "../lib/battlefield-overview";
import { PipelineStage } from "../schemas";

/**
 * The battlefield's open drawer and owner filter in the URL, so a reload or
 * a shared link shows the same view. The drawer lists a stage or a signal,
 * never both. A value that is no stage or signal parses to null and opens
 * nothing; `owner` is a member's user id or "none" for unowned relations.
 */
export const battlefieldParams = {
  stage: parseAsStringEnum(Object.values(PipelineStage)),
  signal: parseAsStringEnum([...BATTLEFIELD_SIGNALS]),
  owner: parseAsString,
};

/** The open drawer and the owner filter, synced with the URL. */
export function useBattlefieldParams() {
  return useQueryStates(battlefieldParams);
}
