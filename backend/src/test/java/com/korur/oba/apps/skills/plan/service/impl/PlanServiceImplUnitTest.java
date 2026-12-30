package com.korur.oba.apps.skills.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.plan.dto.request.PlanSessionApprovalRequest;
import com.korur.oba.apps.skills.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanFeedback;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.mapper.PlanMapper;
import com.korur.oba.apps.skills.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.skills.plan.repository.PlanRepository;
import com.korur.oba.apps.skills.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;
import com.korur.oba.apps.skills.plan.validator.PlanValidator;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * The approval of a plan from the terminal of the session that wrote it, through {@link PlanServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class PlanServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final String PLAN_PAGE_URL = "https://skills.example.com/plans/";

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private PlanFeedbackRepository planFeedbackRepository;
    @Mock
    private PlanQueryService planQueryService;
    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private PlanServiceImpl planService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID machineUserId = UUID.randomUUID();
    private final MachinePrincipal machine = new MachinePrincipal(organizationId, machineUserId, UUID.randomUUID(),
            UUID.randomUUID(), "laptop");

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        planService = new PlanServiceImpl(planRepository, planVersionRepository, planFeedbackRepository,
                planQueryService, sessionQueryService, skillsUserQueryService, userAccessHelper,
                new AgentValidator(mock(UserQueryService.class), loggingService),
                new PlanValidator(planVersionRepository, loggingService), mock(AgentReviewValidator.class),
                mock(AgentReviewFolderValidator.class),
                new PlanMapper(mock(RepositoryQueryService.class), mock(PackQueryService.class), skillsUserQueryService,
                        mock(AgentTicketReader.class), mock(AgentChatInputQueryService.class),
                        mock(SessionQueryService.class), new DeliveryProposalProperties("https://skills.example.com")),
                loggingService, applicationEventPublisher, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    /** A session that Skills has received from the machine's user, a person. */
    private Session aSessionOfTheMachineUser() {
        when(skillsUserQueryService.getEntityById(machineUserId))
                .thenReturn(User.builder().id(machineUserId).kind(UserKind.HUMAN).build());
        Session session = Session.builder().id(UUID.randomUUID()).organizationId(organizationId)
                .sessionId("session-" + UUID.randomUUID()).userId(machineUserId).build();
        when(sessionQueryService.getEntityBySessionId(organizationId, session.getSessionId())).thenReturn(session);
        return session;
    }

    /** A plan of the given user and state at version 2, whose latest version the given session wrote, locked. */
    private Plan aLockedPlanWrittenBy(UUID userId, Session session, PlanReviewState state) {
        Plan plan = Plan.builder().id(UUID.randomUUID()).organizationId(organizationId).kind(PlanKind.SESSION)
                .title("Add the plan gate").userId(userId).latestSessionId(session.getId()).reviewState(state)
                .latestVersionNumber(2).build();
        when(planRepository.findByIdAndOrganizationIdForUpdate(plan.getId(), organizationId))
                .thenReturn(Optional.of(plan));
        return plan;
    }

    /** A version of the plan with the given number that Skills has stored. */
    private PlanVersion aStoredVersion(Plan plan, int number) {
        PlanVersion version = PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(number)
                .lineCount(10).build();
        when(planVersionRepository.findByPlanIdAndNumber(plan.getId(), number)).thenReturn(Optional.of(version));
        return version;
    }

    @Nested
    @DisplayName("Approving a plan from the terminal of the session that wrote it")
    class ApproveFromSession {

        @Test
        @DisplayName("The approval of an open plan is the user's own, on the version read, and already delivered to the session that gave it")
        void openPlan_recordsTheUsersApprovalDeliveredToTheSession() {
            // Arrange
            // The machine's user wrote version 2 of an open plan in this session.
            Session session = aSessionOfTheMachineUser();
            Plan plan = aLockedPlanWrittenBy(machineUserId, session, PlanReviewState.OPEN);
            PlanVersion latestVersion = aStoredVersion(plan, 2);

            // Act: the user approves version 2 in the terminal.
            planService.approveFromSession(machine, plan.getId(), new PlanSessionApprovalRequest(session.getSessionId(), 2));

            // Assert: one approval without a comment by the machine's user on version 2, delivered to the session now.
            ArgumentCaptor<PlanFeedback> savedFeedback = ArgumentCaptor.forClass(PlanFeedback.class);
            verify(planFeedbackRepository).save(savedFeedback.capture());
            assertEquals(PlanFeedbackDecision.APPROVE, savedFeedback.getValue().getDecision());
            assertEquals(latestVersion.getId(), savedFeedback.getValue().getVersionId());
            assertEquals(machineUserId, savedFeedback.getValue().getReviewerId());
            assertNull(savedFeedback.getValue().getComment());
            assertEquals(NOW, savedFeedback.getValue().getDeliveredAt());
            assertEquals(session.getSessionId(), savedFeedback.getValue().getDeliveredSessionId());
        }

        @Test
        @DisplayName("An open plan becomes approved and is stored")
        void openPlan_isApprovedAndStored() {
            // Arrange
            // The machine's user wrote version 2 of an open plan in this session.
            Session session = aSessionOfTheMachineUser();
            Plan plan = aLockedPlanWrittenBy(machineUserId, session, PlanReviewState.OPEN);
            aStoredVersion(plan, 2);

            // Act: the user approves version 2 in the terminal.
            planService.approveFromSession(machine, plan.getId(), new PlanSessionApprovalRequest(session.getSessionId(), 2));

            // Assert: the plan is approved and stored.
            assertEquals(PlanReviewState.APPROVED, plan.getReviewState());
            verify(planRepository).save(plan);
        }

        @Test
        @DisplayName("The session gets the plan's page, its latest version and its approval")
        void openPlan_answersThePlanPageAndTheApproval() {
            // Arrange
            // The machine's user wrote version 2 of an open plan in this session.
            Session session = aSessionOfTheMachineUser();
            Plan plan = aLockedPlanWrittenBy(machineUserId, session, PlanReviewState.OPEN);
            aStoredVersion(plan, 2);

            // Act: the user approves version 2 in the terminal.
            PlanVerdictResponse verdict = planService.approveFromSession(machine, plan.getId(),
                    new PlanSessionApprovalRequest(session.getSessionId(), 2));

            // Assert: the session sees the plan's page and that the plan is approved.
            assertEquals(new PlanVerdictResponse(plan.getId(), PlanKind.SESSION, PLAN_PAGE_URL + plan.getId(), 2,
                    PlanReviewState.APPROVED), verdict);
        }

        @Test
        @DisplayName("A plan already approved keeps its approval and gets no second one")
        void alreadyApprovedPlan_recordsNothingAndReturnsTheApproval() {
            // Arrange
            // The plan was approved before, in Skills or by an earlier call from this terminal.
            Session session = aSessionOfTheMachineUser();
            Plan plan = aLockedPlanWrittenBy(machineUserId, session, PlanReviewState.APPROVED);
            aStoredVersion(plan, 2);

            // Act: the terminal sends the approval again.
            PlanVerdictResponse verdict = planService.approveFromSession(machine, plan.getId(),
                    new PlanSessionApprovalRequest(session.getSessionId(), 2));

            // Assert: nothing is recorded, and the session still sees the approval.
            verify(planFeedbackRepository, never()).save(any());
            verify(planRepository, never()).save(any());
            assertEquals(PlanReviewState.APPROVED, verdict.reviewState());
        }

        @Test
        @DisplayName("An agent's machine token never approves from a terminal, and is refused before any plan is read")
        void tokenOfAnAgent_isRefusedBeforeAnyPlanIsRead() {
            // Arrange
            // The machine token belongs to an agent, whose hosted run names a plan its own session wrote.
            when(skillsUserQueryService.getEntityById(machineUserId))
                    .thenReturn(User.builder().id(machineUserId).kind(UserKind.AGENT).build());
            UUID planId = UUID.randomUUID();
            PlanSessionApprovalRequest request = new PlanSessionApprovalRequest("session-1", 1);

            // Act: the agent's run sends the approval.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> planService.approveFromSession(machine, planId, request));

            // Assert: refused as an action an agent may not take, naming it; no plan or session is read, nothing is recorded.
            assertEquals("AGT_SEC_002", refusal.getErrorCode());
            assertEquals("SKILLS_PLAN_SESSION_APPROVE", refusal.getErrorValues().get("action"));
            verifyNoInteractions(planRepository, sessionQueryService, planFeedbackRepository);
        }

        @Test
        @DisplayName("A plan Skills does not know in the machine's organization is refused as not found")
        void unknownPlan_isRefusedAsNotFound() {
            // Arrange
            // No plan has this id in the machine's organization.
            UUID unknownPlanId = UUID.randomUUID();
            when(planRepository.findByIdAndOrganizationIdForUpdate(unknownPlanId, organizationId))
                    .thenReturn(Optional.empty());
            PlanSessionApprovalRequest request = new PlanSessionApprovalRequest("session-1", 1);

            // Act: the user approves the unknown plan in the terminal.
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> planService.approveFromSession(machine, unknownPlanId, request));

            // Assert: the approval is refused as not found, and nothing is recorded.
            assertEquals("SKL_NF_001", refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
        }

        @Test
        @DisplayName("A plan of another user is refused, even from a session of the machine's user")
        void planOfAnotherUser_isRefusedAndRecordsNothing() {
            // Arrange
            // Another user's plan, whose latest version this session claims to have written.
            Session session = aSessionOfTheMachineUser();
            Plan plan = aLockedPlanWrittenBy(UUID.randomUUID(), session, PlanReviewState.OPEN);
            PlanSessionApprovalRequest request = new PlanSessionApprovalRequest(session.getSessionId(), 2);

            // Act: the machine's user approves the other user's plan.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> planService.approveFromSession(machine, plan.getId(), request));

            // Assert: the approval is refused as a missing right, and nothing is recorded.
            assertEquals("GEN_SEC_003", refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            verify(planRepository, never()).save(any());
        }

        @Test
        @DisplayName("A version the plan does not have is refused as not found")
        void unknownVersion_isRefusedAsNotFound() {
            // Arrange
            // The plan has no version 3.
            Session session = aSessionOfTheMachineUser();
            Plan plan = aLockedPlanWrittenBy(machineUserId, session, PlanReviewState.OPEN);
            when(planVersionRepository.findByPlanIdAndNumber(plan.getId(), 3)).thenReturn(Optional.empty());
            PlanSessionApprovalRequest request = new PlanSessionApprovalRequest(session.getSessionId(), 3);

            // Act: the user approves version 3 in the terminal.
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> planService.approveFromSession(machine, plan.getId(), request));

            // Assert: the approval is refused as not found, and nothing is recorded.
            assertEquals("SKL_NF_001", refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
        }

        @Test
        @DisplayName("An approval of an older version is refused: the newer version needs its own verdict")
        void olderVersion_isRefusedAsAConflict() {
            // Arrange
            // The plan is at version 2, and the user approves version 1.
            Session session = aSessionOfTheMachineUser();
            Plan plan = aLockedPlanWrittenBy(machineUserId, session, PlanReviewState.OPEN);
            aStoredVersion(plan, 1);
            PlanSessionApprovalRequest request = new PlanSessionApprovalRequest(session.getSessionId(), 1);

            // Act: the user approves the older version.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> planService.approveFromSession(machine, plan.getId(), request));

            // Assert: the refusal says only the latest version is decided, and nothing is recorded.
            assertEquals("SKL_PLN_001", refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            assertEquals(PlanReviewState.OPEN, plan.getReviewState());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = PlanReviewState.class, names = {"CHANGES_REQUESTED", "CLOSED"})
        @DisplayName("A plan sent back for changes or closed keeps its state and takes no approval from a terminal")
        void sentBackOrClosedPlan_isRefusedAndKeepsItsState(PlanReviewState state) {
            // Arrange
            // A reviewer sent the plan back, or its session ended before anyone decided it.
            Session session = aSessionOfTheMachineUser();
            Plan plan = aLockedPlanWrittenBy(machineUserId, session, state);
            aStoredVersion(plan, 2);
            PlanSessionApprovalRequest request = new PlanSessionApprovalRequest(session.getSessionId(), 2);

            // Act: the user approves the latest version in the terminal.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> planService.approveFromSession(machine, plan.getId(), request));

            // Assert: the refusal says the plan no longer waits for approval, and the plan keeps its state.
            assertEquals("SKL_PLN_007", refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            assertEquals(state, plan.getReviewState());
        }
    }
}
