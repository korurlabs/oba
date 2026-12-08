"use client";

import { useMemo } from "react";
import { useFormContext, useWatch } from "react-hook-form";
import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { ObaForm, TextField } from "@oba/shared/features/form";
import { Button } from "@oba/ui/sky/button";
import { Card, CardContent, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { useCanOpenApp } from "../hooks/use-can-open-app";
import { useKeyPrefixes, useUpdateKeyPrefixes } from "../hooks/use-key-prefixes";
import { ACCESS_HREF } from "../lib/app-catalog";
import { prefixOf } from "../lib/key-prefixes";
import {
  createKeyPrefixFormSchema,
  KEY_PREFIX_PATTERN,
  KeySequenceKind,
  type KeyPrefixFormValues,
  type KeySequencePrefix,
} from "../schemas";

interface KazanSettingsSectionProps {
  organizationId: string;
  canEdit: boolean;
}

/** The message keys of one prefix card, under `appSettings.kazan`. */
interface KeyPrefixTexts {
  title: string;
  label: string;
  rule: string;
  invalid: string;
  existingKeys: string;
}

/**
 * The prefixes Kazan shows, in the order of their cards: the compliance
 * registers as work flows through them, then vulnerabilities, then the
 * playbooks that treat them.
 */
export const KAZAN_KEY_PREFIX_CARDS: readonly { kind: KeySequenceKind; texts: KeyPrefixTexts }[] = [
  {
    kind: KeySequenceKind.CONTROL,
    texts: {
      title: "controlKeysTitle",
      label: "controlKeyPrefix",
      rule: "controlKeyPrefixRule",
      invalid: "controlKeyPrefixInvalid",
      existingKeys: "controlExistingKeys",
    },
  },
  {
    kind: KeySequenceKind.ASSET,
    texts: {
      title: "assetKeysTitle",
      label: "assetKeyPrefix",
      rule: "assetKeyPrefixRule",
      invalid: "assetKeyPrefixInvalid",
      existingKeys: "assetExistingKeys",
    },
  },
  {
    kind: KeySequenceKind.RISK,
    texts: {
      title: "riskKeysTitle",
      label: "riskKeyPrefix",
      rule: "riskKeyPrefixRule",
      invalid: "riskKeyPrefixInvalid",
      existingKeys: "riskExistingKeys",
    },
  },
  {
    kind: KeySequenceKind.EVIDENCE,
    texts: {
      title: "evidenceKeysTitle",
      label: "evidenceKeyPrefix",
      rule: "evidenceKeyPrefixRule",
      invalid: "evidenceKeyPrefixInvalid",
      existingKeys: "evidenceExistingKeys",
    },
  },
  {
    kind: KeySequenceKind.POLICY,
    texts: {
      title: "policyKeysTitle",
      label: "policyKeyPrefix",
      rule: "policyKeyPrefixRule",
      invalid: "policyKeyPrefixInvalid",
      existingKeys: "policyExistingKeys",
    },
  },
  {
    kind: KeySequenceKind.VULNERABILITY,
    texts: {
      title: "keysTitle",
      label: "vulnerabilityKeyPrefix",
      rule: "vulnerabilityKeyPrefixRule",
      invalid: "vulnerabilityKeyPrefixInvalid",
      existingKeys: "existingKeys",
    },
  },
  {
    kind: KeySequenceKind.PLAYBOOK,
    texts: {
      title: "playbookKeysTitle",
      label: "playbookKeyPrefix",
      rule: "playbookKeyPrefixRule",
      invalid: "playbookKeyPrefixInvalid",
      existingKeys: "playbookExistingKeys",
    },
  },
];

/**
 * Kazan's key prefixes of the organization: the control, asset, risk,
 * evidence, policy, vulnerability and playbook prefixes, each in its own card with its
 * own save, so that changing one prefix sends only that prefix and never a
 * half-edited value of another.
 * They are shown only to a viewer who can open Kazan; anyone else is sent to
 * the Access page and gets no form.
 */
export function KazanSettingsSection({ organizationId, canEdit }: KazanSettingsSectionProps) {
  const t = useTranslations("appSettings");
  const canOpenKazan = useCanOpenApp(organizationId, "KAZAN");
  const { data, isPending, isError, refetch } = useKeyPrefixes(organizationId, canOpenKazan);

  if (!canOpenKazan) {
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
      {KAZAN_KEY_PREFIX_CARDS.map(({ kind, texts }) => (
        <KeyPrefixCard
          key={kind}
          organizationId={organizationId}
          kind={kind}
          texts={texts}
          prefixes={data?.data}
          canEdit={canEdit}
        />
      ))}
    </div>
  );
}

function KeyPrefixCard({
  organizationId,
  kind,
  texts,
  prefixes,
  canEdit,
}: {
  organizationId: string;
  kind: KeySequenceKind;
  texts: KeyPrefixTexts;
  prefixes: KeySequencePrefix[] | undefined;
  canEdit: boolean;
}) {
  const t = useTranslations("appSettings.kazan");
  const invalidMessage = t(texts.invalid);
  const schema = useMemo(() => createKeyPrefixFormSchema(invalidMessage), [invalidMessage]);
  // Each card has its own mutation, so only the card being saved reads Saving...
  const updatePrefixes = useUpdateKeyPrefixes(organizationId);
  const savedPrefix = prefixOf(prefixes, kind);

  return (
    <Card className="max-w-2xl">
      <CardHeader>
        <CardTitle>{t(texts.title)}</CardTitle>
      </CardHeader>
      <CardContent>
        <ObaForm
          schema={schema}
          mode="onChange"
          // The saved prefix comes from the cache, so a save resets the field to
          // it and a failed save leaves the typed value in place.
          values={{ prefix: savedPrefix }}
          onSubmit={(values: KeyPrefixFormValues) =>
            updatePrefixes.mutate({ prefixes: [{ kind, prefix: values.prefix }] })
          }
          className="flex flex-col gap-6"
        >
          <KeyPrefixFields
            label={t(texts.label)}
            rule={t(texts.rule)}
            existingKeys={t(texts.existingKeys)}
            savedPrefix={savedPrefix}
            canEdit={canEdit}
            isPending={updatePrefixes.isPending}
          />
        </ObaForm>
      </CardContent>
    </Card>
  );
}

function KeyPrefixFields({
  label,
  rule,
  existingKeys,
  savedPrefix,
  canEdit,
  isPending,
}: {
  label: string;
  rule: string;
  existingKeys: string;
  savedPrefix: string;
  canEdit: boolean;
  isPending: boolean;
}) {
  const t = useTranslations("appSettings.kazan");
  const tOrganization = useTranslations("organization");
  const { control } = useFormContext<KeyPrefixFormValues>();
  const typed = useWatch({ control, name: "prefix" }) ?? "";

  // The form saves the prefix trimmed and in capitals, so it is compared and
  // shown the same way; an invalid prefix falls back to the one in force.
  const prefix = typed.trim().toUpperCase();
  const isValid = KEY_PREFIX_PATTERN.test(prefix);
  const isChanged = prefix !== savedPrefix;
  const examplePrefix = isValid ? prefix : savedPrefix;

  return (
    <>
      <div className="flex flex-col gap-3">
        <TextField
          name="prefix"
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
