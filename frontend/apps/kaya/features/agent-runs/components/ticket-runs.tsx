"use client";

import { useMemo, useState } from "react";
import { ExternalLink } from "lucide-react";

import { Alert, AlertDescription, AlertTitle } from "@oba/ui/sky/alert";
import { Badge } from "@oba/ui/sky/badge";
import { Button } from "@oba/ui/sky/button";
import { NativeSelect } from "@oba/ui/sky/field";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { useAgents } from "@/features/machines/hooks/use-machines";
import type { MachineAgent } from "@/features/machines/schemas";
import { KayaApiError } from "@/lib/api/errors";

import { useAgentWork, useRetryAgentRun, useStartAgentRun } from "../hooks/use-agent-runs";
import { agentRunErrorText } from "../lib/agent-run-errors";
import {
  canRetry,
  isHeld,
  plansNewestFirst,
  safeHttpsUrl,
  startBlock,
  type StartBlock,
} from "../lib/agent-run-state";
import {
  AGENT_RUN_ERROR_CODES,
  PLAN_RUN_CAP,
  PLAN_RUN_CAP_WINDOW_HOURS,
  SHORT_SHA_LENGTH,
  type AgentPullRequestResponse,
  type AgentRunResponse,
  type AgentWorkResponse,
} from "../schemas";
import { AgentPlanVersions } from "./agent-plan-versions";
import { AgentRunError } from "./agent-run-error";
import { AgentRunHistory } from "./agent-run-history";
import { CI_BADGES, PULL_REQUEST_STATE_LABELS, RUN_KIND_LABELS, agentName } from "./agent-run-data";
import { SendReviewDialog } from "./send-review-dialog";

/**
 * The refusals of a read that a reload does not change: Kaya does not know the
 * ticket on this board, or the reader may not see its agent work.
 */
const CANNOT_SHOW_CODES: ReadonlySet<string> = new Set([
  AGENT_RUN_ERROR_CODES.ticketNotFound,
  AGENT_RUN_ERROR_CODES.notAdminOrAgentOwner,
]);

/**
 * The agents Start may offer: the organization's active agents, which Kaya
 * lists to an admin or owner only, and the agents of the ticket's runs.
 */
export function startableAgents(
  agents: readonly MachineAgent[] | undefined,
  runs: readonly AgentRunResponse[],
  names: ReadonlyMap<string, string>
): { id: string; name: string }[] {
  const options = new Map<string, string>();
  for (const agent of agents ?? []) {
    if (agent.status === "ACTIVE") options.set(agent.id, agent.name);
  }
  for (const run of runs) {
    if (!options.has(run.agentUserId)) {
      options.set(run.agentUserId, agentName(run.agentUserId, names));
    }
  }
  return [...options].map(([id, name]: [string, string]) => ({ id, name }));
}

