"use client";

import Link from "next/link";
import { ExternalLink } from "lucide-react";
import { useTranslations } from "next-intl";

import { RelativeTime, UserLink } from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";
import { FilterPopover } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { filterLabels, ListPagination } from "@/components/common/list-parts";
import { useAgents } from "@/features/machines/hooks/use-machines";
import { duration } from "@/features/sessions/components/session-data";
import { describeError } from "@/lib/api/error-text";
import { SkillsApiError } from "@/lib/api/errors";
import { useNow } from "@/lib/use-now";
import { useRuntimeConfig } from "@oba/shared/providers";

import {
  useAgentRunFilterParams,
  type AgentRunFilterParams,
} from "../hooks/use-agent-run-filter-params";
import { useAgentRuns } from "../hooks/use-agent-runs";
import { agentRunErrorText } from "../lib/agent-run-errors";
import { runSpan } from "../lib/agent-flow-status";
import { queueReasonText, runSessionLink, safeHttpsUrl } from "../lib/agent-run-state";
import { AGENT_RUN_ERROR_CODES, AgentRunKind, type AgentRunListResponse } from "../schemas";
import {
  CI_VARIANTS,
  RUN_STATE_VARIANTS,
  failureReasonText,
  kazanTicketUrl,
  pullRequestLabel,
  runStateLabel,
  ticketRunsHref,
} from "./agent-run-data";
import {
  NO_RUN_FILTERS,
  agentOptions,
  hasActiveRunFilter,
  runFilterCategories,
  toAgentRunQuery,
} from "./run-list-data";
import { WaitingInputBadge } from "./waiting-input-badge";

/**
 * How long a run took, or has taken so far while it runs; "Not started" for a
 * run that has not started yet.
 */
function DurationCell({ run, now }: { run: AgentRunListResponse; now: number }) {
  const t = useTranslations("agentRuns");
  const tSessions = useTranslations("sessions");
  const span = runSpan(run, now);
  const text = span === null ? null : duration(tSessions, span.from, span.to);
  if (span === null || text === null) {
    return run.startedAt ? null : (
      <span className="text-muted-foreground text-xs">{t("list.notStarted")}</span>
    );
  }
  return span.running ? <>{t("history.runningFor", { duration: text })}</> : <>{text}</>;
}

/** The ticket in Kazan, by its key, as a small icon next to the ticket's runs link. */
function KazanTicketLink({ ticketKey }: { ticketKey: string }) {
  const t = useTranslations("agentRuns");
  const kazanUrl = useRuntimeConfig().appUrls.kazan;
  const label = t("openInKazan", { ticket: ticketKey });
  return (
    <a
      href={kazanTicketUrl(kazanUrl, ticketKey)}
      target="_blank"
      rel="noopener noreferrer"
      title={label}
      aria-label={label}
      className="text-muted-foreground hover:text-primary inline-flex items-center"
    >
      <ExternalLink className="size-3" aria-hidden />
    </a>
  );
}

/** The ticket's runs page; only the key when the ticket's row is gone. */
export function TicketCell({
  run,
}: {
  run: Pick<AgentRunListResponse, "ticketKey" | "ticketId" | "boardId">;
}) {
  const t = useTranslations("agentRuns");
  const label = run.ticketKey ?? run.ticketId?.slice(0, 8) ?? t("ticketRemoved");
  if (!run.boardId || !run.ticketId) {
    return <span className="text-muted-foreground font-mono text-xs">{label}</span>;
  }
  return (
    <Link
      href={ticketRunsHref(run.boardId, run.ticketId)}
      className="font-mono text-xs font-medium hover:underline"
    >
      {label}
    </Link>
  );
}

/**
 * The pull request the run opened, linked to GitHub, with its state and CI
 * verdict. A URL that is not https gets no link, so only the number shows.
 */
function PullRequestCell({ run }: { run: AgentRunListResponse }) {
  const t = useTranslations("agentRuns");
  const url = safeHttpsUrl(run.pullRequestUrl);
  const number = run.pullRequestNumber == null ? null : `#${run.pullRequestNumber}`;
  return (
    <div className="flex flex-wrap items-center gap-1.5">
      {url !== null ? (
        <a
          href={url}
          target="_blank"
          rel="noopener noreferrer"
          className="text-primary inline-flex items-center gap-1 text-xs font-medium hover:underline"
        >
          {pullRequestLabel(url) ?? number ?? t("columns.pullRequest")}
          <ExternalLink className="size-3" aria-hidden />
        </a>
      ) : (
        number !== null && <span className="text-xs font-medium">{number}</span>
      )}
      {run.pullRequestState && (
        <Badge variant="outline">{t(`pullRequestState.${run.pullRequestState}`)}</Badge>
      )}
      {run.pullRequestCiState && (
        <Badge variant={CI_VARIANTS[run.pullRequestCiState]}>
          {t(`ci.${run.pullRequestCiState}`)}
        </Badge>
      )}
    </div>
  );
}

export type RunRowsProps = {
  runs: readonly AgentRunListResponse[];
  now: number;
};

