import type { Metadata } from "next";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { notFound } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { prefetchMentionedIn } from "@oba/shared/features/mentions/api/prefetch-mentioned-in";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { PageView } from "@/features/pages/components/page-view";
import { prefetchPage, requirePageId } from "@/features/pages/lib/prefetch";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pages.view");
  return { title: t("title") };
}

/**
 * Page Detail
 *
 * Server-prefetches the page and the items that mention it, so its title,
 * body and "Mentioned in" panel render with data in the first HTML payload; a segment that is not a page id, or a page the server
 * does not show, answers 404 unless the caller can restore the page from the
 * trash. The dashboard layout gates auth.
 */
export default async function PageDetailPage({
  params,
}: {
  params: Promise<{ locale: string; pageId: string }>;
}) {
  const { locale, pageId } = await params;
  requirePageId(pageId);
  const session = await auth();
  const organizationId = session?.user?.defaultOrganizationId;
  const queryClient = makeQueryClient();

  if (organizationId) {
    const [found] = await Promise.all([
      prefetchPage(queryClient, organizationId, pageId, locale),
      prefetchMentionedIn(queryClient, organizationId, "KALKAN_PAGE", pageId, "page-detail"),
    ]);
    if (!found) notFound();
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <PageView pageId={pageId} />
    </HydrationBoundary>
  );
}
