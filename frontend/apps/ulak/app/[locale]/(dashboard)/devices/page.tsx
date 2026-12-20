import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { CurrentOrganizationPage } from "@/features/organizations/components/current-organization-page";
import { loadDeviceFilterParams, toDeviceQuery } from "@/features/devices/lib/device-filters";
import { prefetchDevices } from "@/features/devices/lib/prefetch";
import { prefetchCurrentOrganization } from "../_lib/prefetch-current-organization";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("sidebar");
  return { title: t("devices") };
}

/**
 * Devices: the Macs the current organization manages. The organization is the
 * one chosen in the header; the dashboard layout gates auth and the shell's
 * organization gate decides whether the user manages it. The page of devices
 * the URL asks for is prefetched under the key the client hook builds.
 */
export default async function DevicesPage({
  searchParams,
}: {
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const filters = await loadDeviceFilterParams(searchParams);
  const organizationId = (await auth())?.user?.defaultOrganizationId;
  const queryClient = makeQueryClient();

  await Promise.all([
    prefetchCurrentOrganization(queryClient, "devices"),
    // Mirrors the hook's `enabled: !!organizationId` guard.
    organizationId
      ? prefetchDevices(queryClient, organizationId, toDeviceQuery(filters))
      : Promise.resolve(),
  ]);

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <CurrentOrganizationPage section="devices" />
    </HydrationBoundary>
  );
}
