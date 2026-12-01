"use client";

import { useId, useState } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle, ExternalLink, Info, Loader2, Play } from "lucide-react";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PullRequestApprovalPanel } from "@/features/pull-request-approvals/components/pull-request-approval-panel";
import { SHORT_SHA_LENGTH } from "@/features/pull-request-approvals/schemas";
import type { TicketDetailResponse } from "@/features/tickets/schemas";
import { isAgent } from "@/lib/agent-member";
import { cn } from "@/lib/utils";
import {
  useAgentWork,
  useAgentWorkAccess,
  useRetryAgentRun,
  useStartAgentRun,
} from "../hooks/use-agent-work";
import { canRetry, decidablePlan, isHeld, plansNewestFirst, startBlock } from "../lib/agent-work-state";
import {
  AgentPlanDecision,
  PLAN_RUN_CAP,
  PLAN_RUN_CAP_WINDOW_HOURS,
  type AgentPlanResponse,
  type AgentPullRequestResponse,
  type AgentWorkResponse,
} from "../schemas";
import { AgentRunHistory } from "./agent-run-history";
import { AgentWorkError } from "./agent-work-error";
import { PlanDecisionDialog } from "./plan-decision-dialog";
import { PlanVersionView } from "./plan-version-view";
import { SendReviewDialog } from "./send-review-dialog";

/** The ticket fields the panel reads. */
export type AgentWorkTicket = Pick<TicketDetailResponse, "id" | "status" | "assignees">;

type Assignee = NonNullable<TicketDetailResponse["assignees"]>[number];

/** The anchor the agent's ticket comments link to. */
export const AGENT_WORK_ANCHOR = "agent-work";

interface AgentWorkPanelProps {
  boardId: string;
  ticket: AgentWorkTicket;
  className?: string;
}

/**
 * The agent panel of a ticket: its runs, the plan versions with Approve and
 * Reject on the newest PROPOSED one, the pull request with its CI state and
 * human approval, a held fix run, and the controls a person may use. Hidden
 * on a ticket without an agent assignee, which sends no request.
 *
 * The server decides every action; the panel offers a control only where the
 * server would allow it and shows any refusal next to the control.
 */
export function AgentWorkPanel({ boardId, ticket, className }: AgentWorkPanelProps) {
  const t = useTranslations("agentWork");
  const headingId = useId();
  const agents = (ticket.assignees ?? []).filter(isAgent);
  const hasAgent = agents.length > 0;
  const workQuery = useAgentWork(boardId, ticket.id, hasAgent);
  const { canControl } = useAgentWorkAccess(boardId);

  if (!hasAgent) return null;

  let body;
  if (workQuery.isError) {
    body = (
      <div className="space-y-2">
        <AgentWorkError error={workQuery.error} action="load" title={t("loadFailed")} />
        <Button
          type="button"
          size="sm"
          variant="outline"
          onClick={() => void workQuery.refetch()}
          disabled={workQuery.isFetching}
        >
          {t("retryLoad")}
        </Button>
      </div>
    );
  } else if (!workQuery.data) {
    body = (
      <div className="flex items-center gap-2 py-2">
        <Loader2 className="text-muted-foreground h-4 w-4 animate-spin" aria-hidden />
        <span className="text-muted-foreground text-sm">{t("loading")}</span>
      </div>
    );
  } else {
    body = (
      <AgentWorkDetails
        boardId={boardId}
        ticket={ticket}
        agents={agents}
        work={workQuery.data}
        readAt={workQuery.dataUpdatedAt}
        canControl={canControl}
      />
    );
  }

  return (
    <section id={AGENT_WORK_ANCHOR} aria-labelledby={headingId} className={cn("bg-card", className)}>
      <h2 id={headingId} className="text-foreground px-4 pt-3 text-sm font-semibold md:px-6">
        {t("title")}
      </h2>
      <div className="space-y-4 px-4 py-3 md:px-6">{body}</div>
    </section>
  );
}

