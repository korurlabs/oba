package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentCiFailure;
import com.korur.oba.apps.kaya.agentwork.dto.embedded.AgentReviewComment;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewSendCommentRequest;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewSendRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewSendResponse;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentRunResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestCiState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewCommentKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.AgentPlanReader;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.kaya.agentwork.helper.AgentRunTicketReporter;
import com.korur.oba.apps.kaya.agentwork.helper.AgentTicketLock;
import com.korur.oba.apps.kaya.agentwork.helper.CountingReviewComments;
import com.korur.oba.apps.kaya.agentwork.helper.ReviewEventFilter;
import com.korur.oba.apps.kaya.agentwork.helper.RunAgentReader;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.kaya.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestDeliveryRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentRunService;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentPullRequestValidator;
import com.korur.oba.apps.kaya.agentwork.validator.AgentRunValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubPullRequestFileListPayload;
import com.korur.oba.connect.github.dto.GithubPullRequestFilePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.agent.helper.AgentConfigPathMatcher;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.validator.AgentValidator;
import com.korur.oba.shrine.identity.entity.User;

import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.AT;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.HEAD_BRANCH;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.OTHER_SHA;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.openPullRequest;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.run;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.workflowRun;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The loop on an agent's pull request with every collaborator mocked: a redelivered push changes
 * nothing, a red head queues a CI_FIX run while rounds are left and hands the ticket back once they
 * are used up, review comments sent during a run are queued as a FIX run once it ends, a file list
 * that names agent configuration or cannot be read in full holds the run, and Retry releases it.
 */
