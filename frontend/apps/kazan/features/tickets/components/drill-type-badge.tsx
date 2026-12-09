"use client";

import { useTranslations } from "next-intl";
import { Badge } from "@/components/ui/badge";
import type { TicketDrillType } from "../schemas";

/**
 * The kind of drill as a labelled outline chip, so the drill register reads
 * at a glance which rows test a procedure, a response or a system's
 * resilience. Neutral ink: the type is information, not a warning.
 */
export function DrillTypeBadge({ drillType }: { drillType: TicketDrillType }) {
  const t = useTranslations("ticket.drill.types");
  return (
    <Badge variant="outline" className="font-medium whitespace-nowrap">
      {t(drillType)}
    </Badge>
  );
}
