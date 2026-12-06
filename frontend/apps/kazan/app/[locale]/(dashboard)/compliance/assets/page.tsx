import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { isKazanClosedOnServer } from "@/components/layout/kazan-access-server";
import { listAssets } from "@/features/compliance/api";
import { ASSET_KEYS } from "@/features/compliance/hooks/query-keys";
import {
  loadAssetFilterParams,
  toAssetListParams,
} from "@/features/compliance/hooks/register-filter-params";
import { AssetRegister } from "@/features/compliance/components/asset-register";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";
import { isComplianceClosedOnServer } from "@/features/compliance/lib/compliance-access-server";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance.assets");
  return { title: t("title"), description: t("subtitle") };
}

interface AssetsPageProps {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}

/**
 * Assets Page
 *
 * The organization's asset inventory. Server-prefetches the "me" query,
 * which decides whether the write buttons show, and the asset list under the
 * URL's filters, parsed with the client's own parsers, so the table renders
 * with data in the first HTML payload. A guest gets the gate's no-access
 * state instead.
 */
export default async function AssetsPage({ searchParams }: AssetsPageProps) {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "compliance-assets-page");

  // Best-effort as well: on a failure the client fetches through useAssets.
  // Skipped without Kazan in the organization or for a guest: the API would
  // refuse it, and the no-access panel takes the place of the page.
  if (!(await isKazanClosedOnServer()) && !(await isComplianceClosedOnServer())) {
    const params = toAssetListParams(loadAssetFilterParams(await searchParams));
    try {
      queryClient.setQueryData(ASSET_KEYS.list(params), await listAssets(params));
    } catch (error) {
      const message = error instanceof Error ? `${error.name}: ${error.message}` : String(error);
      console.error("[compliance-assets-page] prefetch failed, client will refetch:", message);
    }
  }

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <AssetRegister />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