@ExtendWith(MockitoExtension.class)
class AgentPullRequestServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID TICKET_ID = UUID.randomUUID();
    private static final UUID AGENT_USER_ID = UUID.randomUUID();
    private static final UUID OWNER_USER_ID = UUID.randomUUID();
    private static final String DELIVERY_ID = UUID.randomUUID().toString();
    private static final String AGENT_CONFIG_PATH = ".claude/settings.json";
    private static final String BASE_SHA = "a1b2c3d4e5f60718293a4b5c6d7e8f9012345678";
    // A head GitHub already serves while no push webhook has recorded it yet.
    private static final String UNRECORDED_SHA = "0f1e2d3c4b5a69788796a5b4c3d2e1f00f1e2d3c";
    private static final int MAX_CI_ROUNDS = 2;

    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentPullRequestDeliveryRepository agentPullRequestDeliveryRepository;
    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPlanReader agentPlanReader;
    @Mock
    private AgentRunService agentRunService;
    @Mock
    private AgentRunValidator agentRunValidator;
    @Mock
    private AgentValidator agentValidator;
    @Mock
    private AgentConfigPathMatcher agentConfigPathMatcher;
    @Mock
    private ReviewEventFilter reviewEventFilter;
    @Mock
    private AgentRunTicketReporter agentRunTicketReporter;
    @Mock
    private AgentRoutineService agentRoutineService;
    @Mock
    private AgentTicketLock agentTicketLock;
    @Mock
    private AgentTicketQueryService agentTicketQueryService;
    @Mock
    private GithubClient githubClient;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private LoggingService loggingService;
    @Mock
    private EntityManager entityManager;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private CountingReviewComments countingReviewComments;
    @Mock
    private AgentRunMapper agentRunMapper;
    @Mock
    private AgentRunSessionLinker agentRunSessionLinker;
    @Mock
    private RunAgentReader runAgentReader;

    private AgentPullRequestServiceImpl service;
    private AgentRun openingRun;
    private AgentPullRequest pullRequest;

    @BeforeEach
    void setUp() {
        lenient().when(agentTicketQueryService.findLiveOnBoard(any(), any(), any()))
                .thenAnswer((InvocationOnMock invocation) -> agentTicketQueryService
                        .findLive(invocation.<UUID>getArgument(2))
                        .filter((AgentTicket ticket) -> invocation.<UUID>getArgument(0).equals(ticket.getOrganizationId())
                                && invocation.<UUID>getArgument(1).equals(ticket.getBoardId())));
        AgentPullRequestProperties properties = new AgentPullRequestProperties();
        properties.setMaxCiRounds(MAX_CI_ROUNDS);
        service = new AgentPullRequestServiceImpl(agentPullRequestRepository, agentTicketQueryService,
                agentPullRequestDeliveryRepository,
                agentRunRepository, agentPlanReader, agentRunService, new AgentPullRequestValidator(loggingService),
                agentRunValidator,
                agentValidator, properties, agentConfigPathMatcher, reviewEventFilter, agentRunTicketReporter,
                agentRoutineService, agentTicketLock, githubClient, applicationEventPublisher,
                new TransactionTemplate(transactionManager), Clock.fixed(AT, ZoneOffset.UTC), loggingService,
                entityManager, userAccessHelper, countingReviewComments, agentRunMapper, agentRunSessionLinker,
                runAgentReader);
        openingRun = run(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, AgentRunKind.BUILD, AgentRunState.SUCCEEDED);
        pullRequest = openPullRequest(ORGANIZATION_ID, TICKET_ID, openingRun.getId());
    }

    @Nested
    class ApplyPush {

        // The failures of the old head say nothing about the new one, so a CI fix brief never serves them.
        @Test
        void firstDelivery_movesTheHeadAndWaitsForCiAgain() {
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            pullRequest.setCiFailures(List.of(new AgentCiFailure("CI", "https://github.com/" + REPOSITORY
                    + "/actions/runs/1")));
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 1);

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, OTHER_SHA);

            assertTrue(moved);
            assertEquals(OTHER_SHA, pullRequest.getHeadSha());
            assertEquals(AT, pullRequest.getHeadPushedAt());
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
            assertNull(pullRequest.getCiFailures());
        }

        @Test
        void redelivery_changesNothing() {
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            stubDelivery(GithubConstant.EVENT_PULL_REQUEST, 0);

            boolean moved = service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 7, OTHER_SHA);

            assertFalse(moved);
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertEquals(AgentPullRequestCiState.RED, pullRequest.getCiState());
        }

        @Test
        void unlinkedPullRequest_changesNothing() {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 9)).thenReturn(Optional.empty());

            assertFalse(service.applyPush(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, 9, OTHER_SHA));
            verify(agentPullRequestDeliveryRepository, never())
                    .insertIfAbsent(anyString(), anyString(), any(), any(), any());
        }

        private void stubDelivery(String event, int inserted) {
            when(agentPullRequestRepository.findIdOf(ORGANIZATION_ID, REPOSITORY, 7))
                    .thenReturn(Optional.of(pullRequest.getId()));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, event, AT, ORGANIZATION_ID,
                    pullRequest.getId())).thenReturn(inserted);
        }
    }

    @Nested
    class ApplyWorkflowRun {

        @Test
        void redHeadWithRoundsLeft_queuesACiFixRun() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", HEAD_SHA)), true), List.of());
            stubQueueable();

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            AgentRun queued = savedRun();
            assertEquals(AgentRunKind.CI_FIX, queued.getKind());
            assertEquals(AGENT_USER_ID, queued.getAgentUserId());
            assertEquals(OWNER_USER_ID, queued.getAgentOwnerUserId());
            assertEquals(AgentPullRequestCiState.RED, pullRequest.getCiState());
            assertEquals(List.of(new AgentCiFailure("CI", "https://github.com/" + REPOSITORY + "/actions/runs/1")),
                    pullRequest.getCiFailures(), "the CI fix run's brief serves the failed workflow run");
            assertEquals(MAX_CI_ROUNDS, pullRequest.getCiRoundsUsed());
            assertNull(pullRequest.getHeldRunKind());
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(ORGANIZATION_ID,
                    AGENT_USER_ID));
        }

        // A webhook not applied yet leaves oba's head behind GitHub's; the run is queued on the head read.
        @Test
        void githubHeadAheadOfTheRecordedHead_queuesTheCiFixRunOnTheHeadWhoseFilesWereRead() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            stubHeadOnGithub(OTHER_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", OTHER_SHA)), true), List.of());
            stubQueueable();

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(OTHER_SHA, savedRun().getClassifiedHeadSha(), "GitHub's head, not the recorded head");
        }

        // A list whose entries all name the head read first, but read while the head moved, belongs to no head.
        @Test
        void headMovesWhileTheFilesAreRead_holdsTheCiFixRunAsUnreadable() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            when(githubClient.getPullRequest(REPOSITORY, 7))
                    .thenReturn(githubHead(HEAD_SHA, 1), githubHead(OTHER_SHA, 1));
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", HEAD_SHA)), true), List.of());

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
            assertEquals(HEAD_SHA, pullRequest.getHeldHeadSha());
        }

        // Both head reads name the same commit, yet an entry was read on another one: the head moved away and
        // back while the list was read, so the list may lack the agent configuration of the head.
        @Test
        void entriesReadOnTwoHeads_holdsTheCiFixRunAsUnreadable() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 2);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenReturn(new GithubPullRequestFileListPayload(
                    List.of(file("src/menu.ts", HEAD_SHA), file("src/footer.ts", OTHER_SHA)), true));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
            assertEquals(HEAD_SHA, pullRequest.getHeldHeadSha());
            verify(agentConfigPathMatcher, never()).findAgentConfigPaths(any());
        }

        @Test
        void entryWithoutAReadableCommit_holdsTheCiFixRunAsUnreadable() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 2);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenReturn(new GithubPullRequestFileListPayload(
                    List.of(file("src/menu.ts", HEAD_SHA), file("src/footer.ts", null)), true));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
            verify(agentConfigPathMatcher, never()).findAgentConfigPaths(any());
        }

        // A removed file's entry names the base commit, which is never the head.
        @Test
        void removedEntriesNamingTheBase_queueTheCiFixRun() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 2);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", HEAD_SHA),
                    new GithubPullRequestFilePayload("src/old-menu.ts", null, GithubConstant.FILE_STATUS_REMOVED,
                            BASE_SHA)), true), List.of());
            stubQueueable();

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(HEAD_SHA, savedRun().getClassifiedHeadSha());
            assertNull(pullRequest.getHeldRunKind());
        }

        // The head moved away and back while the list was read, to a commit whose only change removes a file:
        // the list read on it names nothing but the base, and the head's own changes are missing from it.
        @Test
        void listOfOnlyRemovalsWhileTheHeadStaysTheSame_holdsTheCiFixRunAsUnreadable() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 1);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenReturn(new GithubPullRequestFileListPayload(
                    removals(1), true));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
            assertEquals(HEAD_SHA, pullRequest.getHeldHeadSha());
            verify(agentConfigPathMatcher, never()).findAgentConfigPaths(any());
        }

        // One page, read on such a commit, among pages read on the head: the count alone cannot tell, since the
        // page is as full as the page of the head it replaces.
        @Test
        void fullPageOfOnlyRemovalsBeforeEntriesOnTheHead_holdsTheCiFixRunAsUnreadable() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            List<GithubPullRequestFilePayload> entries = removals(GithubConstant.ACTIVITY_PER_PAGE);
            entries.add(file("src/menu.ts", HEAD_SHA));
            stubHeadOnGithub(HEAD_SHA, entries.size());
            when(githubClient.listPullRequestFiles(REPOSITORY, 7))
                    .thenReturn(new GithubPullRequestFileListPayload(entries, true));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
            verify(agentConfigPathMatcher, never()).findAgentConfigPaths(any());
        }

        // A removal names the base whatever head it was read on, so one change naming the head vouches for a
        // page, wherever on the page it stands.
        @Test
        void pageWhoseOnlyChangeNamesTheHead_queuesTheCiFixRun() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            List<GithubPullRequestFilePayload> entries = removals(GithubConstant.ACTIVITY_PER_PAGE - 1);
            entries.add(file("src/menu.ts", HEAD_SHA));
            entries.add(file("src/nav.ts", HEAD_SHA));
            stubHeadOnGithub(HEAD_SHA, entries.size());
            stubFiles(new GithubPullRequestFileListPayload(entries, true), List.of());
            stubQueueable();

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertEquals(HEAD_SHA, savedRun().getClassifiedHeadSha());
            assertNull(pullRequest.getHeldRunKind());
        }

        // A page served empty or cut short ends the list before the files GitHub counts on the head.
        @Test
        void fewerEntriesThanGithubCountsOnTheHead_holdsTheCiFixRunAsUnreadable() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 2);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenReturn(new GithubPullRequestFileListPayload(
                    List.of(file("src/menu.ts", HEAD_SHA)), true));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
            verify(agentConfigPathMatcher, never()).findAgentConfigPaths(any());
        }

        @Test
        void headWithoutAFileCount_holdsTheCiFixRunAsUnreadable() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS - 1);
            stubRedHead(1);
            when(githubClient.getPullRequest(REPOSITORY, 7)).thenReturn(githubHead(HEAD_SHA, null));
            when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenReturn(new GithubPullRequestFileListPayload(
                    List.of(file("src/menu.ts", HEAD_SHA)), true));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
            verify(agentConfigPathMatcher, never()).findAgentConfigPaths(any());
        }

        @Test
        void everyEntryOnTheHead_holdsOnTheAgentConfigurationPathsItNames() {
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 3);
            stubFiles(new GithubPullRequestFileListPayload(List.of(
                    new GithubPullRequestFilePayload("src/menu.ts", "src/nav.ts", "renamed", HEAD_SHA),
                    new GithubPullRequestFilePayload(AGENT_CONFIG_PATH, null, "added", HEAD_SHA),
                    new GithubPullRequestFilePayload("CLAUDE.md", null, GithubConstant.FILE_STATUS_REMOVED, BASE_SHA)),
                    true), List.of(AGENT_CONFIG_PATH, "CLAUDE.md"));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            assertArrayEquals(new String[] {AGENT_CONFIG_PATH, "CLAUDE.md"}, pullRequest.getHeldPaths());
            assertEquals(HEAD_SHA, pullRequest.getHeldHeadSha());
        }

        @Test
        void redHeadWithEveryRoundUsed_queuesNothingAndHandsTheTicketBack() {
            pullRequest.setCiRoundsUsed(MAX_CI_ROUNDS);
            stubRedHead(1);

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verify(githubClient, never()).listPullRequestFiles(anyString(), anyInt());
            assertEquals(AgentPullRequestCiState.RED, pullRequest.getCiState());
            assertEquals(MAX_CI_ROUNDS, pullRequest.getCiRoundsUsed());
            verify(agentRunTicketReporter).move(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID,
                    AgentPullRequestConstant.STATUSES_RESET_TO_TODO, AgentTicketStage.TODO);
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_CI_ROUNDS_USED, MAX_CI_ROUNDS, 7));
        }

        @Test
        void agentConfigurationInTheFiles_holdsTheCiFixRun() {
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 2);
            stubFiles(new GithubPullRequestFileListPayload(
                    List.of(file("src/menu.ts", HEAD_SHA), file(AGENT_CONFIG_PATH, HEAD_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            assertArrayEquals(new String[] {AGENT_CONFIG_PATH}, pullRequest.getHeldPaths());
            assertEquals(0, pullRequest.getCiRoundsUsed());
            verify(agentRunTicketReporter).comment(eq(ORGANIZATION_ID), eq(AGENT_USER_ID), eq(TICKET_ID),
                    contains(AGENT_CONFIG_PATH));
        }

        @Test
        void agentConfigDirectoryAsOneEntry_holdsTheCiFixRun() {
            // Arrange: a link named .claude that points at notes/, which holds the planted skill
            stubRedHead(1);
            GithubPullRequestFileListPayload files = new GithubPullRequestFileListPayload(List.of(
                    new GithubPullRequestFilePayload(".claude", null, "added", HEAD_SHA),
                    file("notes/skills/review/SKILL.md", HEAD_SHA)), true);
            stubHeadOnGithub(HEAD_SHA, 2);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenReturn(files);
            AgentConfigPathMatcher realMatcher = new AgentConfigPathMatcher();
            when(agentConfigPathMatcher.findAgentConfigPaths(files.files()))
                    .thenAnswer((InvocationOnMock invocation) -> realMatcher.findAgentConfigPaths(
                            invocation.getArgument(0)));

            // Act
            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            // Assert
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            assertArrayEquals(new String[] {".claude"}, pullRequest.getHeldPaths());
            assertEquals(0, pullRequest.getCiRoundsUsed());
        }

        @Test
        void fileListThatFailsToLoad_holdsTheCiFixRun() {
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 1);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenThrow(new IllegalStateException("GitHub 502"));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
        }

        @Test
        void fileListReadInPart_holdsTheCiFixRun() {
            stubRedHead(1);
            stubHeadOnGithub(HEAD_SHA, 1);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7))
                    .thenReturn(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", HEAD_SHA)), false));

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            assertHeldAsUnreadable();
            verify(agentConfigPathMatcher, never()).findAgentConfigPaths(any());
        }

        @Test
        void redelivery_queuesNoSecondRun() {
            stubRedHead(0);
            stubHeadOnGithub(HEAD_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", HEAD_SHA)), true), List.of());

            service.applyWorkflowRun(ORGANIZATION_ID, DELIVERY_ID, REPOSITORY, HEAD_SHA);

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
            assertEquals(0, pullRequest.getCiRoundsUsed());
        }

        @Test
        void forkRunFailedOnTheSameHead_queuesNothingAndKeepsWaiting() {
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
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verify(githubClient, never()).listPullRequestFiles(anyString(), anyInt());
            assertEquals(AgentPullRequestCiState.PENDING, pullRequest.getCiState());
            assertEquals(0, pullRequest.getCiRoundsUsed());
        }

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

        private void assertHeldAsUnreadable() {
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            assertEquals(0, pullRequest.getHeldPaths().length);
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID,
                    String.format(AgentPullRequestConstant.COMMENT_HELD_FILES_UNREADABLE, AgentRunKind.CI_FIX, 7,
                            String.format(AgentPullRequestConstant.HELD_ON_COMMIT, HEAD_SHA)));
        }

        /**
         * A PENDING head whose only workflow run failed, no run open on the ticket and no CI_FIX
         * run since the push; the delivery is recorded as first or as a redelivery.
         */
        private void stubRedHead(int inserted) {
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findIdsByHead(ORGANIZATION_ID, REPOSITORY, HEAD_SHA,
                    AgentPullRequestState.OPEN)).thenReturn(List.of(pullRequest.getId()));
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            when(githubClient.listWorkflowRuns(REPOSITORY, HEAD_SHA))
                    .thenReturn(List.of(workflowRun(HEAD_SHA, "completed", "failure")));
            if (pullRequest.getCiRoundsUsed() < MAX_CI_ROUNDS) {
                when(agentRunRepository.existsByTicketIdAndKindAndCreatedAtAfter(TICKET_ID, AgentRunKind.CI_FIX,
                        pullRequest.getHeadPushedAt())).thenReturn(false);
            }
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentPullRequestDeliveryRepository.insertIfAbsent(DELIVERY_ID, GithubConstant.EVENT_WORKFLOW_RUN, AT,
                    ORGANIZATION_ID, pullRequest.getId())).thenReturn(inserted);
            if (inserted == 1) {
                when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            }
        }
    }

    @Nested
    class QueuePendingFix {

        @Test
        void commentsSentDuringARun_queueAFixRunWithThem() {
            List<AgentReviewComment> comments = pendingComments();
            stubPendingFix();
            stubHeadOnGithub(HEAD_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", HEAD_SHA)), true), List.of());
            stubQueueable();

            service.queuePendingFix(pullRequest.getId());

            AgentRun queued = savedRun();
            assertEquals(AgentRunKind.FIX, queued.getKind());
            assertSame(comments, queued.getReviewComments());
            assertEquals(OWNER_USER_ID, queued.getSentByUserId());
            assertEquals(1, pullRequest.getFixRunsUsed());
            assertFalse(pullRequest.isFixPending());
            assertNull(pullRequest.getPendingReviewComments());
        }

        @Test
        void agentConfigurationInTheFiles_holdsTheFixRunAndKeepsTheComments() {
            List<AgentReviewComment> comments = pendingComments();
            stubPendingFix();
            stubHeadOnGithub(HEAD_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file(AGENT_CONFIG_PATH, HEAD_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));

            service.queuePendingFix(pullRequest.getId());

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentRunKind.FIX, pullRequest.getHeldRunKind());
            assertTrue(pullRequest.isFixPending());
            assertSame(comments, pullRequest.getPendingReviewComments());
            assertEquals(0, pullRequest.getFixRunsUsed());
        }

        // A push the webhook has not recorded yet: the run is queued on the head whose files were read.
        @Test
        void githubHeadAheadOfTheRecordedHead_queuesTheFixRunOnTheHeadWhoseFilesWereRead() {
            pendingComments();
            stubPendingFix();
            stubHeadOnGithub(OTHER_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", OTHER_SHA)), true), List.of());
            stubQueueable();

            service.queuePendingFix(pullRequest.getId());

            assertEquals(OTHER_SHA, savedRun().getClassifiedHeadSha(), "GitHub's head, not the recorded head");
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
        }

        @Test
        void githubHeadAheadOfTheRecordedHeadWithAgentConfiguration_holdsTheFixRunOnTheHeadWhoseFilesWereRead() {
            pendingComments();
            stubPendingFix();
            stubHeadOnGithub(OTHER_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file(AGENT_CONFIG_PATH, OTHER_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));

            service.queuePendingFix(pullRequest.getId());

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertEquals(AgentRunKind.FIX, pullRequest.getHeldRunKind());
            assertEquals(OTHER_SHA, pullRequest.getHeldHeadSha(), "GitHub's head, not the recorded head");
        }

        @Test
        void runStillOpen_queuesNothing() {
            pendingComments();
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            service.queuePendingFix(pullRequest.getId());

            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertTrue(pullRequest.isFixPending());
        }

        private List<AgentReviewComment> pendingComments() {
            List<AgentReviewComment> comments = List.of(new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT,
                    12L, "https://github.com/" + REPOSITORY + "/pull/7#discussion_r12", "reviewer-one", "src/menu.ts",
                    3, "Rename this"));
            pullRequest.setFixPending(true);
            pullRequest.setPendingReviewComments(comments);
            pullRequest.setPendingSentByUserId(OWNER_USER_ID);
            return comments;
        }

        private void stubPendingFix() {
            when(agentPullRequestRepository.findById(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
        }
    }

    @Nested
    class ReleaseHeldRun {

        private final User caller = User.builder().id(OWNER_USER_ID).build();

        @Test
        void callerNeitherAdminNorOwnerOfTheAgent_isRefusedBeforeAnyLockOrGithubRead() {
            holdCiFixOn(OTHER_SHA);
            when(agentPullRequestRepository.findFirstByTicketIdAndState(TICKET_ID, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(caller, ORGANIZATION_ID,
                    List.of(AGENT_USER_ID));

            assertSame(refused, assertThrows(ForbiddenException.class,
                    () -> service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID)));
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            verify(agentPullRequestRepository, never()).findByIdForUpdate(any());
            verifyNoInteractions(githubClient, transactionManager);
        }

        @Test
        void heldCiFixRun_queuesItAndClearsTheHold() {
            holdCiFixOn(HEAD_SHA);
            stubLocked();
            stubPlanApproved();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            stubQueueable();

            AgentRun released = service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID);

            assertEquals(AgentRunKind.CI_FIX, released.getKind());
            assertSame(released, savedRun());
            assertNull(pullRequest.getHeldRunKind());
            assertNull(pullRequest.getHeldPaths());
            assertNull(pullRequest.getHeldHeadSha());
            assertEquals(1, pullRequest.getCiRoundsUsed());
            // The person read the files of this head when the run was held, so they are not read again.
            verifyNoInteractions(githubClient);
        }

        @Test
        void headMovedAndTheNewHeadAddsAgentConfiguration_holdsAgainOnTheNewHeadAndQueuesNothing() {
            holdCiFixOn(OTHER_SHA);
            stubLocked();
            stubPlanApproved();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            stubHeadOnGithub(HEAD_SHA, 2);
            stubFiles(new GithubPullRequestFileListPayload(
                    List.of(file("src/menu.ts", HEAD_SHA), file(AGENT_CONFIG_PATH, HEAD_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));

            ConflictException refused = assertThrows(ConflictException.class,
                    () -> service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID));

            assertEquals("KAY_AGW_029", refused.getErrorCode());
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            assertArrayEquals(new String[] {AGENT_CONFIG_PATH}, pullRequest.getHeldPaths());
            assertEquals(HEAD_SHA, pullRequest.getHeldHeadSha());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            verify(agentRunTicketReporter).comment(eq(ORGANIZATION_ID), eq(AGENT_USER_ID), eq(TICKET_ID),
                    contains(AGENT_CONFIG_PATH));
        }

        // The refusal names what holds the run now, so the next release is a release of exactly that head,
        // which reads nothing again.
        @Test
        void heldAgainOnAMovedHead_refusalNamesTheHeadAndPathsAndTheNextReleaseOfThatHeadQueuesTheRun() {
            holdCiFixOn(OTHER_SHA);
            stubLocked();
            stubPlanApproved();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            stubHeadOnGithub(HEAD_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file(AGENT_CONFIG_PATH, HEAD_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));
            ConflictException refused = assertThrows(ConflictException.class,
                    () -> service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID));
            stubQueueable();

            AgentRun released = service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID);

            assertEquals("KAY_AGW_029", refused.getErrorCode());
            assertEquals(HEAD_SHA, refused.getErrorValues().get(AgentPullRequestConstant.FIELD_HELD_HEAD_SHA));
            assertEquals(List.of(AGENT_CONFIG_PATH),
                    refused.getErrorValues().get(AgentPullRequestConstant.FIELD_HELD_PATHS));
            assertEquals(AgentRunKind.CI_FIX, released.getKind());
            assertNull(pullRequest.getHeldHeadSha());
            verify(githubClient, times(1)).listPullRequestFiles(REPOSITORY, 7);
        }

        @Test
        void headMovedAndTheNewHeadIsClean_releasesTheRun() {
            holdCiFixOn(OTHER_SHA);
            stubLocked();
            stubPlanApproved();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            stubQueueable();
            stubHeadOnGithub(HEAD_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", HEAD_SHA)), true), List.of());

            AgentRun released = service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID);

            assertEquals(AgentRunKind.CI_FIX, released.getKind());
            assertSame(released, savedRun());
            assertNull(pullRequest.getHeldRunKind());
            assertNull(pullRequest.getHeldHeadSha());
            verify(githubClient).listPullRequestFiles(REPOSITORY, 7);
        }

        // The recheck reads a head no webhook recorded yet: the run is queued on that head, not the recorded one.
        @Test
        void githubHeadAheadOfTheRecordedHeadAndClean_releasesTheRunOnTheHeadWhoseFilesWereRead() {
            holdCiFixOn(OTHER_SHA);
            stubLocked();
            stubPlanApproved();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            stubQueueable();
            stubHeadOnGithub(UNRECORDED_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", UNRECORDED_SHA)), true),
                    List.of());

            AgentRun released = service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID);

            assertEquals(UNRECORDED_SHA, released.getClassifiedHeadSha(), "GitHub's head, not the recorded head");
            assertEquals(HEAD_SHA, pullRequest.getHeadSha());
            assertNull(pullRequest.getHeldRunKind());
        }

        @Test
        void githubHeadAheadOfTheRecordedHeadWithAgentConfiguration_holdsAgainOnTheHeadWhoseFilesWereRead() {
            holdCiFixOn(OTHER_SHA);
            stubLocked();
            stubPlanApproved();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            stubHeadOnGithub(UNRECORDED_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file(AGENT_CONFIG_PATH, UNRECORDED_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));

            ConflictException refused = assertThrows(ConflictException.class,
                    () -> service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID));

            assertEquals("KAY_AGW_029", refused.getErrorCode());
            assertEquals(UNRECORDED_SHA, pullRequest.getHeldHeadSha(), "GitHub's head, not the recorded head");
            assertEquals(UNRECORDED_SHA, refused.getErrorValues().get(AgentPullRequestConstant.FIELD_HELD_HEAD_SHA));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        @Test
        void planNoLongerApproved_isRefusedAndKeepsTheHold() {
            holdCiFixOn(HEAD_SHA);
            stubLocked();
            when(agentPlanReader.findApproved(pullRequest.getPlanId())).thenReturn(Optional.empty());
            when(agentRunValidator.nothingToRetry(TICKET_ID)).thenReturn(
                    new ConflictException(ExceptionDomainKayaError.AGW_RUN_NOTHING_TO_RETRY, Map.of()));

            ConflictException refused = assertThrows(ConflictException.class,
                    () -> service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID));

            assertEquals("KAY_AGW_023", refused.getErrorCode());
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        @Test
        void heldFixRun_queuesItWithThePendingComments() {
            List<AgentReviewComment> comments = List.of(new AgentReviewComment(AgentReviewCommentKind.ISSUE_COMMENT,
                    12L, "u", "reviewer-one", null, null, "Rename this"));
            pullRequest.setHeldRunKind(AgentRunKind.FIX);
            pullRequest.setHeldPaths(new String[] {AGENT_CONFIG_PATH});
            pullRequest.setHeldHeadSha(HEAD_SHA);
            pullRequest.setFixPending(true);
            pullRequest.setPendingReviewComments(comments);
            stubLocked();
            stubPlanApproved();
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            stubQueueable();

            AgentRun released = service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID);

            assertEquals(AgentRunKind.FIX, released.getKind());
            assertSame(comments, released.getReviewComments());
            assertNull(pullRequest.getHeldRunKind());
            assertFalse(pullRequest.isFixPending());
        }

        @Test
        void nothingHeld_isRefusedAndQueuesNothing() {
            stubLocked();

            assertThrows(ConflictException.class, () -> service.releaseHeldRun(caller, ORGANIZATION_ID, TICKET_ID));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        /** A CI_FIX run held on the given head because an earlier head changed agent configuration. */
        private void holdCiFixOn(String heldHeadSha) {
            pullRequest.setCiState(AgentPullRequestCiState.RED);
            pullRequest.setHeldRunKind(AgentRunKind.CI_FIX);
            pullRequest.setHeldPaths(new String[] {".agents/rules/core.md"});
            pullRequest.setHeldHeadSha(heldHeadSha);
        }

        private void stubPlanApproved() {
            when(agentPlanReader.findApproved(pullRequest.getPlanId())).thenReturn(Optional.of(new AgentPlanVersionView(
                    AgentPlanVersion.builder().id(pullRequest.getPlanId()).build(), "1. Fix it.", "a".repeat(64),
                    PlanReviewState.APPROVED, null, List.of())));
        }

        private void stubLocked() {
            when(agentPullRequestRepository.findFirstByTicketIdAndState(TICKET_ID, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(pullRequest));
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
        }
    }

    @Nested
    class SendReview {

        private final User caller = User.builder().id(OWNER_USER_ID).build();
        private final UUID boardId = UUID.randomUUID();
        private final AgentReviewComment first = new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT, 11L,
                "https://github.com/" + REPOSITORY + "/pull/7#discussion_r11", "reviewer-one", "src/menu.ts", null,
                "Rename this");
        private final AgentReviewComment second = new AgentReviewComment(AgentReviewCommentKind.ISSUE_COMMENT, 12L,
                "https://github.com/" + REPOSITORY + "/pull/7#issuecomment-12", "reviewer-two", null, null,
                "And add a test");

        @Test
        void agentCaller_isRefusedBeforeAnyRead() {
            ForbiddenException refused = new ForbiddenException(ExceptionDomainAgentError.SEC_AGENT_ACTION_REFUSED);
            doThrow(refused).when(agentValidator).ensureCallerIsNotAgent(caller, AgentConstant.ACTION_AGENT_RUN_CONTROL);

            assertSame(refused, assertThrows(ForbiddenException.class, () -> send(first)));
            verifyNoInteractions(userAccessHelper, agentTicketLock, githubClient, countingReviewComments);
        }

        @Test
        void callerNeitherAdminNorAgentOwner_isRefusedBeforeGithubIsRead() {
            stubTicket(AgentTicketStage.IN_REVIEW);
            when(agentPullRequestRepository.findFirstByTicketIdAndState(TICKET_ID, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(pullRequest));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
            ForbiddenException refused = new ForbiddenException(ExceptionSecurityError.INCORRECT_ROLE);
            doThrow(refused).when(userAccessHelper).requireAdminOrAgentOwner(caller, ORGANIZATION_ID,
                    List.of(AGENT_USER_ID));

            assertSame(refused, assertThrows(ForbiddenException.class, () -> send(first)));
            verifyNoInteractions(agentTicketLock, githubClient, countingReviewComments);
        }

        @Test
        void ticketOnAnotherBoard_isNotFound() {
            when(agentTicketQueryService.findLive(TICKET_ID)).thenReturn(Optional.of(ticket(UUID.randomUUID(),
                    AgentTicketStage.IN_REVIEW)));
            NotFoundException missing = new NotFoundException(ExceptionDomainKayaError.AGW_TICKET_NOT_FOUND, Map.of());
            when(agentRunValidator.ticketNotInBoard(boardId, TICKET_ID)).thenReturn(missing);

            assertSame(missing, assertThrows(NotFoundException.class, () -> send(first)));
            verifyNoInteractions(githubClient, countingReviewComments);
        }

        @Test
        void noOpenPullRequest_isNotFound() {
            stubTicket(AgentTicketStage.IN_REVIEW);
            when(agentPullRequestRepository.findFirstByTicketIdAndState(TICKET_ID, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.empty());

            NotFoundException refused = assertThrows(NotFoundException.class, () -> send(first));

            assertEquals("KAY_AGW_014", refused.getErrorCode());
            verifyNoInteractions(githubClient, countingReviewComments);
        }

        @Test
        void githubNotConnected_isNotFound() {
            stubTicket(AgentTicketStage.IN_REVIEW);
            stubOpen();
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(false);

            NotFoundException refused = assertThrows(NotFoundException.class, () -> send(first));

            assertEquals("KAY_AGW_040", refused.getErrorCode());
            verifyNoInteractions(countingReviewComments);
        }

        @Test
        void doneTicket_isRefusedBeforeGithubIsRead() {
            stubTicket(AgentTicketStage.DONE);
            stubOpen();
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            ConflictException done = new ConflictException(ExceptionDomainKayaError.AGW_TICKET_DONE, Map.of());
            when(agentRunValidator.ticketDone(TICKET_ID)).thenReturn(done);

            assertSame(done, assertThrows(ConflictException.class, () -> send(first)));
            verifyNoInteractions(countingReviewComments);
        }

        @Test
        void fixRunsUsedUp_isRefusedBeforeGithubIsRead() {
            stubTicket(AgentTicketStage.IN_REVIEW);
            pullRequest.setFixRunsUsed(new AgentPullRequestProperties().getMaxFixRuns());
            stubOpen();
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            ConflictException used = new ConflictException(
                    ExceptionDomainKayaError.AGW_PULL_REQUEST_FIX_RUNS_USED, Map.of());
            when(agentRunValidator.fixRunsUsed(TICKET_ID, new AgentPullRequestProperties().getMaxFixRuns()))
                    .thenReturn(used);

            assertSame(used, assertThrows(ConflictException.class, () -> send(first)));
            verifyNoInteractions(countingReviewComments);
        }

        @Test
        void commentThatIsNotCounting_isRefusedAndStoresNothing() {
            stubReadable();
            AgentReviewComment unknown = new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT, 99L,
                    "https://github.com/" + REPOSITORY + "/pull/7#discussion_r99", "reviewer-one", "src/menu.ts", null,
                    "Already sent");
            ValidationException notCounting = new ValidationException(
                    ExceptionDomainKayaError.AGW_REVIEW_COMMENT_NOT_COUNTING, Map.of());
            when(agentRunValidator.commentNotCounting(TICKET_ID, AgentReviewCommentKind.REVIEW_COMMENT, 99L))
                    .thenReturn(notCounting);

            assertSame(notCounting, assertThrows(ValidationException.class, () -> send(first, unknown)));
            verify(agentPullRequestRepository, never()).findByIdForUpdate(any());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        // Reviews, diff comments and conversation comments are GitHub lists with IDs of their own, so one ID may
        // name a comment in two of them; the send takes only the comment of the kind the person picked.
        @Test
        void twoCommentsOfDifferentKindsWithTheSameId_sendsOnlyTheNamedOne() {
            AgentReviewComment review = new AgentReviewComment(AgentReviewCommentKind.REVIEW, first.id(),
                    "https://github.com/" + REPOSITORY + "/pull/7#pullrequestreview-11", "reviewer-two", null, null,
                    "Split this method");
            stubTicket(AgentTicketStage.IN_REVIEW);
            stubOpen();
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(countingReviewComments.read(pullRequest)).thenReturn(List.of(first, review, second));
            stubQueueable();
            stubLocked(AgentTicketStage.IN_REVIEW);

            AgentReviewSendResponse response = send(review);

            assertEquals(List.of(review), savedRun().getReviewComments());
            assertEquals(1, response.commentCount());
        }

        @Test
        void idOfACountingCommentNamedWithAnotherKind_isRefusedAndStoresNothing() {
            stubReadable();
            AgentReviewComment asConversation = new AgentReviewComment(AgentReviewCommentKind.ISSUE_COMMENT, first.id(),
                    first.url(), first.authorLogin(), null, null, first.body());
            ValidationException notCounting = new ValidationException(
                    ExceptionDomainKayaError.AGW_REVIEW_COMMENT_NOT_COUNTING, Map.of());
            when(agentRunValidator.commentNotCounting(TICKET_ID, AgentReviewCommentKind.ISSUE_COMMENT, first.id()))
                    .thenReturn(notCounting);

            assertSame(notCounting, assertThrows(ValidationException.class, () -> send(asConversation)));
            verify(agentPullRequestRepository, never()).findByIdForUpdate(any());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        // The agent reads the review in the order it was written, whatever order the person picked it in.
        @Test
        void noOpenRun_queuesAFixRunWithTheCommentsAsRead() {
            stubReadable();
            // The ticket the queue reads is the board's ticket the lock reads, so it is stubbed last.
            stubQueueable();
            stubLocked(AgentTicketStage.IN_REVIEW);
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(false);
            AgentRunResponse mapped = new AgentRunResponse(UUID.randomUUID(), TICKET_ID, AGENT_USER_ID, null,
                    AgentRunKind.FIX, AgentRunState.QUEUED, null, null, null, false, null, AT, null, null, null, null, null);
            when(agentRunMapper.toResponse(any(AgentRun.class), any(), any())).thenReturn(mapped);

            AgentReviewSendResponse response = send(second, first, second);

            AgentRun queued = savedRun();
            assertEquals(AgentRunKind.FIX, queued.getKind());
            assertEquals(List.of(first, second), queued.getReviewComments());
            assertEquals(OWNER_USER_ID, queued.getSentByUserId());
            assertNull(queued.getClassifiedHeadSha(), "no head's files were read, so the fire reads them");
            assertEquals(1, pullRequest.getFixRunsUsed());
            assertFalse(response.fixPending());
            assertSame(mapped, response.run());
            assertEquals(2, response.commentCount());
            verify(applicationEventPublisher).publishEvent(new AgentRunFireRequestedEvent(ORGANIZATION_ID,
                    AGENT_USER_ID));
            InOrder locks = inOrder(agentPullRequestRepository, agentTicketLock);
            locks.verify(agentPullRequestRepository).findByIdForUpdate(pullRequest.getId());
            locks.verify(agentTicketLock).lock(any(), eq(TICKET_ID));
            verify(githubClient, never()).getPullRequest(anyString(), anyInt());
        }

        // CI never holds a green pull request, so its files were never checked for agent configuration;
        // the run the send queues reads them before it fires and is held there, where a person sees the paths.
        // GitHub already names the head at the send, so a send that bound the run to that head would let the
        // fire skip reading its files.
        @Test
        void noOpenRunAndAgentConfigurationOnTheHead_holdsTheSentRunAtTheFire() {
            pullRequest.setCiState(AgentPullRequestCiState.GREEN);
            stubHeadOnGithub(HEAD_SHA, 2);
            stubReadable();
            stubQueueable();
            stubLocked(AgentTicketStage.IN_REVIEW);
            send(first, second);
            AgentRun queued = savedRun();
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", HEAD_SHA),
                    file(AGENT_CONFIG_PATH, HEAD_SHA)), true), List.of(AGENT_CONFIG_PATH));
            when(agentRunRepository.end(queued.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_HELD_BEFORE_FIRE, null, AgentRunConstant.QUEUED_STATES, AT))
                    .thenReturn(1);

            boolean held = service.holdBeforeFire(queued);

            assertTrue(held, "the sent run never reaches a session on a head that changes agent configuration");
            assertEquals(AgentRunKind.FIX, pullRequest.getHeldRunKind());
            assertEquals(HEAD_SHA, pullRequest.getHeldHeadSha());
            assertArrayEquals(new String[] {AGENT_CONFIG_PATH}, pullRequest.getHeldPaths());
            assertEquals(0, pullRequest.getFixRunsUsed(), "a run that never ran gives its fix run back");
            assertTrue(pullRequest.isFixPending());
            assertEquals(List.of(first, second), pullRequest.getPendingReviewComments());
            assertEquals(OWNER_USER_ID, pullRequest.getPendingSentByUserId());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID, String.format(
                    AgentPullRequestConstant.COMMENT_HELD_AGENT_CONFIG, AgentRunKind.FIX, 7,
                    String.format(AgentPullRequestConstant.HELD_ON_COMMIT, HEAD_SHA), AGENT_CONFIG_PATH));
        }

        @Test
        void openRun_keepsTheCommentsOnThePullRequestUntilItEnds() {
            stubReadable();
            stubLocked(AgentTicketStage.IN_PROGRESS);
            when(agentRunRepository.existsByTicketIdAndStateIn(TICKET_ID, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);

            AgentReviewSendResponse response = send(first);

            assertTrue(response.fixPending());
            assertNull(response.run());
            assertEquals(1, response.commentCount());
            assertTrue(pullRequest.isFixPending());
            assertEquals(List.of(first), pullRequest.getPendingReviewComments());
            assertEquals(OWNER_USER_ID, pullRequest.getPendingSentByUserId());
            assertEquals(0, pullRequest.getFixRunsUsed());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        // The send dialog showed the held paths of the held head, so the run skips a second hold on that head.
        @Test
        void heldRun_isReleasedOnTheHeadItWasHeldOn() {
            holdCiFixOn(HEAD_SHA);
            stubReadable();
            stubQueueable();
            stubLocked(AgentTicketStage.IN_REVIEW);

            sendNamingHeldHead(HEAD_SHA.toUpperCase(), first);

            AgentRun queued = savedRun();
            assertEquals(AgentRunKind.FIX, queued.getKind());
            assertEquals(HEAD_SHA, queued.getClassifiedHeadSha());
            assertNull(pullRequest.getHeldRunKind());
            assertNull(pullRequest.getHeldPaths());
            assertNull(pullRequest.getHeldHeadSha());
        }

        // A push held the run again on a newer head after the panel loaded; its paths were never shown.
        @Test
        void heldRunOnAnotherHeadThanTheSendNames_isRefusedAndKeepsTheHold() {
            holdCiFixOn(OTHER_SHA);
            stubReadable();
            stubLocked(AgentTicketStage.IN_REVIEW);

            ConflictException refused = assertThrows(ConflictException.class,
                    () -> sendNamingHeldHead(HEAD_SHA, first));

            assertHeldOnOtherHeadRefusal(refused, OTHER_SHA);
        }

        // The panel loaded before the hold, so the person never saw the paths that hold the run.
        @Test
        void runHeldAfterThePanelLoaded_isRefusedAndKeepsTheHold() {
            holdCiFixOn(HEAD_SHA);
            stubReadable();
            stubLocked(AgentTicketStage.IN_REVIEW);

            ConflictException refused = assertThrows(ConflictException.class, () -> send(first));

            assertHeldOnOtherHeadRefusal(refused, HEAD_SHA);
        }

        // A panel that showed a hold released since sends its head; nothing is held, so nothing is released.
        @Test
        void noHeldRun_ignoresTheNamedHeldHeadAndQueuesTheFixRun() {
            stubReadable();
            stubQueueable();
            stubLocked(AgentTicketStage.IN_REVIEW);

            AgentReviewSendResponse response = sendNamingHeldHead(OTHER_SHA, first);

            assertFalse(response.fixPending());
            AgentRun queued = savedRun();
            assertEquals(AgentRunKind.FIX, queued.getKind());
            assertNull(queued.getClassifiedHeadSha(), "the named head is not a head whose files were read");
        }

        // Two people sent at once; the first send's FIX run already serves comments this send read.
        @Test
        void fixRunQueuedByAnotherSendWhileTheCommentsWereRead_isRefusedAndStoresNothing() {
            stubReadable();
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentTicketLock.lock(any(), eq(TICKET_ID))).thenReturn(true);
            when(agentRunRepository.findLatestServedCreatedAt(TICKET_ID, AgentRunKind.FIX, AgentRunState.QUEUED))
                    .thenReturn(Optional.empty(), Optional.of(AT));

            ConflictException refused = assertThrows(ConflictException.class, () -> send(first, second));

            assertEquals("KAY_AGW_037", refused.getErrorCode());
            assertEquals(TICKET_ID.toString(), refused.getErrorValues().get(AgentPullRequestConstant.FIELD_TICKET_ID));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertFalse(pullRequest.isFixPending(), "the comments do not wait for the other send's run either");
            assertNull(pullRequest.getPendingReviewComments());
            assertEquals(0, pullRequest.getFixRunsUsed());
            InOrder reads = inOrder(agentRunRepository, countingReviewComments, agentPullRequestRepository);
            reads.verify(agentRunRepository).findLatestServedCreatedAt(TICKET_ID, AgentRunKind.FIX,
                    AgentRunState.QUEUED);
            reads.verify(countingReviewComments).read(pullRequest);
            reads.verify(agentPullRequestRepository).findByIdForUpdate(pullRequest.getId());
            reads.verify(agentRunRepository).findLatestServedCreatedAt(TICKET_ID, AgentRunKind.FIX,
                    AgentRunState.QUEUED);
        }

        // A FIX run served earlier comments before the panel loaded; the boundary is unchanged, so the send goes on.
        @Test
        void fixRunServedBeforeTheCommentsWereRead_queuesTheFixRun() {
            stubReadable();
            stubQueueable();
            stubLocked(AgentTicketStage.IN_REVIEW);
            when(agentRunRepository.findLatestServedCreatedAt(TICKET_ID, AgentRunKind.FIX, AgentRunState.QUEUED))
                    .thenReturn(Optional.of(AT));

            AgentReviewSendResponse response = send(first);

            assertFalse(response.fixPending());
            assertEquals(List.of(first), savedRun().getReviewComments());
        }

        @Test
        void ticketDoneWhileGithubWasRead_isRefusedUnderTheLock() {
            stubReadable();
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentTicketQueryService.findLive(TICKET_ID)).thenReturn(
                    Optional.of(ticket(boardId, AgentTicketStage.IN_REVIEW)),
                    Optional.of(ticket(boardId, AgentTicketStage.DONE)));
            ConflictException done = new ConflictException(ExceptionDomainKayaError.AGW_TICKET_DONE, Map.of());
            when(agentRunValidator.ticketDone(TICKET_ID)).thenReturn(done);

            assertSame(done, assertThrows(ConflictException.class, () -> send(first)));
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
            assertFalse(pullRequest.isFixPending());
        }

        @Test
        void agentThatCannotBeFired_isRefused() {
            stubReadable();
            stubLocked(AgentTicketStage.IN_REVIEW);
            when(agentRoutineService.findFiringOwner(ORGANIZATION_ID, AGENT_USER_ID)).thenReturn(Optional.empty());

            ConflictException refused = assertThrows(ConflictException.class, () -> send(first));

            assertEquals("KAY_AGW_028", refused.getErrorCode());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        private AgentReviewSendResponse send(AgentReviewComment... comments) {
            return sendNamingHeldHead(null, comments);
        }

        /** Sends the comments named as the panel names them: by their kind and ID. */
        private AgentReviewSendResponse sendNamingHeldHead(String heldHeadSha, AgentReviewComment... comments) {
            List<AgentReviewSendCommentRequest> named = Arrays.stream(comments)
                    .map((AgentReviewComment comment) ->
                            new AgentReviewSendCommentRequest(comment.kind(), comment.id()))
                    .toList();
            return service.sendReview(caller, ORGANIZATION_ID, boardId, TICKET_ID,
                    new AgentReviewSendRequest(named, heldHeadSha));
        }

        private void holdCiFixOn(String heldHeadSha) {
            pullRequest.setHeldRunKind(AgentRunKind.CI_FIX);
            pullRequest.setHeldPaths(new String[] {AGENT_CONFIG_PATH});
            pullRequest.setHeldHeadSha(heldHeadSha);
        }

        /** The refusal names the held head and paths, and the hold and the fix runs stay as they were. */
        private void assertHeldOnOtherHeadRefusal(ConflictException refused, String heldHeadSha) {
            assertEquals("KAY_AGW_036", refused.getErrorCode());
            assertEquals(heldHeadSha, refused.getErrorValues().get(AgentPullRequestConstant.FIELD_HELD_HEAD_SHA));
            assertEquals(List.of(AGENT_CONFIG_PATH),
                    refused.getErrorValues().get(AgentPullRequestConstant.FIELD_HELD_PATHS));
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            assertEquals(heldHeadSha, pullRequest.getHeldHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            assertFalse(pullRequest.isFixPending());
            verify(agentRunRepository, never()).saveAndFlush(any(AgentRun.class));
        }

        private AgentTicket ticket(UUID onBoardId, AgentTicketStage status) {
            return AgentTicket.builder().id(TICKET_ID).stage(status).boardId(onBoardId)
                    .organizationId(ORGANIZATION_ID).build();
        }

        private void stubTicket(AgentTicketStage status) {
            when(agentTicketQueryService.findLive(TICKET_ID)).thenReturn(Optional.of(ticket(boardId, status)));
        }

        private void stubOpen() {
            when(agentPullRequestRepository.findFirstByTicketIdAndState(TICKET_ID, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(pullRequest));
        }

        /** An open pull request on a connected organization whose counting comments are the two above. */
        private void stubReadable() {
            stubTicket(AgentTicketStage.IN_REVIEW);
            stubOpen();
            when(githubClient.isEnabledFor(ORGANIZATION_ID)).thenReturn(true);
            when(countingReviewComments.read(pullRequest)).thenReturn(List.of(first, second));
        }

        private void stubLocked(AgentTicketStage status) {
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(agentTicketLock.lock(any(), eq(TICKET_ID))).thenReturn(true);
            when(agentTicketQueryService.findLive(TICKET_ID)).thenReturn(Optional.of(ticket(boardId, status)));
            when(agentRunRepository.findById(openingRun.getId())).thenReturn(Optional.of(openingRun));
        }
    }

    @Nested
    class HoldBeforeFire {

        // A push after the queueing that adds agent configuration never reaches a session.
        @Test
        void headMovedAndTheNewHeadAddsAgentConfiguration_holdsTheRunInsteadOfFiringIt() {
            AgentRun ciFix = queuedFixRun(AgentRunKind.CI_FIX);
            pullRequest.setCiRoundsUsed(1);
            stubOpen();
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            stubHeadOnGithub(OTHER_SHA, 2);
            stubFiles(new GithubPullRequestFileListPayload(
                    List.of(file("src/menu.ts", OTHER_SHA), file(AGENT_CONFIG_PATH, OTHER_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));
            when(agentRunRepository.end(ciFix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_HELD_BEFORE_FIRE, null, AgentRunConstant.QUEUED_STATES, AT))
                    .thenReturn(1);

            boolean held = service.holdBeforeFire(ciFix);

            assertTrue(held);
            assertEquals(AgentRunKind.CI_FIX, pullRequest.getHeldRunKind());
            assertEquals(OTHER_SHA, pullRequest.getHeldHeadSha());
            assertArrayEquals(new String[] {AGENT_CONFIG_PATH}, pullRequest.getHeldPaths());
            assertEquals(0, pullRequest.getCiRoundsUsed(), "a run that never ran gives its round back");
            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(TICKET_ID));
            order.verify(agentRunRepository).end(ciFix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_HELD_BEFORE_FIRE, null, AgentRunConstant.QUEUED_STATES, AT);
            // The comment names the commit, so the member reads the diff of the head a release lets through.
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID, String.format(
                    AgentPullRequestConstant.COMMENT_HELD_AGENT_CONFIG, AgentRunKind.CI_FIX, 7,
                    String.format(AgentPullRequestConstant.HELD_ON_COMMIT, OTHER_SHA), AGENT_CONFIG_PATH));
            verify(agentRunRepository, never()).recordClassifiedHead(any(), any(), any());
        }

        // The row was read before GitHub; a merge committed during the reads must not be written back as open.
        @Test
        void pullRequestMergedWhileGithubWasRead_endsTheRunAndWritesNoHold() {
            AgentRun ciFix = queuedFixRun(AgentRunKind.CI_FIX);
            pullRequest.setCiRoundsUsed(1);
            stubOpen();
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            doAnswer((InvocationOnMock invocation) -> {
                invocation.<AgentPullRequest>getArgument(0).setState(AgentPullRequestState.MERGED);
                return null;
            }).when(entityManager).refresh(pullRequest);
            stubHeadOnGithub(OTHER_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file(AGENT_CONFIG_PATH, OTHER_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));
            when(agentRunRepository.end(ciFix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_PULL_REQUEST_ENDED, null, AgentRunConstant.QUEUED_STATES, AT))
                    .thenReturn(1);

            boolean held = service.holdBeforeFire(ciFix);

            assertTrue(held, "the run is not fired on the head whose files held it");
            assertEquals(AgentPullRequestState.MERGED, pullRequest.getState());
            assertNull(pullRequest.getHeldRunKind());
            assertEquals(1, pullRequest.getCiRoundsUsed());
            verify(agentRunTicketReporter, never()).comment(any(), any(), any(), anyString());
        }

        // A merge does not cancel the ticket's open runs, so a fix run queued before it is still waiting.
        @Test
        void pullRequestMergedBeforeTheFire_endsTheRunWithoutReadingGithubOrHoldingIt() {
            AgentRun ciFix = queuedFixRun(AgentRunKind.CI_FIX);
            when(agentPullRequestRepository.findFirstByTicketIdAndState(TICKET_ID, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.empty());
            when(agentRunRepository.end(ciFix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_PULL_REQUEST_ENDED, null, AgentRunConstant.QUEUED_STATES, AT))
                    .thenReturn(1);

            boolean held = service.holdBeforeFire(ciFix);

            assertTrue(held, "a fix run without an open pull request is never fired");
            InOrder order = inOrder(agentTicketLock, agentRunRepository);
            order.verify(agentTicketLock).lock(any(), eq(TICKET_ID));
            order.verify(agentRunRepository).end(ciFix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_PULL_REQUEST_ENDED, null, AgentRunConstant.QUEUED_STATES, AT);
            verifyNoInteractions(githubClient, agentRunTicketReporter);
            verify(agentPullRequestRepository, never()).findByIdForUpdate(any());
            verify(agentRunRepository, never()).recordClassifiedHead(any(), any(), any());
        }

        // The close's own cancel ended the run meanwhile; the end changes nothing and the fire is still skipped.
        @Test
        void pullRequestClosedAndTheRunEndedMeanwhile_firesNothing() {
            AgentRun fix = queuedFixRun(AgentRunKind.FIX);
            when(agentPullRequestRepository.findFirstByTicketIdAndState(TICKET_ID, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.empty());
            when(agentRunRepository.end(fix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_PULL_REQUEST_ENDED, null, AgentRunConstant.QUEUED_STATES, AT))
                    .thenReturn(0);

            boolean held = service.holdBeforeFire(fix);

            assertTrue(held);
            verify(agentTicketLock).lock(any(), eq(TICKET_ID));
            verifyNoInteractions(githubClient, agentRunTicketReporter);
        }

        // The run was queued on GitHub's clean head; a push back to the recorded head brings agent
        // configuration with it, and that head's files were never read, so the fire reads them.
        @Test
        void headBackOnTheRecordedHeadWithAgentConfiguration_readsItsFilesAndHoldsTheRun() {
            AgentRun ciFix = queuedFixRun(AgentRunKind.CI_FIX);
            ciFix.setClassifiedHeadSha(OTHER_SHA);
            pullRequest.setCiRoundsUsed(1);
            stubOpen();
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            stubHeadOnGithub(HEAD_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file(AGENT_CONFIG_PATH, HEAD_SHA)), true),
                    List.of(AGENT_CONFIG_PATH));
            when(agentRunRepository.end(ciFix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_HELD_BEFORE_FIRE, null, AgentRunConstant.QUEUED_STATES, AT))
                    .thenReturn(1);

            boolean held = service.holdBeforeFire(ciFix);

            assertTrue(held);
            assertEquals(HEAD_SHA, pullRequest.getHeldHeadSha());
            assertArrayEquals(new String[] {AGENT_CONFIG_PATH}, pullRequest.getHeldPaths());
            verify(githubClient).listPullRequestFiles(REPOSITORY, 7);
        }

        // GitHub lists at most 3000 files; a list cut there may hide agent configuration.
        @Test
        void headMovedAndItsFileListIsCut_holdsTheRunAsUnreadable() {
            AgentRun fix = queuedFixRun(AgentRunKind.FIX);
            pullRequest.setFixRunsUsed(1);
            stubOpen();
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            stubHeadOnGithub(OTHER_SHA, 1);
            when(githubClient.listPullRequestFiles(REPOSITORY, 7))
                    .thenReturn(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", OTHER_SHA)), false));
            when(agentRunRepository.end(fix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_HELD_BEFORE_FIRE, null, AgentRunConstant.QUEUED_STATES, AT))
                    .thenReturn(1);

            boolean held = service.holdBeforeFire(fix);

            assertTrue(held);
            assertEquals(AgentRunKind.FIX, pullRequest.getHeldRunKind());
            assertEquals(OTHER_SHA, pullRequest.getHeldHeadSha());
            assertEquals(0, pullRequest.getHeldPaths().length);
            verify(agentRunRepository, never()).recordClassifiedHead(any(), any(), any());
        }

        @Test
        void headUnchanged_firesWithoutReadingTheFiles() {
            AgentRun ciFix = queuedFixRun(AgentRunKind.CI_FIX);
            stubOpen();
            stubHeadOnGithub(HEAD_SHA, 1);

            boolean held = service.holdBeforeFire(ciFix);

            assertFalse(held);
            assertNull(pullRequest.getHeldRunKind());
            verify(githubClient, never()).listPullRequestFiles(anyString(), anyInt());
            verify(agentPullRequestRepository, never()).findByIdForUpdate(any());
            verify(agentRunRepository, never()).recordClassifiedHead(any(), any(), any());
        }

        // The brief serves the recorded head, so the session checks out the commit whose files were read.
        @Test
        void headMovedAndTheNewHeadIsClean_recordsItAsTheRunsHeadAndFires() {
            AgentRun fix = queuedFixRun(AgentRunKind.FIX);
            stubOpen();
            stubHeadOnGithub(OTHER_SHA, 1);
            stubFiles(new GithubPullRequestFileListPayload(List.of(file("src/menu.ts", OTHER_SHA)), true), List.of());

            boolean held = service.holdBeforeFire(fix);

            assertFalse(held);
            verify(agentRunRepository).recordClassifiedHead(fix.getId(), OTHER_SHA, AgentRunState.QUEUED);
            assertNull(pullRequest.getHeldRunKind());
        }

        // The release queues a FIX run from the pending fix, so a held FIX run hands its comments back to it.
        @Test
        void fixRunHeldOnAnUnreadableHead_givesItsReviewCommentsBackToThePendingFix() {
            AgentRun fix = queuedFixRun(AgentRunKind.FIX);
            List<AgentReviewComment> comments = List.of(new AgentReviewComment(AgentReviewCommentKind.REVIEW_COMMENT,
                    12L, "https://github.com/" + REPOSITORY + "/pull/7#discussion_r12", "reviewer-one", "src/menu.ts",
                    3, "Rename it"));
            fix.setReviewComments(comments);
            fix.setSentByUserId(OWNER_USER_ID);
            pullRequest.setFixRunsUsed(1);
            stubOpen();
            when(agentPullRequestRepository.findByIdForUpdate(pullRequest.getId())).thenReturn(Optional.of(pullRequest));
            when(githubClient.getPullRequest(REPOSITORY, 7)).thenThrow(new IllegalStateException("GitHub is down"));
            when(agentRunRepository.end(fix.getId(), AgentRunState.CANCELLED,
                    AgentPullRequestConstant.REASON_HELD_BEFORE_FIRE, null, AgentRunConstant.QUEUED_STATES, AT))
                    .thenReturn(1);

            boolean held = service.holdBeforeFire(fix);

            assertTrue(held);
            assertEquals(AgentRunKind.FIX, pullRequest.getHeldRunKind());
            assertNull(pullRequest.getHeldHeadSha());
            assertEquals(0, pullRequest.getFixRunsUsed());
            assertTrue(pullRequest.isFixPending());
            assertEquals(comments, pullRequest.getPendingReviewComments());
            assertEquals(OWNER_USER_ID, pullRequest.getPendingSentByUserId());
            verify(githubClient, never()).listPullRequestFiles(anyString(), anyInt());
            verify(agentRunTicketReporter).comment(ORGANIZATION_ID, AGENT_USER_ID, TICKET_ID, String.format(
                    AgentPullRequestConstant.COMMENT_HELD_FILES_UNREADABLE, AgentRunKind.FIX, 7,
                    AgentPullRequestConstant.HELD_ON_UNREAD_HEAD));
        }

        /** A fix run queued on the pull request's recorded head, about to be claimed for a fire. */
        private AgentRun queuedFixRun(AgentRunKind kind) {
            AgentRun run = run(ORGANIZATION_ID, TICKET_ID, AGENT_USER_ID, kind, AgentRunState.QUEUED);
            run.setClassifiedHeadSha(HEAD_SHA);
            return run;
        }

        private void stubOpen() {
            when(agentPullRequestRepository.findFirstByTicketIdAndState(TICKET_ID, AgentPullRequestState.OPEN))
                    .thenReturn(Optional.of(pullRequest));
        }

    }

    // ── Shared stubs ────────────────────────────────────────────────────────

    private void stubHeadOnGithub(String headSha, int changedFiles) {
        when(githubClient.getPullRequest(REPOSITORY, 7)).thenReturn(githubHead(headSha, changedFiles));
    }

    /** The pull request as GitHub answers it, on the given head and counting the given changed files. */
    private static Optional<GithubPullRequestPayload> githubHead(String headSha, Integer changedFiles) {
        return Optional.of(new GithubPullRequestPayload(7, "Build", GithubPullRequestState.OPEN, "agent-bot", AT, null,
                "claude/loop", "main", headSha, REPOSITORY, changedFiles));
    }

    private void stubFiles(GithubPullRequestFileListPayload files, List<String> agentConfigPaths) {
        when(githubClient.listPullRequestFiles(REPOSITORY, 7)).thenReturn(files);
        when(agentConfigPathMatcher.findAgentConfigPaths(files.files())).thenReturn(agentConfigPaths);
    }

    /** An open ticket and an agent whose owner may fire it; the stored run gets an id. */
    private void stubQueueable() {
        when(agentTicketQueryService.findLive(TICKET_ID))
                .thenReturn(Optional.of(AgentTicket.builder().id(TICKET_ID).stage(AgentTicketStage.IN_PROGRESS).build()));
        when(agentRoutineService.findFiringOwner(ORGANIZATION_ID, AGENT_USER_ID)).thenReturn(Optional.of(OWNER_USER_ID));
        when(agentRunRepository.saveAndFlush(any(AgentRun.class))).thenAnswer((InvocationOnMock invocation) -> {
            AgentRun stored = invocation.getArgument(0);
            stored.setId(UUID.randomUUID());
            return stored;
        });
    }

    private AgentRun savedRun() {
        ArgumentCaptor<AgentRun> saved = ArgumentCaptor.forClass(AgentRun.class);
        verify(agentRunRepository).saveAndFlush(saved.capture());
        return saved.getValue();
    }

    /** A file the pull request changes, as GitHub lists it when read on the given commit. */
    private static GithubPullRequestFilePayload file(String filename, String commitSha) {
        return new GithubPullRequestFilePayload(filename, null, "modified", commitSha);
    }

    /** Files the pull request removes, as GitHub lists them: each entry names the base, on any head. */
    private static List<GithubPullRequestFilePayload> removals(int count) {
        List<GithubPullRequestFilePayload> removals = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            removals.add(new GithubPullRequestFilePayload("docs/old-" + index + ".md", null,
                    GithubConstant.FILE_STATUS_REMOVED, BASE_SHA));
        }
        return removals;
    }
}
