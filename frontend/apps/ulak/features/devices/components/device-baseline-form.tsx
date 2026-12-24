"use client";

import { useMemo, useState } from "react";
import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { CheckboxField, TextField } from "@oba/shared/features/form";
import { Button } from "@oba/ui/sky/button";
import { Card, CardContent, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { TableLoading } from "@oba/ui/sky/page-states";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useDeviceBaseline, useUpdateDeviceBaseline } from "../hooks/use-device-baseline";
import { BASELINE_VERSION_OUTDATED } from "../lib/device-errors";
import {
  BASELINE_PASSWORD_LENGTH,
  BASELINE_SCREEN_LOCK_SECONDS,
  BASELINE_UPDATE_DEADLINE_DAYS,
  deviceBaselineFormSchema,
  type DeviceBaseline,
  type DeviceBaselineFormValues,
} from "../schemas";

/** The settings the form edits, out of the baseline the API answers. */
function toFormValues(baseline: DeviceBaseline): DeviceBaselineFormValues {
  return {
    fileVaultRequired: baseline.fileVaultRequired,
    firewallEnabled: baseline.firewallEnabled,
    screenLockSeconds: baseline.screenLockSeconds,
    minimumPasswordLength: baseline.minimumPasswordLength,
    updateDeadlineDays: baseline.updateDeadlineDays,
    minimumMacosVersion: baseline.minimumMacosVersion,
  };
}

/**
 * The device baseline: the security settings every managed Mac of the
 * organization must meet. An OWNER or ADMIN reads it; only an OWNER changes
 * it, the role the API lets write it, so anyone else sees the form read-only.
 * A save sends every setting with the version the form was loaded from, so a
 * change made meanwhile by another owner is refused instead of overwritten.
 */
export function DeviceBaselineForm({
  organizationId,
  isOwner,
}: {
  organizationId: string;
  isOwner: boolean;
}) {
  const t = useTranslations("devices");
  const { data: response, isPending, isError, refetch } = useDeviceBaseline(organizationId);
  const baseline = response?.data;
  // Bumped after a save or a stale refusal, so the settings card loads the
  // refetched baseline and its version afresh.
  const [loadCount, setLoadCount] = useState(0);

  if (isPending) return <TableLoading label={t("policy.loading")} />;
  if (isError && !baseline) return <OrganizationLoadError onRetry={() => void refetch()} />;
  if (!baseline) return <p className="text-muted-foreground text-sm">{t("policy.empty")}</p>;

  return (
    <div className="grid gap-6 lg:grid-cols-[1fr_20rem]">
      <BaselineSettingsCard
        // An organization switch remounts the card on the new organization's
        // settings and version, or a save would send the previous one's to it.
        key={`${organizationId}:${loadCount}`}
        organizationId={organizationId}
        baseline={baseline}
        isOwner={isOwner}
        onReload={() => setLoadCount((count: number) => count + 1)}
      />
      <BaselineInfoCard baseline={baseline} />
    </div>
  );
}

/**
 * The settings and the version always come from the same baseline. While the
 * form holds unsaved edits, both stay on the baseline the edits started from:
 * a background refetch must neither replace the edits nor move the version
 * forward, or the save would overwrite another owner's change unseen. While
 * the form is untouched, a baseline with another version loads its settings
 * and its version together, so nobody reads outdated settings as current or
 * starts editing on a version the API will refuse as stale. After a save, or a
 * save refused as stale, `onReload` remounts the card on the refetched baseline.
 */
