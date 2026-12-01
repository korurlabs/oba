package com.korur.oba.apps.kazan.agentrun.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.dto.request.AgentPlanDecisionRequest;
import com.korur.oba.apps.kazan.agentrun.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.kazan.agentrun.dto.response.AgentPlanVersionResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Write operations on the plan versions of a ticket that its agent's PLAN runs propose.
 */
public interface AgentPlanService {

    /**
     * Stores the plan a RUNNING PLAN run proposes as the ticket's next version, in state PROPOSED with
     * its SHA-256 and the SHA-256 of the ticket text the run served, marks every earlier PROPOSED version
     * SUPERSEDED, so only the newest waits for a decision, and comments in the agent's name that it waits
     * for approval.
     *
     * @param agent   the calling agent
     * @param runId   the PLAN run
     * @param request the repository, the plan text and the file scope
     * @return the stored version
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         agent's organization has no such run, or the caller is not an agent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT
     *         when the run belongs to another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException STA_AGENT_RUN_NOT_PLAN_RUN
     *         for another kind; STA_AGENT_RUN_NOT_RUNNING when the run is not RUNNING;
     *         STA_AGENT_PLAN_STORED_IN_PARALLEL when another version of the ticket was stored meanwhile
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException
     *         VAL_AGENT_RUN_REPOSITORY_NOT_ALLOWED or VAL_AGENT_PLAN_FILE_SCOPE_INVALID
     */
    AgentPlanVersionResponse submit(User agent, UUID runId, AgentPlanSubmitRequest request);

    /**
     * Approves or rejects the newest proposed version of a ticket's plan for a person who may decide on
     * agent work: a human ADMIN or OWNER of the organization and MEMBER of the board. A rejection needs a
     * comment, which the next plan run reads. The run the decision asks for is queued after the commit.
     *
     * @param user           the person deciding, never an agent
     * @param organizationId the organization
     * @param boardId        the board of the ticket
     * @param ticketId       the ticket
     * @param planId         the version decided on
     * @param request        the version number, the decision and the comment
     * @return the decided version
     */
    AgentPlanVersionResponse decide(User user, UUID organizationId, UUID boardId, UUID ticketId, UUID planId,
                                    AgentPlanDecisionRequest request);
}
