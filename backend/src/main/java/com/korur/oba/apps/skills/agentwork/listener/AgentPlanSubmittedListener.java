package com.korur.oba.apps.skills.agentwork.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.constant.AgentReviewConstant;
import com.korur.oba.apps.skills.agentwork.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.skills.agentwork.dto.AgentPlanReviewFireText;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.plan.event.AgentPlanSubmittedEvent;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.agent.service.AgentTicketReader;

/**
 * Asks the reviewer agent for its verdict on a new version of an agent's plan, by firing the reviewer's routine with
 * an {@link AgentPlanReviewFireText} once the {@link AgentPlanSubmittedEvent} has committed. The routine then reads
 * the version and gives its verdict through the plan review endpoints.
 *
 * No fire goes out when no reviewer agent is configured in {@link AgentReviewProperties}, when the plan's repository
 * is not on the review list, when the list limits the reviewer to a folder and the version is not known to stay
 * inside it, when the plan's ticket was deleted since, or when the reviewer has no routine that fires: the plan then
 * stays OPEN for an admin to decide. The reviewer agent's authority over plans reaches no further than the
 * repositories and folders whose pull requests it reviews, which
 * {@link AgentReviewFolderValidator#isPlanInsideFolder} tells, so any other plan waits for an admin.
 * {@link AgentRoutineService#fire} logs a routine it cannot fire, and logs at error a fire the vendor did not
 * accept, with its status, so this listener does not log either again.
 *
 * It runs after the version commits and on the routine executor, as the other listeners of agent work do, so a
 * rolled-back version is never reviewed and no request waits for the vendor. The listener catches nothing: an error
 * leaves it, and Spring's handler for an async method that returns nothing,
 * {@link org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler}, logs it at error with its stack
 * trace; the stored version stays, OPEN for an admin.
 */
@Component
@RequiredArgsConstructor
public class AgentPlanSubmittedListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPlanSubmittedListener.class);

    private final AgentReviewProperties agentReviewProperties;
    private final AgentReviewFolderValidator agentReviewFolderValidator;
    // Names the repository a plan changes, which the plan app keeps.
    private final PlanQueryService planQueryService;
    private final AgentTicketReader agentTicketReader;
    private final AgentRoutineService agentRoutineService;
    private final LoggingService loggingService;

    /**
     * Fires the reviewer agent's routine for the new version, once.
     *
     * @param event the committed new version of an agent's plan
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAgentPlanSubmitted(AgentPlanSubmittedEvent event) {
        // Record which version waits for the reviewer agent, so a verdict that never comes can be traced.
        loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.PLAN_REVIEW_FIRING,
                event.organizationId(), event.planId(), event.versionId());
        // The reviewer agent configured for this server; without one, plans wait for an admin.
        UUID reviewerAgentUserId = agentReviewProperties.getAgentUserId();
        // Fire the reviewer's routine with the version to review.
        Optional<RoutineFireResult> fireResult = fireTheReviewerAgent(event, reviewerAgentUserId);
        // Record whether a fire went out; the routine service logged its outcome.
        loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.PLAN_REVIEW_FIRE_HANDLED,
                event.planId(), event.versionId(), reviewerAgentUserId, fireResult.isPresent());
    }

    /**
     * Fires the reviewer's routine with the plan review text, which names the ticket by its key.
     *
     * @return the fire result; empty when no reviewer agent is configured, the plan's repository is not on the
     *         review list, the version is not known to stay inside the listed folder, the ticket was deleted since,
     *         or the reviewer has no routine that fires
     */
    private Optional<RoutineFireResult> fireTheReviewerAgent(AgentPlanSubmittedEvent event, UUID reviewerAgentUserId) {
        // Without a configured reviewer agent nobody is asked.
        if (reviewerAgentUserId == null) {
            return Optional.empty();
        }
        // The reviewer agent decides plans only for the repositories and folders whose pull requests it reviews; a
        // plan that may leave the folder, is for another repository or names none any more waits for an admin.
        String repository = planQueryService.findAgentPlanRepository(event.organizationId(), event.planId());
        if (!agentReviewFolderValidator.isPlanInsideFolder(event.organizationId(), repository, event.versionId())) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER,
                    AgentRunListenerLogConstant.PLAN_REVIEW_SKIPPED_NOT_FOR_REVIEWER, event.planId(),
                    event.versionId(), repository);
            return Optional.empty();
        }
        // A ticket deleted since cancelled its runs, so its plan is not reviewed.
        Optional<AgentTicketView> ticket = agentTicketReader.findLive(event.organizationId(), event.ticketId());
        if (ticket.isEmpty()) {
            return Optional.empty();
        }
        String fireText = JsonUtil.toJson(new AgentPlanReviewFireText(AgentReviewConstant.PLAN_REVIEW_FIRE_TEXT_VERSION,
                AgentReviewConstant.PLAN_REVIEW_FIRE_KIND, event.planId(), event.versionId(), ticket.get().key()));
        return agentRoutineService.fire(event.organizationId(), reviewerAgentUserId, fireText);
    }
}
