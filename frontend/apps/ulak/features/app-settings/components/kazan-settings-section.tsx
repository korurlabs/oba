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
import {
  useComplianceSettings,
  useKazanSettings,
  useUpdateComplianceSettings,
  useUpdateKazanSettings,
} from "../hooks/use-kazan-settings";
import { ACCESS_HREF } from "../lib/app-catalog";
import {
  APP_ACCESS_DENIED,
  CONTROL_KEY_PREFIX_PATTERN,
  createComplianceSettingsFormSchema,
  createKazanSettingsFormSchema,
  createPolicyKeySettingsFormSchema,
  POLICY_KEY_PREFIX_PATTERN,
  VULNERABILITY_KEY_PREFIX_PATTERN,
  type ComplianceSettingsFormValues,
  type KazanSettingsFormValues,
  type PolicyKeySettingsFormValues,
} from "../schemas";

interface KazanSettingsSectionProps {
  organizationId: string;
  canEdit: boolean;
}

/**
 * Kazan's settings of the organization: the vulnerability, control and policy
 * key prefixes, each in its own card with its own save, so that changing one
 * prefix never resends a half-edited value of another. The Kazan API checks
 * the viewer's own access, so a viewer who cannot open Kazan, or whom the API
 * refuses for it, is sent to the Access page and gets no form.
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
    <div className="flex flex-col gap-6">
      <VulnerabilityKeysForm
        organizationId={organizationId}
        savedPrefix={data?.data?.vulnerabilityKeyPrefix ?? ""}
        canEdit={canEdit}
      />
      <ControlKeysCard organizationId={organizationId} canEdit={canEdit} />
      <PolicyKeysCard organizationId={organizationId} canEdit={canEdit} />
    </div>
  );
}

function VulnerabilityKeysForm({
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
          <KeyPrefixFields
            name="vulnerabilityKeyPrefix"
            pattern={VULNERABILITY_KEY_PREFIX_PATTERN}
            label={t("vulnerabilityKeyPrefix")}
            rule={t("vulnerabilityKeyPrefixRule")}
            existingKeys={t("existingKeys")}
            savedPrefix={savedPrefix}
            canEdit={canEdit}
            isPending={updateSettings.isPending}
          />
        </ObaForm>
      </CardContent>
    </Card>
  );
}

/**
 * The control key prefix, read from the compliance settings. Its loading and
 * load failure stay inside this card, so the vulnerability key prefix above
 * remains usable.
 */
function ControlKeysCard({
  organizationId,
  canEdit,
}: {
  organizationId: string;
  canEdit: boolean;
}) {
  const tSettings = useTranslations("appSettings");
  const t = useTranslations("appSettings.kazan");
  const schema = useMemo(() => createComplianceSettingsFormSchema(t), [t]);
  const { data, isPending, isError, refetch } = useComplianceSettings(organizationId, true);
  const updateSettings = useUpdateComplianceSettings(organizationId);
  const savedPrefix = data?.data?.controlKeyPrefix ?? "";

  return (
    <Card className="max-w-2xl">
      <CardHeader>
        <CardTitle>{t("controlKeysTitle")}</CardTitle>
      </CardHeader>
      <CardContent>
        {isPending ? (
          <TableLoading label={tSettings("loadingSettings")} />
        ) : isError && !data ? (
          <OrganizationLoadError onRetry={() => void refetch()} />
        ) : (
          <ObaForm
            schema={schema}
            mode="onChange"
            values={{ controlKeyPrefix: savedPrefix }}
            onSubmit={(values: ComplianceSettingsFormValues) =>
              updateSettings.mutate({ controlKeyPrefix: values.controlKeyPrefix })
            }
            className="flex flex-col gap-6"
          >
            <KeyPrefixFields
              name="controlKeyPrefix"
              pattern={CONTROL_KEY_PREFIX_PATTERN}
              label={t("controlKeyPrefix")}
              rule={t("controlKeyPrefixRule")}
              existingKeys={t("controlExistingKeys")}
              savedPrefix={savedPrefix}
              canEdit={canEdit}
              isPending={updateSettings.isPending}
            />
          </ObaForm>
        )}
      </CardContent>
    </Card>
  );
}

/**
 * The policy key prefix, kept in the compliance settings with the control key
 * prefix. The backend requires the control key prefix on every save, so the
 * saved one is sent unchanged with the policy prefix. Loading and load failure
 * stay inside this card, as for the control keys.
 */
function PolicyKeysCard({ organizationId, canEdit }: { organizationId: string; canEdit: boolean }) {
  const tSettings = useTranslations("appSettings");
  const t = useTranslations("appSettings.kazan");
  const schema = useMemo(() => createPolicyKeySettingsFormSchema(t), [t]);
  const { data, isPending, isError, refetch } = useComplianceSettings(organizationId, true);
  const updateSettings = useUpdateComplianceSettings(organizationId);
  const savedControlPrefix = data?.data?.controlKeyPrefix ?? "";
  const savedPrefix = data?.data?.policyKeyPrefix ?? "";

  return (
    <Card className="max-w-2xl">
      <CardHeader>
        <CardTitle>{t("policyKeysTitle")}</CardTitle>
      </CardHeader>
      <CardContent>
        {isPending ? (
          <TableLoading label={tSettings("loadingSettings")} />
        ) : isError && !data ? (
          <OrganizationLoadError onRetry={() => void refetch()} />
        ) : (
          <ObaForm
            schema={schema}
            mode="onChange"
            values={{ policyKeyPrefix: savedPrefix }}
            onSubmit={(values: PolicyKeySettingsFormValues) =>
              updateSettings.mutate({
                controlKeyPrefix: savedControlPrefix,
                policyKeyPrefix: values.policyKeyPrefix,
              })
            }
            className="flex flex-col gap-6"
          >
            <KeyPrefixFields
              name="policyKeyPrefix"
              pattern={POLICY_KEY_PREFIX_PATTERN}
              label={t("policyKeyPrefix")}
              rule={t("policyKeyPrefixRule")}
              existingKeys={t("policyExistingKeys")}
              savedPrefix={savedPrefix}
              canEdit={canEdit}
              isPending={updateSettings.isPending}
            />
          </ObaForm>
        )}
      </CardContent>
    </Card>
  );
}

function KeyPrefixFields({
  name,
  pattern,
  label,
  rule,
  existingKeys,
  savedPrefix,
  canEdit,
  isPending,
}: {
  name: "vulnerabilityKeyPrefix" | "controlKeyPrefix" | "policyKeyPrefix";
  pattern: RegExp;
  label: string;
  rule: string;
  existingKeys: string;
  savedPrefix: string;
  canEdit: boolean;
  isPending: boolean;
}) {
  const t = useTranslations("appSettings.kazan");
  const tOrganization = useTranslations("organization");
  const { control } = useFormContext<Record<typeof name, string>>();
  const typed = useWatch({ control, name }) ?? "";

  // The form saves the prefix trimmed and in capitals, so it is compared and
  // shown the same way; an invalid prefix falls back to the one in force.
  const prefix = typed.trim().toUpperCase();
  const isValid = pattern.test(prefix);
  const isChanged = prefix !== savedPrefix;
  const examplePrefix = isValid ? prefix : savedPrefix;

  return (
    <>
      <div className="flex flex-col gap-3">
        <TextField
          name={name}
          label={label}
          description={rule}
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
        <p className="text-muted-foreground text-sm">{existingKeys}</p>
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
