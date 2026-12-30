package com.korur.oba.apps.skills.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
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
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.AgentPlanReviewTicketResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.mapper.PlanMapper;
import com.korur.oba.apps.skills.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.skills.plan.repository.PlanRepository;
import com.korur.oba.apps.skills.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.skills.plan.validator.PlanValidator;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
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
 * {@link PlanQueryServiceImpl#getAgentPlanReview}. The reviewer check, the folder check and the plan checks
 * run for real; only the reads are mocked.
 */
@ExtendWith(MockitoExtension.class)
class PlanQueryServiceImplUnitReviewerAgentTest {

    private static final String WHOLE_REPOSITORY = "korurlabs/oba";
    private static final String FOLDER_REPOSITORY = "korurlabs/example";

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;

    private PlanQueryServiceImpl planQueryService;

    private final UUID organizationId = UUID.randomUUID();
    private final User reviewer = agent(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        LoggingService loggingService = new LoggingService();
        AgentReviewProperties properties = new AgentReviewProperties();
        properties.setAgentUserId(reviewer.getId());
        properties.setRepositories(List.of(WHOLE_REPOSITORY, FOLDER_REPOSITORY + ":apps/web"));
        AgentReviewValidator agentReviewValidator = new AgentReviewValidator(mock(GithubClient.class),
                mock(GithubReviewerClient.class), mock(OrganizationMemberQueryService.class), properties,
                loggingService);
        AgentReviewFolderValidator agentReviewFolderValidator = new AgentReviewFolderValidator(properties,
                mock(GithubApprovalsClient.class), agentPlanVersionRepository, agentTicketReader, loggingService);
        planQueryService = new PlanQueryServiceImpl(planRepository, planVersionRepository,
                mock(PlanFeedbackRepository.class), mock(SessionQueryService.class), mock(SkillsUserQueryService.class),
                repositoryQueryService, mock(OrganizationAccessQueryService.class),
                mock(UserAccessHelper.class), new DeliveryProposalProperties("https://skills.example.com/"),
                new PlanMapper(repositoryQueryService, mock(PackQueryService.class),
                        mock(SkillsUserQueryService.class), agentTicketReader, mock(AgentChatInputQueryService.class),
                        mock(SessionQueryService.class), new DeliveryProposalProperties("https://skills.example.com/")),
                loggingService, new SortResolver(loggingService),
                new PlanValidator(planVersionRepository, loggingService), agentReviewValidator,
                agentReviewFolderValidator);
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

    /** A version of a plan in korurlabs/example, of which only apps/web is listed, stored with this file scope. */
    private PlanVersion givenVersionWithFileScope(Plan plan, int number, String... fileScope) {
        PlanVersion version = givenVersion(plan, number);
        when(repositoryQueryService.getOwnerAndName(organizationId, plan.getRepositoryId()))
                .thenReturn(FOLDER_REPOSITORY);
        AgentPlanVersion scope = AgentPlanVersion.builder().organizationId(organizationId).ticketId(plan.getTicketId())
                .planVersionId(version.getId()).repositoryFullName(FOLDER_REPOSITORY).fileScope(fileScope).build();
        when(agentPlanVersionRepository.findByPlanVersionId(version.getId())).thenReturn(Optional.of(scope));
        return version;
    }

    /** The plan's ticket is live and leads to a pull request, so only the file scope can cause a refusal. */
    private AgentTicketView givenLiveTicket(Plan plan) {
        AgentTicketView ticket = new AgentTicketView(plan.getTicketId(), "ACME-241", "Add the review",
                "The description", null, false, UUID.randomUUID(), organizationId, false);
        when(agentTicketReader.findLive(organizationId, plan.getTicketId())).thenReturn(Optional.of(ticket));
        return ticket;
    }

    @Nested
    @DisplayName("Reading an agent plan version for the reviewer agent")
    class GetAgentPlanReview {

        static List<Named<String[]>> outsideScopes() {
            return List.of(
                    Named.of("one path outside", new String[]{"apps/web/a.ts", "backend/App.java"}),
                    Named.of("an empty file scope", new String[]{}),
                    Named.of("a path with ..", new String[]{"apps/web/../api"}),
                    Named.of("a folder that starts the same", new String[]{"apps/website"}));
        }

        @Test
        @DisplayName("The reviewer agent reads the version's text, the plan's ticket, the repository as owner/name "
                + "and whether the version is the latest; for a repository listed as a whole the file scope is not "
                + "read")
        void reviewerOnALatestVersion_returnsTheVersionWithTicketAndRepository() {
            // Arrange: an agent plan at version 2 for a live ticket, in the repository GitHub names korurlabs/oba.
            Plan plan = givenPlan(PlanKind.AGENT, 2);
            PlanVersion version = givenVersion(plan, 2);
            AgentTicketView ticket = new AgentTicketView(plan.getTicketId(), "ACME-241", "Add the review",
                    "The description", null, false, UUID.randomUUID(), organizationId, false);
            when(agentTicketReader.findAllByIds(organizationId, List.of(plan.getTicketId())))
                    .thenReturn(Map.of(plan.getTicketId(), ticket));
            when(repositoryQueryService.getOwnerAndName(organizationId, plan.getRepositoryId()))
                    .thenReturn("korurlabs/oba");

            // Act: the reviewer agent reads the version.
            AgentPlanReviewResponse response = planQueryService.getAgentPlanReview(reviewer, plan.getId(),
                    version.getId());

            // Assert: the response carries the version, the ticket, owner/name and the latest flag.
            assertEquals(new AgentPlanReviewResponse(plan.getId(), version.getId(), true, PlanReviewState.OPEN,
                    new AgentPlanReviewTicketResponse("ACME-241", "Add the review", "The description"),
                    "korurlabs/oba", "# Plan"), response);
            // Assert: a repository listed as a whole needs no look at the file scope.
            verifyNoInteractions(agentPlanVersionRepository);
        }

        @Test
        @DisplayName("For a repository listed with a folder the reviewer agent reads the version when every path of "
                + "the file scope is the folder or below it")
        void everyPathInsideTheFolder_returnsTheVersion() {
            // Arrange: an agent plan whose version stays inside apps/web, for a live ticket.
            Plan plan = givenPlan(PlanKind.AGENT, 1);
            PlanVersion version = givenVersionWithFileScope(plan, 1, "apps/web", "apps/web/src/a.ts");
            AgentTicketView ticket = givenLiveTicket(plan);
            when(agentTicketReader.findAllByIds(organizationId, List.of(plan.getTicketId())))
                    .thenReturn(Map.of(plan.getTicketId(), ticket));

            // Act: the reviewer agent reads the version.
            AgentPlanReviewResponse response = planQueryService.getAgentPlanReview(reviewer, plan.getId(),
                    version.getId());

            // Assert: the response carries the version, the ticket and the repository.
            assertEquals(new AgentPlanReviewResponse(plan.getId(), version.getId(), true, PlanReviewState.OPEN,
                    new AgentPlanReviewTicketResponse("ACME-241", "Add the review", "The description"),
                    FOLDER_REPOSITORY, "# Plan"), response);
        }

        @ParameterizedTest
        @MethodSource("outsideScopes")
        @DisplayName("For a repository listed with a folder the read is refused with SKL_AGW_051 when the file scope "
                + "is not known to stay inside it, so the plan waits for an admin")
        void fileScopeNotInsideTheFolder_isRefused(String[] fileScope) {
            // Arrange: an agent plan whose version has this file scope.
            Plan plan = givenPlan(PlanKind.AGENT, 1);
            PlanVersion version = givenVersionWithFileScope(plan, 1, fileScope);
            givenLiveTicket(plan);

            // Act: the reviewer agent reads the version.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> planQueryService.getAgentPlanReview(reviewer, plan.getId(), version.getId()));

            // Assert: the refusal names the folder.
            assertEquals(ExceptionDomainSkillsError.AGW_REVIEW_OUTSIDE_FOLDER.getCode(), refusal.getErrorCode());
        }

        @Test
        @DisplayName("An older version reads with latest false, so the reviewer gives no verdict on it")
        void olderVersion_isNotLatest() {
            // Arrange: an agent plan at version 3, read at version 2.
            Plan plan = givenPlan(PlanKind.AGENT, 3);
            PlanVersion version = givenVersion(plan, 2);
            when(agentTicketReader.findAllByIds(organizationId, List.of(plan.getTicketId()))).thenReturn(Map.of());
            when(repositoryQueryService.getOwnerAndName(organizationId, plan.getRepositoryId()))
                    .thenReturn("korurlabs/oba");

            // Act: the reviewer agent reads the older version.
            AgentPlanReviewResponse response = planQueryService.getAgentPlanReview(reviewer, plan.getId(),
                    version.getId());

            // Assert: the version is not the latest, and a removed ticket names none.
            assertFalse(response.latest());
            assertNull(response.ticket());
        }

        @Test
        @DisplayName("An agent other than the configured reviewer is refused with SKL_AGW_045 before the plan is read")
        void anotherAgent_isRefusedBeforeThePlanIsRead() {
            // Arrange: an agent that is not the configured reviewer.
            User other = agent(UUID.randomUUID());

            // Act: the other agent reads a version.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> planQueryService.getAgentPlanReview(other, UUID.randomUUID(), UUID.randomUUID()));

            // Assert: the refusal names the reviewer rule, and no plan was read.
            assertEquals(ExceptionDomainSkillsError.AGW_REVIEW_NOT_REVIEWER_AGENT.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planRepository, planVersionRepository);
        }

        @Test
        @DisplayName("A plan for a repository not on the review list is refused with SKL_AGW_046 before its version "
                + "or ticket is read, so it waits for an admin")
        void repositoryNotListed_isRefusedBeforeTheVersionIsRead() {
            // Arrange: an agent plan in korurlabs/other, which the reviewer agent does not review.
            Plan plan = givenPlan(PlanKind.AGENT, 1);
            when(repositoryQueryService.getOwnerAndName(organizationId, plan.getRepositoryId()))
                    .thenReturn("korurlabs/other");

            // Act: the reviewer agent reads a version of it.
            ValidationException refusal = assertThrows(ValidationException.class,
                    () -> planQueryService.getAgentPlanReview(reviewer, plan.getId(), UUID.randomUUID()));

            // Assert: the refusal names the review list, and neither the version nor the ticket was read.
            assertEquals(ExceptionDomainSkillsError.AGW_REVIEW_REPOSITORY_NOT_ALLOWED.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planVersionRepository, agentTicketReader);
        }

        @Test
        @DisplayName("A person's spec plan answers SKL_NF_001, so the reviewer agent learns nothing of it")
        void specPlan_answersNotFound() {
            // Arrange: a person's spec plan.
            Plan plan = givenPlan(PlanKind.SPEC, 1);

            // Act: the reviewer agent reads it.
            NotFoundException refusal = assertThrows(NotFoundException.class,
                    () -> planQueryService.getAgentPlanReview(reviewer, plan.getId(), UUID.randomUUID()));

            // Assert: the plan answers as not found, and none of its versions was read.
            assertEquals(ExceptionDomainSkillsError.NOT_PLAN_FOUND.getCode(), refusal.getErrorCode());
            verifyNoInteractions(planVersionRepository);
        }
    }
}
