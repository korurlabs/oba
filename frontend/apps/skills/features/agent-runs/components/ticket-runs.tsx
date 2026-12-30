"use client";

import { useState } from "react";
import { ExternalLink } from "lucide-react";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { NativeSelect } from "@oba/ui/sky/field";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { useRuntimeConfig } from "@oba/shared/providers";
import { SkillsApiError } from "@/lib/api/errors";
import { useNow } from "@/lib/use-now";

import { useAgentWork, useStartAgentRun } from "../hooks/use-agent-runs";
import { agentRunErrorText } from "../lib/agent-run-errors";
import {
  canRetry,
  plansNewestFirst,
  safeHttpsUrl,
  startBlock,
  type StartBlock,
} from "../lib/agent-run-state";
import {
  AGENT_RUN_ERROR_CODES,
  PLAN_RUN_CAP,
  PLAN_RUN_CAP_WINDOW_HOURS,
  type AgentPullRequestResponse,
  type AgentRef,
  type AgentWorkResponse,
} from "../schemas";
import { AgentFlowStatus } from "./agent-flow-status";
import { AgentPlanVersions } from "./agent-plan-versions";
import { AgentRunError } from "./agent-run-error";
import { AgentRunHistory } from "./agent-run-history";
import {
  CI_VARIANTS,
  commitUrlOf,
  kazanTicketUrl,
  pullRequestConflict,
  repositoryUrlOf,
} from "./agent-run-data";

/**
 * The refusals of a read that a reload does not change: Skills does not know the
 * ticket on this board, or the reader may not see its agent work.
 */
const CANNOT_SHOW_CODES: ReadonlySet<string> = new Set([
  AGENT_RUN_ERROR_CODES.ticketNotFound,
  AGENT_RUN_ERROR_CODES.notAdminOrAgentOwner,
]);

/**
 * Start per agent, or why no plan run starts. The options are the ticket's
 * assigned agents the server says the reader may start, so a person who owns
 * an agent can start it without seeing the organization's other agents.
 */
function StartSection({
  boardId,
  ticketId,
  block,
  canRetry,
  options,
}: {
  boardId: string;
  ticketId: string;
  block: StartBlock | null;
  /** Retry shows on the newest run, so the approved plan's notice may point to it. */
  canRetry: boolean;
  options: readonly AgentRef[];
}) {
  const t = useTranslations("agentRuns");
  const start = useStartAgentRun(boardId, ticketId);
  const [chosen, setChosen] = useState<string>("");
  const agentUserId = chosen !== "" ? chosen : (options[0]?.id ?? "");

  if (block === "capReached") {
    return (
      <p className="text-warning-text text-sm" role="status">
        {t("start.capReached", { cap: PLAN_RUN_CAP, hours: PLAN_RUN_CAP_WINDOW_HOURS })}
      </p>
    );
  }
  if (block === "planApproved") {
    return (
      <p className="text-muted-foreground text-sm">
        {t(canRetry ? "planApprovedRetry" : "planApproved")}
      </p>
    );
  }
  if (block === "runOpen") return null;

  return (
    <section className="flex flex-col gap-2" aria-labelledby="agent-start-title">
      <h2 id="agent-start-title">{t("start.title")}</h2>
      {options.length === 0 ? (
        <p className="text-muted-foreground text-sm">{t("start.noAgents")}</p>
      ) : (
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(event) => {
            event.preventDefault();
            if (agentUserId !== "") start.mutate({ agentUserId });
          }}
        >
          <label className="flex min-w-56 flex-col gap-1.5 text-sm">
            <span className="font-medium">{t("start.agent")}</span>
            <NativeSelect
              value={agentUserId}
              onChange={(event) => setChosen(event.target.value)}
              disabled={start.isPending}
            >
              {options.map((option: AgentRef) => (
                <option key={option.id} value={option.id}>
                  {option.name}
                </option>
              ))}
            </NativeSelect>
          </label>
          <Button type="submit" size="sm" disabled={start.isPending || agentUserId === ""}>
            {t("start.submit")}
          </Button>
        </form>
      )}
      <p className="text-muted-foreground text-xs">{t("start.note")}</p>
      {start.isError && <AgentRunError error={start.error} title={t("start.failed")} />}
    </section>
  );
}

