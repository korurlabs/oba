"use client";

import { useMemo, useState, type KeyboardEvent } from "react";
import { FormProvider, useForm, useWatch } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import { X } from "lucide-react";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { Card, CardContent, CardHeader, CardTitle } from "@oba/ui/sky/card";
import { Field, Input } from "@oba/ui/sky/field";
import { SelectField, type SelectOption } from "@oba/shared/features/form";
import {
  EMAIL_DOMAIN_PATTERN,
  EMAIL_DOMAINS_MAX,
  GuestEmailPolicy,
  GuestEmailPolicySchema,
  emailPolicyFormSchema,
  type EmailPolicyFormValues,
} from "../schemas";
import { normalizeDomain } from "../lib/email-policy";
import { useEmailPolicy, useUpdateEmailPolicy } from "../hooks/use-email-policy";

const EMPTY_POLICY: EmailPolicyFormValues = {
  allowedDomains: [],
  guestPolicy: GuestEmailPolicy.ANY_DOMAIN,
};

/**
 * The organization's allowed e-mail domains and guest policy, shown only to an OWNER or ADMIN, the
 * roles the API lets read and write the rule. Save sends the whole rule. Existing members keep
 * their role; a pending invitation the rule refuses stays pending but can no longer be accepted.
 */
export function OrganizationEmailPolicyCard({ organizationId }: { organizationId: string }) {
  const t = useTranslations("organization");
  const schema = useMemo(() => emailPolicyFormSchema(t), [t]);
  const policy = useEmailPolicy(organizationId);
  const updatePolicy = useUpdateEmailPolicy(organizationId);
  const [draft, setDraft] = useState("");
  const [draftError, setDraftError] = useState<string | null>(null);

  const form = useForm<EmailPolicyFormValues>({
    resolver: zodResolver(schema),
    defaultValues: EMPTY_POLICY,
    values: policy.data?.data,
    mode: "onChange",
  });
  const domains = useWatch({ control: form.control, name: "allowedDomains" });
  const { isDirty, isValid } = form.formState;
  const disabled = updatePolicy.isPending;

  const setDomains = (next: string[]) => {
    form.setValue("allowedDomains", next, { shouldDirty: true, shouldValidate: true });
    // A restricted guest policy needs a domain, so the last removal lifts it.
    if (next.length === 0) {
      form.setValue("guestPolicy", GuestEmailPolicy.ANY_DOMAIN, {
        shouldDirty: true,
        shouldValidate: true,
      });
    }
  };

  const addDomain = () => {
    const domain = normalizeDomain(draft);
    if (!domain) return;
    if (!EMAIL_DOMAIN_PATTERN.test(domain)) return setDraftError(t("emailPolicy.domainFormat"));
    if (domains.includes(domain)) return setDraftError(t("emailPolicy.domainDuplicate"));
    if (domains.length >= EMAIL_DOMAINS_MAX) return setDraftError(t("emailPolicy.domainsMax"));
    setDomains([...domains, domain].sort());
    setDraft("");
    setDraftError(null);
  };

  const onDraftKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key !== "Enter") return;
    event.preventDefault();
    addDomain();
  };

  const guestPolicyOptions = useMemo<SelectOption[]>(
    () =>
      GuestEmailPolicySchema.options.map((value) => ({
        value,
        label: t(`emailPolicy.guestPolicies.${value}`),
        disabled: domains.length === 0 && value !== GuestEmailPolicy.ANY_DOMAIN,
        disabledLabel: t("emailPolicy.needsDomains"),
      })),
    [t, domains.length]
  );

  return (
    <div className="grid gap-6 lg:grid-cols-[1fr_20rem]">
      <Card>
        <CardHeader>
          <CardTitle>{t("emailPolicy.title")}</CardTitle>
          <p className="text-muted-foreground text-sm">{t("emailPolicy.description")}</p>
        </CardHeader>
        <CardContent>
          {policy.isError ? (
            <p className="text-error text-sm" role="alert">
              {t("emailPolicy.loadError")}
            </p>
          ) : policy.isPending ? (
            <p className="text-muted-foreground text-sm">{t("emailPolicy.loading")}</p>
          ) : (
            <FormProvider {...form}>
              <form
                onSubmit={form.handleSubmit((values) => updatePolicy.mutate(values))}
                className="flex flex-col gap-6"
              >
                <div className="flex flex-col gap-2">
                  <div className="flex items-end gap-2">
                    <Field
                      label={t("emailPolicy.domains")}
                      hint={t("emailPolicy.domainsHint")}
                      error={draftError}
                      className="flex-1"
                    >
                      <Input
                        value={draft}
                        placeholder={t("emailPolicy.domainPlaceholder")}
                        aria-invalid={!!draftError}
                        onChange={(event) => {
                          setDraft(event.target.value);
                          setDraftError(null);
                        }}
                        onKeyDown={onDraftKeyDown}
                        disabled={disabled}
                      />
                    </Field>
                    <Button type="button" variant="outline" onClick={addDomain} disabled={disabled}>
                      {t("emailPolicy.addDomain")}
                    </Button>
                  </div>
                  <ul className="flex flex-wrap gap-2" aria-label={t("emailPolicy.domains")}>
                    {domains.map((domain) => (
                      <li key={domain}>
                        <Badge variant="secondary" className="gap-1 pr-1">
                          {domain}
                          <button
                            type="button"
                            className="hover:bg-muted rounded-sm focus-visible:outline-2"
                            aria-label={t("emailPolicy.removeDomain", { domain })}
                            onClick={() => setDomains(domains.filter((item) => item !== domain))}
                            disabled={disabled}
                          >
                            <X />
                          </button>
                        </Badge>
                      </li>
                    ))}
                  </ul>
                  {domains.length === 0 && (
                    <p className="text-muted-foreground text-sm">{t("emailPolicy.noDomains")}</p>
                  )}
                </div>

                <SelectField
                  name="guestPolicy"
                  label={t("emailPolicy.guestPolicy")}
                  control={form.control}
                  options={guestPolicyOptions}
                  disabled={disabled}
                />

                <div className="flex justify-end border-t pt-4">
                  <Button type="submit" disabled={disabled || !isDirty || !isValid}>
                    {updatePolicy.isPending ? t("saving") : t("saveChanges")}
                  </Button>
                </div>
              </form>
            </FormProvider>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
