"use client";

import { useId } from "react";
import { useTranslations } from "next-intl";
import { Skeleton } from "@/components/ui/skeleton";
import { formatReadiness, readinessWidth } from "../lib/readiness";
import type { FrameworkListResponse } from "../schemas";
import { CARD_SURFACE_CLASS } from "@/lib/card-surface";

const TILE_CLASS = `${CARD_SURFACE_CLASS} flex flex-col gap-4 p-4 sm:p-5`;

/** The tile's frame while the framework loads, so the page does not jump. */
export function ReadinessTileSkeleton() {
  return (
    <div aria-busy className={TILE_CLASS}>
      <Skeleton className="h-4 w-40" />
      <Skeleton className="h-10 w-24" />
      <Skeleton className="h-2 w-full" />
    </div>
  );
}

/**
 * The framework's readiness: the percentage (a dash when nothing is
 * applicable), a bar, and the counts behind it, so the reader sees what to
 * close next. Every number comes from the server.
 */
export function ReadinessTile({ framework }: { framework: FrameworkListResponse }) {
  const t = useTranslations("compliance.soa");
  const headingId = useId();
  const { readiness } = framework;
  const display = formatReadiness(readiness);
  const hasApplicable = readiness.applicableCount > 0;
  const width = readinessWidth(readiness);

  const counts = [
    { label: t("statuses.IMPLEMENTED"), value: readiness.implementedCount },
    { label: t("statuses.PARTIALLY_IMPLEMENTED"), value: readiness.partiallyImplementedCount },
    { label: t("statuses.NOT_IMPLEMENTED"), value: readiness.notImplementedCount },
    { label: t("statuses.NOT_APPLICABLE"), value: readiness.notApplicableCount },
  ];

  return (
    <section aria-labelledby={headingId} className={TILE_CLASS}>
      <div className="flex flex-col gap-1.5">
        <h2 id={headingId} className="text-sm font-semibold">
          {t("readiness.title", { framework: framework.name })}
        </h2>
        <p className="text-muted-foreground text-sm">{t("readiness.description")}</p>
      </div>
      <div className="flex flex-wrap items-end gap-x-6 gap-y-2">
        <span
          className="text-foreground font-mono text-4xl font-semibold tabular-nums"
          aria-label={
            hasApplicable
              ? t("readiness.ariaLabel", { percentage: width })
              : t("readiness.noneApplicable")
          }
        >
          {display}
        </span>
        <span className="text-muted-foreground text-sm">
          {t("readiness.applicable", {
            applicable: readiness.applicableCount,
            total: readiness.requirementCount,
          })}
        </span>
        <span className="text-muted-foreground text-sm">
          {t("readiness.gaps", { count: readiness.notImplementedCount })}
        </span>
      </div>
      <span aria-hidden className="bg-primary/10 dark:bg-korur-slate block h-2 overflow-hidden">
        <span className="bg-primary block h-full" style={{ width: `${width}%` }} />
      </span>
      <dl className="grid grid-cols-1 gap-x-4 gap-y-1 text-sm sm:grid-cols-2 lg:grid-cols-4">
        {counts.map(({ label, value }) => (
          <div key={label} className="flex items-baseline justify-between gap-2">
            <dt className="text-muted-foreground">{label}</dt>
            <dd className="text-foreground font-mono tabular-nums">{value}</dd>
          </div>
        ))}
      </dl>
    </section>
  );
}
