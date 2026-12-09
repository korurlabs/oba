import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { listRequirements } from "@/features/compliance/api";
import { REQUIREMENT_KEYS } from "@/features/compliance/hooks/query-keys";
import { requirementByCodeParams } from "@/features/compliance/lib/compliance-detail-params";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { RequirementDetailView } from "@/features/compliance/components/detail/requirement-detail-view";
import { prefetchComplianceDetail } from "@/features/compliance/lib/compliance-detail-prefetch";

interface RequirementDetailPageProps {
  params: Promise<{ ref: string }>;
}

export async function generateMetadata({ params }: RequirementDetailPageProps): Promise<Metadata> {
  const { ref } = await params;
  const t = await getTranslations("compliance.soa");
  return { title: `${ref} · ${t("title")}` };
}

/**
 * One ISO 27001 requirement's page, `/compliance/requirements/<CODE>`, found
 * by the exact key filter of the requirement list (the framework key, a
 * slash and the code). Server-prefetches the "me" query and that lookup; an
 * unknown code shows the view's not-found state, and a guest gets the gate's
 * no-access state instead.
 */
export default async function RequirementDetailPage({ params }: RequirementDetailPageProps) {
  const { ref } = await params;
  const queryClient = await prefetchComplianceDetail(
    "compliance-requirement-page",
    async (queryClient) => {
      const params = requirementByCodeParams(ref);
      queryClient.setQueryData(REQUIREMENT_KEYS.list(params), await listRequirements(params));
    }
  );

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <RequirementDetailView code={ref} />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
