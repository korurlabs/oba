package com.korur.oba.apps.kazan.pullrequestapproval.listener;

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
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestPusherAction;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestPusherService;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.mock_data.GithubWebhookMocks;
import com.korur.oba.dojo.logging.service.LoggingService;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class PullRequestPusherListenerUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final String REPOSITORY = "korurlabs/loop-it";
    private static final String HEAD_SHA = "0123456789abcdef0123456789abcdef01234567";
    private static final String SENDER = "ada-dev";

    @Mock
    private PullRequestPusherService pullRequestPusherService;

    @Mock
    private LoggingService loggingService;

    private PullRequestPusherListener listener;

    @BeforeEach
    void setUp() {
        listener = new PullRequestPusherListener(pullRequestPusherService,
                GithubWebhookMocks.webhookProperties("secret", ORGANIZATION_ID), loggingService);
    }

    @Test
    void onPullRequest_opened_recordsTheSenderAsOpenedPusher() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "opened", SENDER);

        listener.onPullRequest(pullRequest(context));

        verify(pullRequestPusherService).recordPusher(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7,
                PullRequestPusherAction.OPENED, SENDER, HEAD_SHA);
    }

    @Test
    void onPullRequest_synchronize_recordsTheSenderAsSynchronizePusher() {
        GithubDeliveryContext context = context(ORGANIZATION_ID, "synchronize", SENDER);

        listener.onPullRequest(pullRequest(context));

        verify(pullRequestPusherService).recordPusher(ORGANIZATION_ID, context.deliveryId(), REPOSITORY, 7,
                PullRequestPusherAction.SYNCHRONIZE, SENDER, HEAD_SHA);
    }

    @Test
    void onPullRequest_otherOrganization_recordsNoPusher() {
        listener.onPullRequest(pullRequest(context(UUID.randomUUID(), "synchronize", SENDER)));

        verifyNoInteractions(pullRequestPusherService);
    }

    @Test
    void onPullRequest_closed_recordsNoPusher() {
        listener.onPullRequest(pullRequest(context(ORGANIZATION_ID, "closed", SENDER)));

        verifyNoInteractions(pullRequestPusherService);
    }

    @Test
    void onPullRequest_reopened_recordsNoPusher() {
        listener.onPullRequest(pullRequest(context(ORGANIZATION_ID, "reopened", SENDER)));

        verifyNoInteractions(pullRequestPusherService);
    }

    @Test
    void onPullRequest_pushWithoutSender_recordsNoPusher() {
        listener.onPullRequest(pullRequest(context(ORGANIZATION_ID, "synchronize", null)));

        verify(pullRequestPusherService, never()).recordPusher(any(), anyString(), anyString(), anyInt(), any(),
                anyString(), anyString());
    }

    private static GithubDeliveryContext context(UUID organizationId, String action, String senderLogin) {
        return new GithubDeliveryContext(organizationId, UUID.randomUUID().toString(), action, REPOSITORY,
                senderLogin, senderLogin == null ? null : "User");
    }

    private static GithubPullRequestEvent pullRequest(GithubDeliveryContext context) {
        return new GithubPullRequestEvent(context, 7, HEAD_SHA, "feat/loop", "main", "kazan-agent", false);
    }
}
