import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { getRisk, listRisks } from "@/features/compliance/api";
import { RISK_KEYS } from "@/features/compliance/hooks/query-keys";
import { riskByKeyParams } from "@/features/compliance/lib/compliance-detail-params";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { RiskDetailView } from "@/features/compliance/components/detail/risk-detail-view";
import { prefetchComplianceDetail } from "@/features/compliance/lib/compliance-detail-prefetch";

interface RiskDetailPageProps {
  params: Promise<{ ref: string }>;
}

export async function generateMetadata({ params }: RiskDetailPageProps): Promise<Metadata> {
  const { ref } = await params;
  const t = await getTranslations("compliance.risks");
  return { title: `${ref} · ${t("title")}` };
}

/**
 * One risk's page, `/compliance/risks/<KEY>`, found by the exact key filter
 * of the risk list. Server-prefetches the "me" query, that lookup and the
 * risk read by id, which carries its review history; an unknown key shows the view's not-found state, and a guest gets the gate's
 * no-access state instead.
 */
export default async function RiskDetailPage({ params }: RiskDetailPageProps) {
  const { ref } = await params;
  const queryClient = await prefetchComplianceDetail(
    "compliance-risk-page",
    async (queryClient) => {
      const params = riskByKeyParams(ref);
      const list = await listRisks(params);
      queryClient.setQueryData(RISK_KEYS.list(params), list);
      const risk = list.data?.[0];
      if (risk) queryClient.setQueryData(RISK_KEYS.detail(risk.id), await getRisk(risk.id));
    }
  );

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <RiskDetailView riskKey={ref} />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
