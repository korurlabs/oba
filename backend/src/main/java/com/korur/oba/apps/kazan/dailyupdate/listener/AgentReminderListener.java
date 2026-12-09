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
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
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
 * waited for a commit would never run. Each skip is logged at warn. Any other error leaves the listener and
 * reaches the scheduler, which logs it.
 */
@Component
@RequiredArgsConstructor
public class AgentReminderListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentReminderListener.class);

    private final DailyUpdateValidator dailyUpdateValidator;
    private final DailyUpdateService dailyUpdateService;
    private final LoggingService loggingService;

    /**
     * Posts the reminder in the agent's name. An agent that is gone or may no longer write in Kazan is skipped:
     * logged at warn, with nothing posted. Any other error leaves the listener to the scheduler.
     *
     * @param event the agent's waiting tickets of this morning
     */
    @EventListener
    public void onAgentReminderRequested(AgentReminderRequestedEvent event) {
        try {
            // Record which agent reminds people of how many tickets, so a reminder that never shows can be traced.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_REMINDER_REQUESTED, event.agentUserId(),
                    event.items().size());
            // The reminder is posted in the agent's name, so the agent must pass every check a person's post passes.
            User agent = dailyUpdateValidator.ensureAgentMayPost(event.organizationId(), event.agentUserId());
            // Show each ticket's phase on the agent's card and post one reminder under it, naming the people.
            dailyUpdateService.postAgentReminder(agent, event.organizationId(), event.items());
            // Record that the reminder was handled; the service logs whether it was posted and whom it named.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_REMINDER_HANDLED, event.agentUserId());
        } catch (ForbiddenException agentMayNotPost) {
            // rule-10-no-op -- reason: an agent whose account, membership or organization is disabled, whose role is
            // below MEMBER or who lost Kazan posts nothing, as a refused person could not; an expected outcome,
            // and the check logged why.
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_REMINDER_SKIPPED_AGENT_MAY_NOT_POST,
                    event.agentUserId());
        } catch (NotFoundException agentOrEntryGone) {
            // rule-10-no-op -- reason: an agent, membership, organization or day's entry deleted since, or an
            // Updates channel the agent cannot read, is an expected outcome; there is nobody to post in the name
            // of, or nowhere to post it.
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_REMINDER_SKIPPED_GONE, event.agentUserId());
        }
    }
}
