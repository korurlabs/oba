"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useTranslations } from "next-intl";
import { cn } from "@/lib/utils";
import { SCORE_LEVEL_BADGE_CLASSES } from "../lib/score-level";
import type { ComplianceScoreLevel } from "../schemas";

interface ComplianceScoreLevelChipProps {
  level: ComplianceScoreLevel;
  className?: string;
}

/**
 * A risk level as an outline badge, inked in the level's colour.
 * The chip always spells the level name, so the colour only ranks it.
 */
export function ComplianceScoreLevelChip({ level, className }: ComplianceScoreLevelChipProps) {
  const t = useTranslations("compliance");
  return (
    <Badge
      variant="outline"
      className={cn("font-semibold", SCORE_LEVEL_BADGE_CLASSES[level], className)}
    >
      {t(`levels.${level}`)}
    </Badge>
  );
}
