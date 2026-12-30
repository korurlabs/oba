"use client";

import Link from "next/link";
import { ExternalLink } from "lucide-react";
import { useTranslations } from "next-intl";

import { RelativeTime, UserLink } from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { ConfirmDialog } from "@/components/ui/confirm-dialog";
import { duration } from "@/features/sessions/components/session-data";
import { dateTimeText } from "@/lib/format-time";

import { useCancelAgentRun, useRetryAgentRun } from "../hooks/use-agent-runs";
import { planVersionAnchor, runPlanVersion, runSpan } from "../lib/agent-flow-status";
import {
  isOpenRun,
  queueReasonText,
  runSessionLink,
  runsNewestFirst,
} from "../lib/agent-run-state";
import {
  AgentRunState,
  type AgentPlanResponse,
  type AgentRunQueueResponse,
  type AgentRunResponse,
} from "../schemas";
import { AgentRunError } from "./agent-run-error";
import { RUN_STATE_VARIANTS, failureReasonText, runStateLabel } from "./agent-run-data";
import { WaitingInputBadge } from "./waiting-input-badge";

export type AgentRunHistoryProps = {
  boardId: string;
  ticketId: string;
  runs: readonly AgentRunResponse[];
  /** The ticket's plan versions, so a build or fix run names the version it works from. */
  plans: readonly AgentPlanResponse[];
  /** Retry fits the newest run: no run is open and it ended without success. */
  canRetry: boolean;
  /** Why the ticket's QUEUED run has not started; null without one. */
  queue?: AgentRunQueueResponse | null;
  /** The page's clock, for ages and the time a running run has taken so far. */
  now: number;
};

/**
 * Every agent run of the ticket, newest first, with Cancel on an open run and
 * Retry on the newest ended one. The server decides who may; its refusal
 * shows below the list. A failure reason and its detail are the agent's or
 * the server's text and render as text.
 */
export function AgentRunHistory({
  boardId,
  ticketId,
  runs,
  plans,
  canRetry,
  queue,
  now,
}: AgentRunHistoryProps) {
  const t = useTranslations("agentRuns");
  const cancel = useCancelAgentRun(boardId, ticketId);
  const retry = useRetryAgentRun(boardId, ticketId);
  const ordered = runsNewestFirst(runs);

  return (
    <section className="flex flex-col gap-2" aria-labelledby="agent-runs-title">
      <h2 id="agent-runs-title">{t("history.title")}</h2>
      {ordered.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("history.empty")}</p>
      ) : (
        <ul className="divide-y rounded-md border">
          {ordered.map((run: AgentRunResponse, index: number) => (
            <AgentRunRow
              key={run.id}
              run={run}
              plan={runPlanVersion(run, plans)}
              now={now}
              onCancel={isOpenRun(run) ? () => cancel.mutateAsync(run.id) : undefined}
              isCancelling={cancel.isPending && cancel.variables === run.id}
              onRetry={canRetry && index === 0 ? () => retry.mutate() : undefined}
              isRetrying={retry.isPending}
              queue={run.state === AgentRunState.QUEUED ? queue : null}
            />
          ))}
        </ul>
      )}
      {cancel.isError && <AgentRunError error={cancel.error} title={t("history.cancelFailed")} />}
      {retry.isError && <AgentRunError error={retry.error} title={t("history.retryFailed")} />}
    </section>
  );
}

