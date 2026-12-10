import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { Card, CardAction, CardContent, CardHeader, CardTitle } from "@oba/ui/sky/card";

import { PROVIDER_LABELS, type AccountProvider } from "../schemas";

/**
 * What the provider itself will report once Kaya reads usage from it, as the
 * names of their words in the `accounts.providerUsage` messages. Until then the
 * card names the fields only: it shows no value, so nothing on it can be
 * mistaken for real provider data.
 */
export const PROVIDER_USAGE_FIELDS: readonly { group: string; fields: readonly string[] }[] = [
  { group: "plan", fields: ["plan", "status", "renewsOn"] },
  { group: "limits", fields: ["usedOfLimit", "resetsAt"] },
  { group: "spend", fields: ["thisPeriod", "creditsLeft"] },
  { group: "seats", fields: ["usedOfTotal"] },
];

/** The provider-reported usage of an account, which Kaya does not read yet. */
export function AccountProviderUsage({ provider }: { provider: AccountProvider }) {
  const t = useTranslations("accounts.providerUsage");
  return (
    <Card>
      <CardHeader>
        <CardTitle>{t("title")}</CardTitle>
        <CardAction>
          <Badge variant="muted">{t("notConnected")}</Badge>
        </CardAction>
      </CardHeader>
      <CardContent className="flex flex-col gap-4">
        <p className="text-muted-foreground text-sm">
          {t("notRead", { provider: PROVIDER_LABELS[provider] })}
        </p>
        {PROVIDER_USAGE_FIELDS.map(({ group, fields }) => (
          <section key={group} aria-label={t(`groups.${group}`)} className="flex flex-col gap-1">
            <h3 className="text-sm font-medium">{t(`groups.${group}`)}</h3>
            <dl className="divide-y">
              {fields.map((field: string) => (
                <div key={field} className="flex items-baseline justify-between gap-4 py-1.5">
                  <dt className="text-muted-foreground text-sm">{t(`fields.${field}`)}</dt>
                  <dd className="text-muted-foreground text-sm">{t("notConnected")}</dd>
                </div>
              ))}
            </dl>
          </section>
        ))}
      </CardContent>
    </Card>
  );
}
