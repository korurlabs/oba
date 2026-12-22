package com.korur.oba.apps.kazan.ticket.service;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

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
}
