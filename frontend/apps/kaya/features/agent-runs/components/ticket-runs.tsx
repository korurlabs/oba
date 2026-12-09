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
import { KayaApiError } from "@/lib/api/errors";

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
import { AgentPlanVersions } from "./agent-plan-versions";
import { AgentRunError } from "./agent-run-error";
import { AgentRunHistory } from "./agent-run-history";
import { CI_BADGES, PULL_REQUEST_STATE_LABELS, kazanTicketUrl } from "./agent-run-data";

/**
 * The refusals of a read that a reload does not change: Kaya does not know the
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
        Not started: an agent makes at most {PLAN_RUN_CAP} plans for a ticket in{" "}
        {PLAN_RUN_CAP_WINDOW_HOURS} hours. Try again later.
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
      <h2 id="agent-start-title">Start a plan run</h2>
      {options.length === 0 ? (
        <p className="text-muted-foreground text-sm">
          No agent assigned to this ticket is one you may start. Only an admin or owner of the
          organization, or the agent&apos;s owner, may start an agent.
        </p>
      ) : (
        <form
          className="flex flex-wrap items-end gap-2"
          onSubmit={(event) => {
            event.preventDefault();
            if (agentUserId !== "") start.mutate({ agentUserId });
          }}
        >
          <label className="flex min-w-56 flex-col gap-1.5 text-sm">
            <span className="font-medium">Agent</span>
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
            Start
          </Button>
        </form>
      )}
      <p className="text-muted-foreground text-xs">
        Only an agent assigned to the ticket starts, on a ticket in TODO; Kaya refuses any other.
      </p>
      {start.isError && <AgentRunError error={start.error} title="The run was not started." />}
    </section>
  );
}

/**
 * The pull request the agent opened, its state and its CI. A review is given
 * on GitHub: the agent's session watches the open pull request itself.
 */
function PullRequestSection({ pullRequest }: { pullRequest: AgentPullRequestResponse }) {
  const t = useTranslations("agentRuns");
  const ci = CI_BADGES[pullRequest.ciState];
  const url = safeHttpsUrl(pullRequest.url);

  return (
    <section className="flex flex-col gap-2" aria-labelledby="agent-pull-request-title">
      <h2 id="agent-pull-request-title">Pull request</h2>
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="font-mono text-xs break-all">
          {pullRequest.repositoryFullName} #{pullRequest.number}
        </span>
        <Badge variant="outline">{PULL_REQUEST_STATE_LABELS[pullRequest.state]}</Badge>
        <Badge variant={ci.variant}>{ci.label}</Badge>
        {url !== null && (
          <a
            href={url}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary inline-flex items-center gap-1 text-xs font-medium hover:underline"
          >
            Open on GitHub
            <ExternalLink className="size-3" aria-hidden />
          </a>
        )}
      </div>
      <p className="text-muted-foreground text-xs">
        Branch <code className="font-mono">{pullRequest.headBranch}</code>.
        {pullRequest.state === "OPEN" &&
          " Review it on GitHub: the agent's session watches the pull request and acts on new review comments and failed checks."}
      </p>
      <p className="text-muted-foreground text-xs">
        {t("fixPushes", { used: pullRequest.fixRunsUsed, max: pullRequest.maxFixRuns })}
      </p>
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
  const title = plansNewestFirst(work.plans).find((plan) => plan.servedTitle)?.servedTitle;
  const kazanUrl = useRuntimeConfig().appUrls.kazan;
  const retryFits = canRetry(work);

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={title ?? "Agent runs of a ticket"}
        back={{ href: "/runs", label: "Runs" }}
        description={
          <p className="text-muted-foreground mt-1 text-sm">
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
        }
      />
      <StartSection
        boardId={boardId}
        ticketId={ticketId}
        block={startBlock(work, readAt)}
        canRetry={retryFits}
        options={work.startableAgents}
      />
      <AgentRunHistory
        boardId={boardId}
        ticketId={ticketId}
        runs={work.runs}
        canRetry={retryFits}
        queue={work.queue}
      />
      <AgentPlanVersions plans={work.plans} />
      {work.pullRequest && <PullRequestSection pullRequest={work.pullRequest} />}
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
  const data = work.data?.data;
  if (work.error !== null && !data) {
    const cannotShow =
      work.error instanceof KayaApiError &&
      work.error.code !== null &&
      CANNOT_SHOW_CODES.has(work.error.code);
    return (
      <div className="flex flex-col gap-4">
        <PageHeading title="Agent runs of a ticket" back={{ href: "/runs", label: "Runs" }} />
        <LoadError
          title={
            cannotShow ? "This ticket's runs cannot be shown" : "Could not load the agent runs"
          }
          message={agentRunErrorText(tErrors, work.error)}
          onRetry={() => void work.refetch()}
        />
      </div>
    );
  }
  if (!data) return <TableLoading label="Loading the agent runs" />;
  return (
    <div className="flex flex-col gap-3">
      {work.error !== null && (
        <p className="text-warning-text text-sm" role="status">
          {t("reloadFailed", { reason: agentRunErrorText(tErrors, work.error) })}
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
