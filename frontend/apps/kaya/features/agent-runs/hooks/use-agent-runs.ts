"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { PLAN_KEYS } from "@/features/plans/hooks/use-plans";
import { useIdentity } from "@/lib/identity/identity-context";

import {
  cancelAgentRun,
  getAgentWork,
  retryAgentRun,
  sendAgentReview,
  startAgentRun,
} from "../api";
import { awaitsDecisionRun, openRun } from "../lib/agent-run-state";
import type { AgentReviewSendRequest, AgentRunStartRequest, AgentWorkResponse } from "../schemas";

/** How often the page reads again while a run is queued or running. */
export const AGENT_WORK_POLL_MS = 15_000;

/** How often the page reads again while it waits for the run a plan decision queues. */
export const AGENT_WORK_DECISION_POLL_MS = 5_000;

/** Every key starts with the organization, so answers of one never show under another. */
export const AGENT_RUN_KEYS = {
  all: (organizationId: string) => ["agent-runs", organizationId] as const,
  ticket: (organizationId: string, boardId: string, ticketId: string) =>
    [...AGENT_RUN_KEYS.all(organizationId), "ticket", boardId, ticketId] as const,
};

/**
 * How soon the agent work is read again: every {@link AGENT_WORK_POLL_MS}
 * while a run is open, and every {@link AGENT_WORK_DECISION_POLL_MS} right
 * after a plan decision until the run it queues shows; else not at all.
 */
export function agentWorkRefetchInterval(
  work: AgentWorkResponse | null | undefined,
  now: number
): number | false {
  if (!work) return false;
  if (openRun(work)) return AGENT_WORK_POLL_MS;
  return awaitsDecisionRun(work, now) ? AGENT_WORK_DECISION_POLL_MS : false;
}

/**
 * The agent work of one ticket, read again while a run is open or a decision
 * waits for its run, only while the tab is visible, so a finished run, a new
 * plan version and the run a decision queued show without a reload.
 */
export function useAgentWork(boardId: string, ticketId: string) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: AGENT_RUN_KEYS.ticket(organization.organizationId, boardId, ticketId),
    queryFn: () => getAgentWork(boardId, ticketId),
    enabled: boardId !== "" && ticketId !== "",
    refetchInterval: (query) => agentWorkRefetchInterval(query.state.data?.data, Date.now()),
    refetchIntervalInBackground: false,
  });
}

/**
 * One write of the run page. The agent work is read again after a success and
 * after a refusal too, because a refusal usually means the work changed:
 * another person released a run, a run ended. A run also moves the ticket's
 * AGENT plan, so the plans are read again as well. The control that sent the
 * write shows the refusal from its `error`, so the hook only logs it.
 */
function useAgentRunWrite<TVariables, TResponse>(
  boardId: string,
  ticketId: string,
  name: string,
  mutationFn: (variables: TVariables) => Promise<TResponse>
) {
  const queryClient = useQueryClient();
  const { organization } = useIdentity();

  const refresh = () =>
    Promise.all([
      queryClient.invalidateQueries({
        queryKey: AGENT_RUN_KEYS.ticket(organization.organizationId, boardId, ticketId),
      }),
      queryClient.invalidateQueries({ queryKey: PLAN_KEYS.all(organization.organizationId) }),
    ]);

  return useMutation({
    mutationFn,
    onSuccess: () => refresh(),
    onError: (error: unknown) => {
      console.warn(`[agent-runs] ${name} refused`, error);
      return refresh();
    },
  });
}

export function useStartAgentRun(boardId: string, ticketId: string) {
  return useAgentRunWrite(boardId, ticketId, "Start", (request: AgentRunStartRequest) =>
    startAgentRun(boardId, ticketId, request)
  );
}

/** Starts the newest ended run again, or releases the fix run held on the pull request. */
export function useRetryAgentRun(boardId: string, ticketId: string) {
  return useAgentRunWrite(boardId, ticketId, "Retry", () => retryAgentRun(boardId, ticketId));
}

export function useCancelAgentRun(boardId: string, ticketId: string) {
  return useAgentRunWrite(boardId, ticketId, "Cancel", (runId: string) =>
    cancelAgentRun(boardId, ticketId, runId)
  );
}

export function useSendAgentReview(boardId: string, ticketId: string) {
  return useAgentRunWrite(boardId, ticketId, "Send review", (request: AgentReviewSendRequest) =>
    sendAgentReview(boardId, ticketId, request)
  );
}
