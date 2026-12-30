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
import org.springframework.data.domain.PageRequest;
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
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.mock_data.IdentityMocks;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.plan.dto.request.PlanQueryRequest;
import com.korur.oba.apps.skills.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.mapper.PlanMapper;
import com.korur.oba.apps.skills.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.skills.plan.repository.PlanRepository;
import com.korur.oba.apps.skills.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.skills.plan.validator.PlanValidator;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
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
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private DeliveryProposalProperties deliveryProposalProperties;
    @Mock
    private PlanMapper planMapper;

    private PlanQueryServiceImpl planQueryService;
    private Organization organization;
    private User reader;
    private final UUID agentUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        planQueryService = new PlanQueryServiceImpl(planRepository, planVersionRepository, planFeedbackRepository,
                sessionQueryService, skillsUserQueryService, repositoryQueryService,
                organizationAccessQueryService, userAccessHelper, deliveryProposalProperties, planMapper,
                new LoggingService(), new SortResolver(new LoggingService()),
                new PlanValidator(planVersionRepository, new LoggingService()), mock(AgentReviewValidator.class),
                mock(AgentReviewFolderValidator.class));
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
         * The service hands the whole page to the mapper in one call, which names the tickets, repositories, packs
         * and users of all its rows at once, and keeps the page's position and total count.
         */
        @Test
        @DisplayName("A page of plans reaches the mapper in one call and keeps its position and total")
        @SuppressWarnings("unchecked")
        void pageOfPlans_reachesTheMapperInOneCallAndKeepsItsTotal() {
            // Arrange: an ADMIN lists the second page of two plans per page, out of five plans.
            readerHasRole(OrganizationMemberRole.ADMIN);
            Plan agentPlan = Plan.builder().id(UUID.randomUUID()).organizationId(organization.getId())
                    .repositoryId(UUID.randomUUID()).kind(PlanKind.AGENT).title("Change the lookup")
                    .ticketId(UUID.randomUUID()).userId(agentUserId).latestVersionNumber(1).build();
            Plan specPlan = Plan.builder().id(UUID.randomUUID()).organizationId(organization.getId())
                    .repositoryId(UUID.randomUUID()).kind(PlanKind.SPEC).title("04 Skills plans")
                    .userId(UUID.randomUUID()).latestVersionNumber(1).build();
            Pageable secondPage = PageRequest.of(1, 2);
            when(planRepository.findAll(any(Specification.class), any(Pageable.class)))
                    .thenReturn(new PageImpl<>(List.of(agentPlan, specPlan), secondPage, 5));

            // Act: the ADMIN opens the plans list.
            Page<PlanListResponse> page = planQueryService.listPlans(reader, organization.getId(),
                    new PlanQueryRequest());

            // Assert: one mapper call for the page, the page's position and total.
            verify(planMapper).toListResponses(List.of(agentPlan, specPlan));
            assertEquals(secondPage, page.getPageable());
            assertEquals(5, page.getTotalElements());
        }
    }

    @Nested
    class GetFilters {

        private final UUID personId = UUID.randomUUID();
        private final UUID repositoryId = UUID.randomUUID();

        /** The plans the reader's rule lets through, which the mapper then names as filter options. */
        @SuppressWarnings("unchecked")
        private PlanFiltersResponse givenReadablePlans(List<Plan> plans) {
            when(planRepository.findAll(any(Specification.class))).thenReturn(plans);
            PlanFiltersResponse options = new PlanFiltersResponse(
                    List.of(new PlanReferenceResponse(repositoryId, "village", null)), List.of(),
                    List.of(new PlanReferenceResponse(personId, "Bo", UserKind.HUMAN)));
            when(planMapper.toFiltersResponse(plans)).thenReturn(options);
            return options;
        }

        private Plan sessionPlanOfAPerson() {
            return Plan.builder().id(UUID.randomUUID()).organizationId(organization.getId()).repositoryId(repositoryId)
                    .kind(PlanKind.SESSION).title("Rename the lookup").userId(personId).latestVersionNumber(1).build();
        }

        /**
         * The filter options for a MEMBER who owns no agent come only from the plans the reader may see. The plans
         * are read only through the one query that applies the reader's rule, so no option comes from an AGENT plan
         * the reader may not see.
         */
        @Test
        @DisplayName("A member gets the options of the plans the reader's rule lets through")
        @SuppressWarnings("unchecked")
        void memberReader_offersOnlyTheValuesOfThePlansTheReaderMaySee() {
            // Arrange: a MEMBER without agents, who may see one SESSION plan of a person.
            readerHasRole(OrganizationMemberRole.MEMBER);
            when(userAccessHelper.findOwnedAgentIds(reader, organization.getId())).thenReturn(Set.of());
            List<Plan> readablePlans = List.of(sessionPlanOfAPerson());
            PlanFiltersResponse expected = givenReadablePlans(readablePlans);

            // Act: the MEMBER opens the filter options.
            PlanFiltersResponse options = planQueryService.getFilters(reader, organization.getId());

            // Assert: the options name exactly the readable plans, read through the reader's rule only.
            assertSame(expected, options);
            verify(planMapper).toFiltersResponse(readablePlans);
            verify(userAccessHelper).findOwnedAgentIds(reader, organization.getId());
            verify(planRepository).findAll(any(Specification.class));
            verifyNoMoreInteractions(planRepository);
        }

        /**
         * The filter options for an ADMIN come from every plan, without looking up owned agents.
         */
        @Test
        @DisplayName("An admin gets the options of every plan without an owned-agent lookup")
        void adminReader_readsEveryPlanWithoutLookingUpOwnedAgents() {
            // Arrange: an ADMIN, who may see every plan.
            readerHasRole(OrganizationMemberRole.ADMIN);
            List<Plan> readablePlans = List.of(sessionPlanOfAPerson());
            PlanFiltersResponse expected = givenReadablePlans(readablePlans);

            // Act: the ADMIN opens the filter options.
            PlanFiltersResponse options = planQueryService.getFilters(reader, organization.getId());

            // Assert: the options of every plan, and no owned agents were looked up.
            assertSame(expected, options);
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

            PlanVersionContentResponse content = planQueryService.getVersion(reader, organization.getId(), plan.getId(), 1);

            assertSame(expected, content);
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
            PlanVersion firstVersion = givenVersion(plan, 1);
            PlanVersionDiffResponse expected = new PlanVersionDiffResponse(1, "");
            when(planMapper.toFirstVersionDiffResponse(firstVersion)).thenReturn(expected);

            PlanVersionDiffResponse diff = planQueryService.getDiff(reader, organization.getId(), plan.getId(), 1);

            assertSame(expected, diff);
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
