package com.korur.oba.connect.github.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

// 2. Third-party
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.dto.GithubWorkflowRunPayload;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubIssueCommentEvent;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.dto.event.GithubPullRequestReviewEvent;
import com.korur.oba.connect.github.dto.event.GithubReviewCommentEvent;
import com.korur.oba.connect.github.dto.event.GithubWorkflowRunEvent;
import com.korur.oba.connect.github.dto.response.GithubWebhookResponse;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.mapper.GithubPayloadMapperImpl;
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class GithubWebhookServiceImplUnitTest {

    // Mirrors the Spring Boot default mapper the application reads JSON with: Jackson 3 defaults.
    private final ObjectMapper objectMapper = JsonMapper.builder().build();

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    @Mock
    private LoggingService loggingService;

    private GithubWebhookServiceImpl service;
    private UUID organizationId;

    @BeforeEach
    void setUp() {
        organizationId = UUID.randomUUID();
        service = new GithubWebhookServiceImpl(objectMapper,
                GithubWebhookMocks.webhookProperties(GithubWebhookMocks.SECRET, organizationId),
                new GithubPayloadMapperImpl(), applicationEventPublisher, loggingService);
    }

    private GithubWebhookResponse receive(String event, String body) {
        return receive(event, GithubWebhookMocks.DELIVERY_ID, body);
    }

    private GithubWebhookResponse receive(String event, String deliveryId, String body) {
        return service.receiveDelivery(organizationId, event, deliveryId, GithubWebhookMocks.bytes(body));
    }

    private Object publishedEvent() {
        ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
        verify(applicationEventPublisher).publishEvent(captor.capture());
        return captor.getValue();
    }

    private GithubDeliveryContext context(String action) {
        return new GithubDeliveryContext(organizationId, GithubWebhookMocks.DELIVERY_ID, action,
                GithubWebhookMocks.FULL_NAME, "ada-dev", "User");
    }

    @Nested
    class SubscribedEvents {

        /**
         * An opened pull_request delivery is answered as published, and the event it publishes carries the
         * delivery context, the number, the head commit, the head and base branches and the author, is not
         * merged, and has no head before a push, since only a synchronize delivery reports one. It also carries
         * the draft flag, the author's association with the repository and the repository of the head branch.
         */
        @Test
        void pullRequestOpened_publishesPullRequestEvent() {
            // Act
            GithubWebhookResponse response = receive("pull_request", GithubWebhookMocks.pullRequest("opened", null));

            // Assert
            assertThat(response).isEqualTo(new GithubWebhookResponse("pull_request", true));
            assertThat(publishedEvent()).isEqualTo(new GithubPullRequestEvent(context("opened"), 17, "head-sha-1",
                    "fix/ACME-17-menu", "main", "kazan-agent", false, null, "main", false, "MEMBER", "acme/shop"));
        }

        /**
         * GitHub sends a pull request from a deleted fork with a head that names no repository, and the published
         * event then names no head repository.
         */
        @Test
        void pullRequestFromDeletedFork_publishesNoHeadRepository() {
            String body = GithubWebhookMocks.pullRequest("synchronize", null)
                    .replace("\"head\":{\"repo\":{\"id\":42,\"full_name\":\"acme/shop\",\"private\":true},",
                            "\"head\":{\"repo\":null,");

            receive("pull_request", body);

            GithubPullRequestEvent event = (GithubPullRequestEvent) publishedEvent();
            assertThat(event.headRepository()).isNull();
        }

        /**
         * A synchronize delivery carries the head the push was made on top of in its top-level "before"
         * field, and the published event passes it on next to the new head.
         */
        @Test
        void pullRequestSynchronize_publishesTheHeadBeforeThePush() {
            String body = GithubWebhookMocks.pullRequest("synchronize", null)
                    .replace("\"number\":17,", "\"number\":17,\"before\":\"head-sha-0\",\"after\":\"head-sha-1\",");

            receive("pull_request", body);

            GithubPullRequestEvent event = (GithubPullRequestEvent) publishedEvent();
            assertThat(event.before()).isEqualTo("head-sha-0");
            assertThat(event.headSha()).isEqualTo("head-sha-1");
        }

        @Test
        void pullRequestClosedWithMergeTime_publishesMergedPullRequestEvent() {
            receive("pull_request", GithubWebhookMocks.pullRequest("closed", "2026-11-29T10:00:00Z"));

            GithubPullRequestEvent event = (GithubPullRequestEvent) publishedEvent();
            assertThat(event.context().action()).isEqualTo("closed");
            assertThat(event.merged()).isTrue();
        }

        @Test
        @DisplayName("A merged pull request's delivery publishes the default branch of its base repository, which "
                + "decides whether the merge closes the agent's ticket")
        void pullRequestMerged_publishesTheDefaultBranchOfItsBaseRepository() {
            // Arrange: a closed delivery of a pull request merged into a repository whose default branch is main.
            String body = GithubWebhookMocks.pullRequest("closed", "2026-11-29T10:00:00Z");

            // Act: the delivery is received.
            receive("pull_request", body);

            // Assert: the published delivery names main as the default branch.
            GithubPullRequestEvent publishedPullRequest = (GithubPullRequestEvent) publishedEvent();
            assertThat(publishedPullRequest.defaultBranch()).isEqualTo("main");
        }

        @Test
        @DisplayName("A delivery whose base branch names no repository publishes no default branch, so the merge is "
                + "not taken for one into the default branch")
        void pullRequestBaseWithoutRepository_publishesNoDefaultBranch() {
            // Arrange: a merged pull request's delivery whose base branch names no repository.
            String body = GithubWebhookMocks.pullRequest("closed", "2026-11-29T10:00:00Z").replace(
                    "\"repo\":{\"id\":42,\"full_name\":\"" + GithubWebhookMocks.FULL_NAME
                            + "\",\"private\":true,\"default_branch\":\"main\"}", "\"repo\":null");

            // Act: the delivery is received.
            receive("pull_request", body);

            // Assert: the published delivery names no default branch.
            GithubPullRequestEvent publishedPullRequest = (GithubPullRequestEvent) publishedEvent();
            assertThat(publishedPullRequest.defaultBranch()).isNull();
        }

        @Test
        void pullRequestReview_publishesReviewEventWithTheReview() {
            GithubWebhookResponse response = receive("pull_request_review", GithubWebhookMocks.review());

            assertThat(response.published()).isTrue();
            assertThat(publishedEvent()).isEqualTo(new GithubPullRequestReviewEvent(context("submitted"), 17,
                    "head-sha-1", new GithubReviewPayload(901L, "reviewer-one", "User", "changes_requested",
                    "Please rename it", "head-sha-1", "https://github.com/acme/shop/pull/17#pullrequestreview-901",
                    Instant.parse("2026-11-29T09:10:00Z"))));
        }

        @Test
        void pullRequestReviewComment_publishesReviewCommentEventWithTheComment() {
            GithubWebhookResponse response = receive("pull_request_review_comment", GithubWebhookMocks.reviewComment());

            assertThat(response.published()).isTrue();
            assertThat(publishedEvent()).isEqualTo(new GithubReviewCommentEvent(context("created"), 17, "head-sha-1",
                    new GithubReviewCommentPayload(5001L, 901L, null, "reviewer-one", "User", "Off by one here",
                            "src/menu.ts", "head-sha-1", "https://github.com/acme/shop/pull/17#discussion_r5001",
                            Instant.parse("2026-11-29T09:11:00Z"))));
        }

        @Test
        void pullRequestReviewCommentWithoutDraftFlag_publishesReviewCommentEvent() {
            // GitHub's webhook schema marks draft optional on the pull request of this event.
            String body = GithubWebhookMocks.reviewComment().replace("\"draft\":false,", "");

            GithubWebhookResponse response = receive("pull_request_review_comment", body);

            assertThat(response.published()).isTrue();
            assertThat(publishedEvent()).isInstanceOf(GithubReviewCommentEvent.class);
        }

        @Test
        void issueCommentOnPullRequest_publishesIssueCommentEvent() {
            GithubWebhookResponse response = receive("issue_comment", GithubWebhookMocks.issueComment(true));

            assertThat(response.published()).isTrue();
            assertThat(publishedEvent()).isEqualTo(new GithubIssueCommentEvent(context("created"), 17,
                    new GithubIssueCommentPayload(7001L, "github-actions[bot]", "Bot", "Deployed",
                            "https://github.com/acme/shop/pull/17#issuecomment-7001",
                            Instant.parse("2026-11-29T09:12:00Z"))));
        }

        /**
         * A completed workflow_run delivery is published as a workflow run event with the run as GitHub sent it: its
         * id, name, file, trigger, status, conclusion, head commit, branch and repository, attempt, the numbers of its
         * pull requests, its page and its creation and update times.
         */
        @Test
        void workflowRunCompleted_publishesWorkflowRunEventWithItsPullRequests() {
            GithubWebhookResponse response = receive("workflow_run", GithubWebhookMocks.workflowRun());

            assertThat(response.published()).isTrue();
            assertThat(publishedEvent()).isEqualTo(new GithubWorkflowRunEvent(context("completed"),
                    new GithubWorkflowRunPayload(30433642L, "CI", ".github/workflows/ci.yml", "pull_request",
                            "completed", "failure", "head-sha-1", "fix/ACME-17-menu", "acme/shop", 2, List.of(17),
                            "https://github.com/acme/shop/actions/runs/30433642",
                            Instant.parse("2026-11-29T09:00:00Z"), Instant.parse("2026-11-29T09:20:00Z"))));
        }
    }

    @Nested
    class IgnoredDeliveries {

        @ParameterizedTest
        @ValueSource(strings = {"ping", "push", "check_suite", "installation", "PULL_REQUEST"})
        void unsubscribedEvent_isAcceptedAndPublishesNothing(String event) {
            GithubWebhookResponse response = receive(event, "not even JSON");

            assertThat(response).isEqualTo(new GithubWebhookResponse(event, false));
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void missingEventHeader_isAcceptedAndPublishesNothing() {
            GithubWebhookResponse response = receive(null, GithubWebhookMocks.pullRequest("opened", null));

            assertThat(response).isEqualTo(new GithubWebhookResponse(null, false));
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void deliveryOfAnotherInstallation_isAcceptedAndPublishesNothing() {
            GithubWebhookResponse response = receive("pull_request", GithubWebhookMocks.pullRequestOfInstallation(999));

            assertThat(response.published()).isFalse();
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void issueCommentOnPlainIssue_isAcceptedAndPublishesNothing() {
            GithubWebhookResponse response = receive("issue_comment", GithubWebhookMocks.issueComment(false));

            assertThat(response).isEqualTo(new GithubWebhookResponse("issue_comment", false));
            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }

    @Nested
    class DeliveryIds {

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "not-a-guid", "72d3162ecc7811e381ab4c9367dc0958",
                "{72d3162e-cc78-11e3-81ab-4c9367dc0958}", " 72d3162e-cc78-11e3-81ab-4c9367dc0958",
                "72d3162e-cc78-11e3-81ab-4c9367dc095g", "72d3162e-cc78-11e3-81ab-4c9367dc0958\n"})
        void missingBlankOrMalformedDeliveryId_throwsDeliveryIdInvalid(String deliveryId) {
            // Act
            BadRequestException exception = assertThrows(BadRequestException.class,
                    () -> receive("pull_request", deliveryId, GithubWebhookMocks.pullRequest("opened", null)));

            // Assert
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.API_GITHUB_DELIVERY_ID_INVALID.getCode());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void deliveryIdAboveSixtyFourCharacters_throwsDeliveryIdInvalid() {
            // Arrange
            String deliveryId = GithubWebhookMocks.DELIVERY_ID + "-" + "a".repeat(28);

            // Act
            BadRequestException exception = assertThrows(BadRequestException.class,
                    () -> receive("pull_request", deliveryId, GithubWebhookMocks.pullRequest("opened", null)));

            // Assert
            assertThat(deliveryId).hasSize(65);
            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.API_GITHUB_DELIVERY_ID_INVALID.getCode());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void malformedDeliveryIdWithUnreadableBody_throwsDeliveryIdInvalidBeforeReadingTheBody() {
            BadRequestException exception =
                    assertThrows(BadRequestException.class, () -> receive("pull_request", "not-a-guid", "not JSON"));

            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.API_GITHUB_DELIVERY_ID_INVALID.getCode());
        }

        @Test
        void malformedDeliveryIdOfUnsubscribedEvent_throwsDeliveryIdInvalid() {
            BadRequestException exception =
                    assertThrows(BadRequestException.class, () -> receive("ping", "not-a-guid", "{}"));

            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.API_GITHUB_DELIVERY_ID_INVALID.getCode());
        }

        @Test
        void upperCaseDeliveryId_publishesTheEvent() {
            // The text form of a GUID may use upper, lower or mixed case hex digits.
            String deliveryId = GithubWebhookMocks.DELIVERY_ID.toUpperCase();

            GithubWebhookResponse response =
                    receive("pull_request", deliveryId, GithubWebhookMocks.pullRequest("opened", null));

            assertThat(response.published()).isTrue();
            assertThat(((GithubPullRequestEvent) publishedEvent()).context().deliveryId()).isEqualTo(deliveryId);
        }
    }

    @Nested
    class UnreadableBodies {

        @ParameterizedTest
        @ValueSource(strings = {"not JSON", "[]", "\"text\"", "{\"action\":\"opened\"}",
                "{\"action\":\"opened\",\"installation\":{\"id\":777}}"})
        void subscribedEventWithoutItsParts_throwsDeliveryUnreadable(String body) {
            BadRequestException exception =
                    assertThrows(BadRequestException.class, () -> receive("pull_request", body));

            assertThat(exception.getErrorCode())
                    .isEqualTo(ExceptionDomainGithubError.API_GITHUB_DELIVERY_UNREADABLE.getCode());
            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void pullRequestWithoutHead_throwsDeliveryUnreadable() {
            String body = GithubWebhookMocks.pullRequest("opened", null).replace("\"head\":", "\"old_head\":");

            assertThrows(BadRequestException.class, () -> receive("pull_request", body));

            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void reviewEventWithoutReview_throwsDeliveryUnreadable() {
            String body = GithubWebhookMocks.review().replace("\"review\":", "\"old_review\":");

            assertThrows(BadRequestException.class, () -> receive("pull_request_review", body));

            verify(applicationEventPublisher, never()).publishEvent(any());
        }

        @Test
        void workflowRunEventWithoutRun_throwsDeliveryUnreadable() {
            String body = GithubWebhookMocks.workflowRun().replace("\"workflow_run\":", "\"old_run\":");

            assertThrows(BadRequestException.class, () -> receive("workflow_run", body));

            verify(applicationEventPublisher, never()).publishEvent(any());
        }
    }
}
