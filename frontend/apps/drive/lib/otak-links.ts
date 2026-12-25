import { appUrl } from "@oba/shared/constants/apps";

/*
 * Pages in Otak, the app that owns the organization's relations. Each is
 * resolved against the run-time origin, so read it while rendering, never at
 * module load.
 */

/** One relation in Otak, such as the owner of a document. */
export function otakRelationUrl(relationId: string): string {
  return `${appUrl("otak")}/relations/${encodeURIComponent(relationId)}`;
}
