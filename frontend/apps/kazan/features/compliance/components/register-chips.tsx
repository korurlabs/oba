"use client";

import { useTranslations } from "next-intl";
import { cn } from "@/lib/utils";
import { RISK_LEVEL_CHIP_CLASSES } from "../lib/risk-register";
import { CiaLevel, RiskLevel, type CiaLevel as CiaLevelValue } from "../schemas";

/** A risk level as a chip coloured by its band: low green up to critical red. */
export function RiskLevelChip({ level, className }: { level: RiskLevel; className?: string }) {
  const t = useTranslations("compliance.risks");
  return (
    <span className={cn("kazan-grid-chip", RISK_LEVEL_CHIP_CLASSES[level], className)}>
      {t(`levels.${level}`)}
    </span>
  );
}

/** The chip ink of a criticality, on the risk scale: high reads as high risk. */
const CRITICALITY_CHIP_CLASSES: Record<CiaLevelValue, string> = {
  [CiaLevel.HIGH]: RISK_LEVEL_CHIP_CLASSES[RiskLevel.HIGH],
  [CiaLevel.MEDIUM]: RISK_LEVEL_CHIP_CLASSES[RiskLevel.MEDIUM],
  [CiaLevel.LOW]: RISK_LEVEL_CHIP_CLASSES[RiskLevel.LOW],
};

/** An asset's derived criticality as a coloured chip. */
export function CriticalityChip({
  criticality,
  className,
}: {
  criticality: CiaLevelValue;
  className?: string;
}) {
  const t = useTranslations("compliance.assets");
  return (
    <span className={cn("kazan-grid-chip", CRITICALITY_CHIP_CLASSES[criticality], className)}>
      {t(`cia.${criticality}`)}
    </span>
  );
}

/**
 * Confidentiality, integrity and availability as three letters with their
 * level, such as "H · H · M", spelled out for screen readers and on hover.
 */
export function CiaTriple({
  confidentiality,
  integrity,
  availability,
}: {
  confidentiality: CiaLevelValue;
  integrity: CiaLevelValue;
  availability: CiaLevelValue;
}) {
  const t = useTranslations("compliance.assets");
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
