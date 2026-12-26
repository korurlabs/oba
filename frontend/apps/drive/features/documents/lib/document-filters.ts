import { createLoader, parseAsInteger, parseAsString, parseAsStringEnum } from "nuqs/server";
import type { Values } from "nuqs";
import {
  DocumentLanguageSchema,
  DocumentTypeSchema,
} from "@oba/shared/features/document-templates/schemas";
import {
  DOCUMENT_LIMITS,
  DOCUMENTS_PAGE_SIZE,
  type DocumentQueryRequest,
} from "@oba/shared/features/documents/schemas";

/**
 * The views of the library beside its folders: `recent` is every document,
 * in whichever folder, last changed first.
 */
export const DOCUMENT_VIEWS = ["recent"] as const;

/**
 * The document list's view, folder, search, relation, legal entity, language, type
 * and page in the URL, so a filtered list can be reloaded and shared, a
 * relation can link to its own documents with `?relation=<id>`, and the
 * browser's back button returns to the folder before. Server-safe:
 * the list page parses the same parsers to prefetch under the key the
 * client builds.
 */
export const documentFilterParams = {
  view: parseAsStringEnum([...DOCUMENT_VIEWS]),
  folder: parseAsString,
  search: parseAsString,
  relation: parseAsString,
  legalEntity: parseAsString,
  language: parseAsStringEnum(DocumentLanguageSchema.options),
  type: parseAsStringEnum(DocumentTypeSchema.options),
  page: parseAsInteger.withDefault(1),
};

export type DocumentFilterParams = Values<typeof documentFilterParams>;

export const loadDocumentFilterParams = createLoader(documentFilterParams);

/**
 * The query the list sends for its URL state. Absent filters are left out,
 * so the client and the server prefetch build the same key. A search longer
 * than the server takes is cut to its limit rather than refused. The list
 * shows one level of the library: the documents filed directly in the open
 * folder, or at the root those filed in no folder. Only the recent view spans
 * every folder; the server already answers last changed first.
 */
export function toDocumentQuery(filters: DocumentFilterParams): DocumentQueryRequest {
  const query: DocumentQueryRequest = {
    page: Math.max(1, filters.page),
    amount: DOCUMENTS_PAGE_SIZE,
  };
  if (filters.view !== "recent") {
    if (filters.folder) query.folderId = filters.folder;
    else query.rootOnly = true;
  }
  const search = filters.search?.trim().slice(0, DOCUMENT_LIMITS.searchMax);
  if (search) query.search = search;
  if (filters.relation) query.relationId = filters.relation;
  if (filters.legalEntity) query.legalEntityId = filters.legalEntity;
  if (filters.language) query.language = filters.language;
  if (filters.type) query.type = filters.type;
  return query;
}

/**
 * True when the list is narrowed by anything other than its folder and page.
 * The open folder is where the list is, not a filter on it.
 */
export function hasActiveDocumentFilter(filters: DocumentFilterParams): boolean {
  return !!filters.search?.trim() || hasPopoverDocumentFilter(filters);
}

/**
 * True when a filter of the popover narrows the list. Folders have no
 * relation, legal entity, language or type, so these filters hide the folder
 * rows.
 */
export function hasPopoverDocumentFilter(filters: DocumentFilterParams): boolean {
  return !!filters.relation || !!filters.legalEntity || !!filters.language || !!filters.type;
}
