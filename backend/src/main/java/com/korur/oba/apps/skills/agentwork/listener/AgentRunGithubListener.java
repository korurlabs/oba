package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.skills.agentwork.service.AgentPullRequestService;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.github.dto.event.GithubWorkflowRunEvent;

/**
 * Applies the GitHub deliveries the webhook publishes to the pull requests agent runs opened.
 *
 * The listener runs in the webhook's request, after the signature was checked. A failure that reaches
 * it is not caught: the webhook answers 500, GitHub shows the delivery as failed, and the change is
 * applied again by a redelivery or by the sweeper, which reads the pull request on GitHub. A delivery
 * applied before changes nothing, because its ID is recorded with the change it made.
 *
 * A pull request delivery reaches this listener before any other listener of it. Spring calls no further
 * listener once one throws, so a failure elsewhere, such as recording who pushed, can never keep a push
 * from being checked and counted here. A push whose read, move or check runs fail does not throw
 * here: the service logs the failure and, unless the move had committed, records the head as not
 * checked, so recording who pushed still runs for it. What still throws, such as a failure to write
 * that record, skips those listeners in turn, and GitHub then shows the delivery as failed for a
 * person to redeliver.
 *
 * - pull_request opened and synchronize: a push on top of the recorded head moves the head of an agent's
 *   pull request; an opened delivery names no earlier head, so the sweep settles the head instead;
 * - pull_request closed: the agent's pull request ends, merged or not;
 * - workflow_run completed: the CI verdict of the head is read.
 */
@Component
@RequiredArgsConstructor
public class AgentRunGithubListener {

    private final AgentPullRequestService agentPullRequestService;

    /**
     * Applies the push or the end to an agent's pull request.
     *
     * @param event the delivery
     */
    @EventListener
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public void onPullRequest(GithubPullRequestEvent event) {
        GithubDeliveryContext context = event.context();
        String action = context.action();
        if (AgentPullRequestConstant.ACTION_OPENED.equals(action)
                || AgentPullRequestConstant.ACTION_SYNCHRONIZE.equals(action)) {
            agentPullRequestService.applyPush(context.organizationId(), context.deliveryId(),
                    context.repositoryFullName(), event.number(), event.baseRef(), event.before(), event.headSha());
        } else if (AgentPullRequestConstant.ACTION_CLOSED.equals(action)) {
            agentPullRequestService.closePullRequest(context.organizationId(), context.deliveryId(),
                    context.repositoryFullName(), event.number(), event.merged(), event.baseRef(),
                    event.defaultBranch());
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
}
