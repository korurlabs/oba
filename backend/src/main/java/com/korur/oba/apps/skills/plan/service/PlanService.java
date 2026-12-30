package com.korur.oba.apps.skills.plan.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanSessionApprovalRequest;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;

/**
 * The writes of plans: a member's feedback and its withdrawal, the CLI's acknowledgement that a
 * session received feedback, and an approval given in a session's terminal. Each locks the plan row,
 * so they run one after the other with a new version of the plan, the review state always describes
 * the latest version, and the open feedback count stays the number of undelivered rows.
 */
public interface PlanService {

    /**
     * Records a reviewer's feedback on a version of a plan. APPROVE sets the plan APPROVED and
     * REQUEST_CHANGES sets it CHANGES_REQUESTED; COMMENT leaves the state. The feedback waits for
     * delivery, so the plan's open feedback count rises by one.
     *
     * @param user           the reviewer
     * @param organizationId the organization of the request
     * @param planId         the plan
     * @param request        the version, decision, comment and line range
     * @return the recorded feedback
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such plan or the plan no such version
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_PLN_002 for a
     *         missing comment on REQUEST_CHANGES or COMMENT, one line bound without the other, an end
     *         before the start, or a range past the version's last line
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_PLN_001 for an
     *         APPROVE or REQUEST_CHANGES on a version that is not the latest
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 for an
     *         APPROVE by a member who is neither the plan's user nor ADMIN or OWNER; on an AGENT plan
     *         for any feedback by a member who is neither ADMIN or OWNER nor the owner of an agent that
     *         wrote a version of it, and for an APPROVE or REQUEST_CHANGES by a member below ADMIN or by
     *         the plan's own agent
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_PLN_005 for an
     *         APPROVE or REQUEST_CHANGES on an AGENT plan that is already decided
     */
    PlanFeedbackResponse giveFeedback(User user, UUID organizationId, UUID planId, PlanFeedbackRequest request);

    /**
     * Records the reviewer agent's verdict on the latest version of an AGENT plan, in the place of an ADMIN's
     * decision: the verdict is stored as the feedback an ADMIN gives, sets the plan APPROVED or CHANGES_REQUESTED,
     * and queues the agent's next run once it commits, the build after an APPROVE and the next plan run after a
     * REQUEST_CHANGES. The plan's open feedback count rises by one.
     *
     * @param reviewer the configured reviewer agent, whose organization the plan must belong to
     * @param request  the plan, the version the reviewer read, the verdict and its comment
     * @return the stored verdict
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SKL_AGW_045 when the caller is not the
     *         configured reviewer agent; GEN_SEC_003 when the reviewer agent is the plan's own agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the organization has
     *         no such plan, the plan is not an AGENT plan, or the plan has no such version
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_AGW_046 when the plan's
     *         repository is not on the reviewer agent's review list; SKL_AGW_051 when the list names only a folder of
     *         the repository and the version's file scope is not known to be inside it; SKL_PLN_002 for a
     *         REQUEST_CHANGES without a comment
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_PLN_001 when the version is not
     *         the latest; SKL_PLN_005 when the plan is already decided
     */
    AgentPlanReviewDecisionResponse decideAsReviewerAgent(User reviewer, AgentPlanReviewDecisionRequest request);

    /**
     * Withdraws the reviewer's own feedback while no session has received it. The open feedback
     * count falls by one, and when the feedback decided the review state, the state is recomputed
     * from the decisions left on the latest version.
     *
     * @param user           the reviewer
     * @param organizationId the organization of the request
     * @param planId         the plan
     * @param feedbackId     the feedback
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such plan or the plan no such feedback
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 for
     *         another member's feedback
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException SKL_PLN_003 once
     *         the feedback has been delivered
     */
    void withdrawFeedback(User user, UUID organizationId, UUID planId, UUID feedbackId);

    /**
     * Marks feedback delivered to a session of the token's user. Only rows still pending on plans
     * of the token's organization and user are marked; delivered rows and other ids are skipped,
     * so a resent acknowledgement changes nothing. Each plan's open feedback count falls by the rows
     * marked on it.
     *
     * @param principal   the machine token's principal
     * @param sessionId   the Claude Code session id of the receiving session
     * @param feedbackIds the delivered feedback
     * @return the number of rows marked now
     */
    int acknowledge(MachinePrincipal principal, String sessionId, List<UUID> feedbackIds);

    /**
     * Records the approval the plan's own user gave in the terminal of the session that wrote the plan's latest
     * version, and sets the plan {@link com.korur.oba.apps.skills.plan.enums.PlanReviewState#APPROVED}. The approval
     * counts as delivered to that session, so the CLI never hands it back and the open feedback count stays as it is. A
     * plan already {@link com.korur.oba.apps.skills.plan.enums.PlanReviewState#APPROVED}, by an earlier call or in Skills,
     * is returned as it is and gets no second approval. An approval from a terminal stands for the person at that
     * terminal, so a token of an agent is refused before any lookup: a hosted run holds its agent's machine token and
     * never approves the plan its own session wrote.
     *
     * @param principal the machine token's principal
     * @param planId    the plan
     * @param request   the session the approval was given in and the version the user approved
     * @return the plan with its page and its review state
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException
     *         {@link com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError#SEC_AGENT_ACTION_REFUSED} when the
     *         token belongs to an agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException
     *         {@link com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError#NOT_PLAN_FOUND} when the
     *         organization has no such plan or version,
     *         {@link com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError#NOT_RESOURCE_FOUND} when it
     *         has no such session
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException
     *         {@link com.korur.oba.dojo.exception.enums.ExceptionSecurityError#INCORRECT_ROLE} when the plan is not the
     *         machine user's, is an {@link com.korur.oba.apps.skills.plan.enums.PlanKind#AGENT} plan, or its latest
     *         version came from another session
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException
     *         {@link com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError#PLN_VERSION_NOT_LATEST} when
     *         the version is not the latest,
     *         {@link com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError#PLN_NOT_OPEN} when the plan
     *         was sent back for changes or closed
     */
    PlanVerdictResponse approveFromSession(MachinePrincipal principal, UUID planId, PlanSessionApprovalRequest request);

    /**
     * Stores the plan an agent's PLAN run submitted as the next version of the ticket's AGENT plan,
     * creating the plan with its first version. The new version is open for review again, and the
     * plan follows the repository the version names. The caller holds the ticket row, so two submits
     * of one ticket never store one number twice. It publishes an
     * {@link com.korur.oba.apps.skills.plan.event.AgentPlanSubmittedEvent}, so the reviewer agent is asked for its
     * verdict once the version has committed.
     *
     * @param organizationId the organization of the run
     * @param ticketId       the ticket the run plans
     * @param agentUserId    the agent that runs it, which becomes the plan's user
     * @param repositoryId   the Skills repository the plan is for
     * @param title          the plan's title, cut to 300 characters
     * @param content        the plan text, 1 to 200,000 characters
     * @return the stored version
     */
    PlanVersion submitAgentVersion(UUID organizationId, UUID ticketId, UUID agentUserId, UUID repositoryId,
            String title, String content);
}
