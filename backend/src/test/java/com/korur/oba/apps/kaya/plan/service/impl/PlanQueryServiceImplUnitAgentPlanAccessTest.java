package com.korur.oba.apps.kaya.plan.service.impl;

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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.mock_data.IdentityMocks;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.plan.dto.request.PlanQueryRequest;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.mapper.PlanMapper;
import com.korur.oba.apps.kaya.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.kaya.plan.validator.PlanValidator;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.dojo.dto.SortResolver;

/**
 * Who reads an AGENT plan through {@link PlanQueryServiceImpl}: the plan is written from a ticket, so the
 * list asks for the reader's agents only when the reader is not an ADMIN or OWNER, and every read of one
 * plan checks the agents that wrote it before any version is loaded. Plans of the other kinds keep the
 * rule that every member reads them.
 */
@ExtendWith(MockitoExtension.class)
class PlanQueryServiceImplUnitAgentPlanAccessTest {

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private PlanFeedbackRepository planFeedbackRepository;
    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private KayaUserQueryService kayaUserQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private DeliveryProposalProperties deliveryProposalProperties;
    @Mock
    private PlanMapper planMapper;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private AgentChatInputQueryService agentChatInputQueryService;

    private PlanQueryServiceImpl planQueryService;
    private Organization organization;
    private User reader;
    private final UUID agentUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        planQueryService = new PlanQueryServiceImpl(planRepository, planVersionRepository, planFeedbackRepository,
                sessionQueryService, kayaUserQueryService, repositoryQueryService, packQueryService,
                organizationAccessQueryService, userAccessHelper, deliveryProposalProperties, planMapper,
                new LoggingService(), new SortResolver(new LoggingService()), agentTicketReader, agentChatInputQueryService,
                new PlanValidator(planVersionRepository, new LoggingService()), mock(AgentReviewValidator.class));
        organization = IdentityMocks.organization(OrganizationStatus.ACTIVE);
        reader = IdentityMocks.user("ada@example.com");
    }

    private void readerHasRole(OrganizationMemberRole role) {
        when(organizationAccessQueryService.verifyTenantAccess(reader, organization.getId()))
                .thenReturn(IdentityMocks.member(organization, reader, role, OrganizationMemberStatus.ACTIVE));
    }

    private Plan givenPlan(PlanKind kind) {
        Plan plan = Plan.builder().id(UUID.randomUUID()).organizationId(organization.getId())
                .repositoryId(UUID.randomUUID()).kind(kind).title("Change the lookup").userId(agentUserId)
                .latestVersionNumber(1).build();
        when(planRepository.findByIdAndOrganizationId(plan.getId(), organization.getId())).thenReturn(Optional.of(plan));
        return plan;
    }

    private PlanVersion givenVersion(Plan plan, int number) {
        PlanVersion version = PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(number)
                .content("# Plan").lineCount(1).build();
        when(planVersionRepository.findByPlanIdAndNumber(plan.getId(), number)).thenReturn(Optional.of(version));
        return version;
    }

    private void givenAgentsOfPlan(Plan plan) {
        when(planRepository.findAgentUserIdsOfPlan(plan.getId())).thenReturn(List.of(agentUserId));
    }

    private void refuseReader() {
        doThrow(new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE,
                Map.of("requiredRole", "ADMIN", "actualRole", "MEMBER")))
                .when(userAccessHelper).requireAdminOrAgentOwner(reader, organization.getId(), List.of(agentUserId));
    }

    @Nested
    class ListPlans {

        @SuppressWarnings("unchecked")
        private void givenEmptyPage() {
            when(planRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(Page.empty());
        }

        /**
         * Listing plans as a MEMBER looks up the agents the reader owns, so the list shows only the AGENT plans of
         * those agents.
         */
        @Test
        void memberReader_asksForTheAgentsTheReaderOwns() {
            readerHasRole(OrganizationMemberRole.MEMBER);
            when(userAccessHelper.findOwnedAgentIds(reader, organization.getId())).thenReturn(Set.of(agentUserId));
            givenEmptyPage();

            planQueryService.listPlans(reader, organization.getId(), new PlanQueryRequest());

            verify(userAccessHelper).findOwnedAgentIds(reader, organization.getId());
        }

        /**
         * Listing plans as an ADMIN never looks up owned agents, because an ADMIN reads every AGENT plan.
         */
        @Test
        void adminReader_readsEveryAgentPlanWithoutLookingUpOwnedAgents() {
            readerHasRole(OrganizationMemberRole.ADMIN);
            givenEmptyPage();

            planQueryService.listPlans(reader, organization.getId(), new PlanQueryRequest());

            verify(userAccessHelper, never()).findOwnedAgentIds(any(), any());
        }

        /**
         * A page with an AGENT plan and a SPEC plan reads the AGENT plan's ticket in one lookup for the whole page,
         * gives that ticket to the AGENT plan's row, and gives the SPEC plan's row none.
         */
        @Test
        @DisplayName("A page with an agent plan reads its ticket in one lookup and names it on that plan's row only")
        @SuppressWarnings("unchecked")
        void pageWithAgentPlan_readsItsTicketOnceAndNamesItOnTheRow() {
            // Arrange: an ADMIN lists a page with an AGENT plan of a ticket and a SPEC plan without one.
            readerHasRole(OrganizationMemberRole.ADMIN);
            UUID ticketId = UUID.randomUUID();
            Plan agentPlan = Plan.builder().id(UUID.randomUUID()).organizationId(organization.getId())
                    .repositoryId(UUID.randomUUID()).kind(PlanKind.AGENT).title("Change the lookup").ticketId(ticketId)
                    .userId(agentUserId).latestVersionNumber(1).build();
            Plan specPlan = Plan.builder().id(UUID.randomUUID()).organizationId(organization.getId())
                    .repositoryId(UUID.randomUUID()).kind(PlanKind.SPEC).title("04 Kaya plans")
                    .userId(UUID.randomUUID()).latestVersionNumber(1).build();
            when(planRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(agentPlan, specPlan)));
            AgentTicketView ticket = new AgentTicketView(ticketId, "KZN-311", "Title", null, AgentTicketStage.TODO,
                    false, UUID.randomUUID(), organization.getId(), false);
            when(agentTicketReader.findAllByIds(organization.getId(), Set.of(ticketId)))
                    .thenReturn(Map.of(ticketId, ticket));

            // Act: the ADMIN opens the plans list.
            planQueryService.listPlans(reader, organization.getId(), new PlanQueryRequest());

            // Assert: one ticket lookup for the page, the ticket on the AGENT plan's row and none on the SPEC plan's.
            verify(agentTicketReader).findAllByIds(organization.getId(), Set.of(ticketId));
            verify(planMapper).toListResponse(agentPlan, null, null, null, ticket);
            verify(planMapper).toListResponse(specPlan, null, null, null, null);
        }
    }

    @Nested
    class GetFilters {

        private final UUID personId = UUID.randomUUID();
        private final UUID repositoryId = UUID.randomUUID();

        @SuppressWarnings("unchecked")
        private void givenReadablePlans(Plan... plans) {
            when(planRepository.findAll(any(Specification.class))).thenReturn(List.of(plans));
            when(planMapper.toReferenceResponse(any(), any())).thenAnswer(invocation ->
                    new PlanReferenceResponse(invocation.getArgument(0), invocation.getArgument(1), null));
            when(planMapper.toUserReferenceResponse(any(), any(), any())).thenAnswer(invocation ->
                    new PlanReferenceResponse(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2)));
            when(planMapper.toFiltersResponse(any(), any(), any())).thenAnswer(invocation ->
                    new PlanFiltersResponse(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2)));
        }

        private Plan sessionPlanOfAPerson() {
            return Plan.builder().id(UUID.randomUUID()).organizationId(organization.getId()).repositoryId(repositoryId)
                    .kind(PlanKind.SESSION).title("Rename the lookup").userId(personId).latestVersionNumber(1).build();
        }

        /**
         * The filter options for a MEMBER who owns no agent come only from the plans the reader may see: the person and
         * repository of a SESSION plan, and no packs. The plans are read only through the one query that applies the
         * reader's rule, so no option comes from an AGENT plan the reader may not see.
         */
        @Test
        @SuppressWarnings("unchecked")
        void memberReader_offersOnlyTheValuesOfThePlansTheReaderMaySee() {
            readerHasRole(OrganizationMemberRole.MEMBER);
            when(userAccessHelper.findOwnedAgentIds(reader, organization.getId())).thenReturn(Set.of());
            givenReadablePlans(sessionPlanOfAPerson());
            when(kayaUserQueryService.getDisplayNames(organization.getId(), Set.of(personId)))
                    .thenReturn(Map.of(personId, "Bo"));
            when(kayaUserQueryService.getKinds(Set.of(personId))).thenReturn(Map.of(personId, UserKind.HUMAN));

            PlanFiltersResponse result = planQueryService.getFilters(reader, organization.getId());

            assertEquals(List.of(new PlanReferenceResponse(personId, "Bo", UserKind.HUMAN)), result.users());
            assertEquals(List.of(repositoryId), result.repositories().stream().map(PlanReferenceResponse::id).toList());
            assertEquals(List.of(), result.packs());
            verify(userAccessHelper).findOwnedAgentIds(reader, organization.getId());
            // The options never come from a query that skips the reader's rule.
            verify(planRepository).findAll(any(Specification.class));
            verifyNoMoreInteractions(planRepository);
        }

        /**
         * The filter options for an ADMIN come from every plan, here the person of a SESSION plan, without looking up
         * owned agents.
         */
        @Test
        void adminReader_readsEveryPlanWithoutLookingUpOwnedAgents() {
            readerHasRole(OrganizationMemberRole.ADMIN);
            givenReadablePlans(sessionPlanOfAPerson());

            PlanFiltersResponse result = planQueryService.getFilters(reader, organization.getId());

            assertEquals(List.of(personId), result.users().stream().map(PlanReferenceResponse::id).toList());
            verify(userAccessHelper, never()).findOwnedAgentIds(any(), any());
        }
    }

    @Nested
    class GetVersion {

        /**
         * When the agent plan check refuses the reader, reading a version of an AGENT plan throws forbidden with
         * GEN_SEC_003 before any version is read, so a refused reader learns nothing of the plan's content.
         */
        @Test
        void agentPlanReaderRefused_throwsForbiddenBeforeAnyVersionIsRead() {
            Plan plan = givenPlan(PlanKind.AGENT);
            givenAgentsOfPlan(plan);
            refuseReader();

            ForbiddenException exception = assertThrows(ForbiddenException.class,
                    () -> planQueryService.getVersion(reader, organization.getId(), plan.getId(), 1));

            assertEquals("GEN_SEC_003", exception.getErrorCode());
            verifyNoInteractions(planVersionRepository);
        }

        /**
         * When the agent plan check lets the reader through, reading a version of an AGENT plan checks the reader
         * against the plan's agents and returns the version's content.
         */
        @Test
        void agentPlanReaderAllowed_returnsTheVersionContent() {
            Plan plan = givenPlan(PlanKind.AGENT);
            givenAgentsOfPlan(plan);
            PlanVersion version = givenVersion(plan, 1);
            PlanVersionContentResponse expected = new PlanVersionContentResponse(1, "# Plan");
            when(planMapper.toVersionContentResponse(version)).thenReturn(expected);

            PlanVersionContentResponse result = planQueryService.getVersion(reader, organization.getId(), plan.getId(), 1);

            assertSame(expected, result);
            verify(userAccessHelper).requireAdminOrAgentOwner(reader, organization.getId(), List.of(agentUserId));
        }

        /**
         * A version of a SESSION plan is read without the agent plan check and without looking up the plan's agents,
         * because every member reads plans of the other kinds.
         */
        @Test
        void sessionPlan_isReadWithoutTheAgentPlanCheck() {
            Plan plan = givenPlan(PlanKind.SESSION);
            PlanVersion version = givenVersion(plan, 1);
            when(planMapper.toVersionContentResponse(version)).thenReturn(new PlanVersionContentResponse(1, "# Plan"));

            planQueryService.getVersion(reader, organization.getId(), plan.getId(), 1);

            verifyNoInteractions(userAccessHelper);
            verify(planRepository, never()).findAgentUserIdsOfPlan(any());
        }

        /**
         * A plan that is not found in the reader's organization throws not found and never reaches the agent plan
         * check, so a plan of another organization answers the same as an unknown id.
         */
        @Test
        void planOfAnotherOrganization_throwsNotFoundBeforeTheAgentPlanCheck() {
            UUID planId = UUID.randomUUID();
            when(planRepository.findByIdAndOrganizationId(planId, organization.getId())).thenReturn(Optional.empty());

            assertThrows(NotFoundException.class,
                    () -> planQueryService.getVersion(reader, organization.getId(), planId, 1));

            verifyNoInteractions(userAccessHelper);
        }
    }

    @Nested
    class GetDiff {

        /**
         * When the agent plan check refuses the reader, the diff of a version of an AGENT plan throws forbidden before
         * any version is read.
         */
        @Test
        void agentPlanReaderRefused_throwsForbiddenBeforeAnyVersionIsRead() {
            Plan plan = givenPlan(PlanKind.AGENT);
            givenAgentsOfPlan(plan);
            refuseReader();

            assertThrows(ForbiddenException.class,
                    () -> planQueryService.getDiff(reader, organization.getId(), plan.getId(), 1));

            verifyNoInteractions(planVersionRepository);
        }

        /**
         * When the agent plan check lets the reader through, the diff of version 1 of an AGENT plan is returned, empty
         * because the first version has no earlier one to compare with.
         */
        @Test
        void agentPlanReaderAllowed_returnsTheDiff() {
            Plan plan = givenPlan(PlanKind.AGENT);
            givenAgentsOfPlan(plan);
            givenVersion(plan, 1);
            PlanVersionDiffResponse expected = new PlanVersionDiffResponse(1, "");
            when(planMapper.toVersionDiffResponse(1, "")).thenReturn(expected);

            PlanVersionDiffResponse result = planQueryService.getDiff(reader, organization.getId(), plan.getId(), 1);

            assertSame(expected, result);
        }
    }

    @Nested
    class GetPlan {

        /**
         * When the agent plan check refuses the reader, reading an AGENT plan throws forbidden before its versions or
         * its feedback are read.
         */
        @Test
        void agentPlanReaderRefused_throwsForbiddenBeforeVersionsOrFeedbackAreRead() {
            Plan plan = givenPlan(PlanKind.AGENT);
            givenAgentsOfPlan(plan);
            refuseReader();

            assertThrows(ForbiddenException.class,
                    () -> planQueryService.getPlan(reader, organization.getId(), plan.getId()));

            verifyNoInteractions(planVersionRepository, planFeedbackRepository);
        }
    }
}
