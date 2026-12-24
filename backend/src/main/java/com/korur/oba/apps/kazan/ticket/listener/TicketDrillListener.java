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
 * An event is a small record that says "this just happened", with no knowledge of who cares about it.
 * {@link com.korur.oba.apps.kazan.ticket.service.impl.TicketServiceImpl} publishes
 * {@link TicketMovedToDoneEvent}(organizationId, ticketId, actorId) through Spring's
 * {@link org.springframework.context.ApplicationEventPublisher} from every path to DONE, a person's update
 * ({@code updateTicket}), the agent flow's move ({@code moveForAgentRun}) and oba's own close of a resolved
 * incident ({@code closeResolvedIncident}, with no actorId), inside the move's transaction.
 *
 * A listener is a Spring bean with an {@link EventListener} method that takes that event type. Spring calls it
 * on every publish; the ticket service never calls it directly and does not know it exists. It runs
 * synchronously in the same transaction and does not catch, so a failure here rolls the move back and reaches
 * the caller.
 *
 * Example: KZN-311 "Quarterly backup restore drill" (DRILL, PROCEDURE_TEST of runbook KRBK-03, interval 3 months) is dragged to
 * DONE by the reviewer on 9 December. {@code updateTicket} saves DONE and publishes the event, and this listener
 * hands it to {@link TicketDrillService#completeDrillTicket}. That opens KZN-342 in the backlog, with the same
 * title, runbook, control and people, due 9 March, previousTicketId KZN-311, and the agent assigned but
 * held until someone presses Start. A FEATURE ticket reaching DONE fires the same event, and the drill service
 * returns at once.
 *
 * Completing a drill records no evidence: a person who ran the drill records evidence of type DRILL that cites
 * the ticket.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-24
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
        // A recurring drill ticket that reached DONE opens its next drill ticket; any other ticket is left alone.
        ticketDrillService.completeDrillTicket(event.organizationId(), event.ticketId(), event.actorId());
    }
}
