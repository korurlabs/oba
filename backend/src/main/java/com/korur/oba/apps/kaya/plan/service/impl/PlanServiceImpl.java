package com.korur.oba.apps.kaya.plan.service.impl;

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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.identity.helper.UserDisplayNameHelper;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.FileHashUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.plan.constant.PlanConstant;
import com.korur.oba.apps.kaya.plan.constant.service.PlanServiceLogConstant;
import com.korur.oba.apps.kaya.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.kaya.plan.dto.request.PlanSessionApprovalRequest;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.enums.PlanVersionSource;
import com.korur.oba.apps.kaya.plan.event.AgentPlanReviewedEvent;
import com.korur.oba.apps.kaya.plan.mapper.PlanMapper;
import com.korur.oba.apps.kaya.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.kaya.plan.service.PlanQueryService;
import com.korur.oba.apps.kaya.plan.service.PlanService;
import com.korur.oba.apps.kaya.plan.validator.PlanValidator;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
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
    private final KayaUserQueryService kayaUserQueryService;
    private final UserAccessHelper userAccessHelper;
    private final AgentValidator agentValidator;
    private final PlanValidator planValidator;
    private final PlanMapper planMapper;
    private final LoggingService loggingService;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;

    @Override
    @Transactional
    public PlanFeedbackResponse giveFeedback(User user, UUID organizationId, UUID planId, PlanFeedbackRequest request) {
        // The CLI injects plan feedback into the plan owner's live session, so only a person gives it.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_KAYA_PLAN_FEEDBACK);
        // The plan row is locked before the version is checked, so a version stored by the ingest
        // meanwhile either commits first and makes this version old, or waits for this decision.
        Plan plan = lockedPlan(organizationId, planId);
        if (plan.getKind() == PlanKind.AGENT) {
            // An AGENT plan is written from a ticket that may sit on a board the member cannot open, so only
            // the people who may read it write into it: an ADMIN or OWNER, or the owner of an agent that wrote
            // one of its versions. Checked before the version lookup, so a refused member learns nothing of
            // the plan's versions; a decision then also needs the decider rule below.
            userAccessHelper.requireAdminOrAgentOwner(user, organizationId, planRepository.findAgentUserIdsOfPlan(plan.getId()));
        }
        PlanVersion version = planVersionRepository.findByPlanIdAndNumber(plan.getId(), request.versionNumber()).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.VERSION_NOT_FOUND, request.versionNumber(), planId);
            return new NotFoundException(ExceptionDomainKayaError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, planId.toString(), PlanConstant.FIELD_VERSION_NUMBER, request.versionNumber()));
        });
        requireValidFeedback(user, plan, version, request);
        // A decision speaks about the latest version; an older version takes only comments.
        planValidator.ensureDecisionOnLatestVersion(user.getId(), plan, version, request.decision());
        boolean agentDecision = plan.getKind() == PlanKind.AGENT
                && PlanConstant.DECIDING_DECISIONS.contains(request.decision());
        if (agentDecision) {
            requireAgentPlanDecider(user, organizationId, plan, version, request.decision());
        } else if (request.decision() == PlanFeedbackDecision.APPROVE) {
            userAccessHelper.requireAdminOrSelf(user, organizationId, plan.getUserId());
        }

        PlanFeedback feedback = planFeedbackRepository.save(
                planMapper.toFeedbackEntity(plan.getId(), version.getId(), user.getId(), request));
        switch (request.decision()) {
            case APPROVE -> plan.setReviewState(PlanReviewState.APPROVED);
            case REQUEST_CHANGES -> plan.setReviewState(PlanReviewState.CHANGES_REQUESTED);
            case COMMENT -> {
                // A comment is review input, not a decision; the state stays as it is.
            }
        }
        plan.setOpenFeedbackCount(plan.getOpenFeedbackCount() + 1);
        planRepository.save(plan);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_RECORDED,
                user.getId(), request.decision(), planId, version.getNumber(), plan.getReviewState());
        if (agentDecision) {
            // The run the decision asks for is queued after the commit, so a decision that rolls back
            // queues nothing.
            applicationEventPublisher.publishEvent(new AgentPlanReviewedEvent(organizationId, plan.getTicketId(),
                    plan.getId(), version.getId()));
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.AGENT_PLAN_DECIDED,
                    plan.getId(), plan.getTicketId(), request.decision(), version.getNumber(), user.getId());
        }
        return planMapper.toFeedbackResponse(feedback, version.getNumber(),
                planMapper.toReferenceResponse(user.getId(), UserDisplayNameHelper.displayNameOf(user)));
    }

    @Override
    @Transactional
    public void withdrawFeedback(User user, UUID organizationId, UUID planId, UUID feedbackId) {
        Plan plan = lockedPlan(organizationId, planId);
        PlanFeedback feedback = planFeedbackRepository.findByIdAndPlanId(feedbackId, plan.getId()).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_NOT_FOUND, feedbackId, planId);
            return new NotFoundException(ExceptionDomainKayaError.NOT_PLAN_FOUND,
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
            throw new ConflictException(ExceptionDomainKayaError.PLN_FEEDBACK_DELIVERED,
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
        User tokenUser = kayaUserQueryService.getEntityById(principal.userId());
        // An approval from a terminal stands for the person at that terminal, so an agent's run never approves the
        // plan its own session wrote. Refused before any lookup, so an agent gets the same answer whatever it names.
        agentValidator.ensureCallerIsNotAgent(tokenUser, AgentConstant.ACTION_KAYA_PLAN_SESSION_APPROVE);
        // Lock the plan first, so a new version or a decision in Kaya either lands before this approval or waits.
        Plan plan = lockedPlan(principal.organizationId(), planId);
        // The session the approval was given in, as Kaya received it in the machine's organization.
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
        return planMapper.toVerdictResponse(plan, planQueryService.getPlanPageUrl(plan.getId()));
    }

    /**
     * Records the approval of the plan's own user on the version the user read, and sets the plan
     * {@link PlanReviewState#APPROVED}. The approval counts as delivered to the session that gave it, so it never waits
     * for delivery and the plan's count of undelivered feedback stays as it is. A plan already
     * {@link PlanReviewState#APPROVED}, by this session or in Kaya, keeps that approval and gets no second one.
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

    /**
     * The rule of a decision on an AGENT plan. An approval lets an agent change a repository and a
     * request for changes spends another plan run, so only an ADMIN or OWNER decides, never the plan's
     * own agent, and only once per version: the decision has queued its run.
     */
    private void requireAgentPlanDecider(User user, UUID organizationId, Plan plan, PlanVersion version,
            PlanFeedbackDecision decision) {
        planValidator.ensureNotOwnAgentDecision(user, plan, decision);
        userAccessHelper.requireAdmin(user, organizationId);
        planValidator.ensureAgentPlanOpen(user, plan, version, decision);
    }

    private Plan lockedPlan(UUID organizationId, UUID planId) {
        return planRepository.findByIdAndOrganizationIdForUpdate(planId, organizationId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.PLAN_NOT_FOUND, planId, organizationId);
            return new NotFoundException(ExceptionDomainKayaError.NOT_PLAN_FOUND,
                    Map.of(PlanConstant.FIELD_PLAN_ID, planId.toString()));
        });
    }

    /**
     * The rules a feedback must meet on its own version: a comment unless it approves, and a line
     * range that has both bounds in order within the version's lines, or no range at all.
     */
    private void requireValidFeedback(User user, Plan plan, PlanVersion version, PlanFeedbackRequest request) {
        if (request.decision() != PlanFeedbackDecision.APPROVE && request.comment() == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_COMMENT_MISSING,
                    request.decision(), plan.getId(), user.getId());
            throw new ValidationException(ExceptionDomainKayaError.PLN_FEEDBACK_INVALID,
                    Map.of(PlanConstant.FIELD_COMMENT, PlanConstant.COMMENT_REQUIRED_MESSAGE));
        }
        Integer start = request.lineStart();
        Integer end = request.lineEnd();
        if (start == null && end == null) {
            return;
        }
        String refusal = null;
        String field = PlanConstant.FIELD_LINE_END;
        if (start == null || end == null) {
            refusal = PlanConstant.LINE_BOUNDS_PAIRED_MESSAGE;
            field = start == null ? PlanConstant.FIELD_LINE_START : PlanConstant.FIELD_LINE_END;
        } else if (end < start) {
            refusal = PlanConstant.LINE_BOUNDS_ORDER_MESSAGE;
        } else if (end > version.getLineCount()) {
            refusal = PlanConstant.LINE_BOUNDS_RANGE_MESSAGE;
        }
        if (refusal == null) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, PlanServiceLogConstant.FEEDBACK_LINES_INVALID,
                plan.getId(), version.getNumber(), user.getId(), start, end, version.getLineCount());
        Map<String, Object> errorValues = new HashMap<>();
        errorValues.put(field, refusal);
        errorValues.put(PlanConstant.FIELD_LINE_COUNT, version.getLineCount());
        throw new ValidationException(ExceptionDomainKayaError.PLN_FEEDBACK_INVALID, errorValues);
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
