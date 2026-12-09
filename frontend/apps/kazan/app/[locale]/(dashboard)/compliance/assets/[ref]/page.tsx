import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { getAsset, listAssets } from "@/features/compliance/api";
import { ASSET_KEYS } from "@/features/compliance/hooks/query-keys";
import { assetByKeyParams, isItemId } from "@/features/compliance/lib/compliance-detail-params";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { AssetDetailView } from "@/features/compliance/components/detail/asset-detail-view";
import { prefetchComplianceDetail } from "@/features/compliance/lib/compliance-detail-prefetch";

interface AssetDetailPageProps {
  params: Promise<{ ref: string }>;
}

export async function generateMetadata({ params }: AssetDetailPageProps): Promise<Metadata> {
  const { ref } = await params;
  const t = await getTranslations("compliance.assets");
  return { title: `${ref} · ${t("title")}` };
}

/**
 * One asset's page, `/compliance/assets/<KEY>`, found by the exact key filter
 * of the asset list; a find without a key is addressed by its id instead,
 * `/compliance/assets/<ID>`, and read by it. Server-prefetches the "me"
 * query and that read; an unknown reference shows the view's not-found
 * state, and a guest gets the gate's no-access state instead.
 */
export default async function AssetDetailPage({ params }: AssetDetailPageProps) {
  const { ref } = await params;
  const queryClient = await prefetchComplianceDetail(
    "compliance-asset-page",
    async (queryClient) => {
      if (isItemId(ref)) {
        queryClient.setQueryData(ASSET_KEYS.detail(ref), await getAsset(ref));
        return;
      }
      const params = assetByKeyParams(ref);
      queryClient.setQueryData(ASSET_KEYS.list(params), await listAssets(params));
    }
  );

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <AssetDetailView assetRef={ref} />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
