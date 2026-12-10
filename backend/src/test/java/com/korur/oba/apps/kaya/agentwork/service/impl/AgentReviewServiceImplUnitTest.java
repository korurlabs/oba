package com.korur.oba.apps.kaya.agentwork.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.request.AgentReviewPostRequest;
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentReviewResponse;
import com.korur.oba.apps.kaya.agentwork.enums.AgentReviewEvent;
import com.korur.oba.apps.kaya.agentwork.mapper.AgentRunMapperImpl;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.connect.github.client.GithubReviewerClient;
import com.korur.oba.connect.github.dto.GithubPullRequestPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.enums.GithubPullRequestState;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.service.LoggingService;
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

    @Mock
    private AgentReviewValidator agentReviewValidator;
    @Mock
    private GithubReviewerClient githubReviewerClient;
    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final User agent = User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT)
            .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build();
    private final AgentReviewPostRequest request =
            new AgentReviewPostRequest(REQUESTED_REPOSITORY, NUMBER, HEAD_SHA, AgentReviewEvent.APPROVE, BODY);
    private final GithubPullRequestPayload pullRequest = new GithubPullRequestPayload(NUMBER, "Build",
            GithubPullRequestState.OPEN, "octo-dev", "MEMBER", Instant.parse("2026-12-10T08:00:00Z"),
            "https://github.com/korurlabs/oba/pull/42", "feat/x", "main", HEAD_SHA, LISTED_REPOSITORY, null, "main", null);

    private AgentReviewServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new AgentReviewServiceImpl(agentReviewValidator, githubReviewerClient, new AgentRunMapperImpl(),
                loggingService);
    }

    @Nested
    @DisplayName("Posting the reviewer agent's review")
    class Post {

        /** Every check runs in order before the one post, and the stored review comes back. */
        @Test
        @DisplayName("All checks pass in order, the review is posted once on the listed repository and returned")
        void allChecksPass_postsOnceAfterTheChecksAndReturnsTheReview() {
            // Arrange: every check passes and GitHub stores the approval.
            when(agentReviewValidator.ensureRepositoryListed(REQUESTED_REPOSITORY)).thenReturn(LISTED_REPOSITORY);
            when(agentReviewValidator.ensurePullRequestExists(LISTED_REPOSITORY, NUMBER)).thenReturn(pullRequest);
            when(githubReviewerClient.createReview(LISTED_REPOSITORY, NUMBER, HEAD_SHA, "APPROVE", BODY))
                    .thenReturn(new GithubReviewPayload(80L, "reviewer-agent-1", "User", "APPROVED", BODY, HEAD_SHA,
                            REVIEW_URL, Instant.parse("2026-12-10T10:00:00Z")));

            // Act: the agent posts its approval.
            AgentReviewResponse response = service.post(agent, request);

            // Assert: the checks ran in the documented order before the post, and the review came back.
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
            assertThat(response).isEqualTo(new AgentReviewResponse(80L, "APPROVED", REVIEW_URL));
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
}
