import { parseInstant } from "@oba/shared/lib/format-instant";
import { OPEN_LEAD_STAGES, PipelineStage, type RelationListItem } from "../schemas";
import { BATTLEFIELD_COLUMNS, columnValueTotal, groupBattlefieldByStage } from "./battlefield";

/** What the battlefield shows of one stage without listing its relations. */
export interface StageSummary {
  stage: PipelineStage;
  count: number;
  /** The summed expected value, or null when no relation at the stage is priced. */
  value: number | null;
  /** Leads at an open stage that nobody changed for `QUIET_AFTER_DAYS` days or more. */
  quiet: number;
  /** Leads at an open stage without an owner. */
  unowned: number;
}

/** A lead that has not changed for this many days is going cold and needs a push. */
export const QUIET_AFTER_DAYS = 14;

const DAY_MS = 24 * 60 * 60 * 1000;

function isOpenStage(stage: PipelineStage): boolean {
  return (OPEN_LEAD_STAGES as readonly PipelineStage[]).includes(stage);
}

function isQuiet(relation: RelationListItem, now: Date): boolean {
  const updatedAt = parseInstant(relation.updatedAt);
  if (updatedAt === null) return false;
  return now.getTime() - updatedAt.getTime() >= QUIET_AFTER_DAYS * DAY_MS;
}

/**
 * A summary for every stage of the battlefield, a stage without relations
 * included, so every tile can show its zero. Only leads at an open stage can
 * be quiet or unowned: a customer or a lost or parked lead needs no push.
 * `now` is passed in, so the quiet count does not depend on the clock.
 */
export function summarizeStages(
  relations: readonly RelationListItem[],
  now: Date
): Map<PipelineStage, StageSummary> {
  const byStage = groupBattlefieldByStage(relations);
  const summaries = new Map<PipelineStage, StageSummary>();
  for (const stage of BATTLEFIELD_COLUMNS) {
    const atStage = byStage.get(stage) ?? [];
    const open = isOpenStage(stage);
    summaries.set(stage, {
      stage,
      count: atStage.length,
      value: columnValueTotal(atStage),
      quiet: open ? atStage.filter((relation) => isQuiet(relation, now)).length : 0,
      unowned: open ? atStage.filter((relation) => relation.owner === null).length : 0,
    });
  }
  return summaries;
}

/**
 * The leads still being worked, and their summed expected value, or null when
 * none of them is priced. Summed in cents, as the stage values are.
 */
export function openPipeline(summaries: Map<PipelineStage, StageSummary>): {
  count: number;
  value: number | null;
} {
  let count = 0;
  let cents = 0;
  let priced = false;
  for (const stage of OPEN_LEAD_STAGES) {
    const summary = summaries.get(stage);
    if (!summary) continue;
    count += summary.count;
    if (summary.value !== null) {
      cents += Math.round(summary.value * 100);
      priced = true;
    }
  }
  return { count, value: priced ? cents / 100 : null };
}

/**
 * The share of decided leads that were won: CLOSED against CLOSED plus LOST,
 * over all time, since the battlefield does not know when a stage was reached.
 * Null while no lead was won or lost, so no rate is shown for nothing.
 */
export function winRate(summaries: Map<PipelineStage, StageSummary>): number | null {
  const won = summaries.get(PipelineStage.CLOSED)?.count ?? 0;
  const lost = summaries.get(PipelineStage.LOST)?.count ?? 0;
  if (won + lost === 0) return null;
  return won / (won + lost);
}
