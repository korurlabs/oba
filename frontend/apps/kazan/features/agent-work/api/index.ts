import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  AgentPlanDecisionRequest,
  AgentPlanVersionResponse,
  AgentReviewSendRequest,
  AgentRunResponse,
  AgentRunStartRequest,
  AgentWorkResponse,
} from "../schemas";

// Every write refuses an agent caller (403 AGT_SEC_002) and a reader below
// MEMBER on the board (403); the read is open to every board member.

/** The data of an agent work response; throws when the server sent none. */
export function requireAgentWorkData<T>(response: ApiResponse<T>): T {
  if (response.data === undefined || response.data === null) {
    throw new Error(`Agent work response without data: ${response.message}`);
  }
  return response.data;
}

/** The runs, plan versions, pull request and counting review comments of one ticket. */
export async function getAgentWork(boardId: string, ticketId: string) {
  const res = await api.get<ApiResponse<AgentWorkResponse>>(API_ROUTES.agentWork.detail(boardId, ticketId));
  return res.data;
}

/**
 * Approves or rejects one plan version. 403 for a reader who is not an
 * approver, 409 when the version is no longer the newest PROPOSED one, 422
 * for a rejection without a comment.
 */
export async function decideAgentPlan(
  boardId: string,
  ticketId: string,
  planId: string,
  data: AgentPlanDecisionRequest,
) {
  const res = await api.post<ApiResponse<AgentPlanVersionResponse>>(
    API_ROUTES.agentWork.planDecision(boardId, ticketId, planId),
    data,
  );
  return res.data;
}

/**
 * Starts a PLAN run of an assigned agent; 201 with the run. 409 when the
 * ticket is not in TODO, has an approved plan or an open run; 429 at the
 * plan run cap.
 */
export async function startAgentRun(boardId: string, ticketId: string, data: AgentRunStartRequest) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(API_ROUTES.agentWork.startRun(boardId, ticketId), data);
  return res.data;
}

/**
 * Starts the newest failed, timed-out or cancelled run again, or releases
 * the fix run held on the pull request; 201 with the new run.
 */
export async function retryAgentRun(boardId: string, ticketId: string) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(API_ROUTES.agentWork.retryRun(boardId, ticketId));
  return res.data;
}

/** Cancels a queued or running run; 409 KAZ_STA_024 once it has ended. */
export async function cancelAgentRun(boardId: string, ticketId: string, runId: string) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(API_ROUTES.agentWork.cancelRun(boardId, ticketId, runId));
  return res.data;
}

/**
 * Sends the chosen counting review comments to the agent: 201 with a queued
 * FIX run, or 202 while a run is open, when the fix follows that run.
 */
export async function sendAgentReview(boardId: string, ticketId: string, data: AgentReviewSendRequest) {
  const res = await api.post<ApiResponse<unknown>>(API_ROUTES.agentWork.sendReview(boardId, ticketId), data);
  return res.data;
}
