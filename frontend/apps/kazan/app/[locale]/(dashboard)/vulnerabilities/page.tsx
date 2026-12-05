import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listVulnerabilities } from "@/features/vulnerabilities/api";
import { VULNERABILITY_KEYS } from "@/features/vulnerabilities/hooks/query-keys";
import {
  loadVulnerabilityFilterParams,
  toVulnerabilityListParams,
} from "@/features/vulnerabilities/hooks/vulnerability-filter-params";
import { VulnerabilityAccessGate } from "@/features/vulnerabilities/components/vulnerability-access-gate";
import { VulnerabilityList } from "@/features/vulnerabilities/components/vulnerability-list";
import { isVulnerabilitiesClosedOnServer } from "@/features/vulnerabilities/lib/vulnerability-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("vulnerabilities");
  return { title: t("title"), description: t("description") };
}

interface VulnerabilitiesPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Vulnerabilities: the weaknesses that affect the organization, worst impact
 * first. Server-prefetches the "me" query, which decides whether the delete
 * control shows, and the page of the list that the URL names, parsed with
 * the client's own parsers, so the table renders with data in the first HTML
 * payload. The dashboard layout already gates auth; a guest of the
 * organization, whom the API refuses the vulnerabilities, gets the gate's
 * no-access state instead.
 */
export default async function VulnerabilitiesPage({ searchParams }: VulnerabilitiesPageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "vulnerabilities-page");

  // Best-effort as well: on a failure the client fetches through
  // useVulnerabilities. Skipped without Kazan in the organization and for a
  // guest: the API would refuse it, and a no-access state takes the page.
  if (!(await isKazanClosedOnServer()) && !(await isVulnerabilitiesClosedOnServer())) {
    const params = toVulnerabilityListParams(loadVulnerabilityFilterParams(await searchParams));
    try {
      queryClient.setQueryData(VULNERABILITY_KEYS.list(params), await listVulnerabilities(params));
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[vulnerabilities-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <VulnerabilityAccessGate>
        <VulnerabilityList />
      </VulnerabilityAccessGate>
    </HydrationBoundary>
  );
}
