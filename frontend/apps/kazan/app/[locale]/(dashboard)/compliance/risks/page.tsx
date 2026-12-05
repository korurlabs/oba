import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listRisks } from "@/features/compliance/api";
import { RISK_KEYS } from "@/features/compliance/hooks/query-keys";
import {
  loadRiskFilterParams,
  toRiskListParams,
} from "@/features/compliance/hooks/register-filter-params";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { RiskRegister } from "@/features/compliance/components/risk-register";
import { isComplianceClosedOnServer } from "@/features/compliance/lib/compliance-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance.risks");
  return { title: t("title"), description: t("subtitle") };
}

interface RisksPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Risks Page
 *
 * The organization's risk register with its heat map. Server-prefetches the
 * "me" query, which decides whether the write buttons show, and the risk
 * list under the URL's filters, parsed with the client's own parsers, so the
 * heat map and table render with data in the first HTML payload. A guest
 * gets the gate's no-access state instead.
 */
export default async function RisksPage({ searchParams }: RisksPageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "compliance-risks-page");

  // Best-effort as well: on a failure the client fetches through useRisks.
  // Skipped without Kazan in the organization or for a guest: the API would
  // refuse it, and the no-access panel takes the place of the page.
  if (!(await isKazanClosedOnServer()) && !(await isComplianceClosedOnServer())) {
    const params = toRiskListParams(loadRiskFilterParams(await searchParams));
    try {
      queryClient.setQueryData(RISK_KEYS.list(params), await listRisks(params));
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[compliance-risks-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <RiskRegister />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