function AgentWorkDetails({
  boardId,
  ticket,
  agents,
  work,
  readAt,
  canControl,
}: {
  boardId: string;
  ticket: AgentWorkTicket;
  agents: Assignee[];
  work: AgentWorkResponse;
  /** When the work was read; the plan run cap counts back from it. */
  readAt: number;
  canControl: boolean;
}) {
  const t = useTranslations("agentWork");
  const [deciding, setDeciding] = useState<{ plan: AgentPlanResponse; decision: AgentPlanDecision } | null>(null);
  const decidable = work.callerCanDecide ? decidablePlan(work.plans) : undefined;
  const held = isHeld(work);

  return (
    <>
      <StartSection
        boardId={boardId}
        ticketId={ticket.id}
        agents={agents}
        block={startBlock(work, ticket.status, readAt)}
        canControl={canControl}
      />

      {work.pullRequest && held && (
        <HeldRunNotice boardId={boardId} ticketId={ticket.id} pullRequest={work.pullRequest} canControl={canControl} />
      )}

      <AgentRunHistory
        boardId={boardId}
        ticketId={ticket.id}
        runs={work.runs}
        canControl={canControl}
        canRetry={canRetry(work) && !held}
      />

      {work.plans.length > 0 && (
        <div className="space-y-2">
          <h3 className="text-foreground text-sm font-semibold">{t("plans.title")}</h3>
          {plansNewestFirst(work.plans).map((plan) => (
            <PlanVersionView
              key={plan.id}
              plan={plan}
              onDecide={plan.id === decidable?.id ? (decision) => setDeciding({ plan, decision }) : undefined}
            />
          ))}
        </div>
      )}

      {work.pullRequest && (
        <PullRequestSection
          boardId={boardId}
          ticketId={ticket.id}
          work={work}
          pullRequest={work.pullRequest}
          canControl={canControl}
        />
      )}

      <PlanDecisionDialog
        boardId={boardId}
        ticketId={ticket.id}
        plan={deciding?.plan ?? null}
        decision={deciding?.decision ?? AgentPlanDecision.APPROVE}
        onClose={() => setDeciding(null)}
      />
    </>
  );
}

/** Start per startable agent, or why no plan run starts. */
function StartSection({
  boardId,
  ticketId,
  agents,
  block,
  canControl,
}: {
  boardId: string;
  ticketId: string;
  agents: Assignee[];
  block: ReturnType<typeof startBlock>;
  canControl: boolean;
}) {
  const t = useTranslations("agentWork");
  const start = useStartAgentRun(boardId, ticketId);
  // Only a routine agent runs in the cloud loop; an API agent works on its own.
  const startable = agents.filter((agent) => agent.agentFlow === "ROUTINE");

  if (block === "notTodo") {
    return <InlineAlert variant="info" icon={<Info />} description={t("start.notTodo")} />;
  }
  if (block === "capReached") {
    return (
      <InlineAlert
        variant="warning"
        icon={<AlertTriangle />}
        description={t("start.capReached", { cap: PLAN_RUN_CAP, hours: PLAN_RUN_CAP_WINDOW_HOURS })}
      />
    );
  }
  if (block === "planApproved") {
    return <InlineAlert variant="info" icon={<Info />} description={t("start.planApproved")} />;
  }
  if (block === "runOpen" || !canControl || startable.length === 0) return null;

  return (
    <div className="space-y-2">
      <div className="flex flex-wrap gap-2">
        {startable.map((agent) => (
          <Button
            key={agent.userId}
            type="button"
            size="sm"
            onClick={() => start.mutate({ agentUserId: agent.userId })}
            disabled={start.isPending}
          >
            {start.isPending && start.variables?.agentUserId === agent.userId ? (
              <Loader2 className="mr-1 h-3 w-3 animate-spin" aria-hidden />
            ) : (
              <Play className="mr-1 h-3 w-3" aria-hidden />
            )}
            {t("start.button", { name: `${agent.firstName} ${agent.lastName}`.trim() })}
          </Button>
        ))}
      </div>
      {start.isError && <AgentWorkError error={start.error} action="start" title={t("actionFailed")} />}
    </div>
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
  canControl,
}: {
  boardId: string;
  ticketId: string;
  pullRequest: AgentPullRequestResponse;
  canControl: boolean;
}) {
  const t = useTranslations("agentWork");
  const release = useRetryAgentRun(boardId, ticketId);
  // The hold names its head; the last reported head stands in, and either may be unknown.
  const heldSha = pullRequest.heldHeadSha ?? pullRequest.headSha;

  return (
    <div className="space-y-2">
      <InlineAlert
        variant="warning"
        className="items-start"
        icon={<AlertTriangle />}
        description={
          <div className="space-y-1.5">
            <p className="text-foreground font-medium">
              {t("held.title", { kind: pullRequest.heldRunKind ? t(`runs.kind.${pullRequest.heldRunKind}`) : "" })}
            </p>
            <p>
              {heldSha
                ? t("held.description", { sha: heldSha.slice(0, SHORT_SHA_LENGTH) })
                : t("held.descriptionNoHead")}
            </p>
            <ul aria-label={t("held.title", { kind: "" })} className="text-foreground space-y-0.5 font-mono text-xs">
              {pullRequest.heldPaths.map((path) => (
                <li key={path} className="break-all">
                  {path}
                </li>
              ))}
            </ul>
            {canControl && (
              <Button
                type="button"
                size="sm"
                variant="outline"
                onClick={() => release.mutate()}
                disabled={release.isPending}
              >
                {release.isPending && <Loader2 className="mr-1 h-3 w-3 animate-spin" aria-hidden />}
                {t("held.release")}
              </Button>
            )}
          </div>
        }
      />
      {release.isError && <AgentWorkError error={release.error} action="retry" title={t("actionFailed")} />}
    </div>
  );
}

