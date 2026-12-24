package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;

/**
 * Purpose:
 * Reads the neighbours of a ticket in a recurring series: the ticket it follows and the ticket that follows it.
 *
 * Bigger picture:
 * A recurring drill or a renewing expiration opens its next ticket when one is done, and the detail of each
 * ticket links to the one before and the one after. The ticket mapper names those neighbours but may not read the ticket table itself, and the
 * ticket query service depends on the mapper, so this small reader of the ticket's own domain does the reads.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class TicketSeriesReader {

    private final TicketRepository ticketRepository;

    /**
     * Purpose:
     * Finds the ticket a recurring ticket follows.
     *
     * Bigger picture:
     * A finished drill may outlive the ticket before it, so a previous ticket deleted since is null and the detail
     * names it by its id alone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param previousTicketId the ticket the recurring ticket follows, or null for the first of its series
     * @return the previous ticket, or null when there is none or it was deleted
     */
    public Ticket findPreviousTicket(UUID previousTicketId) {
        // The first ticket of a series follows none.
        if (previousTicketId == null) {
            return null;
        }
        return ticketRepository.findById(previousTicketId).orElse(null);
    }

    /**
     * Purpose:
     * Finds the drill ticket opened after this one.
     *
     * Bigger picture:
     * The next drill ticket of a series is opened when this one is done, so an open drill has none yet.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param ticketId the drill ticket
     * @return the next drill ticket, or null when none was opened
     */
    public Ticket findNextDrillTicket(UUID ticketId) {
        return ticketRepository.findFirstByDrill_PreviousTicketId(ticketId).orElse(null);
    }

    /**
     * Purpose:
     * Finds the expiration ticket opened after this one.
     *
     * Bigger picture:
     * A renewing expiration opens its next ticket when this one is done, so an open or one-off expiration has none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param ticketId the expiration ticket
     * @return the next expiration ticket, or null when none was opened
     */
    public Ticket findNextExpirationTicket(UUID ticketId) {
        return ticketRepository.findFirstByExpiration_PreviousTicketId(ticketId).orElse(null);
    }
}
