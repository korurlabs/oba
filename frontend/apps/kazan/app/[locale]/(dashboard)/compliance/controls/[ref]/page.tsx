import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { getControl, listControls } from "@/features/compliance/api";
import { CONTROL_KEYS } from "@/features/compliance/hooks/query-keys";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { ControlDetailView } from "@/features/compliance/components/detail/control-detail-view";
import { prefetchComplianceDetail } from "@/features/compliance/lib/compliance-detail-prefetch";

interface ControlDetailPageProps {
  params: Promise<{ ref: string }>;
}

export async function generateMetadata({ params }: ControlDetailPageProps): Promise<Metadata> {
  const { ref } = await params;
  const t = await getTranslations("compliance.controls");
  return { title: `${ref} · ${t("title")}` };
}

/**
 * One control's page, `/compliance/controls/<KEY>`, found by the exact key
 * filter of the control list and then read by id for its links. Server-
 * prefetches the "me" query, the lookup and the control; an unknown key
 * shows the view's not-found state, and a guest gets the gate's no-access
 * state instead.
 */
export default async function ControlDetailPage({ params }: ControlDetailPageProps) {
  const { ref } = await params;
  const queryClient = await prefetchComplianceDetail(
    "compliance-control-page",
    async (queryClient) => {
      const found = await listControls({ key: ref });
      queryClient.setQueryData(CONTROL_KEYS.byKey(ref), found);
      // The row has no links and no version, so the view reads the control by id next.
      const controlId = found.data?.[0]?.id;
      if (controlId)
        queryClient.setQueryData(CONTROL_KEYS.detail(controlId), await getControl(controlId));
    }
  );

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <ControlDetailView controlKey={ref} />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
