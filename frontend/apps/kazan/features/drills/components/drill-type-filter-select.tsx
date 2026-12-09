"use client";

import { useTranslations } from "next-intl";
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from "@/components/ui/select";
import { TicketDrillTypeSchema, type TicketDrillType } from "@/features/tickets/schemas";

/** The select's value for "every drill type"; drill types are upper-case names, so it cannot collide. */
const ALL = "__all__";

interface DrillTypeFilterSelectProps {
  value: TicketDrillType | null;
  onChange: (drillType: TicketDrillType | null) => void;
}

/** Narrows the drill register to one drill type, or shows every drill. */
export function DrillTypeFilterSelect({ value, onChange }: DrillTypeFilterSelectProps) {
  const t = useTranslations();
  return (
    <Select
      value={value ?? ALL}
      onValueChange={(next) => {
        const parsed = TicketDrillTypeSchema.safeParse(next);
        onChange(parsed.success ? parsed.data : null);
      }}
    >
      <SelectTrigger size="sm" className="w-44" aria-label={t("drills.typeFilter.label")}>
        <SelectValue />
      </SelectTrigger>
      <SelectContent>
        <SelectItem value={ALL}>{t("drills.typeFilter.all")}</SelectItem>
        {TicketDrillTypeSchema.options.map((drillType) => (
          <SelectItem key={drillType} value={drillType}>
            {t(`ticket.drill.types.${drillType}`)}
          </SelectItem>
        ))}
      </SelectContent>
    </Select>
  );
}
