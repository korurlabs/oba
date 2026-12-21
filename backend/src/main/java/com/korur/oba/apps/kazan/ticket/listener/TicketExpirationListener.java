package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.service.TicketExpirationService;

/**
 * Purpose:
 * Completes an expiration ticket when it reaches DONE, so a recurring expiry opens its next ticket.
 *
 * Bigger picture:
 * Runs synchronously in the transaction of the move to DONE and does not catch, as {@link TicketDrillListener}
 * does, so a failure rolls the move back and reaches the caller. Any other ticket reaching DONE fires the same
 * event, and the expiration service returns at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class TicketExpirationListener {

    private final TicketExpirationService ticketExpirationService;

    /**
     * Purpose:
     * Hands the ticket that reached DONE to the expiration completion.
     *
     * Bigger picture:
     * It runs before the commit of the move, so a failed completion rolls the move back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param event the move to DONE
     */
    @EventListener
    public void onTicketMovedToDone(TicketMovedToDoneEvent event) {
        // A recurring expiration ticket opens its next ticket; any other ticket is left alone.
        ticketExpirationService.completeExpirationTicket(event.organizationId(), event.ticketId(), event.actorId());
    }
}
