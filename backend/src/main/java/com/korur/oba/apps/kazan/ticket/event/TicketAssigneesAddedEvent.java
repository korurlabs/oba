package com.korur.oba.apps.kazan.ticket.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Published when a ticket create or update adds assignees to a ticket. Only the users the change
 * added are named, so an update that keeps an assignee does not start that assignee's work again.
 *
 * {@link com.korur.oba.apps.kazan.ticket.listener.TicketAgentRoutineListener} queues a run for an agent
 * among the added users inside the transaction of the change, so a refused run rolls the change back,
 * and the run is fired only after the commit, so a rolled-back assignment starts nothing. The actor's
 * kind travels with the event, because only an assignment a person made starts an agent. The agents
 * among the added users travel with it too: the change read every added user to assign it, so the
 * listener tells an assignment of people only, the usual one, without reading anything.
 *
 * {@link com.korur.oba.apps.kazan.ticket.listener.TicketInboxListener} tells the added users who may
 * read the ticket about it in their inbox, after the commit. The title travels with the event so that
 * the notification can name the ticket without reading it again.
 *
 * @param organizationId    organization of the ticket's board
 * @param ticketId          the ticket
 * @param ticketKey         key of the ticket, "KZN-311"
 * @param ticketTitle       title of the ticket at the time of the change
 * @param addedUserIds      the users the change added as assignees, not empty
 * @param addedAgentUserIds the agents among the added users, in the same order; empty when only people
 *                          were added
 * @param actorId           the user who made the change
 * @param actorKind         the kind of that user
 */
public record TicketAssigneesAddedEvent(UUID organizationId,
                                        UUID ticketId,
                                        String ticketKey,
                                        String ticketTitle,
                                        List<UUID> addedUserIds,
                                        List<UUID> addedAgentUserIds,
                                        UUID actorId,
                                        UserKind actorKind) {

    public TicketAssigneesAddedEvent {
        addedUserIds = List.copyOf(addedUserIds);
        addedAgentUserIds = List.copyOf(addedAgentUserIds);
    }

    /**
     * Purpose:
     * Describes the event by its organization, ticket and actor ids and the count of added users,
     * without the ticket title.
     *
     * Bigger picture:
     * The title may be read only by those who may read the ticket, so it stays out of every log line
     * that prints this record.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "TicketAssigneesAddedEvent[organizationId=" + organizationId + ", ticketId=" + ticketId
                + ", actorId=" + actorId + ", addedUsers=" + addedUserIds.size() + "]";
    }
}
