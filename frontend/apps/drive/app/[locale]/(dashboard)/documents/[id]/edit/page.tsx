import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { DocumentEditor } from "@/features/documents/components/document-editor";
import { prefetchDocument } from "@/features/documents/lib/prefetch";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("documents.editor");
  return { title: t("title") };
}

/**
 * Document Editor Page
 *
 * Server-prefetches the document so its title renders in the first HTML
 * payload. The signed editor config is not prefetched: it carries a token
 * that lives minutes, so the client fetches it on every visit. The dashboard
 * layout gates auth.
 */
export default async function DocumentEditorPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const session = await auth();
  const organizationId = session?.user?.defaultOrganizationId;
  const queryClient = makeQueryClient();

  if (organizationId) {
    await prefetchDocument(queryClient, organizationId, id);
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <DocumentEditor documentId={id} />
    </HydrationBoundary>
  );
}
