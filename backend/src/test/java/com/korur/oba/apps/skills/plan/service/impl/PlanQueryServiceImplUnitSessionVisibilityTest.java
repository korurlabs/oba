package com.korur.oba.apps.skills.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.mock_data.IdentityMocks;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.plan.dto.request.PlanQueryRequest;
import com.korur.oba.apps.skills.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanFeedback;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.enums.PlanVersionSource;
import com.korur.oba.apps.skills.plan.mapper.PlanMapper;
import com.korur.oba.apps.skills.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.skills.plan.repository.PlanRepository;
import com.korur.oba.apps.skills.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.skills.plan.validator.PlanValidator;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.mock_data.RepositoryMocks;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;

/**
 * The session parts of a plan, read through {@link PlanQueryServiceImpl}: the plan stays team-visible, but its
 * sessions, their handoffs and the session that received feedback go only to a reader of those sessions.
 */
@ExtendWith(MockitoExtension.class)
class PlanQueryServiceImplUnitSessionVisibilityTest {

    private static final String FEATURE = "skills-plans";

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private PlanFeedbackRepository planFeedbackRepository;
    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private AgentChatInputQueryService agentChatInputQueryService;

    private PlanQueryServiceImpl planQueryService;

    private final Organization organization = IdentityMocks.organization(OrganizationStatus.ACTIVE);
    private final UUID organizationId = organization.getId();
    private final UUID repositoryId = UUID.randomUUID();
    /** Ada wrote the plan and its sessions. */
    private final User ada = IdentityMocks.user("ada@example.com");
    /** Bo is a MEMBER and a colleague of Ada. */
    private final User bo = IdentityMocks.user("bo@example.com");

    @BeforeEach
    void setUp() {
        planQueryService = new PlanQueryServiceImpl(planRepository, planVersionRepository, planFeedbackRepository,
                sessionQueryService, skillsUserQueryService, repositoryQueryService,
                organizationAccessQueryService, userAccessHelper, new DeliveryProposalProperties("https://skills.example.com/"),
                new PlanMapper(repositoryQueryService, packQueryService, skillsUserQueryService, agentTicketReader,
                        agentChatInputQueryService, sessionQueryService, new DeliveryProposalProperties("https://skills.example.com/")),
                new LoggingService(), new SortResolver(new LoggingService()),
                new PlanValidator(planVersionRepository, new LoggingService()), mock(AgentReviewValidator.class),
                mock(AgentReviewFolderValidator.class));
    }

    /** Reads only the given users' sessions. */
    private SessionReaderInternal readerOf(User... users) {
        Set<UUID> ids = new HashSet<>();
        for (User user : users) {
            ids.add(user.getId());
        }
        return new SessionReaderInternal(false, ids);
    }

    private SessionReaderInternal adminReader() {
        return new SessionReaderInternal(true, Set.of());
    }

    private Session sessionOf(User user, String sessionId) {
        return Session.builder().id(UUID.randomUUID()).organizationId(organizationId).sessionId(sessionId)
                .userId(user.getId()).title("Title of " + sessionId).build();
    }

    /** A spec plan of Ada with one version and one feedback item, both from Ada's session, which received the feedback. */
    private record StoredPlan(Plan plan, Session adaSession, PlanFeedback feedback) {
    }

    private StoredPlan aSpecPlanOfAdaWithDeliveredFeedback() {
        Session adaSession = sessionOf(ada, "ada-session");
        Plan plan = Plan.builder().id(UUID.randomUUID()).organizationId(organizationId).repositoryId(repositoryId)
                .kind(PlanKind.SPEC).title("Skills plans").path("docs/spec.md").feature(FEATURE).userId(ada.getId())
                .reviewState(PlanReviewState.OPEN).latestVersionNumber(1).latestSessionId(adaSession.getId()).build();
        PlanVersion version = PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(1)
                .source(PlanVersionSource.FILE).sessionId(adaSession.getId()).content("x").lineCount(1)
                .capturedAt(Instant.parse("2026-10-25T09:00:00Z")).build();
        PlanFeedback feedback = PlanFeedback.builder().id(UUID.randomUUID()).planId(plan.getId())
                .versionId(version.getId()).reviewerId(bo.getId()).decision(PlanFeedbackDecision.COMMENT)
                .comment("Nice").deliveredAt(Instant.parse("2026-10-25T09:20:00Z"))
                .deliveredSessionId("ada-session").build();
        // The reviewer agent read needs only the versions and feedback; the page also needs the rest.
        lenient().when(planRepository.findByIdAndOrganizationId(plan.getId(), organizationId)).thenReturn(Optional.of(plan));
        lenient().when(planVersionRepository.findByPlanIdOrderByNumberAsc(plan.getId())).thenReturn(List.of(version));
        lenient().when(planFeedbackRepository.findByPlanIdOrderByCreatedAtAscIdAsc(plan.getId())).thenReturn(List.of(feedback));
        lenient().when(sessionQueryService.findEntitiesByIds(any(UUID.class), anyCollection()))
                .thenReturn(Map.of(adaSession.getId(), adaSession));
        lenient().when(repositoryQueryService.getEntityById(organizationId, repositoryId)).thenReturn(
                RepositoryMocks.repository(organizationId, "git@example:village.git", RepositoryStatus.ACTIVE));
        return new StoredPlan(plan, adaSession, feedback);
    }

