package com.korur.oba.apps.kazan.ticket.service;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;

/**
 * Purpose:
 * Reminds the people of an expiration ticket of its expiry, once per reminder step.
 *
 * Bigger picture:
 * An expiration ticket is an ordinary Kazan ticket of type EXPIRATION, so its reminders belong to the ticket
 * domain. Each email is recorded in kazan.ticket_expiration_reminders, which keeps every step to one email per
 * person and expiry and shows the ticket's people who was told and when.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
public interface TicketExpirationService {

    /**
     * Purpose:
     * Finds the expiration tickets the daily run looks at.
     *
     * Bigger picture:
     * Every live, open expiration ticket whose expiry already falls within its first reminder may have a step due;
     * {@link #remindTicket} decides per ticket whether one is. A ticket further ahead is not read at all.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param now the moment of the run
     * @return the ticket ids, soonest expiry first
     */
    List<UUID> findTicketIdsDueForReminder(Instant now);

    /**
     * Purpose:
     * Emails the people of one expiration ticket when it has reached a reminder step.
     *
     * Bigger picture:
     * For example, KZN-88 (first reminder 90 days) expires in 20 days: step 30 is due, and each human assignee and
     * reviewer who may open Kazan gets one email; a rerun sends nothing until the expiry moves. With none of them,
     * the organization's active OWNERs and ADMINs are told. A DONE, deleted or retyped ticket, or an expiry beyond
     * its first reminder, sends nothing. Record and email share one transaction, so a failed outbox write retries.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param ticketId the expiration ticket
     * @param now      the moment of the run
     * @return the number of emails queued
     */
    int remindTicket(UUID ticketId, Instant now);

    /**
     * Purpose:
     * Opens the next expiration ticket of a recurring expiry when its ticket reached DONE.
     *
     * Bigger picture:
     * Runs inside the transaction of the move to DONE, so a failure rolls the move back. For example, OPS-41
     * "Renew the korur.com domain" (DOMAIN, expires 2027-03-31, every 12 months) reaches DONE: this opens OPS-87
     * in the board's backlog with the same title, description, priority, expiration type, asset, first reminder,
     * interval and people, expiring 2028-03-31, with OPS-41 as its previous ticket. Another type, a one-off expiry
     * or a ticket that already has a live successor opens nothing. People who lost Kazan access are left out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the ticket's board
     * @param ticketId       the ticket that reached DONE
     * @param actorId        the person who moved it, or the agent the move was made for
     */
    void completeExpirationTicket(UUID organizationId, UUID ticketId, UUID actorId);

    /**
     * Purpose:
     * Opens the next ticket of a recurring expiry after its expiration ticket reached DONE.
     *
     * Bigger picture:
     * The new ticket is a TODO EXPIRATION ticket in the backlog of the same board, with the next key of the board
     * and the previous ticket's creator. {@link #completeExpirationTicket} checks that none follows the ticket yet;
     * the partial unique index tickets_expiration_previous_ticket_id_uk backs that check against a race.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the previous ticket's board
     * @param previousTicket the expiration ticket that reached DONE
     * @param expiresAt      the next expiry
     * @return the new expiration ticket
     */
    Ticket openNextExpirationTicket(UUID organizationId, Ticket previousTicket, Instant expiresAt);
}
