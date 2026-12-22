package com.korur.oba.apps.kazan.ticket.service;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRemindersResponse;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Reads the expiry reminders of an expiration ticket: those already sent and those still to come.
 *
 * Bigger picture:
 * The reminders themselves are sent by {@link TicketExpirationService}; this service only reads them and writes
 * nothing, so a reader of the ticket sees who was told of the expiry and who is told next.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public interface TicketExpirationQueryService {

    /**
     * Purpose:
     * Reads who was reminded of an expiration ticket's expiry and who is reminded next.
     *
     * Bigger picture:
     * For example, a ticket "Renew the wildcard certificate" (first reminder 90 days) expires in 20 days and its
     * 30-day step went to its assignee: sent lists that reminder, and planned lists the 7, 1 and 0-day steps with
     * the assignee, while the 90-day step, skipped by the job, is not planned. A reviewer added after the 30-day
     * step was sent is planned for that step at the next run. Planned is worked out on every read from the
     * ticket's people and expiry and never stored; a DONE ticket has none. Recipients are named without their email
     * address, since a guest of the board reads this too.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param user          the caller, who must at least view the board
     * @param organizationId the organization of the board
     * @param boardId        the board of the ticket
     * @param ticketId       the expiration ticket
     * @return the sent reminders, newest first, and the planned steps, soonest first
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException 404 KAZ_NOT_001, KAZ_NOT_002 or
     *                                                                          KAZ_NOT_004, as the ticket detail
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException 422 KAZ_VAL_119 for another type
     */
    TicketExpirationRemindersResponse getReminders(User user, UUID organizationId, UUID boardId, UUID ticketId);
}
