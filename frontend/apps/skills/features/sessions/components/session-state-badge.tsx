import { useTranslations } from "next-intl";

import { STATE_TONES } from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";

import { IDLE_AFTER_MS, type SessionState } from "./wall-data";

/**
 * Waiting takes the warning tone every waiting state has in Skills. Idle and
 * ended are quiet, and differ so a silent session is not taken for an ended one.
 */
const QUIET_VARIANTS = {
  waiting: STATE_TONES.waiting.variant,
  idle: "outline",
  ended: "muted",
} as const;

export type SessionStateBadgeProps = {
  state: SessionState;
  /**
   * The reader is the session's own user. Only they can answer a waiting
   * session, so only they read "Waiting for you"; an admin reading a
   * colleague's or an agent's session reads "Waiting for input".
   */
  ownSession?: boolean;
  className?: string;
};

/** A session's state as a badge, with what the state means on hover. */
export function SessionStateBadge({
  state,
  ownSession = false,
  className,
}: SessionStateBadgeProps) {
  const t = useTranslations("sessions.state");
  const label = state === "waiting" && ownSession ? t("waitingForYou") : t(state);
  const minutes = IDLE_AFTER_MS / 60_000;
  if (state === "running") {
    return (
      <Badge
        variant={STATE_TONES.running.variant}
        className={className}
        title={t("runningHint", { minutes })}
      >
        <span aria-hidden className="bg-info size-1.5 animate-pulse rounded-full" />
        {label}
      </Badge>
    );
  }
  return (
    <Badge
      variant={QUIET_VARIANTS[state]}
      className={className}
      title={
        state === "idle"
          ? t("idleHint", { minutes })
          : t(state === "waiting" ? "waitingHint" : "endedHint")
      }
    >
      {label}
    </Badge>
  );
}
