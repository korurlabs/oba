import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { auth } from "@oba/shared/libs/auth";
import { prefetchMe } from "@oba/shared/features/users/api/prefetch-me";
import { AssetRegister } from "@/features/compliance/components/asset-register";
import { ComplianceAccessGate } from "@/features/compliance/components/compliance-access-gate";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("compliance.assets");
  return { title: t("title"), description: t("subtitle") };
}

/**
 * Assets Page
 *
 * The organization's asset inventory. Server-prefetches the "me" query,
 * which decides whether the write buttons show; the list itself is fetched
 * in the browser under the URL's filters. A guest gets the gate's no-access
 * state instead.
 */
export default async function AssetsPage() {
  const queryClient = makeQueryClient();

  // Best-effort: on a failed prefetch the client fetches through useGetMe.
  const session = await auth();
  await prefetchMe(queryClient, session?.accessToken, "compliance-assets-page");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <ComplianceAccessGate>
        <AssetRegister />
      </ComplianceAccessGate>
    </HydrationBoundary>
  );
}
