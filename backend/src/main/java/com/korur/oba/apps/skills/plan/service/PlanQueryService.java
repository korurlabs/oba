package com.korur.oba.apps.skills.plan.service;

// 1. Framework-level
import org.springframework.data.domain.Page;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackDeliveryQueryRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanQueryRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanSessionPlansQueryRequest;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackDeliveryResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;

/**
 * Reads the plans of an organization for the plans list and the plan page, and the feedback that
 * waits for delivery to the CLI. A plan or version of another organization answers the same 404 as
 * an unknown id, so ids leak nothing; the machine reads are limited to the token's organization and
 * user and answer an empty list for anything else.
 */
public interface PlanQueryService {

    /**
     * Lists the plans of the organization the user may see, newest change first. An AGENT plan is
     * listed only to an ADMIN or OWNER of the organization or the owner of an agent that wrote one of
     * its versions; the other kinds to every member.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param request        paging (25 by default, at most 100) and filters
     * @return one page of plans with the names of their repository, pack and user
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         request names a session the organization does not have or the user may not read
     */
    Page<PlanListResponse> listPlans(User user, UUID organizationId, PlanQueryRequest request);

    /**
     * The options of the list's repository, pack and user filters: the values the plans of the
     * organization hold that the user may see, the plans {@link #listPlans} lists to the user.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @return the options, each list ordered by name
     */
    PlanFiltersResponse getFilters(User user, UUID organizationId);

    /**
     * Reads one plan with its versions, its feedback, the handoffs of its feature and whether the
     * user may approve it. An agent plan also names its ticket's key and board, read through
     * {@link com.korur.oba.shrine.agent.service.AgentTicketReader#findAllByIds}, so a ticket deleted since
     * keeps its key, and shows what people asked of the agent about the ticket, read through
     * {@link com.korur.oba.apps.skills.agentwork.service.AgentChatInputQueryService#findNewestChatInputs}, so the
     * people who decide the plan see the text its next plan run reads.
     * <p>
     * The plan is team-visible, its sessions are not: an OWNER or ADMIN sees every session part, anyone
     * else only those of their own sessions and their agents'. Otherwise the latest session and a
     * version's session id are null, a feedback's delivered session id is null unless the user may read
     * the plan user's sessions, and the feature's handoffs come only from readable sessions.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param planId         the plan
     * @return the plan
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such plan
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the plan
     *         is an AGENT plan the user may not see
     */
    PlanDetailResponse getPlan(User user, UUID organizationId, UUID planId);

    /**
     * The content of one version of a plan.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param planId         the plan
     * @param number         the version number
     * @return the version's number and content
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such plan or the plan no such version
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the plan
     *         is an AGENT plan the user may not see
     */
    PlanVersionContentResponse getVersion(User user, UUID organizationId, UUID planId, int number);

    /**
     * The unified diff of one version of a plan against the version before it.
     *
     * @param user           the signed-in user
     * @param organizationId the organization of the request
     * @param planId         the plan
     * @param number         the version number
     * @return the version's number and diff; the diff is empty for version 1
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the
     *         organization has no such plan or the plan no such version
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException GEN_SEC_003 when the plan
     *         is an AGENT plan the user may not see
     */
    PlanVersionDiffResponse getDiff(User user, UUID organizationId, UUID planId, int number);

    /**
     * One version of an AGENT plan as the reviewer agent reads it before its verdict: the plan text, the ticket it
     * was written for, the repository it changes, and whether the version is the latest of a plan that is still
     * OPEN, the only case in which a verdict is taken.
     *
     * @param reviewer  the configured reviewer agent, whose organization the plan must belong to
     * @param planId    the plan
     * @param versionId the version the review fire named
     * @return the version with its plan's ticket, repository and review state
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException SKL_AGW_045 when the caller is not the
     *         configured reviewer agent
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 when the organization has
     *         no such plan, the plan is not an AGENT plan, or the plan has no such version
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException SKL_AGW_046 when the plan's
     *         repository is not on the reviewer agent's review list; SKL_AGW_051 when the list names only a folder of
     *         the repository and the version's file scope is not known to be inside it
     */
    AgentPlanReviewResponse getAgentPlanReview(User reviewer, UUID planId, UUID versionId);

    /**
     * Resolves a plan within the organization.
     *
     * @param organizationId the organization the plan must belong to
     * @param planId         the plan
     * @return the plan
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException SKL_NF_001 otherwise
     */
    Plan getEntity(UUID organizationId, UUID planId);

