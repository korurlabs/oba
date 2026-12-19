"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useTranslations } from "next-intl";
import { cn } from "@/lib/utils";
import { NO_VALUE } from "../lib/display";
import { RISK_LEVEL_CHIP_CLASSES } from "../lib/risk-register";
import { CiaLevel, RiskLevel, type CiaLevel as CiaLevelValue } from "../schemas";

/** A risk level as a chip coloured by its band: low green up to critical red. */
export function RiskLevelChip({ level, className }: { level: RiskLevel; className?: string }) {
  const t = useTranslations("compliance.risks");
  return (
    <Badge variant="outline" className={cn(RISK_LEVEL_CHIP_CLASSES[level], className)}>
      {t(`levels.${level}`)}
    </Badge>
  );
}

/**
 * A risk's next review day, with the overdue chip when the server reports the
 * review overdue: such a risk has gone unassessed past its planned interval.
 */
export function NextReviewValue({
  overdue,
  formatted,
}: {
  /** The server's verdict, so the chip and the overdue filter always agree. */
  overdue: boolean;
  /** The day as the caller shows it, in the reader's locale. */
  formatted: string | null;
}) {
  const t = useTranslations("compliance.risks.review");
  return (
    <span className="flex flex-wrap items-center gap-2">
      <span className="text-sm whitespace-nowrap">{formatted ?? NO_VALUE}</span>
      {overdue && (
        <Badge variant="outline" className={RISK_LEVEL_CHIP_CLASSES[RiskLevel.HIGH]}>
          {t("overdue")}
        </Badge>
      )}
    </span>
  );
}

/** The chip ink of a criticality, on the risk scale: high reads as high risk. */
const CRITICALITY_CHIP_CLASSES: Record<CiaLevelValue, string> = {
  [CiaLevel.HIGH]: RISK_LEVEL_CHIP_CLASSES[RiskLevel.HIGH],
  [CiaLevel.MEDIUM]: RISK_LEVEL_CHIP_CLASSES[RiskLevel.MEDIUM],
  [CiaLevel.LOW]: RISK_LEVEL_CHIP_CLASSES[RiskLevel.LOW],
};

/** An asset's derived criticality as a coloured chip, or the dash while a level is unset. */
export function CriticalityChip({
  criticality,
  className,
}: {
  criticality: CiaLevelValue | null | undefined;
  className?: string;
}) {
  const t = useTranslations("compliance.assets");
  if (!criticality) return <span className="text-muted-foreground">{NO_VALUE}</span>;
  return (
    <Badge variant="outline" className={cn(CRITICALITY_CHIP_CLASSES[criticality], className)}>
      {t(`cia.${criticality}`)}
    </Badge>
  );
}

/**
 * Confidentiality, integrity and availability as three letters with their
 * level, such as "H · H · M", spelled out for screen readers and on hover;
 * the dash while a level is unset, as on a discovered find not yet reviewed.
 */
export function CiaTriple({
  confidentiality,
  integrity,
  availability,
}: {
  confidentiality: CiaLevelValue | null;
  integrity: CiaLevelValue | null;
  availability: CiaLevelValue | null;
}) {
  const t = useTranslations("compliance.assets");
  if (!confidentiality || !integrity || !availability) {
    return <span className="text-muted-foreground">{NO_VALUE}</span>;
  }
  const label = t("ciaLabel", {
    confidentiality: t(`cia.${confidentiality}`),
    integrity: t(`cia.${integrity}`),
    availability: t(`cia.${availability}`),
  });
  return (
    <span title={label} aria-label={label} className="font-mono text-xs whitespace-nowrap">
      {[confidentiality, integrity, availability]
        .map((level) => t(`ciaShort.${level}`))
        .join(" · ")}
    </span>
  );
}
