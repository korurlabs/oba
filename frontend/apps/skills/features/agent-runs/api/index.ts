import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@/types/api";

import type {
  AgentRunListResponse,
  AgentRunQueryRequest,
  AgentRunResponse,
  AgentRunStartRequest,
  AgentWorkResponse,
} from "../schemas";

// Every call refuses an agent caller (403 AGT_SEC_002) and a ticket Skills does
// not know on this board of the organization (404 SKL_AGW_039). Only an
// organization ADMIN or OWNER, or the owner of the agent concerned, gets
// through; anyone else gets 403 GEN_SEC_003. The read concerns the agents
// assigned to the ticket and the agents with a run on it; a write concerns
// the agent it starts, cancels or retries.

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

/** The runs, plan versions and pull request of one ticket. */
export async function getAgentWork(boardId: string, ticketId: string) {
  const res = await api.get<ApiResponse<AgentWorkResponse>>(
    API_ROUTES.agentRuns.ticket(boardId, ticketId)
  );
  return res.data;
}

/**
 * Starts a PLAN run of an assigned agent; 201 with the run. 422 SKL_AGW_011
 * when the agent is not assigned or cannot start; 409 SKL_AGW_031 when the
 * ticket is not in TODO, SKL_AGW_032 when its plan is approved, SKL_AGW_016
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
 * Starts the newest failed, timed-out or cancelled run again; 201 with the
 * new run. 409 SKL_AGW_016 while a run is open, SKL_AGW_023 when there is
 * nothing to retry.
 */
export async function retryAgentRun(boardId: string, ticketId: string) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(
    API_ROUTES.agentRuns.retry(boardId, ticketId)
  );
  return res.data;
}

/** Cancels a queued or running run; 409 SKL_AGW_019 once it has ended. */
export async function cancelAgentRun(boardId: string, ticketId: string, runId: string) {
  const res = await api.post<ApiResponse<AgentRunResponse>>(
    API_ROUTES.agentRuns.cancel(boardId, ticketId, runId)
  );
  return res.data;
}
