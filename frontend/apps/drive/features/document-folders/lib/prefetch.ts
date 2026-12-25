import type { QueryClient } from "@tanstack/react-query";
import { listDocumentFolders } from "../api";
import { DOCUMENT_FOLDER_KEYS } from "../hooks/query-keys";

/*
 * Server-side prefetch of the folders, under the key and with the api
 * function the client hook uses. Best-effort: on failure the error is logged
 * and the client hook fetches on mount.
 */

export async function prefetchDocumentFolders(
  queryClient: QueryClient,
  organizationId: string
): Promise<void> {
  try {
    queryClient.setQueryData(
      DOCUMENT_FOLDER_KEYS.list(organizationId),
      await listDocumentFolders()
    );
  } catch (error) {
    console.error("[document-folders] prefetch failed, the client will refetch:", error);
  }
}
