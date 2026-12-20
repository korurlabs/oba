import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { dehydrate, HydrationBoundary } from "@tanstack/react-query";
import { auth } from "@oba/shared/libs/auth";
import { makeQueryClient } from "@oba/shared/providers/query-client";
import { CurrentOrganizationPage } from "@/features/organizations/components/current-organization-page";
import {
  loadDeviceCommandFilterParams,
  toDeviceCommandQuery,
} from "@/features/devices/lib/device-command-filters";
import { prefetchDevicePage } from "@/features/devices/lib/prefetch";
import { prefetchCurrentOrganization } from "../../_lib/prefetch-current-organization";

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("devices.detail");
  return { title: t("title") };
}

/**
 * One Mac of the current organization: its details, owner and command
 * history. The dashboard layout gates auth and the shell's organization gate
 * decides whether the user manages it. The Mac and the page of commands the
 * URL asks for are prefetched under the keys the client hooks build.
 */
export default async function DevicePage({
  params,
  searchParams,
}: {
  params: Promise<{ deviceId: string }>;
  searchParams: Promise<Record<string, string | string[] | undefined>>;
}) {
  const { deviceId } = await params;
  const filters = await loadDeviceCommandFilterParams(searchParams);
  const organizationId = (await auth())?.user?.defaultOrganizationId;
  const queryClient = makeQueryClient();

  await Promise.all([
    prefetchCurrentOrganization(queryClient, "device"),
    // Mirrors the hooks' `enabled: !!organizationId` guard.
    organizationId
      ? prefetchDevicePage(queryClient, organizationId, deviceId, toDeviceCommandQuery(filters))
      : Promise.resolve(),
  ]);

  return (
    <HydrationBoundary state={dehydrate(queryClient)}>
      <CurrentOrganizationPage section="device" deviceId={deviceId} />
    </HydrationBoundary>
  );
}
