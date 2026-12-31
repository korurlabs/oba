package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.context;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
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
import com.korur.oba.apps.skills.agentwork.constant.listener.AgentPullRequestReviewListenerLogConstant;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.skills.agentwork.service.AgentReviewService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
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
    private AgentReviewService agentReviewService;
    @Mock
    private AgentPullRequestService agentPullRequestService;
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
                agentReviewService, agentPullRequestService, loggingService);
        // Every head fits, as in a repository listed as a whole, unless a test says otherwise.
        lenient().when(agentPullRequestService.applyFolderLimit(any(), any(), anyInt(), any(), any(), any(),
                anyBoolean())).thenReturn(AgentReviewFolderState.INSIDE);
    }

    /** An opened, ready pull request into the default branch whose head branch lives in the repository itself. */
    private GithubPullRequestEvent anOpenedPullRequest() {
        return new GithubPullRequestEvent(context(organizationId, "opened"), NUMBER, HEAD_SHA, "feat/loop", "main",
                AUTHOR_LOGIN, false, null, "main", false, "MEMBER", REPOSITORY);
    }

    @Nested
    @DisplayName("Asking the reviewer agent to review a pull request")
    class OnPullRequest {

        /** A delivery the reviewer agent's review can count for asks the reviewer to review the delivered head. */
        @Test
        @DisplayName("A delivery that wants a review fires the reviewer's routine once with the repository, the number "
                + "and the head")
        void reviewWanted_firesTheReviewerWithTheHead() {
            // Arrange: the delivery wants a review from the configured reviewer agent, and the routine starts.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(true);
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, "session_01AbC",
                            "https://claude.ai/code/session_01AbC")));

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: the reviewer's routine was fired once with exactly the repository, the number and the head.
            ArgumentCaptor<String> fireText = ArgumentCaptor.forClass(String.class);
            verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), fireText.capture());
            Map<?, ?> fields = JsonUtil.fromJson(fireText.getValue(), Map.class);
            assertThat(fields).isEqualTo(Map.of("v", 1, "kind", "PR_REVIEW", "repository", REPOSITORY,
                    "number", NUMBER, "headSha", HEAD_SHA));
        }

        /** The ask is recorded before the fire, so the sweep does not ask for the same head again within its wait. */
        @Test
        @DisplayName("A delivery that wants a review records the ask for its head before the reviewer is fired")
        void reviewWanted_recordsTheAskBeforeTheFire() {
            // Arrange: the delivery wants a review from the configured reviewer agent, and the routine starts.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(true);
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, null, null)));

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: the ask for the delivered head was recorded, and only then the reviewer fired.
            InOrder order = inOrder(agentReviewService, agentRoutineService);
            order.verify(agentReviewService).recordReviewAsk(organizationId, REPOSITORY, NUMBER, HEAD_SHA);
            order.verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), anyString());
        }

        /** The reviewer reads the description, so the hosted credit goes after the record and before the fire. */
        @Test
        @DisplayName("A delivery that wants a review has the hosted credit removed between the record and the fire")
        void reviewWanted_removesTheHostedCreditBeforeTheFire() {
            // Arrange: the delivery wants a review from the configured reviewer agent, and the routine starts.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(true);
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.of(new RoutineFireResult(RoutineFireStatus.FIRED, 200, null, null)));

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: the ask was recorded, then the credit removed from that pull request, then the reviewer fired.
            InOrder order = inOrder(agentReviewService, agentRoutineService);
            order.verify(agentReviewService).recordReviewAsk(organizationId, REPOSITORY, NUMBER, HEAD_SHA);
            order.verify(agentReviewService).removeHostedCredit(organizationId, REPOSITORY, NUMBER);
            order.verify(agentRoutineService).fire(eq(organizationId), eq(reviewerAgentUserId), anyString());
        }

        /** A delivery the review could not count for, or one with nobody to review it, uses up no fire. */
        @Test
        @DisplayName("A delivery that wants no review fires nothing")
        void reviewNotWanted_firesNothing() {
            // Arrange: the delivery wants no review.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(false);

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: nothing was fired or recorded.
            verifyNoInteractions(agentRoutineService, agentReviewService);
        }

        /** Every state but inside counts against the agent, an unread head included. */
        @ParameterizedTest(name = "{0}")
        @EnumSource(value = AgentReviewFolderState.class, names = "INSIDE", mode = EnumSource.Mode.EXCLUDE)
        @DisplayName("A wanted review of a head that is not inside the folder fires and records nothing")
        void notInside_firesNothing(AgentReviewFolderState state) {
            // Arrange: the delivery wants a review, but its head is not known to fit the folder.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(true);
            when(agentPullRequestService.applyFolderLimit(organizationId, REPOSITORY, NUMBER, "main", "main", HEAD_SHA,
                    true)).thenReturn(state);

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: nothing was fired or recorded.
            verifyNoInteractions(agentRoutineService, agentReviewService);
        }

        /** An approval during an open run is refused, so asking for it would waste a session and one of the asks. */
        @Test
        @DisplayName("A wanted review of a pull request whose ticket has an open run fires and records nothing")
        void heldByOpenRun_recordsAndFiresNothing() {
            // Arrange: the delivery wants a review, but an open run of the ticket holds it.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(true);
            when(agentReviewService.isReviewHeldByOpenRun(organizationId, REPOSITORY, NUMBER)).thenReturn(true);

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: no ask was recorded, the description was left alone, and nothing was fired.
            verify(agentReviewService).isReviewHeldByOpenRun(organizationId, REPOSITORY, NUMBER);
            verifyNoMoreInteractions(agentReviewService);
            verifyNoInteractions(agentRoutineService);
        }

        /** A push to a draft can leave the folder while auto-merge is on, so the limit does not wait for a review. */
        @Test
        @DisplayName("A new head nobody wants reviewed still has the folder limit applied")
        void reviewNotWanted_stillAppliesTheLimit() {
            // Arrange: the delivery wants no review.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(false);

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: the limit was applied, and was told that no review is wanted.
            verify(agentPullRequestService).applyFolderLimit(organizationId, REPOSITORY, NUMBER, "main", "main",
                    HEAD_SHA, false);
        }

        /** Another action brings no new head, so there is nothing to judge. */
        @Test
        @DisplayName("A delivery of another action applies no folder limit and fires nothing")
        void otherAction_appliesNoLimit() {
            // Arrange: the pull request was closed.
            GithubPullRequestEvent delivery = new GithubPullRequestEvent(context(organizationId, "closed"), NUMBER,
                    HEAD_SHA, "feat/loop", "main", AUTHOR_LOGIN, false, null, "main", false, "MEMBER", REPOSITORY);

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: no limit was applied, and nothing was fired or recorded.
            verifyNoInteractions(agentPullRequestService, agentRoutineService, agentReviewService);
        }

        /** The validator is asked with no reviewer agent when none is configured, so it can say nobody is asked. */
        @Test
        @DisplayName("Without a configured reviewer agent the validator is asked without one and nothing fires")
        void noReviewerConfigured_asksTheValidatorWithoutOneAndFiresNothing() {
            // Arrange: no reviewer agent is configured, and the delivery then wants no review.
            properties.setAgentUserId(null);
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, null)).thenReturn(false);

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: nothing was fired.
            verifyNoInteractions(agentRoutineService);
        }

        /** A reviewer without a usable routine cannot be asked; the routine service already logged why. */
        @Test
        @DisplayName("A reviewer without a usable routine is logged at debug")
        void noRoutine_logsAtDebug() {
            // Arrange: the delivery wants a review, but the reviewer has no usable routine.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(true);
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.empty());

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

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
            // Arrange: the delivery wants a review, but the vendor rate-limits the fire.
            GithubPullRequestEvent delivery = anOpenedPullRequest();
            when(agentReviewValidator.isPullRequestReviewWanted(delivery, reviewerAgentUserId)).thenReturn(true);
            when(agentRoutineService.fire(eq(organizationId), eq(reviewerAgentUserId), anyString()))
                    .thenReturn(Optional.of(new RoutineFireResult(RoutineFireStatus.RATE_LIMITED, 429, null, null)));

            // Act: the delivery arrives.
            listener.onPullRequest(delivery);

            // Assert: the error names the status.
            verify(loggingService).error(any(), eq(LogLayer.HANDLER),
                    eq(AgentPullRequestReviewListenerLogConstant.REVIEW_FIRE_NOT_STARTED), anyString(),
                    eq(reviewerAgentUserId), eq(REPOSITORY), eq(NUMBER), eq(HEAD_SHA),
                    eq(RoutineFireStatus.RATE_LIMITED));
        }
    }
}
