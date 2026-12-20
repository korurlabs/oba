package com.korur.oba.apps.kaya.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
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
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.AgentPlanReviewTicketResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.mapper.PlanMapper;
import com.korur.oba.apps.kaya.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.kaya.plan.validator.PlanValidator;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * One version of an agent's plan as the reviewer agent reads it through
 * {@link PlanQueryServiceImpl#getAgentPlanReview}. The reviewer check and the plan checks run for real; only the
 * reads are mocked.
 */
@ExtendWith(MockitoExtension.class)
class PlanQueryServiceImplUnitReviewerAgentTest {

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private AgentTicketReader agentTicketReader;

    private PlanQueryServiceImpl planQueryService;

    private final UUID organizationId = UUID.randomUUID();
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
        planQueryService = new PlanQueryServiceImpl(planRepository, planVersionRepository,
                mock(PlanFeedbackRepository.class), mock(SessionQueryService.class), mock(KayaUserQueryService.class),
                repositoryQueryService, mock(OrganizationAccessQueryService.class),
                mock(UserAccessHelper.class), new DeliveryProposalProperties("https://kaya.example.com/"),
                new PlanMapper(repositoryQueryService, mock(PackQueryService.class),
                        mock(KayaUserQueryService.class), agentTicketReader, mock(AgentChatInputQueryService.class),
                        mock(SessionQueryService.class), new DeliveryProposalProperties("https://kaya.example.com/")),
                loggingService, new SortResolver(loggingService),
                new PlanValidator(planVersionRepository, loggingService), agentReviewValidator);
    }

    private User agent(UUID id) {
        return User.builder().id(id).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
    }

    private Plan givenPlan(PlanKind kind, int latest) {
        Plan plan = Plan.builder().id(UUID.randomUUID()).organizationId(organizationId).repositoryId(UUID.randomUUID())
                .kind(kind).ticketId(UUID.randomUUID()).title("t").userId(UUID.randomUUID())
                .reviewState(PlanReviewState.OPEN).latestVersionNumber(latest).build();
        when(planRepository.findByIdAndOrganizationId(plan.getId(), organizationId)).thenReturn(Optional.of(plan));
        return plan;
    }

    private PlanVersion givenVersion(Plan plan, int number) {
        PlanVersion version = PlanVersion.builder().id(UUID.randomUUID()).planId(plan.getId()).number(number)
                .content("# Plan").lineCount(1).build();
        when(planVersionRepository.findByIdAndPlanId(version.getId(), plan.getId())).thenReturn(Optional.of(version));
        return version;
    }

    @Nested
    @DisplayName("Reading an agent plan version for the reviewer agent")
    class GetAgentPlanReview {

        @Test
        @DisplayName("The reviewer agent reads the version's text, the plan's ticket, the repository as owner/name "
                + "and whether the version is the latest")
        void reviewerOnALatestVersion_returnsTheVersionWithTicketAndRepository() {
            // Arrange: an agent plan at version 2 for a live ticket, in the repository github.com/korurlabs/oba.
            Plan plan = givenPlan(PlanKind.AGENT, 2);
            PlanVersion version = givenVersion(plan, 2);
            AgentTicketView ticket = new AgentTicketView(plan.getTicketId(), "ACME-241", "Add the review",
                    "The description", null, false, UUID.randomUUID(), organizationId, false);
            when(agentTicketReader.findAllByIds(organizationId, List.of(plan.getTicketId())))
                    .thenReturn(Map.of(plan.getTicketId(), ticket));
            when(repositoryQueryService.getEntityById(organizationId, plan.getRepositoryId()))
                    .thenReturn(Repository.builder().remoteUrl("github.com/korurlabs/oba").build());

            // Act: the reviewer agent reads the version.
            AgentPlanReviewResponse response = planQueryService.getAgentPlanReview(reviewer, plan.getId(),
                    version.getId());

            // Assert: the response carries the version, the ticket, owner/name and the latest flag.
            assertEquals(new AgentPlanReviewResponse(plan.getId(), version.getId(), true, PlanReviewState.OPEN,
                    new AgentPlanReviewTicketResponse("ACME-241", "Add the review", "The description"),
                    "korurlabs/oba", "# Plan"), response);
        }

        @Test
        @DisplayName("An older version reads with latest false, so the reviewer gives no verdict on it")
        void olderVersion_isNotLatest() {
            // Arrange: an agent plan at version 3, read at version 2.
            Plan plan = givenPlan(PlanKind.AGENT, 3);
            PlanVersion version = givenVersion(plan, 2);
            when(agentTicketReader.findAllByIds(organizationId, List.of(plan.getTicketId()))).thenReturn(Map.of());
            when(repositoryQueryService.getEntityById(organizationId, plan.getRepositoryId()))
                    .thenReturn(Repository.builder().remoteUrl("github.com/korurlabs/oba").build());

            // Act: the reviewer agent reads the older version.
            AgentPlanReviewResponse response = planQueryService.getAgentPlanReview(reviewer, plan.getId(),
                    version.getId());

            // Assert: the version is not the latest, and a removed ticket names none.
            assertFalse(response.latest());
            assertNull(response.ticket());
        }

        @Test
        @DisplayName("An agent other than the configured reviewer is refused with KAY_AGW_045 before the plan is read")
        void anotherAgent_isRefusedBeforeThePlanIsRead() {
            // Arrange: an agent that is not the configured reviewer.
            User other = agent(UUID.randomUUID());

            // Act: the other agent reads a version.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> planQueryService.getAgentPlanReview(other, UUID.randomUUID(), UUID.randomUUID()));

            // Assert: the refusal names the reviewer rule, and no plan was read.
            assertEquals(ExceptionDomainKayaError.AGW_REVIEW_NOT_REVIEWER_AGENT.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planRepository, planVersionRepository);
        }

        @Test
        @DisplayName("A plan for a repository not on the review list is refused with KAY_AGW_046 before its version "
                + "or ticket is read, so it waits for an admin")
        void repositoryNotListed_isRefusedBeforeTheVersionIsRead() {
            // Arrange: an agent plan in github.com/korurlabs/other, which the reviewer agent does not review.
            Plan plan = givenPlan(PlanKind.AGENT, 1);
            when(repositoryQueryService.getEntityById(organizationId, plan.getRepositoryId()))
                    .thenReturn(Repository.builder().remoteUrl("github.com/korurlabs/other").build());

            // Act: the reviewer agent reads a version of it.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> planQueryService.getAgentPlanReview(reviewer, plan.getId(), UUID.randomUUID()));

            // Assert: the refusal names the review list, and neither the version nor the ticket was read.
            assertEquals(ExceptionDomainKayaError.AGW_REVIEW_REPOSITORY_NOT_ALLOWED.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planVersionRepository, agentTicketReader);
        }

        @Test
        @DisplayName("A person's spec plan answers KAY_NF_001, so the reviewer agent learns nothing of it")
        void specPlan_answersNotFound() {
            // Arrange: a person's spec plan.
            Plan plan = givenPlan(PlanKind.SPEC, 1);

            // Act: the reviewer agent reads it.
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> planQueryService.getAgentPlanReview(reviewer, plan.getId(), UUID.randomUUID()));

            // Assert: the plan answers as not found, and none of its versions was read.
            assertEquals(ExceptionDomainKayaError.NOT_PLAN_FOUND.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planVersionRepository);
        }
    }
}
