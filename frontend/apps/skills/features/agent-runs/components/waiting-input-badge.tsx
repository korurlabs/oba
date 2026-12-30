"use client";

import { useTranslations } from "next-intl";

import { STATE_TONES } from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";

/**
 * A running run whose session waits for a reply. It waits for whoever drives
 * the agent's session, not for the reader, so it says "Waiting for input"
 * where a session the reader owns says "Waiting for you". The color is the
 * waiting session's, so both read as the same kind of pause.
 */
export function WaitingInputBadge() {
  const t = useTranslations("agentRuns");
  return (
    <Badge
      variant={STATE_TONES.waiting.variant}
      title={t("waitingInputHint")}
      className="font-medium"
    >
      {t("waitingInput")}
    </Badge>
  );
}
