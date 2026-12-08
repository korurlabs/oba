"use client";

import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Separator } from "@/components/ui/separator";
import { Skeleton } from "@/components/ui/skeleton";
import { usePoliciesOfControl } from "../hooks/use-policies";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import { RegisterLoadError } from "./register-load-error";

/** The policy list with one policy's panel open. */
function policyDetailHref(policyId: string): string {
  return `${COMPLIANCE_ROUTES.policies}?selected=${encodeURIComponent(policyId)}`;
}

/**
 * The policies that cover a control, read from the policy register filtered
 * by the control. Each opens the policy's panel. The links are set on the
 * policy, so this section only shows them.
 */
export function ControlPoliciesSection({ controlId }: { controlId: string }) {
  const t = useTranslations("compliance.policies.covering");
  const query = usePoliciesOfControl(controlId);
  const policies = query.data?.data ?? [];

  return (
    <section className="flex flex-col gap-2">
      <Separator />
      <h3 className="text-sm font-semibold">{t("title")}</h3>
      {query.isPending ? (
        <div className="flex flex-col gap-2" aria-busy="true">
          <Skeleton className="h-6 w-full" />
          <Skeleton className="h-6 w-2/3" />
        </div>
      ) : query.isError ? (
        <RegisterLoadError isRetrying={query.isFetching} onRetry={() => void query.refetch()} />
      ) : policies.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("empty")}</p>
      ) : (
        <ul className="divide-border flex flex-col divide-y">
          {policies.map((policy) => (
            <li key={policy.id} className="flex items-center gap-3 py-2">
              <Link
                href={policyDetailHref(policy.id)}
                className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
              >
                {policy.key}
              </Link>
              <span className="text-foreground min-w-0 flex-1 truncate text-sm">
                {policy.title}
              </span>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