/** The pull request, its CI and fix loop, "send review", and the embedded human approval. */
function PullRequestSection({
  boardId,
  ticketId,
  work,
  pullRequest,
  canControl,
}: {
  boardId: string;
  ticketId: string;
  work: AgentWorkResponse;
  pullRequest: AgentPullRequestResponse;
  canControl: boolean;
}) {
  const t = useTranslations("agentWork");
  const [reviewOpen, setReviewOpen] = useState(false);
  const isOpen = pullRequest.state === "OPEN";

  return (
    <div className="space-y-2">
      <h3 className="text-foreground text-sm font-semibold">{t("pullRequest.title")}</h3>
      <div className="flex flex-wrap items-center gap-2 text-sm">
        <span className="text-foreground font-mono text-xs break-all">
          {pullRequest.repositoryFullName} #{pullRequest.number}
        </span>
        <Badge variant="outline">{t(`pullRequest.state.${pullRequest.state}`)}</Badge>
        <Badge variant={pullRequest.ciState === "RED" ? "destructive" : "secondary"}>
          {t(`pullRequest.ci.${pullRequest.ciState}`)}
        </Badge>
        {/^https:\/\//.test(pullRequest.url) && (
          <a
            href={pullRequest.url}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary inline-flex items-center gap-1 text-xs font-medium hover:underline"
          >
            {t("pullRequest.open")}
            <ExternalLink className="h-3 w-3" aria-hidden />
          </a>
        )}
        {canControl && isOpen && (
          <Button type="button" size="sm" variant="outline" className="ml-auto" onClick={() => setReviewOpen(true)}>
            {t("review.open")}
          </Button>
        )}
      </div>
      <p className="text-muted-foreground text-xs">
        {t("pullRequest.rounds", { ci: pullRequest.ciRoundsUsed, fix: pullRequest.fixRunsUsed })}
      </p>
      {pullRequest.fixPending && <InlineAlert variant="info" icon={<Info />} description={t("pullRequest.fixPending")} />}

      {isOpen && (
        <div className="space-y-1">
          <p className="text-muted-foreground text-xs font-medium">{t("pullRequest.approval")}</p>
          <PullRequestApprovalPanel
            key={`${pullRequest.repositoryFullName}#${pullRequest.number}`}
            repository={pullRequest.repositoryFullName}
            number={pullRequest.number}
          />
        </div>
      )}

      {canControl && isOpen && (
        <SendReviewDialog
          open={reviewOpen}
          onOpenChange={setReviewOpen}
          boardId={boardId}
          ticketId={ticketId}
          pullRequest={pullRequest}
          comments={work.reviewComments}
          commentsUnavailable={work.reviewCommentsUnavailable}
        />
      )}
    </div>
  );
}
