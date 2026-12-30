import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";

import type { PlanReviewState } from "../schemas";
import { REVIEW_VARIANTS } from "./plan-data";

/**
 * A plan's review state as a badge, with what it means for the reader on
 * hover. "Not reviewed" above all needs the hint: the session that wrote the
 * plan ended before anyone decided, yet a reviewer can still decide it.
 */
export function PlanReviewBadge({ state }: { state: PlanReviewState }) {
  const t = useTranslations("plans");
  return (
    <Badge variant={REVIEW_VARIANTS[state]} title={t(`reviewStateHint.${state}`)}>
      {t(`reviewStateLabel.${state}`)}
    </Badge>
  );
}
