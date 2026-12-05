package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import static com.korur.oba.apps.kazan.ticket.constant.listener.AgentTicketUpdateListenerLogConstant.*;

import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentTicketUpdateRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Writes on a ticket what agent work reports about an agent's run: a move of the ticket and a comment, both
 * in the agent's name, the move first. Agent work decides what to say; Kazan owns the ticket and its
 * comments, so it writes them.
 *
 * The handler runs synchronously inside the transaction of the run change, so a failed write rolls the run
 * change back, and a rolled-back run change leaves nothing on the ticket.
 *
 * A comment needs a live ticket and an author: a deleted ticket, or an agent that left the organization,
 * gets no comment, and the skip is logged. The move skips a deleted ticket by itself.
 */
@Component
@RequiredArgsConstructor
public class AgentTicketUpdateListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentTicketUpdateListener.class);

    private final TicketService ticketService;
    private final TicketQueryService ticketQueryService;
    private final CommentService commentService;
    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Moves the ticket when the event names a target stage, then writes the comment when it names one.
     *
     * @param event the move and comment agent work asks for, before the run change commits
     */
    @EventListener
    public void onAgentTicketUpdateRequested(AgentTicketUpdateRequestedEvent event) {
        if (event.targetStage() != null) {
            ticketService.moveForAgentRun(event.ticketId(), event.agentUserId(), event.allowedFromStages(),
                    event.targetStage());
        }
        if (event.comment() != null) {
            comment(event);
        }
    }

    private void comment(AgentTicketUpdateRequestedEvent event) {
        Optional<Ticket> ticket = ticketQueryService.findEntityById(event.ticketId());
        if (ticket.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, COMMENT_SKIPPED_TICKET_GONE, event.ticketId(),
                    event.agentUserId());
            return;
        }
        Optional<User> agent = userQueryService.findAgent(event.organizationId(), event.agentUserId());
        if (agent.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, COMMENT_SKIPPED_AGENT_GONE, event.ticketId(),
                    event.agentUserId());
            return;
        }
        commentService.createAgentComment(agent.get(), ticket.get(), event.comment());
    }
}
