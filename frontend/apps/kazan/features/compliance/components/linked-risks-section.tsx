"use client";

import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Separator } from "@/components/ui/separator";
import { Skeleton } from "@/components/ui/skeleton";
import { useRisksOfVulnerability } from "../hooks/use-risks";
import { riskDetailHref } from "../lib/compliance-routes";
import { RiskLevelChip } from "./register-chips";
import { RegisterLoadError } from "./register-load-error";

/**
 * The risks a vulnerability makes more likely, read from the risk register
 * filtered by the vulnerability. Each opens the risk's panel. The links are
 * set on the risk, so this section only shows them.
 */
export function LinkedRisksSection({ vulnerabilityId }: { vulnerabilityId: string }) {
  const t = useTranslations("compliance.risks.linked");
  const query = useRisksOfVulnerability(vulnerabilityId);
  const risks = query.data?.data ?? [];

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
        <RegisterLoadError
          error={query.error}
          isRetrying={query.isFetching}
          onRetry={() => void query.refetch()}
        />
      ) : risks.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("empty")}</p>
      ) : (
        <ul className="divide-border flex flex-col divide-y">
          {risks.map((risk) => (
            <li key={risk.id} className="flex items-center gap-3 py-2">
              <Link
                href={riskDetailHref(risk.id)}
                className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
              >
                {risk.key}
              </Link>
              <span className="text-foreground min-w-0 flex-1 truncate text-sm">{risk.title}</span>
              <RiskLevelChip level={risk.level} />
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}
