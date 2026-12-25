import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { DocumentCreateView } from "@/features/documents/components/document-create-view";
import { loadDocumentCreateParams } from "@/features/documents/lib/document-create-link";
import { prefetchLegalEntities } from "@/features/documents/lib/prefetch";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("documents");
  return { title: t("newTitle") };
}

/**
 * New Document Page
 *
 * Server-prefetches the legal entities the form chooses from; the layout holds
 * the folders. The template loads on mount, as its signed PDF link is fetched again
 * whenever shown. The dashboard layout gates auth.
 */
export default async function DocumentCreatePage({
  searchParams,
}: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const { template, folder, relation } = await loadDocumentCreateParams(searchParams);
  const session = await auth();
  const organizationId = session?.user?.defaultOrganizationId;
  const queryClient = makeQueryClient();

  if (organizationId) await prefetchLegalEntities(queryClient, organizationId);

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <DocumentCreateView templateId={template || null} folderId={folder} relationId={relation} />
    </HydrationBoundary>
  );
}
