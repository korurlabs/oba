"use client";

import { useQuery } from "@tanstack/react-query";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { getDocumentEditor } from "@oba/shared/features/documents/api";
import { DocumentEditorMode } from "@oba/shared/features/documents/schemas";
import { DOCUMENT_EDITOR_KEYS } from "@oba/shared/features/documents/hooks/query-keys";

/**
 * The signed config that opens a document in the office editor; waits for
 * the organization and an id. The config's token expires five minutes after
 * it is signed, so every mount fetches a new one and none is kept once the
 * editor closes. A focus or reconnect does not fetch again: the editor that
 * already started keeps its session, and a new config would not reach it.
 */
export function useDocumentEditor(
  documentId: string,
  mode: DocumentEditorMode = DocumentEditorMode.EDIT
) {
  const organizationId = useOrganizationId();
  return useQuery({
    queryKey: DOCUMENT_EDITOR_KEYS.editor(organizationId ?? "", documentId, mode),
    queryFn: () => getDocumentEditor(documentId, mode),
    enabled: !!organizationId && documentId !== "",
    staleTime: 0,
    gcTime: 0,
    refetchOnWindowFocus: false,
    refetchOnReconnect: false,
  });
}