/**
 * The merge conflict Skills last reported to the agent, by the commit's short
 * SHA, linked to the commit on GitHub when the repository is known; nothing
 * before the first report.
 */
function ConflictNotice({
  pullRequest,
  pullRequestUrl,
}: {
  pullRequest: AgentPullRequestResponse;
  /** The pull request's URL when it is https, else null. */
  pullRequestUrl: string | null;
}) {
  const t = useTranslations("agentRuns");
  const sha = pullRequest.conflictHeadSha;
  if (!sha) return null;
  const atHead = pullRequestConflict(pullRequest) === "head";
  const commitUrl = commitUrlOf(pullRequestUrl, sha);
  // Only a conflict on the head of an open pull request still blocks its merge.
  const urgent = atHead && pullRequest.state === "OPEN";
  return (
    <p className={urgent ? "text-warning-text text-xs" : "text-muted-foreground text-xs"}>
      {t.rich(atHead ? "pullRequest.conflictAtHead" : "pullRequest.conflictEarlier", {
        sha: sha.slice(0, 7),
        commit: (chunks) =>
          commitUrl !== null ? (
            <a
              href={commitUrl}
              target="_blank"
              rel="noopener noreferrer"
              title={sha}
              className="font-mono hover:underline"
            >
              {chunks}
            </a>
          ) : (
            <code className="font-mono" title={sha}>
              {chunks}
            </code>
          ),
      })}
    </p>
  );
}

/**
 * The pull request the agent opened, its state and its CI. A review is given
 * on GitHub: the agent's session watches the open pull request itself.
 */
function PullRequestSection({ pullRequest }: { pullRequest: AgentPullRequestResponse }) {
  const t = useTranslations("agentRuns");
  const url = safeHttpsUrl(pullRequest.url);
  const repositoryUrl = repositoryUrlOf(url);

  return (
    <section className="flex flex-col gap-2" aria-labelledby="agent-pull-request-title">
      <h2 id="agent-pull-request-title">{t("pullRequest.title")}</h2>
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="font-mono text-xs break-all">
          {repositoryUrl !== null ? (
            <a
              href={repositoryUrl}
              target="_blank"
              rel="noopener noreferrer"
              title={t("pullRequest.openRepository")}
              className="hover:underline"
            >
              {pullRequest.repositoryFullName}
            </a>
          ) : (
            pullRequest.repositoryFullName
          )}{" "}
          #{pullRequest.number}
        </span>
        <Badge variant="outline">{t(`pullRequestState.${pullRequest.state}`)}</Badge>
        <Badge variant={CI_VARIANTS[pullRequest.ciState]}>{t(`ci.${pullRequest.ciState}`)}</Badge>
        {url !== null && (
          <a
            href={url}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary inline-flex items-center gap-1 text-xs font-medium hover:underline"
          >
            {t("pullRequest.openOnGitHub")}
            <ExternalLink className="size-3" aria-hidden />
          </a>
        )}
      </div>
      <p className="text-muted-foreground text-xs">
        {t.rich("pullRequest.branch", {
          branch: pullRequest.headBranch,
          code: (chunks) => <code className="font-mono">{chunks}</code>,
        })}
        {pullRequest.state === "OPEN" && ` ${t("pullRequest.reviewOnGitHub")}`}
      </p>
      <p className="text-muted-foreground text-xs">
        {t("fixPushes", { used: pullRequest.fixRunsUsed, max: pullRequest.maxFixRuns })}
      </p>
      <ConflictNotice pullRequest={pullRequest} pullRequestUrl={url} />
    </section>
  );
}

