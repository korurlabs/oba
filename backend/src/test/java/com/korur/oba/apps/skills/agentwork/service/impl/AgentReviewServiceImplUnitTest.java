package com.korur.oba.apps.skills.agentwork.service.impl;

// 1. Framework-level
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.OngoingStubbing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.skills.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.skills.agentwork.constant.service.AgentReviewServiceLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.skills.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.skills.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentMergeRetryStep;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestSizeCheckState;
import com.korur.oba.apps.skills.agentwork.enums.AgentPullRequestState;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.apps.skills.agentwork.helper.AgentRunSessionLinker;
import com.korur.oba.apps.skills.agentwork.mapper.AgentRunMapper;
import com.korur.oba.apps.skills.agentwork.properties.AgentPullRequestProperties;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.skills.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.connect.github.client.GithubClient;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubCheckRunListPayload;
import com.korur.oba.connect.github.dto.GithubMergeStatePayload;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class AgentReviewServiceImplUnitTest {

    private static final String REQUESTED_REPOSITORY = "korurlabs/OBA";
    private static final String LISTED_REPOSITORY = "korurlabs/oba";
    private static final int NUMBER = 42;
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String OLDER_HEAD_SHA = "89abcdef0123456789abcdef0123456789abcdef";
    private static final String NEWER_HEAD_SHA = "fedcba9876543210fedcba9876543210fedcba98";
    private static final String BODY = "backend/src/Foo.java:12 the null check is missing";
    private static final String REVIEW_URL = "https://github.com/korurlabs/oba/pull/42#pullrequestreview-80";
    private static final String EARLIER_URL = "https://github.com/korurlabs/oba/pull/42#pullrequestreview-79";
    // What a read of the row can meet when something crosses an approval.
    private static final String OPEN_RUN = "an open run";
    private static final String REQUEST_FOR_CHANGES = "a request for changes";
    private static final String FAILED_READ = "a failed read";
    private static final String NO_ROW = "no row";
    private static final String NODE_ID = "PR_kwDOAbc42";
    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");
    private static final String AGENT_DESCRIPTION =
            "Adds the null check.\n\n<!-- skills-agent:f1e0e251-6728-4505-b5da-7805a0841b59 -->";
    // The ending the agents' hosted environment appends, byte for byte as GitHub returned it on an agent pull request.
    private static final String HOSTED_CREDIT = "\n\n\n---\n_Generated by [Claude Code](https://claude.ai/code)_";

    @Mock
    private AgentReviewValidator agentReviewValidator;
    @Mock
    private AgentReviewFolderValidator agentReviewFolderValidator;
    @Mock
    private GithubReviewerClient githubReviewerClient;
    @Mock
    private AgentPullRequestRepository agentPullRequestRepository;
    @Mock
    private AgentRunRepository agentRunRepository;
    @Mock
    private AgentPullRequestService agentPullRequestService;
    @Mock
    private AgentRoutineService agentRoutineService;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final User agent = User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT)
            .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
    private final AgentReviewPostRequest request =
            new AgentReviewPostRequest(REQUESTED_REPOSITORY, NUMBER, HEAD_SHA, AgentReviewEvent.APPROVE, BODY);
    private final AgentReviewPostRequest requestForChanges = new AgentReviewPostRequest(REQUESTED_REPOSITORY, NUMBER,
            HEAD_SHA, AgentReviewEvent.REQUEST_CHANGES, BODY);
    private final GithubPullRequestPayload pullRequest = new GithubPullRequestPayload(NUMBER, "Build",
            GithubPullRequestState.OPEN, "octo-dev", "MEMBER", Instant.parse("2026-12-10T08:00:00Z"),
            "https://github.com/korurlabs/oba/pull/42", "feat/x", "main", HEAD_SHA, LISTED_REPOSITORY, null, "main",
            NODE_ID, 120, 30, List.of());

    private final UUID openingRunId = UUID.randomUUID();
    private final UUID openingAgentId = UUID.randomUUID();
    private final AgentRun openingRun = AgentRun.builder().id(openingRunId).organizationId(organizationId)
            .agentUserId(openingAgentId).build();
    private final UUID ticketId = UUID.randomUUID();
    private final AgentPullRequest agentPullRequest = anAgentPullRequestAt(HEAD_SHA, null);

    private final UUID reviewerAgentUserId = UUID.randomUUID();
    private AgentReviewProperties properties;
    private AgentReviewServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AgentReviewProperties();
        properties.setAgentUserId(reviewerAgentUserId);
        service = aServiceWith(agentReviewValidator);
    }

    // The service with every collaborator mocked but the given validator.
    private AgentReviewServiceImpl aServiceWith(AgentReviewValidator validator) {
        return new AgentReviewServiceImpl(validator, agentReviewFolderValidator, githubReviewerClient,
                agentPullRequestRepository, agentRunRepository, agentPullRequestService,
                new AgentRunMapper(mock(SkillsUserQueryService.class),
                        mock(UserQueryService.class), mock(AgentTicketReader.class), mock(AgentRunSessionLinker.class),
                        new AgentPullRequestProperties()), properties,
                agentRoutineService, new TransactionTemplate(transactionManager), Clock.fixed(NOW, ZoneOffset.UTC),
                loggingService);
    }

    /** Every check passes, and GitHub stores the review with the event and in the state given. */
    private void everyCheckPassesAndGithubStoresTheReview(String event, String state) {
        everyCheckPasses();
        when(githubReviewerClient.createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, event, BODY))
                .thenReturn(new GithubReviewPayload(80L, "reviewer-agent-1", "User", state, BODY, HEAD_SHA,
                        REVIEW_URL, Instant.parse("2026-12-10T10:00:00Z")));
    }

    // The repository is listed and GitHub shows the pull request; the other checks pass as mocks do.
    private void everyCheckPasses() {
        when(agentReviewValidator.ensureRepositoryOrFolderListed(REQUESTED_REPOSITORY)).thenReturn(LISTED_REPOSITORY);
        when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
    }

    /** An agent run's pull request at a recorded head, with the link of a request for changes or null. */
    private AgentPullRequest anAgentPullRequestAt(String recordedHeadSha, String changesRequestedUrl) {
        return AgentPullRequest.builder().organizationId(organizationId).ticketId(ticketId).agentRunId(openingRunId)
                .repositoryFullName(LISTED_REPOSITORY).number(NUMBER).headSha(recordedHeadSha)
                .changesRequestedUrl(changesRequestedUrl).build();
    }

    /** An agent run's pull request whose head Skills has not checked yet, as a run links it before the sweep. */
    private AgentPullRequest anAgentPullRequestNotCheckedYet() {
        return AgentPullRequest.builder().id(UUID.randomUUID()).organizationId(organizationId).agentRunId(openingRunId)
                .repositoryFullName(LISTED_REPOSITORY).number(NUMBER).headSha(HEAD_SHA).notCheckedHeadSha(HEAD_SHA)
                .build();
    }

    /** The approved head carries no run of the size check, as in a repository without that check. */
    private void theRepositoryHasNoSizeCheck() {
        when(agentReviewValidator.findSizeCheckState(LISTED_REPOSITORY, NUMBER, HEAD_SHA))
                .thenReturn(AgentPullRequestSizeCheckState.ABSENT);
    }

    /** A run of another agent than the reviewer opened the pull request, whose row Skills keeps. */
    private void anAgentPullRequestOfAnotherAgentsRun() {
        when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                .thenReturn(Optional.of(agentPullRequest));
        when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
    }

    /**
     * A run of another agent than the reviewer opened the pull request, Skills cleared its approved head for
     * auto-merge, and the approval is recorded.
     */
    private void anAgentPullRequestSkillsHasCleared() {
        when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                .thenReturn(Optional.of(agentPullRequest));
        when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
        theRepositoryHasNoSizeCheck();
        when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA, LISTED_REPOSITORY,
                openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).thenReturn(true);
        when(agentPullRequestRepository.recordReviewVerdict(eq(organizationId), eq(LISTED_REPOSITORY), eq(NUMBER),
                eq(HEAD_SHA), anyString(), eq(NOW))).thenReturn(1);
    }

    // GitHub stores the approval of a head Skills cleared, in a repository listed with a folder.
    private void aClearedHeadInAFolder() {
        everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
        anAgentPullRequestSkillsHasCleared();
        when(agentReviewFolderValidator.isLimitedToFolder(LISTED_REPOSITORY)).thenReturn(true);
    }

    // The branch rules let the cleared head of a folder entry merge by itself, but GitHub refuses the turn-on.
    private void aHeadInAFolderWhoseTurnOnFails() {
        aClearedHeadInAFolder();
        when(agentReviewValidator.areBranchRulesSufficientForAutoMerge(LISTED_REPOSITORY, NUMBER, "main"))
                .thenReturn(true);
        doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE))
                .when(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
    }

    // Another agent's run opened the pull request, and Skills did not clear its approved head for auto-merge.
    private void anAgentPullRequestSkillsHasNotCleared() {
        anAgentPullRequestOfAnotherAgentsRun();
        theRepositoryHasNoSizeCheck();
        when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA, LISTED_REPOSITORY,
                openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).thenReturn(false);
    }

    // GitHub stores the approval of a head Skills did not clear, and an earlier approval left auto-merge on.
    private void anUnclearedHeadWithAutoMergeOn() {
        everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
        anAgentPullRequestSkillsHasNotCleared();
        when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);
    }

    // An agent run opened the pull request, and GitHub stores the request for changes.
    private void aRequestForChangesToAnAgentPullRequest() {
        everyCheckPassesAndGithubStoresTheReview("REQUEST_CHANGES", "CHANGES_REQUESTED");
        when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                .thenReturn(Optional.of(agentPullRequest));
    }

    // The ticket of an agent's pull request has an open run, for which the validator refuses the approval.
    private void anApprovalIsRefusedDuringAnOpenRun() {
        everyCheckPasses();
        when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                .thenReturn(Optional.of(agentPullRequest));
        when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES)).thenReturn(true);
        doThrow(new ConflictException(ExceptionDomainSkillsError.AGW_RUN_OPEN)).when(agentReviewValidator)
                .ensureNoOpenRunForApproval(true, agentPullRequest);
    }

    /** Auto-merge is on, and GitHub refuses to turn it off. */
    private void githubRefusesTheTurnOff() {
        when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);
        doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE))
                .when(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
    }

    /** The row reads clean as often as given, and the read after those meets what crossed the approval. */
    private void theReadAfterCleanOnesMeets(int cleanReads, String crossing) {
        OngoingStubbing<Optional<AgentPullRequest>> rowReads = when(agentPullRequestRepository
                .findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER));
        for (int read = 0; read < cleanReads; read++) {
            rowReads = rowReads.thenReturn(Optional.of(agentPullRequest));
        }
        switch (crossing) {
            case REQUEST_FOR_CHANGES -> rowReads.thenReturn(Optional.of(anAgentPullRequestAt(HEAD_SHA, REVIEW_URL)));
            case FAILED_READ -> rowReads.thenThrow(new IllegalStateException("database down"));
            case NO_ROW -> rowReads.thenReturn(Optional.empty());
            default -> {
                // The read right before the post looks at no run, so one clean look fewer comes before the open run.
                OngoingStubbing<Boolean> runReads = when(agentRunRepository.existsByTicketIdAndStateIn(ticketId,
                        AgentRunConstant.OPEN_STATES));
                for (int read = 1; read < cleanReads; read++) {
                    runReads = runReads.thenReturn(false);
                }
                runReads.thenReturn(true);
            }
        }
    }

    // Skills knew the pull request at an older head, and records another one while the approval is judged.
    private void theRecordedHeadMovesFromAnOlderOneTo(String recordedHeadSha) {
        when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                .thenReturn(Optional.of(anAgentPullRequestAt(OLDER_HEAD_SHA, null)),
                        Optional.of(anAgentPullRequestAt(recordedHeadSha, null)));
    }

    private void verifyNothingIsPosted() {
        verify(githubReviewerClient, never()).createReview(any(), anyInt(), any(), any(), any());
    }

    // Auto-merge was neither read nor turned off.
    private void verifyAutoMergeIsLeftAlone() {
        verify(githubReviewerClient, never()).isAutoMergeOn(any(), anyInt());
        verify(githubReviewerClient, never()).disableAutoMerge(any(), anyInt(), any());
    }

    @Nested
    @DisplayName("Posting the reviewer agent's review")
    class Post {

        /** Every check runs in order before the one post, and the stored review comes back. */
        @Test
        @DisplayName("All checks pass in order, the review is posted once on the listed repository and returned")
        void allChecksPass_postsOnceAfterTheChecksAndReturnsTheReview() {
            // Arrange: every check passes and GitHub stores the approval.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the checks ran in the documented order before the post, and the review came back; no agent run
            // opened this pull request, so auto-merge was not asked for.
            InOrder order = inOrder(agentReviewValidator, githubReviewerClient);
            order.verify(agentReviewValidator).ensureReviewerAgent(agent);
            order.verify(agentReviewValidator).ensureReviewerTokenConfigured(REQUESTED_REPOSITORY, NUMBER);
            order.verify(agentReviewValidator).ensureRepositoryOrFolderListed(REQUESTED_REPOSITORY);
            order.verify(agentReviewValidator).ensureGithubEnabled(organizationId);
            order.verify(agentReviewValidator).ensurePullRequestExists(LISTED_REPOSITORY, NUMBER);
            order.verify(agentReviewValidator).ensurePullRequestOpen(pullRequest, LISTED_REPOSITORY);
            order.verify(agentReviewValidator).ensureAuthorIsMember(pullRequest, organizationId, LISTED_REPOSITORY);
            order.verify(agentReviewValidator).ensureHeadCurrent(pullRequest, HEAD_SHA, LISTED_REPOSITORY);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "APPROVED", REVIEW_URL,
                    AgentReviewAutoMerge.NOT_REQUESTED));
        }

        /** An approved pull request of an agent run that Skills cleared is merged by GitHub once its rules pass. */
        @Test
        @DisplayName("An approval of a pull request an agent run opened and Skills cleared turns on auto-merge for the "
                + "approved head")
        void approvalOfClearedAgentPullRequest_enablesAutoMergeOnTheApprovedHead() {
            // Arrange: GitHub stores the approval, an agent run opened the pull request, and Skills cleared it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge was turned on for the pull request's node at the approved head, after the review.
            InOrder order = inOrder(agentReviewValidator, githubReviewerClient);
            order.verify(agentReviewValidator).isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.ENABLED);
            verifyAutoMergeIsLeftAlone();
            // The approval was recorded, and the row was read before the post, before the enable and after it.
            verify(agentPullRequestRepository).recordReviewVerdict(organizationId, LISTED_REPOSITORY, NUMBER, HEAD_SHA,
                    "", NOW);
            verify(agentPullRequestRepository, times(4)).findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY,
                    NUMBER);
        }

        /** A person's pull request stays theirs, so a request for changes leaves its auto-merge as it is. */
        @Test
        @DisplayName("A request for changes on a pull request no agent run opened leaves auto-merge alone")
        void requestForChanges_doesNotAskForAutoMerge() {
            // Arrange: GitHub stores a request for changes.
            everyCheckPassesAndGithubStoresTheReview("REQUEST_CHANGES", "CHANGES_REQUESTED");

            // Act: the agent posts its request for changes.
            AgentReviewResponse response = service.post(agent, requestForChanges);

            // Assert: the review is answered, the row was looked up, and auto-merge was neither asked for nor touched.
            assertThat(response.reviewId()).isEqualTo(80L);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            verify(agentPullRequestRepository).findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER);
            verifyAutoMergeIsLeftAlone();
        }

        /** A posted verdict, an approval or a request for changes, ends the sweep's asks for that head. */
        @Test
        @DisplayName("A posted review records its head as reviewed, after GitHub stored it")
        void reviewPosted_recordsTheReviewedHeadAfterThePost() {
            // Arrange: every check passes and GitHub stores a request for changes.
            everyCheckPassesAndGithubStoresTheReview("REQUEST_CHANGES", "CHANGES_REQUESTED");

            // Act: the agent posts its request for changes.
            service.post(agent, requestForChanges);

            // Assert: the head was recorded as reviewed with the review's link, after the post.
            InOrder order = inOrder(githubReviewerClient, agentPullRequestRepository);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "REQUEST_CHANGES",
                    BODY);
            order.verify(agentPullRequestRepository).recordChangesRequest(organizationId, LISTED_REPOSITORY, NUMBER,
                    HEAD_SHA, REVIEW_URL, NOW);
        }

        /** The review stands on GitHub, so a failed record is logged and the post still answers. */
        @Test
        @DisplayName("A failed record of the reviewed head is logged at error and the review is still returned")
        void verdictRecordFails_logsAtErrorAndReturnsTheReview() {
            // Arrange: GitHub stores the approval, but recording its head fails.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            IllegalStateException failure = new IllegalStateException("database down");
            when(agentPullRequestRepository.recordReviewVerdict(organizationId, LISTED_REPOSITORY, NUMBER, HEAD_SHA,
                    "", NOW)).thenThrow(failure);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the review came back, and the failed record was logged at error.
            assertThat(response.reviewId()).isEqualTo(80L);
            verify(loggingService).error(any(), eq(LogLayer.SERVICE),
                    eq(AgentReviewServiceLogConstant.VERDICT_RECORD_FAILED), eq(failure), eq(LISTED_REPOSITORY),
                    eq(NUMBER), eq(HEAD_SHA));
        }

        /** A person's own pull request stays theirs to merge, even with the reviewer agent's approval. */
        @Test
        @DisplayName("An approval of a pull request no agent run opened does not ask for auto-merge")
        void approvalOfPullRequestNoAgentRunOpened_doesNotAskForAutoMerge() {
            // Arrange: GitHub stores the approval, and no agent run opened the pull request.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.empty());

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge was not asked for, and an older one was left as it is.
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            verifyAutoMergeIsLeftAlone();
        }

        /**
         * Skills' guards post check runs the branch rules do not require, so a head they flagged or have not read yet
         * must not reach the merge queue on the reviewer agent's approval alone.
         */
        @Test
        @DisplayName("An approval of an agent's pull request Skills has not cleared does not ask for auto-merge")
        void approvalOfAgentPullRequestNotCleared_doesNotAskForAutoMerge() {
            // Arrange: GitHub stores the approval of an agent's pull request, but Skills has not cleared it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            theRepositoryHasNoSizeCheck();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(agentPullRequest));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
            when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).thenReturn(false);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the review is answered, and auto-merge was not asked for.
            assertThat(response.reviewId()).isEqualTo(80L);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        /**
         * The reviewer agent never clears its own run's work, so the agent of the run that opened the pull request is
         * what the clearance is judged on; a run Skills cannot find names no agent.
         */
        @Test
        @DisplayName("An approval of an agent's pull request whose run Skills cannot find is judged without an agent "
                + "and does not ask for auto-merge")
        void approvalOfPullRequestWhoseRunIsGone_isJudgedWithoutAnAgent() {
            // Arrange: GitHub stores the approval of an agent's pull request, but its run is gone.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            theRepositoryHasNoSizeCheck();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(agentPullRequest));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.empty());

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the clearance was asked without an agent, and auto-merge was not asked for.
            verify(agentReviewValidator).isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, null, AgentPullRequestSizeCheckState.ABSENT);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        /** A row that names no run has no agent to look up, so no run is read. */
        @Test
        @DisplayName("An approval of an agent's pull request whose row names no run is judged without an agent and "
                + "without a run lookup")
        void approvalOfPullRequestNamingNoRun_isJudgedWithoutALookup() {
            // Arrange: GitHub stores the approval of an agent's pull request whose row names no run.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            theRepositoryHasNoSizeCheck();
            AgentPullRequest namingNoRun = AgentPullRequest.builder().organizationId(organizationId)
                    .repositoryFullName(LISTED_REPOSITORY).number(NUMBER).headSha(HEAD_SHA).build();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(namingNoRun));

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: no run was read, the clearance was asked without an agent, and auto-merge was not asked for.
            verify(agentRunRepository, never()).findById(any());
            verify(agentReviewValidator).isClearedForAutoMerge(namingNoRun, pullRequest, HEAD_SHA, LISTED_REPOSITORY,
                    null, AgentPullRequestSizeCheckState.ABSENT);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
        }

        /**
         * A run links its pull request with the head not checked yet, and only the sweep checks it; an approval that
         * comes first must not be withheld for good.
         */
        @Test
        @DisplayName("An approval of an agent's pull request whose head Skills has not checked yet reads it now and "
                + "asks for auto-merge once the read clears it")
        void approvalBeforeTheSweep_readsTheHeadAndEnablesAutoMerge() {
            // Arrange: the row still waits for its head to be checked; the read clears it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            theRepositoryHasNoSizeCheck();
            AgentPullRequest notCheckedYet = anAgentPullRequestNotCheckedYet();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(notCheckedYet), Optional.of(agentPullRequest));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
            when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).thenReturn(true);
            when(agentPullRequestRepository.recordReviewVerdict(organizationId, LISTED_REPOSITORY, NUMBER, HEAD_SHA,
                    "", NOW)).thenReturn(1);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the head was read before the cleared row was judged, and auto-merge was asked for.
            InOrder order = inOrder(agentPullRequestService, githubReviewerClient);
            order.verify(agentPullRequestService).reconcile(notCheckedYet.getId());
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.ENABLED);
        }

        @Test
        @DisplayName("An approval whose head is still not checked after the read does not ask for auto-merge")
        void approvalWithTheHeadStillNotChecked_doesNotAskForAutoMerge() {
            // Arrange: the row waits for its head to be checked, and GitHub could not be read again.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            theRepositoryHasNoSizeCheck();
            AgentPullRequest notCheckedYet = anAgentPullRequestNotCheckedYet();
            AgentPullRequest stillNotChecked = anAgentPullRequestNotCheckedYet();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(notCheckedYet), Optional.of(stillNotChecked));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
            when(agentReviewValidator.isClearedForAutoMerge(stillNotChecked, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).thenReturn(false);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the head was read once, and auto-merge was not asked for.
            verify(agentPullRequestService).reconcile(notCheckedYet.getId());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        /**
         * The post runs outside a transaction, where a plain read answers the copy of the row the first read put in
         * the call's persistence context; only a read in a transaction of its own sees what the head check stored.
         */
        @Test
        @DisplayName("After reading the head, the approval reads the row again in a transaction of its own")
        void approvalBeforeTheSweep_readsTheRowAgainInATransactionOfItsOwn() {
            // Arrange: the row still waits for its head to be checked; the read clears it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            theRepositoryHasNoSizeCheck();
            AgentPullRequest notCheckedYet = anAgentPullRequestNotCheckedYet();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(notCheckedYet), Optional.of(agentPullRequest));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
            when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT)).thenReturn(true);

            // Act: the agent posts its approval.
            service.post(agent, request);

            // Assert: after the head check a transaction opens, the row is read in it, and the transaction ends.
            InOrder order = inOrder(agentPullRequestService, transactionManager, agentPullRequestRepository,
                    agentReviewValidator);
            order.verify(agentPullRequestService).reconcile(notCheckedYet.getId());
            order.verify(transactionManager).getTransaction(any());
            order.verify(agentPullRequestRepository).findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY,
                    NUMBER);
            order.verify(transactionManager).commit(any());
            order.verify(agentReviewValidator).isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT);
        }

        /**
         * The repository's own size check counts what the team counts, so what it says about the approved head is
         * read before the clearance and decides the size the clearance is judged on.
         */
        @Test
        @DisplayName("An approval reads the size check on the approved head and judges the clearance with it")
        void approvalOfAgentPullRequest_judgesTheClearanceWithTheSizeCheckOfTheApprovedHead() {
            // Arrange: GitHub stores the approval of another agent's pull request, and the size check passed on the
            // approved head.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestOfAnotherAgentsRun();
            when(agentReviewValidator.findSizeCheckState(LISTED_REPOSITORY, NUMBER, HEAD_SHA))
                    .thenReturn(AgentPullRequestSizeCheckState.PASSED);

            // Act: the agent posts its approval.
            service.post(agent, request);

            // Assert: the clearance was judged with the size check of the approved head.
            verify(agentReviewValidator).isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.PASSED);
        }

        /**
         * The client fails the same way for a GraphQL answer with errors and for a server error, so one failure
         * stands for both; the review already posted must not be reported as failed.
         */
        @Test
        @DisplayName("When GitHub does not turn on auto-merge, the review is still answered as posted, with FAILED")
        void autoMergeRefused_answersThePostedReviewWithFailed() {
            // Arrange: GitHub stores the approval of an agent's pull request Skills cleared, then refuses auto-merge.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();
            doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE))
                    .when(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the posted review comes back, and auto-merge is reported as failed; a whole repository
            // gets no turn-off.
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "APPROVED", REVIEW_URL,
                    AgentReviewAutoMerge.FAILED));
            verify(githubReviewerClient, never()).disableAutoMerge(any(), anyInt(), any());
        }

        /** A refused caller reaches neither GitHub nor the reviewer account. */
        @Test
        @DisplayName("A caller that is not the reviewer agent is refused and nothing is posted")
        void notReviewerAgent_isRefusedAndPostsNothing() {
            // Arrange: the caller is not the reviewer agent.
            doThrow(new ForbiddenException(ExceptionDomainSkillsError.AGW_REVIEW_NOT_REVIEWER_AGENT))
                    .when(agentReviewValidator).ensureReviewerAgent(agent);

            // Act: the caller posts a review.
            ForbiddenException refusal = assertThrows(ForbiddenException.class, () -> service.post(agent, request));

            // Assert: the refusal is the validator's, and the reviewer account posted nothing.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_NOT_REVIEWER_AGENT.getCode());
            verifyNoInteractions(githubReviewerClient);
        }

        /**
         * The author check holds for a request for changes too, so an outsider cannot get the reviewer account to post
         * on it.
         */
        @Test
        @DisplayName("A request for changes on an outsider's pull request is refused and nothing is posted")
        void requestForChangesOnOutsidersPullRequest_isRefusedAndPostsNothing() {
            // Arrange: a request for changes on a pull request whose author is no member of the organization.
            when(agentReviewValidator.ensureRepositoryOrFolderListed(REQUESTED_REPOSITORY))
                    .thenReturn(LISTED_REPOSITORY);
            when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
            doThrow(new ForbiddenException(ExceptionDomainSkillsError.AGW_REVIEW_AUTHOR_NOT_MEMBER))
                    .when(agentReviewValidator).ensureAuthorIsMember(pullRequest, organizationId, LISTED_REPOSITORY);

            // Act: the agent posts its request for changes.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> service.post(agent, requestForChanges));

            // Assert: the author rule refused it, and the reviewer account posted nothing.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_AUTHOR_NOT_MEMBER.getCode());
            verifyNoInteractions(githubReviewerClient);
        }

        /** A person reviews what does not fit the folder, so neither verdict may appear on it. */
        @ParameterizedTest(name = "{0}")
        @EnumSource(AgentReviewEvent.class)
        @DisplayName("A review of a head that is not inside the folder is refused after the limit was applied")
        void notInsideTheFolder_postsNothing(AgentReviewEvent event) {
            // Arrange: every other check passes, and the head is outside the folder.
            everyCheckPasses();
            when(agentPullRequestService.applyFolderLimit(organizationId, LISTED_REPOSITORY, NUMBER, "main", "main",
                    HEAD_SHA, true)).thenReturn(AgentReviewFolderState.OUTSIDE);
            doThrow(new ValidationException(ExceptionDomainSkillsError.AGW_REVIEW_OUTSIDE_FOLDER))
                    .when(agentReviewFolderValidator).ensurePullRequestInsideFolder(AgentReviewFolderState.OUTSIDE,
                            LISTED_REPOSITORY, NUMBER, HEAD_SHA);

            // Act: the agent posts its review.
            ValidationException refusal = assertThrows(ValidationException.class, () -> service.post(agent,
                    new AgentReviewPostRequest(REQUESTED_REPOSITORY, NUMBER, HEAD_SHA, event, BODY)));

            // Assert: the folder refused it, and nothing was posted or recorded.
            assertThat(refusal.getErrorCode())
                    .isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_OUTSIDE_FOLDER.getCode());
            verifyNoInteractions(githubReviewerClient, agentPullRequestRepository);
        }

        /** Only the branch rules stop a later head from merging, so without them a person merges in a folder. */
        @Test
        @DisplayName("An approval in a folder with insufficient branch rules turns an older auto-merge off before it "
                + "and turns none on")
        void approvalInAFolderWithInsufficientBranchRules_turnsAnOlderAutoMergeOffAndTurnsNoneOn() {
            // Arrange: the head of a folder entry is cleared, its branch rules are insufficient, and auto-merge is on.
            aClearedHeadInAFolder();
            when(agentReviewValidator.areBranchRulesSufficientForAutoMerge(LISTED_REPOSITORY, NUMBER, "main"))
                    .thenReturn(false);
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge went off before the approval and was not turned on again.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
        }

        /** Sufficient rules of the default branch protect the folder, so the pull request needs no person. */
        @Test
        @DisplayName("An approval in a folder with sufficient rules of the default branch turns on auto-merge")
        void approvalInAFolderWithSufficientBranchRules_enablesAutoMerge() {
            // Arrange: the head of a folder entry is cleared, and the rules of its default branch are sufficient.
            aClearedHeadInAFolder();
            when(agentReviewValidator.areBranchRulesSufficientForAutoMerge(LISTED_REPOSITORY, NUMBER, "main"))
                    .thenReturn(true);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the rules were judged after the clearance and before the approval, and auto-merge was turned on.
            InOrder order = inOrder(agentReviewValidator, githubReviewerClient);
            order.verify(agentReviewValidator).isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT);
            order.verify(agentReviewValidator).areBranchRulesSufficientForAutoMerge(LISTED_REPOSITORY, NUMBER, "main");
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.ENABLED);
            verifyAutoMergeIsLeftAlone();
        }

        /** Rules nobody could read prove nothing, so the head counts as not judged. */
        @Test
        @DisplayName("When the branch rules of a folder cannot be read, an older auto-merge goes off before the "
                + "approval and the answer is FAILED")
        void branchRulesNotRead_turnsAutoMergeOffAndAnswersFailed() {
            // Arrange: the head of a folder entry is cleared, GitHub does not answer the rules, and auto-merge is on.
            aClearedHeadInAFolder();
            when(agentReviewValidator.areBranchRulesSufficientForAutoMerge(LISTED_REPOSITORY, NUMBER, "main"))
                    .thenThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE));
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge went off before the posted approval, was not turned on, and the answer is FAILED.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "APPROVED", REVIEW_URL,
                    AgentReviewAutoMerge.FAILED));
        }

        /** A whole repository needs no protection of a folder, so it costs no further read. */
        @Test
        @DisplayName("An approval in a whole repository never asks for the branch rules")
        void approvalInAWholeRepository_neverAsksForTheBranchRules() {
            // Arrange: the head is cleared, and the entry has no folder.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();
            when(agentReviewFolderValidator.isLimitedToFolder(LISTED_REPOSITORY)).thenReturn(false);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge was turned on without a look at the branch rules.
            verify(agentReviewValidator, never()).areBranchRulesSufficientForAutoMerge(any(), anyInt(), any());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.ENABLED);
        }

        /** Only a cleared head proves that GitHub named the default branch whose rules would be read. */
        @Test
        @DisplayName("An approval in a folder of a head that is not cleared never asks for the branch rules")
        void unclearedHeadInAFolder_neverAsksForTheBranchRules() {
            // Arrange: the entry has a folder, and Skills did not clear the head.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasNotCleared();
            // The clearance is refused first, so the folder is never asked for; lenient keeps the situation readable.
            lenient().when(agentReviewFolderValidator.isLimitedToFolder(LISTED_REPOSITORY)).thenReturn(true);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the branch rules were not looked at, and a person merges.
            verify(agentReviewValidator, never()).areBranchRulesSufficientForAutoMerge(any(), anyInt(), any());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
        }

        /** A cleared head kept an older auto-merge on, which must not outlive the failed turn-on in a folder. */
        @Test
        @DisplayName("When auto-merge cannot be turned on in a folder, one turn-off follows and the answer is FAILED")
        void turnOnFailsInAFolder_turnsAutoMergeOffOnceAndAnswersFailed() {
            // Arrange: the head may merge by itself, but GitHub refuses to turn auto-merge on.
            aHeadInAFolderWhoseTurnOnFails();

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: one turn-off came after the turn-on, without a read, and a person is told to check.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            verify(githubReviewerClient).disableAutoMerge(any(), anyInt(), any());
            verify(githubReviewerClient, never()).isAutoMergeOn(any(), anyInt());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        /** The review stands on GitHub, so the post still answers when the turn-off fails as well. */
        @Test
        @DisplayName("When the turn-off after a failed turn-on fails too, the review is still answered with FAILED")
        void turnOnAndTurnOffFailInAFolder_stillAnswersFailed() {
            // Arrange: GitHub refuses to turn auto-merge on, and then to turn it off.
            aHeadInAFolderWhoseTurnOnFails();
            doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE))
                    .when(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the turn-off was sent, and the posted review came back with FAILED.
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "APPROVED", REVIEW_URL,
                    AgentReviewAutoMerge.FAILED));
        }

        // The approval can be the last missing requirement, so an older auto-merge goes off before it.
        @Test
        @DisplayName("An uncleared head with auto-merge on has it turned off once, before the approval")
        void unclearedHeadWithAutoMergeOn_turnsItOffBeforeTheApproval() {
            // Arrange: the head is not cleared, and auto-merge is still on.
            anUnclearedHeadWithAutoMergeOn();

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: read, turned off once, then approved; auto-merge was not turned on again.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).isAutoMergeOn(LISTED_REPOSITORY, NUMBER);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
        }

        // Without an auto-merge there is nothing to turn off.
        @Test
        @DisplayName("An uncleared head with auto-merge off sends no turn-off")
        void unclearedHeadWithAutoMergeOff_sendsNoTurnOff() {
            // Arrange: the head is not cleared, and auto-merge is off.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasNotCleared();
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(false);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: nothing was turned off or on.
            verify(githubReviewerClient, never()).disableAutoMerge(any(), anyInt(), any());
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
        }

        // An auto-merge that cannot be read may be on.
        @Test
        @DisplayName("When the auto-merge state cannot be read, it is turned off anyway, before the approval")
        void autoMergeStateNotRead_turnsItOffAnyway() {
            // Arrange: the head is not cleared, and GitHub does not answer the read.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasNotCleared();
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER))
                    .thenThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE));

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the turn-off still went before the approval.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
        }

        // GitHub may have merged between the approval and the second attempt, so its success proves nothing.
        @Test
        @DisplayName("A failed first turn-off is repeated right after the approval and answered as FAILED")
        void firstTurnOffFails_repeatsItRightAfterTheApprovalAndAnswersFailed() {
            // Arrange: the first turn-off fails, the second succeeds.
            anUnclearedHeadWithAutoMergeOn();
            doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE)).doNothing()
                    .when(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the second attempt came before the verdict record, and a person is told to check.
            InOrder order = inOrder(githubReviewerClient, agentPullRequestRepository);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(agentPullRequestRepository).recordReviewVerdict(organizationId, LISTED_REPOSITORY, NUMBER,
                    HEAD_SHA, "", NOW);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        @Test
        @DisplayName("When both turn-offs fail, the approval is still posted and answered as FAILED")
        void bothTurnOffsFail_postsTheApprovalAndAnswersFailed() {
            // Arrange: GitHub refuses every turn-off.
            anUnclearedHeadWithAutoMergeOn();
            doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE))
                    .when(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: two attempts were made, and the posted review came back.
            verify(githubReviewerClient, times(2)).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "APPROVED", REVIEW_URL,
                    AgentReviewAutoMerge.FAILED));
        }

        @Test
        @DisplayName("A head that cannot be judged is answered as FAILED though the second turn-off succeeds")
        void judgementFailsAndSecondTurnOffSucceeds_answersFailed() {
            // Arrange: the size check cannot be read, and only the second turn-off succeeds.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestOfAnotherAgentsRun();
            when(agentReviewValidator.findSizeCheckState(LISTED_REPOSITORY, NUMBER, HEAD_SHA))
                    .thenThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE));
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);
            doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE)).doNothing()
                    .when(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: two attempts were made, and the answer is FAILED.
            verify(githubReviewerClient, times(2)).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        // A head Skills could not read counts as not cleared.
        @Test
        @DisplayName("A failed head check turns auto-merge off before the approval and answers FAILED")
        void headCheckFails_turnsAutoMergeOffAndAnswersFailed() {
            // Arrange: the row waits for its head to be checked, and the check throws.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            AgentPullRequest notCheckedYet = anAgentPullRequestNotCheckedYet();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(notCheckedYet));
            doThrow(new IllegalStateException("database down")).when(agentPullRequestService)
                    .reconcile(notCheckedYet.getId());
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge went off before the approval, and the answer is FAILED.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        @Test
        @DisplayName("A failed clearance turns auto-merge off before the approval and answers FAILED")
        void clearanceFails_turnsAutoMergeOffAndAnswersFailed() {
            // Arrange: the clearance itself throws.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestOfAnotherAgentsRun();
            theRepositoryHasNoSizeCheck();
            when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId, AgentPullRequestSizeCheckState.ABSENT))
                    .thenThrow(new IllegalStateException("database down"));
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge went off before the approval and was not turned on.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        // Without the row Skills cannot tell an agent's pull request from a person's, so it approves neither.
        @Test
        @DisplayName("A failed lookup of the agent pull request reaches the caller and nothing is posted")
        void rowLookupFails_throwsAndPostsNothing() {
            // Arrange: the database does not answer the lookup.
            everyCheckPasses();
            IllegalStateException failure = new IllegalStateException("database down");
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenThrow(failure);

            // Act: the agent posts its approval.
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> service.post(agent, request));

            // Assert: the failure came through, and GitHub was not called.
            assertThat(thrown).isSameAs(failure);
            verifyNoInteractions(githubReviewerClient);
        }

        // Auto-merge off is the safe side when the approval does not arrive.
        @Test
        @DisplayName("An approval GitHub refuses reaches the caller and leaves the older auto-merge off")
        void approvalRefusedByGithub_leavesTheOlderAutoMergeOff() {
            // Arrange: auto-merge is on for an uncleared head, and GitHub refuses the review.
            everyCheckPasses();
            anAgentPullRequestSkillsHasNotCleared();
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);
            BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            when(githubReviewerClient.createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY))
                    .thenThrow(failure);

            // Act: the agent posts its approval.
            BadGatewayException thrown = assertThrows(BadGatewayException.class,
                    () -> service.post(agent, request));

            // Assert: the refusal came through after one turn-off, and nothing was turned on again.
            assertThat(thrown).isSameAs(failure);
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        // The commits of an open run have no review, and an older auto-merge could merge them.
        @Test
        @DisplayName("An approval during an open run turns an older auto-merge off, is refused and posts nothing")
        void approvalDuringAnOpenRun_turnsAutoMergeOffAndPostsNothing() {
            // Arrange: the ticket's run is open, and an earlier approval left auto-merge on.
            anApprovalIsRefusedDuringAnOpenRun();
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the agent posts its approval.
            ConflictException refusal = assertThrows(ConflictException.class, () -> service.post(agent, request));

            // Assert: auto-merge went off before the refusal, and nothing was posted.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_RUN_OPEN.getCode());
            InOrder order = inOrder(githubReviewerClient, agentReviewValidator);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(agentReviewValidator).ensureNoOpenRunForApproval(true, agentPullRequest);
            verifyNothingIsPosted();
        }

        @Test
        @DisplayName("An approval during an open run is refused the same way when the turn-off fails")
        void approvalDuringAnOpenRunWithAFailedTurnOff_isRefusedAllTheSame() {
            // Arrange: the ticket's run is open, and GitHub refuses the turn-off.
            anApprovalIsRefusedDuringAnOpenRun();
            githubRefusesTheTurnOff();

            // Act: the agent posts its approval.
            ConflictException refusal = assertThrows(ConflictException.class, () -> service.post(agent, request));

            // Assert: the refusal is the same, nothing was posted, and the turn-off was sent.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_RUN_OPEN.getCode());
            verifyNothingIsPosted();
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
        }

        // The record comes before the turn-off, so an approval that crosses either sees it or is undone.
        @Test
        @DisplayName("A request for changes during an open run is posted, recorded, and then turns auto-merge off")
        void requestForChangesDuringAnOpenRun_isRecordedBeforeAutoMergeGoesOff() {
            // Arrange: the ticket's run is open, and an earlier approval left auto-merge on.
            aRequestForChangesToAnAgentPullRequest();
            lenient().when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the agent posts its request for changes.
            AgentReviewResponse response = service.post(agent, requestForChanges);

            // Assert: posted, recorded with its link, and only then auto-merge went off.
            InOrder order = inOrder(githubReviewerClient, agentPullRequestRepository);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "REQUEST_CHANGES",
                    BODY);
            order.verify(agentPullRequestRepository).recordChangesRequest(organizationId, LISTED_REPOSITORY, NUMBER,
                    HEAD_SHA, REVIEW_URL, NOW);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
        }

        // Without a link of its own a request for changes would look like none.
        @Test
        @DisplayName("A request for changes GitHub answers without a link is recorded with the link built from its id")
        void requestForChangesWithoutALink_recordsTheLinkBuiltFromTheReviewId() {
            // Arrange: GitHub stores the request for changes and leaves its link out.
            aRequestForChangesToAnAgentPullRequest();
            when(githubReviewerClient.createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "REQUEST_CHANGES", BODY))
                    .thenReturn(new GithubReviewPayload(81L, "reviewer-agent-1", "User", "CHANGES_REQUESTED", BODY,
                            HEAD_SHA, null, NOW));

            // Act: the agent posts its request for changes.
            service.post(agent, requestForChanges);

            // Assert: the link names the pull request and the review.
            verify(agentPullRequestRepository).recordChangesRequest(organizationId, LISTED_REPOSITORY, NUMBER,
                    HEAD_SHA, "https://github.com/korurlabs/oba/pull/42#pullrequestreview-81", NOW);
        }

        // An approval that is not on record may have crossed a request for changes.
        @ParameterizedTest(name = "the record throws: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("An approval of a cleared head that is not on record turns auto-merge off and answers FAILED")
        void approvalNotRecorded_turnsAutoMergeOffAndAnswersFailed(boolean recordThrows) {
            // Arrange: Skills cleared the head and auto-merge is on, but the record throws or finds another link.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);
            OngoingStubbing<Integer> theRecord = when(agentPullRequestRepository.recordReviewVerdict(organizationId,
                    LISTED_REPOSITORY, NUMBER, HEAD_SHA, "", NOW));
            if (recordThrows) {
                theRecord.thenThrow(new IllegalStateException("database down"));
            } else {
                theRecord.thenReturn(0);
            }

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge was not turned on, and the older one went off.
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        @Test
        @DisplayName("A request for changes whose turn-off fails is returned with FAILED")
        void requestForChangesWithAFailedTurnOff_answersFailed() {
            // Arrange: GitHub stores the request for changes and refuses the turn-off.
            aRequestForChangesToAnAgentPullRequest();
            githubRefusesTheTurnOff();

            // Act: the agent posts its request for changes.
            AgentReviewResponse response = service.post(agent, requestForChanges);

            // Assert: the review came back with FAILED, and the turn-off was sent.
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "CHANGES_REQUESTED", REVIEW_URL,
                    AgentReviewAutoMerge.FAILED));
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
        }

        // A later approval does not see a request for changes that is not on record, so a person must check.
        @Test
        @DisplayName("A request for changes whose record fails still turns auto-merge off and answers FAILED")
        void requestForChangesNotRecorded_turnsAutoMergeOffAndAnswersFailed() {
            // Arrange: auto-merge is on, and the database refuses the record.
            aRequestForChangesToAnAgentPullRequest();
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);
            when(agentPullRequestRepository.recordChangesRequest(organizationId, LISTED_REPOSITORY, NUMBER, HEAD_SHA,
                    REVIEW_URL, NOW)).thenThrow(new IllegalStateException("database down"));

            // Act: the agent posts its request for changes.
            AgentReviewResponse response = service.post(agent, requestForChanges);

            // Assert: auto-merge went off all the same, and a person is told to check.
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {OPEN_RUN, REQUEST_FOR_CHANGES, FAILED_READ, NO_ROW})
        @DisplayName("What crosses the approval before auto-merge is turned on keeps it off and answers FAILED")
        void approvalCrossedBeforeTheEnable_turnsNothingOnAndAnswersFailed(String crossing) {
            // Arrange: Skills cleared the head and auto-merge is on; the read after the record is not clean.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();
            theReadAfterCleanOnesMeets(2, crossing);
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge was not turned on, and the older one went off.
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        // The whole call keeps one copy of the row, so only a read in a transaction of its own sees what crossed.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {OPEN_RUN, REQUEST_FOR_CHANGES, FAILED_READ, NO_ROW})
        @DisplayName("What crosses the approval while auto-merge is turned on turns it off again and answers FAILED")
        void approvalCrossedDuringTheEnable_turnsAutoMergeOffAgain(String crossing) {
            // Arrange: Skills cleared the head, and only the read after the enable is not clean.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();
            theReadAfterCleanOnesMeets(3, crossing);
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the row was read in a new transaction before and after the enable, and auto-merge went off.
            InOrder order = inOrder(githubReviewerClient, transactionManager, agentPullRequestRepository);
            order.verify(agentPullRequestRepository).recordReviewVerdict(organizationId, LISTED_REPOSITORY, NUMBER,
                    HEAD_SHA, "", NOW);
            order.verify(transactionManager).getTransaction(any());
            order.verify(agentPullRequestRepository).findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY,
                    NUMBER);
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            order.verify(transactionManager).getTransaction(any());
            order.verify(agentPullRequestRepository).findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY,
                    NUMBER);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        @Test
        @DisplayName("When auto-merge cannot be turned off again, the answer is FAILED")
        void approvalCrossedDuringTheEnableWithAFailedTurnOff_answersFailed() {
            // Arrange: a request for changes crosses the enable, and GitHub refuses the turn-off.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();
            theReadAfterCleanOnesMeets(3, REQUEST_FOR_CHANGES);
            githubRefusesTheTurnOff();

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: a person is told to check, and the turn-off was sent.
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
        }

        // GitHub may have turned auto-merge on without answering.
        @Test
        @DisplayName("A failed enable is followed by the same read, and a request for changes turns auto-merge off")
        void enableFailsAndChangesWereRequested_turnsAutoMergeOff() {
            // Arrange: the enable gets no answer, and a request for changes crosses it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();
            theReadAfterCleanOnesMeets(3, REQUEST_FOR_CHANGES);
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);
            doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE))
                    .when(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge went off after the failed enable.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.FAILED);
        }

        // The approval answers only the request for changes that stood before it.
        @Test
        @DisplayName("An approval reads the link of the last request for changes right before the post and clears it")
        void requestForChangesBeforeTheApproval_isReadBeforeThePostAndCleared() {
            // Arrange: the row gets a request for changes after its first read, and the approval's record clears it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestSkillsHasCleared();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(agentPullRequest), Optional.of(anAgentPullRequestAt(HEAD_SHA, EARLIER_URL)),
                            Optional.of(agentPullRequest));

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: read in a transaction of its own that ended before the post, then recorded with that link.
            InOrder order = inOrder(transactionManager, agentPullRequestRepository, githubReviewerClient);
            order.verify(transactionManager).getTransaction(any());
            order.verify(agentPullRequestRepository).findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY,
                    NUMBER);
            order.verify(transactionManager).commit(any());
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            order.verify(agentPullRequestRepository).recordReviewVerdict(organizationId, LISTED_REPOSITORY, NUMBER,
                    HEAD_SHA, EARLIER_URL, NOW);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.ENABLED);
        }

        @Test
        @DisplayName("When the read right before the approval fails, the failure is thrown and nothing is posted")
        void readBeforeThePostFails_throwsAndPostsNothing() {
            // Arrange: the row is found, and the database does not answer the read before the post.
            everyCheckPasses();
            anAgentPullRequestSkillsHasNotCleared();
            theReadAfterCleanOnesMeets(1, FAILED_READ);

            // Act and Assert: the failure came through, and nothing was posted.
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> service.post(agent, request));
            assertThat(thrown).hasMessage("database down");
            verifyNothingIsPosted();
        }

        // The approval would clear a request for changes on a head it does not name.
        @Test
        @DisplayName("An approval whose pull request moves to another head while it is judged is refused, not posted")
        void recordedHeadMovesToAnotherHead_isRefusedAndPostsNothing() {
            // Arrange: Skills records a newer head than the reviewed one between the two reads.
            everyCheckPasses();
            theRecordedHeadMovesFromAnOlderOneTo(NEWER_HEAD_SHA);
            doThrow(new ConflictException(ExceptionDomainSkillsError.AGW_REVIEW_HEAD_MOVED)).when(agentReviewValidator)
                    .ensureRecordedHeadNotMoved(OLDER_HEAD_SHA, NEWER_HEAD_SHA, HEAD_SHA, LISTED_REPOSITORY);

            // Act: the agent posts its approval.
            ConflictException refusal = assertThrows(ConflictException.class, () -> service.post(agent, request));

            // Assert: the head rule refused it, and nothing was posted.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainSkillsError.AGW_REVIEW_HEAD_MOVED.getCode());
            verifyNothingIsPosted();
        }

        @Test
        @DisplayName("An approval whose pull request moves to the reviewed head while it is judged is posted")
        void recordedHeadMovesToTheReviewedHead_isPosted() {
            // Arrange: Skills records the reviewed head between the two reads.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            theRecordedHeadMovesFromAnOlderOneTo(HEAD_SHA);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the move was checked against the reviewed head, and the approval was posted.
            verify(agentReviewValidator).ensureRecordedHeadNotMoved(OLDER_HEAD_SHA, HEAD_SHA, HEAD_SHA,
                    LISTED_REPOSITORY);
            assertThat(response.reviewId()).isEqualTo(80L);
        }
    }

    @Nested
    @DisplayName("Recording a delivery's ask for a review")
    class RecordReviewAsk {

        /** The ask is recorded for the delivered head at the current time, on the row of an agent's pull request. */
        @Test
        @DisplayName("The ask is recorded for the delivered head at the current time")
        void deliveryAsks_recordsTheAskForTheHead() {
            // Act: a delivery records its ask.
            service.recordReviewAsk(organizationId, LISTED_REPOSITORY, NUMBER, HEAD_SHA);

            // Assert: the ask was recorded for that pull request and head at the current time.
            verify(agentPullRequestRepository).recordReviewAsk(organizationId, LISTED_REPOSITORY, NUMBER, HEAD_SHA,
                    NOW);
        }
    }

    // The rules that stop the follow-up are the point here, so the real validator applies them.
    @Nested
    @DisplayName("Following an agent's pull request until its merge")
    class FollowUpOnMerge {

        private static final String OTHER_HEAD_SHA = "89abcdef0123456789abcdef0123456789abcdef";

        @Mock
        private GithubClient githubClient;
        @Mock
        private OrganizationMemberQueryService organizationMemberQueryService;

        // An agent's open pull request, recorded an hour ago and never reported.
        private final AgentPullRequest followed = AgentPullRequest.builder().id(UUID.randomUUID())
                .organizationId(organizationId).repositoryFullName(LISTED_REPOSITORY).number(NUMBER).headSha(HEAD_SHA)
                .createdAt(NOW.minusSeconds(60 * 60)).build();

        // Every rule holds and a warning is open on the head, so each test changes only the fact it is about.
        @BeforeEach
        void anOpenWarningIsDue() {
            properties.setRepositories(List.of(LISTED_REPOSITORY));
            service = aServiceWith(new AgentReviewValidator(githubClient, githubReviewerClient,
                    organizationMemberQueryService, properties, loggingService));
            lenient().when(agentPullRequestRepository.findById(followed.getId())).thenReturn(Optional.of(followed));
            lenient().when(githubReviewerClient.isTokenSet()).thenReturn(true);
            lenient().when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, "octo-dev"))
                    .thenReturn(Optional.of(OrganizationMember.builder().role(OrganizationMemberRole.MEMBER)
                            .status(OrganizationMemberStatus.ACTIVE).build()));
            githubShows(GithubPullRequestState.OPEN, HEAD_SHA);
            githubShowsTheMergeState(HEAD_SHA, true);
            theNextStepIs(AgentMergeRetryStep.NONE);
        }

        // The stored state of the pull request leads to the step.
        private void theNextStepIs(AgentMergeRetryStep step) {
            lenient().when(agentPullRequestService.advanceMergeRetry(eq(followed.getId()), any())).thenReturn(step);
        }

        private void verifyNothingIsSent() {
            verify(githubReviewerClient, never()).disableAutoMerge(any(), anyInt(), any());
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        // GitHub shows the member's pull request in the state, at the head.
        private void githubShows(GithubPullRequestState state, String headSha) {
            lenient().when(githubClient.getPullRequest(LISTED_REPOSITORY, NUMBER)).thenReturn(Optional.of(
                    new GithubPullRequestPayload(NUMBER, "Build", state, "octo-dev", "MEMBER", NOW, REVIEW_URL,
                            "feat/x", "main", headSha, LISTED_REPOSITORY, null, "main", NODE_ID, 120, 30, List.of())));
        }

        // The review threads were read on the head, with or without an open warning.
        private void githubShowsTheMergeState(String headSha, boolean warningOpen) {
            lenient().when(githubReviewerClient.readMergeState(LISTED_REPOSITORY, NUMBER, NODE_ID))
                    .thenReturn(new GithubMergeStatePayload(headSha, warningOpen, false, "BLOCKED", false, false));
        }

        // The review threads were not read, so nothing was reported either.
        private void verifyStoppedBeforeTheReviewThreads() {
            verify(githubReviewerClient, never()).readMergeState(any(), anyInt(), any());
            verifyNoInteractions(agentPullRequestService);
        }

        // The sweep's loop holds a copy from before the head check, so the row is read in its own transaction.
        @Test
        @DisplayName("A due warning is reported with the row as the head check left it")
        void dueWarning_isReportedWithTheRowReadInItsOwnTransaction() {
            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: the row was read inside a transaction that ended before the report, which got that row.
            InOrder order = inOrder(transactionManager, agentPullRequestRepository, agentPullRequestService);
            order.verify(transactionManager).getTransaction(any());
            order.verify(agentPullRequestRepository).findById(followed.getId());
            order.verify(transactionManager).commit(any());
            order.verify(agentPullRequestService).reportCodeQualityWarning(followed);
        }

        @Test
        @DisplayName("A warning that is not due is not reported")
        void notDue_reportsNothing() {
            // Arrange: the head was pushed a minute ago.
            followed.setHeadPushedAt(NOW.minusSeconds(60));

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: nothing was reported.
            verify(agentPullRequestService, never()).reportCodeQualityWarning(any());
        }

        // The head check before this may have found the end of the pull request.
        @ParameterizedTest(name = "row exists: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("A pull request that is closed or gone is not read on GitHub")
        void closedOrMissingRow_readsNothing(boolean rowExists) {
            // Arrange: the row is closed, or there is none.
            followed.setState(AgentPullRequestState.CLOSED);
            if (!rowExists) {
                when(agentPullRequestRepository.findById(followed.getId())).thenReturn(Optional.empty());
            }

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: GitHub was not read.
            verifyNoInteractions(githubClient);
            verifyStoppedBeforeTheReviewThreads();
        }

        // Only a repository listed as a whole is followed.
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"korurlabs/other", LISTED_REPOSITORY + ":apps/web"})
        @DisplayName("A pull request of a repository that is not listed, or listed with a folder, is not read")
        void repositoryNotListedAsAWhole_readsNothing(String listEntry) {
            // Arrange: the review list holds only this entry.
            properties.setRepositories(List.of(listEntry));

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: GitHub was not read.
            verifyNoInteractions(githubClient);
            verifyStoppedBeforeTheReviewThreads();
        }

        // The review threads are read with the reviewer account's token, so without it nothing is read at all.
        @Test
        @DisplayName("Without the reviewer account's token nothing is read")
        void noToken_readsNothing() {
            // Arrange: the token is blank.
            when(githubReviewerClient.isTokenSet()).thenReturn(false);

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: GitHub was not read.
            verifyNoInteractions(githubClient);
            verifyStoppedBeforeTheReviewThreads();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = GithubPullRequestState.class, names = {"DRAFT", "CLOSED"})
        @DisplayName("A pull request GitHub shows as a draft or closed stops before its review threads are read")
        void draftOrClosedOnGithub_stops(GithubPullRequestState state) {
            // Arrange: GitHub shows the state.
            githubShows(state, HEAD_SHA);

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: the review threads were not read.
            verifyStoppedBeforeTheReviewThreads();
        }

        // A newer push is checked by the next sweep first.
        @Test
        @DisplayName("Another head on GitHub than the recorded one stops before the review threads are read")
        void anotherHeadOnGithub_stops() {
            // Arrange: a push moved the head after the head check.
            githubShows(GithubPullRequestState.OPEN, OTHER_HEAD_SHA);

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: the review threads were not read.
            verifyStoppedBeforeTheReviewThreads();
        }

        @Test
        @DisplayName("An author who is no active member stops before the review threads are read")
        void authorIsNoActiveMember_stops() {
            // Arrange: the author's login is on no membership.
            when(organizationMemberQueryService.findMemberByGithubLogin(organizationId, "octo-dev"))
                    .thenReturn(Optional.empty());

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: the review threads were not read.
            verifyStoppedBeforeTheReviewThreads();
        }

        // A warning read on another head says nothing about the recorded one.
        @Test
        @DisplayName("A warning read on another head is not reported")
        void anotherHeadInTheMergeState_reportsNothing() {
            // Arrange: a push landed between the two reads of GitHub.
            githubShowsTheMergeState(OTHER_HEAD_SHA, true);

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: nothing was reported.
            verify(agentPullRequestService, never()).reportCodeQualityWarning(any());
        }

        // The sweep logs the failure, so it must reach it.
        @Test
        @DisplayName("A failed read of the review threads is thrown and reports nothing")
        void mergeStateReadFails_isThrown() {
            // Arrange: GitHub cannot be reached for the review threads.
            BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            when(githubReviewerClient.readMergeState(LISTED_REPOSITORY, NUMBER, NODE_ID)).thenThrow(failure);

            // Act and Assert: the sweep gets that failure, and nothing was reported.
            assertThat(assertThrows(BadGatewayException.class, () -> service.followUpOnMerge(followed.getId())))
                    .isSameAs(failure);
            verifyNoInteractions(agentPullRequestService);
        }

        // The attempt is stored before the first change on GitHub, so a crash cannot lead to an extra one.
        @Test
        @DisplayName("An attempt that is due is stored first and then changes auto-merge on GitHub")
        void attemptIsDue_isStoredBeforeAutoMergeChanges() {
            // Arrange: the attempt is due and auto-merge is on; no run is known, so the head is not cleared.
            theNextStepIs(AgentMergeRetryStep.ATTEMPT);
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: the step came before the turn-off.
            InOrder order = inOrder(agentPullRequestService, githubReviewerClient);
            order.verify(agentPullRequestService).advanceMergeRetry(eq(followed.getId()), any());
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
        }

        // The real rule chooses the step for a head that was seen stuck longer than the wait ago.
        @ParameterizedTest(name = "merge state {0}, in the merge queue: {1}, head {2}")
        @CsvSource({"CLEAN, true, " + HEAD_SHA, "BLOCKED, false, " + HEAD_SHA, "CLEAN, false, " + OTHER_HEAD_SHA})
        @DisplayName("A queued pull request, one whose checks still block it and one with a new commit get no change")
        void notStuck_sendsNothing(String mergeStateStatus, boolean inMergeQueue, String headSha) {
            // Arrange: the approved head was seen stuck ten minutes ago, and GitHub shows this now.
            followed.setReviewedHeadSha(HEAD_SHA);
            followed.setMergeStuckHeadSha(HEAD_SHA);
            followed.setMergeStuckSince(NOW.minusSeconds(10 * 60));
            GithubMergeStatePayload mergeState = new GithubMergeStatePayload(headSha, false, true, mergeStateStatus,
                    true, inMergeQueue);
            when(githubReviewerClient.readMergeState(LISTED_REPOSITORY, NUMBER, NODE_ID)).thenReturn(mergeState);
            theNextStepIs(new AgentReviewValidator(githubClient, githubReviewerClient, organizationMemberQueryService,
                    properties, loggingService).selectMergeRetryStep(followed, mergeState, NOW));

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: the state was handed on, and auto-merge was not changed.
            verify(agentPullRequestService).advanceMergeRetry(followed.getId(), mergeState);
            verifyNothingIsSent();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = AgentMergeRetryStep.class, names = {"NONE", "RECORD_SIGHTING", "FORGET_SIGHTING"})
        @DisplayName("A step that is only stored changes nothing on GitHub and tells nobody")
        void storedStep_doesNothingMore(AgentMergeRetryStep step) {
            // Arrange: storing the step was all there is to do.
            theNextStepIs(step);

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: nothing was sent, closed or reported.
            verifyNothingIsSent();
            verify(agentPullRequestService, never()).closeMergeRetry(any(), any());
            verify(agentPullRequestService, never()).leaveMergeToPerson(any(), any(), any());
        }

        @Test
        @DisplayName("An earlier attempt that left auto-merge on is closed without a report")
        void earlierAttemptWorked_isClosed() {
            // Arrange: the earlier attempt has no stored end, but auto-merge is on.
            theNextStepIs(AgentMergeRetryStep.CLOSE_ATTEMPT);

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: the attempt on the head was closed, and nothing was sent or reported.
            verify(agentPullRequestService).closeMergeRetry(followed.getId(), HEAD_SHA);
            verify(agentPullRequestService, never()).leaveMergeToPerson(any(), any(), any());
            verifyNothingIsSent();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = AgentMergeRetryStep.class, names = {"REPORT_LIMIT", "REPORT_LOST_ATTEMPT"})
        @DisplayName("The last allowed attempt and a lost one are left to a person, each with its own text")
        void limitOrLostAttempt_isLeftToAPerson(AgentMergeRetryStep step) {
            // Arrange: the step asks for a report.
            theNextStepIs(step);
            String comment = AgentPullRequestConstant.COMMENT_MERGE_RETRY_LIMIT;
            if (step == AgentMergeRetryStep.REPORT_LOST_ATTEMPT) {
                comment = AgentPullRequestConstant.COMMENT_MERGE_TURN_ON_LOST;
            }

            // Act: the sweep follows the pull request.
            service.followUpOnMerge(followed.getId());

            // Assert: the head was left to a person once, and nothing was sent.
            verify(agentPullRequestService).leaveMergeToPerson(followed.getId(), HEAD_SHA, comment);
            verifyNothingIsSent();
        }

        // The sweep logs the failure, so it must reach it.
        @Test
        @DisplayName("A step that could not be stored is thrown and nothing is sent")
        void storingTheStepFails_isThrown() {
            // Arrange: the database is down.
            IllegalStateException failure = new IllegalStateException("database down");
            when(agentPullRequestService.advanceMergeRetry(eq(followed.getId()), any())).thenThrow(failure);

            // Act and Assert: the sweep gets that failure, and auto-merge was not changed.
            assertThat(assertThrows(IllegalStateException.class, () -> service.followUpOnMerge(followed.getId())))
                    .isSameAs(failure);
            verifyNothingIsSent();
        }
    }

    // The clearance of the head is the point here, so the real validator judges it.
    @Nested
    @DisplayName("Trying the merge of a stuck pull request again")
    class RetryStuckMerge {

        private static final String LEFT_TO_A_PERSON = "a head left to a person";

        private final UUID rowId = UUID.randomUUID();
        // The row as the sweep read it before the attempt.
        private final AgentPullRequest snapshot = anAgentPullRequestAt(HEAD_SHA, null);
        // The head names another repository, so only the row's own name reaches the listed one.
        private final GithubPullRequestPayload pullRequest = new GithubPullRequestPayload(NUMBER, "Build",
                GithubPullRequestState.OPEN, "octo-dev", "MEMBER", NOW, "https://github.com/korurlabs/oba/pull/42",
                "feat/x", "main", HEAD_SHA, "octo-dev/fork", null, "main", NODE_ID, 120, 30, List.of());
        private final BadGatewayException githubFailure =
                new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);

        // Skills clears the head and auto-merge is on, so each test changes only the fact it is about.
        @BeforeEach
        void aClearedHeadWithAutoMergeOn() {
            snapshot.setId(rowId);
            service = aServiceWith(new AgentReviewValidator(mock(GithubClient.class), githubReviewerClient,
                    mock(OrganizationMemberQueryService.class), properties, loggingService));
            lenient().when(agentPullRequestRepository.findById(rowId)).thenReturn(Optional.of(agentPullRequest));
            lenient().when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
            lenient().when(githubReviewerClient.listCheckRuns(eq(LISTED_REPOSITORY), eq(NUMBER), eq(HEAD_SHA), any(),
                    anyLong())).thenReturn(new GithubCheckRunListPayload(List.of(), true));
            lenient().when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(true);
        }

        // Skills does not clear the head for this reason.
        private void theHeadIsNotClearedBecause(String reason) {
            switch (reason) {
                case "changed agent configuration" -> agentPullRequest.setAgentConfigHeadSha(HEAD_SHA);
                case "failed judgement" -> when(agentRunRepository.findById(openingRunId))
                        .thenThrow(new IllegalStateException("database down"));
                case "ended pull request" -> agentPullRequest.setState(AgentPullRequestState.CLOSED);
                case "newer recorded head" -> agentPullRequest.setHeadSha(NEWER_HEAD_SHA);
                default -> when(agentPullRequestRepository.findById(rowId)).thenReturn(Optional.empty());
            }
        }

        // The row reads as before this often, and then shows what crossed the attempt; the first read is judged.
        private void theAttemptIsCrossedAfterReads(String crossing, int cleanReads) {
            AgentPullRequest crossed = anAgentPullRequestAt(HEAD_SHA, null);
            OngoingStubbing<Optional<AgentPullRequest>> reads = when(agentPullRequestRepository.findById(rowId));
            for (int read = 0; read < cleanReads; read++) {
                reads = reads.thenReturn(Optional.of(agentPullRequest));
            }
            switch (crossing) {
                case REQUEST_FOR_CHANGES -> crossed.setChangesRequestedUrl(REVIEW_URL);
                case LEFT_TO_A_PERSON -> crossed.setMergeLeftToPerson(true);
                case OPEN_RUN -> {
                    crossed.setTicketId(UUID.randomUUID());
                    lenient().when(agentRunRepository.existsByTicketIdAndStateIn(crossed.getTicketId(),
                            AgentRunConstant.OPEN_STATES)).thenReturn(true);
                }
                case "a newer head" -> crossed.setHeadSha(NEWER_HEAD_SHA);
                case "an end" -> crossed.setState(AgentPullRequestState.CLOSED);
                case "changed agent configuration" -> crossed.setAgentConfigHeadSha(HEAD_SHA);
                case "an unchecked push" -> crossed.setUncheckedPushHeadSha(HEAD_SHA);
                case "a head not checked" -> crossed.setNotCheckedHeadSha(HEAD_SHA);
                case NO_ROW -> {
                    reads.thenReturn(Optional.empty());
                    return;
                }
                default -> {
                    reads.thenThrow(new IllegalStateException("database down"));
                    return;
                }
            }
            reads.thenReturn(Optional.of(crossed));
        }

        private void githubFailsTheTurnOff() {
            doThrow(githubFailure).when(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
        }

        private void verifyNeverTurnedOn() {
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        private void verifyNothingIsReported() {
            verify(agentPullRequestService, never()).leaveMergeToPerson(any(), any(), any());
        }

        @Test
        @DisplayName("A cleared head has auto-merge turned off and then on at that head, and the attempt is closed")
        void clearedHead_turnsOffThenOnAtTheHead() {
            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: the row was read in a transaction that ended before anything was sent, and off came before on.
            InOrder order = inOrder(transactionManager, agentPullRequestRepository, githubReviewerClient,
                    agentPullRequestService);
            order.verify(transactionManager).getTransaction(any());
            order.verify(agentPullRequestRepository).findById(rowId);
            order.verify(transactionManager).commit(any());
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(agentPullRequestRepository).findById(rowId);
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            order.verify(agentPullRequestRepository).findById(rowId);
            order.verify(agentPullRequestService).closeMergeRetry(rowId, HEAD_SHA);
            verifyNothingIsReported();
        }

        // GitHub may have turned it off without answering, so stopping here could leave it off in silence.
        @Test
        @DisplayName("A cleared head still gets auto-merge turned on after a turn-off that failed")
        void clearedHeadTurnOffFails_stillTurnsOn() {
            // Arrange: GitHub does not confirm the turn-off.
            githubFailsTheTurnOff();

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: auto-merge was turned on at the head, and the attempt closed without a report.
            verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            verify(agentPullRequestService).closeMergeRetry(rowId, HEAD_SHA);
            verifyNothingIsReported();
        }

        @ParameterizedTest(name = "{0}, turn-off fails: {1}")
        @CsvSource({"changed agent configuration, false", "failed judgement, false", "ended pull request, false",
                "newer recorded head, false", "missing row, false", "changed agent configuration, true",
                "failed judgement, true"})
        @DisplayName("A head that is not cleared has auto-merge turned off, never on, and is reported once")
        void headNotCleared_turnsOffAndReports(String reason, boolean turnOffFails) {
            // Arrange: the head is not cleared, and the text says whether auto-merge may still be on.
            theHeadIsNotClearedBecause(reason);
            String comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED;
            if (turnOffFails) {
                githubFailsTheTurnOff();
                comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED_STILL_ON;
            }

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: one turn-off was sent and no turn-on, and a person was told once.
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            verifyNeverTurnedOn();
            verify(agentPullRequestService).leaveMergeToPerson(rowId, HEAD_SHA, comment);
            verify(agentPullRequestService, never()).closeMergeRetry(any(), any());
        }

        // GitHub also refuses the turn-on when a commit landed after the approved head.
        // It may also have acted without answering, so a head that may no longer merge gets a second turn-off.
        @ParameterizedTest(name = "turn-off fails: {0}, changes requested meanwhile: {1}")
        @CsvSource({"false, false, 1", "true, false, 1", "false, true, 2", "true, true, 2"})
        @DisplayName("A turn-on that fails is reported once and the attempt is not closed as done")
        void turnOnFails_isReported(boolean turnOffFails, boolean changesRequested, int turnOffs) {
            // Arrange: GitHub refuses the head.
            doThrow(githubFailure).when(githubReviewerClient)
                    .enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            if (turnOffFails) {
                githubFailsTheTurnOff();
            }
            if (changesRequested) {
                theAttemptIsCrossedAfterReads(REQUEST_FOR_CHANGES, 2);
            }
            String comment = AgentPullRequestConstant.COMMENT_MERGE_TURN_ON_LOST;
            if (turnOffFails && changesRequested) {
                comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED_STILL_ON;
            }

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: a person was told that auto-merge may be off, or may still be on for a head that may not merge.
            verify(githubReviewerClient, times(turnOffs)).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            verify(agentPullRequestService).leaveMergeToPerson(rowId, HEAD_SHA, comment);
            verify(agentPullRequestService, never()).closeMergeRetry(any(), any());
        }

        @ParameterizedTest(name = "{0}, turn-off fails: {1}")
        @CsvSource({REQUEST_FOR_CHANGES + ", false", OPEN_RUN + ", false", LEFT_TO_A_PERSON + ", false",
                FAILED_READ + ", false", NO_ROW + ", false", "a newer head, false", "an end, false",
                "changed agent configuration, false", "an unchecked push, false", "a head not checked, false",
                REQUEST_FOR_CHANGES + ", true"})
        @DisplayName("A cleared head that something crosses before the turn-on stays off and is reported")
        void crossedBeforeTheTurnOn_neverTurnsOn(String crossing, boolean turnOffFails) {
            // Arrange: only the read that judges the head comes before the crossing.
            theAttemptIsCrossedAfterReads(crossing, 1);
            String comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED;
            if (turnOffFails) {
                githubFailsTheTurnOff();
                comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED_STILL_ON;
            }

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: auto-merge went off once and never on, and a person was told.
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            verifyNeverTurnedOn();
            verify(agentPullRequestService).leaveMergeToPerson(rowId, HEAD_SHA, comment);
            verify(agentPullRequestService, never()).closeMergeRetry(any(), any());
        }

        @ParameterizedTest(name = "{0}, second turn-off fails: {1}")
        @CsvSource({REQUEST_FOR_CHANGES + ", false", OPEN_RUN + ", false", LEFT_TO_A_PERSON + ", false",
                FAILED_READ + ", false", REQUEST_FOR_CHANGES + ", true"})
        @DisplayName("A cleared head that something crosses during the turn-on has auto-merge turned off again")
        void crossedDuringTheTurnOn_turnsOffAgain(String crossing, boolean secondTurnOffFails) {
            // Arrange: the row still reads clean right before the turn-on.
            theAttemptIsCrossedAfterReads(crossing, 2);
            String comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED;
            if (secondTurnOffFails) {
                doNothing().doThrow(githubFailure).when(githubReviewerClient)
                        .disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
                comment = AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED_STILL_ON;
            }

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: the last change turned auto-merge off, and a person was told instead of closing the attempt.
            InOrder order = inOrder(githubReviewerClient, agentPullRequestService);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            order.verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            order.verify(agentPullRequestService).leaveMergeToPerson(rowId, HEAD_SHA, comment);
            verify(agentPullRequestService, never()).closeMergeRetry(any(), any());
        }

        // A dismissed request stays on the row, and an approval clears it; GitHub shows both as approved again.
        @ParameterizedTest(name = "cleared by an approval meanwhile: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("A request for changes from before the attempt does not stop it")
        void olderRequestForChanges_stillTurnsOn(boolean clearedMeanwhile) {
            // Arrange: the sweep already read the link of that request.
            snapshot.setChangesRequestedUrl(EARLIER_URL);
            if (!clearedMeanwhile) {
                agentPullRequest.setChangesRequestedUrl(EARLIER_URL);
            }

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: auto-merge was turned on, and the attempt closed without a report.
            verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            verify(agentPullRequestService).closeMergeRetry(rowId, HEAD_SHA);
            verifyNothingIsReported();
        }

        @ParameterizedTest(name = "cleared: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("Auto-merge that a person turned off meanwhile stays off, without a report")
        void autoMergeFoundOff_staysOff(boolean cleared) {
            // Arrange: auto-merge is off by now.
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenReturn(false);
            if (!cleared) {
                theHeadIsNotClearedBecause("changed agent configuration");
            }

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: nothing was sent or reported, and the attempt was closed.
            verify(githubReviewerClient, never()).disableAutoMerge(any(), anyInt(), any());
            verifyNeverTurnedOn();
            verifyNothingIsReported();
            verify(agentPullRequestService).closeMergeRetry(rowId, HEAD_SHA);
        }

        // Auto-merge may be off by a person's hand, so it is not turned on; a later sweep sees how it stands.
        @Test
        @DisplayName("When auto-merge cannot be read, a cleared head gets no change and its attempt stays open")
        void readFailsForClearedHead_leavesTheAttemptOpen() {
            // Arrange: GitHub does not answer the read.
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenThrow(githubFailure);

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: nothing was sent, reported or closed.
            verify(githubReviewerClient, never()).disableAutoMerge(any(), anyInt(), any());
            verifyNeverTurnedOn();
            verifyNoInteractions(agentPullRequestService);
        }

        @ParameterizedTest(name = "crossed after it was cleared: {0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("When auto-merge cannot be read, a head that may not merge has it turned off anyway")
        void readFailsForUnclearedHead_turnsOffAndReports(boolean crossed) {
            // Arrange: GitHub does not answer the read, and the head is not cleared or lost its clearance.
            when(githubReviewerClient.isAutoMergeOn(LISTED_REPOSITORY, NUMBER)).thenThrow(githubFailure);
            if (crossed) {
                theAttemptIsCrossedAfterReads(REQUEST_FOR_CHANGES, 1);
            } else {
                theHeadIsNotClearedBecause("changed agent configuration");
            }

            // Act: the merge is tried again.
            service.retryStuckMerge(snapshot, pullRequest);

            // Assert: auto-merge was turned off and not on, and a person was told.
            verify(githubReviewerClient).disableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID);
            verifyNeverTurnedOn();
            verify(agentPullRequestService).leaveMergeToPerson(rowId, HEAD_SHA,
                    AgentPullRequestConstant.COMMENT_MERGE_NOT_CLEARED);
        }

        // The sweep logs the failure, and the attempt that stays open is settled by a later sweep.
        @Test
        @DisplayName("An end that could not be stored is thrown and not reported as a failed turn-on")
        void closingFails_isThrown() {
            // Arrange: the database goes down after the turn-on.
            IllegalStateException failure = new IllegalStateException("database down");
            doThrow(failure).when(agentPullRequestService).closeMergeRetry(rowId, HEAD_SHA);

            // Act and Assert: the caller gets that failure, and nobody was told that auto-merge is off.
            assertThat(assertThrows(IllegalStateException.class, () -> service.retryStuckMerge(snapshot, pullRequest)))
                    .isSameAs(failure);
            verifyNothingIsReported();
        }
    }

    @Nested
    @DisplayName("Telling whether an open run holds the review of a pull request")
    class IsReviewHeldByOpenRun {

        /** Only an open run of the ticket holds the review of an agent's pull request. */
        @ParameterizedTest(name = "open run: {0}")
        @ValueSource(booleans = {true, false})
        @DisplayName("The review of an agent's pull request is held exactly while its ticket has an open run")
        void agentPullRequest_isHeldOnlyDuringAnOpenRun(boolean openRun) {
            // Arrange: an agent run opened the pull request, and its ticket has an open run or none.
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(agentPullRequest));
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(openRun);

            // Act: a delivery asks whether the review is held.
            boolean held = service.isReviewHeldByOpenRun(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: the open run alone decides.
            assertThat(held).isEqualTo(openRun);
        }

        /** A person's pull request has no ticket whose runs could hold it. */
        @Test
        @DisplayName("The review of a pull request no agent run opened is not held, and no run is read")
        void noRow_isNotHeldAndReadsNoRun() {
            // Arrange: Skills has no row of the pull request.
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.empty());

            // Act: a delivery asks whether the review is held.
            boolean held = service.isReviewHeldByOpenRun(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: the review is not held, and no run was read.
            assertThat(held).isFalse();
            verifyNoInteractions(agentRunRepository);
        }
    }

    @Nested
    @DisplayName("Asking the reviewer agent again for a missing review")
    class AskForMissingReview {

        /** An agent's open pull request whose head was asked for once, 31 minutes ago. */
        private final AgentPullRequest askedOnce = AgentPullRequest.builder().id(UUID.randomUUID())
                .organizationId(organizationId).ticketId(ticketId).repositoryFullName(LISTED_REPOSITORY).number(NUMBER)
                .headSha(HEAD_SHA)
                .reviewFiredHeadSha(HEAD_SHA).reviewFiredAt(NOW.minusSeconds(31 * 60)).reviewFireCount(1).build();

        /** The head is due, GitHub shows the pull request, and the rules of a delivery ask for its review. */
        private void theHeadIsDueAndWanted() {
            when(agentReviewValidator.isReviewAskDue(askedOnce, reviewerAgentUserId, NOW)).thenReturn(true);
            when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
            when(agentReviewValidator.isOpenPullRequestReviewWanted(askedOnce, pullRequest, reviewerAgentUserId))
                    .thenReturn(true);
        }

        /** The entry has a folder, GitHub shows the pull request, and its head relates to the folder as given. */
        private void theHeadInAFolderIs(AgentReviewFolderState state) {
            when(agentReviewFolderValidator.isLimitedToFolder(LISTED_REPOSITORY)).thenReturn(true);
            when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
            when(agentPullRequestService.applyFolderLimit(organizationId, LISTED_REPOSITORY, NUMBER, "main", "main",
                    HEAD_SHA, true)).thenReturn(state);
        }

        /** A repository without a folder has no limit, so the sweep costs what it did before. */
        @Test
        @DisplayName("A due head of a whole repository is read once and no folder limit is applied")
        void wholeRepository_readsNothingMore() {
            // Arrange: the head is due and wanted, and its repository is listed as a whole.
            theHeadIsDueAndWanted();

            // Act: the sweep asks for the pull request.
            service.askForMissingReview(askedOnce);

            // Assert: the pull request was read once, and no limit was applied.
            verify(agentReviewValidator).ensurePullRequestExists(LISTED_REPOSITORY, NUMBER);
            verifyNoInteractions(agentPullRequestService);
        }

        /** The default branch can move after the verdict, so a head that is not due is limited as well. */
        @Test
        @DisplayName("A head in a folder that needs no ask still has the limit applied")
        void reviewedOrRefusedHead_stillAppliesTheLimit() {
            // Arrange: the head fits the folder now, but was refused before, has its verdict and is not due.
            askedOnce.setReviewedHeadSha(HEAD_SHA);
            askedOnce.setFolderRefusedHeadSha(HEAD_SHA);
            theHeadInAFolderIs(AgentReviewFolderState.INSIDE);
            when(agentReviewValidator.isReviewAskDue(askedOnce, reviewerAgentUserId, NOW)).thenReturn(false);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: the limit was applied, and nobody was asked.
            assertThat(asked).isFalse();
            verify(agentPullRequestService).applyFolderLimit(organizationId, LISTED_REPOSITORY, NUMBER, "main",
                    "main", HEAD_SHA, true);
            verifyNoInteractions(agentPullRequestRepository, agentRoutineService);
        }

        /** A refusal is no verdict, so a head that fits after the folder changed gets its review. */
        @Test
        @DisplayName("A head refused before that fits the folder now is asked for")
        void refusedHeadThatFitsAgain_isAskedFor() {
            // Arrange: the head was reported as outside before, fits now, and is due and wanted.
            askedOnce.setFolderRefusedHeadSha(HEAD_SHA);
            theHeadInAFolderIs(AgentReviewFolderState.INSIDE);
            theHeadIsDueAndWanted();
            when(agentPullRequestRepository.claimReviewAsk(askedOnce.getId(), HEAD_SHA, askedOnce.getReviewFiredAt(),
                    NOW)).thenReturn(1);

            // Act and Assert: the sweep asks for its review.
            assertThat(service.askForMissingReview(askedOnce)).isTrue();
        }

        /** Every state but inside counts against the agent, an unread head included. */
        @ParameterizedTest(name = "{0}")
        @EnumSource(value = AgentReviewFolderState.class, names = "INSIDE", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A head that is not inside the folder is not claimed or asked for")
        void notInside_asksNothing(AgentReviewFolderState state) {
            // Arrange: the head is not known to fit the folder, and would be asked for if it did.
            theHeadInAFolderIs(state);
            lenient().when(agentReviewValidator.isReviewAskDue(askedOnce, reviewerAgentUserId, NOW)).thenReturn(true);
            lenient().when(agentReviewValidator.isOpenPullRequestReviewWanted(askedOnce, pullRequest,
                    reviewerAgentUserId)).thenReturn(true);
            lenient().when(agentPullRequestRepository.claimReviewAsk(askedOnce.getId(), HEAD_SHA,
                    askedOnce.getReviewFiredAt(), NOW)).thenReturn(1);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: nothing was claimed or fired.
            assertThat(asked).isFalse();
            verifyNoInteractions(agentPullRequestRepository, agentRoutineService);
        }

        /** An approval during an open run is refused, so the head keeps its asks; the folder limit still holds. */
        @Test
        @DisplayName("A due head whose ticket has an open run has the limit applied but is not claimed or asked for")
        void openRun_appliesTheLimitAndAsksNothing() {
            // Arrange: the head fits the folder and would be asked for, but its ticket has an open run.
            theHeadInAFolderIs(AgentReviewFolderState.INSIDE);
            when(agentReviewValidator.isReviewAskDue(askedOnce, reviewerAgentUserId, NOW)).thenReturn(true);
            when(agentRunRepository.existsByTicketIdAndStateIn(ticketId, AgentRunConstant.OPEN_STATES))
                    .thenReturn(true);
            lenient().when(agentReviewValidator.isOpenPullRequestReviewWanted(askedOnce, pullRequest,
                    reviewerAgentUserId)).thenReturn(true);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: the limit was applied, and nothing was claimed or fired.
            assertThat(asked).isFalse();
            verify(agentPullRequestService).applyFolderLimit(organizationId, LISTED_REPOSITORY, NUMBER, "main",
                    "main", HEAD_SHA, true);
            verifyNoInteractions(agentPullRequestRepository, agentRoutineService);
        }

        /** The head that was judged is the head asked for, so GitHub is read only once. */
        @Test
        @DisplayName("A due and wanted head inside the folder is claimed and the reviewer fired after one read")
        void inside_asksAsForAWholeRepository() {
            // Arrange: the head fits the folder, is due and wanted, and the claim succeeds.
            theHeadInAFolderIs(AgentReviewFolderState.INSIDE);
            theHeadIsDueAndWanted();
            when(agentPullRequestRepository.claimReviewAsk(askedOnce.getId(), HEAD_SHA, askedOnce.getReviewFiredAt(),
                    NOW)).thenReturn(1);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: the reviewer was fired, and the pull request was read once.
            assertThat(asked).isTrue();
            verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), anyString());
            verify(agentReviewValidator).ensurePullRequestExists(LISTED_REPOSITORY, NUMBER);
        }

        /** Skills' record decides first, so a head that is not due costs no GitHub read and no fire. */
        @Test
        @DisplayName("A head that is not due is not read on GitHub, claimed or asked for")
        void notDue_readsNothingAndAsksNothing() {
            // Arrange: the head is not due.
            when(agentReviewValidator.isReviewAskDue(askedOnce, reviewerAgentUserId, NOW)).thenReturn(false);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: nothing was read, claimed or fired.
            assertThat(asked).isFalse();
            verify(agentReviewValidator, never()).ensurePullRequestExists(any(), anyInt());
            verifyNoInteractions(agentPullRequestRepository, agentRunRepository, agentRoutineService);
        }

        /** A due head the rules of a delivery ask no review for is left alone. */
        @Test
        @DisplayName("A due head the delivery rules ask no review for is not claimed or asked for")
        void dueButNotWanted_asksNothing() {
            // Arrange: the head is due, but GitHub shows a pull request the rules ask no review for.
            when(agentReviewValidator.isReviewAskDue(askedOnce, reviewerAgentUserId, NOW)).thenReturn(true);
            when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
            when(agentReviewValidator.isOpenPullRequestReviewWanted(askedOnce, pullRequest, reviewerAgentUserId))
                    .thenReturn(false);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: nothing was claimed or fired.
            assertThat(asked).isFalse();
            verifyNoInteractions(agentPullRequestRepository, agentRoutineService);
        }

        /** A wanted head is claimed on the ask the sweep read and then asked for with a delivery's fire text. */
        @Test
        @DisplayName("A due and wanted head is claimed and the reviewer fired once with the repository, number and head")
        void dueAndWanted_claimsAndFiresTheReviewer() {
            // Arrange: the head is due and wanted, the claim succeeds and the routine starts.
            theHeadIsDueAndWanted();
            when(agentPullRequestRepository.claimReviewAsk(askedOnce.getId(), HEAD_SHA, askedOnce.getReviewFiredAt(),
                    NOW)).thenReturn(1);
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, null, null)));

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: the claim came before the one fire, whose text names the repository, the number and the head.
            assertThat(asked).isTrue();
            ArgumentCaptor<String> fireText = ArgumentCaptor.forClass(String.class);
            InOrder order = inOrder(agentPullRequestRepository, agentRoutineService);
            order.verify(agentPullRequestRepository).claimReviewAsk(askedOnce.getId(), HEAD_SHA,
                    askedOnce.getReviewFiredAt(), NOW);
            order.verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), fireText.capture());
            assertThat(JsonUtil.fromJson(fireText.getValue(), Map.class)).isEqualTo(Map.of("v", 1, "kind",
                    "PR_REVIEW", "repository", LISTED_REPOSITORY, "number", NUMBER, "headSha", HEAD_SHA));
        }

        /** A head nobody asked about has no last ask to compare, so it is claimed by its first-ask claim. */
        @Test
        @DisplayName("A head never asked about is claimed by the first-ask claim and the reviewer fired once")
        void neverAsked_claimsTheFirstAskAndFiresTheReviewer() {
            // Arrange: the head was never asked about, it is due and wanted, the claim succeeds and the routine starts.
            AgentPullRequest neverAsked = AgentPullRequest.builder().id(UUID.randomUUID())
                    .organizationId(organizationId).repositoryFullName(LISTED_REPOSITORY).number(NUMBER)
                    .headSha(HEAD_SHA).reviewFireCount(0).build();
            when(agentReviewValidator.isReviewAskDue(neverAsked, reviewerAgentUserId, NOW)).thenReturn(true);
            when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
            when(agentReviewValidator.isOpenPullRequestReviewWanted(neverAsked, pullRequest, reviewerAgentUserId))
                    .thenReturn(true);
            when(agentPullRequestRepository.claimFirstReviewAsk(neverAsked.getId(), HEAD_SHA, NOW)).thenReturn(1);
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, null, null)));

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(neverAsked);

            // Assert: the first-ask claim came before the one fire, and the later-ask claim was not used.
            assertThat(asked).isTrue();
            InOrder order = inOrder(agentPullRequestRepository, agentRoutineService);
            order.verify(agentPullRequestRepository).claimFirstReviewAsk(neverAsked.getId(), HEAD_SHA, NOW);
            order.verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), anyString());
            verify(agentPullRequestRepository, never()).claimReviewAsk(any(), any(), any(), any());
        }

        /** A delivery or another instance's sweep that asked first keeps its ask, so the head is asked for once. */
        @Test
        @DisplayName("A lost claim fires nothing")
        void claimLost_firesNothing() {
            // Arrange: the head is due and wanted, but the row changed since the sweep read it.
            theHeadIsDueAndWanted();
            when(agentPullRequestRepository.claimReviewAsk(askedOnce.getId(), HEAD_SHA, askedOnce.getReviewFiredAt(),
                    NOW)).thenReturn(0);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: nothing was fired.
            assertThat(asked).isFalse();
            verifyNoInteractions(agentRoutineService);
        }

        /** The reviewer reads the description, so the hosted credit goes after the claim and before the fire. */
        @Test
        @DisplayName("A due and wanted head has the hosted credit taken off its description after the claim and before "
                + "the fire")
        void dueAndWanted_removesTheHostedCreditBeforeTheFire() {
            // Arrange: the head is due and wanted, the claim succeeds, and the description ends with the hosted credit.
            theHeadIsDueAndWanted();
            when(agentPullRequestRepository.claimReviewAsk(askedOnce.getId(), HEAD_SHA, askedOnce.getReviewFiredAt(),
                    NOW)).thenReturn(1);
            when(agentPullRequestRepository.findIdOf(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(askedOnce.getId()));
            when(githubReviewerClient.findPullRequestDescription(LISTED_REPOSITORY, NUMBER))
                    .thenReturn(AGENT_DESCRIPTION + HOSTED_CREDIT);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: the claim, then the description without the credit, then the fire.
            assertThat(asked).isTrue();
            InOrder order = inOrder(agentPullRequestRepository, githubReviewerClient, agentRoutineService);
            order.verify(agentPullRequestRepository).claimReviewAsk(askedOnce.getId(), HEAD_SHA,
                    askedOnce.getReviewFiredAt(), NOW);
            order.verify(githubReviewerClient).updatePullRequestDescription(LISTED_REPOSITORY, NUMBER,
                    AGENT_DESCRIPTION);
            order.verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), anyString());
        }

        /** A credit left in place is visible to the reviewer, so a failed read never holds the review back. */
        @Test
        @DisplayName("A description that cannot be read still fires the reviewer")
        void descriptionReadFails_stillFiresTheReviewer() {
            // Arrange: the head is due and wanted and the claim succeeds, but GitHub cannot be reached.
            theHeadIsDueAndWanted();
            when(agentPullRequestRepository.claimReviewAsk(askedOnce.getId(), HEAD_SHA, askedOnce.getReviewFiredAt(),
                    NOW)).thenReturn(1);
            when(agentPullRequestRepository.findIdOf(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(askedOnce.getId()));
            when(githubReviewerClient.findPullRequestDescription(LISTED_REPOSITORY, NUMBER))
                    .thenThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE));

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: the reviewer was fired anyway, and no description was sent.
            assertThat(asked).isTrue();
            verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), anyString());
            verify(githubReviewerClient, never()).updatePullRequestDescription(any(), anyInt(), any());
        }

        /** The last ask a head may get warns, so a person reviews it if this ask brings no verdict either. */
        @Test
        @DisplayName("The last ask a head may get is logged at warn")
        void lastAsk_warns() {
            // Arrange: the head is due and wanted, the claim succeeds, and this is the last ask it may get.
            theHeadIsDueAndWanted();
            when(agentPullRequestRepository.claimReviewAsk(askedOnce.getId(), HEAD_SHA, askedOnce.getReviewFiredAt(),
                    NOW)).thenReturn(1);
            when(agentReviewValidator.isLastReviewAsk(askedOnce)).thenReturn(true);

            // Act: the sweep asks for the pull request.
            boolean asked = service.askForMissingReview(askedOnce);

            // Assert: the ask went out, and the warning names the pull request, its head and the allowed asks.
            assertThat(asked).isTrue();
            verify(loggingService).warn(any(), eq(LogLayer.SERVICE), eq(AgentReviewServiceLogConstant.REVIEW_LAST_ASK),
                    eq(askedOnce.getId()), eq(LISTED_REPOSITORY), eq(NUMBER), eq(HEAD_SHA), eq(3));
        }
    }

    @Nested
    @DisplayName("Removing the hosted credit from an agent pull request's description")
    class RemoveHostedCredit {

        /** An agent run opened the pull request, and GitHub shows it with this description. */
        private void anAgentRunOpenedThePullRequestWith(String description) {
            when(agentPullRequestRepository.findIdOf(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(UUID.randomUUID()));
            when(githubReviewerClient.findPullRequestDescription(LISTED_REPOSITORY, NUMBER)).thenReturn(description);
        }

        /** The credit the agent cannot remove is taken off, and what the agent wrote stays as it was. */
        @Test
        @DisplayName("A description that ends with the hosted credit is sent back without it, the rest unchanged")
        void trailingCredit_isRemovedAndTheRestKept() {
            // Arrange: the agent's description ends with the separator and the credit line, after blank lines.
            anAgentRunOpenedThePullRequestWith(AGENT_DESCRIPTION + HOSTED_CREDIT);

            // Act: the credit is removed before the review is asked for.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: the description went back exactly as the agent wrote it.
            verify(githubReviewerClient).updatePullRequestDescription(LISTED_REPOSITORY, NUMBER, AGENT_DESCRIPTION);
        }

        /** A description edited on GitHub's website may use Windows line breaks, which must not hide the credit. */
        @Test
        @DisplayName("A description with Windows line breaks loses the credit and keeps its own line breaks")
        void windowsLineBreaks_creditRemovedAndLineBreaksKept() {
            // Arrange: every line break of the description, the credit's included, is a Windows line break.
            String agentText = "Adds the null check.\r\n\r\n<!-- skills-agent:f1e0e251-6728-4505-b5da-7805a0841b59 -->";
            anAgentRunOpenedThePullRequestWith(agentText
                    + "\r\n\r\n\r\n---\r\n_Generated by [Claude Code](https://claude.ai/code)_");

            // Act: the credit is removed before the review is asked for.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: the description went back without the credit, with its Windows line breaks.
            verify(githubReviewerClient).updatePullRequestDescription(LISTED_REPOSITORY, NUMBER, agentText);
        }

        /** A description is read in one pass, so a flood of blank lines cannot exhaust the stack or stall the ask. */
        @Test
        @DisplayName("A description with 100000 blank lines before the credit loses the credit within a second")
        void manyBlankLinesBeforeTheCredit_creditRemovedQuickly() {
            // Arrange: 100000 blank lines stand between the agent's text and the credit.
            anAgentRunOpenedThePullRequestWith(AGENT_DESCRIPTION + "\n".repeat(100_000) + HOSTED_CREDIT);

            // Act: the credit is removed before the review is asked for, within a second.
            assertTimeout(Duration.ofSeconds(1),
                    () -> service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER));

            // Assert: the description went back as the agent wrote it, without the blank lines and the credit.
            verify(githubReviewerClient).updatePullRequestDescription(LISTED_REPOSITORY, NUMBER, AGENT_DESCRIPTION);
        }

        /** A description without the credit is not edited. */
        @Test
        @DisplayName("A description that does not end with the hosted credit is not edited")
        void noCredit_sendsNoEdit() {
            // Arrange: the agent's description has no credit.
            anAgentRunOpenedThePullRequestWith(AGENT_DESCRIPTION);

            // Act: the credit is removed before the review is asked for.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: no edit was sent.
            verify(githubReviewerClient, never()).updatePullRequestDescription(any(), anyInt(), any());
        }

        /** Only the very end is the hosted environment's; the same lines elsewhere are the author's own text. */
        @Test
        @DisplayName("A credit with text after it is not edited")
        void creditInTheMiddle_sendsNoEdit() {
            // Arrange: the credit lines stand in the middle of the description, with the agent's text after them.
            anAgentRunOpenedThePullRequestWith(AGENT_DESCRIPTION + HOSTED_CREDIT + "\n\nMore of the agent's text.");

            // Act: the credit is removed before the review is asked for.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: no edit was sent.
            verify(githubReviewerClient, never()).updatePullRequestDescription(any(), anyInt(), any());
        }

        /** Only the separator line and the credit line together are the hosted environment's ending. */
        @Test
        @DisplayName("A credit line without the separator line above it is not edited")
        void creditWithoutSeparator_sendsNoEdit() {
            // Arrange: the description ends with the credit line, but without the separator line above it.
            anAgentRunOpenedThePullRequestWith(AGENT_DESCRIPTION
                    + "\n\n_Generated by [Claude Code](https://claude.ai/code)_");

            // Act: the credit is removed before the review is asked for.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: no edit was sent.
            verify(githubReviewerClient, never()).updatePullRequestDescription(any(), anyInt(), any());
        }

        /** A pull request without a description has nothing to edit. */
        @Test
        @DisplayName("A pull request without a description is not edited")
        void noDescription_sendsNoEdit() {
            // Arrange: GitHub shows the agent's pull request without a description.
            anAgentRunOpenedThePullRequestWith(null);

            // Act: the credit is removed before the review is asked for.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: no edit was sent.
            verify(githubReviewerClient, never()).updatePullRequestDescription(any(), anyInt(), any());
        }

        /** A person's description stays theirs, so it is not even read. */
        @Test
        @DisplayName("A pull request no agent run opened is neither read nor edited")
        void pullRequestOfAPerson_isNotRead() {
            // Arrange: no agent run opened the pull request.
            when(agentPullRequestRepository.findIdOf(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.empty());

            // Act: the credit is removed before the review is asked for.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: GitHub was not called.
            verifyNoInteractions(githubReviewerClient);
        }

        /** A failed read must not stop the review ask, so it is logged at error and not thrown. */
        @Test
        @DisplayName("A failed read is logged at error, nothing is edited and nothing is thrown")
        void readFails_logsAtErrorWithoutThrowing() {
            // Arrange: an agent run opened the pull request, but GitHub cannot be reached.
            when(agentPullRequestRepository.findIdOf(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(UUID.randomUUID()));
            BadGatewayException failure = new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE);
            when(githubReviewerClient.findPullRequestDescription(LISTED_REPOSITORY, NUMBER)).thenThrow(failure);

            // Act: the credit is removed before the review is asked for; it returns without throwing.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: the failure was logged at error, and no edit was sent.
            verify(loggingService).error(any(), eq(LogLayer.SERVICE),
                    eq(AgentReviewServiceLogConstant.HOSTED_CREDIT_READ_FAILED), eq(failure), eq(LISTED_REPOSITORY),
                    eq(NUMBER));
            verify(githubReviewerClient, never()).updatePullRequestDescription(any(), anyInt(), any());
        }

        /** A failed edit must not stop the review ask either, so it is logged at error and not thrown. */
        @Test
        @DisplayName("A failed edit is logged at error and nothing is thrown")
        void editFails_logsAtErrorWithoutThrowing() {
            // Arrange: the agent's description ends with the credit, but GitHub refuses the edit.
            anAgentRunOpenedThePullRequestWith(AGENT_DESCRIPTION + HOSTED_CREDIT);
            BadGatewayException failure =
                    new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_CREDENTIALS_REFUSED);
            doThrow(failure).when(githubReviewerClient).updatePullRequestDescription(LISTED_REPOSITORY, NUMBER,
                    AGENT_DESCRIPTION);

            // Act: the credit is removed before the review is asked for; it returns without throwing.
            service.removeHostedCredit(organizationId, LISTED_REPOSITORY, NUMBER);

            // Assert: the failure was logged at error.
            verify(loggingService).error(any(), eq(LogLayer.SERVICE),
                    eq(AgentReviewServiceLogConstant.HOSTED_CREDIT_REMOVE_FAILED), eq(failure), eq(LISTED_REPOSITORY),
                    eq(NUMBER));
        }
    }
}
