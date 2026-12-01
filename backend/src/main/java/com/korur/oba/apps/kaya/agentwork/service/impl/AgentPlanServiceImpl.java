package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentRunServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPlanDecisionRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentPlanSubmitRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentPlanVersionResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlan;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPlanDecision;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPlanState;
import com.korur.oba.apps.kaya.agentwork.event.AgentPlanDecidedEvent;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentRunProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPlanService;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.FileHashUtil;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Implementation of the plan writes of agent runs.
 *
 * A version number is the ticket's highest number plus one, and the database refuses a second version
 * with the same number, so of two submits that race on one ticket the second is answered with a conflict
 * instead of storing two versions under one number.
 */
@Service
@RequiredArgsConstructor
public class AgentPlanServiceImpl implements AgentPlanService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPlanServiceImpl.class);

    private final AgentPlanRepository agentPlanRepository;
    private final AgentRunQueryService agentRunQueryService;
    private final AgentRunValidator agentRunValidator;
    private final AgentRunProperties agentRunProperties;
    private final AgentRunMapper agentRunMapper;
    private final TicketQueryService ticketQueryService;
    private final CommentService commentService;
    private final Clock clock;
    private final LoggingService loggingService;
    private final AgentValidator agentValidator;
    private final BoardAccessService boardAccessService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final ApplicationEventPublisher applicationEventPublisher;

    @Override
    @Transactional
    public AgentPlanVersionResponse submit(User agent, UUID runId, AgentPlanSubmitRequest request) {
        AgentRun run = agentRunQueryService.getRunOfAgent(agent, runId);
        agentRunValidator.ensurePlanRun(run);
        agentRunValidator.ensureRunning(run);
        String repository = agentRunValidator.ensureRepositoryAllowed(run, request.repository(),
                agentRunProperties.getAllowedRepositories());
        agentRunValidator.ensureFileScope(run, request.fileScope());
        // A person's cancel, a session's fail or finish and a ticket change end a run only while they hold
        // its ticket row. Under that row the run's stored state holds until this submit commits, so a run
        // ended since the first read stores no version. A ticket gone now cancelled the run with it.
        if (run.getTicketId() == null || !ticketQueryService.lockForUpdate(run.getTicketId())) {
            throw agentRunValidator.ticketClosed(run);
        }
        agentRunValidator.ensureStillRunning(run, agentRunQueryService.getStoredState(run));
        Ticket ticket = ticketQueryService.findEntityById(run.getTicketId())
                .orElseThrow(() -> agentRunValidator.ticketClosed(run));

        int superseded = agentPlanRepository.supersede(run.getTicketId(), AgentPlanState.PROPOSED,
                AgentPlanState.SUPERSEDED, Instant.now(clock));
        int versionNumber = agentPlanRepository.findMaxVersionNumber(run.getTicketId()) + 1;
        AgentPlan plan = storePlan(run, AgentPlan.builder()
                .organizationId(run.getOrganizationId())
                .ticketId(run.getTicketId())
                .agentUserId(run.getAgentUserId())
                .runId(run.getId())
                .versionNumber(versionNumber)
                .repositoryFullName(repository)
                .content(request.content())
                .contentSha256(FileHashUtil.sha256Hex(request.content().getBytes(StandardCharsets.UTF_8)))
                .ticketSha256(run.getServedSha256())
                .fileScope(request.fileScope().toArray(new String[0]))
                .build());

        commentService.createAgentComment(agent, ticket,
                String.format(AgentRunConstant.COMMENT_PLAN_WAITING, versionNumber, ticket.getKey()));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_SUBMITTED,
                runId, run.getTicketId(), plan.getId(), versionNumber, superseded);
        return agentRunMapper.toPlanVersionResponse(plan);
    }

    @Override
    @Transactional
    public AgentPlanVersionResponse decide(User user, UUID organizationId, UUID boardId, UUID ticketId, UUID planId,
                                           AgentPlanDecisionRequest request) {
        // An approval starts a build that works in the repository, so an agent session never decides,
        // whatever role its owner gave it: text the session read could steer it to approve its own plan.
        agentValidator.ensureCallerIsNotAgent(user, AgentConstant.ACTION_AGENT_PLAN_DECIDE);
        ensureApprover(organizationId, user);
        boardAccessService.verifyBoardAccess(organizationId, boardId, user.getId(), BoardMemberRole.MEMBER);
        // A submit takes the ticket row before it supersedes and adds versions, so under this row and the
        // plan row the newest version and the plan's state hold until the decision commits.
        if (!ticketQueryService.lockForUpdate(ticketId)) {
            throw agentRunValidator.ticketNotInBoard(boardId, ticketId);
        }
        ticketQueryService.findEntityById(ticketId)
                .filter((Ticket ticket) -> ticket.getBoard() != null && boardId.equals(ticket.getBoard().getId()))
                .orElseThrow(() -> agentRunValidator.ticketNotInBoard(boardId, ticketId));
        AgentPlan plan = agentPlanRepository.findByIdForUpdate(planId)
                .filter((AgentPlan found) -> organizationId.equals(found.getOrganizationId())
                        && ticketId.equals(found.getTicketId()))
                .orElseThrow(() -> agentRunValidator.planNotFound(planId, ticketId));
        agentRunValidator.ensureLatestProposed(plan, request.versionNumber(),
                agentPlanRepository.findMaxVersionNumber(ticketId));
        String comment = request.comment() == null ? null : request.comment().trim();
        agentRunValidator.ensureRejectionComment(planId, request.decision(), comment);

        plan.setState(request.decision() == AgentPlanDecision.APPROVE ? AgentPlanState.APPROVED
                : AgentPlanState.REJECTED);
        plan.setDecidedByUserId(user.getId());
        plan.setDecidedAt(Instant.now(clock));
        plan.setDecisionComment(comment == null || comment.isEmpty() ? null : comment);
        AgentPlan decided = agentPlanRepository.saveAndFlush(plan);
        applicationEventPublisher.publishEvent(new AgentPlanDecidedEvent(organizationId, ticketId, planId));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, AgentRunServiceLogConstant.PLAN_DECIDED,
                planId, ticketId, decided.getVersionNumber(), decided.getState(), user.getId());
        return agentRunMapper.toPlanVersionResponse(decided);
    }

    /**
     * Allows a decision only for a human ADMIN or OWNER of the organization, the approvers of agent work: a
     * board MEMBER may ask for work, but approving a plan lets an agent change the repository.
     */
    private void ensureApprover(UUID organizationId, User user) {
        OrganizationMemberRole role = organizationMemberQueryService.findMember(organizationId, user.getId())
                .map(OrganizationMember::getRole)
                .orElse(null);
        if (role == null || !role.isAtLeast(OrganizationMemberRole.ADMIN)) {
            throw agentRunValidator.notApprover(organizationId, user.getId(), role);
        }
    }

    /**
     * Stores the version at once, so a version another run stored meanwhile under the same number is
     * refused here as a conflict and not at the commit.
     */
    private AgentPlan storePlan(AgentRun run, AgentPlan plan) {
        try {
            return agentPlanRepository.saveAndFlush(plan);
        } catch (DataIntegrityViolationException exception) {
            agentRunValidator.ensureNoParallelPlan(exception, run);
            throw exception;
        }
    }
}
