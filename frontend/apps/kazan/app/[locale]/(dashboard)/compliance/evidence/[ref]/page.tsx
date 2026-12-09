import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { listEvidence } from "@/features/compliance/api";
import { EVIDENCE_KEYS } from "@/features/compliance/hooks/query-keys";
import { evidenceByKeyParams } from "@/features/compliance/lib/compliance-detail-params";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { EvidenceDetailView } from "@/features/compliance/components/detail/evidence-detail-view";
import { prefetchComplianceDetail } from "@/features/compliance/lib/compliance-detail-prefetch";

interface EvidenceDetailPageProps {
  params: Promise<{ ref: string }>;
}

export async function generateMetadata({ params }: EvidenceDetailPageProps): Promise<Metadata> {
  const { ref } = await params;
  const t = await getTranslations("compliance.evidence");
  return { title: `${ref} · ${t("title")}` };
}

/**
 * One evidence item's page, `/compliance/evidence/<KEY>`, found by the exact
 * key filter of the evidence list. Server-prefetches the "me" query and that
 * lookup; an unknown key shows the view's not-found state, and a guest gets
 * the gate's no-access state instead.
 */
export default async function EvidenceDetailPage({ params }: EvidenceDetailPageProps) {
  const { ref } = await params;
  const queryClient = await prefetchComplianceDetail(
    "compliance-evidence-page",
    async (queryClient) => {
      const params = evidenceByKeyParams(ref);
      queryClient.setQueryData(EVIDENCE_KEYS.list(params), await listEvidence(params));
    }
  );

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <EvidenceDetailView evidenceKey={ref} />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
