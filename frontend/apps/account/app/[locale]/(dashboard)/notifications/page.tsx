/**
 * Notifications Page
 *
 * Thin async server component. It parses the URL with the parsers the list
 * uses and server-prefetches the notifications under the key the client hook
 * builds, so the list renders with its rows in the first HTML payload. The
 * dashboard layout gates auth.
 */

import type { Metadata } from "next";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { getTranslations } from "next-intl/server";
import { OrganizationIdProvider } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { InboxPage } from "@/features/inbox/components/inbox-page";
import { loadInboxFilterParams, toInboxQuery } from "@/features/inbox/lib/inbox-filters";
import { prefetchInboxNotifications } from "@/features/inbox/lib/prefetch";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("notifications");
  return {
    title: t("title"),
    description: t("subtitle"),
  };
}

export default async function NotificationsPage({
  searchParams,
}: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const filters = await loadInboxFilterParams(searchParams);
  const session = await auth();
  const organizationId = session?.user?.defaultOrganizationId ?? null;
  const queryClient = makeQueryClient();

  // Mirrors the hook, which sends nothing without an organization.
  if (organizationId) {
    await prefetchInboxNotifications(queryClient, organizationId, toInboxQuery(filters));
  }

  // The client reads its session only after mount. Without the server's
  // organization the first render would not find the prefetched rows.
  return (
    <OrganizationIdProvider organizationId={organizationId}>
      <HydrationBoundary state={dehydrate(queryClient)}>
        <InboxPage />
      </HydrationBoundary>
    </OrganizationIdProvider>
  );
}
