"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useTranslations } from "next-intl";
import { cn } from "@/lib/utils";
import { REQUIREMENT_STATUS_CHIP_CLASSES } from "../lib/readiness";
import type { ComplianceRequirementStatus } from "../schemas";

/** A requirement's derived status as a read-only chip. */
export function RequirementStatusChip({
  status,
  className,
}: {
  status: ComplianceRequirementStatus;
  className?: string;
}) {
  const t = useTranslations("compliance.soa");
  return (
    <Badge variant="outline" className={cn(REQUIREMENT_STATUS_CHIP_CLASSES[status], className)}>
      {t(`statuses.${status}`)}
    </Badge>
  );
}
