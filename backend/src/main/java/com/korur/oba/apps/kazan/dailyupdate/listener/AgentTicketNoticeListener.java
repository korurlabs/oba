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
import static com.korur.oba.apps.kazan.dailyupdate.constant.listener.AgentTicketNoticeListenerLogConstant.*;

import com.korur.oba.apps.kazan.dailyupdate.service.DailyUpdateService;
import com.korur.oba.apps.kazan.dailyupdate.validator.DailyUpdateValidator;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Posts the notice an agent owes the people who must act on its ticket, in the agent's own name, in the
 * organization's Updates channel. A ticket comment reaches nobody by itself, so agent work publishes an
 * {@link AgentTicketNoticeRequestedEvent} when a person must act, and
 * {@link DailyUpdateService#postAgentNotice} shows the event's phase on the agent's daily update card and posts
 * the notice as a reply under the card, or under the agent's plain message of the day when it has no card,
 * mentioning each recipient after the event's label.
 *
 * The server posts the notice, so no request passes
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} for it.
 * {@link DailyUpdateValidator#ensureAgentMayPost} makes the checks that interceptor makes of a person first, so
 * an agent that is gone or may no longer write in Kazan posts nothing.
 *
 * It runs after the publishing change commits and on the routine executor, as the other listeners of agent work
 * do, so a rolled-back change posts nothing and a notice that cannot be posted never undoes the change. A ticket
 * deleted since posts nothing. Each skip is logged at warn.
 *
 * Any other error leaves the listener. Spring's handler for an async method that returns nothing,
 * {@link org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler}, logs it at error with its
 * stack trace; the committed change is not undone and the ticket comment stays.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketNoticeListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentTicketNoticeListener.class);

    private final DailyUpdateValidator dailyUpdateValidator;
    private final TicketQueryService ticketQueryService;
    private final DailyUpdateService dailyUpdateService;
    private final LoggingService loggingService;

    /**
     * Posts the notice in the agent's name. An agent that is gone or may no longer write in Kazan, and a ticket
     * deleted since, are skipped: logged at warn, with nothing posted. Any other error leaves the listener,
     * Spring's async handler logs it at error, and the committed change is not undone.
     *
     * @param event the committed notice of an agent's ticket
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAgentTicketNoticeRequested(AgentTicketNoticeRequestedEvent event) {
        try {
            // Record which agent tells whom about which ticket, so a notice that never shows can be traced.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_REQUESTED, event.ticketId(),
                    event.agentUserId(), event.recipientUserIds());
            // The notice is posted in the agent's name, so the agent must pass every check a person's post passes.
            User agent = dailyUpdateValidator.ensureAgentMayPost(event.organizationId(), event.agentUserId());
            // The notice names the ticket by its key; a ticket deleted since gets no notice.
            Ticket ticket = ticketQueryService.getEntityById(event.ticketId());
            // Show the phase on the agent's card and post the notice in the card's thread of the day in the Updates
            // channel, naming the recipients.
            dailyUpdateService.postAgentNotice(agent, event.organizationId(), ticket, event.phase(), event.text(),
                    event.recipientLabel(), event.recipientUserIds());
            // Record that the notice was handled; the service logs whether it was posted and whom it named.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_HANDLED, event.ticketId(),
                    event.agentUserId());
        } catch (ForbiddenException agentMayNotPost) {
            // rule-10-no-op -- reason: an agent whose account, membership or organization is disabled, whose role is
            // below MEMBER or who lost Kazan posts nothing, as a refused person could not; an expected outcome,
            // the check logged why, and the ticket comment stays.
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_SKIPPED_AGENT_MAY_NOT_POST,
                    event.ticketId(), event.agentUserId());
        } catch (NotFoundException agentOrTicketGone) {
            // rule-10-no-op -- reason: an agent, membership, organization, ticket or day's entry deleted since
            // the notice, or an Updates channel the agent cannot read, is an expected outcome; there is nobody to
            // post in the name of, nothing to post about, or nowhere to post it.
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_NOTICE_SKIPPED_GONE, event.ticketId(),
                    event.agentUserId());
        }
    }
}
