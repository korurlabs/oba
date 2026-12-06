"use client";

import { useQuery } from "@tanstack/react-query";
import { getComplianceScore, getComplianceScoreTrend } from "../api";
import { COMPLIANCE_SCORE_TREND_DAYS } from "../schemas";
import { COMPLIANCE_SCORE_KEYS } from "./query-keys";

export { COMPLIANCE_SCORE_KEYS };

/** The organization's current score; the not-yet-scored shape when it has none. */
export function useComplianceScore() {
  return useQuery({
    queryKey: COMPLIANCE_SCORE_KEYS.current(),
    queryFn: getComplianceScore,
  });
}

/** One point per business day over the last `days` days, oldest first. */
export function useComplianceScoreTrend(days: number = COMPLIANCE_SCORE_TREND_DAYS) {
  return useQuery({
    queryKey: COMPLIANCE_SCORE_KEYS.trend(days),
    queryFn: () => getComplianceScoreTrend(days),
  });
}
