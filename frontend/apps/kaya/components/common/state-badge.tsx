import { useTranslations } from "next-intl";

import { Badge, type badgeVariants } from "@oba/ui/sky/badge";
import { cn } from "@/lib/utils";
import type { VariantProps } from "class-variance-authority";

type BadgeVariant = NonNullable<VariantProps<typeof badgeVariants>["variant"]>;

/**
 * Every state a badge can show: a session's or a command's progress, and
 * "done" for a whole session whose work is finished.
 */
export type BadgeState = "pending" | "running" | "waiting" | "failed" | "passed" | "done";

type StateTone = {
  variant: BadgeVariant;
  /** Fill of a stepper dot or another small marker in this state. */
  dot: string;
};

/**
 * Color per state; the label is the state's `stateBadge` message. The colors
 * are the semantic tokens, so a state reads the same on the wall, the session
 * view and the timeline: success for passed, info for running, warning for
 * waiting, error for failed, muted for pending.
 */
export const STATE_TONES: Readonly<Record<BadgeState, StateTone>> = {
  pending: { variant: "muted", dot: "bg-muted-foreground/25" },
  running: { variant: "info", dot: "bg-info" },
  waiting: { variant: "warning", dot: "bg-warning" },
  failed: { variant: "error", dot: "bg-error" },
  passed: { variant: "success", dot: "bg-success" },
  done: { variant: "success", dot: "bg-success" },
};

export type StateBadgeProps = {
  state: BadgeState;
  className?: string;
};

/** A session's or a command's state as a colored badge. */
export function StateBadge({ state, className }: StateBadgeProps) {
  const t = useTranslations("stateBadge");
  const tone = STATE_TONES[state];
  return (
    <Badge variant={tone.variant} className={cn("font-medium", className)}>
      {state === "running" && (
        <span aria-hidden className="bg-info size-1.5 animate-pulse rounded-full" />
      )}
      {t(state)}
    </Badge>
  );
}
