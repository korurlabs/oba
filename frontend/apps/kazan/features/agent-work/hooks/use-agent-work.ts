"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useBoardMembers } from "@/features/boards/hooks/use-board-members";
import { useBoardRole } from "@/features/boards/hooks/use-board-role";
import { useChatOrganizationId } from "@/features/chat/hooks/use-chat-messages";
import { TICKET_KEYS } from "@/features/tickets/hooks/query-keys";
import {
  cancelAgentRun,
  decideAgentPlan,
  getAgentWork,
  requireAgentWorkData,
  retryAgentRun,
  sendAgentReview,
  startAgentRun,
} from "../api";
import { isAgent } from "@/lib/agent-member";
import { awaitsDecisionRun, openRun, reviewSentMessageKey } from "../lib/agent-work-state";
import {
  AgentPlanDecision,
  type AgentPlanDecisionRequest,
  type AgentReviewSendRequest,
  type AgentRunStartRequest,
  type AgentWorkResponse,
} from "../schemas";
import { AGENT_WORK_KEYS } from "./query-keys";

/** Re-exported for client consumers; the keys live in a boundary-safe module. */
export { AGENT_WORK_KEYS };

/** How often the panel reads again while a run is queued or running. */
export const AGENT_WORK_POLL_MS = 15_000;

/** How often the panel reads again while it waits for the run a plan decision queues. */
export const AGENT_WORK_DECISION_POLL_MS = 5_000;

/**
 * The agent work of one ticket. Disabled until the organization is known
 * and while `enabled` is false. While a run is open it is read again every
 * {@link AGENT_WORK_POLL_MS}, and right after a plan decision every
 * {@link AGENT_WORK_DECISION_POLL_MS} until the run it queues shows, only
 * while the tab is visible, so a finished run, a new plan version and the
 * run a decision queued show without a reload.
 */
export function useAgentWork(boardId: string, ticketId: string, enabled: boolean) {
  const orgId = useChatOrganizationId();
  return useQuery({
    queryKey: AGENT_WORK_KEYS.detail(orgId ?? "", boardId, ticketId),
    queryFn: async () => requireAgentWorkData(await getAgentWork(boardId, ticketId)),
    enabled: enabled && !!orgId && !!boardId && !!ticketId,
    refetchInterval: (query) => {
      const work = query.state.data as AgentWorkResponse | undefined;
      if (!work) return false;
      if (openRun(work)) return AGENT_WORK_POLL_MS;
      return awaitsDecisionRun(work, Date.now()) ? AGENT_WORK_DECISION_POLL_MS : false;
    },
    refetchIntervalInBackground: false,
  });
}

/**
 * Whether the reader may start, retry, cancel and send reviews: a person
 * with the board role MEMBER or higher. An agent signed in to Kazan sees the
 * panel but none of these controls; the server refuses its calls as well.
 */
export function useAgentWorkAccess(boardId: string): { canControl: boolean } {
  const { canEdit } = useBoardRole(boardId);
  const { data: me } = useGetMe();
  const { data: members } = useBoardMembers(boardId);
  const userId = me?.data?.id;
  const self = userId ? members?.data?.find((member) => member.userId === userId) : undefined;
  return { canControl: canEdit && !!self && !isAgent(self) };
}

/**
 * One write of the agent panel. Success toasts and reads the agent work and
 * the ticket again (a run moves the ticket's status).
 *
 * A failure is not toasted: the panel shows every refusal next to the control
 * that caused it. The agent work is read again on a failure too, because a
 * refusal usually means the work changed: another person decided, a run ended.
 */
function useAgentWorkWrite<TVariables, TResponse = unknown>(
  boardId: string,
  ticketId: string,
  mutationFn: (variables: TVariables) => Promise<TResponse>,
  successMessage: (variables: TVariables, response: TResponse) => string,
) {
  const queryClient = useQueryClient();
  const orgId = useChatOrganizationId();

  const refresh = async () => {
    await Promise.all([
      orgId
        ? queryClient.invalidateQueries({ queryKey: AGENT_WORK_KEYS.detail(orgId, boardId, ticketId) })
        : Promise.resolve(),
      queryClient.invalidateQueries({ queryKey: TICKET_KEYS.detail(boardId, ticketId) }),
    ]);
  };

  return useMutation({
    mutationFn,
    onSuccess: async (response, variables) => {
      toast.success(successMessage(variables, response));
      await refresh();
    },
    onError: async () => {
      await refresh();
    },
  });
}

/** A decision on one plan version, with the plan's id beside the request. */
export type AgentPlanDecisionVariables = AgentPlanDecisionRequest & { planId: string };

export function useDecideAgentPlan(boardId: string, ticketId: string) {
  const t = useTranslations("agentWork");
  return useAgentWorkWrite(
    boardId,
    ticketId,
    ({ planId, ...request }: AgentPlanDecisionVariables) => decideAgentPlan(boardId, ticketId, planId, request),
    ({ decision }) => (decision === AgentPlanDecision.APPROVE ? t("messages.approved") : t("messages.rejected")),
  );
}

export function useStartAgentRun(boardId: string, ticketId: string) {
  const t = useTranslations("agentWork");
  return useAgentWorkWrite(
    boardId,
    ticketId,
    (request: AgentRunStartRequest) => startAgentRun(boardId, ticketId, request),
    () => t("messages.started"),
  );
}

export function useRetryAgentRun(boardId: string, ticketId: string) {
  const t = useTranslations("agentWork");
  return useAgentWorkWrite<void>(
    boardId,
    ticketId,
    () => retryAgentRun(boardId, ticketId),
    () => t("messages.retried"),
  );
}

export function useCancelAgentRun(boardId: string, ticketId: string) {
  const t = useTranslations("agentWork");
  return useAgentWorkWrite(
    boardId,
    ticketId,
    (runId: string) => cancelAgentRun(boardId, ticketId, runId),
    () => t("messages.cancelled"),
  );
}

export function useSendAgentReview(boardId: string, ticketId: string) {
  const t = useTranslations("agentWork");
  return useAgentWorkWrite(
    boardId,
    ticketId,
    (request: AgentReviewSendRequest) => sendAgentReview(boardId, ticketId, request),
    (_request, response) => t(reviewSentMessageKey(response.data) as never),
  );
}
