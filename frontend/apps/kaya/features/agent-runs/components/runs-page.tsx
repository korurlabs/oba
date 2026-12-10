"use client";

import Link from "next/link";
import { ExternalLink } from "lucide-react";
import { useTranslations } from "next-intl";

import { StateBadge } from "@/components/common";
import { Badge } from "@oba/ui/sky/badge";
import { FilterPopover } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import { filterLabels, ListPagination } from "@/components/common/list-parts";
import { useAgents } from "@/features/machines/hooks/use-machines";
import { describeError } from "@/lib/api/error-text";
import { KayaApiError } from "@/lib/api/errors";
import { ageText, dateTimeText } from "@/lib/format-time";
import { useNow } from "@/lib/use-now";

import {
  useAgentRunFilterParams,
  type AgentRunFilterParams,
} from "../hooks/use-agent-run-filter-params";
import { useAgentRuns } from "../hooks/use-agent-runs";
import { agentRunErrorText } from "../lib/agent-run-errors";
import { queueReasonText, runSessionLink, safeHttpsUrl } from "../lib/agent-run-state";
import { AGENT_RUN_ERROR_CODES, type AgentRunListResponse } from "../schemas";
import { RUN_STATE_VARIANTS, runAgentName, ticketRunsHref } from "./agent-run-data";
import {
  NO_RUN_FILTERS,
  agentOptions,
  hasActiveRunFilter,
  runFilterCategories,
  toAgentRunQuery,
} from "./run-list-data";

function TimeCell({ at, now }: { at: string | null | undefined; now: number }) {
  const tTime = useTranslations("time");
  if (!at) return null;
  return (
    <time dateTime={at} title={dateTimeText(tTime, at)}>
      {ageText(tTime, at, now)}
    </time>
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
          <TableHead>{t("columns.started")}</TableHead>
          <TableHead>{t("columns.finished")}</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {runs.map((run: AgentRunListResponse) => {
          const session = runSessionLink(run);
          const pullRequest = safeHttpsUrl(run.pullRequestUrl);
          return (
            <TableRow key={run.id} className="align-top">
              <TableCell className="whitespace-nowrap">
                <TicketCell run={run} />
              </TableCell>
              <TableCell className="whitespace-nowrap">{t(`kind.${run.kind}`)}</TableCell>
              <TableCell>
                <div className="flex flex-wrap items-center gap-1.5">
                  <Badge variant={RUN_STATE_VARIANTS[run.state]}>{t(`state.${run.state}`)}</Badge>
                  {run.waiting && <StateBadge state="waiting" />}
                </div>
                {run.queue && (
                  <span className="text-muted-foreground block text-xs">
                    {queueReasonText(tQueue, run.queue)}
                  </span>
                )}
              </TableCell>
              <TableCell className="whitespace-nowrap">{runAgentName(t, run)}</TableCell>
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
                {pullRequest !== null && (
                  <a
                    href={pullRequest}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="text-primary inline-flex items-center gap-1 text-xs font-medium hover:underline"
                  >
                    #{pullRequest.split("/").pop()}
                    <ExternalLink className="size-3" aria-hidden />
                  </a>
                )}
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <TimeCell at={run.createdAt} now={now} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <TimeCell at={run.startedAt} now={now} />
              </TableCell>
              <TableCell className="whitespace-nowrap">
                <TimeCell at={run.finishedAt} now={now} />
              </TableCell>
            </TableRow>
          );
        })}
      </TableBody>
    </Table>
  );
}

/**
 * Every plan and build run of the organization's agents, newest first.
 * A run whose session waits for a person shows the badge a waiting session
 * shows. An admin or owner sees every run, anyone else the runs of their agents.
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
    runs.error instanceof KayaApiError &&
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
