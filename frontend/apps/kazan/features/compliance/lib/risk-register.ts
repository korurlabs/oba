import { SEVERITY_CHIP_CLASSES } from "@/features/vulnerabilities/lib/vulnerability-severity";
import { CIA_LEVELS, RISK_RATING_MAX, RISK_RATING_MIN, RiskLevel, type CiaLevel } from "../schemas";

/*
 * The derived values of the risk register, as the server computes them. The
 * server sends every saved risk's level and every asset's criticality; the
 * browser needs these for the live preview in the dialogs.
 */

/** The level band of a score from 1 to 25: 1–5 low, 6–10 medium, 11–15 high, 16–25 critical. */
export function riskLevelFromScore(score: number): RiskLevel {
  if (score >= 16) return RiskLevel.CRITICAL;
  if (score >= 11) return RiskLevel.HIGH;
  if (score >= 6) return RiskLevel.MEDIUM;
  return RiskLevel.LOW;
}

/** The two axes a risk is rated on, each from 1 to 5. */
export type RiskRatingScale = "likelihood" | "impact";

export interface RiskRatingText {
  /** The rating with its name, such as "4 Likely". */
  label: string;
  /** What the rating means, so every risk is rated against the same criteria. */
  definition: string;
}

/**
 * The fixed meaning of a likelihood or impact rating. The organization rates
 * every risk against the same criteria, so ratings stay comparable across
 * risks and over time. A value off the scale has no name and returns null;
 * `t` translates within `compliance.risks`.
 */
export function riskRatingText(
  t: (key: string) => string,
  scale: RiskRatingScale,
  rating: number
): RiskRatingText | null {
  if (!Number.isInteger(rating) || rating < RISK_RATING_MIN || rating > RISK_RATING_MAX) {
    return null;
  }
  return {
    label: `${rating} ${t(`scales.${scale}.${rating}.name`)}`,
    definition: t(`scales.${scale}.${rating}.definition`),
  };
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