/** The runs as table rows, in the order the API answers: newest first. */
export function RunRows({ runs, now }: RunRowsProps) {
  const t = useTranslations("agentRuns");
  const tQueue = useTranslations("agentRuns.queue");
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>{t("columns.ticket")}</TableHead>
          <TableHead>{t("columns.kind")}</TableHead>
          <TableHead>{t("columns.state")}</TableHead>
          <TableHead>{t("columns.agent")}</TableHead>
          <TableHead>{t("columns.session")}</TableHead>
          <TableHead>{t("columns.pullRequest")}</TableHead>
          <TableHead>{t("columns.created")}</TableHead>
          <TableHead>{t("columns.duration")}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {runs.map((run: AgentRunListResponse) => {
          const session = runSessionLink(run);
          return (
            <TableRow key={run.id} className="align-top">
              <TableCell className="whitespace-nowrap">
                <span className="inline-flex max-w-sm items-center gap-1.5">
                  {run.kind === AgentRunKind.DUTY ? (
                    <span className="text-muted-foreground text-xs">{t("noTicket")}</span>
                  ) : (
                    <TicketCell run={run} />
                  )}
                  {run.ticketKey && <KazanTicketLink ticketKey={run.ticketKey} />}
                  {/* A long title is cut to one line; the whole title shows on hover. */}
                  {run.ticketTitle && (
                    <span
                      className="text-muted-foreground min-w-0 truncate text-xs"
                      title={run.ticketTitle}
                    >
                      {run.ticketTitle}
                    </span>
                  )}
                </span>
              </TableCell>
              <TableCell className="whitespace-nowrap">{t(`kind.${run.kind}`)}</TableCell>
              <TableCell>
                <div className="flex flex-wrap items-center gap-1.5">
                  <Badge variant={RUN_STATE_VARIANTS[run.state]}>{runStateLabel(t, run)}</Badge>
                  {run.waiting && <WaitingInputBadge />}
                </div>
                {run.queue && (
                  <span className="text-muted-foreground block text-xs">
                    {queueReasonText(tQueue, run.queue)}
                  </span>
                )}
                {run.failureReason && (
                  <span
                    className="text-muted-foreground block max-w-xs text-xs break-words"
                    title={run.failureReason}
                  >
                    {failureReasonText(t, run.failureReason)}
                  </span>
                )}
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <UserLink userId={run.agentUserId} name={run.agentName} agent />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                {session !== null && (
                  <Link
                    href={session.href}
                    className="text-primary text-xs font-medium hover:underline"
                  >
                    {t("openSession")}
                  </Link>
                )}
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <PullRequestCell run={run} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <RelativeTime value={run.createdAt} now={now} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <DurationCell run={run} now={now} />
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}

/**
 * Every run of the organization's agents, newest first: plan, build, the
 * fix runs that answer review comments and failed checks, and duty runs. A run whose session
 * waits for a reply says so. An admin or owner sees every run, anyone else the runs of their agents.
 */
export function RunsPage() {
  const t = useTranslations("agentRuns");
  const tErrors = useTranslations("agentRuns.errors");
  const tApi = useTranslations("apiErrors");
  const tList = useTranslations("listParts");
  const [filters, setFilters] = useAgentRunFilterParams();
  const runs = useAgentRuns(toAgentRunQuery(filters));
  const agents = useAgents();
  const now = useNow(60_000);
  const rows = runs.data?.data ?? [];

  const onChange = (change: Partial<AgentRunFilterParams>) =>
    void setFilters({ ...change, page: 1 });
  const agentsError =
    agents.error === null
      ? null
      : t("list.agentsFailed", { reason: describeError(tApi, agents.error) });
  const cannotShow =
    runs.error instanceof SkillsApiError &&
    runs.error.code === AGENT_RUN_ERROR_CODES.notAdminOrAgentOwner;

  return (
    <div className="flex flex-col gap-6">
      <PageHeading title={t("list.title")} description={t("list.description")} />
      <ListToolbar
        filters={
          <FilterPopover
            categories={runFilterCategories(
              t,
              filters,
              onChange,
              agentOptions(t, agents.data?.data ?? [], rows),
              agentsError
            )}
            onClear={() => onChange(NO_RUN_FILTERS)}
            labels={filterLabels(tList)}
          />
        }
      />
      {runs.error !== null && runs.data === undefined ? (
        <LoadError
          title={t(cannotShow ? "list.cannotShow" : "list.loadFailed")}
          message={agentRunErrorText(tErrors, tApi, runs.error)}
          onRetry={() => void runs.refetch()}
        />
      ) : runs.data === undefined ? (
        <TableLoading label={t("list.loading")} />
      ) : (
        <>
          {runs.error !== null && (
            <p className="text-warning-text text-sm" role="status">
              {t("reloadFailed", { reason: agentRunErrorText(tErrors, tApi, runs.error) })}
            </p>
          )}
          {rows.length === 0 ? (
            <ListEmptyState
              filtered={hasActiveRunFilter(filters) || filters.page > 1}
              onClearFilters={() => onChange(NO_RUN_FILTERS)}
              labels={{
                emptyTitle: t("list.emptyTitle"),
                emptyDescription: t("list.emptyDescription"),
                filteredTitle: t("list.filteredTitle"),
                filteredDescription: t("list.filteredDescription"),
                clearFilters: tList("clearFilters"),
              }}
            />
          ) : (
            <RunRows runs={rows} now={now} />
          )}
        </>
      )}
      <ListPagination
        pagination={runs.data?.pagination ?? null}
        noun={t("list.pageNoun")}
        onPageChange={(page: number) => void setFilters({ page })}
      />
    </div>
  );
}
