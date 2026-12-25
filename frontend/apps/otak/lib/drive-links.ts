import { appUrl } from "@oba/shared/constants/apps";

/*
 * Pages in Drive, the app that owns the organization's documents. Each is
 * resolved against the run-time origin, so read it while rendering, never at
 * module load.
 */

/** Drive's document library narrowed to the documents of one relation. */
export function driveRelationDocumentsUrl(relationId: string): string {
  return `${appUrl("drive")}/documents?relation=${encodeURIComponent(relationId)}`;
}

/** One document in Drive, such as the one a snapshot was copied from. */
export function driveDocumentUrl(documentId: string): string {
  return `${appUrl("drive")}/documents/${encodeURIComponent(documentId)}`;
}
