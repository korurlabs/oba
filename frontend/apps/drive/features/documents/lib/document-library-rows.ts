import { childrenOf, subfolderCountsOf } from "@/features/document-folders/lib/folder-tree";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import {
  hasPopoverDocumentFilter,
  toDocumentQuery,
  type DocumentFilterParams,
} from "./document-filters";

/**
 * One row of the documents table: a subfolder of the open folder with how
 * many folders sit directly in it, or a document in the open folder.
 */
export type DocumentLibraryRow =
  | { kind: "folder"; folder: DocumentFolder; subfolderCount: number }
  | { kind: "document"; document: DocumentListItem };

/** A row id unique across both kinds, as a folder and a document may share an id. */
export function documentLibraryRowId(row: DocumentLibraryRow): string {
  return row.kind === "folder" ? `folder:${row.folder.id}` : `document:${row.document.id}`;
}

/**
 * The rows of the documents table, as a file library shows them: the
 * subfolders of the open folder first, by name, then the page of documents
 * in the order the server sent them.
 *
 * The folder rows sit on the first page only, so paging and its summary count
 * documents alone. The search narrows them by name as it narrows the
 * documents by title. A popover filter hides them, as a folder has no
 * relation, legal entity, language or type to match. The recent view spans the
 * folders and lists documents alone.
 */
export function buildDocumentLibraryRows(
  folders: readonly DocumentFolder[],
  documents: readonly DocumentListItem[],
  filters: DocumentFilterParams
): DocumentLibraryRow[] {
  const query = toDocumentQuery(filters);
  const showFolders =
    filters.view === null && query.page === 1 && !hasPopoverDocumentFilter(filters);
  const search = query.search?.toLocaleLowerCase();
  const subfolderCounts = subfolderCountsOf(folders);

  const folderRows: DocumentLibraryRow[] = showFolders
    ? childrenOf(folders, filters.folder)
        .filter((folder) => !search || folder.name.toLocaleLowerCase().includes(search))
        .map((folder) => ({
          kind: "folder",
          folder,
          subfolderCount: subfolderCounts.get(folder.id) ?? 0,
        }))
    : [];
  const documentRows: DocumentLibraryRow[] = documents.map((document) => ({
    kind: "document",
    document,
  }));
  return [...folderRows, ...documentRows];
}
