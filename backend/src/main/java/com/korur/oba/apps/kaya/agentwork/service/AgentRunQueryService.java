package com.korur.oba.apps.kaya.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.projection.AgentRunOfPullRequestProjection;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPushAllowanceResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunBriefResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Read operations on agent runs: for the agent's own session and for other domains.
 */
public interface AgentRunQueryService {

    /**
     * Finds every agent run of a pull request of the organization: the run that opened it and
     * every other run of its ticket, each with the pull request's ticket, the person who owned the
     * run's agent when the run was created and the agent's current owner. The repository is
     * compared ignoring case, and a ticket or agent deleted since still counts.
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
     * Reads a run's state as stored now, not as the caller's transaction loaded it, so a caller that holds
     * the run's ticket row sees an end another call committed before it took that row.
     *
     * @param run the run as the caller loaded it
     * @return the run's stored state
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException NOT_AGENT_RUN_FOUND when the
     *         run is gone
     */
    AgentRunState getStoredState(AgentRun run);

    /**
     * Finds the calling agent's oldest run a session may start: QUEUED and not waiting for another
     * ticket's pull request. A session started without a run id, as the daily schedule does, starts this
     * run or ends when there is none.
     *
     * @param agent the calling agent
     * @return the run, or empty when none waits or the caller is not an agent
     */
    Optional<AgentRunResponse> findNext(User agent);

    /**
     * Builds the brief of the calling agent's run: the workflow, the ticket text the run serves, the
     * repository and branch, the plans, the review comments or CI failures to handle, the linked pull
     * request, and the names of the agent and of the person it works for.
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
     * and every other branch refuse the push. Pull requests and runs are read in the agent's own
     * organization only, and a caller that is not an agent is never refused. Each refusal is logged.
     *
     * @param agent      the calling agent
     * @param repository repository as "owner/name", in any case
     * @param branch     the branch the session pushes
     * @return whether the push is allowed and why, the pushes the caller's pull request used and the most it
     *         may get
     */
    AgentPushAllowanceResponse findPushAllowance(User agent, String repository, String branch);
}
