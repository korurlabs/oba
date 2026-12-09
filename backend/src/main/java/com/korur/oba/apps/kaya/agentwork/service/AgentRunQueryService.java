package com.korur.oba.apps.kaya.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.AgentWaitingTicket;
import com.korur.oba.apps.kaya.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPushAllowanceQueryRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunBriefResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read operations on agent runs: for the agent's own session and for other domains.
 */
public interface AgentRunQueryService {

    /**
     * Finds every agent run of a pull request of the organization: the run that opened it and
     * every other run of its ticket, each with the pull request's ticket, the person who owned the
     * run's agent when the run was created and the agent's current owner. The repository is
     * compared ignoring case, and a ticket or agent deleted since still counts. The four-eyes check
     * of pull request approval reads it through
     * {@link com.korur.oba.apps.kaya.agentwork.helper.KayaAgentPullRequestRunReader}.
     *
     * @param organizationId     ID of the organization that owns the GitHub integration
     * @param repositoryFullName repository as "owner/name"
     * @param number             pull request number
     * @return the runs with their ticket and both agent owners, oldest first; empty when no run of
     *         the organization opened the pull request
     */
    List<AgentRunOfPullRequestProjection> findRunsOfPullRequest(UUID organizationId, String repositoryFullName,
                                                                int number);

    /**
     * Whether the ticket's title or description changed after the plan version was made: the digest
     * of the ticket's text now differs from the one the plan's run served. A changed ticket does not
     * replan; the approval view shows the flag, and the approver rejects with a comment or approves.
     * A ticket deleted since counts as changed.
     *
     * @param organizationId the organization
     * @param planId         the plan version
     * @return true when the ticket changed after the plan
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         organization has no such plan version
     */
    boolean isTicketChangedSincePlan(UUID organizationId, UUID planId);

    /**
     * Finds a run of the calling agent. The run is looked up in the agent's own organization only, so a
     * person, who has no agent organization, and an agent of another organization never find it.
     *
     * @param agent the calling agent
     * @param runId the run
     * @return the run
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         agent's organization has no such run, or the caller is not an agent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT
     *         when the run belongs to another agent
     */
    AgentRun getRunOfAgent(User agent, UUID runId);

    /**
     * Finds the calling agent's oldest run a session may start: QUEUED and not waiting for another
     * ticket's pull request. A session started without a run id, as the daily schedule does, starts this
     * run or ends when there is none. The answer leaves out the run's session link, which holds the id of
     * the only session that may start a fired run.
     *
     * @param agent the calling agent
     * @return the run, or empty when none waits or the caller is not an agent
     */
    Optional<AgentRunResponse> findNext(User agent);

    /**
     * Builds the brief of the calling agent's run: the workflow, the ticket text the run serves, the
     * repository and branch, the plans, the review comments or CI failures to handle, the linked pull
     * request, and the names of the agent and of the person it works for. A plan run also gets what people
     * asked of the agent about the ticket: the newest 20 chat inputs of people who are still active
     * members, oldest first.
     *
     * @param agent the calling agent
     * @param runId the run, started by the agent's session
     * @return the brief
     */
    AgentRunBriefResponse getBrief(User agent, UUID runId);

    /**
     * Whether the calling agent may push to a branch, asked by its session before every push. An agent
     * pushes only to its own branches: the head of its own open pull request while that has pushes left, and
     * before a pull request is open the branch a running run of it was served. Its own pull request refuses
     * the push once any of its heads changed agent configuration, and while GitHub reported a head Kaya could
     * not check yet, no approvals App is configured to check heads with, or the main GitHub App is not set up
     * for the organization. Another agent's open pull request
     * and every other branch refuse the push. On its own branch only the session of the run that owns the
     * branch may push: the run that opened the pull request, or the running build run served the
     * branch; a request without a session id is decided as before or refused, as
     * {@link com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties#isRequireRunSession} says.
     * Pull requests and runs are read in the agent's own
     * organization only, and a caller that is not an agent is never refused. Each refusal is logged.
     *
     * @param agent   the calling agent
     * @param request the repository as "owner/name" in any case, the branch the session pushes, and the id of the
     *                session that pushes, null when an older oba sent none
     * @return whether the push is allowed and why, the pushes the caller's pull request used and the most it
     *         may get
     */
    AgentPushAllowanceResponse findPushAllowance(User agent, AgentPushAllowanceQueryRequest request);

    /**
     * Lists every ticket, across organizations, on which an agent's work waits for people, for the morning
     * reminder: the latest version of an OPEN plan whose ticket has no open run waits for a decision
     * (PLAN_WAITING), but only while the ticket is not DONE and the plan's agent is still assigned to it, because
     * otherwise a decision queues no run; a queued build that waits for another ticket's build waits for that
     * ticket (BUILD_WAITING);
     * the newest run of a ticket that FAILED or TIMED_OUT, while the ticket is back in TODO and the run's agent is
     * still assigned to it, waits to be retried or taken over (BACK_TO_TODO). A cancelled run waits for nobody. A deleted ticket is never listed, and a
     * ticket is listed once: a plan that waits for a decision is named before a run to retry on the same ticket.
     *
     * @return the waiting tickets: the plans first, then the builds, then the runs to retry, each oldest first
     */
    List<AgentWaitingTicket> listWaitingTickets();
}
