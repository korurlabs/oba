"use client";

import { useFormatter, useTranslations } from "next-intl";
import { cn } from "@oba/ui/lib/utils";
import type { StageSummary } from "../lib/battlefield-overview";
import type { PipelineStage } from "../schemas";

/** A stage's value as a tile and the drawer show it: whole euros, or "No value" when nothing is priced. */
export function useStageValueText(): (value: number | null) => string {
  const t = useTranslations("relations");
  const format = useFormatter();
  return (value: number | null) =>
    value === null
      ? t("battlefield.noValue")
      : format.number(value, { style: "currency", currency: "EUR", maximumFractionDigits: 0 });
}

interface BattlefieldStageTileProps {
  summary: StageSummary;
  /**
   * An open stage's share of the open pipeline's value, from 0 to 1, drawn as
   * a bar. Undefined for an outcome stage, which is not part of the pipeline.
   */
  share?: number;
  /** The win rate shown on the won tile; null hides it. */
  winRate?: number | null;
  onOpen: (stage: PipelineStage) => void;
}

/**
 * A stage at a glance: its count and expected value, and for an open stage its
 * share of the pipeline and how many of its leads went quiet or have no owner.
 * A tile is a button that opens the stage's drawer,
 * named in full for a screen reader. A stage without relations keeps its tile,
 * muted, so the pipeline always shows every stage in the same place.
 */
export function BattlefieldStageTile({
  summary,
  share,
  winRate,
  onOpen,
}: BattlefieldStageTileProps) {
  const t = useTranslations("relations");
  const format = useFormatter();
  const valueText = useStageValueText();
  const isOpenStage = share !== undefined;
  const stageName = t(`stages.${summary.stage}`);
  const countText = isOpenStage
    ? t("battlefield.leadCount", { count: summary.count })
    : t("battlefield.columnCount", { count: summary.count });
  const value = valueText(summary.value);
  const rateText =
    winRate === null || winRate === undefined
      ? null
      : t("battlefield.winRate", { rate: format.number(winRate, { style: "percent" }) });
  // Only an open stage has leads that need a push; a zero says nothing, so it is left out.
  const signalTexts = isOpenStage
    ? [
        summary.quiet > 0 ? t("battlefield.quietCount", { count: summary.quiet }) : null,
        summary.unowned > 0 ? t("battlefield.unownedCount", { count: summary.unowned }) : null,
      ].filter((text) => text !== null)
    : [];

  return (
    <button
      type="button"
      aria-haspopup="dialog"
      aria-label={[
        rateText === null
          ? t("battlefield.tileLabel", { stage: stageName, count: countText, value })
          : t("battlefield.tileLabelWithRate", {
              stage: stageName,
              count: countText,
              value,
              rate: rateText,
            }),
        ...signalTexts,
      ].join(", ")}
      onClick={() => onOpen(summary.stage)}
      className={cn(
        "bg-card focus-visible:ring-ring flex min-w-0 flex-col rounded-xl border text-left shadow-xs transition-shadow hover:shadow-md focus-visible:ring-2 focus-visible:outline-none",
        isOpenStage ? "h-34 gap-1 p-3" : "h-14 justify-center px-3 py-2",
        summary.count === 0 && "text-muted-foreground bg-muted/50 shadow-none"
      )}
    >
      <span className="flex w-full items-baseline justify-between gap-2">
        <span className="truncate text-sm font-medium">{stageName}</span>
        {!isOpenStage && (
          <span className="text-base font-semibold tabular-nums">{summary.count}</span>
        )}
      </span>
      {isOpenStage ? (
        <>
          <span className="text-2xl font-semibold tabular-nums">{summary.count}</span>
          <span className="text-muted-foreground truncate text-xs tabular-nums">{value}</span>
          <span className="text-warning-text h-4 truncate text-xs tabular-nums">
            {signalTexts.join(" · ")}
          </span>
          <span className="bg-muted mt-auto h-1.5 w-full overflow-hidden rounded-full">
            <span
              className="bg-primary block h-full rounded-full"
              style={{ width: `${Math.round(share * 100)}%` }}
            />
          </span>
        </>
      ) : (
        <span className="text-muted-foreground w-full truncate text-xs tabular-nums">
          {rateText === null ? value : `${value} · ${rateText}`}
        </span>
      )}
    </button>
  );
}
