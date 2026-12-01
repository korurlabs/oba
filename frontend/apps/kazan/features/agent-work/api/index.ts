import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  AgentPlanDecisionRequest,
  AgentPlanVersionResponse,
  AgentReviewSendRequest,
  AgentReviewSendResponse,
  AgentRunResponse,
  AgentRunStartRequest,
  AgentWorkResponse,
} from "../schemas";

// Every write refuses an agent caller (403 AGT_SEC_002), an organization role
// below MEMBER (403 GEN_SEC_003), a board role below MEMBER (403 KAZ_SEC_002)
// and a ticket that is not on the board (404 KAZ_NOT_004). The read is open
// to every board member, an agent included; anyone else gets 404 KAZ_NOT_002.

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
 * Approves or rejects one plan version; 200 with its new state. 403
 * GEN_SEC_003 for a reader who is not an ADMIN or OWNER of the organization,
 * 404 KAZ_NOT_033 for a version the ticket does not have, 409 KAZ_STA_039
 * when it is no longer the newest PROPOSED one, 422 KAZ_VAL_081 for a
 * rejection without a comment. The run that follows is queued after the
 * answer, so it shows on a later read.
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
 * Starts a PLAN run of an assigned agent; 201 with the run. 422 KAZ_VAL_066
 * when the agent is not assigned or cannot start; 409 KAZ_STA_040 when the
 * ticket is not in TODO, KAZ_STA_041 when its plan is approved, KAZ_STA_021
 * when a run is open; 429 GEN_API_004 at the plan run cap.
 */
export async function startAgentRun(boardId: string, ticketId: string, data: AgentRunStartRequest) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(API_ROUTES.agentWork.startRun(boardId, ticketId), data);
  return res.data;
}

/**
 * Starts the newest failed, timed-out or cancelled run again, or releases
 * the fix run held on the pull request; 201 with the new run. 409
 * KAZ_STA_047 when the fix run to retry was held while the retry waited:
 * the hold stays until a person reads its paths and releases it.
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
 * Sends the chosen counting review comments, each named by its kind and ID,
 * to the agent: 201 with a queued FIX run, or 202 with `fixPending` and no
 * run while a run is open, when the fix follows that run. A held run is
 * released only when `heldHeadSha` names the head it is held on. 404
 * KAZ_NOT_030 without an open pull request, 404 KAZ_NOT_016 without a GitHub
 * connection; 409 KAZ_STA_044 on a done ticket, KAZ_STA_042 when the fix runs
 * are used, KAZ_STA_036 when the agent cannot be fired, KAZ_STA_045 when the
 * run is held on another head or was held after the read, KAZ_STA_046 when
 * another send queued a fix run while the comments were read; 422
 * KAZ_VAL_082 when a kind and ID name no counting comment still to send.
 */
export async function sendAgentReview(boardId: string, ticketId: string, data: AgentReviewSendRequest) {
  const res = await api.post<ApiResponse<AgentReviewSendResponse>>(
    API_ROUTES.agentWork.sendReview(boardId, ticketId),
    data,
  );
  return res.data;
}
