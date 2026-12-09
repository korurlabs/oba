package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.function.Consumer;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.repository.BoardRepository;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.MissionRank;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;

/**
 * Purpose:
 * Holds the steps of ticket creation that more than one ticket service takes: claiming the board's next ticket
 * key and saving a TODO ticket straight into a backlog.
 *
 * Bigger picture:
 * The ticket service creates backlog tickets for AI suggestions and monitoring incidents, and the drill service
 * opens the next ticket of a recurring drill. They share these steps here instead of copying them, so every
 * such ticket gets its key and its defaults the same way.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@Component
@RequiredArgsConstructor
public class TicketCreationHelper {

    private final BoardRepository boardRepository;
    private final TicketRepository ticketRepository;
    private final TicketStatusNormalizer ticketStatusNormalizer;
    private final TicketTypeNormalizer ticketTypeNormalizer;

    /**
     * Purpose:
     * Claims the next ticket key of a board, such as OPS-12.
     *
     * Bigger picture:
     * The board's counter is raised atomically in the database, so two tickets never share a key. The caller
     * locks the board first when it must serialize ticket creation on it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param board the board the ticket lands on
     * @return the board prefix and the claimed number, joined by a hyphen
     */
    public String claimNextTicketKey(Board board) {
        long nextNumber = boardRepository.incrementAndGetTicketCounter(board.getId());
        return board.getPrefix() + "-" + nextNumber;
    }

    /**
     * Purpose:
     * Builds and saves a TODO ticket in a backlog with only the fields every direct creation shares.
     *
     * Bigger picture:
     * The creator differs per caller (a user or a system actor, never both), so each caller sets it, and any
     * field of its own, through creatorSetter before the save. The backlog status and the deprecated TASK type
     * are normalized as on every other ticket write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param board         the board of the ticket
     * @param backlog       the backlog of that board
     * @param title         the title
     * @param description   the description, stored as given
     * @param key           the ticket key, from {@link #claimNextTicketKey}
     * @param type          the ticket type
     * @param priority      the priority
     * @param creatorSetter sets the creator and the caller's own fields before the save
     * @return the saved ticket
     */
    public Ticket saveTodoBacklogTicket(
            Board board,
            Backlog backlog,
            String title,
            String description,
            String key,
            TicketType type,
            TicketPriority priority,
            Consumer<Ticket> creatorSetter) {

        // Build the ticket entity with minimal fields.
        Ticket ticket = Ticket.builder()
                .title(title)
                .description(description)
                .key(key)
                .type(type)
                .priority(priority)
                .status(TicketStatus.TODO)
                // These tickets have no estimate from a person (AI suggestions, monitoring
                // incidents, drills), and M is the size most tickets have.
                .missionRank(MissionRank.M)
                .board(board)
                .backlog(backlog)
                .ticketLabels(new ArrayList<>())
                .build();
        creatorSetter.accept(ticket);

        // Backlog tickets may only be TODO.
        ticketStatusNormalizer.normalizeBacklogStatus(ticket);

        // TASK is a deprecated alias that is stored as FEATURE.
        ticketTypeNormalizer.normalizeType(ticket);

        return ticketRepository.save(ticket);
    }
}
