package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.service.AgentPullRequestService;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.dto.event.GithubWorkflowRunEvent;

import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.HEAD_SHA;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.OTHER_SHA;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.REPOSITORY;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.context;
import static com.korur.oba.apps.kaya.agentwork.mock_data.AgentPullRequestMocks.workflowRun;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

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

    /**
     * A closed delivery of a merged pull request applies the end of the pull request with the merge flag set.
     */
    @Test
    void onPullRequest_closed_appliesTheEndWithTheMergeFlag() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "closed");

        listener.onPullRequest(pullRequest(context, null, true));

        verify(agentPullRequestService).applyClose(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7, true);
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

    private static GithubPullRequestEvent pullRequest(GithubDeliveryContext context, String before, boolean merged) {
        return new GithubPullRequestEvent(context, 7, HEAD_SHA, "feat/loop", "main", "kazan-agent", merged, before);
    }
}
