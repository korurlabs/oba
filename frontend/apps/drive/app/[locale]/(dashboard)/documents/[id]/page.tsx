import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { prefetchMentionedIn } from "@oba/shared/features/mentions/api/prefetch-mentioned-in";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { prefetchDocumentFolders } from "@/features/document-folders/lib/prefetch";
import { DocumentDetailView } from "@/features/documents/components/document-detail-view";
import { prefetchDocument } from "@/features/documents/lib/prefetch";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("documents.detail");
  return { title: t("title") };
}

/**
 * Document Detail Page
 *
 * Server-prefetches the document with its snapshots, the folders of the
 * library and the items that mention the document, so its heading, folder
 * path, PDF, details and "Mentioned in" panel render with data in the first
 * HTML payload. The source template's
 * name loads on mount, as its signed detail is fetched again whenever shown.
 * The dashboard layout gates auth.
 */
export default async function DocumentDetailPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const session = await auth();
  const organizationId = session?.user?.defaultOrganizationId;
  const queryClient = makeQueryClient();

  if (organizationId) {
    await Promise.all([
      prefetchDocument(queryClient, organizationId, id),
      prefetchDocumentFolders(queryClient, organizationId),
      prefetchMentionedIn(queryClient, organizationId, "DOCUMENT", id, "document-page"),
    ]);
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <DocumentDetailView documentId={id} />
    </HydrationBoundary>
  );
}
