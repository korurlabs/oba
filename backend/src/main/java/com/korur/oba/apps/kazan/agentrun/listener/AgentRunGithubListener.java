package com.korur.oba.apps.kazan.agentrun.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kazan.agentrun.event.AgentRunFireRequestedEvent;
import com.korur.oba.apps.kazan.agentrun.helper.ReviewEventFilter;
import com.korur.oba.apps.kazan.agentrun.service.AgentPullRequestService;
import com.korur.oba.apps.kazan.pullrequestapproval.enums.PullRequestPusherAction;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestPusherService;
import com.korur.oba.connect.github.constant.GithubConstant;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubIssueCommentEvent;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.dto.event.GithubPullRequestReviewEvent;
import com.korur.oba.connect.github.dto.event.GithubReviewCommentEvent;
import com.korur.oba.connect.github.dto.event.GithubWorkflowRunEvent;
import com.korur.oba.connect.github.properties.GithubProperties;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.kazan.agentrun.constant.listener.AgentRunGithubListenerLogConstant.*;

/**
 * Applies the GitHub deliveries the webhook publishes to the pull requests agent runs opened, and
 * records who pushed to every pull request of the installation.
 *
 * The listener runs in the webhook's request, after the signature was checked. A failure is not
 * caught: the webhook answers 500, GitHub shows the delivery as failed, and the change is applied
 * again by a redelivery or by the sweeper, which reads the pull request on GitHub. A delivery
 * applied before changes nothing, because its ID is recorded with the change it made.
 *
 * - pull_request opened and synchronize: the sender is recorded as a pusher, for the approval
 *   check, and a push moves the head of an agent's pull request;
 * - pull_request closed: the agent's pull request ends, merged or not;
 * - pull_request_review submitted, pull_request_review_comment created, issue_comment created:
 *   the review is recorded when {@link ReviewEventFilter} counts it;
 * - workflow_run completed: the CI verdict of the head is read.
 *
 * A run that ends frees its ticket, so the FIX run a person sent during it is queued once the end
 * commits.
 */
@Component
@RequiredArgsConstructor
public class AgentRunGithubListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunGithubListener.class);

    private final AgentPullRequestService agentPullRequestService;
    private final PullRequestPusherService pullRequestPusherService;
    private final ReviewEventFilter reviewEventFilter;
    private final GithubProperties githubProperties;
    private final Clock clock;
    private final LoggingService loggingService;

    /**
     * Records the pusher of an opened or pushed pull request and applies the push or the end to an
     * agent's pull request.
     *
     * @param event the delivery
     */
    @EventListener
    public void onPullRequest(GithubPullRequestEvent event) {
        GithubDeliveryContext context = event.context();
        String action = context.action();
        if (AgentPullRequestConstant.ACTION_OPENED.equals(action)
                || AgentPullRequestConstant.ACTION_SYNCHRONIZE.equals(action)) {
            recordPusher(event, AgentPullRequestConstant.ACTION_OPENED.equals(action)
                    ? PullRequestPusherAction.OPENED : PullRequestPusherAction.SYNCHRONIZE);
            agentPullRequestService.applyPush(context.organizationId(), context.deliveryId(),
                    context.repositoryFullName(), event.number(), event.headSha());
        } else if (AgentPullRequestConstant.ACTION_CLOSED.equals(action)) {
            agentPullRequestService.applyClose(context.organizationId(), context.deliveryId(),
                    context.repositoryFullName(), event.number(), event.merged());
        }
    }

    /**
     * Records a submitted review that counts.
     *
     * @param event the delivery
     */
    @EventListener
    public void onReview(GithubPullRequestReviewEvent event) {
        if (AgentPullRequestConstant.ACTION_SUBMITTED.equals(event.context().action())
                && reviewEventFilter.countsReview(event.review())) {
            recordCountingEvent(event.context(), GithubConstant.EVENT_PULL_REQUEST_REVIEW, event.pullRequestNumber(),
                    event.review().submittedAt());
        }
    }

    /**
     * Records a new comment on the diff that counts.
     *
     * @param event the delivery
     */
    @EventListener
    public void onReviewComment(GithubReviewCommentEvent event) {
        if (AgentPullRequestConstant.ACTION_CREATED.equals(event.context().action())
                && reviewEventFilter.countsReviewComment(event.comment())) {
            recordCountingEvent(event.context(), GithubConstant.EVENT_PULL_REQUEST_REVIEW_COMMENT,
                    event.pullRequestNumber(), event.comment().createdAt());
        }
    }

    /**
     * Records a new comment on the conversation of a pull request that counts.
     *
     * @param event the delivery
     */
    @EventListener
    public void onIssueComment(GithubIssueCommentEvent event) {
        if (AgentPullRequestConstant.ACTION_CREATED.equals(event.context().action())
                && reviewEventFilter.countsIssueComment(event.comment())) {
            recordCountingEvent(event.context(), GithubConstant.EVENT_ISSUE_COMMENT, event.pullRequestNumber(),
                    event.comment().createdAt());
        }
    }

    /**
     * Reads the CI verdict of the head a finished workflow run ran on.
     *
     * @param event the delivery
     */
    @EventListener
    public void onWorkflowRun(GithubWorkflowRunEvent event) {
        GithubDeliveryContext context = event.context();
        if (AgentPullRequestConstant.ACTION_COMPLETED.equals(context.action())) {
            agentPullRequestService.applyWorkflowRun(context.organizationId(), context.deliveryId(),
                    context.repositoryFullName(), event.workflowRun().headSha());
        }
    }

    /**
     * Queues the FIX runs people sent while a run of the organization was open, once a run change
     * commits: a run that ends asks for the next fire with this event.
     *
     * @param event the request to fire the agent's next run
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onFireRequested(AgentRunFireRequestedEvent event) {
        try {
            agentPullRequestService.queuePendingFixes(event.organizationId());
        } catch (RuntimeException e) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; an async
            // listener has no caller to rethrow to, and the sweeper queues the pending fix later.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, PENDING_FIXES_FAILED, e, event.organizationId(),
                    event.agentUserId());
        }
    }

    /**
     * Records the sender of the delivery for the approval check, for every pull request of the
     * installation, linked to a ticket or not, and only for the organization the GitHub App is
     * configured for.
     */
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

    private void recordCountingEvent(GithubDeliveryContext context, String githubEvent, int number, Instant at) {
        agentPullRequestService.applyCountingEvent(context.organizationId(), context.deliveryId(), githubEvent,
                context.repositoryFullName(), number, at != null ? at : clock.instant());
    }
}
