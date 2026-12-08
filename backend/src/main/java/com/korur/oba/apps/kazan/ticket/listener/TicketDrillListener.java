package com.korur.oba.apps.kazan.ticket.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.ticket.event.TicketMovedToDoneEvent;
import com.korur.oba.apps.kazan.ticket.service.TicketDrillService;

/**
 * Purpose:
 * Completes a drill ticket when it reaches DONE.
 *
 * Bigger picture:
 * The ticket service publishes {@link TicketMovedToDoneEvent} inside the transaction of every move to DONE, a
 * person's update and an agent's move after its merged work alike. This listener runs synchronously in that
 * transaction and does not catch: a failed completion rolls the move back and reaches the caller, so a DONE drill
 * never lacks its evidence or its next ticket. {@link TicketDrillService#completeDrillTicket} leaves other tickets
 * alone.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Component
@RequiredArgsConstructor
public class TicketDrillListener {

    private final TicketDrillService ticketDrillService;

    /**
     * Purpose:
     * Hands the ticket that reached DONE to the drill completion.
     *
     * Bigger picture:
     * Runs before the commit of the move, so the completion's writes commit or roll back with it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param event the move to DONE, before its commit
     */
    @EventListener
    public void onTicketMovedToDone(TicketMovedToDoneEvent event) {
        // A drill ticket that reached DONE records its evidence and opens its next drill.
        ticketDrillService.completeDrillTicket(event.organizationId(), event.ticketId(), event.actorId());
    }
}