    /**
     * Whether any plan of the organization is filed under a pack, which it was matched to by the
     * pack's name.
     *
     * @param organizationId the organization of the pack
     * @param packId         the pack
     * @return true when at least one plan names the pack
     */
    boolean existsForPack(UUID organizationId, UUID packId);

    /**
     * Finds the AGENT plan of a ticket, which the ticket's agent runs propose versions of.
     *
     * @param organizationId the organization of the ticket
     * @param ticketId       the ticket
     * @return the plan, or empty while no run of the ticket submitted one
     */
    Optional<Plan> findAgentPlan(UUID organizationId, UUID ticketId);

    /**
     * Names the repository a plan changes as GitHub names it, "owner/name", the form of the reviewer agent's review
     * list.
     *
     * @param organizationId the organization of the plan
     * @param planId         the plan
     * @return the repository as "owner/name", or null when the organization has no such plan, as after the plan
     *         was removed with its repository
     */
    String findAgentPlanRepository(UUID organizationId, UUID planId);

    /**
     * Loads the versions of a plan, oldest first.
     *
     * @param planId the plan, already resolved within its organization
     * @return the versions with their content
     */
    List<PlanVersion> getVersionEntities(UUID planId);

    /**
     * Lists every feedback given on a plan, APPROVE, REQUEST_CHANGES and COMMENT alike, as the plan's page
     * shows it: with its version number, line anchors and the reviewer's display name.
     *
     * @param planId the plan, already resolved within its organization
     * @return the feedback, oldest first
     */
    List<PlanFeedbackResponse> getFeedback(UUID planId);

    /**
     * Builds the absolute link of a plan's page in the Skills web app, for a text read outside it, such as a
     * ticket comment.
     *
     * @param planId the plan
     * @return the page's URL
     */
    String getPlanPageUrl(UUID planId);

    /**
     * The pending feedback the CLI asks for, in one of two forms: by session ids
     * ({@link #pendingForSessions}) or by remote and branch ({@link #pendingForBranch}).
     *
     * @param principal the machine token's principal
     * @param request   either session ids, or a remote URL and a branch
     * @return the pending feedback, oldest first, at most 50
     * @throws com.korur.oba.dojo.exception.internal.business.BadRequestException SKL_PLN_004 when
     *         the request gives neither form or both
     */
    List<PlanFeedbackDeliveryResponse> getPendingFeedback(MachinePrincipal principal, PlanFeedbackDeliveryQueryRequest request);

    /**
     * The feedback no session has received yet on the plans of the token's user whose latest
     * version came from one of the given sessions. Unknown session ids, and sessions of another
     * organization, match nothing.
     *
     * @param principal  the machine token's principal
     * @param sessionIds Claude Code session ids
     * @return the pending feedback, oldest first, at most 50
     */
    List<PlanFeedbackDeliveryResponse> pendingForSessions(MachinePrincipal principal, List<String> sessionIds);

    /**
     * The feedback no session has received yet on the plans of the token's user in the
     * checkout's repository whose latest session has ended on the given branch, so a new session
     * on that branch picks up what an ended one missed. A remote the organization does not know, or
     * one Skills cannot read, answers an empty list.
     *
     * @param principal the machine token's principal
     * @param remoteUrl the checkout's git remote, raw
     * @param branch    the checkout's branch
     * @return the pending feedback, oldest first, at most 50
     */
    List<PlanFeedbackDeliveryResponse> pendingForBranch(MachinePrincipal principal, String remoteUrl, String branch);

    /**
     * The plans a session of the token's user waits on for a verdict: every
     * {@link com.korur.oba.apps.skills.plan.enums.PlanKind#SPEC} and
     * {@link com.korur.oba.apps.skills.plan.enums.PlanKind#SESSION} plan whose latest version the session wrote and that
     * is still {@link com.korur.oba.apps.skills.plan.enums.PlanReviewState#OPEN}, and the plan of the session changed
     * last whatever its state, so the session sees the verdict once it is given. A session Skills has not received yet,
     * and a session of another user, answer an empty list.
     *
     * @param principal the machine token's principal
     * @param query     the Claude Code session id; its fixed order puts the plan changed last first
     * @return the plans, the plan changed last first
     */
    List<PlanVerdictResponse> getSessionPlans(MachinePrincipal principal, PlanSessionPlansQueryRequest query);
}
