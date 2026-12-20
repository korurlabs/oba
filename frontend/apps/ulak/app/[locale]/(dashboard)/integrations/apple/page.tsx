import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { CurrentOrganizationPage } from "@/features/organizations/components/current-organization-page";
import { prefetchCurrentOrganization } from "../../_lib/prefetch-current-organization";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("sidebar");
  return { title: t("appleIntegration") };
}

/**
 * The Apple connection of the current organization, through which its Macs
 * enroll: create it, see its status and credential expiries, and link it to
 * Apple Business. The organization is the one chosen in the header; the
 * dashboard layout gates auth and the shell's organization gate decides
 * whether the user manages it.
 */
export default async function AppleIntegrationPage() {
  const queryClient = makeQueryClient();
  await prefetchCurrentOrganization(queryClient, "appleIntegration");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <CurrentOrganizationPage section="appleIntegration" />
    </HydrationBoundary>
  );
}