    private SessionHandoffResponse handoff(String path, String content) {
        return new SessionHandoffResponse(path, "DONE", content, Instant.parse("2026-10-25T09:00:00Z"));
    }

    /** The planning handoff of the feature, which names the spec's path. */
    private SessionHandoffResponse planningHandoff() {
        return handoff(FEATURE + "/planning.md", "# Planning\n\nSpec: `docs/spec.md`.\n");
    }

    @Nested
    @DisplayName("Opening the page of a plan")
    class GetPlan {

        @Test
        @DisplayName("A MEMBER who cannot read Ada's sessions sees no latest session, no version session and no delivery")
        void colleagueMember_seesNoSessionOfAda() {
            // Arrange: Bo reads only his own sessions, and the plan is Ada's.
            StoredPlan stored = aSpecPlanOfAdaWithDeliveredFeedback();
            SessionReaderInternal reader = readerOf(bo);
            when(sessionQueryService.getReader(bo, organizationId)).thenReturn(reader);
            when(organizationAccessQueryService.verifyTenantAccess(bo, organizationId)).thenReturn(
                    IdentityMocks.member(organization, bo, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE));

            // Act
            PlanDetailResponse page = planQueryService.getPlan(bo, organizationId, stored.plan().getId());

            // Assert: the plan and its feedback stay, the sessions are not named.
            assertNull(page.latestSession());
            assertEquals(1, page.versions().size());
            assertNull(page.versions().get(0).sessionId());
            assertEquals(1, page.feedback().size());
            assertEquals("Nice", page.feedback().get(0).comment());
            assertEquals(stored.feedback().getDeliveredAt(), page.feedback().get(0).deliveredAt());
            assertNull(page.feedback().get(0).deliveredSessionId());
        }

        @Test
        @DisplayName("A MEMBER reads the sessions of his own plan, which he wrote")
        void ownerOfThePlan_seesHisSessionsAndTheDelivery() {
            // Arrange: Ada reads her own sessions.
            StoredPlan stored = aSpecPlanOfAdaWithDeliveredFeedback();
            when(sessionQueryService.getReader(ada, organizationId)).thenReturn(readerOf(ada));

            // Act
            PlanDetailResponse page = planQueryService.getPlan(ada, organizationId, stored.plan().getId());

            // Assert
            assertNotNull(page.latestSession());
            assertEquals("ada-session", page.latestSession().sessionId());
            assertEquals("ada-session", page.versions().get(0).sessionId());
            assertEquals("ada-session", page.feedback().get(0).deliveredSessionId());
        }

        @Test
        @DisplayName("An ADMIN or OWNER reads every session of the plan")
        void adminReader_seesEverySession() {
            // Arrange
            StoredPlan stored = aSpecPlanOfAdaWithDeliveredFeedback();
            when(sessionQueryService.getReader(bo, organizationId)).thenReturn(adminReader());
            when(organizationAccessQueryService.verifyTenantAccess(bo, organizationId)).thenReturn(
                    IdentityMocks.member(organization, bo, OrganizationMemberRole.ADMIN, OrganizationMemberStatus.ACTIVE));

            // Act
            PlanDetailResponse page = planQueryService.getPlan(bo, organizationId, stored.plan().getId());

            // Assert
            assertEquals("ada-session", page.latestSession().sessionId());
            assertEquals("ada-session", page.versions().get(0).sessionId());
            assertEquals("ada-session", page.feedback().get(0).deliveredSessionId());
        }

        @Test
        @DisplayName("A MEMBER who reads the sessions of Ada's agent through its owner sees the plan's sessions of that user")
        void readerOfThePlanUser_seesTheDelivery() {
            // Arrange: Bo owns the user who wrote the plan, so his reader holds that user.
            StoredPlan stored = aSpecPlanOfAdaWithDeliveredFeedback();
            when(sessionQueryService.getReader(bo, organizationId)).thenReturn(readerOf(bo, ada));
            when(organizationAccessQueryService.verifyTenantAccess(bo, organizationId)).thenReturn(
                    IdentityMocks.member(organization, bo, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE));

            // Act
            PlanDetailResponse page = planQueryService.getPlan(bo, organizationId, stored.plan().getId());

            // Assert
            assertEquals("ada-session", page.latestSession().sessionId());
            assertEquals("ada-session", page.feedback().get(0).deliveredSessionId());
        }

