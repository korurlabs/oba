import { appUrl } from "@oba/shared/constants/apps";

/*
 * Pages in Aru, the app that owns the organization's documents. Each is
 * resolved against the run-time origin, so read it while rendering, never at
 * module load.
 */

/** Aru's document library narrowed to the documents of one relation. */
export function aruRelationDocumentsUrl(relationId: string): string {
  return `${appUrl("aru")}/documents?relation=${encodeURIComponent(relationId)}`;
}

/** One document in Aru, such as the one a snapshot was copied from. */
export function aruDocumentUrl(documentId: string): string {
  return `${appUrl("aru")}/documents/${encodeURIComponent(documentId)}`;
}