function AgentRunRow({
  run,
  plan,
  now,
  onCancel,
  isCancelling,
  onRetry,
  isRetrying,
  queue,
}: {
  run: AgentRunResponse;
  /** The plan version the run works from; undefined for a plan run or a version not on the page. */
  plan: AgentPlanResponse | undefined;
  now: number;
  /** Cancels the run; a refusal keeps the confirmation open with the reason. */
  onCancel?: () => Promise<unknown>;
  isCancelling: boolean;
  onRetry?: () => void;
  isRetrying: boolean;
  queue?: AgentRunQueueResponse | null;
}) {
  const t = useTranslations("agentRuns.history");
  const tRuns = useTranslations("agentRuns");
  const tQueue = useTranslations("agentRuns.queue");
  const tTime = useTranslations("time");
  const tSessions = useTranslations("sessions");
  const session = runSessionLink(run);
  const span = runSpan(run, now);
  const spanText = span === null ? null : duration(tSessions, span.from, span.to);
  const moments: ["queued" | "started" | "finished", string | null | undefined][] = [
    ["queued", run.createdAt],
    ["started", run.startedAt],
    ["finished", run.finishedAt],
  ];

  return (
    <li className="flex flex-col gap-1.5 px-3 py-2">
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-sm font-medium">{tRuns(`kind.${run.kind}`)}</span>
        <Badge variant={RUN_STATE_VARIANTS[run.state]}>{runStateLabel(tRuns, run)}</Badge>
        {run.waiting && <WaitingInputBadge />}
        <UserLink
          userId={run.agentUserId}
          name={run.agentName}
          agent
          className="text-muted-foreground text-xs"
        />
        {session !== null &&
          (session.inSkills ? (
            <Link href={session.href} className="text-primary text-xs font-medium hover:underline">
              {tRuns("openSession")}
            </Link>
          ) : (
            <a
              href={session.href}
              target="_blank"
              rel="noopener noreferrer"
              className="text-primary inline-flex items-center gap-1 text-xs font-medium hover:underline"
            >
              {tRuns("openSession")}
              <ExternalLink className="size-3" aria-hidden />
            </a>
          ))}
        <span className="ml-auto flex gap-2">
          {onRetry && (
            <Button
              type="button"
              size="xs"
              variant="outline"
              onClick={onRetry}
              disabled={isRetrying}
            >
              {t("retry")}
            </Button>
          )}
          {/* One click would stop an agent mid-run, so Cancel asks first. */}
          {onCancel && (
            <ConfirmDialog
              trigger={
                <Button type="button" size="xs" variant="outline" disabled={isCancelling}>
                  {t("cancel")}
                </Button>
              }
              title={t("cancelTitle", {
                kind: run.kind,
                agent: run.agentName?.trim() || tRuns("agentUnknown"),
              })}
              description={t("cancelDescription")}
              confirmLabel={t("cancel")}
              cancelLabel={t("keepRunning")}
              destructive
              onConfirm={onCancel}
            />
          )}
        </span>
      </div>
      <p className="text-muted-foreground flex flex-wrap gap-x-3 text-xs">
        {moments
          .filter(
            (entry): entry is ["queued" | "started" | "finished", string] =>
              typeof entry[1] === "string"
          )
          .map(([key, value]) => (
            <span key={key}>
              {t(key)} <RelativeTime value={value} now={now} />
            </span>
          ))}
        {span !== null && spanText !== null && (
          <span>{t(span.running ? "runningFor" : "took", { duration: spanText })}</span>
        )}
        {/* A deadline lies ahead, so it reads as a moment, not as an age. */}
        {run.state === AgentRunState.RUNNING && run.deadlineAt && (
          <span>{t("deadline", { time: dateTimeText(tTime, run.deadlineAt) })}</span>
        )}
      </p>
      <p className="text-muted-foreground flex flex-wrap gap-x-3 text-xs">
        {plan !== undefined && (
          <span>
            {t.rich("fromPlan", {
              version: plan.versionNumber,
              link: (chunks) => (
                <a
                  href={`#${planVersionAnchor(plan.versionNumber)}`}
                  className="text-primary font-medium hover:underline"
                >
                  {chunks}
                </a>
              ),
            })}
          </span>
        )}
        {run.workflowPath !== null && (
          <span className="break-all">
            {t.rich("workflow", {
              path: run.workflowPath,
              code: (chunks) => <code className="font-mono">{chunks}</code>,
            })}
          </span>
        )}
        {/* A release page is one repository's, and the run names no repository, so the number stays plain text. */}
        <span>
          {run.releaseNumber !== null
            ? t("release", { number: String(run.releaseNumber) })
            : t("releaseNotReported")}
        </span>
      </p>
      {run.failureReason && (
        <p className="text-xs break-words whitespace-pre-wrap" title={run.failureReason}>
          <span className="text-muted-foreground font-medium">{t("reason")} </span>
          {failureReasonText(tRuns, run.failureReason)}
        </p>
      )}
      {/* The agent's session wrote it, so it stays text: never HTML or markdown. */}
      {run.failureDetail && (
        <div className="flex flex-col gap-0.5 text-xs">
          <span className="text-muted-foreground font-medium">{t("detail")}</span>
          <p className="break-words whitespace-pre-wrap">{run.failureDetail}</p>
        </div>
      )}
      {queue && <p className="text-muted-foreground text-xs">{queueReasonText(tQueue, queue)}</p>}
    </li>
  );
}
