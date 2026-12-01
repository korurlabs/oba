package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static com.korur.oba.apps.kaya.agentwork.constant.helper.AgentRunTicketReporterLogConstant.*;

/**
 * Writes what happens to an agent's run and its pull request on the ticket: a comment and a
 * status move, both in the agent's name, because a comment needs a user as its author and the run
 * is the agent's. Runs inside the caller's transaction, so a change that rolls back takes its
 * report with it.
 */
@Component
@RequiredArgsConstructor
public class AgentRunTicketReporter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunTicketReporter.class);

    private final TicketQueryService ticketQueryService;
    private final TicketService ticketService;
    private final CommentService commentService;
    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    /**
     * Comments on a ticket in the agent's name. A deleted ticket, or an agent that left the
     * organization, gets no comment, and the skip is logged.
     *
     * @param organizationId organization of the run
     * @param agentUserId    the agent
     * @param ticketId       the ticket, nullable once it was deleted
     * @param text           the comment
     */
    public void comment(UUID organizationId, UUID agentUserId, UUID ticketId, String text) {
        Optional<Ticket> ticket = ticketId == null ? Optional.empty() : ticketQueryService.findEntityById(ticketId);
        if (ticket.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, COMMENT_SKIPPED_TICKET_GONE, ticketId, agentUserId);
            return;
        }
        Optional<User> agent = userQueryService.findAgent(organizationId, agentUserId);
        if (agent.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, COMMENT_SKIPPED_AGENT_GONE, ticketId, agentUserId);
            return;
        }
        commentService.createAgentComment(agent.get(), ticket.get(), text);
    }

    /**
     * Moves a ticket in the agent's name, only from one of the given statuses, so a person's later
     * move is never undone.
     *
     * @param ticketId     the ticket, nullable once it was deleted
     * @param agentUserId  the agent
     * @param fromStatuses the statuses the ticket may be in for the move
     * @param targetStatus the status to move to, never DONE
     */
    public void move(UUID ticketId, UUID agentUserId, Set<AgentTicketStage> fromStatuses, AgentTicketStage targetStatus) {
        if (ticketId != null) {
            ticketService.moveForAgentRun(ticketId, agentUserId, fromStatuses, targetStatus);
        }
    }

    /**
     * Reports a run that ended without its result: the ticket goes back to TODO and the comment
     * names what happened. The assignment stays.
     *
     * @param organizationId organization of the run
     * @param agentUserId    the agent
     * @param ticketId       the ticket, nullable once it was deleted
     * @param text           the comment
     */
    public void reportEnd(UUID organizationId, UUID agentUserId, UUID ticketId, String text) {
        move(ticketId, agentUserId, AgentRunConstant.STATUSES_RESET_ON_FAILURE, AgentTicketStage.TODO);
        comment(organizationId, agentUserId, ticketId, text);
    }
}
