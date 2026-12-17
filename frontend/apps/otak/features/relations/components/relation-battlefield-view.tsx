"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle, Plus } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { EmptyState, LoadError } from "@oba/ui/sky/page-states";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { useBattlefieldParams } from "../hooks/use-battlefield-params";
import { useRelationBattlefield } from "../hooks/use-relations";
import { openPipeline, summarizeStages, winRate } from "../lib/battlefield-overview";
import { relationErrorText } from "../lib/relation-error";
import {
  BATTLEFIELD_MAX_LEADS,
  CUSTOMER_STAGES,
  INACTIVE_LEAD_STAGES,
  OPEN_LEAD_STAGES,
  PipelineStage,
  RelationType,
} from "../schemas";
import { BattlefieldDrawer } from "./battlefield-drawer";
import { BattlefieldStageTile, useStageValueText } from "./battlefield-stage-tile";

/**
 * The app shell gives the battlefield the whole space beside the menu as a
 * flex column that does not scroll. From md up the page fits that space and
 * never scrolls: the tiles have fixed heights, so no amount of relations can
 * make it grow. On a phone the tiles stack and the page scrolls itself.
 */
const BATTLEFIELD_PAGE_CLASS =
  "flex min-h-0 flex-1 flex-col gap-3 overflow-y-auto px-4 py-6 sm:px-6 md:overflow-hidden";

/** The stages being worked, left to right in pipeline order. */
const FRONTLINE_CLASS = "grid shrink-0 grid-cols-2 gap-3 md:grid-cols-5";

/** Where leads ended up: won, direct customers, lost and parked. */
const OUTCOMES_CLASS = "grid shrink-0 grid-cols-2 gap-3 md:grid-cols-4";

const OUTCOME_STAGES = [
  ...CUSTOMER_STAGES,
  ...INACTIVE_LEAD_STAGES,
] as const satisfies readonly PipelineStage[];

/**
 * The battlefield: the whole pipeline on one screen. A tile per open stage
 * with its count, value and share of the open pipeline, a compact tile per
 * outcome, and the open pipeline in the heading. A tile opens the stage's
 * drawer, where its leads are moved; the open drawer is kept in the URL.
 */
export function RelationBattlefieldView() {
  const t = useTranslations("relations");
  const tErrors = useTranslations("errors");
  const valueText = useStageValueText();
  const battlefield = useRelationBattlefield();
  const [params, setParams] = useBattlefieldParams();

  const relations = useMemo(() => battlefield.data?.data ?? [], [battlefield.data?.data]);
  const summaries = useMemo(() => summarizeStages(relations, new Date()), [relations]);
  const pipeline = useMemo(() => openPipeline(summaries), [summaries]);
  const rate = useMemo(() => winRate(summaries), [summaries]);
  const hasData = battlefield.data !== undefined && relations.length > 0;

  const openStage = (stage: PipelineStage) => void setParams({ stage });
  const closeDrawer = () => void setParams({ stage: null });

  const newLeadButton = (
    <Button asChild>
      <Link href={{ pathname: "/relations/new", query: { type: RelationType.LEAD } }}>
        <Plus aria-hidden="true" />
        {t("battlefield.newLead")}
      </Link>
    </Button>
  );

  return (
    <div className={BATTLEFIELD_PAGE_CLASS}>
      <PageHeading
        title={t("battlefield.title")}
        description={
          hasData
            ? t("battlefield.openPipeline", {
                count: pipeline.count,
                value: valueText(pipeline.value),
              })
            : t("battlefield.subtitle")
        }
        actions={newLeadButton}
      />

      {battlefield.isError && battlefield.data !== undefined && (
        <p className="text-warning-text flex items-start gap-2 text-sm" role="status">
          <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
          {t("battlefield.reloadError")}
        </p>
      )}
      {relations.length >= BATTLEFIELD_MAX_LEADS && (
        <p className="text-muted-foreground text-sm" role="status">
          {t("battlefield.capped", { max: BATTLEFIELD_MAX_LEADS })}
        </p>
      )}

      {battlefield.isError && battlefield.data === undefined ? (
        <LoadError
          title={t("battlefield.loadError")}
          message={relationErrorText(battlefield.error, t, "errors.loadHint")}
          retryLabel={tErrors("tryAgain")}
          onRetry={() => void battlefield.refetch()}
        />
      ) : battlefield.data === undefined ? (
        <div className="flex flex-col gap-3" aria-busy="true">
          <span className="sr-only">{t("battlefield.loading")}</span>
          <div className={FRONTLINE_CLASS}>
            {OPEN_LEAD_STAGES.map((stage) => (
              <div key={stage} className="bg-muted h-30 animate-pulse rounded-xl" />
            ))}
          </div>
          <div className={OUTCOMES_CLASS}>
            {OUTCOME_STAGES.map((stage) => (
              <div key={stage} className="bg-muted h-14 animate-pulse rounded-xl" />
            ))}
          </div>
        </div>
      ) : relations.length === 0 ? (
        <EmptyState
          title={t("battlefield.emptyTitle")}
          description={t("battlefield.empty")}
          action={newLeadButton}
        />
      ) : (
        <>
          <div className={FRONTLINE_CLASS}>
            {OPEN_LEAD_STAGES.map((stage) => {
              const summary = summaries.get(stage);
              if (!summary) return null;
              const share =
                pipeline.value === null || pipeline.value === 0 || summary.value === null
                  ? 0
                  : summary.value / pipeline.value;
              return (
                <BattlefieldStageTile
                  key={stage}
                  summary={summary}
                  share={share}
                  onOpen={openStage}
                />
              );
            })}
          </div>
          <div className={OUTCOMES_CLASS}>
            {OUTCOME_STAGES.map((stage) => {
              const summary = summaries.get(stage);
              if (!summary) return null;
              return (
                <BattlefieldStageTile
                  key={stage}
                  summary={summary}
                  winRate={stage === PipelineStage.CLOSED ? rate : null}
                  onOpen={openStage}
                />
              );
            })}
          </div>
        </>
      )}

      <BattlefieldDrawer
        stage={hasData ? params.stage : null}
        summary={params.stage === null ? null : (summaries.get(params.stage) ?? null)}
        relations={relations}
        onClose={closeDrawer}
      />
    </div>
  );
}
