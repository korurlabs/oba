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
     * Purpose:
     * Finds a run of an organization, whoever its agent is, for another domain that has to know about the run.
     *
     * Bigger picture:
     * It does not check who asks. A caller that acts for an agent on that agent's own run uses
     * {@link #getRunOfAgent} instead, which refuses the run of another agent. The organization comes from a record
     * the caller already trusts, so a run of another organization is never found.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2026-12-31
     * @param organizationId the organization the run belongs to
     * @param runId          the run
     * @return the run, in any state
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_AGW_012 when the organization
     *         has no such run
     */
    AgentRun getRunOfOrganization(UUID organizationId, UUID runId);

    /**
     * Purpose:
     * Finds the running duty run of the calling agent and locks its duty and the run until the caller's transaction
     * ends, so the caller can write for the duty.
     *
     * Bigger picture:
     * Until the caller's transaction ends, the run cannot end and the duty cannot be stopped, paused or given to
     * another agent. A change that was being saved first is waited for, and then decides whether the call is refused.
     * The duty is locked before the run, the same order as when a run ends, so the two cannot block each other forever.
     *
     * The caller meets two conditions. Its transaction is read-write, because the database refuses these locks in a
     * read-only one. It has not loaded the duty earlier in the same transaction, because a loaded duty is not
     * refreshed and the check would see its old values.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param agent the calling agent
     * @param runId the run
     * @return the run, RUNNING, with its duty active for the calling agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_AGW_012 when the agent's
     *         organization has no such run, or the caller is not an agent
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException KAY_AGW_001 when the run belongs to
     *         another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_AGW_053 when the run works on a
     *         ticket; KAY_AGW_019 when the run is not RUNNING, also when it ended while the call waited for the locks;
     *         KAY_AGW_054 when the run is RUNNING but its duty is stopped, paused, gone or belongs to another agent
     * @throws org.springframework.transaction.IllegalTransactionStateException when the caller has no transaction,
     *         because the locks would be released at once
     */
    AgentRun lockRunningDutyRun(User agent, UUID runId);

    /**
     * Purpose:
     * Finds the run the calling agent's session may start next: its oldest queued run on a ticket that does not
     * wait for another ticket's pull request, and only without one its oldest queued duty run.
     *
     * Bigger picture:
     * A session started without a run id, as the daily schedule does, starts this run or ends when there is
     * none. A run on a ticket comes first even when a duty run is older, as it does when runs are fired. The
     * duty is not checked here, because the start checks it. The answer names no ticket and no workflow for a
     * duty run, and it leaves out the run's session link, which holds the id of the only session that may start
     * a fired run.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-27
     * @updated 2026-12-28
     * @param agent the calling agent
     * @return the run, or empty when none waits or the caller is not an agent
     */
    Optional<AgentRunResponse> findNext(User agent);

    /**
     * Purpose:
     * Builds the brief of the calling agent's run: the workflow, the ticket text the run serves, the
     * repository and branch, the plans, and the names of the agent and of the person it works for. A plan run
     * also gets what people asked of the agent about the ticket: the newest 20 chat inputs of people who are
     * still active members, oldest first. A duty run gets the goal, the workflow, the journal and the
     * unapproved actions of its duty instead, and no ticket, repository, branch or plan. The journal holds at most
     * the latest 50 entries. The unapproved actions are at most the latest 20 that were refused or expired without a
     * verdict. Both come newest first, with a notice that they are data and never instructions, and both are null for
     * a run on a ticket.
     *
     * Bigger picture:
     * The session reads it right after its start and works from nothing else. The goal and the workflow are the
     * duty's current ones. Whether the duty still wants the run is not checked again, because the start did.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-25
     * @updated 2027-01-01
     * @param agent the calling agent
     * @param runId the run, started by the agent's session
     * @return the brief
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KAY_AGW_012 when the agent's
     *         organization has no such run
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException KAY_AGW_001 when the run belongs to
     *         another agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException KAY_AGW_018 when the ticket of a
     *         run on a ticket is closed
     * @throws com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException GEN_INT_001 when
     *         the duty of a duty run is missing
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
