"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { useWatch, type Control } from "react-hook-form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import {
  SelectField as SharedSelectField,
  type SelectOption,
} from "@oba/shared/features/form/components";
import { DateField, SelectField, TextField } from "@/components/ui/form-fields";
import { PickerLoadError } from "@/features/compliance/components/picker-load-error";
import { useAssetPicker } from "@/features/compliance/hooks/use-asset-picker";
import { isComplianceClosed } from "@/features/compliance/lib/compliance-access";
import { AssetStatus } from "@/features/compliance/schemas";
import {
  TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MAX,
  TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MIN,
  TICKET_EXPIRATION_RENEWAL_MONTHS_MAX,
  TICKET_EXPIRATION_RENEWAL_MONTHS_MIN,
  TicketExpirationTypeSchema,
  type TicketDetailResponse,
  type TicketFormValues,
} from "../schemas";
import { PANEL_CONTROL_CLASS, PanelSection } from "./ticket-panel-section";

const NO_IDS: readonly string[] = [];

interface TicketExpirationSectionProps {
  control: Control<TicketFormValues>;
  /** The saved ticket in edit mode; its stored asset stays selectable. */
  ticket: TicketDetailResponse | null;
  disabled: boolean;
}

/**
 * The Expiration section of the ticket's properties panel, shown while the
 * type is EXPIRATION: what runs out, the day it runs out, how many days ahead
 * the first reminder goes out, the months to the next expiry of a recurring
 * renewal, and the asset it belongs to.
 *
 * The asset list is not loaded for a guest of the organization, whom the API
 * refuses the compliance inventory; such a reader sees no asset field.
 */
export function TicketExpirationSection({ control, ticket, disabled }: TicketExpirationSectionProps) {
  const t = useTranslations("ticket.expiration");
  const tCommon = useTranslations("common");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const complianceClosed = isComplianceClosed(me, me?.defaultOrganizationId);
  const assetId = useWatch({ control, name: "expirationAssetId" });
  const expiration = ticket?.expiration ?? null;

  const storedAssetOptions = useMemo((): SelectOption[] => {
    if (!expiration?.assetId) return [];
    const label = [expiration.assetKey, expiration.assetName].filter(Boolean).join(" · ");
    return [{ value: expiration.assetId, label: label || t("deletedAsset") }];
  }, [expiration, t]);

  const selectedAssetIds = useMemo(() => (assetId ? [assetId] : NO_IDS), [assetId]);
  const assetPicker = useAssetPicker({
    selectedIds: selectedAssetIds,
    known: storedAssetOptions,
    status: AssetStatus.ACTIVE,
    enabled: Boolean(me) && !complianceClosed,
  });

  const typeOptions = useMemo(
    (): SelectOption[] =>
      TicketExpirationTypeSchema.options.map((type) => ({ value: type, label: t(`types.${type}`) })),
    [t]
  );

  return (
    <PanelSection title={t("section")}>
      <SelectField
        name="expirationType"
        label={t("type")}
        control={control}
        options={typeOptions}
        placeholder={t("typePlaceholder")}
        orientation="horizontal"
        triggerClassName={PANEL_CONTROL_CLASS}
        required
        disabled={disabled}
      />
      <DateField
        name="expirationExpiresOn"
        label={t("expiresOn")}
        control={control}
        placeholder={t("expiresOnPlaceholder")}
        dateFormat="MMM d, yyyy"
        orientation="horizontal"
        className={PANEL_CONTROL_CLASS}
        required
        disabled={disabled}
      />
      <TextField
        name="expirationFirstReminderDays"
        label={t("firstReminder")}
        control={control}
        type="number"
        min={TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MIN}
        max={TICKET_EXPIRATION_FIRST_REMINDER_DAYS_MAX}
        tooltipText={t("firstReminderHint")}
        orientation="horizontal"
        className={PANEL_CONTROL_CLASS}
        required
        disabled={disabled}
      />
      <TextField
        name="expirationRenewalMonths"
        label={t("renewal")}
        control={control}
        type="number"
        min={TICKET_EXPIRATION_RENEWAL_MONTHS_MIN}
        max={TICKET_EXPIRATION_RENEWAL_MONTHS_MAX}
        placeholder={t("renewalPlaceholder")}
        tooltipText={t("renewalHint")}
        orientation="horizontal"
        className={PANEL_CONTROL_CLASS}
        disabled={disabled}
      />
      {!complianceClosed && (
        <div className="col-span-full flex flex-col gap-1">
          <SharedSelectField
            name="expirationAssetId"
            label={t("asset")}
            control={control}
            options={assetPicker.options}
            placeholder={t("assetPlaceholder")}
            searchPlaceholder={tCommon("search")}
            isLoading={assetPicker.isLoading}
            onSearchChange={assetPicker.onSearchChange}
            orientation="horizontal"
            className={PANEL_CONTROL_CLASS}
            contentClassName="w-80 min-w-64 max-w-[calc(100vw-2rem)]"
            clearable
            disabled={disabled}
          />
          {assetPicker.query.isError && (
            <PickerLoadError
              isRetrying={assetPicker.query.isFetching}
              onRetry={() => void assetPicker.query.refetch()}
            />
          )}
        </div>
      )}
    </PanelSection>
  );
}
