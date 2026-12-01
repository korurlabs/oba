"use client";

import { useFormatter, useTranslations } from "next-intl";
import { ExternalLink, Loader2 } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { useCancelAgentRun, useRetryAgentRun } from "../hooks/use-agent-work";
import { isOpenRun, runsNewestFirst } from "../lib/agent-work-state";
import { AgentRunState, type AgentRunResponse } from "../schemas";
import { AgentWorkError } from "./agent-work-error";

const STATE_BADGE_VARIANT: Record<AgentRunState, "default" | "secondary" | "destructive" | "outline"> = {
  QUEUED: "outline",
  RUNNING: "default",
  SUCCEEDED: "secondary",
  FAILED: "destructive",
  TIMED_OUT: "destructive",
  CANCELLED: "outline",
};

interface AgentRunHistoryProps {
  boardId: string;
  ticketId: string;
  runs: AgentRunResponse[];
  /** The reader is a person with the board role MEMBER or higher. */
  canControl: boolean;
  /** Retry fits the newest run: no run is open and it ended without success. */
  canRetry: boolean;
}

/**
 * Every agent run of the ticket, newest first, with Cancel on an open run
 * and Retry on the newest ended one when the reader may control runs. A
 * failure reason is the agent's or the server's text and renders as text.
 */
export function AgentRunHistory({ boardId, ticketId, runs, canControl, canRetry }: AgentRunHistoryProps) {
  const t = useTranslations("agentWork");
  const cancel = useCancelAgentRun(boardId, ticketId);
  const retry = useRetryAgentRun(boardId, ticketId);
  const ordered = runsNewestFirst(runs);

  return (
    <div className="space-y-2">
      <h3 className="text-foreground text-sm font-semibold">{t("runs.title")}</h3>
      {ordered.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("runs.empty")}</p>
      ) : (
        <ul className="divide-border border-border divide-y border">
          {ordered.map((run, index) => (
            <AgentRunRow
              key={run.id}
              run={run}
              onCancel={canControl && isOpenRun(run) ? () => cancel.mutate(run.id) : undefined}
              isCancelling={cancel.isPending && cancel.variables === run.id}
              onRetry={canControl && canRetry && index === 0 ? () => retry.mutate() : undefined}
              isRetrying={retry.isPending}
            />
          ))}
        </ul>
      )}
      {cancel.isError && <AgentWorkError error={cancel.error} action="cancel" title={t("actionFailed")} />}
      {retry.isError && <AgentWorkError error={retry.error} action="retry" title={t("actionFailed")} />}
    </div>
  );
}

function AgentRunRow({
  run,
  onCancel,
  isCancelling,
  onRetry,
  isRetrying,
}: {
  run: AgentRunResponse;
  onCancel?: () => void;
  isCancelling: boolean;
  onRetry?: () => void;
  isRetrying: boolean;
}) {
  const t = useTranslations("agentWork");
  const format = useFormatter();
  const when = (value: string | null) =>
    value ? format.dateTime(new Date(value), { dateStyle: "medium", timeStyle: "short" }) : null;
  const times: [string, string | null][] = [
    [t("runs.created"), when(run.createdAt)],
    [t("runs.started"), when(run.startedAt)],
    [t("runs.finished"), when(run.finishedAt)],
    [t("runs.deadline"), run.state === AgentRunState.RUNNING ? when(run.deadlineAt) : null],
  ];

  return (
    <li className="space-y-1.5 px-3 py-2">
      <div className="flex flex-wrap items-center gap-2">
        <span className="text-foreground text-sm font-medium">{t(`runs.kind.${run.kind}`)}</span>
        <Badge variant={STATE_BADGE_VARIANT[run.state]}>{t(`runs.state.${run.state}`)}</Badge>
        {run.sessionUrl && /^https:\/\//.test(run.sessionUrl) && (
          <a
            href={run.sessionUrl}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary inline-flex items-center gap-1 text-xs font-medium hover:underline"
          >
            {t("runs.session")}
            <ExternalLink className="h-3 w-3" aria-hidden />
          </a>
        )}
        <span className="ml-auto flex gap-2">
          {onRetry && (
            <Button type="button" size="sm" variant="outline" onClick={onRetry} disabled={isRetrying}>
              {isRetrying && <Loader2 className="mr-1 h-3 w-3 animate-spin" aria-hidden />}
              {t("runs.retry")}
            </Button>
          )}
          {onCancel && (
            <Button type="button" size="sm" variant="outline" onClick={onCancel} disabled={isCancelling}>
              {isCancelling && <Loader2 className="mr-1 h-3 w-3 animate-spin" aria-hidden />}
              {t("runs.cancel")}
            </Button>
          )}
        </span>
      </div>
      <p className="text-muted-foreground flex flex-wrap gap-x-3 text-xs">
        {times
          .filter((entry): entry is [string, string] => entry[1] !== null)
          .map(([label, value]) => (
            <span key={label}>
              {label}: {value}
            </span>
          ))}
      </p>
      {run.failureReason && (
        <p className="text-foreground text-xs break-words whitespace-pre-wrap">
          <span className="text-muted-foreground font-medium">{t("runs.failureReason")}: </span>
          {run.failureReason}
        </p>
      )}
    </li>
  );
}
