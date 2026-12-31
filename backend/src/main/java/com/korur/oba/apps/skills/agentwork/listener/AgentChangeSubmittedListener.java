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
import com.korur.oba.apps.skills.agentwork.dto.AgentChangeReviewFireText;
import com.korur.oba.apps.skills.agentwork.properties.AgentReviewProperties;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.review.service.ReviewQueryService;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.event.VersionSubmittedEvent;
import com.korur.oba.apps.skills.version.service.VersionQueryService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.JsonUtil;
import com.korur.oba.shrine.agent.routine.service.AgentRoutineService;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Asks the reviewer agent for its decision on a config change that went into review, by firing the reviewer's routine
 * with an {@link AgentChangeReviewFireText} once the {@link VersionSubmittedEvent} has committed. The routine then
 * reads the change and approves or rejects it through the agent change review endpoints.
 *
 * No fire goes out when no reviewer agent is configured in {@link AgentReviewProperties}, when the reviewer agent is
 * no agent of the version's organization, when the agent may not decide the change, or when the reviewer has no
 * routine that fires: the change then stays in review for a person. The agent never approves code that runs on a
 * developer's machine, never decides an agent's change and never stands in for the admin a MEMBER's change still
 * needs, which {@link ReviewQueryService#findAgentRefusal} tells. {@link AgentRoutineService#fire} logs a routine it
 * cannot fire, and logs at error a fire the vendor did not accept, so this listener does not log either again.
 *
 * It runs after the version commits and on the routine executor, as the other listeners of agent work do, so a
 * submit that rolled back is never reviewed and no request waits for the vendor. The listener catches nothing: an
 * error leaves it, and Spring's handler for an async method that returns nothing,
 * {@link org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler}, logs it at error with its stack
 * trace; the version stays in review for a person.
 */
@Component
@RequiredArgsConstructor
public class AgentChangeSubmittedListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentChangeSubmittedListener.class);

    private final AgentReviewProperties agentReviewProperties;
    private final UserQueryService userQueryService;
    private final VersionQueryService versionQueryService;
    private final PackQueryService packQueryService;
    private final ReviewQueryService reviewQueryService;
    private final AgentRoutineService agentRoutineService;
    private final LoggingService loggingService;

    /**
     * Fires the reviewer agent's routine for the change now in review, once.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param event the committed submit or proposal of a version
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onVersionSubmitted(VersionSubmittedEvent event) {
        // Record which change waits for the reviewer agent, so a decision that never comes can be traced.
        loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.CHANGE_REVIEW_FIRING,
                event.organizationId(), event.versionId());
        // The reviewer agent configured for this server; without one, changes wait for a person.
        UUID reviewerAgentUserId = agentReviewProperties.getAgentUserId();
        // Fire the reviewer's routine with the change to decide.
        Optional<RoutineFireResult> fireResult = fireTheReviewerAgent(event, reviewerAgentUserId);
        // Record whether a fire went out; the routine service logged its outcome.
        loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.CHANGE_REVIEW_FIRE_HANDLED,
                event.versionId(), reviewerAgentUserId, fireResult.isPresent());
    }

    /**
     * Fires the reviewer's routine with the change review text, which names the version, its pack and its number.
     *
     * @return the fire result; empty when no reviewer agent is configured, the reviewer agent is no agent of the
     *         version's organization, the agent may not decide the change, or the reviewer has no routine that fires
     */
    private Optional<RoutineFireResult> fireTheReviewerAgent(VersionSubmittedEvent event, UUID reviewerAgentUserId) {
        // Without a configured reviewer agent nobody is asked.
        if (reviewerAgentUserId == null) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.CHANGE_REVIEW_SKIPPED_NO_REVIEWER,
                    event.versionId());
            return Optional.empty();
        }
        // The reviewer agent decides only the changes of its own organization.
        if (userQueryService.findAgent(event.organizationId(), reviewerAgentUserId).isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER,
                    AgentRunListenerLogConstant.CHANGE_REVIEW_SKIPPED_OTHER_ORGANIZATION, event.organizationId(),
                    event.versionId(), reviewerAgentUserId);
            return Optional.empty();
        }
        Version version = versionQueryService.getEntityById(event.organizationId(), event.versionId());
        // An executable change, an agent's change or a MEMBER's change is never sent to the agent; a person decides it.
        Optional<String> refusal = reviewQueryService.findAgentRefusal(event.organizationId(), version,
                reviewerAgentUserId);
        if (refusal.isPresent()) {
            loggingService.debug(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.CHANGE_REVIEW_SKIPPED_REFUSED,
                    event.versionId(), refusal.get());
            return Optional.empty();
        }
        Pack pack = packQueryService.getEntityById(event.organizationId(), version.getPackId());
        String fireText = JsonUtil.toJson(new AgentChangeReviewFireText(AgentReviewConstant.CHANGE_REVIEW_FIRE_TEXT_VERSION,
                AgentReviewConstant.CHANGE_REVIEW_FIRE_KIND, version.getId(), pack.getId(), pack.getName(),
                version.getNumber()));
        return agentRoutineService.fire(event.organizationId(), reviewerAgentUserId, fireText);
    }
}
