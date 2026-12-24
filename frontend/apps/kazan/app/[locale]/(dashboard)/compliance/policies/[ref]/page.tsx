import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { prefetchMentionedIn } from "@oba/shared/features/mentions/api/prefetch-mentioned-in";
import { auth } from "@oba/shared/libs/auth";
import { getPolicy, listPolicies } from "@/features/compliance/api";
import { POLICY_KEYS } from "@/features/compliance/hooks/query-keys";
import { policyByKeyParams } from "@/features/compliance/lib/compliance-detail-params";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { PolicyDetailView } from "@/features/compliance/components/detail/policy-detail-view";
import { prefetchComplianceDetail } from "@/features/compliance/lib/compliance-detail-prefetch";

interface PolicyDetailPageProps {
  params: Promise<{ ref: string }>;
}

export async function generateMetadata({ params }: PolicyDetailPageProps): Promise<Metadata> {
  const { ref } = await params;
  const t = await getTranslations("compliance.policies");
  return { title: `${ref} · ${t("title")}` };
}

/**
 * One policy's page, `/compliance/policies/<KEY>`, found by the exact key
 * filter of the policy list and then read by id for its text and controls.
 * Server-prefetches the "me" query, the lookup, the policy and the items that
 * mention it; an unknown
 * key shows the view's not-found state, and a guest gets the gate's
 * no-access state instead.
 */
export default async function PolicyDetailPage({ params }: PolicyDetailPageProps) {
  const { ref } = await params;
  const queryClient = await prefetchComplianceDetail(
    "compliance-policy-page",
    async (queryClient) => {
      const params = policyByKeyParams(ref);
      const found = await listPolicies(params);
      queryClient.setQueryData(POLICY_KEYS.list(params), found);
      // The row has no text and no controls, so the view reads the policy by id next.
      const policyId = found.data?.[0]?.id;
      if (!policyId) return;
      const organizationId = (await auth())?.user?.defaultOrganizationId;
      const [policy] = await Promise.all([
        getPolicy(policyId),
        organizationId
          ? prefetchMentionedIn(queryClient, organizationId, "COMPLIANCE_POLICY", policyId, "compliance-policy-page")
          : undefined,
      ]);
      queryClient.setQueryData(POLICY_KEYS.detail(policyId), policy);
    }
  );

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <PolicyDetailView policyKey={ref} />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
