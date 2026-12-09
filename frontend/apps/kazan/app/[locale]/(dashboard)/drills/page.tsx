import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { AllTicketsView } from "@/features/all-tickets/components/all-tickets-view";
import { DrillAccessGate } from "@/features/drills/components/drill-access-gate";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("drills");
  return { title: t("title"), description: t("description") };
}

/**
 * Drills: the drill register, which is the DRILL tickets of every
 * board the user is a member of. A drill is an ordinary ticket of type DRILL,
 * so the page is the cross-board ticket list pinned to that type, as the
 * Incidents page is to INCIDENT.
 *
 * Server-prefetches "me" for the same reason as the Incidents page: the first
 * ticket params derive from the user's saved "drills" filter preferences, and
 * the access gate needs the user's role. A guest of the organization gets the
 * gate's no-access state instead of the register.
 */
export default async function DrillsPage() {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "drills-page");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <DrillAccessGate>
        <AllTicketsView variant="drills" />
      </DrillAccessGate>
    </HydrationBoundary>
  );
}
