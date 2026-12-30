package com.korur.oba.apps.skills.agentwork.listener;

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
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.skills.agentwork.constant.listener.AgentPullRequestReviewListenerLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentPullRequestReviewFireText;
import com.korur.oba.apps.skills.agentwork.enums.AgentReviewFolderState;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.service.AgentPullRequestService;
import com.korur.oba.apps.skills.agentwork.service.AgentReviewService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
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
 * {@link com.korur.oba.apps.skills.agentwork.service.AgentReviewService#post}, which checks everything again.
 *
 * A review is asked for only when {@link AgentReviewValidator#isPullRequestReviewWanted} finds that every one of
 * these holds, so the reviewer agent spends its fires only on pull requests its review can count for: the action is
 * in {@link AgentReviewConstant#PULL_REQUEST_REVIEW_ACTIONS}; the pull request is no draft; it merges into the
 * repository's default branch; its head branch lives in that same repository, not in a fork; a reviewer agent is
 * configured in {@link AgentReviewProperties}; the repository is in the review list; and its author is an active
 * member, by the same rule as {@link AgentReviewValidator#isAuthorAnActiveMember}.
 *
 * The review list may limit the reviewer agent to a folder of the repository. Every delivery of such an action
 * therefore applies {@link AgentPullRequestService#applyFolderLimit}, also when no review is wanted, because a push
 * can take an agent's pull request with auto-merge on out of the folder. Only a head inside it is asked for.
 *
 * While the ticket of an agent's pull request has an open run, {@link AgentReviewService#isReviewHeldByOpenRun} holds
 * the ask: nothing is recorded or fired, and a sweep after the run asks.
 *
 * Before the fire the ask is recorded on the row of an agent run's pull request through
 * {@link AgentReviewService#recordReviewAsk}, so the sweep, which asks again for a head that still has no verdict
 * after a lost delivery or a failed reviewer session, does not ask for the same head before its wait has passed.
 * A delivery can come before Skills has that row, and then nothing is recorded: the sweep's wait, which then counts from
 * the moment Skills recorded the head, covers the ask instead.
 * The ask is recorded before the fire, so a record that fails leaves the head to the sweep instead of asking twice.
 * Then {@link AgentReviewService#removeHostedCredit} takes the credit line that the agents' hosted environment appends
 * off the end of an agent pull request's description, so the reviewer agent does not request changes for a line the
 * agent cannot remove; it never throws, so a failed edit still asks for the review.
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
    private final AgentReviewService agentReviewService;
    private final AgentPullRequestService agentPullRequestService;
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
        boolean reviewWanted = agentReviewValidator.isPullRequestReviewWanted(event, reviewerAgentUserId);
        // A new head must fit the folder the reviewer agent is limited to, whether or not a review is wanted.
        boolean insideFolder = applyFolderLimitToDeliveredHead(event, reviewWanted);
        // Ask the reviewer's routine to review the delivered head; any other delivery fires nothing.
        fireTheReviewerWhenWanted(event, reviewerAgentUserId, reviewWanted, insideFolder);
    }

    /**
     * Applies the folder limit to a delivered head and tells whether the reviewer agent may review it.
     */
    private boolean applyFolderLimitToDeliveredHead(GithubPullRequestEvent event, boolean reviewWanted) {
        GithubDeliveryContext context = event.context();
        // Any other action, such as closed or labeled, brings no head to judge.
        if (!AgentReviewConstant.PULL_REQUEST_REVIEW_ACTIONS.contains(context.action())) {
            return false;
        }
        return agentPullRequestService.applyFolderLimit(context.organizationId(), context.repositoryFullName(),
                event.number(), event.baseRef(), event.defaultBranch(), event.headSha(), reviewWanted)
                == AgentReviewFolderState.INSIDE;
    }

    /**
     * Fires the reviewer's routine with the repository, the number and the head to review, and logs what came of
     * it: a reviewer without a usable routine at debug, a routine that did not start at error.
     */
    private void fireTheReviewerWhenWanted(GithubPullRequestEvent event, UUID reviewerAgentUserId,
                                           boolean reviewWanted, boolean insideFolder) {
        // A delivery that brings nothing to review, or a head a person must review, fires nothing.
        if (!reviewWanted || !insideFolder) {
            return;
        }
        GithubDeliveryContext context = event.context();
        // Skills refuses an approval while the ticket has an open run, so the ask is left to a sweep after that run.
        if (agentReviewService.isReviewHeldByOpenRun(context.organizationId(), context.repositoryFullName(),
                event.number())) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER,
                    AgentPullRequestReviewListenerLogConstant.REVIEW_HELD_BY_OPEN_RUN, context.deliveryId(),
                    context.repositoryFullName(), event.number(), event.headSha());
            return;
        }
        // Record the ask first, so the sweep does not ask for the same head again before its wait has passed.
        agentReviewService.recordReviewAsk(context.organizationId(), context.repositoryFullName(), event.number(),
                event.headSha());
        // Take the hosted credit off an agent's description before the reviewer reads it; a failure still asks.
        agentReviewService.removeHostedCredit(context.organizationId(), context.repositoryFullName(), event.number());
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