        @Test
        @DisplayName("The handoffs come from the readable sessions only, through the reader of the request")
        void handoffs_areReadWithTheReader() {
            // Arrange: only Bo's own handoff is readable, and it is not the planning handoff.
            StoredPlan stored = aSpecPlanOfAdaWithDeliveredFeedback();
            SessionReaderInternal reader = readerOf(bo);
            when(sessionQueryService.getReader(bo, organizationId)).thenReturn(reader);
            when(organizationAccessQueryService.verifyTenantAccess(bo, organizationId)).thenReturn(
                    IdentityMocks.member(organization, bo, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE));
            when(sessionQueryService.findFeatureHandoffs(reader, organizationId, repositoryId, FEATURE))
                    .thenReturn(List.of(handoff(FEATURE + "/backend/mine.md", "# Mine\n")));

            // Act
            PlanDetailResponse page = planQueryService.getPlan(bo, organizationId, stored.plan().getId());

            // Assert: Bo's handoff only, and no planning handoff.
            assertEquals(1, page.handoffs().size());
            assertEquals(FEATURE + "/backend/mine.md", page.handoffs().get(0).path());
            assertNull(page.planningHandoffPath());
            verify(sessionQueryService).findFeatureHandoffs(reader, organizationId, repositoryId, FEATURE);
        }

        @Test
        @DisplayName("The planning handoff is named when its session is readable")
        void readablePlanningHandoff_isNamed() {
            // Arrange
            StoredPlan stored = aSpecPlanOfAdaWithDeliveredFeedback();
            SessionReaderInternal reader = adminReader();
            when(sessionQueryService.getReader(ada, organizationId)).thenReturn(reader);
            when(sessionQueryService.findFeatureHandoffs(reader, organizationId, repositoryId, FEATURE))
                    .thenReturn(List.of(planningHandoff()));

            // Act
            PlanDetailResponse page = planQueryService.getPlan(ada, organizationId, stored.plan().getId());

            // Assert
            assertEquals(FEATURE + "/planning.md", page.planningHandoffPath());
        }
    }

    @Nested
    @DisplayName("Listing plans filtered by a session")
    class ListPlans {

        private PlanQueryRequest aQueryForTheSession() {
            PlanQueryRequest query = new PlanQueryRequest();
            query.setSessionId("ada-session");
            return query;
        }

        @Test
        @DisplayName("A session the user may not read answers the not-found error, and no plan is read")
        void colleaguesSession_isNotFoundAndReadsNoPlan() {
            // Arrange
            when(sessionQueryService.getReadableEntityBySessionId(bo, organizationId, "ada-session"))
                    .thenThrow(new NotFoundException(ExceptionDomainSkillsError.NOT_RESOURCE_FOUND,
                            Map.of("sessionId", "ada-session")));

            // Act and Assert
            assertThrows(NotFoundException.class,
                    () -> planQueryService.listPlans(bo, organizationId, aQueryForTheSession()));
            verifyNoInteractions(planRepository);
        }

        @Test
        @DisplayName("A readable session narrows the list to the plans of that session")
        @SuppressWarnings("unchecked")
        void readableSession_isResolvedThroughTheReadableLookup() {
            // Arrange
            Session adaSession = sessionOf(ada, "ada-session");
            when(sessionQueryService.getReadableEntityBySessionId(ada, organizationId, "ada-session")).thenReturn(adaSession);
            when(organizationAccessQueryService.verifyTenantAccess(ada, organizationId)).thenReturn(
                    IdentityMocks.member(organization, ada, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE));
            when(userAccessHelper.findOwnedAgentIds(ada, organizationId)).thenReturn(Set.of());
            when(planRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<Plan>(List.of()));

            // Act
            Page<PlanListResponse> page = planQueryService.listPlans(ada, organizationId, aQueryForTheSession());

            // Assert
            assertTrue(page.isEmpty());
            verify(sessionQueryService).getReadableEntityBySessionId(ada, organizationId, "ada-session");
        }
    }

    @Nested
    @DisplayName("Reading the feedback of a plan for its reviewer agent")
    class GetFeedback {

        @Test
        @DisplayName("The reviewer agent's read keeps the session that received each item")
        void reviewerAgentRead_keepsDeliveredSessionId() {
            // Arrange: the reviewer agent's read loads the plan by id alone, for the organization it names.
            StoredPlan stored = aSpecPlanOfAdaWithDeliveredFeedback();
            when(planRepository.findById(stored.plan().getId())).thenReturn(Optional.of(stored.plan()));

            // Act
            List<PlanFeedbackResponse> feedback = planQueryService.getFeedback(stored.plan().getId());

            // Assert: a system read, applying no reader rule.
            assertEquals(1, feedback.size());
            assertEquals("ada-session", feedback.get(0).deliveredSessionId());
            verifyNoInteractions(organizationAccessQueryService);
        }
    }
}
