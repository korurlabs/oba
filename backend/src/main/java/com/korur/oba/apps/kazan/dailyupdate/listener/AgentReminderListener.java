package com.korur.oba.apps.kazan.dailyupdate.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import static com.korur.oba.apps.kazan.dailyupdate.constant.listener.AgentReminderListenerLogConstant.*;

import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentReminderRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Posts an agent's morning reminder of its tickets that still wait for people, in the agent's own name, under the
 * agent's daily update card of today. Agent work publishes an {@link AgentReminderRequestedEvent} each workday
 * morning, and {@link DailyUpdateService#postAgentReminder} shows each ticket's phase on the card and posts one
 * reply that mentions the people of every ticket.
 *
 * The server posts the reminder, so no request passes
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} for it.
 * {@link DailyUpdateValidator#ensureAgentMayPost} makes the checks that interceptor makes of a person first, so
 * an agent that is gone or may no longer write in Kazan posts nothing.
 *
 * The scheduler publishes the event outside a transaction, so the listener runs synchronously: a listener that
 * waited for a commit would never run.
 *
 * The listener catches nothing. The validator's refusal of an agent that may no longer write in Kazan, an agent,
 * membership, organization or day's entry that is gone, and an Updates channel the agent cannot read leave the
 * listener as any other error does and reach the scheduler, which logs it at error and still reminds the other
 * agents.
 */
@Component
@RequiredArgsConstructor
public class AgentReminderListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentReminderListener.class);

    private final DailyUpdateValidator dailyUpdateValidator;
    private final DailyUpdateService dailyUpdateService;
    private final LoggingService loggingService;

    /**
     * Posts the reminder in the agent's name. The validator's refusal of the agent, a missing agent, entry or
     * channel, and any other error leave the listener for the scheduler, which logs it at error.
     *
     * @param event the agent's waiting tickets of this morning
     */
    @EventListener
    public void onAgentReminderRequested(AgentReminderRequestedEvent event) {
        // Record which agent reminds people of how many tickets, so a reminder that never shows can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_REMINDER_REQUESTED, event.agentUserId(),
                event.items().size());
        // The reminder is posted in the agent's name, so the agent must pass every check a person's post passes.
        User agent = dailyUpdateValidator.ensureAgentMayPost(event.organizationId(), event.agentUserId());
        // Show each ticket's phase on the agent's card and post one reminder under it, naming the people.
        dailyUpdateService.postAgentReminder(agent, event.organizationId(), event.items());
        // Record that the reminder was handled; the service logs whether it was posted and whom it named.
        loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_REMINDER_HANDLED, event.agentUserId());
    }
}
