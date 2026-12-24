import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { CurrentOrganizationPage } from "@/features/organizations/components/current-organization-page";
import { prefetchCurrentOrganization } from "../../_lib/prefetch-current-organization";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("sidebar");
  return { title: t("cloudflareIntegration") };
}

export default async function CloudflareIntegrationPage() {
  const queryClient = makeQueryClient();
  await prefetchCurrentOrganization(queryClient, "cloudflareIntegration");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <CurrentOrganizationPage section="cloudflareIntegration" />
    </HydrationBoundary>
  );
}