/** Start per agent, or why no plan run starts. */
function StartSection({
  boardId,
  ticketId,
  block,
  options,
}: {
  boardId: string;
  ticketId: string;
  block: StartBlock | null;
  options: { id: string; name: string }[];
}) {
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
        The plan is approved, so no new plan run starts. Use Retry when the build failed.
      </p>
    );
  }
  if (block === "runOpen") return null;

  return (
    <section className="flex flex-col gap-2" aria-labelledby="agent-start-title">
      <h2 id="agent-start-title">Start a plan run</h2>
      {options.length === 0 ? (
        <p className="text-muted-foreground text-sm">
          No agent to offer: Kaya lists the organization&apos;s agents to an admin or owner only.
          Start the agent from the ticket in Kazan instead.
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
              {options.map((option: { id: string; name: string }) => (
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
 * A fix run held because the head changes agent configuration: the held
 * head, the paths, and the release a person gives through Retry.
 */
function HeldRunNotice({
  boardId,
  ticketId,
  pullRequest,
}: {
  boardId: string;
  ticketId: string;
  pullRequest: AgentPullRequestResponse;
}) {
  const release = useRetryAgentRun(boardId, ticketId);
  // The hold names its head; the last reported head stands in, and either may be unknown.
  const heldSha = pullRequest.heldHeadSha ?? pullRequest.headSha;
  const kind = pullRequest.heldRunKind ? RUN_KIND_LABELS[pullRequest.heldRunKind] : "fix";

  return (
    <Alert>
      <AlertTitle>A {kind.toLowerCase()} run waits for a person</AlertTitle>
      <AlertDescription>
        <p>
          {heldSha
            ? `Head ${heldSha.slice(0, SHORT_SHA_LENGTH)} changes agent configuration, so the agent does not continue on its own. Check these paths, then release the run.`
            : "The head changes agent configuration, so the agent does not continue on its own. Check these paths, then release the run."}
        </p>
        <ul
          aria-label="Paths that hold the run"
          className="flex flex-col gap-0.5 font-mono text-xs"
        >
          {pullRequest.heldPaths.map((path: string) => (
            <li key={path} className="break-all">
              {path}
            </li>
          ))}
        </ul>
        <Button
          type="button"
          size="sm"
          variant="outline"
          className="mt-2"
          onClick={() => release.mutate()}
          disabled={release.isPending}
        >
          Release and retry
        </Button>
        {release.isError && (
          <AgentRunError error={release.error} title="The run was not released." />
        )}
      </AlertDescription>
    </Alert>
  );
}

/** The pull request, its CI and fix loop, and "send review". */
function PullRequestSection({
  boardId,
  ticketId,
  work,
  pullRequest,
}: {
  boardId: string;
  ticketId: string;
  work: AgentWorkResponse;
  pullRequest: AgentPullRequestResponse;
}) {
  const [reviewOpen, setReviewOpen] = useState(false);
  const [sent, setSent] = useState<string | null>(null);
  const isOpen = pullRequest.state === "OPEN";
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
        {isOpen && (
          <Button
            type="button"
            size="sm"
            variant="outline"
            className="ml-auto"
            onClick={() => {
              setSent(null);
              setReviewOpen(true);
            }}
          >
            Send review to agent
          </Button>
        )}
      </div>
      <p className="text-muted-foreground text-xs">
        Branch <code className="font-mono">{pullRequest.headBranch}</code>. CI fix rounds:{" "}
        {pullRequest.ciRoundsUsed}. Review fix runs: {pullRequest.fixRunsUsed}.
      </p>
      {pullRequest.fixPending && (
        <p className="text-muted-foreground text-sm">
          Review sent. The agent fixes it when the current run ends.
        </p>
      )}
      {sent !== null && (
        <p className="text-sm" role="status">
          {sent}
        </p>
      )}
      {isOpen && (
        <SendReviewDialog
          open={reviewOpen}
          onOpenChange={setReviewOpen}
          boardId={boardId}
          ticketId={ticketId}
          pullRequest={pullRequest}
          comments={work.reviewComments}
          commentsUnavailable={work.reviewCommentsUnavailable}
          onSent={setSent}
        />
      )}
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
  const agents = useAgents();
  const names = useMemo(
    () =>
      new Map<string, string>(
        (agents.data?.data ?? []).map((agent: MachineAgent) => [agent.id, agent.name])
      ),
    [agents.data]
  );
  const held = isHeld(work);
  const title = plansNewestFirst(work.plans).find((plan) => plan.servedTitle)?.servedTitle;

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={title ?? "Agent runs of a ticket"}
        back={{ href: "/runs", label: "Runs" }}
        description={
          <p className="text-muted-foreground mt-1 text-sm">
            Ticket <code className="font-mono text-xs">{ticketId.slice(0, 8)}</code> on board{" "}
            <code className="font-mono text-xs">{boardId.slice(0, 8)}</code>
          </p>
        }
      />
      <StartSection
        boardId={boardId}
        ticketId={ticketId}
        block={startBlock(work, readAt)}
        options={startableAgents(agents.data?.data ?? undefined, work.runs, names)}
      />
      {work.pullRequest && held && (
        <HeldRunNotice boardId={boardId} ticketId={ticketId} pullRequest={work.pullRequest} />
      )}
      <AgentRunHistory
        boardId={boardId}
        ticketId={ticketId}
        runs={work.runs}
        canRetry={canRetry(work) && !held}
        agentNames={names}
      />
      <AgentPlanVersions plans={work.plans} />
      {work.pullRequest && (
        <PullRequestSection
          boardId={boardId}
          ticketId={ticketId}
          work={work}
          pullRequest={work.pullRequest}
        />
      )}
    </div>
  );
}

/**
 * The agent runs of one Kazan ticket: Start, the runs with Cancel and Retry,
 * a held fix run and its release, the plan versions with a link to their
 * review in Plans, and the pull request with "send review". The server
 * decides every action and its refusal shows next to the control.
 */
export function TicketRuns({ boardId, ticketId }: { boardId: string; ticketId: string }) {
  const work = useAgentWork(boardId, ticketId);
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
          message={agentRunErrorText(work.error)}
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
          The latest reload failed, showing the previous data: {agentRunErrorText(work.error)}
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
