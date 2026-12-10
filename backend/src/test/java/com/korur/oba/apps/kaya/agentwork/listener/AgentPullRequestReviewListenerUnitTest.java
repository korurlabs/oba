package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.context;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.listener.AgentPullRequestReviewListenerLogConstant;
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;

@ExtendWith(MockitoExtension.class)
class AgentPullRequestReviewListenerUnitTest {

    private static final int NUMBER = 7;
    private static final String AUTHOR_LOGIN = "ada-dev";

    @Mock
    private AgentReviewValidator agentReviewValidator;
    @Mock
    private AgentRoutineService agentRoutineService;
    @Mock
    private LoggingService loggingService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID reviewerAgentUserId = UUID.randomUUID();
    private AgentReviewProperties properties;
    private AgentPullRequestReviewListener listener;

    @BeforeEach
    void setUp() {
        properties = new AgentReviewProperties();
        properties.setAgentUserId(reviewerAgentUserId);
        properties.setRepositories(List.of(REPOSITORY));
        listener = new AgentPullRequestReviewListener(agentReviewValidator, properties, agentRoutineService,
                loggingService);
    }

    /** A delivery of the action for a pull request into the given base, with the given draft flag. */
    private GithubPullRequestEvent pullRequest(String action, String baseRef, Boolean draft) {
        return new GithubPullRequestEvent(context(organizationId, action), NUMBER, HEAD_SHA, "feat/loop", baseRef,
                AUTHOR_LOGIN, false, null, "main", draft, "MEMBER", REPOSITORY);
    }

    /** An opened, ready pull request into the default branch whose head branch lives in the given repository. */
    private GithubPullRequestEvent pullRequestWithHeadIn(String headRepository) {
        return new GithubPullRequestEvent(context(organizationId, "opened"), NUMBER, HEAD_SHA, "feat/loop", "main",
                AUTHOR_LOGIN, false, null, "main", false, "MEMBER", headRepository);
    }

    /** The repository is listed and the author is an active member. */
    private void listedRepositoryOfAnActiveMember() {
        when(agentReviewValidator.isRepositoryListed(REPOSITORY)).thenReturn(true);
        when(agentReviewValidator.isAuthorAnActiveMember(AUTHOR_LOGIN, "MEMBER", organizationId)).thenReturn(true);
    }

    @Nested
    @DisplayName("Asking the reviewer agent to review a pull request")
    class OnPullRequest {

        /** Each of these actions brings a head the reviewer agent has not reviewed yet. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"opened", "synchronize", "ready_for_review", "reopened"})
        @DisplayName("A ready pull request into the default branch of a listed repository by a member fires a review")
        void reviewableAction_firesTheReviewerWithTheHead(String action) {
            // Arrange: the repository is listed, the author is a member, and the routine starts.
            listedRepositoryOfAnActiveMember();
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "session_01AbC",
                            "https://claude.ai/code/session_01AbC")));

            // Act: the delivery arrives.
            listener.onPullRequest(pullRequest(action, "main", false));

            // Assert: the reviewer's routine was fired once with exactly the repository, the number and the head.
            ArgumentCaptor<String> fireText = ArgumentCaptor.forClass(String.class);
            verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), fireText.capture());
            Map<?, ?> fields = JsonUtil.fromJson(fireText.getValue(), Map.class);
            assertThat(fields).isEqualTo(Map.of("v", 1, "kind", "PR_REVIEW", "repository", REPOSITORY,
                    "number", NUMBER, "headSha", HEAD_SHA));
        }

        /** A draft is not ready for a review; ready_for_review asks for one when it is. */
        @Test
        @DisplayName("A draft pull request fires nothing")
        void draft_firesNothing() {
            // Act: a draft is opened.
            listener.onPullRequest(pullRequest("opened", "main", true));

            // Assert: nothing was looked up or fired.
            verifyNoInteractions(agentReviewValidator, agentRoutineService);
        }

        /** Nothing says a pull request without the draft flag is ready, so it is not reviewed. */
        @Test
        @DisplayName("A pull request without a draft flag fires nothing")
        void unknownDraftState_firesNothing() {
            // Act: a pull request without the flag is opened.
            listener.onPullRequest(pullRequest("opened", "main", null));

            // Assert: nothing was looked up or fired.
            verifyNoInteractions(agentReviewValidator, agentRoutineService);
        }

        /** Only the default branch's rules make the approval count. */
        @Test
        @DisplayName("A pull request into another branch fires nothing")
        void anotherBase_firesNothing() {
            // Act: a pull request into a release branch is opened.
            listener.onPullRequest(pullRequest("opened", "release/1.0", false));

            // Assert: nothing was looked up or fired.
            verifyNoInteractions(agentReviewValidator, agentRoutineService);
        }

