"use client";

import { useTranslations } from "next-intl";
import { Badge } from "@oba/ui/sky/badge";
import type { DeviceCompliance, DeviceStatus } from "../schemas";

/**
 * One Mac's compliance in the device list. Only a managed Mac can be
 * compliant: a Mac still enrolling or no longer managed reads grey whatever
 * Kazan holds for it. A managed Mac without open findings reads green, one
 * with findings amber with their count. A Mac the answer left out (deleted
 * meanwhile) reads as unknown, and a failed request says so instead of
 * passing for compliant.
 */
export function DeviceComplianceBadge({
  status,
  compliance,
  isLoading,
  isError,
}: {
  status: DeviceStatus;
  compliance: DeviceCompliance | undefined;
  isLoading: boolean;
  isError: boolean;
}) {
  const t = useTranslations("devices.compliance");
  const muted = (text: string) => <span className="text-muted-foreground text-sm">{text}</span>;

  if (status === "UNENROLLED") return muted(t("unenrolled"));
  if (status === "PENDING") return muted(t("enrollmentPending"));
  if (compliance) {
    return compliance.openFindingCount === 0 ? (
      <Badge variant="success">{t("compliant")}</Badge>
    ) : (
      <Badge variant="warning">{t("openFindings", { count: compliance.openFindingCount })}</Badge>
    );
  }
  if (isLoading) return muted(t("loading"));
  if (isError) return <span className="text-destructive text-sm">{t("loadError")}</span>;
  return muted(t("unknown"));
}
