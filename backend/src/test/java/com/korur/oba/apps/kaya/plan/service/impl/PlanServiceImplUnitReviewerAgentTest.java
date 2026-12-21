package com.korur.oba.apps.kaya.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.AgentPlanReviewDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.event.AgentPlanReviewedEvent;
import com.korur.oba.apps.kaya.plan.mapper.PlanMapper;
import com.korur.oba.apps.kaya.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.kaya.plan.service.PlanQueryService;
import com.korur.oba.apps.kaya.plan.validator.PlanValidator;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * The reviewer agent's verdict on an AGENT plan through {@link PlanServiceImpl#decideAsReviewerAgent}: who may give
 * it, on which plan and version, and that it is stored and queues the agent's next run like an admin's decision.
 * The reviewer check and the plan checks run for real; only storage and the event publisher are mocked.
 */
@ExtendWith(MockitoExtension.class)
class PlanServiceImplUnitReviewerAgentTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private PlanFeedbackRepository planFeedbackRepository;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private PlanQueryService planQueryService;

    private PlanServiceImpl planService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planAgentId = UUID.randomUUID();
    private final User reviewer = agent(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        AgentReviewProperties properties = new AgentReviewProperties();
        properties.setAgentUserId(reviewer.getId());
        properties.setRepositories(List.of("korurlabs/oba"));
        AgentReviewValidator agentReviewValidator = new AgentReviewValidator(mock(GithubClient.class),
                mock(GithubReviewerClient.class), mock(OrganizationMemberQueryService.class), properties,
                loggingService);
        planService = new PlanServiceImpl(planRepository, planVersionRepository, planFeedbackRepository,
                planQueryService, mock(SessionQueryService.class), mock(KayaUserQueryService.class),
                mock(UserAccessHelper.class), mock(AgentValidator.class),
                new PlanValidator(planVersionRepository, loggingService), agentReviewValidator,
                new PlanMapper(mock(RepositoryQueryService.class), mock(PackQueryService.class),
                        mock(KayaUserQueryService.class), mock(AgentTicketReader.class),
                        mock(AgentChatInputQueryService.class), mock(SessionQueryService.class),
                        new DeliveryProposalProperties("https://kaya.example.com")),
                loggingService, applicationEventPublisher, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private User agent(UUID id) {
        return User.builder().id(id).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
    }

    private Plan plan(PlanKind kind, PlanReviewState state, int latest) {
        return Plan.builder().id(UUID.randomUUID()).organizationId(organizationId).repositoryId(UUID.randomUUID())
                .kind(kind).ticketId(ticketId).title("t").userId(planAgentId).reviewState(state)
                .latestVersionNumber(latest).build();
    }

    private void givenLockedPlanIn(Plan plan, String repository) {
        when(planRepository.findByIdAndOrganizationIdForUpdate(plan.getId(), organizationId))
                .thenReturn(Optional.of(plan));
        when(planQueryService.findAgentPlanRepository(organizationId, plan.getId())).thenReturn(repository);
    }

    private PlanVersion givenLockedPlanWithVersion(Plan plan, int number) {
        PlanVersion version = PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(number)
                .lineCount(10).build();
        givenLockedPlanIn(plan, "korurlabs/oba");
        when(planVersionRepository.findByIdAndPlanId(version.getId(), plan.getId())).thenReturn(Optional.of(version));
        return version;
    }

    private void givenFeedbackSaved() {
        when(planFeedbackRepository.save(any(PlanFeedback.class)))
                .thenAnswer((org.mockito.invocation.InvocationOnMock call) -> {
                    PlanFeedback saved = call.getArgument(0);
                    saved.setId(UUID.randomUUID());
                    return saved;
                });
    }

    @Nested
    @DisplayName("Giving the reviewer agent's verdict on an agent's plan")
    class DecideAsReviewerAgent {

        @Test
        @DisplayName("An approval of the latest version of an open plan, with the empty comment the command line "
                + "sends, approves the plan, stores the approval without a comment and queues the agent's run")
        void approveOnTheLatestOpenVersion_approvesAndQueuesTheRun() {
            // Arrange: an open plan at version 2, and the reviewer's approval of version 2 with an empty comment.
            Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN, 2);
            PlanVersion version = givenLockedPlanWithVersion(plan, 2);
            givenFeedbackSaved();
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(), version.getId(),
                    AgentPlanReviewDecision.APPROVE, "");

            // Act: the reviewer agent gives its verdict.
            AgentPlanReviewDecisionResponse response = planService.decideAsReviewerAgent(reviewer, request);

            // Assert: the approval is stored in the reviewer's name without a comment, and the plan is approved.
            ArgumentCaptor<PlanFeedback> stored = ArgumentCaptor.forClass(PlanFeedback.class);
            verify(planFeedbackRepository).save(stored.capture());
            assertEquals(PlanFeedbackDecision.APPROVE, stored.getValue().getDecision());
            assertEquals(reviewer.getId(), stored.getValue().getReviewerId());
            assertEquals(version.getId(), stored.getValue().getVersionId());
            assertNull(stored.getValue().getComment());
            assertEquals(PlanReviewState.APPROVED, plan.getReviewState());
            assertEquals(1, plan.getOpenFeedbackCount());
            // Assert: the run the approval asks for is queued after commit, and the stored verdict is returned.
            verify(applicationEventPublisher).publishEvent(
                    new AgentPlanReviewedEvent(organizationId, ticketId, plan.getId(), version.getId()));
            assertEquals(new AgentPlanReviewDecisionResponse(plan.getId(), version.getId(),
                    AgentPlanReviewDecision.APPROVE, stored.getValue().getId()), response);
        }

        @Test
        @DisplayName("A request for changes with a comment sends the plan back, stores the comment and queues the "
                + "agent's next plan run")
        void requestChangesWithAComment_sendsThePlanBackAndQueuesTheRun() {
            // Arrange: an open plan at version 1, and the reviewer's request for changes with a comment.
            Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN, 1);
            PlanVersion version = givenLockedPlanWithVersion(plan, 1);
            givenFeedbackSaved();
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(), version.getId(),
                    AgentPlanReviewDecision.REQUEST_CHANGES, "Add the migration first");

            // Act: the reviewer agent gives its verdict.
            planService.decideAsReviewerAgent(reviewer, request);

            // Assert: the request for changes is stored with its comment, and the plan is sent back.
            ArgumentCaptor<PlanFeedback> stored = ArgumentCaptor.forClass(PlanFeedback.class);
            verify(planFeedbackRepository).save(stored.capture());
            assertEquals(PlanFeedbackDecision.REQUEST_CHANGES, stored.getValue().getDecision());
            assertEquals("Add the migration first", stored.getValue().getComment());
            assertEquals(PlanReviewState.CHANGES_REQUESTED, plan.getReviewState());
            // Assert: the agent's next plan run is queued after commit.
            verify(applicationEventPublisher).publishEvent(
                    new AgentPlanReviewedEvent(organizationId, ticketId, plan.getId(), version.getId()));
        }

        @Test
        @DisplayName("An agent other than the configured reviewer is refused with KAY_AGW_045 before the plan is read")
        void anotherAgent_isRefusedBeforeThePlanIsRead() {
            // Arrange: an agent that is not the configured reviewer.
            User other = agent(UUID.randomUUID());
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(UUID.randomUUID(),
                    UUID.randomUUID(), AgentPlanReviewDecision.APPROVE, null);

            // Act: the other agent gives a verdict.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> planService.decideAsReviewerAgent(other, request));

            // Assert: the refusal names the reviewer rule, and no plan was read or changed.
            assertEquals(ExceptionDomainKayaError.AGW_REVIEW_NOT_REVIEWER_AGENT.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planRepository, planFeedbackRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A person's token is refused with KAY_AGW_045, even with the reviewer agent's user id")
        void personToken_isRefusedBeforeThePlanIsRead() {
            // Arrange: a person whose id is the configured reviewer's, so only the kind tells them apart.
            User person = User.builder().id(reviewer.getId()).kind(UserKind.HUMAN).build();
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(UUID.randomUUID(),
                    UUID.randomUUID(), AgentPlanReviewDecision.APPROVE, null);

            // Act: the person gives a verdict.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> planService.decideAsReviewerAgent(person, request));

            // Assert: the refusal names the reviewer rule, and no plan was read or changed.
            assertEquals(ExceptionDomainKayaError.AGW_REVIEW_NOT_REVIEWER_AGENT.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planRepository, planFeedbackRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A person's session plan answers KAY_NF_001, so the reviewer agent learns nothing of it")
        void sessionPlan_answersNotFound() {
            // Arrange: a person's open session plan.
            Plan plan = plan(PlanKind.SESSION, PlanReviewState.OPEN, 1);
            when(planRepository.findByIdAndOrganizationIdForUpdate(plan.getId(), organizationId))
                    .thenReturn(Optional.of(plan));
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(),
                    UUID.randomUUID(), AgentPlanReviewDecision.APPROVE, null);

            // Act: the reviewer agent gives a verdict on it.
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> planService.decideAsReviewerAgent(reviewer, request));

            // Assert: the plan answers as not found, and nothing is stored or queued.
            assertEquals(ExceptionDomainKayaError.NOT_PLAN_FOUND.getCode(), refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A verdict on a plan for a repository not on the review list is refused with KAY_AGW_046 before "
                + "its version is read, so the plan stays open for an admin")
        void repositoryNotListed_isRefusedBeforeTheVersionIsRead() {
            // Arrange: an open agent plan in korurlabs/other, which the reviewer agent does not review.
            Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN, 1);
            givenLockedPlanIn(plan, "korurlabs/other");
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(),
                    UUID.randomUUID(), AgentPlanReviewDecision.APPROVE, null);

            // Act: the reviewer agent gives its verdict.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> planService.decideAsReviewerAgent(reviewer, request));

            // Assert: the refusal names the review list, no version was read, and the plan stays open.
            assertEquals(ExceptionDomainKayaError.AGW_REVIEW_REPOSITORY_NOT_ALLOWED.getCode(), refusal.getErrorCode());
            assertEquals(PlanReviewState.OPEN, plan.getReviewState());
            verifyNoInteractions(planVersionRepository, planFeedbackRepository, applicationEventPublisher);
        }

        @Test
        @DisplayName("A verdict on a version that is no longer the latest is refused with KAY_PLN_001")
        void olderVersion_isRefusedAsNotLatest() {
            // Arrange: a plan at version 3, and a verdict on version 2.
            Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN, 3);
            PlanVersion older = givenLockedPlanWithVersion(plan, 2);
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(), older.getId(),
                    AgentPlanReviewDecision.APPROVE, null);

            // Act: the reviewer agent gives its verdict.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> planService.decideAsReviewerAgent(reviewer, request));

            // Assert: the refusal names the stale version, and nothing is stored or queued.
            assertEquals(ExceptionDomainKayaError.PLN_VERSION_NOT_LATEST.getCode(), refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A verdict on a plan that is already decided is refused with KAY_PLN_005")
        void decidedPlan_isRefusedAsDecided() {
            // Arrange: a plan an admin already approved at its latest version.
            Plan plan = plan(PlanKind.AGENT, PlanReviewState.APPROVED, 1);
            PlanVersion version = givenLockedPlanWithVersion(plan, 1);
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(), version.getId(),
                    AgentPlanReviewDecision.REQUEST_CHANGES, "Too late");

            // Act: the reviewer agent gives its verdict.
            ConflictException refusal = assertThrows(ConflictException.class,
                    () -> planService.decideAsReviewerAgent(reviewer, request));

            // Assert: the first decision stands, and nothing is stored or queued.
            assertEquals(ExceptionDomainKayaError.PLN_AGENT_PLAN_DECIDED.getCode(), refusal.getErrorCode());
            assertEquals(PlanReviewState.APPROVED, plan.getReviewState());
            verify(planFeedbackRepository, never()).save(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A request for changes with a blank comment is refused with KAY_PLN_002")
        void requestChangesWithABlankComment_isRefused() {
            // Arrange: an open plan, and a request for changes whose comment is only spaces.
            Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN, 1);
            PlanVersion version = givenLockedPlanWithVersion(plan, 1);
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(), version.getId(),
                    AgentPlanReviewDecision.REQUEST_CHANGES, "   ");

            // Act: the reviewer agent gives its verdict.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> planService.decideAsReviewerAgent(reviewer, request));

            // Assert: the refusal asks for a comment, and the plan stays open.
            assertEquals(ExceptionDomainKayaError.PLN_FEEDBACK_INVALID.getCode(), refusal.getErrorCode());
            assertEquals(PlanReviewState.OPEN, plan.getReviewState());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("The reviewer agent may not decide a plan it wrote itself, refused with GEN_SEC_003")
        void planOfTheReviewerItself_isRefused() {
            // Arrange: an open plan whose own agent is the reviewer agent.
            Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN, 1);
            plan.setUserId(reviewer.getId());
            PlanVersion version = givenLockedPlanWithVersion(plan, 1);
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(), version.getId(),
                    AgentPlanReviewDecision.APPROVE, null);

            // Act: the reviewer agent approves its own plan.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> planService.decideAsReviewerAgent(reviewer, request));

            // Assert: the refusal is a missing right, and nothing is stored or queued.
            assertEquals(ExceptionSecurityError.INCORRECT_ROLE.getCode(), refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            verifyNoInteractions(applicationEventPublisher);
        }

        @Test
        @DisplayName("A version id of another plan answers KAY_NF_001")
        void versionOfAnotherPlan_answersNotFound() {
            // Arrange: an open plan that has no version with the named id.
            Plan plan = plan(PlanKind.AGENT, PlanReviewState.OPEN, 1);
            UUID otherVersionId = UUID.randomUUID();
            givenLockedPlanIn(plan, "korurlabs/oba");
            when(planVersionRepository.findByIdAndPlanId(otherVersionId, plan.getId())).thenReturn(Optional.empty());
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(plan.getId(), otherVersionId,
                    AgentPlanReviewDecision.APPROVE, null);

            // Act: the reviewer agent gives its verdict.
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> planService.decideAsReviewerAgent(reviewer, request));

            // Assert: the version answers as not found, and nothing is stored or queued.
            assertEquals(ExceptionDomainKayaError.NOT_PLAN_FOUND.getCode(), refusal.getErrorCode());
            verify(planFeedbackRepository, never()).save(any());
            verifyNoInteractions(applicationEventPublisher);
        }
    }
}
