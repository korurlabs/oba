"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle, Plus } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { EmptyState, LoadError } from "@oba/ui/sky/page-states";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { useBattlefieldParams } from "../hooks/use-battlefield-params";
import { useRelationBattlefield, useRelationOwnerCandidates } from "../hooks/use-relations";
import {
  BATTLEFIELD_SIGNALS,
  filterByOwner,
  NO_OWNER,
  openPipeline,
  signalRelations,
  summarizeStages,
  winRate,
  type BattlefieldSignal,
} from "../lib/battlefield-overview";
import { relationErrorText } from "../lib/relation-error";
import {
  BATTLEFIELD_MAX_LEADS,
  CUSTOMER_STAGES,
  INACTIVE_LEAD_STAGES,
  OPEN_LEAD_STAGES,
  PipelineStage,
  RelationType,
  type RelationOwner,
} from "../schemas";
import { BattlefieldActionList } from "./battlefield-action-list";
import { BattlefieldDrawer, type BattlefieldSelection } from "./battlefield-drawer";
import { BattlefieldStageTile, useStageValueText } from "./battlefield-stage-tile";
import { BattlefieldDraftsChip, BattlefieldOwnerSelect } from "./battlefield-toolbar";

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

/** The leads to push today, side by side. */
const ACT_NOW_CLASS = "grid shrink-0 grid-cols-1 gap-3 md:grid-cols-3";

const OUTCOME_STAGES = [
  ...CUSTOMER_STAGES,
  ...INACTIVE_LEAD_STAGES,
] as const satisfies readonly PipelineStage[];

/**
 * The battlefield: the whole pipeline on one screen. A tile per open stage
 * with its count, value and share of the open pipeline, a compact tile per
 * outcome, the open pipeline in the heading, and the "act now" lists of the
 * leads to push today. A tile or a list opens a drawer, where its leads are
 * moved. The owner filter narrows all of it to one salesperson's deals; the
 * open drawer and the owner are kept in the URL.
 */
export function RelationBattlefieldView() {
  const t = useTranslations("relations");
  const tErrors = useTranslations("errors");
  const valueText = useStageValueText();
  const battlefield = useRelationBattlefield();
  const [params, setParams] = useBattlefieldParams();

  const candidates = useRelationOwnerCandidates();

  const relations = useMemo(() => battlefield.data?.data ?? [], [battlefield.data?.data]);
  // Measured once per answer from the server, so tiles, lists and drawer agree on who is quiet.
  // eslint-disable-next-line react-hooks/exhaustive-deps -- reason: a new answer is a new moment
  const now = useMemo(() => new Date(), [relations]);
  const owners = useMemo(() => {
    const byId = new Map<string, RelationOwner>();
    for (const relation of relations) {
      if (relation.owner !== null) byId.set(relation.owner.id, relation.owner);
    }
    return [...byId.values()];
  }, [relations]);
  // An owner from a link who is neither a member nor owns anything here is ignored.
  const owner =
    params.owner === NO_OWNER ||
    owners.some((known) => known.id === params.owner) ||
    (candidates.data?.data ?? []).some((candidate) => candidate.userId === params.owner)
      ? params.owner
      : null;
  const visible = useMemo(() => filterByOwner(relations, owner), [relations, owner]);
  const summaries = useMemo(() => summarizeStages(visible, now), [visible, now]);
  const pipeline = useMemo(() => openPipeline(summaries), [summaries]);
  const rate = useMemo(() => winRate(summaries), [summaries]);
  const signals = useMemo(
    () =>
      new Map(BATTLEFIELD_SIGNALS.map((signal) => [signal, signalRelations(visible, signal, now)])),
    [visible, now]
  );
  const hasData = battlefield.data !== undefined && relations.length > 0;

  // A shared link with both opens the stage; opening one always clears the other.
  const selection: BattlefieldSelection | null = !hasData
    ? null
    : params.stage !== null
      ? { kind: "stage", stage: params.stage }
      : params.signal !== null
        ? { kind: "signal", signal: params.signal }
        : null;
  const openStage = (stage: PipelineStage) => void setParams({ stage, signal: null });
  const openSignal = (signal: BattlefieldSignal) => void setParams({ signal, stage: null });
  const closeDrawer = () => void setParams({ stage: null, signal: null });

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
        actions={
          <>
            {hasData && (
              <BattlefieldOwnerSelect
                value={owner}
                candidates={candidates.data?.data}
                owners={owners}
                isLoading={candidates.isPending}
                isError={candidates.isError}
                onChange={(next) => void setParams({ owner: next })}
              />
            )}
            <BattlefieldDraftsChip />
            {newLeadButton}
          </>
        }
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
              <div key={stage} className="bg-muted h-34 animate-pulse rounded-xl" />
            ))}
          </div>
          <div className={OUTCOMES_CLASS}>
            {OUTCOME_STAGES.map((stage) => (
              <div key={stage} className="bg-muted h-14 animate-pulse rounded-xl" />
            ))}
          </div>
          <div className={ACT_NOW_CLASS}>
            {BATTLEFIELD_SIGNALS.map((signal) => (
              <div key={signal} className="bg-muted h-68 animate-pulse rounded-xl" />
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
          <div className={ACT_NOW_CLASS}>
            {BATTLEFIELD_SIGNALS.map((signal) => (
              <BattlefieldActionList
                key={signal}
                signal={signal}
                relations={signals.get(signal) ?? []}
                now={now}
                onOpenAll={openSignal}
              />
            ))}
          </div>
        </>
      )}

      <BattlefieldDrawer
        selection={selection}
        relations={visible}
        now={now}
        onClose={closeDrawer}
      />
    </div>
  );
}
