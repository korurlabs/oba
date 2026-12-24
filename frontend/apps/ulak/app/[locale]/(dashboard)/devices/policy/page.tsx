import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { CurrentOrganizationPage } from "@/features/organizations/components/current-organization-page";
import { prefetchCurrentOrganization } from "../../_lib/prefetch-current-organization";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("devices.tabs");
  return { title: t("policy") };
}

/**
 * Device policy: the baseline every managed Mac of the current organization
 * must meet. The organization is the one chosen in the header; the dashboard
 * layout gates auth and the shell's organization gate decides whether the
 * user manages it. The baseline is prefetched under the key the client hook
 * uses.
 */
export default async function DevicePolicyPage() {
  const queryClient = makeQueryClient();
  await prefetchCurrentOrganization(queryClient, "devicePolicy");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <CurrentOrganizationPage section="devicePolicy" />
    </HydrationBoundary>
  );
}
