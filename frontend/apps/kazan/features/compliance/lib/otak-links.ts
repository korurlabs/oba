import { appUrl } from "@oba/shared/constants/apps";

/*
 * Pages in Otak, the app that owns the organization's relations. Each is
 * resolved against the run-time origin, so read it while rendering, never at
 * module load.
 */

/** Otak's list of relations, where a supplier is added. */
export function otakRelationsUrl(): string {
  return `${appUrl("otak")}/relations`;
}

/** One relation in Otak, such as the supplier of an asset. */
export function otakRelationUrl(relationId: string): string {
  return `${otakRelationsUrl()}/${encodeURIComponent(relationId)}`;
}
