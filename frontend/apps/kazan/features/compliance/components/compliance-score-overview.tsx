"use client";

import { useId, type ReactNode } from "react";
import { FileCheck, ListChecks, ShieldCheck } from "lucide-react";
import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/lib/utils";
import { useComplianceScore, useComplianceScoreTrend } from "../hooks/use-compliance-score";
import { ComplianceScoreLevel } from "../schemas";
import { ComplianceScoreBreakdown } from "./compliance-score-breakdown";
import { ComplianceScoreGauge } from "./compliance-score-gauge";
import { ComplianceLoadError } from "./compliance-load-error";
import { ComplianceScoreTrend } from "./compliance-score-trend";

const PANEL_CLASS = "kazan-grid-frame bg-card text-card-foreground flex flex-col gap-4 p-4 sm:p-5";

/** The route of the control list, which the overview links to. */
const CONTROLS_HREF = "/compliance/controls";

/** The route of the Statement of Applicability, which the overview links to. */
const SOA_HREF = "/compliance/soa";

/** One instrument of the overview: a grid frame whose heading leads with Korur's bow and arrow. */
function Panel({
  title,
  description,
  className,
  children,
}: {
  title: string;
  description: string;
  className?: string;
  children: ReactNode;
}) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className={cn(PANEL_CLASS, className)}>
      <div className="flex flex-col gap-1.5">
        <h2 id={headingId} className="kazan-grid-heading">
          {title}
        </h2>
        <p className="text-muted-foreground text-sm">{description}</p>
      </div>
      {children}
    </section>
  );
}

/** Empty frames in the panels' layout while the score loads, so the page does not jump. */
function OverviewSkeleton() {
  return (
    <div aria-busy className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,2fr)]">
      <div className={PANEL_CLASS}>
        <Skeleton className="h-4 w-32" />
        <Skeleton className="mx-auto h-36 w-full max-w-64" />
      </div>
      <div className={PANEL_CLASS}>
        <Skeleton className="h-4 w-40" />
        {Array.from({ length: 4 }, (_, index) => (
          <Skeleton key={index} className="h-8 w-full" />
        ))}
      </div>
      <div className={cn(PANEL_CLASS, "lg:col-span-2")}>
        <Skeleton className="h-4 w-36" />
        <Skeleton className="h-44 w-full" />
      </div>
    </div>
  );
}

/**
 * The compliance score overview: the current score as a gauge, its breakdown by
 * category and its trend. Every member reads it; the controls it is built from
 * are managed on the control list it links to. Before any control has a scorable
 * outcome the score is `UNKNOWN`, and the page shows an empty state instead
 * of a gauge at zero, which would read as the worst possible score.
 *
 * Score and trend load on their own, so a failed trend still leaves the
 * score readable and is retried alone.
 */
export function ComplianceScoreOverview() {
  const t = useTranslations("compliance");
  const scoreQuery = useComplianceScore();
  const trendQuery = useComplianceScoreTrend();
  const score = scoreQuery.data?.data;

  let body: ReactNode;
  if (scoreQuery.isPending) {
    body = <OverviewSkeleton />;
  } else if (scoreQuery.isError || !score) {
    // A response without data is a failure too: the server always sends a score.
    body = (
      <ComplianceLoadError
        message={t("loadError")}
        onRetry={() => void scoreQuery.refetch()}
        isRetrying={scoreQuery.isFetching}
      />
    );
  } else if (score.scoreLevel === ComplianceScoreLevel.UNKNOWN) {
    body = (
      <div className="kazan-grid-frame bg-card py-10">
        <EmptyState
          Icon={ShieldCheck}
          title={t("emptyTitle")}
          description={t("emptyDescription")}
        />
      </div>
    );
  } else {
    const trendPoints = trendQuery.data?.data;
    body = (
      <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_minmax(0,2fr)]">
        <Panel title={t("gauge.title")} description={t("gauge.description")}>
          <ComplianceScoreGauge score={score} />
        </Panel>
        <Panel title={t("breakdown.title")} description={t("breakdown.description")}>
          <ComplianceScoreBreakdown breakdown={score.breakdownByCategory} />
        </Panel>
        <Panel
          title={t("trend.title")}
          description={t("trend.description")}
          className="lg:col-span-2"
        >
          {trendQuery.isPending ? (
            <Skeleton aria-busy className="h-44 w-full" />
          ) : trendQuery.isError || !trendPoints ? (
            <ComplianceLoadError
              message={t("loadError")}
              onRetry={() => void trendQuery.refetch()}
              isRetrying={trendQuery.isFetching}
            />
          ) : (
            <ComplianceScoreTrend points={trendPoints} />
          )}
        </Panel>
      </div>
    );
  }

  return (
    <div className="mx-auto flex w-full max-w-6xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8">
      <PageHeader title={t("title")} description={t("description")}>
        <div className="flex flex-wrap items-center gap-2">
          <Button asChild variant="outline" size="sm" className="gap-2">
            <Link href={SOA_HREF}>
              <FileCheck aria-hidden className="size-4" />
              {t("viewSoa")}
            </Link>
          </Button>
          <Button asChild variant="outline" size="sm" className="gap-2">
            <Link href={CONTROLS_HREF}>
              <ListChecks aria-hidden className="size-4" />
              {t("viewControls")}
            </Link>
          </Button>
        </div>
      </PageHeader>
      {body}
    </div>
  );
}
