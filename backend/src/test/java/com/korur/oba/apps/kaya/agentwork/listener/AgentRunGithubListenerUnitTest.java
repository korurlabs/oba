package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kaya.agentwork.helper.ReviewEventFilter;
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestPusherAction;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestPusherService;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.GithubIssueCommentPayload;
import com.korur.oba.connect.github.dto.GithubReviewPayload;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubIssueCommentEvent;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.dto.event.GithubPullRequestReviewEvent;
import com.korur.oba.connect.github.dto.event.GithubWorkflowRunEvent;
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.AT;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.context;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.issueComment;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.review;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.workflowRun;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentRunGithubListenerUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();

    @Mock
    private AgentPullRequestService agentPullRequestService;

    @Mock
    private PullRequestPusherService pullRequestPusherService;

    @Mock
    private ReviewEventFilter reviewEventFilter;

    @Mock
    private LoggingService loggingService;

    private AgentRunGithubListener listener;

    @BeforeEach
    void setUp() {
        listener = new AgentRunGithubListener(agentPullRequestService, pullRequestPusherService, reviewEventFilter,
                GithubWebhookMocks.webhookProperties("secret", ORGANIZATION_ID), Clock.fixed(AT, ZoneOffset.UTC),
                loggingService);
    }

    @Test
    void onPullRequest_opened_recordsThePusherAndAppliesThePush() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "opened");

        listener.onPullRequest(pullRequest(context, false));

        verify(pullRequestPusherService).recordPusher(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7,
                PullRequestPusherAction.OPENED, "ada-dev", HEAD_SHA);
        verify(agentPullRequestService).applyPush(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7, HEAD_SHA);
    }

    @Test
    void onPullRequest_synchronize_recordsTheSenderAsSynchronizePusher() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "synchronize");

        listener.onPullRequest(pullRequest(context, false));

        verify(pullRequestPusherService).recordPusher(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7,
                PullRequestPusherAction.SYNCHRONIZE, "ada-dev", HEAD_SHA);
    }

    @Test
    void onPullRequest_otherOrganization_recordsNoPusherButAppliesThePush() {
        GithubDeliveryContext context = context(UUID.randomUUID(), "synchronize");

        listener.onPullRequest(pullRequest(context, false));

        verifyNoInteractions(pullRequestPusherService);
        verify(agentPullRequestService).applyPush(context.organizationId(), context.deliveryId(), REPOSITORY, 7,
                HEAD_SHA);
    }

    @Test
    void onPullRequest_closed_appliesTheEndWithTheMergeFlag() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "closed");

        listener.onPullRequest(pullRequest(context, true));

        verify(agentPullRequestService).applyClose(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7, true);
        verifyNoInteractions(pullRequestPusherService);
    }

    @Test
    void onPullRequest_reopened_changesNothing() {
        listener.onPullRequest(pullRequest(context(ORGANIZATION_ID, "reopened"), false));

        verifyNoInteractions(pullRequestPusherService, agentPullRequestService);
    }

    @Test
    void onReview_countingReview_recordsTheMomentItWasWritten() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "submitted");
        GithubReviewPayload review = review("changes_requested", "Rename it", "User");
        when(reviewEventFilter.countsReview(review)).thenReturn(true);

        listener.onReview(new GithubPullRequestReviewEvent(context, 7, HEAD_SHA, review));

        verify(agentPullRequestService).applyCountingEvent(ORGANIZATION_ID, context.deliveryId(),
                GithubConstant.EVENT_PULL_REQUEST_REVIEW, REPOSITORY, 7, AT);
    }

    @Test
    void onReview_reviewThatDoesNotCount_changesNothing() {
        GithubReviewPayload review = review("approved", null, "User");
        when(reviewEventFilter.countsReview(review)).thenReturn(false);

        listener.onReview(new GithubPullRequestReviewEvent(context(ORGANIZATION_ID, "submitted"), 7, HEAD_SHA, review));

        verifyNoInteractions(agentPullRequestService);
    }

    @Test
    void onIssueComment_editedComment_changesNothing() {
        GithubIssueCommentPayload comment = issueComment("ada-dev", "Typo", "User");

        listener.onIssueComment(new GithubIssueCommentEvent(context(ORGANIZATION_ID, "edited"), 7, comment));

        verifyNoInteractions(agentPullRequestService, reviewEventFilter);
    }

    @Test
    void onWorkflowRun_completed_readsTheVerdictOfItsHead() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "completed");

        listener.onWorkflowRun(new GithubWorkflowRunEvent(context, workflowRun(HEAD_SHA, "completed", "failure")));

        verify(agentPullRequestService).applyWorkflowRun(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, HEAD_SHA);
    }

    @Test
    void onWorkflowRun_requested_changesNothing() {
        listener.onWorkflowRun(new GithubWorkflowRunEvent(context(ORGANIZATION_ID, "requested"),
                workflowRun(HEAD_SHA, "queued", null)));

        verify(agentPullRequestService, never()).applyWorkflowRun(any(), anyString(), anyString(), anyString());
    }

    @Test
    void onFireRequested_queueFails_logsTheErrorWithoutThrowing() {
        RuntimeException failure = new IllegalStateException("database down");
        doThrow(failure).when(agentPullRequestService).queuePendingFixes(ORGANIZATION_ID);
        UUID agentUserId = UUID.randomUUID();

        assertDoesNotThrow(() -> listener.onFireRequested(new AgentRunFireRequestedEvent(ORGANIZATION_ID, agentUserId)));

        verify(loggingService).error(any(), any(), anyString(), eq(failure), eq(ORGANIZATION_ID), eq(agentUserId));
    }

    @Test
    void onPullRequest_pushWithoutSender_appliesThePushWithoutAPusher() {
        GithubDeliveryContext context = new GithubDeliveryContext(ORGANIZATION_ID, UUID.randomUUID().toString(),
                "synchronize", REPOSITORY, null, null);

        listener.onPullRequest(pullRequest(context, false));

        verify(pullRequestPusherService, never()).recordPusher(any(), anyString(), anyString(), anyInt(), any(),
                anyString(), anyString());
        verify(agentPullRequestService).applyPush(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7, HEAD_SHA);
    }

    private static GithubPullRequestEvent pullRequest(GithubDeliveryContext context, boolean merged) {
        return new GithubPullRequestEvent(context, 7, HEAD_SHA, "feat/loop", "main", "kazan-agent", merged);
    }
}
