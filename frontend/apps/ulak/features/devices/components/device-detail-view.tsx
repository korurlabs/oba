"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import { Button } from "@oba/ui/sky/button";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useDevice } from "../hooks/use-device";
import { DEVICE_NOT_FOUND } from "../lib/device-errors";
import { DeviceActions } from "./device-actions";
import { DeviceCommands } from "./device-commands";
import { DeviceDetails } from "./device-details";
import { DeviceFindings } from "./device-findings";
import { DeviceFileVaultKeyNotice } from "./device-filevault-key-notice";
import { DeviceOwnerDialog } from "./device-owner-dialog";
import { DeviceProfiles } from "./device-profiles";
import { DeviceSecurity } from "./device-security";
import { DeviceSyncButton } from "./device-sync-button";
import { DeviceUpdate } from "./device-update";

/**
 * One Mac of the organization: a warning when Ulak holds no FileVault key
 * for it, placed below the reveal action an owner sees, its details with the
 * owner assignment, the security and update state it last reported, its open
 * Kazan findings, the state of its profiles, then its command history with the request for fresh inventory. A
 * Mac that is missing, deleted or of another organization reads as not found;
 * any other failure offers a retry.
 */
export function DeviceDetailView({
  organizationId,
  deviceId,
  isOwner = false,
}: {
  organizationId: string;
  deviceId: string;
  /** Only an owner may lock, erase, retire or reveal a key, so only an owner sees the actions. */
  isOwner?: boolean;
}) {
  const t = useTranslations("devices");
  const [isOwnerOpen, setOwnerOpen] = useState(false);
  const { data: response, isLoading, error, refetch } = useDevice(organizationId, deviceId);
  const device = response?.data;

  if (isLoading) return <TableLoading label={t("detail.loading")} />;

  if (isApiError(error, DEVICE_NOT_FOUND)) {
    return (
      <EmptyState title={t("detail.notFound")} description={t("detail.notFoundDescription")} />
    );
  }

  if (!device) return <OrganizationLoadError onRetry={() => void refetch()} />;

  return (
    <div className="flex flex-col gap-8">
      {isOwner && <DeviceActions organizationId={organizationId} device={device} />}
      <DeviceFileVaultKeyNotice device={device} />
      <DeviceDetails
        device={device}
        ownerAction={
          <Button variant="outline" size="xs" onClick={() => setOwnerOpen(true)}>
            {device.owner ? t("detail.changeOwner") : t("detail.assignOwner")}
          </Button>
        }
      />
      <DeviceSecurity security={device.security} />
      <DeviceUpdate update={device.update} osVersion={device.osVersion} status={device.status} />
      <DeviceFindings organizationId={organizationId} deviceId={deviceId} status={device.status} />
      <DeviceProfiles organizationId={organizationId} deviceId={deviceId} />
      <DeviceCommands
        organizationId={organizationId}
        deviceId={deviceId}
        action={<DeviceSyncButton organizationId={organizationId} device={device} />}
      />
      <DeviceOwnerDialog
        organizationId={organizationId}
        device={device}
        open={isOwnerOpen}
        onOpenChange={setOwnerOpen}
      />
    </div>
  );
}
