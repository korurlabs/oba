import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { prefetchDocumentFolders } from "@/features/document-folders/lib/prefetch";
import { DocumentsView } from "@/features/documents/components/documents-view";
import {
  loadDocumentFilterParams,
  toDocumentQuery,
} from "@/features/documents/lib/document-filters";
import { prefetchDocuments, prefetchLegalEntities } from "@/features/documents/lib/prefetch";

/**
 * Document List Page
 *
 * Thin async server component. It parses the URL with the parsers the view
 * uses and server-prefetches, under the keys the client hooks build, the
 * page of documents, the folders of the library and the legal entities, so
 * the table and its filters render with data in the first HTML payload. The
 * relations of the relation filter load in the browser: they need Otak
 * access, which only the client's current user tells. The dashboard layout
 * gates auth.
 */
export default async function DocumentsPage({
  searchParams,
}: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const filters = await loadDocumentFilterParams(searchParams);
  const session = await auth();
  const organizationId = session?.user?.defaultOrganizationId;
  const queryClient = makeQueryClient();

  // Mirrors the hooks' `enabled: !!organizationId` guard.
  if (organizationId) {
    await Promise.all([
      prefetchDocuments(queryClient, organizationId, toDocumentQuery(filters)),
      prefetchDocumentFolders(queryClient, organizationId),
      prefetchLegalEntities(queryClient, organizationId),
    ]);
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <DocumentsView />
    </HydrationBoundary>
  );
}
