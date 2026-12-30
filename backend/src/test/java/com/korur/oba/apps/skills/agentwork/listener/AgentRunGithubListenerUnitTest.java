package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.kazan.pullrequestapproval.listener.PullRequestPusherListener;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestPusherService;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.dto.event.GithubWorkflowRunEvent;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.OTHER_SHA;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.context;
import static com.korur.oba.apps.skills.agentwork.mock_data.AgentPullRequestMocks.workflowRun;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentRunGithubListenerUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();

    @Mock
    private AgentPullRequestService agentPullRequestService;

    private AgentRunGithubListener listener;

    @BeforeEach
    void setUp() {
        listener = new AgentRunGithubListener(agentPullRequestService);
    }

    /**
     * An opened pull request delivery applies the push of its head commit to the agent pull request of its
     * organization, repository and number, with its base branch, which the head's files are read against,
     * and no head before it, since GitHub names none on this action.
     */
    @Test
    void onPullRequest_opened_appliesThePush() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "opened");

        listener.onPullRequest(pullRequest(context, null, false));

        verify(agentPullRequestService).applyPush(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7, "main",
                null, HEAD_SHA);
    }

    /**
     * A synchronize delivery applies the push under the organization the delivery belongs to, whichever organization
     * that is, and passes on the head the push was made on top of.
     */
    @Test
    void onPullRequest_synchronizeOfAnyOrganization_appliesThePush() {
        GithubDeliveryContext context = context(UUID.randomUUID(), "synchronize");

        listener.onPullRequest(pullRequest(context, OTHER_SHA, false));

        verify(agentPullRequestService).applyPush(context.organizationId(), context.deliveryId(), REPOSITORY, 7,
                "main", OTHER_SHA, HEAD_SHA);
    }

    @Nested
    @DisplayName("Handling a pull request delivery")
    class OnPullRequest {

        @Test
        @DisplayName("A closed delivery of a merged pull request closes the agent's pull request with the merge flag, "
                + "the base branch and the repository's default branch, which decide whether the merge closes the "
                + "ticket")
        void closedAfterAMerge_closesThePullRequestWithTheMergeFlagAndBothBranches() {
            // Arrange: a closed delivery of a merged pull request into main, in a repository whose default is trunk.
            GithubDeliveryContext context = context(ORGANIZATION_ID, "closed");

            // Act: the listener handles the delivery.
            listener.onPullRequest(pullRequest(context, null, true));

            // Assert: the pull request is closed with the merge flag, the base branch and the default branch.
            verify(agentPullRequestService).closePullRequest(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7, true,
                    "main", "trunk");
        }
    }

    /**
     * A reopened delivery calls nothing on the pull request service.
     */
    @Test
    void onPullRequest_reopened_changesNothing() {
        listener.onPullRequest(pullRequest(context(ORGANIZATION_ID, "reopened"), null, false));

        verifyNoInteractions(agentPullRequestService);
    }

    /**
     * A completed workflow run, here one that failed, hands its repository and head commit to the pull request service,
     * which reads the CI verdict of that head; the run's own conclusion is not passed on.
     */
    @Test
    void onWorkflowRun_completed_readsTheVerdictOfItsHead() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "completed");

        listener.onWorkflowRun(new GithubWorkflowRunEvent(context, workflowRun(HEAD_SHA, "completed", "failure")));

        verify(agentPullRequestService).applyWorkflowRun(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, HEAD_SHA);
    }

    /**
     * A requested workflow run that is still queued applies no workflow run to any pull request.
     */
    @Test
    void onWorkflowRun_requested_changesNothing() {
        listener.onWorkflowRun(new GithubWorkflowRunEvent(context(ORGANIZATION_ID, "requested"),
                workflowRun(HEAD_SHA, "queued", null)));

        verify(agentPullRequestService, never()).applyWorkflowRun(any(), anyString(), anyString(), anyString());
    }

    /**
     * A synchronize delivery that names no sender still applies the push.
     */
    @Test
    void onPullRequest_pushWithoutSender_appliesThePush() {
        GithubDeliveryContext context = new GithubDeliveryContext(ORGANIZATION_ID, UUID.randomUUID().toString(),
                "synchronize", REPOSITORY, null, null);

        listener.onPullRequest(pullRequest(context, OTHER_SHA, false));

        verify(agentPullRequestService).applyPush(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7, "main",
                OTHER_SHA, HEAD_SHA);
    }

    /**
     * Spring stops calling the listeners of an event once one of them throws. Both this listener and the one
     * that records who pushed listen to pull request deliveries, and this one runs first: when recording the
     * pusher fails, the push has already been applied to the agent's pull request, where it is checked and
     * counted, and the failure still reaches the webhook, which answers 500.
     */
    @Test
    void onPullRequest_pusherRecordFails_thePushIsAppliedBeforeIt() {
        // Arrange: both listeners in one Spring context, the pusher listener registered first so that only the
        // declared order can put this listener ahead of it, and the pusher record failing.
        PullRequestPusherService pullRequestPusherService = mock(PullRequestPusherService.class);
        IllegalStateException failure = new IllegalStateException("pusher record failed");
        when(pullRequestPusherService.recordPusher(any(), anyString(), anyString(), anyInt(), any(), anyString(),
                anyString())).thenThrow(failure);
        GithubProperties githubProperties = new GithubProperties();
        githubProperties.setOrganizationId(ORGANIZATION_ID);
        GithubDeliveryContext context = context(ORGANIZATION_ID, "synchronize");
        ApplicationContextRunner contextRunner = new ApplicationContextRunner()
                .withBean(AgentPullRequestService.class, () -> agentPullRequestService)
                .withBean(PullRequestPusherService.class, () -> pullRequestPusherService)
                .withBean(GithubProperties.class, () -> githubProperties)
                .withBean(LoggingService.class, () -> mock(LoggingService.class))
                .withBean(PullRequestPusherListener.class)
                .withBean(AgentRunGithubListener.class);

        contextRunner.run((AssertableApplicationContext spring) -> {
            // Act and assert: the pusher's failure is thrown to whoever published the delivery ...
            assertThatThrownBy(() -> spring.publishEvent(pullRequest(context, OTHER_SHA, false))).isSameAs(failure);
            // ... and the push reached the agent's pull request before it.
            verify(agentPullRequestService).applyPush(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7, "main",
                    OTHER_SHA, HEAD_SHA);
        });
    }

    private static GithubPullRequestEvent pullRequest(GithubDeliveryContext context, String before, boolean merged) {
        return new GithubPullRequestEvent(context, 7, HEAD_SHA, "feat/loop", "main", "kazan-agent", merged, before,
                "trunk", false, "MEMBER", REPOSITORY);
    }
}
