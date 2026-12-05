package com.korur.oba.apps.kazan.pullrequestapproval.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import static com.korur.oba.apps.kazan.pullrequestapproval.constant.listener.PullRequestPusherListenerLogConstant.*;

import com.korur.oba.apps.kazan.pullrequestapproval.constant.PullRequestApprovalConstant;
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestPusherAction;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestPusherService;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Records who opened or pushed to a pull request, from the GitHub deliveries the webhook publishes, so the
 * approval check refuses that account's approval of the head it put there.
 *
 * Every pull request of the installation is recorded, opened by an agent run or not, so a repository listed
 * for approvals later still knows who pushed before. Only deliveries of the organization the GitHub App is
 * configured for are recorded, and only when they name a sender and a head.
 *
 * The listener runs in the webhook's request, after the signature was checked. A failure is not caught: the
 * webhook answers 500, GitHub shows the delivery as failed, and a redelivery records it, while a delivery
 * recorded before stores nothing again.
 */
@Component
@RequiredArgsConstructor
public class PullRequestPusherListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(PullRequestPusherListener.class);

    private final PullRequestPusherService pullRequestPusherService;
    private final GithubProperties githubProperties;
    private final LoggingService loggingService;

    /**
     * Records the sender of an opened or synchronize delivery as the pull request's pusher.
     *
     * @param event the delivery
     */
    @EventListener
    public void onPullRequest(GithubPullRequestEvent event) {
        GithubDeliveryContext context = event.context();
        String action = context.action();
        if (PullRequestApprovalConstant.ACTION_OPENED.equals(action)) {
            recordPusher(event, PullRequestPusherAction.OPENED);
        } else if (PullRequestApprovalConstant.ACTION_SYNCHRONIZE.equals(action)) {
            recordPusher(event, PullRequestPusherAction.SYNCHRONIZE);
        }
    }

    private void recordPusher(GithubPullRequestEvent event, PullRequestPusherAction action) {
        GithubDeliveryContext context = event.context();
        if (!context.organizationId().equals(githubProperties.getOrganizationId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, PUSHER_SKIPPED_OTHER_ORGANIZATION, context.deliveryId(),
                    context.organizationId());
            return;
        }
        if (context.senderLogin() == null || event.headSha() == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, PUSHER_SKIPPED_INCOMPLETE, context.deliveryId(),
                    context.repositoryFullName(), event.number());
            return;
        }
        pullRequestPusherService.recordPusher(context.organizationId(), context.deliveryId(),
                context.repositoryFullName(), event.number(), action, context.senderLogin(), event.headSha());
    }
}
