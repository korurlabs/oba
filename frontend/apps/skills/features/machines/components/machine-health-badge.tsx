"use client";

import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";

import {
  HEALTH_VARIANTS,
  healthDescription,
  healthLabel,
  type MachineHealth,
} from "./machine-health";

export type MachineHealthBadgeProps = {
  health: MachineHealth;
  /** The machine is an agent's cloud key, whose credential is called a key. */
  cloudKey: boolean;
};

/** The machine's health as a colored badge; its hover text says what it means and what to do. */
export function MachineHealthBadge({ health, cloudKey }: MachineHealthBadgeProps) {
  const t = useTranslations("machines");
  return (
    <Badge variant={HEALTH_VARIANTS[health.kind]} title={healthDescription(t, health, cloudKey)}>
      {healthLabel(t, health, cloudKey)}
    </Badge>
  );
}
