import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { CurrentOrganizationPage } from "@/features/organizations/components/current-organization-page";
import { prefetchCurrentOrganization } from "../../_lib/prefetch-current-organization";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("appSettings");
  return { title: t("overview.title") };
}

/**
 * App settings: the apps of the current organization, whether each is
 * granted, and a summary of each app's settings. The organization is the one
 * chosen in the header; the dashboard layout gates auth and the shell's
 * organization gate decides whether the user manages it.
 */
export default async function AppSettingsPage() {
  const queryClient = makeQueryClient();
  await prefetchCurrentOrganization(queryClient, "appSettings");

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <CurrentOrganizationPage section="appSettings" />
    </HydrationBoundary>
  );
}
