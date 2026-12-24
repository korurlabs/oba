import type { Metadata } from "next";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { notFound } from "next/navigation";
import { getTranslations } from "next-intl/server";
import { createLoader, type SearchParams } from "nuqs/server";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { MailView } from "@/features/mail/components/mail-view";
import { mailParams } from "@/features/mail/hooks/mail-params";
import { mailOwner } from "@/features/mail/lib/mail-owner";
import { prefetchMails } from "@/features/mail/lib/prefetch";
import { MailFolderSchema, MailViewSchema } from "@/features/mail/schemas";

const loadMailParams = createLoader(mailParams);

export async function generateMetadata({
  params,
}: {
  params: Promise<{ folder: string }>;
}): Promise<Metadata> {
  const { folder } = await params;
  const t = await getTranslations("menu.folders");
  const known = MailFolderSchema.safeParse(folder);
  return { title: known.success ? t(known.data) : MailViewSchema.safeParse(folder).data };
}

/**
 * Mail list
 *
 * One folder or shared mailbox. The list, with the search of the URL, and the
 * open mail are prefetched, so the page renders with data in the first HTML
 * payload; a segment that names neither answers 404. The dashboard layout gates auth.
 */
export default async function MailFolderPage({
  params,
  searchParams,
}: {
  params: Promise<{ folder: string }>;
  searchParams: Promise<SearchParams>;
}) {
  const view = MailViewSchema.safeParse((await params).folder);
  if (!view.success) notFound();

  const { search, filter, mail } = await loadMailParams(searchParams);
  const session = await auth();
  const owner = mailOwner(session?.sub, session?.user?.defaultOrganizationId);
  const queryClient = makeQueryClient();
  if (owner) {
    const request = {
      view: view.data,
      search: search ?? undefined,
      unreadOnly: filter === "unread",
    };
    await prefetchMails(queryClient, owner, request, mail);
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      {/* Keyed, so a folder never starts from the state of the one before it. */}
      <MailView key={view.data} view={view.data} />
    </HydrationBoundary>
  );
}
