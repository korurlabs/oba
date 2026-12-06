"use client";

import { ArrowRight } from "lucide-react";
import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/lib/utils";
import { useFramework } from "../hooks/use-statement-of-applicability";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import { formatReadiness } from "../lib/readiness";
import { ISO27001_FRAMEWORK_KEY } from "../schemas";
import { ComplianceLoadError } from "./compliance-load-error";

const TILE_CLASS = "kazan-grid-frame bg-card text-card-foreground flex flex-col gap-3 p-4 sm:p-5";

/**
 * A small ISO 27001 tile under the score: the readiness (a dash when nothing
 * is applicable) and the number not implemented, opening the Requirements
 * page. It loads on its own, so a failure leaves the score readable and
 * retries alone; while the framework is not set up on the server it says so.
 */
export function IsoReadinessTile() {
  const t = useTranslations("compliance.isoTile");
  const query = useFramework(ISO27001_FRAMEWORK_KEY);
  const framework = query.data?.data?.[0];

  if (query.isPending) {
    return (
      <div aria-busy className={TILE_CLASS}>
        <Skeleton className="h-4 w-24" />
        <Skeleton className="h-8 w-32" />
      </div>
    );
  }
  if (query.isError || !query.data?.data) {
    return (
      <ComplianceLoadError
        message={t("loadError")}
        isRetrying={query.isFetching}
        onRetry={() => void query.refetch()}
      />
    );
  }
  if (!framework) {
    return (
      <div className={TILE_CLASS}>
        <span className="kazan-grid-heading">{t("title")}</span>
        <span className="text-muted-foreground text-sm">{t("missing")}</span>
      </div>
    );
  }

  const { readiness } = framework;
  return (
    <Link
      href={COMPLIANCE_ROUTES.requirements}
      className={cn(
        TILE_CLASS,
        "kazan-card border-border rounded-none border sm:flex-row sm:items-center sm:justify-between",
        "transition-[border-color,box-shadow] duration-150 ease-in-out",
        "hover:border-primary/50 focus-visible:ring-ring focus-visible:border-primary/50 outline-none focus-visible:ring-2"
      )}
    >
      <span className="flex flex-col gap-1">
        <span className="kazan-grid-heading">{t("title")}</span>
        <span className="text-muted-foreground text-sm">{t("description")}</span>
      </span>
      <span className="flex items-center gap-4">
        <span className="text-foreground font-mono text-2xl font-semibold tabular-nums">
          {formatReadiness(readiness)}
        </span>
        <span className="text-muted-foreground text-sm">
          {t("gaps", { count: readiness.notImplementedCount })}
        </span>
        <span className="text-primary flex items-center gap-1 text-sm font-medium">
          {t("open")}
          <ArrowRight aria-hidden className="size-4" />
        </span>
      </span>
    </Link>
  );
}
