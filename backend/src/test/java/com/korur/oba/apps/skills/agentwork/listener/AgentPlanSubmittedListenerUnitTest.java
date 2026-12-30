package com.korur.oba.apps.skills.agentwork.listener;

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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.plan.event.AgentPlanSubmittedEvent;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

@ExtendWith(MockitoExtension.class)
class AgentPlanSubmittedListenerUnitTest {

    private static final String WHOLE_REPOSITORY = "korurlabs/oba";
    private static final String FOLDER_REPOSITORY = "korurlabs/example";

    @Mock
    private GithubApprovalsClient githubApprovalsClient;
    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private PlanQueryService planQueryService;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private AgentRoutineService agentRoutineService;

    private final AgentReviewProperties agentReviewProperties = new AgentReviewProperties();
    private AgentPlanSubmittedListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.fromString("2b7e1c4d-5f6a-4b7c-8d9e-0f1a2b3c4d5e");
    private final UUID versionId = UUID.fromString("7c1d2e3f-4a5b-4c6d-8e7f-9a0b1c2d3e4f");
    private final UUID reviewerAgentUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        agentReviewProperties.setRepositories(List.of(WHOLE_REPOSITORY, FOLDER_REPOSITORY + ":apps/web"));
        LoggingService loggingService = new LoggingService();
        // The real folder check runs, so these tests show which file scopes reach the reviewer agent.
        AgentReviewFolderValidator agentReviewFolderValidator = new AgentReviewFolderValidator(agentReviewProperties,
                githubApprovalsClient, agentPlanVersionRepository, agentTicketReader, loggingService);
        listener = new AgentPlanSubmittedListener(agentReviewProperties, agentReviewFolderValidator, planQueryService,
                agentTicketReader, agentRoutineService, loggingService);
    }

    /** The plan changes korurlabs/oba, which is on the review list as a whole. */
    private void planOfAListedRepository() {
        when(planQueryService.findAgentPlanRepository(organizationId, planId)).thenReturn(WHOLE_REPOSITORY);
    }

    /** The plan changes korurlabs/example, of which only the folder apps/web is on the review list. */
    private void planOfAFolderRepository() {
        when(planQueryService.findAgentPlanRepository(organizationId, planId)).thenReturn(FOLDER_REPOSITORY);
    }

    /** The version of the plan in korurlabs/example is stored with this file scope. */
    private void storedFileScope(UUID storedVersionId, String... fileScope) {
        AgentPlanVersion version = AgentPlanVersion.builder().organizationId(organizationId).ticketId(ticketId)
                .planVersionId(storedVersionId).repositoryFullName(FOLDER_REPOSITORY).fileScope(fileScope).build();
        when(agentPlanVersionRepository.findByPlanVersionId(storedVersionId)).thenReturn(Optional.of(version));
    }

    /** The text the reviewer's routine is fired with for this version. */
    private String planReviewText(UUID reviewedVersionId) {
        return "{\"v\":1,\"kind\":\"PLAN_REVIEW\",\"planId\":\"" + planId + "\",\"versionId\":\""
                + reviewedVersionId + "\",\"ticket\":\"ACME-241\"}";
    }

    /** The reviewer's routine accepts a fire with this text. */
    private void routineAccepts(String fireText) {
        when(agentRoutineService.fire(organizationId, reviewerAgentUserId, fireText)).thenReturn(
                Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "session", "url")));
    }

    private AgentTicketView ticket() {
        return new AgentTicketView(ticketId, "ACME-241", "Add the plan review", null, null, false, UUID.randomUUID(),
                organizationId, false);
    }

    @Nested
    @DisplayName("Asking the reviewer agent for a verdict on a new agent plan version")
    class OnAgentPlanSubmitted {

        static List<Named<String[]>> outsideScopes() {
            return List.of(
                    Named.of("one path outside", new String[]{"apps/web/a.ts", "backend/App.java"}),
                    Named.of("an empty file scope", new String[]{}),
                    Named.of("a path with ..", new String[]{"apps/web/../api"}),
                    Named.of("a folder that starts the same", new String[]{"apps/website"}));
        }

        @Test
        @DisplayName("For a repository listed as a whole the reviewer's routine is fired once with the plan review "
                + "text naming the plan, the version and the ticket key, and the file scope is not read")
        void reviewerConfigured_firesOnceWithThePlanReviewText() {
            // Arrange: a configured reviewer agent, a live ticket and a routine that accepts the fire.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            planOfAListedRepository();
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket()));
            String fireText = planReviewText(versionId);
            routineAccepts(fireText);

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: the reviewer's routine is fired once, in the plan's organization, with exactly that text.
            verify(agentRoutineService).fire(organizationId, reviewerAgentUserId, fireText);
            verifyNoInteractions(agentPlanVersionRepository);
        }

        @Test
        @DisplayName("For a repository listed with a folder the reviewer's routine is fired once when every path of "
                + "the file scope is the folder or below it")
        void everyPathInsideTheFolder_firesOnceWithThePlanReviewText() {
            // Arrange: a configured reviewer agent, a live ticket and a version that stays inside apps/web.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            planOfAFolderRepository();
            storedFileScope(versionId, "apps/web", "apps/web/src/a.ts");
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket()));
            String fireText = planReviewText(versionId);
            routineAccepts(fireText);

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: the reviewer's routine is fired once, with exactly that text.
            verify(agentRoutineService).fire(organizationId, reviewerAgentUserId, fireText);
        }

        @ParameterizedTest
        @MethodSource("outsideScopes")
        @DisplayName("For a repository listed with a folder nothing is fired when the file scope is not known to stay "
                + "inside it, so the plan waits for an admin")
        void fileScopeNotInsideTheFolder_firesNothing(String[] fileScope) {
            // Arrange: a configured reviewer agent, a live ticket and a version with this file scope.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            planOfAFolderRepository();
            storedFileScope(versionId, fileScope);
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket()));

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired.
            verifyNoInteractions(agentRoutineService);
        }

        @Test
        @DisplayName("When a new version leaves the folder the reviewer agent is asked about the first version only")
        void newVersionLeavesTheFolder_firesOnlyForTheFirstVersion() {
            // Arrange: version 1 stays inside apps/web and version 2 does not.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            UUID secondVersionId = UUID.randomUUID();
            planOfAFolderRepository();
            storedFileScope(versionId, "apps/web/a.ts");
            storedFileScope(secondVersionId, "apps/web/a.ts", "backend/App.java");
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.of(ticket()));
            String fireText = planReviewText(versionId);
            routineAccepts(fireText);

            // Act: both versions have committed, one after the other.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));
            listener.onAgentPlanSubmitted(
                    new AgentPlanSubmittedEvent(organizationId, ticketId, planId, secondVersionId));

            // Assert: the only fire is the one for version 1.
            verify(agentRoutineService).fire(organizationId, reviewerAgentUserId, fireText);
            verifyNoMoreInteractions(agentRoutineService);
        }

        @Test
        @DisplayName("Without a configured reviewer agent nothing is fired and the ticket is not read, so the plan "
                + "waits for an admin")
        void noReviewerConfigured_firesNothing() {
            // Arrange: no reviewer agent is configured.
            agentReviewProperties.setAgentUserId(null);

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired, and neither the repository nor the ticket is read.
            verifyNoInteractions(agentRoutineService, agentTicketReader, planQueryService);
        }

        @Test
        @DisplayName("A plan for a repository not on the review list fires nothing and its ticket is not read, so "
                + "the plan waits for an admin")
        void repositoryNotListed_firesNothing() {
            // Arrange: a configured reviewer agent, and a plan in korurlabs/other, which it does not review.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            when(planQueryService.findAgentPlanRepository(organizationId, planId)).thenReturn("korurlabs/other");

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired and no ticket is read.
            verifyNoInteractions(agentRoutineService, agentTicketReader);
        }

        @Test
        @DisplayName("A plan that names no repository any more fires nothing and its ticket is not read")
        void noRepository_firesNothing() {
            // Arrange: a configured reviewer agent, and a plan removed since with its repository, which is on no list.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            when(planQueryService.findAgentPlanRepository(organizationId, planId)).thenReturn(null);

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired and no ticket is read.
            verifyNoInteractions(agentRoutineService, agentTicketReader);
        }

        @Test
        @DisplayName("A ticket deleted since the version was stored fires nothing")
        void ticketDeletedSince_firesNothing() {
            // Arrange: a configured reviewer agent, and a ticket that is no longer live.
            agentReviewProperties.setAgentUserId(reviewerAgentUserId);
            planOfAListedRepository();
            when(agentTicketReader.findLive(organizationId, ticketId)).thenReturn(Optional.empty());

            // Act: the new version has committed.
            listener.onAgentPlanSubmitted(new AgentPlanSubmittedEvent(organizationId, ticketId, planId, versionId));

            // Assert: no routine is fired.
            verify(agentRoutineService, never()).fire(any(), any(), anyString());
        }
    }
}
