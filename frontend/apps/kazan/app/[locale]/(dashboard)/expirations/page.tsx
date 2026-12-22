import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { AllTicketsView } from "@/features/all-tickets/components/all-tickets-view";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("sidebar");
  return { title: t("expirations") };
}

/**
 * Expirations page: the EXPIRATION tickets of every board the user is a
 * member of, soonest expiry first.
 *
 * Server-prefetches "me" for the same reason as the Incidents page: the first
 * ticket params derive from the user's saved "expirations" filter
 * preferences, which arrive in the me response. The list itself stays
 * client-fetched, because its key embeds those params merged with the URL.
 */
export default async function ExpirationsPage() {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "expirations-page");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <AllTicketsView variant="expirations" />
    </HydrationBoundary>
  );
}
