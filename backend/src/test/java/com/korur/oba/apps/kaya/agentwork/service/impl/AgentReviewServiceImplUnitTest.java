package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.service.AgentReviewServiceLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewAutoMerge;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapperImpl;
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPullRequestRepository;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;

@ExtendWith(MockitoExtension.class)
class AgentReviewServiceImplUnitTest {

    private static final String REQUESTED_REPOSITORY = "korurlabs/OBA";
    private static final String LISTED_REPOSITORY = "korurlabs/oba";
    private static final int NUMBER = 42;
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String BODY = "backend/src/Foo.java:12 the null check is missing";
    private static final String REVIEW_URL = "https://github.com/korurlabs/oba/pull/42#pullrequestreview-80";
    private static final String NODE_ID = "PR_kwDOAbc42";
    private static final Instant NOW = Instant.parse("2026-12-10T12:00:00Z");

    @Mock
    private AgentReviewValidator agentReviewValidator;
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
    private final GithubPullRequestPayload pullRequest = new GithubPullRequestPayload(NUMBER, "Build",
            GithubPullRequestState.OPEN, "octo-dev", "MEMBER", Instant.parse("2026-12-10T08:00:00Z"),
            "https://github.com/korurlabs/oba/pull/42", "feat/x", "main", HEAD_SHA, LISTED_REPOSITORY, null, "main",
            NODE_ID, 120, 30);

    private final UUID openingRunId = UUID.randomUUID();
    private final UUID openingAgentId = UUID.randomUUID();
    private final AgentRun openingRun = AgentRun.builder().id(openingRunId).organizationId(organizationId)
            .agentUserId(openingAgentId).build();
    private final AgentPullRequest agentPullRequest = AgentPullRequest.builder().organizationId(organizationId)
            .agentRunId(openingRunId).repositoryFullName(LISTED_REPOSITORY).number(NUMBER).headSha(HEAD_SHA).build();

    private final UUID reviewerAgentUserId = UUID.randomUUID();
    private AgentReviewProperties properties;
    private AgentReviewServiceImpl service;

    @BeforeEach
    void setUp() {
        properties = new AgentReviewProperties();
        properties.setAgentUserId(reviewerAgentUserId);
        service = new AgentReviewServiceImpl(agentReviewValidator, githubReviewerClient, agentPullRequestRepository,
                agentRunRepository, agentPullRequestService, new AgentRunMapperImpl(), properties,
                agentRoutineService, new TransactionTemplate(transactionManager), Clock.fixed(NOW, ZoneOffset.UTC),
                loggingService);
    }