function TicketRunsView({
  boardId,
  ticketId,
  work,
  readAt,
}: {
  boardId: string;
  ticketId: string;
  work: AgentWorkResponse;
  /** When the work was read; the plan run cap counts back from it. */
  readAt: number;
}) {
  const t = useTranslations("agentRuns");
  // The ticket's title as it is now; an older answer without it falls back to
  // the title the newest plan read.
  const title =
    work.ticketTitle ?? plansNewestFirst(work.plans).find((plan) => plan.servedTitle)?.servedTitle;
  const kazanUrl = useRuntimeConfig().appUrls.kazan;
  const retryFits = canRetry(work);
  const now = useNow(60_000);

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={title ?? t("ticket.title")}
        back={{ href: "/runs", label: t("ticket.back") }}
        description={
          <div className="mt-1 flex flex-wrap items-center gap-2">
            <p className="text-muted-foreground text-sm">
              {t.rich("ticketInKazan", {
                ticket: work.ticketKey,
                link: (chunks) => (
                  <a
                    href={kazanTicketUrl(kazanUrl, work.ticketKey)}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="text-primary inline-flex items-center gap-1 font-mono text-xs font-medium hover:underline"
                  >
                    {chunks}
                    <ExternalLink className="size-3" aria-hidden />
                  </a>
                ),
              })}
            </p>
            {work.ticketStatus && (
              <Badge variant="outline" title={t("ticketStatusTitle")}>
                {t(`ticketStatus.${work.ticketStatus}`)}
              </Badge>
            )}
          </div>
        }
      />
      <AgentFlowStatus work={work} readAt={readAt} now={now} />
      <StartSection
        boardId={boardId}
        ticketId={ticketId}
        block={startBlock(work, readAt)}
        canRetry={retryFits}
        options={work.startableAgents}
      />
      {/* The pull request is the latest outcome, so it comes before the runs and plans that led to it. */}
      {work.pullRequest && <PullRequestSection pullRequest={work.pullRequest} />}
      <AgentRunHistory
        boardId={boardId}
        ticketId={ticketId}
        runs={work.runs}
        plans={work.plans}
        canRetry={retryFits}
        queue={work.queue}
        now={now}
      />
      {/* An older answer without the field keeps the review button it always had; the server still decides. */}
      <AgentPlanVersions plans={work.plans} canDecide={work.callerCanDecide !== false} />
    </div>
  );
}

/**
 * The agent runs of one Kazan ticket: Start, the runs with Cancel and Retry,
 * the plan versions with a link to their review in Plans, and the pull
 * request with its CI state. The server decides every action and its refusal
 * shows next to the control.
 */
export function TicketRuns({ boardId, ticketId }: { boardId: string; ticketId: string }) {
  const work = useAgentWork(boardId, ticketId);
  const t = useTranslations("agentRuns");
  const tErrors = useTranslations("agentRuns.errors");
  const tApi = useTranslations("apiErrors");
  const data = work.data?.data;
  if (work.error !== null && !data) {
    const cannotShow =
      work.error instanceof SkillsApiError &&
      work.error.code !== null &&
      CANNOT_SHOW_CODES.has(work.error.code);
    return (
      <div className="flex flex-col gap-4">
        <PageHeading title={t("ticket.title")} back={{ href: "/runs", label: t("ticket.back") }} />
        <LoadError
          title={t(cannotShow ? "ticket.cannotShow" : "ticket.loadFailed")}
          message={agentRunErrorText(tErrors, tApi, work.error)}
          onRetry={() => void work.refetch()}
        />
      </div>
    );
  }
  if (!data) return <TableLoading label={t("ticket.loading")} />;
  return (
    <div className="flex flex-col gap-3">
      {work.error !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("reloadFailed", { reason: agentRunErrorText(tErrors, tApi, work.error) })}
        </p>
      )}
      <TicketRunsView
        boardId={boardId}
        ticketId={ticketId}
        work={data}
        readAt={work.dataUpdatedAt}
      />
    </div>
  );
}
