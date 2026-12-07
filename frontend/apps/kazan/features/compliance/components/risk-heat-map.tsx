"use client";

import { useMemo } from "react";
import { useTranslations } from "next-intl";
import { Skeleton } from "@/components/ui/skeleton";
import { cn } from "@/lib/utils";
import { buildRiskHeatMap, RISK_LEVEL_CELL_CLASSES } from "../lib/risk-register";
import { RISK_RATINGS, type RiskListResponse } from "../schemas";

/** The grid of a heat map row: the likelihood label, then one column per impact. */
const ROW_GRID_CLASS = "grid grid-cols-[1.5rem_repeat(5,minmax(0,1fr))] gap-1";

interface RiskHeatMapProps {
  risks: readonly Pick<RiskListResponse, "likelihood" | "impact">[];
  /** The chosen cell, or nulls when none is chosen. */
  likelihood: number | null;
  impact: number | null;
  /** A click on a cell chooses it; a click on the chosen cell clears the choice. */
  onCellChange: (cell: { likelihood: number; impact: number } | null) => void;
}

/**
 * The 5 × 5 heat map of the loaded risks: likelihood up, impact across, each
 * cell coloured by the level of its score and showing how many risks sit
 * there. Computed in the browser from the list; no endpoint. Each cell is a
 * toggle button in a labelled group, so the keyboard reaches every cell
 * with Tab.
 */
export function RiskHeatMap({ risks, likelihood, impact, onCellChange }: RiskHeatMapProps) {
  const t = useTranslations("compliance.risks");
  const rows = useMemo(() => buildRiskHeatMap(risks), [risks]);

  return (
    <figure className="kazan-grid-frame bg-card flex flex-col gap-3 p-4">
      <figcaption className="kazan-grid-heading">{t("heatMap.title")}</figcaption>
      <div className="flex gap-2">
        <div className="text-muted-foreground flex rotate-180 items-center text-xs [writing-mode:vertical-rl]">
          {t("heatMap.likelihood")}
        </div>
        <div className="flex flex-1 flex-col gap-1">
          <div role="group" aria-label={t("heatMap.title")} className="flex flex-col gap-1">
            {rows.map((row) => (
              <div key={row.likelihood} className={ROW_GRID_CLASS}>
                <span
                  aria-hidden
                  className="text-muted-foreground flex items-center justify-center text-xs"
                >
                  {row.likelihood}
                </span>
                {row.cells.map((cell) => {
                  const isSelected = cell.likelihood === likelihood && cell.impact === impact;
                  const tone = RISK_LEVEL_CELL_CLASSES[cell.level];
                  return (
                    <button
                      key={cell.impact}
                      type="button"
                      aria-pressed={isSelected}
                      aria-label={t("heatMap.cell", {
                        likelihood: cell.likelihood,
                        impact: cell.impact,
                        count: cell.count,
                        level: t(`levels.${cell.level}`),
                      })}
                      data-count={cell.count}
                      onClick={() =>
                        onCellChange(
                          isSelected ? null : { likelihood: cell.likelihood, impact: cell.impact }
                        )
                      }
                      className={cn(
                        "flex h-10 items-center justify-center rounded-sm text-sm font-semibold tabular-nums transition-shadow",
                        cell.count > 0 ? tone.filled : tone.empty,
                        isSelected && "ring-foreground ring-2 ring-offset-1"
                      )}
                    >
                      {cell.count > 0 ? cell.count : ""}
                    </button>
                  );
                })}
              </div>
            ))}
          </div>
          <div aria-hidden className={ROW_GRID_CLASS}>
            <span />
            {RISK_RATINGS.map((rating) => (
              <span key={rating} className="text-muted-foreground text-center text-xs">
                {rating}
              </span>
            ))}
          </div>
          <span className="text-muted-foreground text-center text-xs">{t("heatMap.impact")}</span>
        </div>
      </div>
    </figure>
  );
}

/** Holds the heat map's place while the risks load, so the page does not jump. */
export function RiskHeatMapSkeleton() {
  return (
    <div className="kazan-grid-frame bg-card flex flex-col gap-3 p-4" aria-busy="true">
      <Skeleton className="h-4 w-24" />
      <Skeleton className="h-[15rem] w-full" />
    </div>
  );
}
