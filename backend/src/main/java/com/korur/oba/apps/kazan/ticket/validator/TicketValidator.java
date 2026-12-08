package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.sprint.constant.SprintConstant;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.TicketRelocationAction;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for ticket lookups.
 */
@Component
@RequiredArgsConstructor
public class TicketValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketValidator.class);

    private final TicketRepository ticketRepository;
    private final LoggingService loggingService;

    /**
     * Ensures the ticket has a valid placement. Ticket can only be in one placement
     * at a time (backlog or sprint).
     */
    public void ensureTicketHasCorrectPlacement(UUID sprintId, UUID backlogId) {
        boolean hasNoPlacement = sprintId == null && backlogId == null;
        boolean hasBothPlacements = sprintId != null && backlogId != null;
        if (hasNoPlacement || hasBothPlacements) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_TICKET_PLACEMENT,
                    Map.of(
                            TicketConstant.FIELD_SPRINT_ID,
                            sprintId == null ? "null" : sprintId.toString(),
                            TicketConstant.FIELD_BACKLOG_ID,
                            backlogId == null ? "null" : backlogId.toString()));
        }

    }

    /**
     * Ensures the ticket exists and returns it.
     */
    public Ticket ensureTicketExists(UUID boardId, UUID ticketId) {
        // Fetch the ticket or raise a domain-specific not-found error.
        return ticketRepository.findByBoardIdAndId(boardId, ticketId)
                .orElseThrow(() -> {
                    // Log for observability before throwing the exception.
                    loggingService.error(
                            LOG_PREFIX,
                            LogLayer.VALIDATOR,
                            TicketExceptionLogConstant.TICKET_NOT_FOUND,
                            ticketId);
                    // Propagate a NotFoundException with field context.
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_TICKET_FOUND,
                            Map.of(TicketConstant.FIELD_TICKET_ID, ticketId));
                });
    }

    /**
     * Ensures the ticket order is correct.
     */
    public void ensureTicketOrderIsCorrect(int oldOrder, int newOrder) {
        if (oldOrder == newOrder) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_TICKET_ORDER,
                    Map.of(
                            TicketConstant.FIELD_OLD_ORDER,
                            oldOrder,
                            TicketConstant.FIELD_NEW_ORDER,
                            newOrder));
        }
    }

    /**
     * Ensures a ticket relocation action is provided when tickets exist.
     *
     * @param action    the ticket relocation action (may be null)
     * @param contextId the context identifier (sprint or board) for error reporting
     * @throws ValidationException if the action is null
     */
    public void ensureTicketActionProvided(TicketRelocationAction action, UUID contextId) {
        if (action == null) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_SPRINT_TICKET_ACTION_REQUIRED,
                    Map.of(SprintConstant.FIELD_SPRINT_ID, contextId));
        }
    }

    /**
     * Ensures a target sprint ID is provided when action is MOVE_TO_SPRINT.
     *
     * @param targetSprintId the target sprint identifier (may be null)
     * @param contextId      the context identifier for error reporting
     * @throws ValidationException if the target sprint ID is null
     */
    public void ensureTargetSprintProvided(UUID targetSprintId, UUID contextId) {
        if (targetSprintId == null) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_SPRINT_TARGET_SPRINT_REQUIRED,
                    Map.of(SprintConstant.FIELD_SPRINT_ID, contextId));
        }
    }

    /**
     * Ensures the bulk move action is valid (DELETE is not allowed).
     *
     * @param action the ticket relocation action
     * @throws ValidationException if the action is DELETE
     */
    public void ensureBulkMoveActionValid(TicketRelocationAction action) {
        if (action == TicketRelocationAction.DELETE) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_BULK_MOVE_DELETE_NOT_ALLOWED,
                    Map.of());
        }
    }

    /**
     * Ensures all requested tickets were found by comparing counts.
     *
     * @param tickets      the tickets found
     * @param requestedIds the requested ticket IDs
     * @throws ValidationException if some tickets were not found
     */
    public void ensureAllTicketsFound(List<Ticket> tickets, List<UUID> requestedIds) {
        if (tickets.size() != requestedIds.size()) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_BULK_MOVE_TICKETS_NOT_FOUND,
                    Map.of(TicketConstant.FIELD_REQUESTED_COUNT, requestedIds.size(),
                            TicketConstant.FIELD_FOUND_COUNT, tickets.size()));
        }
    }

    /**
     * Ensures the ticket is soft-deleted (for restore operations).
     *
     * @param ticket the ticket to validate
     * @throws ValidationException if the ticket is not deleted
     */
    public void ensureTicketIsDeleted(Ticket ticket) {
        if (!ticket.isDeleted()) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_TICKET_NOT_DELETED,
                    Map.of(TicketConstant.FIELD_TICKET_ID, ticket.getId()));
        }
    }

    /**
     * Refuses an explicit status other than TODO on a top-level backlog ticket.
     *
     * The backlog is the list of top-level work that is not planned yet, so its tickets can only
     * be TODO. A placement move into the backlog resets the status silently through
     * {@link com.korur.oba.apps.kazan.ticket.helper.TicketStatusNormalizer}; a write that sets the
     * status itself is refused instead, so the caller learns that the change did not stick.
     * Sub-tickets are exempt, because their status is the completion checkbox of their parent, and so
     * are DRILL tickets, which live in the backlog while their status follows the drill's agent run.
     *
     * @param ticket the ticket with its placement and its requested status applied
     * @throws ValidationException if the ticket has no sprint and no parent, is no DRILL ticket and is
     *                             not TODO
     */
    public void ensureBacklogTicketStatusAllowed(Ticket ticket) {
        boolean isTopLevelBacklogTicket = ticket.getSprint() == null && ticket.getParentTicket() == null;
        boolean isDrillTicket = ticket.getType() == TicketType.DRILL;
        if (isTopLevelBacklogTicket && !isDrillTicket && ticket.getStatus() != TicketStatus.TODO) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_TICKET_BACKLOG_STATUS,
                    Map.of(TicketConstant.FIELD_TICKET_KEY, String.valueOf(ticket.getKey()),
                            TicketConstant.FIELD_STATUS, String.valueOf(ticket.getStatus())));
        }
    }

    /**
     * Refuses a ticket write that sets the DRILL type or changes the type of a DRILL ticket.
     *
     * A DRILL ticket runs a compliance drill: only the drill's Start creates one, with its drill
     * linked, and its status follows the drill's agent run. A person's create or edit can therefore
     * neither make a ticket a drill ticket nor turn a drill ticket into another type. Sending a DRILL
     * ticket's own type back unchanged is no change and passes, so a full edit form still saves.
     *
     * @param requestedType the type the write sends, or null when it keeps the type
     * @param currentType   the stored type, or null on create
     * @throws ValidationException if the write sets DRILL, or another type on a DRILL ticket
     */
    public void ensureDrillTypeNotChanged(TicketType requestedType, TicketType currentType) {
        if (requestedType == null || requestedType == currentType) {
            return;
        }
        if (requestedType == TicketType.DRILL || currentType == TicketType.DRILL) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_TICKET_DRILL_TYPE_NOT_SETTABLE,
                    Map.of(TicketConstant.FIELD_TYPE, requestedType.name()));
        }
    }

    /**
     * Refuses to open a ticket for a drill that still has an open one.
     *
     * A drill runs one ticket at a time, so its run history stays one ticket per run and two agent
     * runs never execute the same drill at once. A DONE ticket and a deleted one no longer count.
     *
     * @param drillId the drill about to get a ticket
     * @throws ConflictException naming the open ticket's key when the drill has an open ticket
     */
    public void ensureDrillHasNoOpenTicket(UUID drillId) {
        Optional<Ticket> openTicket = ticketRepository.findFirstByDrillIdAndStatusNot(drillId, TicketStatus.DONE);
        if (openTicket.isPresent()) {
            throw new ConflictException(
                    ExceptionDomainKazanError.STA_DRILL_HAS_OPEN_TICKET,
                    Map.of(TicketConstant.FIELD_OPEN_TICKET_KEY, openTicket.get().getKey()));
        }
    }

    /**
     * Refuses to close an incident whose root cause analysis or lessons learned is missing.
     *
     * Every incident closed must document its cause, so the move to DONE needs both texts. An
     * incident that was already DONE stays editable without them, so incidents closed before the
     * rule existed are not locked. The caller applies this to incidents only.
     *
     * @param ticket         the incident with the update applied
     * @param previousStatus the stored status before the write, or null on create
     * @throws ValidationException if the incident moves to DONE with a blank RCA or lessons learned
     */
    public void ensureIncidentCanBeClosed(Ticket ticket, TicketStatus previousStatus) {
        if (ticket.getStatus() != TicketStatus.DONE || previousStatus == TicketStatus.DONE) {
            return;
        }

        List<String> missingFields = new ArrayList<>();
        if (isBlank(ticket.getRca())) {
            missingFields.add(TicketConstant.FIELD_RCA);
        }
        if (isBlank(ticket.getLessonsLearned())) {
            missingFields.add(TicketConstant.FIELD_LESSONS_LEARNED);
        }

        if (!missingFields.isEmpty()) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_INCIDENT_CLOSE_REQUIRES_RCA,
                    Map.of(TicketConstant.FIELD_TICKET_KEY, String.valueOf(ticket.getKey()),
                            TicketConstant.FIELD_MISSING_FIELDS, missingFields));
        }
    }

    /**
     * Whether an incident documents its cause: both its root cause analysis and its lessons learned hold
     * text. {@link #ensureIncidentCanBeClosed} refuses a person's close without them; the move a merged agent
     * pull request asks for must not throw, so it asks this instead and leaves the incident open, which is
     * logged for a person.
     *
     * @param ticket      the incident
     * @param agentUserId the agent whose run asks to close the incident, named in the log
     * @return true when neither text is blank; false otherwise, which is logged
     */
    public boolean isIncidentReviewWritten(Ticket ticket, UUID agentUserId) {
        // The review is written only when both its root cause analysis and its lessons learned hold text.
        if (!isBlank(ticket.getRca()) && !isBlank(ticket.getLessonsLearned())) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                TicketExceptionLogConstant.TICKET_NOT_DONE_INCIDENT_REVIEW_MISSING, ticket.getId(), agentUserId);
        return false;
    }

    /**
     * Whether the board of a backlog ticket an agent's run finishes runs an ACTIVE sprint to count it done in. A
     * backlog ticket may only be TODO, so without such a sprint it stays in the backlog. Not refused with an
     * exception, for the same reason as {@link #isIncidentReviewWritten}; it is logged for a person to close the
     * ticket instead.
     *
     * @param startedFirst the board's ACTIVE sprint that started first; null when it runs none
     * @param ticket       the backlog ticket, named in the log
     * @param agentUserId  the agent whose run finished the ticket, named in the log
     * @return true when the board runs an ACTIVE sprint; false otherwise, which is logged
     */
    public boolean isBoardRunningAnActiveSprint(Sprint startedFirst, Ticket ticket, UUID agentUserId) {
        // An ACTIVE sprint is there to count the finished ticket in.
        if (startedFirst != null) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_NOT_DONE_NO_ACTIVE_SPRINT,
                ticket.getId(), ticket.getBoard().getId(), agentUserId);
        return false;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
