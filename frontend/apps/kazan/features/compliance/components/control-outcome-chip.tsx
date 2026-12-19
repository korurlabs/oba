"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useTranslations } from "next-intl";
import { cn } from "@/lib/utils";
import { ControlOutcome as ControlOutcomeValue, type ControlOutcome } from "../schemas";

/**
 * A failed control is the one value a reader must not miss, so its chip takes
 * the red outline Kazan gives a bug; every other outcome and status stays a
 * calm neutral chip.
 */
export const FAIL_CHIP_CLASS =
  "border-red-600/40 text-red-700 dark:border-red-400/50 dark:text-red-400";

/** A control's outcome as a read-only chip. */
export function ControlOutcomeChip({
  outcome,
  className,
}: {
  outcome: ControlOutcome;
  className?: string;
}) {
  const t = useTranslations("compliance");
  return (
    <Badge
      variant="outline"
      className={cn(outcome === ControlOutcomeValue.FAIL && FAIL_CHIP_CLASS, className)}
    >
      {t(`outcomes.${outcome}`)}
    </Badge>
  );
}
