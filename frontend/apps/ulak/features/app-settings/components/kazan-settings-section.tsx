"use client";

import { useMemo } from "react";
import { useFormContext, useWatch } from "react-hook-form";
import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { isApiError } from "@oba/shared/api/axios";
import { ObaForm, TextField } from "@oba/shared/features/form";
import { Button } from "@oba/ui/sky/button";
import { Card, CardContent, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useCanOpenApp } from "../hooks/use-can-open-app";
import { useKazanSettings, useUpdateKazanSettings } from "../hooks/use-kazan-settings";
import { ACCESS_HREF } from "../lib/app-catalog";
import {
  APP_ACCESS_DENIED,
  createKazanSettingsFormSchema,
  VULNERABILITY_KEY_PREFIX_PATTERN,
  type KazanSettingsFormValues,
} from "../schemas";

interface KazanSettingsSectionProps {
  organizationId: string;
  canEdit: boolean;
}

/**
 * Kazan's settings of the organization: the vulnerability key prefix. The
 * Kazan API checks the viewer's own access, so a viewer who cannot open
 * Kazan, or whom the API refuses for it, is sent to the Access page and gets
 * no form.
 */
export function KazanSettingsSection({ organizationId, canEdit }: KazanSettingsSectionProps) {
  const t = useTranslations("appSettings");
  const canOpenKazan = useCanOpenApp(organizationId, "KAZAN");
  const { data, isPending, isError, error, refetch } = useKazanSettings(
    organizationId,
    canOpenKazan
  );

  if (!canOpenKazan || isApiError(error, APP_ACCESS_DENIED)) {
    return (
      <EmptyState
        title={t("noAccess.title")}
        description={t("noAccess.description")}
        action={
          <Button asChild variant="outline">
            <Link href={ACCESS_HREF}>{t("noAccess.action")}</Link>
          </Button>
        }
      />
    );
  }
  if (isPending) return <TableLoading label={t("loadingSettings")} />;
  if (isError && !data) return <OrganizationLoadError onRetry={() => void refetch()} />;

  return (
    <KazanSettingsForm
      organizationId={organizationId}
      savedPrefix={data?.data?.vulnerabilityKeyPrefix ?? ""}
      canEdit={canEdit}
    />
  );
}

function KazanSettingsForm({
  organizationId,
  savedPrefix,
  canEdit,
}: {
  organizationId: string;
  savedPrefix: string;
  canEdit: boolean;
}) {
  const t = useTranslations("appSettings.kazan");
  const schema = useMemo(() => createKazanSettingsFormSchema(t), [t]);
  const updateSettings = useUpdateKazanSettings(organizationId);

  return (
    <Card className="max-w-2xl">
      <CardHeader>
        <CardTitle>{t("keysTitle")}</CardTitle>
      </CardHeader>
      <CardContent>
        <ObaForm
          schema={schema}
          mode="onChange"
          // The saved prefix comes from the cache, so a save resets the field to
          // it and a failed save leaves the typed value in place.
          values={{ vulnerabilityKeyPrefix: savedPrefix }}
          onSubmit={(values: KazanSettingsFormValues) =>
            updateSettings.mutate({ vulnerabilityKeyPrefix: values.vulnerabilityKeyPrefix })
          }
          className="flex flex-col gap-6"
        >
          <KazanSettingsFields
            savedPrefix={savedPrefix}
            canEdit={canEdit}
            isPending={updateSettings.isPending}
          />
        </ObaForm>
      </CardContent>
    </Card>
  );
}

function KazanSettingsFields({
  savedPrefix,
  canEdit,
  isPending,
}: {
  savedPrefix: string;
  canEdit: boolean;
  isPending: boolean;
}) {
  const t = useTranslations("appSettings.kazan");
  const tOrganization = useTranslations("organization");
  const { control } = useFormContext<KazanSettingsFormValues>();
  const typed = useWatch({ control, name: "vulnerabilityKeyPrefix" }) ?? "";

  // The form saves the prefix trimmed and in capitals, so it is compared and
  // shown the same way; an invalid prefix falls back to the one in force.
  const prefix = typed.trim().toUpperCase();
  const isValid = VULNERABILITY_KEY_PREFIX_PATTERN.test(prefix);
  const isChanged = prefix !== savedPrefix;
  const examplePrefix = isValid ? prefix : savedPrefix;

  return (
    <>
      <div className="flex flex-col gap-3">
        <TextField
          name="vulnerabilityKeyPrefix"
          label={t("vulnerabilityKeyPrefix")}
          description={t("vulnerabilityKeyPrefixRule")}
          control={control}
          required
          autoComplete="off"
          spellCheck={false}
          className="font-mono"
          disabled={!canEdit || isPending}
        />
        <p className="text-sm">
          <span className="text-muted-foreground">{t("example")}: </span>
          <span className="font-mono">{`${examplePrefix}-01`}</span>
        </p>
        <p className="text-muted-foreground text-sm">{t("existingKeys")}</p>
      </div>

      <div className="flex justify-end border-t pt-4">
        {canEdit ? (
          <Button type="submit" disabled={isPending || !isValid || !isChanged}>
            {isPending ? tOrganization("saving") : tOrganization("saveChanges")}
          </Button>
        ) : (
          <p className="text-muted-foreground text-sm">{tOrganization("readOnlyNote")}</p>
        )}
      </div>
    </>
  );
}
