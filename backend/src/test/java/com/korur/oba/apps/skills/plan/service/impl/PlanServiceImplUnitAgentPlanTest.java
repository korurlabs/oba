package com.korur.oba.apps.skills.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackRequest;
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
import com.korur.oba.apps.skills.plan.validator.PlanValidator;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.FileHashUtil;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The AGENT plan rules of {@link PlanServiceImpl}: how an agent run submits a version, who may decide it,
 * that a decision is final and queues the run after commit, and that no session delivery marks AGENT
 * feedback delivered.
 */
@ExtendWith(MockitoExtension.class)
class PlanServiceImplUnitAgentPlanTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private PlanFeedbackRepository planFeedbackRepository;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private PlanMapper planMapper;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private PlanServiceImpl planService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID repositoryId = UUID.randomUUID();
    private final UUID agentUserId = UUID.randomUUID();
    private final User admin = User.builder().id(UUID.randomUUID()).build();

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        planService = new PlanServiceImpl(planRepository, planVersionRepository, planFeedbackRepository,
                mock(PlanQueryService.class), mock(SessionQueryService.class), mock(SkillsUserQueryService.class),
                userAccessHelper, agentValidator,
                new PlanValidator(planVersionRepository, loggingService), mock(AgentReviewValidator.class),
                mock(AgentReviewFolderValidator.class),
                planMapper, loggingService,
                applicationEventPublisher, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Plan agentPlan(PlanReviewState state, int latest) {
        return Plan.builder().id(UUID.randomUUID()).organizationId(organizationId).repositoryId(repositoryId)
                .kind(PlanKind.AGENT).ticketId(ticketId).title("t").userId(agentUserId).reviewState(state)
                .latestVersionNumber(latest).build();
    }

    private PlanVersion versionOf(Plan plan, int number) {
        return PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(number)
                .lineCount(10).build();
    }

    private PlanVersion givenLockedPlanWithVersion(Plan plan, int number) {
        PlanVersion version = versionOf(plan, number);
        when(planRepository.findByIdAndOrganizationIdForUpdate(plan.getId(), organizationId))
                .thenReturn(Optional.of(plan));
        when(planVersionRepository.findByPlanIdAndNumber(plan.getId(), number)).thenReturn(Optional.of(version));
        return version;
    }

    private void givenFeedbackSaved() {
        when(planMapper.toFeedbackEntity(any(), any(), any(), any()))
                .thenReturn(PlanFeedback.builder().id(UUID.randomUUID()).build());
        when(planFeedbackRepository.save(any(PlanFeedback.class)))
                .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> call.getArgument(0));
    }

    @Nested
    class GiveFeedbackOnAgentPlan {

        /**
         * An ADMIN's approval of the latest version of an open AGENT plan sets the plan to APPROVED with one open
         * feedback, checks the admin role rather than the admin-or-self rule of a session plan, and publishes the
         * reviewed event that queues the plan's run after commit.
         */
        @Test
        void approve_adminOnOpenPlan_approvesAndPublishesTheReviewedEvent() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 2);
            PlanVersion version = givenLockedPlanWithVersion(plan, 2);
            givenFeedbackSaved();

            planService.giveFeedback(admin, organizationId, plan.getId(),
                    new PlanFeedbackRequest(2, PlanFeedbackDecision.APPROVE, null, null, null, null));

            assertEquals(PlanReviewState.APPROVED, plan.getReviewState());
            assertEquals(1, plan.getOpenFeedbackCount());
            verify(userAccessHelper).requireAdmin(admin, organizationId);
            verify(userAccessHelper, never()).requireAdminOrSelf(any(), any(), any());
            verify(applicationEventPublisher).publishEvent(
                    new AgentPlanReviewedEvent(organizationId, ticketId, plan.getId(), version.getId()));
        }

        /**
         * An ADMIN's request for changes on an open AGENT plan sets the plan to CHANGES_REQUESTED and publishes the
         * reviewed event for that version, so the run the decision asks for is queued.
         */
        @Test
        void requestChanges_adminOnOpenPlan_marksChangesRequestedAndPublishesTheEvent() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 1);
            PlanVersion version = givenLockedPlanWithVersion(plan, 1);
            givenFeedbackSaved();

            planService.giveFeedback(admin, organizationId, plan.getId(),
                    new PlanFeedbackRequest(1, PlanFeedbackDecision.REQUEST_CHANGES, "split the migration",
                            null, null, null));

            assertEquals(PlanReviewState.CHANGES_REQUESTED, plan.getReviewState());
            verify(applicationEventPublisher).publishEvent(
                    new AgentPlanReviewedEvent(organizationId, ticketId, plan.getId(), version.getId()));
        }

        /**
         * The agent that wrote an AGENT plan may not approve it: the approval is refused with INCORRECT_ROLE, no
         * feedback is saved and no event is published, since an approval lets an agent change a repository.
         */
        @Test
        void approve_theAgentOfThePlan_throwsForbiddenAndRecordsNothing() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 1);
            givenLockedPlanWithVersion(plan, 1);
            User own = User.builder().id(agentUserId).build();

            ForbiddenException refusal = assertThrows(ForbiddenException.class, () -> planService.giveFeedback(
                    own, organizationId, plan.getId(),
                    new PlanFeedbackRequest(1, PlanFeedbackDecision.APPROVE, null, null, null, null)));

            assertEquals(ExceptionSecurityError.INCORRECT_ROLE.getCode(), refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        /**
         * A caller whom the admin role check refuses cannot approve an AGENT plan: the refusal reaches the caller, no
         * feedback is saved and no event is published.
         */
        @Test
        void approve_memberWithoutAdminRole_isRefusedAndRecordsNothing() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 1);
            givenLockedPlanWithVersion(plan, 1);
            doThrow(new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE))
                    .when(userAccessHelper).requireAdmin(admin, organizationId);

            assertThrows(ForbiddenException.class, () -> planService.giveFeedback(admin, organizationId,
                    plan.getId(), new PlanFeedbackRequest(1, PlanFeedbackDecision.APPROVE, null, null, null, null)));

            verify(planFeedbackRepository, never()).save(any());
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        /**
         * An approval of an AGENT plan that is already APPROVED is refused with conflict SKL_PLN_005, and no feedback
         * is saved and no event is published, because the first decision has already queued its run.
         */
        @Test
        void approve_planAlreadyDecided_throwsConflictAndRecordsNothing() {
            Plan plan = agentPlan(PlanReviewState.APPROVED, 1);
            givenLockedPlanWithVersion(plan, 1);

            ConflictException refusal = assertThrows(ConflictException.class, () -> planService.giveFeedback(
                    admin, organizationId, plan.getId(),
                    new PlanFeedbackRequest(1, PlanFeedbackDecision.APPROVE, null, null, null, null)));

            assertEquals("SKL_PLN_005", refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        /**
         * A second request for changes on an AGENT plan already in CHANGES_REQUESTED is refused with a conflict and
         * saves no feedback, so a version is decided only once.
         */
        @Test
        void requestChanges_planAlreadySentBack_throwsConflict() {
            Plan plan = agentPlan(PlanReviewState.CHANGES_REQUESTED, 1);
            givenLockedPlanWithVersion(plan, 1);

            assertThrows(ConflictException.class, () -> planService.giveFeedback(admin, organizationId,
                    plan.getId(), new PlanFeedbackRequest(1, PlanFeedbackDecision.REQUEST_CHANGES, "again",
                            null, null, null)));

            verify(planFeedbackRepository, never()).save(any());
        }

        /**
         * A comment on an open AGENT plan is review input, not a decision: the plan stays OPEN, no admin role is
         * checked and no reviewed event is published, so no run is queued.
         */
        @Test
        void comment_onAgentPlan_isNotADecisionAndQueuesNothing() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 1);
            givenLockedPlanWithVersion(plan, 1);
            givenFeedbackSaved();

            planService.giveFeedback(admin, organizationId, plan.getId(),
                    new PlanFeedbackRequest(1, PlanFeedbackDecision.COMMENT, "why this file?", null, null, null));

            assertEquals(PlanReviewState.OPEN, plan.getReviewState());
            verify(userAccessHelper, never()).requireAdmin(any(), any());
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        /**
         * A member who is neither an ADMIN nor the owner of one of the plan's agents is refused a comment with
         * INCORRECT_ROLE before any version or feedback is read, so the refused member learns nothing of the plan's
         * versions, and the plan is not saved.
         */
        @Test
        void comment_memberWhoMayNotReadThePlan_isRefusedBeforeAnyVersionIsReadAndRecordsNothing() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 1);
            when(planRepository.findByIdAndOrganizationIdForUpdate(plan.getId(), organizationId))
                    .thenReturn(Optional.of(plan));
            when(planRepository.findAgentUserIdsOfPlan(plan.getId())).thenReturn(List.of(agentUserId));
            User member = User.builder().id(UUID.randomUUID()).build();
            doThrow(new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                    Map.of("requiredRole", "ADMIN", "actualRole", "MEMBER")))
                    .when(userAccessHelper).requireAdminOrAgentOwner(member, organizationId, List.of(agentUserId));

            ForbiddenException refusal = assertThrows(ForbiddenException.class, () -> planService.giveFeedback(
                    member, organizationId, plan.getId(),
                    new PlanFeedbackRequest(1, PlanFeedbackDecision.COMMENT, "why this file?", null, null, null)));

            assertEquals(ExceptionSecurityError.INCORRECT_ROLE.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planVersionRepository, planFeedbackRepository);
            verify(planRepository, never()).save(any());
        }

        /**
         * The owner of an agent that wrote the plan passes the reader check (an ADMIN or the owner of one of the plan's
         * agents), and the comment is saved and counted as one open feedback.
         */
        @Test
        void comment_ownerOfThePlansAgent_isRecordedAfterTheReaderCheck() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 1);
            givenLockedPlanWithVersion(plan, 1);
            when(planRepository.findAgentUserIdsOfPlan(plan.getId())).thenReturn(List.of(agentUserId));
            givenFeedbackSaved();
            User owner = User.builder().id(UUID.randomUUID()).build();

            planService.giveFeedback(owner, organizationId, plan.getId(),
                    new PlanFeedbackRequest(1, PlanFeedbackDecision.COMMENT, "why this file?", null, null, null));

            verify(userAccessHelper).requireAdminOrAgentOwner(owner, organizationId, List.of(agentUserId));
            verify(planFeedbackRepository).save(any(PlanFeedback.class));
            assertEquals(1, plan.getOpenFeedbackCount());
        }

        /**
         * The owner of the plan's agent who is below ADMIN passes the reader check but is refused an approval by the
         * admin role check, so no feedback is saved and no event is published: only an ADMIN or OWNER decides an AGENT
         * plan.
         */
        @Test
        void approve_ownerOfThePlansAgentBelowAdmin_passesTheReaderCheckButIsRefusedTheDecision() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 1);
            givenLockedPlanWithVersion(plan, 1);
            when(planRepository.findAgentUserIdsOfPlan(plan.getId())).thenReturn(List.of(agentUserId));
            User owner = User.builder().id(UUID.randomUUID()).build();
            doThrow(new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE))
                    .when(userAccessHelper).requireAdmin(owner, organizationId);

            assertThrows(ForbiddenException.class, () -> planService.giveFeedback(owner, organizationId,
                    plan.getId(), new PlanFeedbackRequest(1, PlanFeedbackDecision.APPROVE, null, null, null, null)));

            verify(userAccessHelper).requireAdminOrAgentOwner(owner, organizationId, List.of(agentUserId));
            verify(planFeedbackRepository, never()).save(any());
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }

        /**
         * An approval of a SESSION plan keeps the session rule: it checks admin-or-self against the plan's user, skips
         * the agent owner reader check and publishes no reviewed event, since no agent run waits on it.
         */
        @Test
        void approve_planOfASession_checksAdminOrSelfAndPublishesNoAgentEvent() {
            Plan plan = Plan.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .repositoryId(repositoryId).kind(PlanKind.SESSION).title("t").userId(admin.getId())
                    .latestVersionNumber(1).build();
            givenLockedPlanWithVersion(plan, 1);
            givenFeedbackSaved();

            planService.giveFeedback(admin, organizationId, plan.getId(),
                    new PlanFeedbackRequest(1, PlanFeedbackDecision.APPROVE, null, null, null, null));

            verify(userAccessHelper).requireAdminOrSelf(admin, organizationId, admin.getId());
            verify(userAccessHelper, never()).requireAdminOrAgentOwner(any(), any(), anyCollection());
            verify(applicationEventPublisher, never()).publishEvent(any(Object.class));
        }
    }

    @Nested
    class WithdrawFeedbackOnAgentPlan {

        /**
         * The reviewer's approval of an AGENT plan cannot be withdrawn: the withdrawal is refused with conflict
         * SKL_PLN_006, the feedback is not deleted and the plan stays APPROVED, because the decision has already queued
         * a run.
         */
        @Test
        void decision_onAgentPlan_throwsConflictBecauseItQueuedARun() {
            Plan plan = agentPlan(PlanReviewState.APPROVED, 1);
            UUID feedbackId = UUID.randomUUID();
            PlanFeedback feedback = PlanFeedback.builder().id(feedbackId).planId(plan.getId())
                    .reviewerId(admin.getId()).decision(PlanFeedbackDecision.APPROVE).build();
            when(planRepository.findByIdAndOrganizationIdForUpdate(plan.getId(), organizationId))
                    .thenReturn(Optional.of(plan));
            when(planFeedbackRepository.findByIdAndPlanId(feedbackId, plan.getId()))
                    .thenReturn(Optional.of(feedback));

            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> planService.withdrawFeedback(admin, organizationId, plan.getId(), feedbackId));

            assertEquals("SKL_PLN_006", refusal.getErrorCode());
            verify(planFeedbackRepository, never()).delete(any(PlanFeedback.class));
            assertEquals(PlanReviewState.APPROVED, plan.getReviewState());
        }

        /**
         * A comment on an AGENT plan can still be withdrawn by its reviewer: the feedback is deleted and the open
         * feedback count drops from 1 to 0.
         */
        @Test
        void comment_onAgentPlan_isWithdrawn() {
            Plan plan = agentPlan(PlanReviewState.OPEN, 1);
            plan.setOpenFeedbackCount(1);
            UUID feedbackId = UUID.randomUUID();
            PlanFeedback feedback = PlanFeedback.builder().id(feedbackId).planId(plan.getId())
                    .reviewerId(admin.getId()).decision(PlanFeedbackDecision.COMMENT).build();
            when(planRepository.findByIdAndOrganizationIdForUpdate(plan.getId(), organizationId))
                    .thenReturn(Optional.of(plan));
            when(planFeedbackRepository.findByIdAndPlanId(feedbackId, plan.getId()))
                    .thenReturn(Optional.of(feedback));

            planService.withdrawFeedback(admin, organizationId, plan.getId(), feedbackId);

            verify(planFeedbackRepository).delete(feedback);
            assertEquals(0, plan.getOpenFeedbackCount());
        }
    }

    @Nested
    class Acknowledge {

        /**
         * A session acknowledgement by the plan's agent user marks no feedback of an AGENT plan delivered and returns
         * 0, because that feedback reaches the agent only through the brief of the run it queues.
         */
        @Test
        void agentPlanFeedback_isNeverMarkedDelivered() {
            Plan plan = agentPlan(PlanReviewState.APPROVED, 1);
            UUID feedbackId = UUID.randomUUID();
            when(planFeedbackRepository.findPlanIdsOfPending(anyCollection())).thenReturn(List.of(plan.getId()));
            when(planRepository.findByIdAndOrganizationIdForUpdate(plan.getId(), organizationId))
                    .thenReturn(Optional.of(plan));
            MachinePrincipal principal = mock(MachinePrincipal.class);
            when(principal.organizationId()).thenReturn(organizationId);
            when(principal.userId()).thenReturn(agentUserId);

            int acknowledged = planService.acknowledge(principal, "session-1", List.of(feedbackId));

            assertEquals(0, acknowledged);
            verify(planFeedbackRepository, never()).markDelivered(any(), any(), any(), any());
        }
    }

    @Nested
    class SubmitAgentVersion {

        /**
         * A ticket without an AGENT plan gets one for its organization and agent user, and the submitted content is
         * stored as version 1 from an agent run, with 3 lines, the SHA-256 of the content and the capture time. The
         * plan then has latest version 1, an OPEN review state and the given title.
         */
        @Test
        void noPlanYet_createsAnAgentPlanAndStoresVersionOne() {
            when(planRepository.findByOrganizationIdAndTicketIdAndKind(organizationId, ticketId, PlanKind.AGENT))
                    .thenReturn(Optional.empty());
            Plan created = agentPlan(PlanReviewState.OPEN, 0);
            when(planRepository.save(any(Plan.class))).thenAnswer((org.mockito.invocation.InvocationOnMock call) -> {
                Plan saved = call.getArgument(0);
                return saved.getId() == null ? created : saved;
            });
            when(planVersionRepository.save(any(PlanVersion.class)))
                    .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> call.getArgument(0));

            PlanVersion version = planService.submitAgentVersion(organizationId, ticketId, agentUserId,
                    repositoryId, "Plan title", "line one\nline two\nline three");

            assertEquals(1, version.getNumber());
            assertEquals(PlanVersionSource.AGENT_RUN, version.getSource());
            assertEquals(3, version.getLineCount());
            assertEquals(NOW, version.getCapturedAt());
            assertEquals(FileHashUtil.sha256Hex("line one\nline two\nline three".getBytes(StandardCharsets.UTF_8)),
                    version.getContentSha256());
            assertEquals(created.getId(), version.getPlanId());
            ArgumentCaptor<Plan> plans = ArgumentCaptor.forClass(Plan.class);
            verify(planRepository, org.mockito.Mockito.atLeast(2)).save(plans.capture());
            Plan first = plans.getAllValues().get(0);
            assertEquals(PlanKind.AGENT, first.getKind());
            assertEquals(ticketId, first.getTicketId());
            assertEquals(organizationId, first.getOrganizationId());
            assertEquals(agentUserId, first.getUserId());
            assertEquals(1, created.getLatestVersionNumber());
            assertEquals(PlanReviewState.OPEN, created.getReviewState());
            assertEquals("Plan title", created.getTitle());
        }

        /**
         * A new version for a ticket whose AGENT plan was sent back at version 2 is stored as version 3 and reopens the
         * review, and the plan takes the new agent, repository, title and change time, since a decision applies only to
         * the version it was given on.
         */
        @Test
        void existingDecidedPlan_addsNextVersionAndReopensReview() {
            Plan existing = agentPlan(PlanReviewState.CHANGES_REQUESTED, 2);
            UUID newRepositoryId = UUID.randomUUID();
            UUID newAgentId = UUID.randomUUID();
            when(planRepository.findByOrganizationIdAndTicketIdAndKind(organizationId, ticketId, PlanKind.AGENT))
                    .thenReturn(Optional.of(existing));
            when(planRepository.findByIdAndOrganizationIdForUpdate(existing.getId(), organizationId))
                    .thenReturn(Optional.of(existing));
            when(planVersionRepository.save(any(PlanVersion.class)))
                    .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> call.getArgument(0));

            PlanVersion version = planService.submitAgentVersion(organizationId, ticketId, newAgentId,
                    newRepositoryId, "Second try", "revised");

            assertEquals(3, version.getNumber());
            assertEquals(3, existing.getLatestVersionNumber());
            assertEquals(PlanReviewState.OPEN, existing.getReviewState());
            assertEquals(newAgentId, existing.getUserId());
            assertEquals(newRepositoryId, existing.getRepositoryId());
            assertEquals("Second try", existing.getTitle());
            assertEquals(NOW, existing.getLastChangedAt());
            verify(planRepository).save(existing);
        }

        /**
         * A stored version publishes the submitted event for its plan and version, so the reviewer agent is asked for
         * its verdict once the version commits.
         */
        @Test
        void newVersion_publishesTheSubmittedEvent() {
            Plan existing = agentPlan(PlanReviewState.OPEN, 1);
            when(planRepository.findByOrganizationIdAndTicketIdAndKind(organizationId, ticketId, PlanKind.AGENT))
                    .thenReturn(Optional.of(existing));
            when(planRepository.findByIdAndOrganizationIdForUpdate(existing.getId(), organizationId))
                    .thenReturn(Optional.of(existing));
            when(planVersionRepository.save(any(PlanVersion.class)))
                    .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> {
                        PlanVersion saved = call.getArgument(0);
                        saved.setId(UUID.randomUUID());
                        return saved;
                    });

            PlanVersion version = planService.submitAgentVersion(organizationId, ticketId, agentUserId,
                    repositoryId, "t", "c");

            verify(applicationEventPublisher).publishEvent(
                    new AgentPlanSubmittedEvent(organizationId, ticketId, existing.getId(), version.getId()));
        }

        /**
         * A plan title of 450 characters is cut to the 300 characters a plan title may hold.
         */
        @Test
        void titleLongerThanTheLimit_isTruncated() {
            Plan existing = agentPlan(PlanReviewState.OPEN, 0);
            when(planRepository.findByOrganizationIdAndTicketIdAndKind(organizationId, ticketId, PlanKind.AGENT))
                    .thenReturn(Optional.of(existing));
            when(planRepository.findByIdAndOrganizationIdForUpdate(existing.getId(), organizationId))
                    .thenReturn(Optional.of(existing));
            when(planVersionRepository.save(any(PlanVersion.class)))
                    .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> call.getArgument(0));

            planService.submitAgentVersion(organizationId, ticketId, agentUserId, repositoryId, "x".repeat(450), "c");

            assertEquals(300, existing.getTitle().length());
        }

        /**
         * Content of a single line without a line break counts as one line, and the version is stored on the existing
         * plan.
         */
        @Test
        void singleLineContent_countsOneLine() {
            Plan existing = agentPlan(PlanReviewState.OPEN, 0);
            when(planRepository.findByOrganizationIdAndTicketIdAndKind(organizationId, ticketId, PlanKind.AGENT))
                    .thenReturn(Optional.of(existing));
            when(planRepository.findByIdAndOrganizationIdForUpdate(existing.getId(), organizationId))
                    .thenReturn(Optional.of(existing));
            when(planVersionRepository.save(any(PlanVersion.class)))
                    .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> call.getArgument(0));

            PlanVersion version = planService.submitAgentVersion(organizationId, ticketId, agentUserId,
                    repositoryId, "t", "only line");

            assertEquals(1, version.getLineCount());
            assertSame(existing.getId(), version.getPlanId());
        }
    }
}
