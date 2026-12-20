"use client";

import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useDevice } from "../hooks/use-device";
import { DEVICE_NOT_FOUND } from "../lib/device-errors";
import { DeviceDetails } from "./device-details";

/**
 * One Mac of the organization and its details. A Mac that is missing, deleted or of another
 * organization reads as not found; any other failure offers a retry.
 */
export function DeviceDetailView({
  organizationId,
  deviceId,
}: {
  organizationId: string;
  deviceId: string;
}) {
  const t = useTranslations("devices");
  const { data: response, isLoading, error, refetch } = useDevice(organizationId, deviceId);
  const device = response?.data;

  if (isLoading) return <TableLoading label={t("detail.loading")} />;

  if (isApiError(error, DEVICE_NOT_FOUND)) {
    return (
      <EmptyState title={t("detail.notFound")} description={t("detail.notFoundDescription")} />
    );
  }

  if (!device) return <OrganizationLoadError onRetry={() => void refetch()} />;

  return <DeviceDetails device={device} />;
}
