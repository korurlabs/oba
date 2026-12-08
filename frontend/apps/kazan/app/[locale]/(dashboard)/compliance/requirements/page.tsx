import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listFrameworks, listRequirements } from "@/features/compliance/api";
import { FRAMEWORK_KEYS, REQUIREMENT_KEYS } from "@/features/compliance/hooks/query-keys";
import {
  loadSoaFilterParams,
  toRequirementListParams,
} from "@/features/compliance/hooks/soa-filter-params";
import { ISO27001_FRAMEWORK_KEY } from "@/features/compliance/schemas";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { StatementOfApplicability } from "@/features/compliance/components/statement-of-applicability";
import { isComplianceClosedOnServer } from "@/features/compliance/lib/compliance-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance.soa");
  return { title: t("title"), description: t("description") };
}

interface SoaPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Statement of Applicability Page
 *
 * The Annex A requirements of ISO/IEC 27001:2022 with applicability, linked
 * controls and derived status, under the framework's readiness.
 * Server-prefetches the "me" query, which decides whether the edit buttons
 * show, the framework and the requirement list under the URL's filters, so
 * the page renders with data in the first HTML payload. A guest gets the
 * gate's no-access state instead.
 */
export default async function SoaPage({ searchParams }: SoaPageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "compliance-soa-page");

  // Best-effort as well: on a failure the client fetches through its hooks.
  // Skipped without Kazan in the organization or for a guest: the API would
  // refuse it, and the no-access panel takes the place of the page.
  if (!(await isKazanClosedOnServer()) && !(await isComplianceClosedOnServer())) {
    const params = toRequirementListParams(await loadSoaFilterParams(searchParams));
    const [framework, requirements] = await Promise.allSettled([
      listFrameworks({ key: ISO27001_FRAMEWORK_KEY }),
      listRequirements(params),
    ]);
    if (framework.status === "fulfilled") {
      queryClient.setQueryData(FRAMEWORK_KEYS.byKey(ISO27001_FRAMEWORK_KEY), framework.value);
    } else {
      logPrefetchFailure("framework", framework.reason);
    }
    if (requirements.status === "fulfilled") {
      queryClient.setQueryData(REQUIREMENT_KEYS.list(params), requirements.value);
    } else {
      logPrefetchFailure("requirements", requirements.reason);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <StatementOfApplicability />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}

function logPrefetchFailure(query: string, error: unknown) {
  const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
  console.error(`[compliance-soa-page] ${query} prefetch failed, client will refetch:`, message);
}
