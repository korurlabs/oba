package com.korur.oba.apps.skills.plan.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.FileHashUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.plan.constant.PlanConstant;
import com.korur.oba.apps.skills.plan.constant.service.PlanServiceLogConstant;
import com.korur.oba.apps.skills.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanSessionApprovalRequest;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanFeedback;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.enums.PlanVersionSource;
import com.korur.oba.apps.skills.plan.event.AgentPlanReviewedEvent;
import com.korur.oba.apps.skills.plan.event.AgentPlanSubmittedEvent;
import com.korur.oba.apps.skills.plan.mapper.PlanMapper;
import com.korur.oba.apps.skills.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.skills.plan.repository.PlanRepository;
import com.korur.oba.apps.skills.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;
import com.korur.oba.apps.skills.plan.service.PlanService;
import com.korur.oba.apps.skills.plan.validator.PlanValidator;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;

@Service
@RequiredArgsConstructor
public class PlanServiceImpl implements PlanService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PlanServiceImpl.class);

    private final PlanRepository planRepository;
    private final PlanVersionRepository planVersionRepository;
    private final PlanFeedbackRepository planFeedbackRepository;
    private final PlanQueryService planQueryService;
    private final SessionQueryService sessionQueryService;
    private final SkillsUserQueryService skillsUserQueryService;
    private final UserAccessHelper userAccessHelper;
    private final AgentValidator agentValidator;
    private final PlanValidator planValidator;
    // Lets only the configured reviewer agent decide an agent's plan in an admin's place.
    private final AgentReviewValidator agentReviewValidator;
    // Keeps that agent to the plans inside the folder its review list limits it to.
    private final AgentReviewFolderValidator agentReviewFolderValidator;
    private final PlanMapper planMapper;
    private final LoggingService loggingService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;

    @Override
    @Transactional
    public PlanFeedbackResponse giveFeedback(User user, UUID organizationId, UUID planId, PlanFeedbackRequest request) {
        // Record who gives which feedback on which version of which plan.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_RECORDING,
                request.decision(), user.getId(), planId, request.versionNumber());
        // The CLI injects plan feedback into the plan owner's live session, so only a person gives it.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_SKILLS_PLAN_FEEDBACK);
        // The plan row is locked before the version is checked, so a version stored by the ingest
        // meanwhile either commits first and makes this version old, or waits for this decision.
        Plan plan = lockedPlan(organizationId, planId);
        // An agent's plan comes from a ticket the member may not open, so only its readers give feedback on it.
        requireAgentPlanReader(user, organizationId, plan);
        // The version the reviewer read, which must exist.
        PlanVersion version = planValidator.ensureVersionExists(user.getId(), plan, request.versionNumber());
        // A request for changes or a comment says what to change, so only an approval may come without words.
        planValidator.ensureCommentUnlessApproval(user.getId(), plan, request);
        // The lines the feedback points at must be lines of the version the reviewer read.
        planValidator.ensureLinesWithinTheVersion(user.getId(), plan, version, request);
        // A decision speaks about the latest version; an older version takes only comments.
        planValidator.ensureDecisionOnLatestVersion(user.getId(), plan, version, request.decision());
        // An approval or a request for changes on an agent's plan queues the agent's next run.
        boolean decidesAnAgentPlan = isAgentPlanDecision(plan, request.decision());
        // Only the people who may decide the plan approve it or send it back; a comment needs no further right.
        requireRightToDecide(user, organizationId, plan, version, request.decision(), decidesAnAgentPlan);
        // Store the feedback on the version it speaks about.
        PlanFeedback feedback = planFeedbackRepository.save(
                planMapper.toFeedbackEntity(plan.getId(), version.getId(), user.getId(), request));
        // An approval or a request for changes becomes the plan's verdict; a comment leaves the verdict as it is.
        recordTheVerdict(plan, request.decision());
        // The new feedback is not delivered yet, so the plan counts one more open feedback.
        plan.setOpenFeedbackCount(plan.getOpenFeedbackCount() + 1);
        // Store the plan's verdict and its count of open feedback.
        planRepository.save(plan);
        // A decision on an agent's plan queues the run it asks for, once this decision commits.
        queueTheNextAgentRun(organizationId, plan, version, decidesAnAgentPlan);
        // Record the feedback and the plan's verdict after it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_RECORDED,
                user.getId(), request.decision(), planId, version.getNumber(), plan.getReviewState());
        // Show the reviewer the feedback as stored, with the reviewer's name as its author.
        return planMapper.toFeedbackResponse(feedback, version);
    }

    @Override
    @Transactional
    public AgentPlanReviewDecisionResponse decideAsReviewerAgent(User reviewer, AgentPlanReviewDecisionRequest request) {
        // Record which agent gives which verdict on which version of which plan.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.REVIEWER_AGENT_DECIDING,
                reviewer.getId(), request.decision(), request.planId(), request.versionId());
        // Only the configured reviewer agent decides an agent's plan in an admin's place; any other caller is
        // refused before the plan is read, so it learns nothing of the plan.
        agentReviewValidator.ensureReviewerAgent(reviewer);
        // The reviewer agent acts in its own organization, the one its machine token belongs to.
        UUID organizationId = reviewer.getAgentDetail().getOrganizationId();
        // The plan row is locked before the version is checked, so a version the agent stores meanwhile either
        // commits first and makes this version old, or waits for this verdict.
        Plan plan = lockedPlan(organizationId, request.planId());
        // The reviewer agent decides agents' plans only; a person's plan answers as not found.
        planValidator.ensureAgentPlan(reviewer.getId(), plan);
        // The repository the plan changes, as the reviewer names it on GitHub.
        String repository = planQueryService.findAgentPlanRepository(organizationId, plan.getId());
        // The reviewer agent's authority over plans reaches no further than the repositories whose pull requests it
        // reviews, so a plan for any other repository is refused before its version is read and waits for an admin.
        // A repository listed with only a folder passes here, so the version's file scope is checked below.
        agentReviewValidator.ensureRepositoryOrFolderListed(repository);
        // The version the reviewer read, which must be a version of this plan.
        PlanVersion version = planValidator.ensureVersionOfThePlan(reviewer.getId(), plan, request.versionId());
        // Where the list names only a folder, a version not known to stay inside it waits for an admin.
        agentReviewFolderValidator.ensurePlanInsideFolder(organizationId, repository, version.getId());
        // The verdict is given as the feedback an admin gives, so the same checks and storage apply to it.
        PlanFeedbackRequest feedbackRequest = planMapper.toFeedbackRequest(request, version);
        // A request for changes says what to change, so only an approval may come without words.
        planValidator.ensureCommentUnlessApproval(reviewer.getId(), plan, feedbackRequest);
        // A verdict speaks about the latest version, never about content the agent has already replaced.
        planValidator.ensureDecisionOnLatestVersion(reviewer.getId(), plan, version, feedbackRequest.decision());
        // The plan's own agent never decides its plan, so a reviewer agent that wrote the plan cannot approve it.
        planValidator.ensureNotOwnAgentDecision(reviewer, plan, feedbackRequest.decision());
        // A version takes one decision, because that decision has already queued its run.
        planValidator.ensureAgentPlanOpen(reviewer, plan, version, feedbackRequest.decision());
        // Store the verdict on the version it speaks about.
        PlanFeedback feedback = planFeedbackRepository.save(
                planMapper.toFeedbackEntity(plan.getId(), version.getId(), reviewer.getId(), feedbackRequest));
        // The verdict becomes the plan's review state.
        recordTheVerdict(plan, feedbackRequest.decision());
        // The new feedback is not delivered yet, so the plan counts one more open feedback.
        plan.setOpenFeedbackCount(plan.getOpenFeedbackCount() + 1);
        // Store the plan's verdict and its count of open feedback.
        planRepository.save(plan);
        // Every verdict decides the agent's plan, so it queues the run it asks for once it commits.
        queueTheNextAgentRun(organizationId, plan, version, true);
        // Record the verdict and the plan's review state after it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.REVIEWER_AGENT_DECIDED,
                reviewer.getId(), request.decision(), plan.getId(), version.getNumber(), plan.getReviewState());
        // Show the reviewer agent the verdict as stored.
        return planMapper.toAgentPlanReviewDecisionResponse(feedback, request.decision());
    }

    /**
     * Lets only the people who may read an {@link PlanKind#AGENT} plan give feedback on it. Such a plan is written
     * from a ticket that may sit on a board the member cannot open, so only an
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#ADMIN} or
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#OWNER}, or the owner of an agent that
     * wrote one of its versions, writes into it. Checked before the version lookup, so a refused member learns
     * nothing of the plan's versions; a decision then also needs the right to decide the plan.
     */
    private void requireAgentPlanReader(User user, UUID organizationId, Plan plan) {
        // Every member may give feedback on a SPEC or SESSION plan, so only an AGENT plan is checked.
        if (plan.getKind() == PlanKind.AGENT) {
            userAccessHelper.requireAdminOrAgentOwner(user, organizationId,
                    planRepository.findAgentUserIdsOfPlan(plan.getId()));
        }
    }

    /**
     * Whether the feedback decides an {@link PlanKind#AGENT} plan: an {@link PlanFeedbackDecision#APPROVE} or a
     * {@link PlanFeedbackDecision#REQUEST_CHANGES} there queues the agent's next run, while a comment decides nothing.
     */
    private static boolean isAgentPlanDecision(Plan plan, PlanFeedbackDecision decision) {
        // Only an agent's plan has a run that a decision queues.
        if (plan.getKind() != PlanKind.AGENT) {
            return false;
        }
        // An approval or a request for changes decides the plan; a comment does not.
        return PlanConstant.DECIDING_DECISIONS.contains(decision);
    }

    /**
     * Lets only the people who may decide a plan approve it or send it back. An approval of an {@link PlanKind#AGENT}
     * plan lets an agent change a repository and a request for changes spends another plan run, so a decision there
     * comes only from an {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#ADMIN} or
     * {@link com.korur.oba.shrine.organization.enums.OrganizationMemberRole#OWNER}, never from the plan's own agent,
     * and only once per version, because that decision has queued its run. An {@link PlanFeedbackDecision#APPROVE} of
     * any other plan comes from the plan's own user or an admin or owner. A request for changes on such a plan, and
     * every comment, needs no further right.
     */
    private void requireRightToDecide(User user, UUID organizationId, Plan plan, PlanVersion version,
            PlanFeedbackDecision decision, boolean decidesAnAgentPlan) {
        // A decision on an agent's plan follows that plan's own rule of who decides.
        if (decidesAnAgentPlan) {
            // The plan's own agent never decides its plan.
            planValidator.ensureNotOwnAgentDecision(user, plan, decision);
            // Only an admin or owner lets an agent change a repository or spend another plan run.
            userAccessHelper.requireAdmin(user, organizationId);
            // A version takes one decision, because that decision has already queued its run.
            planValidator.ensureAgentPlanOpen(user, plan, version, decision);
            return;
        }
        // Any other plan is approved only by its own user or an admin.
        if (decision == PlanFeedbackDecision.APPROVE) {
            userAccessHelper.requireAdminOrSelf(user, organizationId, plan.getUserId());
        }
    }

    /**
     * Sets the plan's verdict from the decision: an {@link PlanFeedbackDecision#APPROVE} makes it
     * {@link PlanReviewState#APPROVED} and a {@link PlanFeedbackDecision#REQUEST_CHANGES} makes it
     * {@link PlanReviewState#CHANGES_REQUESTED}. A {@link PlanFeedbackDecision#COMMENT} is review input, not a
     * decision, so the verdict stays as it is.
     */
    private static void recordTheVerdict(Plan plan, PlanFeedbackDecision decision) {
        // Each decision sets its own verdict, and a comment leaves the verdict as it is.
        switch (decision) {
            case APPROVE -> plan.setReviewState(PlanReviewState.APPROVED);
            case REQUEST_CHANGES -> plan.setReviewState(PlanReviewState.CHANGES_REQUESTED);
            case COMMENT -> {
                // A comment is review input, not a decision; the state stays as it is.
            }
        }
    }

    /**
     * Asks for the run a decision on an {@link PlanKind#AGENT} plan calls for, by publishing an
     * {@link AgentPlanReviewedEvent}. Its listener queues the run after the commit, so a decision that rolls back
     * queues nothing.
     */
    private void queueTheNextAgentRun(UUID organizationId, Plan plan, PlanVersion version, boolean decidesAnAgentPlan) {
        // Only a decision on an agent's plan asks for a run; a comment, or feedback on another plan, queues nothing.
        if (decidesAnAgentPlan) {
            applicationEventPublisher.publishEvent(new AgentPlanReviewedEvent(organizationId, plan.getTicketId(),
                    plan.getId(), version.getId()));
        }
    }

    @Override
    @Transactional
    public void withdrawFeedback(User user, UUID organizationId, UUID planId, UUID feedbackId) {
        Plan plan = lockedPlan(organizationId, planId);
        PlanFeedback feedback = planFeedbackRepository.findByIdAndPlanId(feedbackId, plan.getId()).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_NOT_FOUND, feedbackId, planId);
            return new NotFoundException(ExceptionDomainSkillsError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, planId.toString(), PlanConstant.FIELD_FEEDBACK_ID, feedbackId.toString()));
        });
        if (!feedback.getReviewerId().equals(user.getId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_NOT_OWN,
                    user.getId(), feedbackId, feedback.getReviewerId(), planId);
            throw new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                    Map.of(PlanConstant.FIELD_FEEDBACK_ID, feedbackId.toString()));
        }
        planValidator.ensureAgentDecisionWithdrawable(plan, feedback, user.getId());
        if (feedback.getDeliveredAt() != null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_ALREADY_DELIVERED,
                    feedbackId, planId, feedback.getDeliveredSessionId(), user.getId());
            throw new ConflictException(ExceptionDomainSkillsError.PLN_FEEDBACK_DELIVERED,
                    Map.of(PlanConstant.FIELD_FEEDBACK_ID, feedbackId.toString()));
        }

        planFeedbackRepository.delete(feedback);
        planFeedbackRepository.flush();
        plan.setOpenFeedbackCount(Math.max(plan.getOpenFeedbackCount() - 1, 0));
        if (PlanConstant.DECIDING_DECISIONS.contains(feedback.getDecision())) {
            plan.setReviewState(reviewStateOfLatestVersion(plan));
        }
        planRepository.save(plan);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_WITHDRAWN,
                user.getId(), feedbackId, planId, plan.getReviewState());
    }

    @Override
    @Transactional
    public int acknowledge(MachinePrincipal principal, String sessionId, List<UUID> feedbackIds) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.ACKNOWLEDGING_FEEDBACK,
                feedbackIds.size(), sessionId, principal.userId(), principal.organizationId());
        Set<UUID> ids = new HashSet<>(feedbackIds);
        Instant deliveredAt = Instant.now(clock);
        int acknowledged = 0;
        // Plans are locked in id order, so two acknowledgements of overlapping plans never wait on
        // each other in a cycle.
        for (UUID planId : new TreeSet<>(planFeedbackRepository.findPlanIdsOfPending(ids))) {
            // The lock is taken before the rows are marked, so a concurrent acknowledgement or
            // withdrawal of the same rows sees them marked and lowers the count only once.
            Optional<Plan> locked = planRepository.findByIdAndOrganizationIdForUpdate(planId, principal.organizationId());
            // An AGENT plan's feedback reaches its agent only through the brief of the run it queues, so no
            // session marks it delivered.
            if (locked.isEmpty() || !locked.get().getUserId().equals(principal.userId())
                    || locked.get().getKind() == PlanKind.AGENT) {
                continue;
            }
            Plan plan = locked.get();
            int marked = planFeedbackRepository.markDelivered(plan.getId(), ids, sessionId, deliveredAt);
            if (marked == 0) {
                continue;
            }
            plan.setOpenFeedbackCount(Math.max(plan.getOpenFeedbackCount() - marked, 0));
            planRepository.save(plan);
            acknowledged += marked;
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_ACKNOWLEDGED,
                    marked, plan.getId(), sessionId, plan.getOpenFeedbackCount());
        }
        return acknowledged;
    }

    @Override
    @Transactional
    public PlanVerdictResponse approveFromSession(MachinePrincipal principal, UUID planId,
            PlanSessionApprovalRequest request) {
        // Record who approves which version of which plan, and from which session.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.SESSION_APPROVAL_RECORDING,
                principal.userId(), planId, request.versionNumber(), request.sessionId());
        // The user the machine token belongs to: a person at a laptop, or an agent whose hosted run holds the token.
        User tokenUser = skillsUserQueryService.getEntityById(principal.userId());
        // An approval from a terminal stands for the person at that terminal, so an agent's run never approves the
        // plan its own session wrote. Refused before any lookup, so an agent gets the same answer whatever it names.
        agentValidator.ensureCallerIsNotAgent(tokenUser, AgentConstant.ACTION_SKILLS_PLAN_SESSION_APPROVE);
        // Lock the plan first, so a new version or a decision in Skills either lands before this approval or waits.
        Plan plan = lockedPlan(principal.organizationId(), planId);
        // The session the approval was given in, as Skills received it in the machine's organization.
        Session session = sessionQueryService.getEntityBySessionId(principal.organizationId(), request.sessionId());
        // Only the machine's own user approves from a terminal, and only in the session that wrote the plan.
        planValidator.ensurePlanOfTheSession(principal, plan, session);
        // The version the user read in the terminal, which must exist.
        PlanVersion approvedVersion = planValidator.ensureVersionExists(principal.userId(), plan, request.versionNumber());
        // The approval speaks about the version the user read; a newer version needs its own verdict.
        planValidator.ensureDecisionOnLatestVersion(principal.userId(), plan, approvedVersion, PlanFeedbackDecision.APPROVE);
        // A plan sent back for changes, or closed, no longer waits for this session's approval.
        planValidator.ensureAwaitingSessionApproval(principal, plan, request.sessionId());
        // Record the approval once; a repeated call finds the plan approved and records nothing.
        recordApprovalUnlessApproved(principal, plan, approvedVersion, session);
        // Record where the plan stands now.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.SESSION_APPROVAL_RECORDED,
                planId, approvedVersion.getNumber(), plan.getReviewState(), principal.userId(), request.sessionId());
        // The session shows the plan's page and its verdict.
        return planMapper.toVerdictResponse(plan);
    }

    /**
     * Records the approval of the plan's own user on the version the user read, and sets the plan
     * {@link PlanReviewState#APPROVED}. The approval counts as delivered to the session that gave it, so it never waits
     * for delivery and the plan's count of undelivered feedback stays as it is. A plan already
     * {@link PlanReviewState#APPROVED}, by this session or in Skills, keeps that approval and gets no second one.
     */
    private void recordApprovalUnlessApproved(MachinePrincipal principal, Plan plan, PlanVersion approvedVersion,
            Session session) {
        // An approval already given stays the only one, so a retried call changes nothing.
        if (plan.getReviewState() == PlanReviewState.APPROVED) {
            return;
        }
        planFeedbackRepository.save(planMapper.toSessionApprovalEntity(plan.getId(), approvedVersion.getId(),
                principal.userId(), Instant.now(clock), session.getSessionId()));
        plan.setReviewState(PlanReviewState.APPROVED);
        planRepository.save(plan);
    }

    @Override
    @Transactional
    public PlanVersion submitAgentVersion(UUID organizationId, UUID ticketId, UUID agentUserId, UUID repositoryId,
            String title, String content) {
        Instant now = Instant.now(clock);
        String planTitle = title.length() > PlanConstant.TITLE_MAX_LENGTH
                ? title.substring(0, PlanConstant.TITLE_MAX_LENGTH)
                : title;
        Plan plan = planRepository.findByOrganizationIdAndTicketIdAndKind(organizationId, ticketId, PlanKind.AGENT)
                .map((Plan found) -> lockedPlan(organizationId, found.getId()))
                .orElseGet(() -> createAgentPlan(organizationId, ticketId, agentUserId, repositoryId, planTitle, now));
        int number = plan.getLatestVersionNumber() + 1;
        PlanVersion version = planVersionRepository.save(PlanVersion.builder()
                .planId(plan.getId())
                .number(number)
                .source(PlanVersionSource.AGENT_RUN)
                .content(content)
                .contentSha256(FileHashUtil.sha256Hex(content.getBytes(StandardCharsets.UTF_8)))
                .lineCount((int) Math.max(1, content.lines().count()))
                .capturedAt(now)
                .build());
        plan.setTitle(planTitle);
        plan.setRepositoryId(repositoryId);
        plan.setUserId(agentUserId);
        plan.setLatestVersionNumber(number);
        plan.setLastChangedAt(now);
        // A decision applies to the version it was given on, so a new version is open for review again.
        plan.setReviewState(PlanReviewState.OPEN);
        planRepository.save(plan);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.AGENT_VERSION_ADDED,
                number, plan.getId(), ticketId, agentUserId);
        // Ask the reviewer agent for its verdict once the version has committed, so a version that rolls back is
        // never reviewed.
        applicationEventPublisher.publishEvent(
                new AgentPlanSubmittedEvent(organizationId, ticketId, plan.getId(), version.getId()));
        return version;
    }

    private Plan createAgentPlan(UUID organizationId, UUID ticketId, UUID agentUserId, UUID repositoryId,
            String title, Instant now) {
        Plan plan = planRepository.save(Plan.builder()
                .organizationId(organizationId)
                .repositoryId(repositoryId)
                .kind(PlanKind.AGENT)
                .ticketId(ticketId)
                .title(title)
                .userId(agentUserId)
                .lastChangedAt(now)
                .build());
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.AGENT_PLAN_CREATED,
                plan.getId(), ticketId, organizationId, agentUserId);
        return plan;
    }

    private Plan lockedPlan(UUID organizationId, UUID planId) {
        return planRepository.findByIdAndOrganizationIdForUpdate(planId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.PLAN_NOT_FOUND, planId, organizationId);
            return new NotFoundException(ExceptionDomainSkillsError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, planId.toString()));
        });
    }

    /** The last APPROVE or REQUEST_CHANGES on the latest version decides the state; without one it is OPEN. */
    private PlanReviewState reviewStateOfLatestVersion(Plan plan) {
        return planVersionRepository.findByPlanIdAndNumber(plan.getId(), plan.getLatestVersionNumber())
                .flatMap(latest -> planFeedbackRepository.findFirstByVersionIdAndDecisionInOrderByCreatedAtDescIdDesc(
                        latest.getId(), PlanConstant.DECIDING_DECISIONS))
                .map(decision -> decision.getDecision() == PlanFeedbackDecision.APPROVE
                        ? PlanReviewState.APPROVED : PlanReviewState.CHANGES_REQUESTED)
                .orElse(PlanReviewState.OPEN);
    }
}
