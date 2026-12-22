"use client";

import { useTranslations } from "next-intl";
import { EmptyState } from "@oba/ui/sky/page-states";
import { DataTable } from "@/components/data-table";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useDeviceProfiles } from "../hooks/use-device";
import { useDeviceProfileColumns } from "../hooks/use-device-profile-columns";
import type { DeviceProfileStatus } from "../schemas";

/**
 * The organization's profiles as the Mac has them: current, outdated, missing
 * or not reported yet, against the profile list the Mac sends with its daily
 * inventory. A failed read offers a retry.
 */
export function DeviceProfiles({
  organizationId,
  deviceId,
}: {
  organizationId: string;
  deviceId: string;
}) {
  const t = useTranslations("devices");
  const {
    data: response,
    isLoading,
    isError,
    refetch,
  } = useDeviceProfiles(organizationId, deviceId);
  const columns = useDeviceProfileColumns();

  return (
    <section className="flex flex-col gap-3" aria-labelledby="device-profiles-title">
      <h2 id="device-profiles-title" className="text-base font-medium">
        {t("profiles.title")}
      </h2>
      {isError && !response ? (
        <OrganizationLoadError onRetry={() => void refetch()} />
      ) : (
        <DataTable<DeviceProfileStatus>
          columns={columns}
          data={response?.data ?? []}
          isLoading={isLoading}
          loadingLabel={t("profiles.loading")}
          getRowId={(profile: DeviceProfileStatus) => profile.profileId}
          emptyMessage={
            <EmptyState
              title={t("profiles.emptyTitle")}
              description={t("profiles.emptyDescription")}
            />
          }
        />
      )}
    </section>
  );
}
