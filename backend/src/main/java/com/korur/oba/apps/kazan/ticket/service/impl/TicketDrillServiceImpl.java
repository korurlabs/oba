package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backlog.entity.Backlog;
import com.korur.oba.apps.kazan.backlog.validator.BacklogValidator;
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.service.BoardQueryService;
import com.korur.oba.apps.kazan.board.validator.BoardValidator;
import com.korur.oba.apps.kazan.ticket.constant.service.TicketDrillServiceLogConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketCreationHelper;
import com.korur.oba.apps.kazan.ticket.service.TicketDrillService;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;

/**
 * Purpose:
 * Implements {@link TicketDrillService}: the completion of a drill ticket that reached DONE and the opening of
 * the next ticket of a recurring drill.
 *
 * Bigger picture:
 * Runs inside the transaction of the move to DONE. It reads the ticket through the ticket query service and
 * stores the next drill ticket through {@link TicketCreationHelper}, the same key and backlog steps the ticket
 * service uses, so it never calls back into the ticket service. It records no compliance evidence: a person
 * proves a drill with evidence of type DRILL that cites the ticket. The completion day is today in UTC, from the
 * application clock, so the due date is a calendar day that reads the same for every viewer.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-09
 */
@Service
@RequiredArgsConstructor
public class TicketDrillServiceImpl implements TicketDrillService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketDrillServiceImpl.class);

    // Reads the finished ticket and whether a next drill ticket already follows it.
    private final TicketQueryService ticketQueryService;

    // Checks that the finished ticket's board still belongs to the organization.
    private final BoardValidator boardValidator;

    // Finds the backlog the next drill ticket lands in.
    private final BacklogValidator backlogValidator;

    // Locks the board so ticket creation on it is serialized.
    private final BoardQueryService boardQueryService;

    // Tells which people on the finished ticket may still open Kazan.
    private final AppAccessQueryService appAccessQueryService;

    // Claims the board's next key and stores the next drill ticket in the backlog.
    private final TicketCreationHelper ticketCreationHelper;

    // Gives the completion day, replaceable in tests.
    private final Clock clock;

    // Records each completion for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Completes a ticket that reached DONE; a recurring drill ticket opens its next drill ticket.
     *
     * Bigger picture:
     * For example, KZN-311 "Quarterly backup restore drill" (DRILL, runbook KRBK-03, every 3 months) reaches
     * DONE on 9 December. This opens KZN-342 in the backlog with the same title, runbook, control and people,
     * due 9 March, with KZN-311 as its previous ticket, and the agent assigned but held until someone
     * presses Start. A FEATURE ticket that reaches DONE has no drill, and this returns without a change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-09
     * @param organizationId the organization of the ticket's board
     * @param ticketId the ticket that reached DONE
     * @param actorId the person who moved it, or the agent the move was made for
     */
    @Override
    @Transactional
    public void completeDrillTicket(UUID organizationId, UUID ticketId, UUID actorId) {
        // Record which ticket reached DONE and who moved it.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketDrillServiceLogConstant.DRILL_TICKET_COMPLETING,
                ticketId, organizationId, actorId);
        // The ticket that reached DONE, with its drill details and people.
        Ticket ticket = ticketQueryService.getEntityById(ticketId);
        // The drill is finished today, counted as a calendar day in UTC.
        LocalDate completionDay = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        // A recurring drill is due again the interval after today; a one-off drill, or another ticket, never.
        LocalDate nextDueDay = selectNextDueDay(ticket.getDrill(), completionDay);
        // A recurring drill opens one next ticket, unless a live one already follows this ticket.
        boolean nextTicketIsDue = isNextTicketDue(ticket, nextDueDay);
        // Open the next drill ticket, due at the start of the next due day in UTC.
        openNextTicketWhenDue(nextTicketIsDue, organizationId, ticketId, nextDueDay);
        // Record what the completion did, to explain a recurring drill that lacks its next ticket.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketDrillServiceLogConstant.DRILL_TICKET_COMPLETED,
                ticketId, organizationId, ticket.getDrill() != null, nextTicketIsDue, nextDueDay);
    }

    @Override
    @Transactional
    public Ticket openNextDrillTicket(UUID organizationId, UUID previousTicketId, Instant dueDate) {
        // Record which finished drill ticket asks for its successor and when that one is due.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketDrillServiceLogConstant.NEXT_DRILL_TICKET_OPENING,
                organizationId, previousTicketId, dueDate);
        // The finished drill ticket is the model of the next one.
        Ticket previousTicket = ticketQueryService.getEntityById(previousTicketId);
        UUID boardId = previousTicket.getBoard().getId();
        // The next drill lands on the same board, which must still be a board of this organization with a backlog.
        boardValidator.ensureBoardInOrganization(organizationId, boardId);
        Backlog backlog = backlogValidator.ensureBacklogExistsByBoardId(boardId);
        // Serializes ticket creation on the board, as an incident report does, before the key is taken.
        Board board = boardQueryService.lockForUpdate(boardId);
        // The next ticket takes the next key of the board.
        String ticketKey = ticketCreationHelper.claimNextTicketKey(board);
        // Only the assignees and reviewers who may still open Kazan in the organization move on to the next drill.
        List<UUID> peopleOnThePreviousTicket = findPeopleOnTicket(previousTicket);
        Set<UUID> peopleWithKazanAccess = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                peopleOnThePreviousTicket);
        List<UUID> peopleLeftOut = selectPeopleLeftOut(peopleOnThePreviousTicket, peopleWithKazanAccess);
        // Store the next drill ticket as a TODO backlog ticket with the previous one's text, people and links. Its
        // assignees are announced to nobody, so an agent among them waits for a person to press Start in Skills.
        Ticket nextTicket = ticketCreationHelper.saveTodoBacklogTicket(board, backlog, previousTicket.getTitle(),
                previousTicket.getDescription(), ticketKey, TicketType.DRILL, previousTicket.getPriority(),
                created -> fillNextDrillTicket(created, previousTicket, dueDate, peopleWithKazanAccess));
        // Record the new ticket, what it took over, and who was left out for lack of Kazan access.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketDrillServiceLogConstant.NEXT_DRILL_TICKET_OPENED,
                nextTicket.getKey(), boardId, previousTicketId, nextTicket.getAssignees().size(),
                nextTicket.getReviewers().size(), nextTicket.getControlId(), peopleLeftOut);
        return nextTicket;
    }

    /**
     * The day the next drill of a recurring series is due: the completion day plus the interval; null for a
     * one-off drill and for a ticket that is no drill.
     */
    private static LocalDate selectNextDueDay(TicketDrill drill, LocalDate completionDay) {
        // Only a drill with an interval recurs.
        if (drill == null || drill.getIntervalMonths() == null) {
            return null;
        }
        return completionDay.plusMonths(drill.getIntervalMonths());
    }

    /**
     * Whether the finished ticket opens a next drill ticket: its drill recurs and no live ticket follows it yet.
     */
    private boolean isNextTicketDue(Ticket ticket, LocalDate nextDueDay) {
        // A one-off drill, or another ticket, has no next due day and opens nothing; the lookup is skipped.
        if (nextDueDay == null) {
            return false;
        }
        // One live successor per ticket, so a second DONE of the same ticket opens none.
        return !ticketQueryService.hasLiveDrillSuccessor(ticket.getId());
    }

    /**
     * Opens the next drill ticket, due at the start of the next due day in UTC, when it is due.
     */
    private void openNextTicketWhenDue(boolean nextTicketIsDue, UUID organizationId, UUID ticketId,
                                       LocalDate nextDueDay) {
        // A ticket that opens nothing is left alone.
        if (!nextTicketIsDue) {
            return;
        }
        openNextDrillTicket(organizationId, ticketId, nextDueDay.atStartOfDay(ZoneOffset.UTC).toInstant());
    }

    /**
     * The users on a ticket as assignee or reviewer, each once, assignees first.
     */
    private static List<UUID> findPeopleOnTicket(Ticket ticket) {
        List<UUID> people = new ArrayList<>();
        // Every live assignee counts once.
        for (TicketAssignee assignee : ticket.getAssignees()) {
            if (!people.contains(assignee.getUser().getId())) {
                people.add(assignee.getUser().getId());
            }
        }
        // Every live reviewer counts once, also when the same user is an assignee.
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            if (!people.contains(reviewer.getUser().getId())) {
                people.add(reviewer.getUser().getId());
            }
        }
        return people;
    }

    /**
     * The users who do not move on to the next drill ticket, because they are no longer active members with
     * Kazan access in the organization.
     */
    private static List<UUID> selectPeopleLeftOut(List<UUID> peopleOnThePreviousTicket,
                                                  Set<UUID> peopleWithKazanAccess) {
        List<UUID> peopleLeftOut = new ArrayList<>();
        // A user without Kazan access can no longer work or review the drill.
        for (UUID userId : peopleOnThePreviousTicket) {
            if (!peopleWithKazanAccess.contains(userId)) {
                peopleLeftOut.add(userId);
            }
        }
        return peopleLeftOut;
    }

    /**
     * Gives the next drill ticket, before its first save, what it takes over from the finished one: the
     * creator, the due date, the control it exercises, the drill details with its runbook or playbook and the
     * previous ticket, and the assignees and reviewers who may still open Kazan.
     *
     * A chaos experiment takes over its five experiment fields but never the fault and target an agent picked
     * for the finished one: those live only in that run's plan, so each drill of the series picks again within
     * the same scope. The outcome stays behind as well: it judges the finished drill, not the next one.
     */
    private static void fillNextDrillTicket(Ticket nextTicket, Ticket previousTicket, Instant dueDate,
                                            Set<UUID> peopleWithKazanAccess) {
        // The person (or system actor) who set up the drill stays its creator across the series.
        nextTicket.setCreatedBy(previousTicket.getCreatedBy());
        nextTicket.setCreatedBySystemActor(previousTicket.getCreatedBySystemActor());
        nextTicket.setDueDate(dueDate);
        // The next drill exercises the same control; its risks follow from that control. A control deleted since
        // was cleared by the database, so the id is either live or null.
        nextTicket.setControlId(previousTicket.getControlId());
        // The next ticket repeats the drill of the finished one and names it, so the chain is the drill's history.
        TicketDrill previousDrill = previousTicket.getDrill();
        nextTicket.setDrill(TicketDrill.builder()
                .type(previousDrill.getType())
                .runbookId(previousDrill.getRunbookId())
                .playbookId(previousDrill.getPlaybookId())
                .intervalMonths(previousDrill.getIntervalMonths())
                .hypothesis(previousDrill.getHypothesis())
                .scope(previousDrill.getScope())
                .allowedFaults(previousDrill.getAllowedFaults())
                .abortConditions(previousDrill.getAbortConditions())
                .rollback(previousDrill.getRollback())
                .scenario(previousDrill.getScenario())
                .successCriteria(previousDrill.getSuccessCriteria())
                .previousTicketId(previousTicket.getId())
                .build());
        // Keep every assignee, agents included, who may still open Kazan.
        for (TicketAssignee assignee : previousTicket.getAssignees()) {
            if (peopleWithKazanAccess.contains(assignee.getUser().getId())) {
                nextTicket.getAssignees().add(TicketAssignee.builder()
                        .ticket(nextTicket)
                        .user(assignee.getUser())
                        .build());
            }
        }
        // Keep every reviewer who may still open Kazan.
        for (TicketReviewer reviewer : previousTicket.getReviewers()) {
            if (peopleWithKazanAccess.contains(reviewer.getUser().getId())) {
                nextTicket.getReviewers().add(TicketReviewer.builder()
                        .ticket(nextTicket)
                        .user(reviewer.getUser())
                        .build());
            }
        }
    }
}
