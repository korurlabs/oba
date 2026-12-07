import { SEVERITY_CHIP_CLASSES } from "@/features/vulnerabilities/lib/vulnerability-severity";
import {
  CIA_LEVELS,
  RISK_RATINGS,
  RiskLevel,
  type CiaLevel,
  type RiskListResponse,
} from "../schemas";

/*
 * The derived values of the risk register, as the server computes them. The
 * server sends every saved risk's level and every asset's criticality; the
 * browser needs these for the live preview in the dialogs and for the heat
 * map, which is built from the list already loaded.
 */

/** The level band of a score from 1 to 25: 1–5 low, 6–10 medium, 11–15 high, 16–25 critical. */
export function riskLevelFromScore(score: number): RiskLevel {
  if (score >= 16) return RiskLevel.CRITICAL;
  if (score >= 11) return RiskLevel.HIGH;
  if (score >= 6) return RiskLevel.MEDIUM;
  return RiskLevel.LOW;
}

/**
 * Criticality of an asset: the median of its confidentiality, integrity and
 * availability, so a level counts only once two of the three reach it.
 */
export function assetCriticality(
  confidentiality: CiaLevel,
  integrity: CiaLevel,
  availability: CiaLevel
): CiaLevel {
  const [, median] = [confidentiality, integrity, availability].sort(
    (a, b) => CIA_LEVELS.indexOf(a) - CIA_LEVELS.indexOf(b)
  );
  return median ?? integrity;
}

/**
 * Chip inks per risk level: the vulnerability severity inks, so "High" has
 * one colour across the product: red for critical and high, amber for
 * medium, green for low. The chip always spells the label, so the colour
 * only ranks it.
 */
export const RISK_LEVEL_CHIP_CLASSES: Record<RiskLevel, string> = {
  [RiskLevel.CRITICAL]: SEVERITY_CHIP_CLASSES.CRITICAL,
  [RiskLevel.HIGH]: SEVERITY_CHIP_CLASSES.HIGH,
  [RiskLevel.MEDIUM]: SEVERITY_CHIP_CLASSES.MEDIUM,
  [RiskLevel.LOW]: SEVERITY_CHIP_CLASSES.LOW,
};

/**
 * Fill of a heat map cell per level, on the same scale as the chips: high
 * and critical are both red, critical the deeper fill, so the two bands stay
 * apart on the map. An empty cell keeps a light tint of its band.
 */
export const RISK_LEVEL_CELL_CLASSES: Record<RiskLevel, { filled: string; empty: string }> = {
  [RiskLevel.CRITICAL]: {
    filled: "bg-red-600/80 text-white",
    empty: "bg-red-600/10 text-red-700/60 dark:text-red-400/60",
  },
  [RiskLevel.HIGH]: {
    filled: "bg-red-500/55 text-white",
    empty: "bg-red-500/5 text-red-700/50 dark:text-red-400/50",
  },
  [RiskLevel.MEDIUM]: {
    filled: "bg-amber-400/80 text-amber-950",
    empty: "bg-amber-400/10 text-amber-700/60 dark:text-amber-400/60",
  },
  [RiskLevel.LOW]: {
    filled: "bg-green-600/70 text-white",
    empty: "bg-green-600/10 text-green-700/60 dark:text-green-400/60",
  },
};

/** One cell of the 5 × 5 heat map. */
export interface HeatMapCell {
  likelihood: number;
  impact: number;
  level: RiskLevel;
  count: number;
}

/** One row of the heat map: the cells of one likelihood, impact 1 first. */
export interface HeatMapRow {
  likelihood: number;
  cells: HeatMapCell[];
}

/**
 * The 5 × 5 heat map of `risks`: one row per likelihood, 5 first, so
 * likelihood reads upward; in each row one cell per impact, 1 first, so
 * impact reads across. Each cell counts the risks rated exactly there; a
 * rating outside 1–5 is not counted.
 */
export function buildRiskHeatMap(
  risks: readonly Pick<RiskListResponse, "likelihood" | "impact">[]
): HeatMapRow[] {
  const counts = new Map<string, number>();
  for (const risk of risks) {
    const cellKey = `${risk.likelihood}x${risk.impact}`;
    counts.set(cellKey, (counts.get(cellKey) ?? 0) + 1);
  }
  return [...RISK_RATINGS].reverse().map((likelihood) => ({
    likelihood,
    cells: RISK_RATINGS.map((impact) => ({
      likelihood,
      impact,
      level: riskLevelFromScore(likelihood * impact),
      count: counts.get(`${likelihood}x${impact}`) ?? 0,
    })),
  }));
}

/**
 * The risks in one heat map cell; with no cell chosen (either rating
 * missing), every risk.
 */
export function filterRisksByCell<T extends Pick<RiskListResponse, "likelihood" | "impact">>(
  risks: readonly T[],
  likelihood: number | null,
  impact: number | null
): T[] {
  if (likelihood === null || impact === null) return [...risks];
  return risks.filter((risk) => risk.likelihood === likelihood && risk.impact === impact);
}
