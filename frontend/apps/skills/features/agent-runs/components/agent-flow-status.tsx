"use client";

import { ChevronRight } from "lucide-react";
import { useTranslations } from "next-intl";

import { RelativeTime, STATE_TONES } from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";
import { cn } from "@/lib/utils";

import { FLOW_STEPS, flowStatus, lastChangeAt, type FlowStep } from "../lib/agent-flow-status";
import { canRetry, queueReasonText } from "../lib/agent-run-state";
import { PLAN_RUN_CAP, PLAN_RUN_CAP_WINDOW_HOURS, type AgentWorkResponse } from "../schemas";
import { FLOW_TONE_STATES, failureReasonText } from "./agent-run-data";

type StepPosition = "done" | "current" | "upcoming";

/**
 * Where the ticket's agent work stands, at the top of the ticket page: the
 * steps of the flow with the current one marked, a badge that says whether the
 * agent works, the ticket waits or a person has to act, and one sentence that
 * says why. A reader learns this here instead of reading every section below.
 */
export function AgentFlowStatus({
  work,
  readAt,
  now,
}: {
  work: AgentWorkResponse;
  /** When the work was read; the decision wait and the plan run cap count from it. */
  readAt: number;
  /** The page's clock, for the age of the last change. */
  now: number;
}) {
  const t = useTranslations("agentRuns");
  const tQueue = useTranslations("agentRuns.queue");
  const status = flowStatus(work, readAt);
  const tone = STATE_TONES[FLOW_TONE_STATES[status.tone]];
  const current = FLOW_STEPS.indexOf(status.step);
  const lastChange = lastChangeAt(work);
  const position = (index: number): StepPosition => {
    // A merged ticket finished every step, the last one included.
    if (status.tone === "done" || index < current) return "done";
    return index === current ? "current" : "upcoming";
  };
  const dot: Record<StepPosition, string> = {
    done: STATE_TONES.done.dot,
    current: tone.dot,
    upcoming: STATE_TONES.pending.dot,
  };
  const stopped = status.tone === "stopped" && status.run !== null;

  return (
    <section
      className="flex flex-col gap-3 rounded-md border p-4"
      aria-labelledby="agent-flow-title"
    >
      <div className="flex flex-wrap items-center gap-2">
        <h2 id="agent-flow-title">{t("flow.title")}</h2>
        <Badge variant={tone.variant}>{t(`flow.tone.${status.tone}`)}</Badge>
        {lastChange !== null && (
          <span className="text-muted-foreground ml-auto text-xs">
            {t("flow.lastChange")} <RelativeTime value={lastChange} now={now} />
          </span>
        )}
      </div>
      <ol aria-label={t("flow.stepsLabel")} className="flex flex-wrap items-center gap-x-2 gap-y-1">
        {FLOW_STEPS.map((step: FlowStep, index: number) => {
          const at = position(index);
          return (
            <li
              key={step}
              aria-current={at === "current" ? "step" : undefined}
              className={cn(
                "flex items-center gap-1.5 text-xs",
                at === "current" ? "text-foreground font-medium" : "text-muted-foreground"
              )}
            >
              {/* The chevron sits inside the item, because a list holds only items. */}
              {index > 0 && (
                <ChevronRight className="text-muted-foreground/50 size-3" aria-hidden />
              )}
              <span aria-hidden className={cn("size-2 rounded-full", dot[at])} />
              {t(`flow.steps.${step}`)}
              <span className="sr-only"> ({t(`flow.stepState.${at}`)})</span>
            </li>
          );
        })}
      </ol>
      <p className="text-sm">
        {t(`flow.reason.${status.reason}`, {
          // A select needs a value; "other" reads as a fix run, which no
          // sentence without a run uses.
          kind: status.run?.kind ?? "other",
          version: status.version ?? 0,
          number: work.pullRequest?.number ?? 0,
          max: work.pullRequest?.maxFixRuns ?? 0,
          cap: PLAN_RUN_CAP,
          hours: PLAN_RUN_CAP_WINDOW_HOURS,
        })}
      </p>
      {status.reason === "queued" && work.queue && (
        <p className="text-muted-foreground text-xs">{queueReasonText(tQueue, work.queue)}</p>
      )}
      {stopped && status.run?.failureReason && (
        <p className="text-xs break-words whitespace-pre-wrap" title={status.run.failureReason}>
          <span className="text-muted-foreground font-medium">{t("history.reason")} </span>
          {failureReasonText(t, status.run.failureReason)}
        </p>
      )}
      {stopped && canRetry(work) && (
        <p className="text-muted-foreground text-xs">{t("flow.retryHint")}</p>
      )}
    </section>
  );
}
