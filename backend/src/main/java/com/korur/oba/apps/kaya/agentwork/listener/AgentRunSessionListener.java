package com.korur.oba.apps.kaya.agentwork.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.listener.AgentRunListenerLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentRun;
import com.korur.oba.apps.kaya.agentwork.entity.AgentTicket;
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunState;
import com.korur.oba.apps.kaya.agentwork.repository.AgentRunRepository;
import com.korur.oba.apps.kaya.agentwork.service.AgentTicketQueryService;
import com.korur.oba.apps.kaya.session.dto.projection.SessionRemoteLinkProjection;
import com.korur.oba.apps.kaya.session.event.SessionUpdatedEvent;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.apps.kaya.session.service.SessionService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Links the ticket of a running agent run to the session that records it, once a batch of that session has
 * committed. The run's session on the web reports no ticket, so without this link the session would not
 * name the ticket the run works on.
 *
 * A batch that arrives before the run started links nothing. The start is a command the same session runs,
 * so the batch that records the command's result arrives after the start and makes the link. Every batch
 * asks again; the link is added once and a repeat changes nothing. Only a RUNNING run is linked: after the
 * run ends, a link a person removed stays removed.
 *
 * It runs on the default executor, as the live stream of the same update does, so neither the batch nor
 * the routine fires wait for it. A failure is logged at error and not re-thrown: the batch has committed,
 * no caller waits for the result, and the next batch of the session asks again.
 */
@Component
@RequiredArgsConstructor
public class AgentRunSessionListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunSessionListener.class);

    private final SessionQueryService sessionQueryService;
    private final SessionService sessionService;
    private final AgentRunRepository agentRunRepository;
    private final AgentTicketQueryService agentTicketQueryService;
    private final LoggingService loggingService;

    /**
     * Links the ticket of every running run the updated session records.
     *
     * @param event the committed update of a session; a deleted session has no last event
     */
    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSessionUpdated(SessionUpdatedEvent event) {
        if (event.lastEventAt() == null) {
            return;
        }
        try {
            sessionQueryService.findRemoteLink(event.organizationId(), event.sessionId())
                    .ifPresent((SessionRemoteLinkProjection link) -> linkTickets(event, link));
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the batch has
            // committed and an async listener has no caller to rethrow to, and the next batch of the
            // session asks for the link again.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AgentRunListenerLogConstant.SESSION_TICKET_LINK_FAILED,
                    failure, event.organizationId(), event.sessionId());
        }
    }

    private void linkTickets(SessionUpdatedEvent event, SessionRemoteLinkProjection link) {
        for (AgentRun run : agentRunRepository.findAllByOrganizationIdAndAgentUserIdAndSessionIdAndState(
                event.organizationId(), link.getUserId(), link.getRemoteSessionId(), AgentRunState.RUNNING)) {
            if (run.getTicketId() == null) {
                continue;
            }
            agentTicketQueryService.findLive(run.getTicketId())
                    .ifPresent((AgentTicket ticket) -> sessionService.linkAgentRunTicket(event.organizationId(),
                            event.sessionId(), ticket.getKey()));
        }
    }
}
