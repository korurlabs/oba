package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.kaya.agentwork.constant.listener.AgentPullRequestReviewListenerLogConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentPullRequestReviewFireText;
import com.korur.oba.apps.kaya.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.connect.github.dto.event.GithubDeliveryContext;
import com.korur.oba.connect.github.dto.event.GithubPullRequestEvent;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.connect.routine.core.enums.RoutineFireStatus;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;

/**
 * Asks the reviewer agent to review a pull request when a GitHub delivery brings a head it has not reviewed yet:
 * it fires the reviewer's routine through {@link AgentRoutineService#fire} with an
 * {@link AgentPullRequestReviewFireText}. The reviewer then posts its review through
 * {@link com.korur.oba.apps.kaya.agentwork.service.AgentReviewService#post}, which checks everything again.
 *
 * A review is asked for only when every one of these holds, so the reviewer agent spends its fires only on pull
 * requests its review can count for: the action is in {@link AgentReviewConstant#PULL_REQUEST_REVIEW_ACTIONS};
 * the pull request is no draft; it merges into the repository's default branch; its head branch lives in that same
 * repository, not in a fork; a reviewer agent is configured in {@link AgentReviewProperties}; the repository is in
 * the review list; and its author is an active member, by the same rule as
 * {@link AgentReviewValidator#isAuthorAnActiveMember}.
 *
 * The webhook publishes its events outside a transaction, so this is a plain event listener, and it runs on the
 * routine executor, so the webhook's answer to GitHub never waits for the routine vendor and a failure here never
 * fails the delivery for the other listeners. It catches nothing: Spring's handler for an async method that
 * returns nothing, {@link org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler}, logs it
 * at error with its stack trace. A pull request whose review was not asked for waits for a person's review.
 */
@Component
@RequiredArgsConstructor
public class AgentPullRequestReviewListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPullRequestReviewListener.class);

    private final AgentReviewValidator agentReviewValidator;
    private final AgentReviewProperties agentReviewProperties;
    private final AgentRoutineService agentRoutineService;
    private final LoggingService loggingService;

    /**
     * Fires the reviewer agent's routine for a pull request delivery that brings a head to review.
     *
     * @param event the delivery
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @EventListener
    public void onPullRequest(GithubPullRequestEvent event) {
        // The reviewer agent whose routine is fired; unset, nobody reviews.
        UUID reviewerAgentUserId = agentReviewProperties.getAgentUserId();
        // Only a ready pull request into the default branch of a listed repository, opened by an active member,
        // gets a review.
        boolean reviewWanted = isReviewWanted(event, reviewerAgentUserId);
        // Ask the reviewer's routine to review the delivered head; any other delivery fires nothing.
        fireTheReviewerWhenWanted(event, reviewerAgentUserId, reviewWanted);
    }

    /**
     * Tells whether the delivery brings a head the reviewer agent should review. The checks that need no lookup
     * run first, so most deliveries never reach the member lookup.
     */
    private boolean isReviewWanted(GithubPullRequestEvent event, UUID reviewerAgentUserId) {
        GithubDeliveryContext context = event.context();
        // Only a new pull request, a push, a reopened one or one that left draft brings a head to review.
        if (!AgentReviewConstant.PULL_REQUEST_REVIEW_ACTIONS.contains(context.action())) {
            return false;
        }
        // A draft is not ready; GitHub sends ready_for_review when it is. A delivery without the flag counts as a
        // draft, because nothing says it is ready.
        if (!Boolean.FALSE.equals(event.draft())) {
            return false;
        }
        // Only a merge into the default branch ships, and that branch's rules are the ones the approval counts for.
        if (event.defaultBranch() == null || !event.defaultBranch().equals(event.baseRef())) {
            return false;
        }
        // A fork owner's pushes would otherwise fire the reviewer and use up its hourly fires, so only a head in the
        // base repository is reviewed. A deleted fork names no head repository and counts as another one.
        if (event.headRepository() == null || !event.headRepository().equalsIgnoreCase(context.repositoryFullName())) {
            return false;
        }
        // Without a configured reviewer agent there is nobody to ask.
        if (reviewerAgentUserId == null) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER,
                    AgentPullRequestReviewListenerLogConstant.REVIEW_SKIPPED_NO_REVIEWER, context.deliveryId(),
                    context.repositoryFullName(), event.number());
            return false;
        }
        // The reviewer agent reviews only the repositories on the review list.
        if (!agentReviewValidator.isRepositoryListed(context.repositoryFullName())) {
            return false;
        }
        // A review is public text in the reviewer account's name, so only an active member's pull request gets one.
        return agentReviewValidator.isAuthorAnActiveMember(event.authorLogin(), event.authorAssociation(),
                context.organizationId());
    }

    /**
     * Fires the reviewer's routine with the repository, the number and the head to review, and logs what came of
     * it: a reviewer without a usable routine at debug, a routine that did not start at error.
     */
    private void fireTheReviewerWhenWanted(GithubPullRequestEvent event, UUID reviewerAgentUserId,
                                           boolean reviewWanted) {
        // A delivery that brings nothing to review fires nothing.
        if (!reviewWanted) {
            return;
        }
        GithubDeliveryContext context = event.context();
        String fireText = JsonUtil.toJson(new AgentPullRequestReviewFireText(
                AgentReviewConstant.PULL_REQUEST_REVIEW_FIRE_TEXT_VERSION,
                AgentReviewConstant.PULL_REQUEST_REVIEW_FIRE_KIND, context.repositoryFullName(), event.number(),
                event.headSha()));
        Optional<RoutineFireResult> fire = agentRoutineService.fire(context.organizationId(), reviewerAgentUserId,
                fireText);
        // A reviewer without a usable routine cannot be asked; the routine service logged why.
        if (fire.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER,
                    AgentPullRequestReviewListenerLogConstant.REVIEW_SKIPPED_NO_ROUTINE, context.deliveryId(),
                    reviewerAgentUserId, context.repositoryFullName(), event.number());
            return;
        }
        // A routine that did not start leaves the pull request without the reviewer's approval.
        if (fire.get().status() != RoutineFireStatus.FIRED) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    AgentPullRequestReviewListenerLogConstant.REVIEW_FIRE_NOT_STARTED, context.deliveryId(),
                    reviewerAgentUserId, context.repositoryFullName(), event.number(), event.headSha(),
                    fire.get().status());
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AgentPullRequestReviewListenerLogConstant.REVIEW_FIRED,
                context.deliveryId(), reviewerAgentUserId, context.repositoryFullName(), event.number(),
                event.headSha());
    }
}