    /** Every check passes, and GitHub stores the review with the event and in the state given. */
    private void everyCheckPassesAndGithubStoresTheReview(String event, String state) {
        when(agentReviewValidator.ensureRepositoryListed(REQUESTED_REPOSITORY)).thenReturn(LISTED_REPOSITORY);
        when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
        when(githubReviewerClient.createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, event, BODY))
                .thenReturn(new GithubReviewPayload(80L, "reviewer-agent-1", "User", state, BODY, HEAD_SHA,
                        REVIEW_URL, Instant.parse("2026-12-10T10:00:00Z")));
    }

    /** An agent run's pull request whose head Kaya has not checked yet, as a run links it before the sweep. */
    private AgentPullRequest anAgentPullRequestNotCheckedYet() {
        return AgentPullRequest.builder().id(UUID.randomUUID()).organizationId(organizationId).agentRunId(openingRunId)
                .repositoryFullName(LISTED_REPOSITORY).number(NUMBER).headSha(HEAD_SHA).notCheckedHeadSha(HEAD_SHA)
                .build();
    }

    /**
     * A run of another agent than the reviewer opened the pull request, and Kaya cleared its approved head for
     * auto-merge.
     */
    private void anAgentPullRequestKayaHasCleared() {
        when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                .thenReturn(Optional.of(agentPullRequest));
        when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
        when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA, LISTED_REPOSITORY,
                openingAgentId)).thenReturn(true);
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
            order.verify(agentReviewValidator).ensureRepositoryListed(REQUESTED_REPOSITORY);
            order.verify(agentReviewValidator).ensureGithubEnabled(organizationId);
            order.verify(agentReviewValidator).ensurePullRequestExists(LISTED_REPOSITORY, NUMBER);
            order.verify(agentReviewValidator).ensurePullRequestOpen(pullRequest, LISTED_REPOSITORY);
            order.verify(agentReviewValidator).ensureAuthorIsMember(pullRequest, organizationId, LISTED_REPOSITORY);
            order.verify(agentReviewValidator).ensureHeadCurrent(pullRequest, HEAD_SHA, LISTED_REPOSITORY);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "APPROVED", REVIEW_URL,
                    AgentReviewAutoMerge.NOT_REQUESTED));
        }

        /** An approved pull request of an agent run that Kaya cleared is merged by GitHub once its rules pass. */
        @Test
        @DisplayName("An approval of a pull request an agent run opened and Kaya cleared turns on auto-merge for the "
                + "approved head")
        void approvalOfClearedAgentPullRequest_enablesAutoMergeOnTheApprovedHead() {
            // Arrange: GitHub stores the approval, an agent run opened the pull request, and Kaya cleared it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestKayaHasCleared();

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: auto-merge was turned on for the pull request's node at the approved head, after the review.
            InOrder order = inOrder(githubReviewerClient);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY);
            order.verify(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.ENABLED);
        }

        /** A request for changes asks for no merge, so agent pull requests are not even looked up. */
        @Test
        @DisplayName("A request for changes does not ask for auto-merge")
        void requestForChanges_doesNotAskForAutoMerge() {
            // Arrange: GitHub stores a request for changes.
            everyCheckPassesAndGithubStoresTheReview("REQUEST_CHANGES", "CHANGES_REQUESTED");
            AgentReviewPostRequest requestForChanges = new AgentReviewPostRequest(REQUESTED_REPOSITORY, NUMBER,
                    HEAD_SHA, AgentReviewEvent.REQUEST_CHANGES, BODY);

            // Act: the agent posts its request for changes.
            AgentReviewResponse response = service.post(agent, requestForChanges);

            // Assert: the review is answered, auto-merge was not asked for, and no agent pull request was looked up.
            assertThat(response.reviewId()).isEqualTo(80L);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
            verify(agentPullRequestRepository, never()).findByRepositoryAndNumber(any(), any(), anyInt());
        }

        /** A posted verdict, an approval or a request for changes, ends the sweep's asks for that head. */
        @Test
        @DisplayName("A posted review records its head as reviewed, after GitHub stored it")
        void reviewPosted_recordsTheReviewedHeadAfterThePost() {
            // Arrange: every check passes and GitHub stores a request for changes.
            everyCheckPassesAndGithubStoresTheReview("REQUEST_CHANGES", "CHANGES_REQUESTED");
            AgentReviewPostRequest requestForChanges = new AgentReviewPostRequest(REQUESTED_REPOSITORY, NUMBER,
                    HEAD_SHA, AgentReviewEvent.REQUEST_CHANGES, BODY);

            // Act: the agent posts its request for changes.
            service.post(agent, requestForChanges);

            // Assert: the head was recorded as reviewed on the listed repository, after the post.
            InOrder order = inOrder(githubReviewerClient, agentPullRequestRepository);
            order.verify(githubReviewerClient).createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "REQUEST_CHANGES",
                    BODY);
            order.verify(agentPullRequestRepository).recordReviewVerdict(organizationId, LISTED_REPOSITORY, NUMBER,
                    HEAD_SHA, NOW);
        }

        /** The review stands on GitHub, so a failed record is logged and the post still answers. */
        @Test
        @DisplayName("A failed record of the reviewed head is logged at error and the review is still returned")
        void verdictRecordFails_logsAtErrorAndReturnsTheReview() {
            // Arrange: GitHub stores the approval, but recording its head fails.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            IllegalStateException failure = new IllegalStateException("database down");
            when(agentPullRequestRepository.recordReviewVerdict(organizationId, LISTED_REPOSITORY, NUMBER, HEAD_SHA,
                    NOW)).thenThrow(failure);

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

            // Assert: auto-merge was not asked for.
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        /**
         * Kaya's guards post check runs the branch rules do not require, so a head they flagged or have not read yet
         * must not reach the merge queue on the reviewer agent's approval alone.
         */
        @Test
        @DisplayName("An approval of an agent's pull request Kaya has not cleared does not ask for auto-merge")
        void approvalOfAgentPullRequestNotCleared_doesNotAskForAutoMerge() {
            // Arrange: GitHub stores the approval of an agent's pull request, but Kaya has not cleared it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(agentPullRequest));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
            when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId)).thenReturn(false);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the review is answered, and auto-merge was not asked for.
            assertThat(response.reviewId()).isEqualTo(80L);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        /**
         * The reviewer agent never clears its own run's work, so the agent of the run that opened the pull request is
         * what the clearance is judged on; a run Kaya cannot find names no agent.
         */
        @Test
        @DisplayName("An approval of an agent's pull request whose run Kaya cannot find is judged without an agent "
                + "and does not ask for auto-merge")
        void approvalOfPullRequestWhoseRunIsGone_isJudgedWithoutAnAgent() {
            // Arrange: GitHub stores the approval of an agent's pull request, but its run is gone.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(agentPullRequest));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.empty());

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the clearance was asked without an agent, and auto-merge was not asked for.
            verify(agentReviewValidator).isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, null);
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
            AgentPullRequest namingNoRun = AgentPullRequest.builder().organizationId(organizationId)
                    .repositoryFullName(LISTED_REPOSITORY).number(NUMBER).headSha(HEAD_SHA).build();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(namingNoRun));

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: no run was read, the clearance was asked without an agent, and auto-merge was not asked for.
            verifyNoInteractions(agentRunRepository);
            verify(agentReviewValidator).isClearedForAutoMerge(namingNoRun, pullRequest, HEAD_SHA, LISTED_REPOSITORY,
                    null);
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
        }

        /**
         * A run links its pull request with the head not checked yet, and only the sweep checks it; an approval that
         * comes first must not be withheld for good.
         */
        @Test
        @DisplayName("An approval of an agent's pull request whose head Kaya has not checked yet reads it now and "
                + "asks for auto-merge once the read clears it")
        void approvalBeforeTheSweep_readsTheHeadAndEnablesAutoMerge() {
            // Arrange: the row still waits for its head to be checked; the read clears it.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            AgentPullRequest notCheckedYet = anAgentPullRequestNotCheckedYet();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(notCheckedYet), Optional.of(agentPullRequest));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
            when(agentReviewValidator.isClearedForAutoMerge(agentPullRequest, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId)).thenReturn(true);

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
            AgentPullRequest notCheckedYet = anAgentPullRequestNotCheckedYet();
            AgentPullRequest stillNotChecked = anAgentPullRequestNotCheckedYet();
            when(agentPullRequestRepository.findByRepositoryAndNumber(organizationId, LISTED_REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(notCheckedYet), Optional.of(stillNotChecked));
            when(agentRunRepository.findById(openingRunId)).thenReturn(Optional.of(openingRun));
            when(agentReviewValidator.isClearedForAutoMerge(stillNotChecked, pullRequest, HEAD_SHA,
                    LISTED_REPOSITORY, openingAgentId)).thenReturn(false);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the head was read once, and auto-merge was not asked for.
            verify(agentPullRequestService).reconcile(notCheckedYet.getId());
            assertThat(response.autoMerge()).isEqualTo(AgentReviewAutoMerge.NOT_REQUESTED);
            verify(githubReviewerClient, never()).enableAutoMerge(any(), anyInt(), any(), any());
        }

        /**
         * The client fails the same way for a GraphQL answer with errors and for a server error, so one failure
         * stands for both; the review already posted must not be reported as failed.
         */
        @Test
        @DisplayName("When GitHub does not turn on auto-merge, the review is still answered as posted, with FAILED")
        void autoMergeRefused_answersThePostedReviewWithFailed() {
            // Arrange: GitHub stores the approval of an agent's pull request Kaya cleared, then refuses auto-merge.
            everyCheckPassesAndGithubStoresTheReview("APPROVE", "APPROVED");
            anAgentPullRequestKayaHasCleared();
            doThrow(new BadGatewayException(ExceptionDomainGithubError.UPS_GITHUB_UNREACHABLE))
                    .when(githubReviewerClient).enableAutoMerge(LISTED_REPOSITORY, NUMBER, NODE_ID, HEAD_SHA);

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the posted review comes back, and auto-merge is reported as failed.
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "APPROVED", REVIEW_URL,
                    AgentReviewAutoMerge.FAILED));
        }

        /** A refused caller reaches neither GitHub nor the reviewer account. */
        @Test
        @DisplayName("A caller that is not the reviewer agent is refused and nothing is posted")
        void notReviewerAgent_isRefusedAndPostsNothing() {
            // Arrange: the caller is not the reviewer agent.
            doThrow(new ForbiddenException(ExceptionDomainKayaError.AGW_REVIEW_NOT_REVIEWER_AGENT))
                    .when(agentReviewValidator).ensureReviewerAgent(agent);

            // Act: the caller posts a review.
            ForbiddenException refusal = assertThrows(ForbiddenException.class, () -> service.post(agent, request));

            // Assert: the refusal is the validator's, and the reviewer account posted nothing.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainKayaError.AGW_REVIEW_NOT_REVIEWER_AGENT.getCode());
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
            AgentReviewPostRequest requestForChanges = new AgentReviewPostRequest(REQUESTED_REPOSITORY, NUMBER,
                    HEAD_SHA, AgentReviewEvent.REQUEST_CHANGES, BODY);
            when(agentReviewValidator.ensureRepositoryListed(REQUESTED_REPOSITORY)).thenReturn(LISTED_REPOSITORY);
            when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
            doThrow(new ForbiddenException(ExceptionDomainKayaError.AGW_REVIEW_AUTHOR_NOT_MEMBER))
                    .when(agentReviewValidator).ensureAuthorIsMember(pullRequest, organizationId, LISTED_REPOSITORY);

            // Act: the agent posts its request for changes.
            ForbiddenException refusal = assertThrows(ForbiddenException.class,
                    () -> service.post(agent, requestForChanges));

            // Assert: the author rule refused it, and the reviewer account posted nothing.
            assertThat(refusal.getErrorCode()).isEqualTo(ExceptionDomainKayaError.AGW_REVIEW_AUTHOR_NOT_MEMBER.getCode());
            verifyNoInteractions(githubReviewerClient);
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

    @Nested
    @DisplayName("Asking the reviewer agent again for a missing review")
    class AskForMissingReview {

        /** An agent's open pull request whose head was asked for once, 31 minutes ago. */
        private final AgentPullRequest askedOnce = AgentPullRequest.builder().id(UUID.randomUUID())
                .organizationId(organizationId).repositoryFullName(LISTED_REPOSITORY).number(NUMBER).headSha(HEAD_SHA)
                .reviewFiredHeadSha(HEAD_SHA).reviewFiredAt(NOW.minusSeconds(31 * 60)).reviewFireCount(1).build();

        /** The head is due, GitHub shows the pull request, and the rules of a delivery ask for its review. */
        private void theHeadIsDueAndWanted() {
            when(agentReviewValidator.isReviewAskDue(askedOnce, reviewerAgentUserId, NOW)).thenReturn(true);
            when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
            when(agentReviewValidator.isOpenPullRequestReviewWanted(askedOnce, pullRequest, reviewerAgentUserId))
                    .thenReturn(true);
        }

        /** Kaya's record decides first, so a head that is not due costs no GitHub read and no fire. */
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
            verifyNoInteractions(agentPullRequestRepository, agentRoutineService);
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
}