function BaselineSettingsCard({
  organizationId,
  baseline,
  isOwner,
  onReload,
}: {
  organizationId: string;
  baseline: DeviceBaseline;
  isOwner: boolean;
  onReload: () => void;
}) {
  const t = useTranslations("devices");
  const schema = useMemo(() => deviceBaselineFormSchema(t), [t]);
  const updateBaseline = useUpdateDeviceBaseline(organizationId);
  // The baseline the form shows and saves against. It follows the stored
  // baseline only while nothing is edited, and settings and version move as one.
  const [shown, setShown] = useState<DeviceBaseline>(baseline);
  const shownValues = useMemo(() => toFormValues(shown), [shown]);
  const form = useForm<DeviceBaselineFormValues>({
    resolver: zodResolver(schema),
    values: shownValues,
    mode: "onChange",
  });
  const { isDirty, isValid } = form.formState;
  if (!isDirty && baseline.version !== shown.version) setShown(baseline);
  const disabled = !isOwner || updateBaseline.isPending;

  return (
    <Card>
      <CardHeader>
        <CardTitle>{t("policy.settingsTitle")}</CardTitle>
        <p className="text-muted-foreground text-sm">{t("policy.settingsDescription")}</p>
      </CardHeader>
      <CardContent>
        <FormProvider {...form}>
          <form
            onSubmit={form.handleSubmit((values) =>
              updateBaseline.mutate(
                { ...values, version: shown.version },
                {
                  onSuccess: onReload,
                  onError: (error: Error) => {
                    if (isApiError(error, BASELINE_VERSION_OUTDATED)) onReload();
                  },
                }
              )
            )}
            className="flex flex-col gap-6"
          >
            <div className="flex flex-col gap-4">
              <CheckboxField
                name="fileVaultRequired"
                label={t("policy.fileVaultRequired")}
                description={t("policy.fileVaultRequiredHint")}
                control={form.control}
                disabled={disabled}
              />
              <CheckboxField
                name="firewallEnabled"
                label={t("policy.firewallEnabled")}
                description={t("policy.firewallEnabledHint")}
                control={form.control}
                disabled={disabled}
              />
            </div>
            <div className="grid gap-4 md:grid-cols-2">
              <TextField
                name="screenLockSeconds"
                type="number"
                label={t("policy.screenLockSeconds")}
                description={t("policy.range", { ...BASELINE_SCREEN_LOCK_SECONDS })}
                control={form.control}
                disabled={disabled}
              />
              <TextField
                name="minimumPasswordLength"
                type="number"
                label={t("policy.minimumPasswordLength")}
                description={t("policy.range", { ...BASELINE_PASSWORD_LENGTH })}
                control={form.control}
                disabled={disabled}
              />
              <TextField
                name="updateDeadlineDays"
                type="number"
                label={t("policy.updateDeadlineDays")}
                description={t("policy.range", { ...BASELINE_UPDATE_DEADLINE_DAYS })}
                control={form.control}
                disabled={disabled}
              />
              <TextField
                name="minimumMacosVersion"
                label={t("policy.minimumMacosVersion")}
                description={t("policy.minimumMacosVersionHint")}
                control={form.control}
                disabled={disabled}
              />
            </div>
            <div className="flex justify-end border-t pt-4">
              {isOwner ? (
                <Button type="submit" disabled={disabled || !isDirty || !isValid}>
                  {updateBaseline.isPending ? t("policy.saving") : t("policy.save")}
                </Button>
              ) : (
                <p className="text-muted-foreground text-sm">{t("policy.readOnly")}</p>
              )}
            </div>
          </form>
        </FormProvider>
      </CardContent>
    </Card>
  );
}

/** What a change does, and who changed the baseline last. */
function BaselineInfoCard({ baseline }: { baseline: DeviceBaseline }) {
  const t = useTranslations("devices");
  const { formatDateTime } = useDateFormat();
  const editor = `${baseline.updatedByFirstName ?? ""} ${baseline.updatedByLastName ?? ""}`.trim();

  return (
    <Card className="self-start">
      <CardHeader>
        <CardTitle>{t("policy.effectTitle")}</CardTitle>
      </CardHeader>
      <CardContent className="flex flex-col gap-3 text-sm">
        <p>{t("policy.effectDelivery")}</p>
        <p>{t("policy.effectMacosVersion")}</p>
        <p>{t("policy.effectEmail")}</p>
        <p className="text-muted-foreground border-t border-dashed pt-3">
          {!baseline.updatedAt
            ? t("policy.defaults")
            : editor
              ? t("policy.changedBy", { date: formatDateTime(baseline.updatedAt), name: editor })
              : t("policy.changedAt", { date: formatDateTime(baseline.updatedAt) })}
        </p>
      </CardContent>
    </Card>
  );
}
