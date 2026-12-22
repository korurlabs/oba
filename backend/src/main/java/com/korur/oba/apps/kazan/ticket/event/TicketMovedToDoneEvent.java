package com.korur.oba.apps.kazan.ticket.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Says that a ticket just reached DONE. Like every event, it is a small record of what happened and knows
 * nothing of who reacts to it.
 *
 * Bigger picture:
 * Published by {@link com.korur.oba.apps.kazan.ticket.service.impl.TicketServiceImpl} through Spring's
 * {@link org.springframework.context.ApplicationEventPublisher} from both paths to DONE, inside the transaction
 * of the move: {@code updateTicket}, when a person moves the ticket, and {@code moveForAgentRun}, when the agent
 * flow moves it after its pull request was merged.
 *
 * Listeners today, all synchronous in that transaction:
 * {@link com.korur.oba.apps.kazan.ticket.listener.TicketAgentRoutineListener#onTicketMovedToDone} tells agent
 * work the ticket is closed, so an agent's open run on it is cancelled,
 * {@link com.korur.oba.apps.kazan.ticket.listener.TicketDrillListener#onTicketMovedToDone} completes a DRILL
 * ticket, which opens the next drill ticket of a recurring drill, and
 * {@link com.korur.oba.apps.kazan.ticket.listener.TicketExpirationListener#onTicketMovedToDone} completes an
 * EXPIRATION ticket, which opens the next expiration ticket of a recurring expiry.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-30
 * @updated 2026-12-21
 * @param organizationId organization of the ticket's board
 * @param ticketId       the ticket
 * @param actorId        the person who moved it, or the agent the move was made for
 */
public record TicketMovedToDoneEvent(UUID organizationId, UUID ticketId, UUID actorId) {
}
