package com.korur.oba.apps.skills.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.service.AgentPullRequestServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentMergeRetryStep;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunState;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.skills.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestDeliveryRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentRunService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentRunValidator;
import com.korur.oba.connect.github.client.GithubApprovalsClient;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubComparisonPayload;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.GithubOutcomeUnknownException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentPullRequestMergedEvent;
import com.korur.oba.shrine.agent.helper.AgentConfigPathMatcher;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.AT;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.HEAD_BRANCH;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.OTHER_SHA;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.openPullRequest;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.run;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.workflowRun;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * The loop on an agent's pull request with every collaborator mocked: a redelivered push changes
 * nothing, each push counts once towards the cap, a green head moves the ticket to review, a red head is
 * only recorded because the agent's session fixes it, the verdict waits while a run is open on the
 * ticket, and the sweep reports merge conflicts once per head. Every head a push or the sweep moves to
 * is checked first: its own files for agent configuration, recorded for good, and whether a push
 * allowance came before it; the sweep never moves to a head GitHub calls older.
 */
@ExtendWith(MockitoExtension.class)
class AgentPullRequestServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID TICKET_ID = UUID.randomUUID();
    private static final UUID AGENT_USER_ID = UUID.randomUUID();
    private static final String DELIVERY_ID = UUID.randomUUID().toString();
    private static final String SECOND_DELIVERY_ID = UUID.randomUUID().toString();
    private static final String THIRD_SHA = "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678";
    private static final String BASE = "main";

    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentPullRequestDeliveryRepository agentPullRequestDeliveryRepository;
    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentRunService agentRunService;
    @Mock
    private AgentRunTicketReporter agentRunTicketReporter;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private GithubClient githubClient;
    @Mock
    private GithubApprovalsClient githubApprovalsClient;
    @Mock
    private GithubReviewerClient githubReviewerClient;
    @Mock
    private AgentReviewFolderValidator agentReviewFolderValidator;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private LoggingService loggingService;
    @Mock
    private EntityManager entityManager;

    private AgentPullRequestServiceImpl service;
    private AgentRun openingRun;
    private AgentPullRequest pullRequest;

    @BeforeEach
    void setUp() {
        service = new AgentPullRequestServiceImpl(agentPullRequestRepository, agentPullRequestDeliveryRepository,
                agentRunRepository, agentRunService, new AgentPullRequestProperties(), agentRunTicketReporter,
                agentTicketReader, new AgentRunValidator(agentRunRepository, loggingService), githubClient,
                githubApprovalsClient, githubReviewerClient, agentReviewFolderValidator,
                new AgentReviewValidator(githubClient, githubReviewerClient, organizationMemberQueryService,
                        new AgentReviewProperties(), loggingService), new AgentConfigPathMatcher(),
                applicationEventPublisher, new TransactionTemplate(transactionManager),
                Clock.fixed(AT, ZoneOffset.UTC), loggingService, entityManager);
        openingRun = run(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, AgentRunKind.BUILD, AgentRunState.SUCCEEDED);
        pullRequest = openPullRequest(ORGANIZATION_ID, TICKET_ID, openingRun.getId());
        // The session asked before every push unless a test says otherwise: an allowance at the fixed clock's
        // time is never older than the move before a push.
        pullRequest.setPushAllowedAt(AT);
    }

    /**
     * A comparison as GitHub answers it, with the given status and changed files, and whether the file list
     * is whole.
     */
    private static GithubComparisonPayload comparison(String status, boolean complete, String... paths) {
        List<GithubPullRequestFilePayload> files = Arrays.stream(paths)
                .map((String path) -> new GithubPullRequestFilePayload(path, null, "modified"))
                .toList();
        return new GithubComparisonPayload(status, files, complete);
    }

    @Nested
    class ApplyPush {

        /**
         * A first push delivery records the new head and when it was pushed, and sets the CI verdict back
         * to PENDING, because the verdict of the old head says nothing about the new one.
         */
        @Test
        void firstDelivery_movesTheHeadAndWaitsForCiAgain() {
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            assertTrue(moved);
            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(AT, pullRequest.getHeadPushedAt());
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
        }

        /**
         * A push delivery that GitHub sends again finds its delivery row, so the push reports no move and the
         * pull request keeps its old head and its RED verdict.
         */
        @Test
        void redelivery_changesNothing() {
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 0);

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            assertFalse(moved);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(AgentPullRequestCiState.RED, pullRequest.getCiState());
        }

        /**
         * A push to a pull request no agent run opened reports no move and records no delivery, since the loop
         * only follows the agents' pull requests.
         */
        @Test
        void unlinkedPullRequest_changesNothing() {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 9)).thenReturn(Optional.empty());

            assertFalse(service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 9, BASE, HEAD_SHA, OTHER_SHA));
            verify(agentPullRequestDeliveryRepository, never())
                    .insertIfAbsent(anyString(), anyString(), any(), any(), any());
        }

        /**
         * GitHub sends the same push delivery twice: the first counts one push and records its head, and
         * the redelivery names the head already recorded, so it records no second delivery and the count
         * stays at one.
         */
        @Test
        void sameDeliveryTwice_countsThePushOnce() {
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);
            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            assertEquals(1, pullRequest.getFixRunsUsed());
            verify(agentPullRequestDeliveryRepository, times(1)).insertIfAbsent(DELIVERY_ID,
                    GithubConstant.EVENT_PULL_REQUEST, AT, ORGANIZATION_ID, pullRequest.getId());
        }

        /**
         * Two pushes delivered in the order they were made, each on top of the head before it: both move
         * the head and both count, so the pull request ends on the second push with two pushes used.
         */
        @Test
        void pushesInOrder_eachMoveTheHeadAndCount() {
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            stubSecondDelivery();

            boolean first = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);
            boolean second = service.applyPush(ORGANIZATION_ID, SECOND_DELIVERY_ID, REPOSITORY, 7, BASE,
                    OTHER_SHA, THIRD_SHA);

            assertTrue(first);
            assertTrue(second);
            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(2, pullRequest.getFixRunsUsed());
        }

        /**
         * A push delivery that arrives after a later push was recorded names a head before it that is no
         * longer the recorded one: the head, its CI verdict and the count stay as they are, no delivery is
         * recorded, and the drop is logged, so the sweep settles the head from GitHub.
         */
        @Test
        void latePush_afterALaterPushWasRecorded_leavesTheHeadAndTheCountAlone() {
            pullRequest.setHeadSha(THIRD_SHA);
            pullRequest.setFixRunsUsed(2);
            pullRequest.setCiState(AgentPullRequestCiState.GREEN);
            stubLock();

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            assertFalse(moved);
            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(2, pullRequest.getFixRunsUsed());
            assertEquals(AgentPullRequestCiState.GREEN, pullRequest.getCiState());
            verifyNoInteractions(agentPullRequestDeliveryRepository);
            verify(loggingService).info(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.PUSH_OUT_OF_ORDER), eq(pullRequest.getId()), eq(DELIVERY_ID),
                    eq(HEAD_SHA), eq(OTHER_SHA), eq(THIRD_SHA));
        }

        /**
         * GitHub may deliver two pushes in the wrong order. Push B (OTHER_SHA to THIRD_SHA) arrives before push A
         * (HEAD_SHA to OTHER_SHA), and B's head changes a workflow file. B was not pushed on top of the recorded
         * head, so it cannot move it or count, but what its files showed is kept: B's head is recorded for good
         * as changing agent configuration, and as not checked, which the push allowance refuses as
         * HEAD_NOT_CHECKED before any sweep has run. When A arrives it moves the head and counts as usual, and the
         * record of B's head stays, because no read has covered B's head yet; the next sweep reads it.
         */
        @Test
        void pushDeliveredBeforeTheEarlierPush_recordsWhatItsHeadChangedAndClosesThePushes() {
            // Arrange: the recorded head is HEAD_SHA. B's head THIRD_SHA changes a workflow, A's head OTHER_SHA
            // changes an ordinary file only (the default of stubLock).
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, THIRD_SHA))
                    .thenReturn(Optional.of(comparison("ahead", true, ".github/workflows/ci.yml")));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: push B is delivered first.
            boolean movedByB = service.applyPush(ORGANIZATION_ID, SECOND_DELIVERY_ID, REPOSITORY, 7, BASE, OTHER_SHA,
                    THIRD_SHA);

            // Assert: nothing moved or counted, but B's head is on record as changing agent configuration, with
            // its one ticket comment, and as not checked, so the agent's next push is refused.
            assertFalse(movedByB);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            assertEquals(THIRD_SHA, pullRequest.getAgentConfigHeadSha());
            assertEquals(THIRD_SHA, pullRequest.getNotCheckedHeadSha());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, THIRD_SHA));

            // Act: push A is delivered late, on top of the recorded head.
            boolean movedByA = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA,
                    OTHER_SHA);

            // Assert: A moves the head and counts once. Both records of B's head stay: the agent configuration
            // record for good, and the not-checked record until a sweep reads the head GitHub shows.
            assertTrue(movedByA);
            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(1, pullRequest.getFixRunsUsed());
            assertEquals(THIRD_SHA, pullRequest.getAgentConfigHeadSha());
            assertEquals(THIRD_SHA, pullRequest.getNotCheckedHeadSha());
        }

        /**
         * Two pushes are applied in order, then the first push is sent again under a fresh delivery ID, so
         * the delivery check cannot know it: it names the head before the first push, which is no longer the
         * recorded one, so it is dropped, the head stays on the second push and each push counted once.
         */
        @Test
        void replayedPushUnderAFreshDeliveryId_afterALaterPush_countsNothingMore() {
            String replayDeliveryId = UUID.randomUUID().toString();
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            stubSecondDelivery();
            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);
            service.applyPush(ORGANIZATION_ID, SECOND_DELIVERY_ID, REPOSITORY, 7, BASE, OTHER_SHA,
                    THIRD_SHA);

            boolean replayed = service.applyPush(ORGANIZATION_ID, replayDeliveryId, REPOSITORY, 7, BASE, HEAD_SHA,
                    OTHER_SHA);

            assertFalse(replayed);
            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(2, pullRequest.getFixRunsUsed());
            verify(agentPullRequestDeliveryRepository, never()).insertIfAbsent(eq(replayDeliveryId), anyString(),
                    any(), any(), any());
        }

        /**
         * An opened delivery names no head before the push, so it cannot show that its head follows the
         * recorded one: it moves nothing and counts nothing, and the sweep reads the head from GitHub.
         */
        @Test
        void openedDeliveryWithoutAnEarlierHead_leavesTheHeadToTheSweep() {
            stubLock();

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, null, OTHER_SHA);

            assertFalse(moved);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            verifyNoInteractions(agentPullRequestDeliveryRepository);
        }

        /**
         * The push that brings the count to the cap moves the ticket back to TODO and comments in the
         * agent's name how many pushes the pull request had, so a person takes over.
         */
        @Test
        void pushThatReachesTheCap_movesTheTicketToTodoAndComments() {
            int maxPushes = new AgentPullRequestProperties().getMaxFixRuns();
            pullRequest.setFixRunsUsed(maxPushes - 1);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            assertEquals(maxPushes, pullRequest.getFixRunsUsed());
            verify(agentRunTicketReporter).move(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_FIX_RUNS_USED, 7, maxPushes));
            verify(loggingService, never()).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.FIX_CAP_EXCEEDED), eq(pullRequest.getId()), eq(7),
                    eq(maxPushes), eq(maxPushes), eq(TICKET_ID));
        }

        /**
         * The push that brings the count to the cap tells the agent's owner, through the ticket reporter, the same
         * sentence the ticket comment carries, with the phase BACK_TO_TODO, because the owner takes the ticket over.
         */
        @Test
        @DisplayName("The push that uses the last fix run tells the agent's owner the pushes are used")
        void pushThatReachesTheCap_tellsTheOwnerThePushesAreUsed() {
            // Arrange
            // The pull request is one push short of the cap.
            int maxPushes = new AgentPullRequestProperties().getMaxFixRuns();
            pullRequest.setFixRunsUsed(maxPushes - 1);
            // GitHub delivers the push as a new delivery, and the run that opened the pull request still exists.
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: the push that reaches the cap is applied.
            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            // Assert: the owner is told, in the ticket comment's words, that the pushes are used.
            verify(agentRunTicketReporter).notifyOwner(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    AgentWorkPhase.BACK_TO_TODO, String.format(AgentPullRequestConstant.COMMENT_FIX_RUNS_USED, 7,
                            maxPushes));
        }

        /**
         * A push after the cap was reached still counts, but the ticket was moved back on the push that
         * reached it, so it is not moved or commented on again.
         */
        @Test
        void pushAfterTheCap_countsWithoutMovingTheTicketAgain() {
            int maxPushes = new AgentPullRequestProperties().getMaxFixRuns();
            pullRequest.setFixRunsUsed(maxPushes);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            assertEquals(maxPushes + 1, pullRequest.getFixRunsUsed());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A push past the cap logs a warning with the pull request, its number, the pushes counted, the cap
         * and the ticket, so a person sees a pull request that keeps getting pushes after its cap.
         */
        @Test
        void pushPastTheCap_logsAWarning() {
            int maxPushes = new AgentPullRequestProperties().getMaxFixRuns();
            pullRequest.setFixRunsUsed(maxPushes);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.FIX_CAP_EXCEEDED), eq(pullRequest.getId()), eq(7),
                    eq(maxPushes + 1), eq(maxPushes), eq(TICKET_ID));
        }

        /**
         * A pushed head is checked on its own: the files of exactly that head against the pull request's base
         * branch are read before it counts, not the pull request's file list, which may already belong to a
         * later head. A head that changes agent configuration is recorded, commented on once and gets the
         * failing check run.
         */
        @Test
        void pushedHeadChangingAgentConfiguration_isReadForThatHeadAndRecorded() {
            // Arrange: the pushed head OTHER_SHA changes a settings file of Claude Code next to code
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, OTHER_SHA))
                    .thenReturn(Optional.of(comparison("ahead", true, "src/App.java", ".claude/settings.json")));
            when(githubApprovalsClient.isConfigured()).thenReturn(true);
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act
            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA,
                    OTHER_SHA);

            // Assert: the head moved, and the record, the comment and the check name that head
            assertTrue(moved);
            assertEquals(OTHER_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubClient, never()).listPullRequestFiles(anyString(), anyInt());
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, OTHER_SHA,
                    pullRequest.getId().toString());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, OTHER_SHA));
        }

        /**
         * A pushed head whose files cannot be read, as when GitHub is down, does not move and does not count,
         * so a head never counts without its check. The delivery is still handled without an error, so the
         * webhook answers 2xx and the listeners after this one run. The pushed head is recorded as not
         * checked, which refuses the agent's pushes until a sweep reads it, and the failure is logged as an
         * error with the pull request and the repository.
         */
        @Test
        void pushedHeadWhoseFilesCannotBeRead_isRecordedAsNotCheckedAndDoesNotMove() {
            // Arrange: the pull request is the agent's, and GitHub fails the read of the pushed head's files.
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            IllegalStateException failure = new IllegalStateException("GitHub did not answer");
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, OTHER_SHA)).thenThrow(failure);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act: no exception reaches the caller, which is what lets the webhook answer 2xx.
            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            // Assert: the head stays and nothing counts, but the pushed head is on record as not checked.
            assertFalse(moved);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            assertEquals(OTHER_SHA, pullRequest.getNotCheckedHeadSha());
            // The error names the pull request, its number, the repository and the head, and carries the cause.
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.HEAD_NOT_CHECKED), eq(failure), eq(pullRequest.getId()),
                    eq(7), eq(REPOSITORY), eq(OTHER_SHA));
            // The delivery is not stored, so the sweep's later move of this head is the one that counts.
            verifyNoInteractions(agentPullRequestDeliveryRepository);
        }

        /**
         * The pushed head was read, but the move's own transaction fails, here on the database while the
         * delivery is stored. The move rolls back whole, so nothing moved or counted, and the pushed head is
         * recorded as not checked in a transaction of its own, which keeps the agent's pushes refused until a
         * sweep moves it. The failure is logged as an error and not thrown, so the listener returns normally and
         * the listener that records who pushed still runs for the same delivery.
         */
        @Test
        void pushedHeadWhoseMoveFails_isRecordedAsNotCheckedAndHandledWithoutAnError() {
            // Arrange: the pushed head reads as clean, then storing the delivery, the first write of the move,
            // fails. It fails before the pull request changes, since these mocks roll nothing back as a database
            // would.
            stubLock();
            IllegalStateException failure = new IllegalStateException("database connection lost");
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, GithubConstant.EVENT_PULL_REQUEST,
                    AT, ORGANIZATION_ID, pullRequest.getId())).thenThrow(failure);

            // Act: no exception reaches the caller, which is what lets the next listener of the delivery run.
            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            // Assert: the head stays and nothing counts, but the pushed head is on record as not checked.
            assertFalse(moved);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            assertEquals(OTHER_SHA, pullRequest.getNotCheckedHeadSha());
            // The error names the pull request, its number, the repository and the head, and carries the cause.
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.HEAD_NOT_CHECKED), eq(failure), eq(pullRequest.getId()),
                    eq(7), eq(REPOSITORY), eq(OTHER_SHA));
        }

        /**
         * The move fails, and so does writing the record of the head as not checked. That second failure is
         * thrown, so the webhook answers 500 and GitHub shows the delivery as failed for a person to redeliver:
         * left unthrown, nothing would refuse the agent's pushes and nobody would see it. The first failure is
         * not lost, because it was logged as an error before the record was tried.
         */
        @Test
        void pushedHeadWhoseMoveAndRecordFail_throwsTheRecordFailure() {
            // Arrange: the pull request is the agent's and its head reads as clean. The move locks the row and
            // then fails to store the delivery; the record's lock of the row fails after it.
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, OTHER_SHA))
                    .thenReturn(Optional.of(comparison("ahead", true, "src/App.java")));
            IllegalStateException moveFailure = new IllegalStateException("database connection lost");
            IllegalStateException recordFailure = new IllegalStateException("database still unreachable");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId()))
                    .thenReturn(Optional.of(pullRequest))
                    .thenThrow(recordFailure);
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, GithubConstant.EVENT_PULL_REQUEST,
                    AT, ORGANIZATION_ID, pullRequest.getId())).thenThrow(moveFailure);

            // Act and assert: the record's own failure reaches the caller.
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA));
            assertEquals(recordFailure, thrown);
            // The move's failure was logged as an error with its cause before the record was tried.
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.HEAD_NOT_CHECKED), eq(moveFailure), eq(pullRequest.getId()),
                    eq(7), eq(REPOSITORY), eq(OTHER_SHA));
            assertNull(pullRequest.getNotCheckedHeadSha());
        }

        /**
         * GitHub cannot compare the pushed head with the base branch, so the head's files are unknown: they
         * count as changing agent configuration, as a file list cut off at GitHub's limit does.
         */
        @Test
        void comparisonGithubCannotMake_countsAsChangingAgentConfiguration() {
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, OTHER_SHA)).thenReturn(Optional.empty());

            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);

            assertEquals(OTHER_SHA, pullRequest.getAgentConfigHeadSha());
        }

        /**
         * GitHub may be read only for the organization the integration is set up for. A push elsewhere
         * cannot be checked, so it moves nothing and nothing is read.
         */
        @Test
        void githubNotSetUpForTheOrganization_movesNothing() {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(false);

            assertFalse(service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA));

            verify(githubApprovalsClient, never()).compareCommits(anyString(), anyString(), anyString());
            verifyNoInteractions(agentPullRequestDeliveryRepository);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
        }

        /**
         * Head moves with no push allowance since the move before them came past the session's push check.
         * Skills refuses no push for that, so both moves apply and count; each warns, the first head is
         * recorded and commented on once, and the failing push check goes on that head and on the later one.
         */
        @Test
        void pushesWithoutAnAllowance_areRecordedOnceAndCheckedOnEveryHead() {
            // Arrange: the session never asked before pushing
            pullRequest.setPushAllowedAt(null);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            stubSecondDelivery();
            when(githubApprovalsClient.isConfigured()).thenReturn(true);
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: two pushes in order
            boolean first = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA,
                    OTHER_SHA);
            boolean second = service.applyPush(ORGANIZATION_ID, SECOND_DELIVERY_ID, REPOSITORY, 7, BASE,
                    OTHER_SHA, THIRD_SHA);

            // Assert: both moved and counted, and the record keeps the first unchecked head
            assertTrue(first);
            assertTrue(second);
            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(2, pullRequest.getFixRunsUsed());
            assertEquals(OTHER_SHA, pullRequest.getUncheckedPushHeadSha());
            verify(loggingService, times(2)).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.UNCHECKED_PUSH), eq(pullRequest.getId()), eq(7), any(),
                    any(), any());
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_UNCHECKED_PUSH, 7, OTHER_SHA));
            verify(githubApprovalsClient).createPushCheckRun(REPOSITORY, OTHER_SHA, pullRequest.getId().toString());
            verify(githubApprovalsClient).createPushCheckRun(REPOSITORY, THIRD_SHA, pullRequest.getId().toString());
        }

        /**
         * One allowance covers one head move: a push asked for after the head last moved counts as checked,
         * and the next move, with no new allowance, finds it used up and is recorded as unchecked.
         */
        @Test
        void oneAllowance_coversOneMoveOnly() {
            // Arrange: the head last moved ten minutes before AT, and the session asked five minutes before AT
            pullRequest.setPushAllowedAt(AT.minusSeconds(300));
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);
            stubSecondDelivery();

            // Act: the first push uses the allowance, the second has none left
            service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, BASE, HEAD_SHA, OTHER_SHA);
            service.applyPush(ORGANIZATION_ID, SECOND_DELIVERY_ID, REPOSITORY, 7, BASE, OTHER_SHA, THIRD_SHA);

            // Assert: only the second head is unchecked
            assertEquals(THIRD_SHA, pullRequest.getUncheckedPushHeadSha());
            verify(loggingService, times(1)).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.UNCHECKED_PUSH), eq(pullRequest.getId()), eq(7),
                    any(), any(), any());
            verify(loggingService).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.UNCHECKED_PUSH), eq(pullRequest.getId()), eq(7),
                    eq(THIRD_SHA), eq(AT), eq(AT.minusSeconds(300)));
        }

        private void stubDelivery(String event, int inserted) {
            stubLock();
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, event, AT, ORGANIZATION_ID,
                    pullRequest.getId())).thenReturn(inserted);
        }

        /**
         * The second push delivery, under its own delivery ID, is new to Skills.
         */
        private void stubSecondDelivery() {
            when(agentPullRequestDeliveryRepository.insertIfAbsent(SECOND_DELIVERY_ID,
                    GithubConstant.EVENT_PULL_REQUEST, AT, ORGANIZATION_ID, pullRequest.getId())).thenReturn(1);
        }

        /**
         * The pull request number resolves to the agent pull request, and its row is locked open.
         */
        private void stubLock() {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            // Every pushed head changes an ordinary file only, unless a test stubs its own head's files.
            lenient().when(githubApprovalsClient.compareCommits(eq(REPOSITORY), eq(BASE), anyString()))
                    .thenReturn(Optional.of(comparison("ahead", true, "src/App.java")));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
        }
    }

    @Nested
    @DisplayName("Closing an agent's pull request that GitHub reports merged or closed")
    class ClosePullRequest {

        /**
         * A merge into the default branch, while the agent is still assigned, moves the ticket to DONE in the
         * agent's name and shows the ticket as DONE on the agent's card.
         */
        @Test
        @DisplayName("A merge into the default branch moves the ticket to DONE in the agent's name, from TODO, "
                + "IN_PROGRESS or IN_REVIEW, while the agent is assigned")
        void mergedIntoTheDefaultBranch_movesTheTicketToDone() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            // The agent is still assigned to the ticket.
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(true);

            // Act: the pull request merges into the default branch.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, BASE);

            // Assert: the ticket moves to DONE in the agent's name, and the agent's card shows it as DONE.
            verify(agentRunTicketReporter).move(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentPullRequestConstant.STATUSES_DONE_ON_MERGE, AgentTicketStage.DONE);
            verify(agentRunTicketReporter).reportPhase(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, AgentWorkPhase.DONE);
        }

        @Test
        @DisplayName("A merge into the default branch asks the ticket app to mark the pull request's shares MERGED")
        void mergedIntoTheDefaultBranch_marksTheSharesMerged() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            // The agent is still assigned to the ticket.
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(true);

            // Act: the pull request merges into the default branch.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, BASE);

            // Assert: the shares of this pull request are marked MERGED.
            verify(applicationEventPublisher).publishEvent(new AgentPullRequestMergedEvent(ORGANIZATION_ID,
                    REPOSITORY, 7));
        }

        @Test
        @DisplayName("A merge is recorded on the pull request and reported on the ticket in the agent's name")
        void merged_isRecordedAndCommentedOnTheTicket() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            // The agent is still assigned to the ticket.
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(true);

            // Act: the pull request merges into the default branch.
            boolean closedNow = service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, BASE);

            // Assert: the pull request ended now as MERGED, and the ticket carries the merge comment.
            assertTrue(closedNow);
            assertEquals(AgentPullRequestState.MERGED, pullRequest.getState());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGED, 7));
        }

        @Test
        @DisplayName("A merge cancels no run of the ticket; only a close without a merge does")
        void merged_cancelsNoRun() {
            // Arrange: GitHub delivers the end of the agent's pull request for the first time.
            aFirstDeliveryForTheAgentsPullRequest();

            // Act: the pull request merges into the default branch.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, BASE);

            // Assert: no queued or running run of the ticket is cancelled.
            verify(agentRunService, never()).cancelOpenRuns(any(UUID.class), any(UUID.class), anyString());
        }

        @Test
        @DisplayName("A merge whose opening run is gone leaves the ticket alone, since moves and comments are in the "
                + "agent's name, but still marks the shares MERGED")
        void mergedWithTheOpeningRunGone_marksTheSharesWithoutTouchingTheTicket() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time.
            aFirstDeliveryForTheAgentsPullRequest();
            // The run that opened the pull request is gone, so no agent is known to act in.
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.empty());

            // Act: the pull request merges into the default branch.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, BASE);

            // Assert: the ticket is neither moved nor commented and no assignment is read, but the shares are marked.
            verifyNoInteractions(agentRunTicketReporter, agentTicketReader);
            verify(applicationEventPublisher).publishEvent(new AgentPullRequestMergedEvent(ORGANIZATION_ID,
                    REPOSITORY, 7));
        }

        @Test
        @DisplayName("A merge into another branch than the default one, such as the branch of another pull request, "
                + "leaves the ticket's status and the shares as they are")
        void mergedIntoAnotherBranch_leavesTheTicketAndTheShares() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: the pull request merges into a stacked branch, while the default branch is another one.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, "feat/stacked-base", BASE);

            // Assert: the ticket is not moved, its assignment is not even read, and no share is marked MERGED.
            verify(agentRunTicketReporter, never()).move(any(UUID.class), any(UUID.class), any(UUID.class),
                    any(), any(AgentTicketStage.class));
            verifyNoInteractions(agentTicketReader);
            verify(applicationEventPublisher, never()).publishEvent(any(AgentPullRequestMergedEvent.class));
        }

        @Test
        @DisplayName("A merge into another branch than the default one is still recorded on the pull request and "
                + "reported on the ticket in the agent's name")
        void mergedIntoAnotherBranch_isStillRecordedAndCommented() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: the pull request merges into a stacked branch, while the default branch is another one.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, "feat/stacked-base", BASE);

            // Assert: the pull request is recorded MERGED, and the ticket carries the merge comment.
            assertEquals(AgentPullRequestState.MERGED, pullRequest.getState());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGED, 7));
        }

        @Test
        @DisplayName("A delivery that names no default branch cannot prove the merge reached it, so the ticket and "
                + "the shares are left as they are")
        void mergedWithoutAKnownDefaultBranch_leavesTheTicketAndTheShares() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: the pull request merges, and the delivery leaves the repository's default branch out.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, null);

            // Assert: the ticket is not moved and no share is marked MERGED.
            verify(agentRunTicketReporter, never()).move(any(UUID.class), any(UUID.class), any(UUID.class),
                    any(), any(AgentTicketStage.class));
            verify(applicationEventPublisher, never()).publishEvent(any(AgentPullRequestMergedEvent.class));
        }

        /**
         * A merge after a person unassigned the agent moves no ticket and reports no phase, since the ticket is no
         * longer the agent's work.
         */
        @Test
        @DisplayName("A person who unassigned the agent and took the ticket over keeps the status they set when the "
                + "pull request merges")
        void mergedAfterTheAgentWasUnassigned_leavesTheTicketsStatus() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            // A person unassigned the agent from the ticket.
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(false);

            // Act: the pull request merges into the default branch.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, BASE);

            // Assert: the ticket is not moved, and the agent's card shows no phase for it.
            verify(agentRunTicketReporter, never()).move(any(UUID.class), any(UUID.class), any(UUID.class),
                    any(), any(AgentTicketStage.class));
            verify(agentRunTicketReporter, never()).reportPhase(any(UUID.class), any(UUID.class), any(UUID.class),
                    any(AgentWorkPhase.class));
        }

        @Test
        @DisplayName("The shares of a merged pull request are marked MERGED also after the agent was unassigned, "
                + "since they are a person's as much as the agent's")
        void mergedAfterTheAgentWasUnassigned_stillMarksTheSharesMerged() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            // A person unassigned the agent from the ticket.
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(false);

            // Act: the pull request merges into the default branch.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, BASE);

            // Assert: the shares of this pull request are marked MERGED.
            verify(applicationEventPublisher).publishEvent(new AgentPullRequestMergedEvent(ORGANIZATION_ID,
                    REPOSITORY, 7));
        }

        @Test
        @DisplayName("A close without a merge moves the ticket back to TODO in the agent's name")
        void closedWithoutAMerge_movesTheTicketBackToTodo() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: the pull request closes without a merge.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, false, BASE, BASE);

            // Assert: the ticket goes back from IN_PROGRESS or IN_REVIEW to TODO.
            verify(agentRunTicketReporter).move(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
        }

        /**
         * A close without a merge tells the agent's owner, through the ticket reporter, the sentence that the pull
         * request was closed, with the phase BACK_TO_TODO, because the owner picks the ticket up again.
         */
        @Test
        @DisplayName("A close without a merge tells the agent's owner that the pull request was closed")
        void closedWithoutAMerge_tellsTheOwner() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: the pull request closes without a merge.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, false, BASE, BASE);

            // Assert: the owner is told in the agent's name.
            verify(agentRunTicketReporter).notifyOwner(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    AgentWorkPhase.BACK_TO_TODO, String.format(AgentPullRequestConstant.COMMENT_CLOSED, 7));
        }

        /**
         * A merge tells nobody directly: the owner has nothing to take over.
         */
        @Test
        @DisplayName("A merge into the default branch does not tell the owner")
        void mergedIntoTheDefaultBranch_doesNotTellTheOwner() {
            // Arrange
            // GitHub delivers the end of the agent's pull request for the first time, and its opening run is there.
            aFirstDeliveryForTheAgentsPullRequest();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(true);

            // Act: the pull request merges into the default branch.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, true, BASE, BASE);

            // Assert: nobody is told.
            verify(agentRunTicketReporter, never()).notifyOwner(any(UUID.class), any(UUID.class), any(UUID.class),
                    any(AgentWorkPhase.class), anyString());
        }

        @Test
        @DisplayName("A close without a merge marks no share MERGED")
        void closedWithoutAMerge_marksNoShare() {
            // Arrange: GitHub delivers the end of the agent's pull request for the first time.
            aFirstDeliveryForTheAgentsPullRequest();

            // Act: the pull request closes without a merge.
            service.closePullRequest(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, false, BASE, BASE);

            // Assert: no share is marked MERGED.
            verify(applicationEventPublisher, never()).publishEvent(any(AgentPullRequestMergedEvent.class));
        }

        /**
         * The delivery names the agent's open pull request, which the end step finds and locks, and GitHub sends
         * it for the first time.
         */
        private void aFirstDeliveryForTheAgentsPullRequest() {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, GithubConstant.EVENT_PULL_REQUEST, AT,
                    ORGANIZATION_ID, pullRequest.getId())).thenReturn(1);
        }
    }

    @Nested
    class ApplyWorkflowRun {

        /**
         * A head whose only workflow run passed is GREEN: the ticket moves to IN_REVIEW, the agent's card shows
         * it as IN_REVIEW, and the agent comments that the pull request is ready for review.
         */
        @Test
        void greenHead_movesTheTicketToReviewAndComments() {
            stubFinishedHead("success", 1);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(AgentPullRequestCiState.GREEN, pullRequest.getCiState());
            verify(agentRunTicketReporter).move(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentPullRequestConstant.STATUSES_LEFT_FOR_REVIEW, AgentTicketStage.IN_REVIEW);
            verify(agentRunTicketReporter).reportPhase(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentWorkPhase.IN_REVIEW);
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_CI_GREEN, 7));
        }

        /**
         * A head whose workflow run failed is recorded as RED and nothing more: the agent's session fixes
         * the checks itself, so the ticket keeps its status, nobody is asked to review it and no run is
         * queued.
         */
        @Test
        void redHead_isOnlyRecorded() {
            stubFinishedHead("failure", 1);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(AgentPullRequestCiState.RED, pullRequest.getCiState());
            verifyNoInteractions(agentRunTicketReporter);
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        /**
         * A workflow run delivery that GitHub sends again finds its delivery row, so the head keeps waiting
         * and the ticket is not moved or commented on twice.
         */
        @Test
        void redelivery_changesNothing() {
            stubFinishedHead("success", 0);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A fork that pushed the agent's head commit runs its own workflows on it. Their failure says
         * nothing about the agent's pull request, so the head keeps waiting for its own runs.
         */
        @Test
        void forkRunFailedOnTheSameHead_keepsWaiting() {
            // Arrange: a fork pushed the agent's head commit, and its own pull request's run failed
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findIdsByHead(ORGANIZATION_ID, REPOSITORY, HEAD_SHA,
                    AgentPullRequestState.OPEN)).thenReturn(List.of(pullRequest.getId()));
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            when(githubClient.listWorkflowRuns(REPOSITORY, HEAD_SHA)).thenReturn(List.of(
                    workflowRun(HEAD_SHA, "completed", "failure", "outsider/loop-it", HEAD_BRANCH)));

            // Act
            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            // Assert
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * While a run is open on the ticket, a finished workflow run leaves the head PENDING without reading the
         * workflow runs or queuing a run, because the run's agent may still push to the branch; the sweeper
         * judges the head once the run has ended.
         */
        @Test
        void runOpenOnTheTicket_defersTheVerdict() {
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findIdsByHead(ORGANIZATION_ID, REPOSITORY, HEAD_SHA,
                    AgentPullRequestState.OPEN)).thenReturn(List.of(pullRequest.getId()));
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            verify(githubClient, never()).listWorkflowRuns(anyString(), anyString());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
        }

        /**
         * A PENDING head whose only workflow run finished with the given conclusion, and no run open on
         * the ticket; the delivery is recorded as first or as a redelivery.
         */
        private void stubFinishedHead(String conclusion, int inserted) {
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findIdsByHead(ORGANIZATION_ID, REPOSITORY, HEAD_SHA,
                    AgentPullRequestState.OPEN)).thenReturn(List.of(pullRequest.getId()));
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            when(githubClient.listWorkflowRuns(REPOSITORY, HEAD_SHA))
                    .thenReturn(List.of(workflowRun(HEAD_SHA, "completed", conclusion)));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, GithubConstant.EVENT_WORKFLOW_RUN, AT,
                    ORGANIZATION_ID, pullRequest.getId())).thenReturn(inserted);
            // Only a first delivery reaches the agent lookup that the verdict is written in the name of.
            if (inserted == 1) {
                when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            }
        }
    }

    @Nested
    @DisplayName("Reconciling an agent's pull request with what GitHub shows")
    class Reconcile {

        @Test
        @DisplayName("A merge into the default branch that only the sweep finds on GitHub moves the ticket to DONE, "
                + "as the webhook would have")
        void mergedOnGithubIntoTheDefaultBranch_movesTheTicketToDone() {
            // Arrange
            // GitHub shows the pull request merged into BASE, which is the repository's default branch.
            aPullRequestMergedOnGithubWhoseDefaultBranchIs(BASE);
            // The agent is still assigned to the ticket.
            when(agentTicketReader.isAgentAssigned(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID)).thenReturn(true);

            // Act: the sweep reconciles the pull request.
            service.reconcile(pullRequest.getId());

            // Assert: the ticket moves to DONE in the agent's name.
            verify(agentRunTicketReporter).move(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentPullRequestConstant.STATUSES_DONE_ON_MERGE, AgentTicketStage.DONE);
        }

        @Test
        @DisplayName("A merge into the default branch that only the sweep finds on GitHub marks the pull request's "
                + "shares MERGED")
        void mergedOnGithubIntoTheDefaultBranch_marksTheSharesMerged() {
            // Arrange: GitHub shows the pull request merged into BASE, which is the repository's default branch.
            aPullRequestMergedOnGithubWhoseDefaultBranchIs(BASE);

            // Act: the sweep reconciles the pull request.
            service.reconcile(pullRequest.getId());

            // Assert: the shares of this pull request are marked MERGED.
            verify(applicationEventPublisher).publishEvent(new AgentPullRequestMergedEvent(ORGANIZATION_ID,
                    REPOSITORY, 7));
        }

        @Test
        @DisplayName("A merge into another branch that the sweep finds on GitHub is recorded, but leaves the ticket "
                + "and the shares as they are")
        void mergedOnGithubIntoAnotherBranch_recordsTheMergeOnly() {
            // Arrange: GitHub shows the pull request merged into BASE, and the repository's default branch is another.
            aPullRequestMergedOnGithubWhoseDefaultBranchIs("develop");

            // Act: the sweep reconciles the pull request.
            service.reconcile(pullRequest.getId());

            // Assert: the pull request is recorded MERGED, the ticket is not moved and no share is marked MERGED.
            assertEquals(AgentPullRequestState.MERGED, pullRequest.getState());
            verify(agentRunTicketReporter, never()).move(any(UUID.class), any(UUID.class), any(UUID.class),
                    any(), any(AgentTicketStage.class));
            verify(applicationEventPublisher, never()).publishEvent(any(AgentPullRequestMergedEvent.class));
        }

        /**
         * GitHub answers mergeable null while it still computes it after a push: the sweep posts no check
         * run, writes no comment and records no head, so the next sweep reads the pull request again.
         */
        @Test
        void mergeableNotYetKnown_waitsForTheNextSweep() {
            stubOnGithub(HEAD_SHA, null);
            filesOnGithub(HEAD_SHA, true, "src/App.java");

            service.reconcile(pullRequest.getId());

            // The approvals App only read the head's files; it posted no check run.
            verify(githubApprovalsClient).compareCommits(REPOSITORY, BASE, HEAD_SHA);
            verifyNoMoreInteractions(githubApprovalsClient);
            verifyNoInteractions(agentRunTicketReporter);
            assertNull(pullRequest.getConflictHeadSha());
        }

        /**
         * A head with merge conflicts gets one failing check run and one ticket comment in the agent's
         * name; the next sweep reads the same conflict on the same head and reports nothing again.
         */
        @Test
        void conflictOnTheHead_isReportedOncePerHead() {
            stubOnGithub(HEAD_SHA, false);
            filesOnGithub(HEAD_SHA, true, "src/App.java");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());
            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getConflictHeadSha());
            verify(githubApprovalsClient, times(1)).createConflictCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, 7, HEAD_SHA));
        }

        /**
         * A head that was reported moves to a new head that still conflicts: the sweep records the push
         * and reports the new head again, with its own check run and comment.
         */
        @Test
        void newHeadStillInConflict_isReportedAgain() {
            pullRequest.setConflictHeadSha(HEAD_SHA);
            stubOnGithub(OTHER_SHA, false);
            directionOnGithub("ahead");
            filesOnGithub(OTHER_SHA, true, "src/App.java");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());

            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(OTHER_SHA, pullRequest.getConflictHeadSha());
            verify(githubApprovalsClient).createConflictCheckRun(REPOSITORY, OTHER_SHA, pullRequest.getId().toString());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, 7, OTHER_SHA));
        }

        /**
         * Without the approvals App oba can post no check run, so the ticket comment alone reports the
         * conflict, and the head is still recorded so the next sweep does not report it again.
         */
        @Test
        void approvalsAppNotConfigured_commentsWithoutACheckRun() {
            stubOnGithub(HEAD_SHA, false);
            filesOnGithub(HEAD_SHA, true, "src/App.java");
            stubConflictReport(false);

            service.reconcile(pullRequest.getId());

            verify(githubApprovalsClient, never()).createConflictCheckRun(anyString(), anyString(), anyString());
            assertEquals(HEAD_SHA, pullRequest.getConflictHeadSha());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, 7, HEAD_SHA));
        }

        /**
         * A check run post without a definite answer is thrown to the sweep, which logs it, but only after
         * the head was recorded and the ticket commented, so the person still learns of the conflict and
         * the next sweep does not repeat the failing post.
         */
        @Test
        void checkRunPostFails_isThrownAfterTheTicketComment() {
            stubOnGithub(HEAD_SHA, false);
            filesOnGithub(HEAD_SHA, true, "src/App.java");
            stubConflictReport(true);
            when(githubApprovalsClient.createConflictCheckRun(REPOSITORY, HEAD_SHA, pullRequest.getId().toString()))
                    .thenThrow(new GithubOutcomeUnknownException());

            assertThrows(GithubOutcomeUnknownException.class, () -> service.reconcile(pullRequest.getId()));

            assertEquals(HEAD_SHA, pullRequest.getConflictHeadSha());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_MERGE_CONFLICT, 7, HEAD_SHA));
        }

        /**
         * The head recorded when the run finished went through no move, so the sweep reads its files: a head
         * that changes agent configuration next to other files gets one failing check run, one ticket comment
         * in the agent's name and a warning naming the matching paths. The record holds, so the next sweep
         * reads nothing more for it and reports nothing again.
         */
        @Test
        void headChangingAgentConfiguration_isReportedOncePerHead() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(HEAD_SHA, true, "src/App.java", ".claude/settings.json");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());
            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient, times(1)).createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, HEAD_SHA));
            verify(loggingService, times(1)).warn(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.AGENT_CONFIGURATION_FOUND), eq(pullRequest.getId()), eq(7),
                    eq(HEAD_SHA), eq(true), eq(List.of(".claude/settings.json")));
        }

        /**
         * Once a head changed agent configuration, the record stays: the sweep moves to a later head that
         * changes none, the record still names the first head, so the agent's pushes stay refused, and the
         * failing check goes on the later head too, so the person who approves sees it there. The ticket is
         * not commented on again.
         */
        @Test
        void laterCleanHead_keepsTheRecordAndGetsTheCheckToo() {
            // Arrange: HEAD_SHA was found changing agent configuration; GitHub now shows the newer OTHER_SHA,
            // which changes an ordinary file only
            pullRequest.setAgentConfigHeadSha(HEAD_SHA);
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            filesOnGithub(OTHER_SHA, true, "src/App.java");
            when(githubApprovalsClient.isConfigured()).thenReturn(true);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act
            service.reconcile(pullRequest.getId());

            // Assert: the head moved, the record did not, and the check names the new head
            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, OTHER_SHA,
                    pullRequest.getId().toString());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * A later head that changes agent configuration again keeps the record on the first head and gets the
         * failing check; the ticket was commented on for the first head and is not commented on again.
         */
        @Test
        void laterHeadStillChangingAgentConfiguration_keepsTheFirstRecordAndCommentsOnce() {
            pullRequest.setAgentConfigHeadSha(HEAD_SHA);
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            filesOnGithub(OTHER_SHA, true, "AGENTS.md");
            when(githubApprovalsClient.isConfigured()).thenReturn(true);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, OTHER_SHA,
                    pullRequest.getId().toString());
            verifyNoInteractions(agentRunTicketReporter);
        }

        /**
         * GitHub stops listing the files of a comparison at 300. A list cut off there may hide agent
         * configuration, so the head is recorded and reported as changing it although no listed path does.
         */
        @Test
        void fileListCutOff_countsAsChangingAgentConfiguration() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(HEAD_SHA, false, "src/App.java");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
        }

        /**
         * A push moved the head while the files were read: the files belong to a head that is no longer
         * recorded, so nothing is recorded or reported, and the next sweep reads the new head.
         */
        @Test
        void headMovedWhileTheFilesWereRead_recordsNothing() {
            stubOnGithub(HEAD_SHA, true);
            // While the files are read, a webhook records a newer push
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, HEAD_SHA))
                    .thenAnswer((InvocationOnMock invocation) -> {
                        pullRequest.setHeadSha(OTHER_SHA);
                        return Optional.of(comparison("ahead", true, ".skills/agent.yaml"));
                    });
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            service.reconcile(pullRequest.getId());

            assertNull(pullRequest.getAgentConfigHeadSha());
            // The approvals App only read the head's files; it posted no check run.
            verify(githubApprovalsClient).compareCommits(REPOSITORY, BASE, HEAD_SHA);
            verifyNoMoreInteractions(githubApprovalsClient);
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        @DisplayName("A row Skills no longer has is not read on GitHub")
        void rowGone_readsNothingOnGithub() {
            // Arrange: the row was deleted before the pass read it.
            UUID goneId = UUID.randomUUID();
            when(agentPullRequestRepository.findById(goneId)).thenReturn(Optional.empty());

            // Act: the pass reconciles the missing row.
            service.reconcile(goneId);

            // Assert: GitHub is not asked.
            verifyNoInteractions(githubClient, githubApprovalsClient);
        }

        @Test
        @DisplayName("A pull request no longer open in Skills is not read on GitHub")
        void pullRequestNoLongerOpen_readsNothingOnGithub() {
            // Arrange: a delivery closed the pull request before the pass read it.
            pullRequest.setState(AgentPullRequestState.CLOSED);
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act: the pass reconciles the pull request.
            service.reconcile(pullRequest.getId());

            // Assert: GitHub is not asked.
            verifyNoInteractions(githubClient, githubApprovalsClient);
        }

        @Test
        @DisplayName("A pull request of an organization without the GitHub integration is not read on GitHub")
        void integrationNotEnabled_readsNothingOnGithub() {
            // Arrange: the integration is not set up for the pull request's organization.
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(false);

            // Act: the pass reconciles the pull request.
            service.reconcile(pullRequest.getId());

            // Assert: the pull request is not read.
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
        }

        /**
         * Without the approvals App oba can post no check run, so the record and the ticket comment are the
         * whole report, and the missing App is logged.
         */
        @Test
        void agentConfigurationWithoutApprovalsApp_recordsAndCommentsWithoutACheckRun() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(HEAD_SHA, true, ".mcp.json");
            stubConflictReport(false);

            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient, never()).createAgentConfigurationCheckRun(anyString(), anyString(),
                    anyString());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, HEAD_SHA));
            verify(loggingService).info(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.AGENT_CONFIGURATION_CHECK_RUN_NOT_CONFIGURED),
                    eq(pullRequest.getId()), eq(HEAD_SHA));
        }

        /**
         * When the run that opened the pull request is gone there is no agent to comment in the name of, but
         * the head is still recorded, because the refusal of the agent's pushes rests on the record.
         */
        @Test
        void agentConfigurationWithTheRunGone_isRecordedWithoutAComment() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(HEAD_SHA, true, ".github/workflows/ci.yml");
            when(githubApprovalsClient.isConfigured()).thenReturn(true);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.empty());

            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verifyNoInteractions(agentRunTicketReporter);
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
        }

        /**
         * A check run post without a definite answer is thrown to the sweep, which logs it, but only after
         * the head was recorded and the ticket commented; the next sweep finds the head recorded and does
         * not repeat the failing post.
         */
        @Test
        void agentConfigurationCheckRunPostFails_isThrownAfterTheRecordAndNotRetried() {
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(HEAD_SHA, true, "docs/CLAUDE.md");
            stubConflictReport(true);
            when(githubApprovalsClient.createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString())).thenThrow(new GithubOutcomeUnknownException());

            assertThrows(GithubOutcomeUnknownException.class, () -> service.reconcile(pullRequest.getId()));
            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient, times(1)).createAgentConfigurationCheckRun(REPOSITORY, HEAD_SHA,
                    pullRequest.getId().toString());
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_AGENT_CONFIGURATION, 7, HEAD_SHA));
        }

        /**
         * GitHub shows another head than the recorded one, because its push delivery never came or was
         * dropped as out of order: the sweep settles that head without a delivery ID, so it records no
         * delivery, and counts it as one push; a second sweep reads the same head and counts nothing more.
         */
        @Test
        void headMovedOnGithub_isSettledWithoutADeliveryAndCountedOnce() {
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            filesOnGithub(OTHER_SHA, true, "src/App.java");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            service.reconcile(pullRequest.getId());
            service.reconcile(pullRequest.getId());

            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(1, pullRequest.getFixRunsUsed());
            verifyNoInteractions(agentPullRequestDeliveryRepository);
        }

        /**
         * A head the sweep moved to without a push allowance since the move before it is recorded as unchecked
         * and gets the failing push check, as a pushed head does.
         */
        @Test
        void headMovedOnGithubWithoutAnAllowance_isRecordedAsUnchecked() {
            // Arrange: the last allowance came before the head was last moved, ten minutes before AT
            pullRequest.setPushAllowedAt(AT.minusSeconds(900));
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            filesOnGithub(OTHER_SHA, true, "src/App.java");
            stubConflictReport(true);

            service.reconcile(pullRequest.getId());

            assertEquals(OTHER_SHA, pullRequest.getUncheckedPushHeadSha());
            verify(githubApprovalsClient).createPushCheckRun(REPOSITORY, OTHER_SHA, pullRequest.getId().toString());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_UNCHECKED_PUSH, 7, OTHER_SHA));
        }

        /**
         * The guards run before CI is judged. When the CI read of a moved head fails, that head is already
         * recorded as changing agent configuration and as pushed without an allowance, and both failing check
         * runs are already posted on it; the conflict report, which comes after CI, is not reached.
         */
        @Test
        void ciReadFails_afterTheGuardsRan() {
            // Arrange: no allowance since the head last moved, a newer head that changes a hook, and a
            // conflict that would be reported after CI
            pullRequest.setPushAllowedAt(null);
            stubOnGithub(OTHER_SHA, false);
            directionOnGithub("ahead");
            filesOnGithub(OTHER_SHA, true, ".claude/settings.json");
            stubConflictReport(true);
            // The move set CI back to PENDING, so the sweep reads the workflow runs, and that read fails
            when(githubClient.listWorkflowRuns(REPOSITORY, OTHER_SHA))
                    .thenThrow(new IllegalStateException("GitHub did not answer"));

            // Act
            assertThrows(IllegalStateException.class, () -> service.reconcile(pullRequest.getId()));

            // Assert
            assertEquals(OTHER_SHA, pullRequest.getAgentConfigHeadSha());
            assertEquals(OTHER_SHA, pullRequest.getUncheckedPushHeadSha());
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, OTHER_SHA,
                    pullRequest.getId().toString());
            verify(githubApprovalsClient).createPushCheckRun(REPOSITORY, OTHER_SHA, pullRequest.getId().toString());
            verify(githubApprovalsClient, never()).createConflictCheckRun(anyString(), anyString(), anyString());
        }

        /**
         * GitHub can show an older head than the one a webhook just recorded. When GitHub says its head is
         * behind the recorded one, or the same commit, the sweep leaves the recorded head alone: no move, no
         * count, and no read of that head's files.
         */
        @ParameterizedTest
        @ValueSource(strings = {"behind", "identical"})
        void githubHeadNotNewer_isNotMovedTo(String status) {
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub(status);

            service.reconcile(pullRequest.getId());

            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            verify(githubApprovalsClient, never()).compareCommits(REPOSITORY, BASE, OTHER_SHA);
            verify(agentPullRequestRepository, never()).findByIdForUpdate(any());
        }

        /**
         * A head GitHub says is ahead of the recorded one, or diverged from it after a force-push, is newer:
         * the sweep moves to it and counts one push.
         */
        @ParameterizedTest
        @ValueSource(strings = {"ahead", "diverged"})
        void githubHeadNewer_isMovedTo(String status) {
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub(status);
            filesOnGithub(OTHER_SHA, true, "src/App.java");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            service.reconcile(pullRequest.getId());

            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(1, pullRequest.getFixRunsUsed());
        }

        /**
         * A webhook recorded a newer push while the sweep compared GitHub's head with the head it had read.
         * The sweep's move no longer starts from the recorded head, so it is dropped and the newer head stays.
         */
        @Test
        void webhookMovedTheHeadDuringTheSweep_isNotMovedBack() {
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            // While the sweep reads the files of OTHER_SHA, a webhook records THIRD_SHA, a push after it
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, OTHER_SHA))
                    .thenAnswer((InvocationOnMock invocation) -> {
                        pullRequest.setHeadSha(THIRD_SHA);
                        return Optional.of(comparison("ahead", true, "src/App.java"));
                    });
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            service.reconcile(pullRequest.getId());

            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
        }

        /**
         * GitHub shows a newer head whose files cannot be read, as when GitHub rate-limits the approvals App.
         * The sweep does not fail: it records that head as not checked, so the agent's pushes are refused, and
         * leaves the recorded head and the count alone, because a head never moves or counts unchecked.
         */
        @Test
        void newerHeadWhoseFilesCannotBeRead_isRecordedAsNotChecked() {
            // Arrange: GitHub shows OTHER_SHA, newer than the recorded HEAD_SHA, but its files cannot be read.
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, OTHER_SHA))
                    .thenThrow(new IllegalStateException("GitHub rate limit"));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act: no exception reaches the sweeper.
            service.reconcile(pullRequest.getId());

            // Assert: nothing moved or counted, and GitHub's head is on record as not checked.
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            assertEquals(OTHER_SHA, pullRequest.getNotCheckedHeadSha());
        }

        /**
         * GitHub shows a newer head whose files read as clean, but the move's own transaction fails, here on
         * locking the pull request's row. The sweep does not fail: GitHub's head is recorded as not checked in a
         * transaction of its own, so the agent's pushes are refused until a later sweep moves it, and the error
         * is logged. The pass ends there, so CI is not judged on a head GitHub has moved past.
         */
        @Test
        void newerHeadWhoseMoveFails_isRecordedAsNotChecked() {
            // Arrange: GitHub shows OTHER_SHA, newer and clean. The move's lock of the row fails; the record's
            // lock right after it works.
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            filesOnGithub(OTHER_SHA, true, "src/App.java");
            IllegalStateException failure = new IllegalStateException("lock wait timeout");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId()))
                    .thenThrow(failure)
                    .thenReturn(Optional.of(pullRequest));

            // Act: no exception reaches the sweeper.
            service.reconcile(pullRequest.getId());

            // Assert: nothing moved or counted, GitHub's head is on record as not checked, and the error carries
            // the cause.
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            assertEquals(OTHER_SHA, pullRequest.getNotCheckedHeadSha());
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(AgentPullRequestServiceLogConstant.HEAD_NOT_CHECKED), eq(failure), eq(pullRequest.getId()),
                    eq(7), eq(REPOSITORY), eq(OTHER_SHA));
        }

        /**
         * A delivery could not check its pushed head, and the agent's pushes were refused since. A later sweep
         * reads GitHub again and succeeds: GitHub now shows a head two pushes past the recorded one. The head
         * moves there, the pushes in between count as one, and the record is cleared, so the agent may push
         * again.
         */
        @Test
        void notCheckedHeadReadLater_clearsTheRecordMovesTheHeadAndCountsOnce() {
            // Arrange: a delivery recorded OTHER_SHA as not checked. GitHub now shows THIRD_SHA, pushed after
            // OTHER_SHA, and this time both reads answer.
            pullRequest.setNotCheckedHeadSha(OTHER_SHA);
            stubOnGithub(THIRD_SHA, true);
            when(githubApprovalsClient.compareCommits(REPOSITORY, HEAD_SHA, THIRD_SHA))
                    .thenReturn(Optional.of(comparison("ahead", true)));
            filesOnGithub(THIRD_SHA, true, "src/App.java");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act
            service.reconcile(pullRequest.getId());

            // Assert: one move to GitHub's head, counted once, and no record left to refuse the agent's pushes.
            assertEquals(THIRD_SHA, pullRequest.getHeadSha());
            assertEquals(1, pullRequest.getFixRunsUsed());
            assertNull(pullRequest.getNotCheckedHeadSha());
            assertNull(pullRequest.getAgentConfigHeadSha());
        }

        /**
         * A head that could not be checked turns out, once a sweep reads it, to change agent configuration. The
         * record of the unchecked head is cleared, and the head is recorded for good as changing agent
         * configuration, so the agent's pushes stay refused, now for that reason.
         */
        @Test
        void notCheckedHeadReadLaterChangingAgentConfiguration_isRecordedForGood() {
            // Arrange: OTHER_SHA could not be checked when it was pushed; GitHub still shows it, and it changes
            // the agents' instructions.
            pullRequest.setNotCheckedHeadSha(OTHER_SHA);
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            filesOnGithub(OTHER_SHA, true, "AGENTS.md");
            stubConflictReport(true);

            // Act
            service.reconcile(pullRequest.getId());

            // Assert: the head moved and counted, the unchecked record is gone and the agent configuration
            // record took its place, with its failing check run.
            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(1, pullRequest.getFixRunsUsed());
            assertNull(pullRequest.getNotCheckedHeadSha());
            assertEquals(OTHER_SHA, pullRequest.getAgentConfigHeadSha());
            verify(githubApprovalsClient).createAgentConfigurationCheckRun(REPOSITORY, OTHER_SHA,
                    pullRequest.getId().toString());
        }

        /**
         * A head that could not be checked was force-pushed away: GitHub shows the recorded head again. The
         * sweep reads the recorded head, as it reads an unmoved head, and that read clears the record, so the
         * agent may push again without a move or a count.
         */
        @Test
        void notCheckedHeadGoneFromGithub_isClearedByReadingTheRecordedHead() {
            // Arrange: OTHER_SHA is on record as not checked, but GitHub shows the recorded HEAD_SHA.
            pullRequest.setNotCheckedHeadSha(OTHER_SHA);
            stubOnGithub(HEAD_SHA, true);
            filesOnGithub(HEAD_SHA, true, "src/App.java");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act
            service.reconcile(pullRequest.getId());

            // Assert: the head stayed, nothing counted, and the record is gone.
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            assertNull(pullRequest.getNotCheckedHeadSha());
        }

        /**
         * While the sweep reads the files of GitHub's head, a delivery for a later push fails its own read and
         * records that later head as not checked. The sweep's move still applies, but it leaves that record,
         * because the later head was never read: the agent's pushes stay refused until the next sweep.
         */
        @Test
        void headRecordedAsNotCheckedDuringTheSweep_staysOnRecord() {
            // Arrange: GitHub shows OTHER_SHA; while the sweep reads its files, a delivery records THIRD_SHA.
            stubOnGithub(OTHER_SHA, true);
            directionOnGithub("ahead");
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, OTHER_SHA))
                    .thenAnswer((InvocationOnMock invocation) -> {
                        pullRequest.setNotCheckedHeadSha(THIRD_SHA);
                        return Optional.of(comparison("ahead", true, "src/App.java"));
                    });
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act
            service.reconcile(pullRequest.getId());

            // Assert: the sweep moved to the head it read, and the record of the unread head stays.
            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(1, pullRequest.getFixRunsUsed());
            assertEquals(THIRD_SHA, pullRequest.getNotCheckedHeadSha());
        }

        /**
         * The files the given head changes against the base branch, by path, and whether the list is whole.
         */
        private void filesOnGithub(String head, boolean complete, String... paths) {
            when(githubApprovalsClient.compareCommits(REPOSITORY, BASE, head))
                    .thenReturn(Optional.of(comparison("ahead", complete, paths)));
        }

        /**
         * How GitHub's head OTHER_SHA relates to the recorded head HEAD_SHA.
         */
        private void directionOnGithub(String status) {
            when(githubApprovalsClient.compareCommits(REPOSITORY, HEAD_SHA, OTHER_SHA))
                    .thenReturn(Optional.of(comparison(status, true)));
        }

        /**
         * An open pull request whose CI verdict is already in, so the sweep's CI step reads nothing, and
         * which GitHub reports as open on the given head with the given mergeable answer.
         */
        private void stubOnGithub(String headOnGithub, Boolean mergeable) {
            pullRequest.setCiState(AgentPullRequestCiState.GREEN);
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(githubClient.getPullRequest(REPOSITORY, 7)).thenReturn(Optional.of(new GithubPullRequestPayload(7,
                    "Build", GithubPullRequestState.OPEN, "agent-bot", "MEMBER", Instant.EPOCH, pullRequest.getUrl(),
                    HEAD_BRANCH, BASE, headOnGithub, REPOSITORY, mergeable, BASE, null, null, null, List.of())));
        }

        /**
         * GitHub reports the pull request merged into the base branch BASE, in a repository whose default branch
         * is the given one, and the end step finds the row open with the opening run present.
         */
        private void aPullRequestMergedOnGithubWhoseDefaultBranchIs(String defaultBranch) {
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(githubClient.getPullRequest(REPOSITORY, 7)).thenReturn(Optional.of(new GithubPullRequestPayload(7,
                    "Build", GithubPullRequestState.MERGED, "agent-bot", "MEMBER", Instant.EPOCH, pullRequest.getUrl(),
                    HEAD_BRANCH, BASE, HEAD_SHA, REPOSITORY, null, defaultBranch, null, null, null, List.of())));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
        }

        /**
         * The locks and the agent lookup a conflict report goes through, with the approvals App
         * configured or not.
         */
        private void stubConflictReport(boolean approvalsAppConfigured) {
            when(githubApprovalsClient.isConfigured()).thenReturn(approvalsAppConfigured);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
        }
    }

    @Nested
    @DisplayName("Holding a pull request to the folder the reviewer agent is limited to")
    class ApplyFolderLimit {

        private static final String NODE_ID = "PR_node";

        @Test
        @DisplayName("A head inside the folder changes nothing")
        void insideTheFolder_changesNothing() {
            // Arrange: an agent's pull request has a head inside the folder.
            stubJudgedHead(AgentReviewFolderState.INSIDE, true);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: the head fits, and the pull request was not read, changed or reported.
            assertEquals(AgentReviewFolderState.INSIDE, state);
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
            verifyNoInteractions(githubReviewerClient);
            verifyNothingReported();
        }

        @Test
        @DisplayName("A repository without a folder costs no GitHub call and changes nothing, whatever the state")
        void repositoryWithoutAFolder_touchesNothing() {
            // Arrange: the repository is not listed with a folder.
            when(agentReviewFolderValidator.isLimitedToFolder(REPOSITORY)).thenReturn(false);
            when(agentReviewFolderValidator.judgePullRequest(REPOSITORY, 7, BASE, BASE, HEAD_SHA))
                    .thenReturn(AgentReviewFolderState.OUTSIDE);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: the state is passed on, and neither GitHub nor the pull request's row was read.
            assertEquals(AgentReviewFolderState.OUTSIDE, state);
            verifyNoInteractions(githubClient, githubReviewerClient, agentPullRequestRepository);
            verifyNothingReported();
        }

        @Test
        @DisplayName("GitHub is not read for an organization the integration is not set up for")
        void githubNotEnabled_readsNothing() {
            // Arrange: the repository has a folder, but the integration serves another organization.
            when(agentReviewFolderValidator.isLimitedToFolder(REPOSITORY)).thenReturn(true);
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(false);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: the head counts as unread, and nothing was read or changed.
            assertEquals(AgentReviewFolderState.UNREAD, state);
            verify(agentReviewFolderValidator, never()).judgePullRequest(any(), anyInt(), any(), any(), any());
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
            verifyNoInteractions(githubReviewerClient, agentPullRequestRepository);
        }

        @Test
        @DisplayName("The automatic merge of a person's pull request is left to that person")
        void personsPullRequest_isLeftAlone() {
            // Arrange: no agent run opened the pull request, and its head is outside the folder.
            stubJudgedHead(AgentReviewFolderState.OUTSIDE, false);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: the state is answered, and automatic merge and the ticket were left alone.
            assertEquals(AgentReviewFolderState.OUTSIDE, state);
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
            verifyNoInteractions(githubReviewerClient, agentRunTicketReporter);
        }

        @Test
        @DisplayName("A person's pull request nobody wants reviewed is not compared on GitHub")
        void personsPullRequestWithoutAWantedReview_isNotCompared() {
            // Arrange: no agent run opened the pull request.
            when(agentReviewFolderValidator.isLimitedToFolder(REPOSITORY)).thenReturn(true);
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(false);

            // Assert: the head counts as unread, and its files were not compared.
            assertEquals(AgentReviewFolderState.UNREAD, state);
            verify(agentReviewFolderValidator, never()).judgePullRequest(any(), anyInt(), any(), any(), any());
            verifyNoInteractions(githubReviewerClient);
        }

        @Test
        @DisplayName("A push outside the folder after the verdict turns automatic merge off and is reported once")
        void pushOutsideAfterTheVerdict_turnsAutoMergeOffAndCommentsOnce() {
            // Arrange: the push is not applied to the row yet, so the row still names the head before it.
            pullRequest.setHeadSha(OTHER_SHA);
            stubJudgedHead(AgentReviewFolderState.OUTSIDE, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            stubRowAndRun();
            when(githubReviewerClient.isAutoMergeOn(REPOSITORY, 7)).thenReturn(true, false);
            // Act: a delivery and a later sweep see the same head.
            assertEquals(AgentReviewFolderState.OUTSIDE, applyLimit(false));
            assertEquals(AgentReviewFolderState.OUTSIDE, applyLimit(true));
            // Assert: one turn-off and one comment, and no check run the agent could not act on.
            verify(githubReviewerClient, times(1)).disableAutoMerge(REPOSITORY, 7, NODE_ID);
            assertEquals(HEAD_SHA, pullRequest.getFolderRefusedHeadSha());
            verifyCommentedOnce(AgentPullRequestConstant.COMMENT_OUTSIDE_FOLDER);
            verify(githubApprovalsClient, never()).createBehindCheckRun(any(), any(), any());
        }

        @Test
        @DisplayName("A reviewed head that fell behind loses its automatic merge and is told to update")
        void reviewedHeadFallenBehind_turnsAutoMergeOffCommentsAndPostsTheCheck() {
            // Arrange: the head is behind, automatic merge is on, and the approvals App can post checks.
            stubJudgedHead(AgentReviewFolderState.BEHIND, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            stubRowAndRun();
            when(githubReviewerClient.isAutoMergeOn(REPOSITORY, 7)).thenReturn(true);
            when(githubApprovalsClient.isConfigured()).thenReturn(true);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: automatic merge went off, and the ticket and the head say to update the branch.
            assertEquals(AgentReviewFolderState.BEHIND, state);
            verify(githubReviewerClient).disableAutoMerge(REPOSITORY, 7, NODE_ID);
            verifyCommentedOnce(AgentPullRequestConstant.COMMENT_BEHIND_DEFAULT_BRANCH);
            verify(githubApprovalsClient).createBehindCheckRun(REPOSITORY, HEAD_SHA, pullRequest.getId().toString());
        }

        @Test
        @DisplayName("With automatic merge already off, and no approvals App, only the ticket hears of the head")
        void autoMergeAlreadyOff_onlyReports() {
            // Arrange: the head is behind, automatic merge is off, and there is no approvals App.
            stubJudgedHead(AgentReviewFolderState.BEHIND, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            stubRowAndRun();

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: no turn-off was sent, and only the ticket heard of the head.
            assertEquals(AgentReviewFolderState.BEHIND, state);
            verify(githubReviewerClient, never()).disableAutoMerge(any(), anyInt(), any());
            verifyCommentedOnce(AgentPullRequestConstant.COMMENT_BEHIND_DEFAULT_BRANCH);
            verify(githubApprovalsClient, never()).createBehindCheckRun(any(), any(), any());
        }

        @Test
        @DisplayName("Automatic merge turned on again for a reported head is turned off without a second report")
        void refusedHeadWithAutoMergeOnAgain_isTurnedOffAndReportsNothing() {
            // Arrange: the head was reported before, and somebody turned automatic merge on again.
            pullRequest.setFolderRefusedHeadSha(HEAD_SHA);
            stubJudgedHead(AgentReviewFolderState.BEHIND, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(githubReviewerClient.isAutoMergeOn(REPOSITORY, 7)).thenReturn(true);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: automatic merge went off, and nothing was reported a second time.
            assertEquals(AgentReviewFolderState.BEHIND, state);
            verify(githubReviewerClient).disableAutoMerge(REPOSITORY, 7, NODE_ID);
            verifyNothingReported();
        }

        @ParameterizedTest
        @ValueSource(strings = {HEAD_SHA, OTHER_SHA})
        @DisplayName("A head that could not be read, reviewed or new, may not merge by itself and is not reported")
        void unreadHead_turnsAutoMergeOffAndStoresNothing(String recordedHead) {
            // Arrange: GitHub gave no comparison for the head, and automatic merge is on.
            pullRequest.setHeadSha(recordedHead);
            stubJudgedHead(AgentReviewFolderState.UNREAD, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            when(githubReviewerClient.isAutoMergeOn(REPOSITORY, 7)).thenReturn(true);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: automatic merge went off, and the head is neither stored nor reported.
            assertEquals(AgentReviewFolderState.UNREAD, state);
            verify(githubReviewerClient).disableAutoMerge(REPOSITORY, 7, NODE_ID);
            assertNull(pullRequest.getFolderRefusedHeadSha());
            verifyNothingReported();
        }

        @Test
        @DisplayName("An automatic merge that cannot be read counts as on and is turned off")
        void autoMergeReadFails_stillSendsTheTurnOff() {
            // Arrange: GitHub does not say whether automatic merge is on.
            stubJudgedHead(AgentReviewFolderState.OUTSIDE, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            stubRowAndRun();
            when(githubReviewerClient.isAutoMergeOn(REPOSITORY, 7)).thenThrow(new GithubOutcomeUnknownException());

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: the turn-off was sent, and the ticket heard of the head.
            assertEquals(AgentReviewFolderState.OUTSIDE, state);
            verify(githubReviewerClient).disableAutoMerge(REPOSITORY, 7, NODE_ID);
            verifyCommentedOnce(AgentPullRequestConstant.COMMENT_OUTSIDE_FOLDER);
        }

        @ParameterizedTest
        @EnumSource(value = GithubPullRequestState.class, names = {"OPEN", "MERGED", "CLOSED"})
        @DisplayName("A late delivery for an old head, or for an ended pull request, changes nothing")
        void lateDeliveryForAnOldHead_changesNothing(GithubPullRequestState stateOnGithub) {
            // Arrange: an open pull request has moved on; an ended one still shows the judged head.
            String headOnGithub = HEAD_SHA;
            if (stateOnGithub == GithubPullRequestState.OPEN) {
                headOnGithub = OTHER_SHA;
            }
            stubJudgedHead(AgentReviewFolderState.OUTSIDE, true);
            stubOnGithub(stateOnGithub, headOnGithub);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: automatic merge was left alone, and nothing was reported.
            assertEquals(AgentReviewFolderState.OUTSIDE, state);
            verifyNoInteractions(githubReviewerClient);
            verifyNothingReported();
        }

        @ParameterizedTest
        @CsvSource({"release, main", "main, release"})
        @DisplayName("A late delivery for an old base or default branch changes nothing, though the head is the same")
        void lateDeliveryForAnOldBase_changesNothing(String baseRef, String defaultBranch) {
            // Arrange: GitHub shows the same head, but another base or default branch than the delivery.
            when(agentReviewFolderValidator.isLimitedToFolder(REPOSITORY)).thenReturn(true);
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(agentReviewFolderValidator.judgePullRequest(REPOSITORY, 7, baseRef, defaultBranch, HEAD_SHA))
                    .thenReturn(AgentReviewFolderState.OUTSIDE);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);

            // Act: the limit is applied.
            AgentReviewFolderState state = service.applyFolderLimit(ORGANIZATION_ID, REPOSITORY, 7,
                    baseRef, defaultBranch, HEAD_SHA, true);

            // Assert: automatic merge was left alone, and nothing was reported.
            assertEquals(AgentReviewFolderState.OUTSIDE, state);
            verifyNoInteractions(githubReviewerClient);
            verifyNothingReported();
        }

        @Test
        @DisplayName("When the turn-off fails, nothing is stored or reported, so the next sweep tries again")
        void turnOffFails_storesAndReportsNothing() {
            // Arrange: automatic merge is on, and GitHub does not turn it off.
            stubJudgedHead(AgentReviewFolderState.OUTSIDE, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            when(githubReviewerClient.isAutoMergeOn(REPOSITORY, 7)).thenReturn(true);
            doThrow(new GithubOutcomeUnknownException()).when(githubReviewerClient)
                    .disableAutoMerge(REPOSITORY, 7, NODE_ID);

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: the turn-off was sent, and the head is still open for the next sweep.
            assertEquals(AgentReviewFolderState.OUTSIDE, state);
            verify(githubReviewerClient).disableAutoMerge(REPOSITORY, 7, NODE_ID);
            assertNull(pullRequest.getFolderRefusedHeadSha());
            verifyNothingReported();
        }

        @Test
        @DisplayName("When the pull request cannot be read, nothing is changed, so the next sweep tries again")
        void pullRequestReadFails_changesAndStoresNothing() {
            // Arrange: the head is outside the folder, and GitHub does not answer for the pull request.
            stubJudgedHead(AgentReviewFolderState.OUTSIDE, true);
            when(githubClient.getPullRequest(REPOSITORY, 7)).thenThrow(new GithubOutcomeUnknownException());

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: automatic merge was not touched, and the head is still open for the next sweep.
            assertEquals(AgentReviewFolderState.OUTSIDE, state);
            verifyNoInteractions(githubReviewerClient);
            assertNull(pullRequest.getFolderRefusedHeadSha());
            verifyNothingReported();
        }

        @Test
        @DisplayName("Of two callers that judge the same head, only the one that stored it reports")
        void anotherCallerStoredTheHead_reportsNothing() {
            // Arrange: the other caller stores the head after this one judged it, before this one has the lock.
            stubJudgedHead(AgentReviewFolderState.BEHIND, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId()))
                    .thenAnswer((InvocationOnMock call) -> {
                        pullRequest.setFolderRefusedHeadSha(HEAD_SHA);
                        return Optional.of(pullRequest);
                    });

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: this caller reported nothing.
            assertEquals(AgentReviewFolderState.BEHIND, state);
            verifyNothingReported();
        }

        @Test
        @DisplayName("A database failure while the head is stored reaches the caller, so no review follows it")
        void storeFails_isThrownOn() {
            // Arrange: the row cannot be locked.
            stubJudgedHead(AgentReviewFolderState.BEHIND, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            IllegalStateException failure = new IllegalStateException("The database is down");
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenThrow(failure);

            // Act: the limit is applied.
            IllegalStateException thrown = assertThrows(IllegalStateException.class, () -> applyLimit(true));

            // Assert: the failure was not swallowed, and nothing was reported.
            assertEquals(failure, thrown);
            verifyNothingReported();
        }

        @Test
        @DisplayName("A check run that cannot be posted keeps the report and still answers the state")
        void checkRunPostFails_keepsTheReportAndAnswersTheState() {
            // Arrange: the head is behind, and GitHub does not take the check run.
            stubJudgedHead(AgentReviewFolderState.BEHIND, true);
            stubOnGithub(GithubPullRequestState.OPEN, HEAD_SHA);
            stubRowAndRun();
            when(githubApprovalsClient.isConfigured()).thenReturn(true);
            when(githubApprovalsClient.createBehindCheckRun(REPOSITORY, HEAD_SHA, pullRequest.getId().toString()))
                    .thenThrow(new GithubOutcomeUnknownException());

            // Act: the limit is applied.
            AgentReviewFolderState state = applyLimit(true);

            // Assert: the head is stored as refused, and the ticket heard of it once.
            assertEquals(AgentReviewFolderState.BEHIND, state);
            assertEquals(HEAD_SHA, pullRequest.getFolderRefusedHeadSha());
            verifyCommentedOnce(AgentPullRequestConstant.COMMENT_BEHIND_DEFAULT_BRANCH);
        }

        private AgentReviewFolderState applyLimit(boolean reviewWanted) {
            return service.applyFolderLimit(ORGANIZATION_ID, REPOSITORY, 7, BASE, BASE, HEAD_SHA, reviewWanted);
        }

        private void stubJudgedHead(AgentReviewFolderState state, boolean openedByAnAgent) {
            when(agentReviewFolderValidator.isLimitedToFolder(REPOSITORY)).thenReturn(true);
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentReviewFolderValidator.judgePullRequest(REPOSITORY, 7, BASE, BASE, HEAD_SHA)).thenReturn(state);
            if (openedByAnAgent) {
                when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                        .thenReturn(Optional.of(pullRequest.getId()));
            }
        }

        private void stubOnGithub(GithubPullRequestState state, String headSha) {
            when(githubClient.getPullRequest(REPOSITORY, 7)).thenReturn(Optional.of(new GithubPullRequestPayload(7,
                    "Build", state, "agent-bot", "MEMBER", Instant.EPOCH, pullRequest.getUrl(), HEAD_BRANCH, BASE,
                    headSha, REPOSITORY, true, BASE, NODE_ID, null, null, List.of())));
        }

        private void stubRowAndRun() {
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
        }

        private void verifyCommentedOnce(String comment) {
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(comment, 7, HEAD_SHA));
            verifyNoMoreInteractions(agentRunTicketReporter);
        }

        private void verifyNothingReported() {
            verifyNoInteractions(agentRunTicketReporter);
            verify(githubApprovalsClient, never()).createBehindCheckRun(any(), any(), any());
        }
    }

    @Nested
    @DisplayName("Reporting an open code quality warning to the agent that builds")
    class ReportCodeQualityWarning {

        @Test
        @DisplayName("A head with an open warning gets one ticket comment and one check run, also when reported twice")
        void openWarning_isCommentedAndCheckedOncePerHead() {
            // Arrange: the pull request is open on the head that was read.
            stubRowAndRun(true);

            // Act: two sweeps report the same head.
            service.reportCodeQualityWarning(snapshotOn(HEAD_SHA));
            service.reportCodeQualityWarning(snapshotOn(HEAD_SHA));

            // Assert: the head is recorded, commented and checked once.
            verifyRecordedAndCommentedOnce(HEAD_SHA);
            verifyCheckedOnce(HEAD_SHA);
        }

        @Test
        @DisplayName("A new head with an open warning is reported again")
        void newHeadWithAnOpenWarning_isReportedAgain() {
            // Arrange: an earlier head was reported, and the pull request moved to a new one.
            pullRequest.setCodeQualityHeadSha(HEAD_SHA);
            pullRequest.setHeadSha(OTHER_SHA);
            stubRowAndRun(true);

            // Act: the new head is reported.
            service.reportCodeQualityWarning(snapshotOn(OTHER_SHA));

            // Assert: the new head is recorded, commented and checked.
            verifyRecordedAndCommentedOnce(OTHER_SHA);
            verifyCheckedOnce(OTHER_SHA);
        }

        @Test
        @DisplayName("Without the approvals App the ticket comment is the whole report")
        void approvalsAppNotConfigured_commentsWithoutACheckRun() {
            // Arrange: no App is set up to post check runs as.
            stubRowAndRun(false);

            // Act: the head is reported.
            service.reportCodeQualityWarning(snapshotOn(HEAD_SHA));

            // Assert: the head is recorded and commented, and no check run is posted.
            verifyRecordedAndCommentedOnce(HEAD_SHA);
            verify(githubApprovalsClient, never()).createCodeQualityCheckRun(any(), any(), any());
        }

        @Test
        @DisplayName("A check run that cannot be posted is thrown after the comment is stored, and not tried again")
        void checkRunPostFails_isThrownAfterTheCommentAndNotTriedAgain() {
            // Arrange: GitHub gives no definite answer to the check run.
            stubRowAndRun(true);
            when(githubApprovalsClient.createCodeQualityCheckRun(REPOSITORY, HEAD_SHA, pullRequest.getId().toString()))
                    .thenThrow(new GithubOutcomeUnknownException());

            // Act: the first report fails on the check run, and the next sweep reports the head again.
            assertThrows(GithubOutcomeUnknownException.class,
                    () -> service.reportCodeQualityWarning(snapshotOn(HEAD_SHA)));
            service.reportCodeQualityWarning(snapshotOn(HEAD_SHA));

            // Assert: the comment was committed before the only post, and the head stays recorded.
            InOrder steps = inOrder(agentRunTicketReporter, transactionManager, githubApprovalsClient);
            steps.verify(agentRunTicketReporter).comment(any(), any(), any(), any());
            steps.verify(transactionManager).commit(any());
            steps.verify(githubApprovalsClient).createCodeQualityCheckRun(any(), any(), any());
            verifyRecordedAndCommentedOnce(HEAD_SHA);
            verifyCheckedOnce(HEAD_SHA);
        }

        @Test
        @DisplayName("Without the agent of the run the head is recorded and checked, but not commented")
        void agentOfTheRunUnknown_recordsAndChecksWithoutAComment() {
            // Arrange: the run that opened the pull request is gone.
            stubRowAndRun(true);
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.empty());

            // Act: the head is reported.
            service.reportCodeQualityWarning(snapshotOn(HEAD_SHA));

            // Assert: the check run is the whole report.
            assertEquals(HEAD_SHA, pullRequest.getCodeQualityHeadSha());
            verifyNoInteractions(agentRunTicketReporter);
            verifyCheckedOnce(HEAD_SHA);
        }

        @ParameterizedTest(name = "{0} on {1}")
        @CsvSource({"MERGED, " + HEAD_SHA, "CLOSED, " + HEAD_SHA, "OPEN, " + OTHER_SHA})
        @DisplayName("A pull request that ended or moved to another head since it was read reports nothing")
        void endedOrMovedSinceTheRead_reportsNothing(AgentPullRequestState state, String headSha) {
            // Arrange: the row changed after the head was read.
            pullRequest.setState(state);
            pullRequest.setHeadSha(headSha);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act: the head that was read is reported.
            service.reportCodeQualityWarning(snapshotOn(HEAD_SHA));

            // Assert: nothing is recorded, commented or posted.
            assertNull(pullRequest.getCodeQualityHeadSha());
            verifyNoInteractions(agentRunTicketReporter, githubApprovalsClient);
        }

        // The row as a sweep read it, apart from the row that is locked later.
        private AgentPullRequest snapshotOn(String headSha) {
            AgentPullRequest snapshot = openPullRequest(ORGANIZATION_ID, TICKET_ID, openingRun.getId());
            snapshot.setId(pullRequest.getId());
            snapshot.setHeadSha(headSha);
            return snapshot;
        }

        private void stubRowAndRun(boolean approvalsAppConfigured) {
            when(githubApprovalsClient.isConfigured()).thenReturn(approvalsAppConfigured);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
        }

        private void verifyRecordedAndCommentedOnce(String headSha) {
            assertEquals(headSha, pullRequest.getCodeQualityHeadSha());
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_CODE_QUALITY_WARNING, 7, headSha));
            verifyNoMoreInteractions(agentRunTicketReporter);
        }

        private void verifyCheckedOnce(String headSha) {
            verify(githubApprovalsClient, times(1)).createCodeQualityCheckRun(REPOSITORY, headSha,
                    pullRequest.getId().toString());
        }
    }

    @Nested
    @DisplayName("Storing what the sweep does next about a stuck pull request")
    class AdvanceMergeRetry {

        @ParameterizedTest(name = "stuck head before: {0}")
        @CsvSource(value = {"null, 0", HEAD_SHA + ", 2", OTHER_SHA + ", 0"}, nullValues = "null")
        @DisplayName("A sighting stores the head and the time, and only another head starts the count and flags again")
        void stuckHeadSeen_startsTheWait(String stuckHeadBefore, int countAfter) {
            // Arrange: the head is not known as stuck now, and an earlier head may have used its attempts.
            stubApprovedRow(stuckHeadBefore, null, 2);
            pullRequest.setMergeRetryOpen(OTHER_SHA.equals(stuckHeadBefore));
            pullRequest.setMergeLeftToPerson(OTHER_SHA.equals(stuckHeadBefore));

            // Act: the sweep sees the head stuck.
            AgentMergeRetryStep step = service.advanceMergeRetry(pullRequest.getId(), mergeState(false, true));

            // Assert: the wait starts at this moment.
            assertEquals(AgentMergeRetryStep.RECORD_SIGHTING, step);
            verifyStored(AT, countAfter, false);
            assertFalse(pullRequest.isMergeLeftToPerson());
        }

        @Test
        @DisplayName("A head that is no longer stuck loses its sighting and keeps its count")
        void headInTheQueue_forgetsTheSightingAndKeepsTheCount() {
            // Arrange: the head was seen stuck after two attempts.
            stubApprovedRow(HEAD_SHA, AT.minusSeconds(60), 2);

            // Act: the sweep finds the head in the merge queue.
            AgentMergeRetryStep step = service.advanceMergeRetry(pullRequest.getId(), mergeState(true, true));

            // Assert: a later sighting waits its full time again.
            assertEquals(AgentMergeRetryStep.FORGET_SIGHTING, step);
            verifyStored(null, 2, false);
        }

        @Test
        @DisplayName("An attempt is counted and committed before it is answered, and a second sweep makes none")
        void waitPassed_storesOneAttemptForTwoSweeps() {
            // Arrange: the head has been stuck for the whole wait.
            stubApprovedRow(HEAD_SHA, AT.minusSeconds(300), 1);

            // Act: two sweeps look at the pull request, one right after the other.
            AgentMergeRetryStep first = service.advanceMergeRetry(pullRequest.getId(), mergeState(false, true));
            verify(transactionManager, times(1)).commit(any());
            AgentMergeRetryStep second = service.advanceMergeRetry(pullRequest.getId(), mergeState(false, true));

            // Assert: only the first one makes an attempt.
            assertEquals(AgentMergeRetryStep.ATTEMPT, first);
            assertEquals(AgentMergeRetryStep.NONE, second);
            verifyStored(AT, 2, true);
        }

        @Test
        @DisplayName("An attempt that cannot be committed is thrown, so nothing is sent to GitHub for it")
        void commitFails_isThrown() {
            // Arrange: the attempt is due, and the database refuses the commit.
            stubApprovedRow(HEAD_SHA, AT.minusSeconds(300), 1);
            doThrow(new IllegalStateException("commit refused")).when(transactionManager).commit(any());

            // Act and assert: the caller gets no step to carry out.
            assertThrows(IllegalStateException.class,
                    () -> service.advanceMergeRetry(pullRequest.getId(), mergeState(false, true)));
        }

        @Test
        @DisplayName("While a run is open on the ticket no attempt is made or counted, and the ticket gets no comment")
        void openRunOnTheTicket_makesNoAttempt() {
            // Arrange: the attempt is due, but the agent still works on the ticket.
            stubApprovedRow(HEAD_SHA, AT.minusSeconds(300), 1);
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            // Act: the sweep looks at the pull request.
            AgentMergeRetryStep step = service.advanceMergeRetry(pullRequest.getId(), mergeState(false, true));

            // Assert: the row stays as it was.
            assertEquals(AgentMergeRetryStep.NONE, step);
            verifyStored(AT.minusSeconds(300), 1, false);
            verifyNoInteractions(agentRunTicketReporter);
        }

        @ParameterizedTest(name = "{0}")
        @CsvSource({"REPORT_LIMIT, 3, false, false, true", "CLOSE_ATTEMPT, 1, true, true, true",
                "REPORT_LOST_ATTEMPT, 1, true, false, false"})
        @DisplayName("A step that ends in a report or a closed attempt stores nothing yet")
        void stepStoredByTheCaller_changesNothing(AgentMergeRetryStep expected, int count, boolean open,
                                                  boolean inMergeQueue, boolean autoMergeOn) {
            // Arrange: the wait has passed since the last attempt.
            stubApprovedRow(HEAD_SHA, AT.minusSeconds(300), count);
            pullRequest.setMergeRetryOpen(open);

            // Act: the sweep looks at the pull request.
            AgentMergeRetryStep step = service.advanceMergeRetry(pullRequest.getId(),
                    mergeState(inMergeQueue, autoMergeOn));

            // Assert: the row stays as it was.
            assertEquals(expected, step);
            verifyStored(AT.minusSeconds(300), count, open);
        }

        @ParameterizedTest
        @EnumSource(value = AgentPullRequestState.class, names = "OPEN", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A pull request that ended gets no step")
        void endedPullRequest_answersNone(AgentPullRequestState state) {
            // Arrange: the attempt would be due, but the pull request ended.
            stubApprovedRow(HEAD_SHA, AT.minusSeconds(300), 1);
            pullRequest.setState(state);

            // Act: the sweep looks at the pull request.
            AgentMergeRetryStep step = service.advanceMergeRetry(pullRequest.getId(), mergeState(false, true));

            // Assert: the row stays as it was.
            assertEquals(AgentMergeRetryStep.NONE, step);
            verifyStored(AT.minusSeconds(300), 1, false);
        }

        // The approved row, with what is stored about the head that was seen stuck.
        private void stubApprovedRow(String stuckHead, Instant stuckSince, int count) {
            pullRequest.setReviewedHeadSha(HEAD_SHA);
            pullRequest.setMergeStuckHeadSha(stuckHead);
            pullRequest.setMergeStuckSince(stuckSince);
            pullRequest.setMergeRetryCount(count);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
        }

        // An approved, mergeable head: stuck when automatic merge is on and it is not in the merge queue.
        private GithubMergeStatePayload mergeState(boolean inMergeQueue, boolean autoMergeOn) {
            return new GithubMergeStatePayload(HEAD_SHA, false, true, "CLEAN", autoMergeOn, inMergeQueue);
        }

        private void verifyStored(Instant since, int count, boolean open) {
            assertEquals(HEAD_SHA, pullRequest.getMergeStuckHeadSha());
            assertEquals(since, pullRequest.getMergeStuckSince());
            assertEquals(count, pullRequest.getMergeRetryCount());
            assertEquals(open, pullRequest.isMergeRetryOpen());
        }
    }

    @Nested
    @DisplayName("Storing that an attempt on a head ended")
    class CloseMergeRetry {

        @ParameterizedTest(name = "{0} on {1}")
        @CsvSource({"OPEN, " + HEAD_SHA + ", false", "OPEN, " + OTHER_SHA + ", true", "CLOSED, " + HEAD_SHA + ", true"})
        @DisplayName("Only the attempt on the given head of an open pull request is closed")
        void attemptEnded_closesOnlyTheAttemptOnThatHead(AgentPullRequestState state, String stuckHead,
                                                         boolean openAfter) {
            // Arrange: an attempt is open on the stuck head.
            pullRequest.setState(state);
            pullRequest.setMergeStuckHeadSha(stuckHead);
            pullRequest.setMergeRetryOpen(true);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));

            // Act: the attempt on the first head ends.
            service.closeMergeRetry(pullRequest.getId(), HEAD_SHA);

            // Assert: an attempt on another head stays open.
            assertEquals(openAfter, pullRequest.isMergeRetryOpen());
        }
    }

    @Nested
    @DisplayName("Leaving the merge of a head to a person")
    class LeaveMergeToPerson {

        @ParameterizedTest
        @ValueSource(strings = {AgentPullRequestConstant.COMMENT_MERGE_RETRY_LIMIT,
                AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED,
                AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED_STILL_ON,
                AgentPullRequestConstant.COMMENT_MERGE_TURN_ON_LOST})
        @DisplayName("Two reports of one head give one comment with the number and the short head, also after a push")
        void reportedTwiceAfterAPush_commentsOnce(String commentTemplate) {
            // Arrange: the pull request moved to another head during the attempt.
            stubOpenAttempt();
            pullRequest.setHeadSha(OTHER_SHA);
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));

            // Act: two sweeps report the head the attempt was made on.
            service.leaveMergeToPerson(pullRequest.getId(), HEAD_SHA, commentTemplate);
            service.leaveMergeToPerson(pullRequest.getId(), HEAD_SHA, commentTemplate);

            // Assert: the head is left to a person, and the ticket heard of it once.
            verifyLeft(true);
            verify(agentRunTicketReporter, times(1)).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    commentTemplate.replace("%d", "7").replace("%.7s", HEAD_SHA.substring(0, 7)));
            verifyNoMoreInteractions(agentRunTicketReporter);
        }

        @Test
        @DisplayName("Without the agent of the run the head is left to a person without a comment")
        void agentOfTheRunUnknown_leavesTheHeadWithoutAComment() {
            // Arrange: the run that opened the pull request is gone.
            stubOpenAttempt();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.empty());

            // Act: the head is reported.
            service.leaveMergeToPerson(pullRequest.getId(), HEAD_SHA, AgentPullRequestConstant.COMMENT_MERGE_RETRY_LIMIT);

            // Assert: the sweep does nothing more for the head.
            verifyLeft(true);
            verifyNoInteractions(agentRunTicketReporter);
        }

        @ParameterizedTest(name = "{0} on {1}")
        @CsvSource({"OPEN, " + OTHER_SHA, "MERGED, " + HEAD_SHA})
        @DisplayName("A head the attempts do not belong to, or of an ended pull request, is not reported")
        void otherHeadOrEnded_reportsNothing(AgentPullRequestState state, String stuckHead) {
            // Arrange: the row changed since the attempt.
            stubOpenAttempt();
            pullRequest.setState(state);
            pullRequest.setMergeStuckHeadSha(stuckHead);

            // Act: the head of the attempt is reported.
            service.leaveMergeToPerson(pullRequest.getId(), HEAD_SHA, AgentPullRequestConstant.COMMENT_MERGE_RETRY_LIMIT);

            // Assert: nothing is stored or commented.
            verifyLeft(false);
            verifyNoInteractions(agentRunTicketReporter);
        }

        @Test
        @DisplayName("A comment that cannot be stored is thrown and rolled back, so the attempt stays open")
        void commentFails_isThrownAndRolledBack() {
            // Arrange: the ticket comment fails.
            stubOpenAttempt();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            doThrow(new IllegalStateException("comment refused")).when(agentRunTicketReporter)
                    .comment(any(), any(), any(), any());

            // Act: the head is reported.
            assertThrows(IllegalStateException.class, () -> service.leaveMergeToPerson(pullRequest.getId(), HEAD_SHA,
                    AgentPullRequestConstant.COMMENT_MERGE_TURN_ON_LOST));

            // Assert: neither the end of the attempt nor the report reaches the database.
            verify(transactionManager).rollback(any());
            verify(transactionManager, never()).commit(any());
        }

        private void stubOpenAttempt() {
            pullRequest.setMergeStuckHeadSha(HEAD_SHA);
            pullRequest.setMergeRetryOpen(true);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
        }

        private void verifyLeft(boolean left) {
            assertEquals(left, pullRequest.isMergeLeftToPerson());
            assertEquals(!left, pullRequest.isMergeRetryOpen());
        }
    }
}