        /** A fork owner's pushes must not use up the reviewer's hourly fires; a deleted fork names no repository. */
        @ParameterizedTest(name = "head in {0}")
        @NullSource
        @ValueSource(strings = {"outsider/loop-it"})
        @DisplayName("A pull request whose head lives in a fork, or in a deleted fork, fires nothing")
        void headInAnotherRepository_firesNothing(String headRepository) {
            // Act: a pull request from a fork is opened.
            listener.onPullRequest(pullRequestWithHeadIn(headRepository));

            // Assert: nothing was looked up or fired.
            verifyNoInteractions(agentReviewValidator, agentRoutineService);
        }

        /** A closed pull request brings no head to review. */
        @Test
        @DisplayName("A closed pull request fires nothing")
        void closedAction_firesNothing() {
            // Act: a pull request is closed.
            listener.onPullRequest(pullRequest("closed", "main", false));

            // Assert: nothing was looked up or fired.
            verifyNoInteractions(agentReviewValidator, agentRoutineService);
        }

        /** Without a configured reviewer there is nobody to ask, which is logged at debug only. */
        @Test
        @DisplayName("Without a configured reviewer agent nothing fires and the skip is logged at debug")
        void noReviewerConfigured_firesNothing() {
            // Arrange: no reviewer agent is configured.
            properties.setAgentUserId(null);

            // Act: a pull request is opened.
            listener.onPullRequest(pullRequest("opened", "main", false));

            // Assert: nothing was fired, and the skip was logged at debug.
            verifyNoInteractions(agentRoutineService);
            verify(loggingService).debug(any(), eq(LogLayer.HANDLER),
                    eq(AgentPullRequestReviewListenerLogConstant.REVIEW_SKIPPED_NO_REVIEWER), any(), any(), any());
        }

        /** The reviewer agent reviews only the repositories on its list. */
        @Test
        @DisplayName("A pull request in a repository off the review list fires nothing")
        void unlistedRepository_firesNothing() {
            // Arrange: the repository is not listed.
            when(agentReviewValidator.isRepositoryListed(REPOSITORY)).thenReturn(false);

            // Act: a pull request is opened.
            listener.onPullRequest(pullRequest("opened", "main", false));

            // Assert: the author was not looked up and nothing was fired.
            verify(agentReviewValidator, never()).isAuthorAnActiveMember(any(), any(), any());
            verifyNoInteractions(agentRoutineService);
        }

        /** A review is public text in the reviewer account's name, so an outsider's pull request gets none. */
        @Test
        @DisplayName("A pull request whose author is no active member fires nothing")
        void nonMemberAuthor_firesNothing() {
            // Arrange: the repository is listed, but the author is no active member.
            when(agentReviewValidator.isRepositoryListed(REPOSITORY)).thenReturn(true);
            when(agentReviewValidator.isAuthorAnActiveMember(AUTHOR_LOGIN, "MEMBER", organizationId))
                    .thenReturn(false);

            // Act: a pull request is opened.
            listener.onPullRequest(pullRequest("opened", "main", false));

            // Assert: nothing was fired.
            verifyNoInteractions(agentRoutineService);
        }

        /** A reviewer without a usable routine cannot be asked; the routine service already logged why. */
        @Test
        @DisplayName("A reviewer without a usable routine is logged at debug")
        void noRoutine_logsAtDebug() {
            // Arrange: the delivery passes every check, but the reviewer has no usable routine.
            listedRepositoryOfAnActiveMember();
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.empty());

            // Act: a pull request is opened.
            listener.onPullRequest(pullRequest("opened", "main", false));

            // Assert: the skip was logged at debug, and nothing else was logged.
            verify(loggingService).debug(any(), eq(LogLayer.HANDLER),
                    eq(AgentPullRequestReviewListenerLogConstant.REVIEW_SKIPPED_NO_ROUTINE), any(), any(), any(),
                    any());
            verifyNoMoreInteractions(loggingService);
        }

        /** A routine that did not start leaves the pull request without a review, which must be seen. */
        @Test
        @DisplayName("A fire the vendor did not start is logged at error with its status")
        void fireNotStarted_logsAtErrorWithTheStatus() {
            // Arrange: the delivery passes every check, but the vendor rate-limits the fire.
            listedRepositoryOfAnActiveMember();
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.of(new RoutineFireResult(RoutineFireStatus.RATE_LIMITED, 429, null, null)));

            // Act: a pull request is opened.
            listener.onPullRequest(pullRequest("opened", "main", false));

            // Assert: the error names the status.
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(AgentPullRequestReviewListenerLogConstant.REVIEW_FIRE_NOT_STARTED), anyString(),
                    eq(reviewerAgentUserId), eq(REPOSITORY), eq(NUMBER), eq(HEAD_SHA),
                    eq(RoutineFireStatus.RATE_LIMITED));
        }
    }
}
