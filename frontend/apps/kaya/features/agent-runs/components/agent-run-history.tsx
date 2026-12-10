"use client";

import Link from "next/link";
import { ExternalLink } from "lucide-react";
import { useTranslations } from "next-intl";

import { StateBadge } from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { dateTimeText } from "@/lib/format-time";

import { useCancelAgentRun, useRetryAgentRun } from "../hooks/use-agent-runs";
import {
  isOpenRun,
  queueReasonText,
  runSessionLink,
  runsNewestFirst,
} from "../lib/agent-run-state";
import { AgentRunState, type AgentRunQueueResponse, type AgentRunResponse } from "../schemas";
import { AgentRunError } from "./agent-run-error";
import { RUN_STATE_VARIANTS, runAgentName } from "./agent-run-data";

export type AgentRunHistoryProps = {
  boardId: string;
  ticketId: string;
  runs: readonly AgentRunResponse[];
  /** Retry fits the newest run: no run is open and it ended without success. */
  canRetry: boolean;
  /** Why the ticket's QUEUED run has not started; null without one. */
  queue?: AgentRunQueueResponse | null;
};

/**
 * Every agent run of the ticket, newest first, with Cancel on an open run and
 * Retry on the newest ended one. The server decides who may; its refusal
 * shows below the list. A failure reason is the agent's or the server's text
 * and renders as text.
 */
export function AgentRunHistory({
  boardId,
  ticketId,
  runs,
  canRetry,
  queue,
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
              agent={runAgentName(t, run)}
              onCancel={isOpenRun(run) ? () => cancel.mutate(run.id) : undefined}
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
  agent,
  onCancel,
  isCancelling,
  onRetry,
  isRetrying,
  queue,
}: {
  run: AgentRunResponse;
  agent: string;
  onCancel?: () => void;
  isCancelling: boolean;
  onRetry?: () => void;
  isRetrying: boolean;
  queue?: AgentRunQueueResponse | null;
}) {
  const t = useTranslations("agentRuns.history");
  const tRuns = useTranslations("agentRuns");
  const tQueue = useTranslations("agentRuns.queue");
  const tTime = useTranslations("time");
  const session = runSessionLink(run);
  const times: [string, string | null | undefined][] = [
    ["created", run.createdAt],
    ["started", run.startedAt],
    ["finished", run.finishedAt],
    ["deadline", run.state === AgentRunState.RUNNING ? run.deadlineAt : null],
  ];

  return (
    <li className="flex flex-col gap-1.5 px-3 py-2">
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-sm font-medium">{tRuns(`kind.${run.kind}`)}</span>
        <Badge variant={RUN_STATE_VARIANTS[run.state]}>{tRuns(`state.${run.state}`)}</Badge>
        {run.waiting && <StateBadge state="waiting" />}
        <span className="text-muted-foreground text-xs">{agent}</span>
        {session !== null &&
          (session.inKaya ? (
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
          {onCancel && (
            <Button
              type="button"
              size="xs"
              variant="outline"
              onClick={onCancel}
              disabled={isCancelling}
            >
              {t("cancel")}
            </Button>
          )}
        </span>
      </div>
      <p className="text-muted-foreground flex flex-wrap gap-x-3 text-xs">
        {times
          .filter((entry): entry is [string, string] => typeof entry[1] === "string")
          .map(([key, value]: [string, string]) => (
            <span key={key}>{t(key, { time: dateTimeText(tTime, value) })}</span>
          ))}
      </p>
      <p className="text-muted-foreground flex flex-wrap gap-x-3 text-xs">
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
        <p className="text-xs break-words whitespace-pre-wrap">
          <span className="text-muted-foreground font-medium">{t("reason")} </span>
          {run.failureReason}
        </p>
      )}
      {queue && <p className="text-muted-foreground text-xs">{queueReasonText(tQueue, queue)}</p>}
    </li>
  );
}
