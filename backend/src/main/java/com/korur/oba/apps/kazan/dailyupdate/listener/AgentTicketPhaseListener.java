package com.korur.oba.apps.kazan.dailyupdate.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import static com.korur.oba.apps.kazan.dailyupdate.constant.listener.AgentTicketPhaseListenerLogConstant.*;

import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentTicketPhaseChangedEvent;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Shows where an agent's work on a ticket stands on the agent's daily update card, in the agent's own name. Agent
 * work publishes an {@link AgentTicketPhaseChangedEvent} each time that work reaches another phase, and
 * {@link DailyUpdateService#recordAgentTicketPhase} posts the card or edits the ticket's line on it, so the team
 * reads the agent's day as it reads a person's.
 *
 * The server writes the card, so no request passes
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} for it.
 * {@link DailyUpdateValidator#ensureAgentMayPost} makes the checks that interceptor makes of a person first, so
 * an agent that is gone or may no longer write in Kazan writes nothing.
 *
 * It runs after the publishing change commits and on the routine executor, as {@link AgentTicketNoticeListener}
 * does, so a rolled-back change shows nothing and a card that cannot be written never undoes the change.
 *
 * The listener catches nothing. The validator's refusal of an agent that may no longer write in Kazan, an agent,
 * membership, organization or card that is gone, and an Updates channel the agent cannot read leave the listener
 * as any other error does. Spring's handler for an async method that returns nothing,
 * {@link org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler}, logs it at error with its
 * stack trace; the committed change is not undone.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketPhaseListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentTicketPhaseListener.class);

    private final DailyUpdateValidator dailyUpdateValidator;
    private final DailyUpdateService dailyUpdateService;
    private final LoggingService loggingService;

    /**
     * Records the phase on the agent's card of today. The validator's refusal of the agent, a missing agent or
     * card, and any other error leave the listener: Spring's async handler logs it at error, and the committed
     * change is not undone.
     *
     * @param event the committed phase of an agent's work on a ticket
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAgentTicketPhaseChanged(AgentTicketPhaseChangedEvent event) {
        // Record which agent's work on which ticket reached which phase, so a card line that never shows can be
        // traced.
        loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_PHASE_CHANGED, event.ticketId(),
                event.agentUserId(), event.phase());
        // The card is written in the agent's name, so the agent must pass every check a person's update passes.
        User agent = dailyUpdateValidator.ensureAgentMayPost(event.organizationId(), event.agentUserId());
        // Show the phase on the ticket's line of the agent's card of today.
        dailyUpdateService.recordAgentTicketPhase(agent, event.organizationId(), event.ticketId(),
                event.phase());
        // Record that the phase was handled; the service logs whether a line was written and on which card.
        loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_PHASE_HANDLED, event.ticketId(),
                event.agentUserId(), event.phase());
    }
}
