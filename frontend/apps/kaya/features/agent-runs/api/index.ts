import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@/types/api";

import type {
  AgentReviewSendRequest,
  AgentReviewSendResponse,
  AgentRunListResponse,
  AgentRunQueryRequest,
  AgentRunResponse,
  AgentRunStartRequest,
  AgentWorkResponse,
} from "../schemas";

// Every call refuses an agent caller (403 AGT_SEC_002) and a ticket Kaya does
// not know on this board of the organization (404 KAY_AGW_039). Only an
// organization ADMIN or OWNER, or the owner of the agent concerned, gets
// through; anyone else gets 403 GEN_SEC_003. The read concerns the agents
// assigned to the ticket and the agents with a run on it; a write concerns
// the agent it starts, cancels, retries or sends the review to.

/**
 * One page of the organization's runs, newest first. An admin or owner gets
 * every run, anyone else the runs of the agents they own; 403 GEN_SEC_003 for
 * a member who owns no agent.
 */
export async function listAgentRuns(params: AgentRunQueryRequest) {
  const res = await api.get<ApiResponse<AgentRunListResponse[]>>(API_ROUTES.agentRuns.list, {
    params,
  });
  return res.data;
}

/** The runs, plan versions, pull request and counting review comments of one ticket. */
export async function getAgentWork(boardId: string, ticketId: string) {
  const res = await api.get<ApiResponse<AgentWorkResponse>>(
    API_ROUTES.agentRuns.ticket(boardId, ticketId)
  );
  return res.data;
}

/**
 * Starts a PLAN run of an assigned agent; 201 with the run. 422 KAY_AGW_011
 * when the agent is not assigned or cannot start; 409 KAY_AGW_031 when the
 * ticket is not in TODO, KAY_AGW_032 when its plan is approved, KAY_AGW_016
 * when a run is open; 429 GEN_API_004 at the plan run cap.
 */
export async function startAgentRun(boardId: string, ticketId: string, data: AgentRunStartRequest) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(
    API_ROUTES.agentRuns.start(boardId, ticketId),
    data
  );
  return res.data;
}

/**
 * Starts the newest failed, timed-out or cancelled run again, or releases
 * the fix run held on the pull request; 201 with the new run. 409
 * KAY_AGW_038 when the fix run to retry was held while the retry waited:
 * the hold stays until a person reads its paths and releases it.
 */
export async function retryAgentRun(boardId: string, ticketId: string) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(
    API_ROUTES.agentRuns.retry(boardId, ticketId)
  );
  return res.data;
}

/** Cancels a queued or running run; 409 KAY_AGW_019 once it has ended. */
export async function cancelAgentRun(boardId: string, ticketId: string, runId: string) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(
    API_ROUTES.agentRuns.cancel(boardId, ticketId, runId)
  );
  return res.data;
}

/**
 * Sends the chosen counting review comments, each named by its kind and id,
 * to the agent: 201 with a queued FIX run, or 202 with `fixPending` and no
 * run while a run is open, when the fix follows that run. A held run is
 * released only when `heldHeadSha` names the head it is held on. 404
 * KAY_AGW_014 without an open pull request, 404 KAY_AGW_040 without a GitHub
 * connection; 409 KAY_AGW_035 on a done ticket, KAY_AGW_033 when the fix runs
 * are used, KAY_AGW_028 when the agent cannot be fired, KAY_AGW_036 when the
 * run is held on another head or was held after the read, KAY_AGW_037 when
 * another send queued a fix run while the comments were read; 422
 * KAY_AGW_008 when a kind and id name no counting comment still to send.
 */
export async function sendAgentReview(
  boardId: string,
  ticketId: string,
  data: AgentReviewSendRequest
) {
  const res = await api.post<ApiResponse<AgentReviewSendResponse>>(
    API_ROUTES.agentRuns.sendReview(boardId, ticketId),
    data
  );
  return res.data;
}
