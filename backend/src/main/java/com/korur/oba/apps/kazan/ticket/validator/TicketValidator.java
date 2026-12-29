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
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.TicketRelocationAction;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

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
     * Purpose:
     * Refuses a full update based on another version of the ticket than the stored one.
     *
     * Bigger picture:
     * A full update sends every field back, so a client that read the ticket before someone else saved it would
     * overwrite that change without knowing. The version the client read must still be the stored one; the
     * client then reloads and applies its change again. A status change, a move and a reorder carry no version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param ticket  the loaded ticket
     * @param version the version the client read
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_TICKET_VERSION_OUTDATED} if the version
     *         differs from the stored one
     */
    public void ensureVersion(Ticket ticket, long version) {
        // The client read the stored version, so its change may go through.
        if (version == ticket.getVersion()) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_VERSION_OUTDATED,
                ticket.getId(), version, ticket.getVersion());
        throw new ConflictException(ExceptionDomainKazanError.STA_TICKET_VERSION_OUTDATED);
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
     * Sub-tickets are exempt, because their status is the completion checkbox of their parent.
     *
     * @param ticket the ticket with its placement and its requested status applied
     * @throws ValidationException if the ticket has no sprint and no parent and is not TODO
     */
    public void ensureBacklogTicketStatusAllowed(Ticket ticket) {
        boolean isTopLevelBacklogTicket = ticket.getSprint() == null && ticket.getParentTicket() == null;
        if (isTopLevelBacklogTicket && ticket.getStatus() != TicketStatus.TODO) {
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_TICKET_BACKLOG_STATUS,
                    Map.of(TicketConstant.FIELD_TICKET_KEY, String.valueOf(ticket.getKey()),
                            TicketConstant.FIELD_STATUS, String.valueOf(ticket.getStatus())));
        }
    }

    /**
     * Purpose:
     * Refuses an update that turns a DRILL, INCIDENT or EXPIRATION ticket into another type, or another ticket into
     * one. An update without a type, with the stored type, or between two other types passes.
     *
     * Bigger picture:
     * A drill carries its drill details, an incident its response (playbook, P1 to P3 priority, alerts) and an
     * expiration the expiry its reminders run from, and each has its own create form. A type change would silently
     * drop that data, open such a ticket without it, or start or stop reminders, so a ticket of the wrong kind is
     * replaced by a new ticket of the right type instead. The deprecated TASK alias is none of these kinds, so it
     * passes like FEATURE.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-21
     * @param storedType    the ticket's type before the update
     * @param requestedType the type the update sends, or null for none
     * @throws ValidationException with {@link ExceptionDomainKazanError#VAL_TICKET_KIND_FIXED} if the type changes
     *         into or out of DRILL, INCIDENT or EXPIRATION
     */
    public void ensureTicketKindUnchanged(TicketType storedType, TicketType requestedType) {
        // A type that stays, or a change between two types that are neither a drill, an incident nor an
        // expiration, lets the update go ahead.
        if (!isKindChange(storedType, requestedType)) {
            return;
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_KIND_FIXED,
                storedType, requestedType);
        throw new ValidationException(ExceptionDomainKazanError.VAL_TICKET_KIND_FIXED);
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
        if (isBlank(readRca(ticket))) {
            missingFields.add(TicketConstant.FIELD_RCA);
        }
        if (isBlank(readLessonsLearned(ticket))) {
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
        if (!isBlank(readRca(ticket)) && !isBlank(readLessonsLearned(ticket))) {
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

    /**
     * Purpose:
     * Whether the board of a backlog incident oba found solved runs an ACTIVE sprint to close it in.
     *
     * Bigger picture:
     * A backlog ticket may only be TODO, so without such a sprint the incident stays open. A board without an ACTIVE
     * sprint is an expected outcome, not a failure, so it is logged at WARN for a person to close the incident, and
     * not thrown, which would count it and log it at ERROR as a failed close.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param startedFirst the board's ACTIVE sprint that started first; null when it runs none
     * @param ticket       the backlog incident, named in the log
     * @return true when the board runs an ACTIVE sprint; false otherwise, which is logged
     */
    public boolean isBoardRunningAnActiveSprintToCloseIn(Sprint startedFirst, Ticket ticket) {
        // An ACTIVE sprint is there to count the closed incident in.
        if (startedFirst != null) {
            return true;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                TicketExceptionLogConstant.RESOLVED_INCIDENT_NOT_DONE_NO_ACTIVE_SPRINT, ticket.getId(),
                ticket.getBoard().getId());
        return false;
    }

    /**
     * Purpose:
     * Ensures a ticket read for an agent is there, and returns it.
     *
     * Bigger picture:
     * A deleted ticket and a ticket of another organization are both read as missing, so the caller cannot tell
     * them from an unknown id.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param ticket   the live ticket of the organization, empty when there is none
     * @param ticketId the ticket that was asked for, named in the log
     * @return the ticket
     * @throws NotFoundException with {@link ExceptionDomainKazanError#NOT_TICKET_FOUND} if there is none
     */
    public Ticket ensureLiveTicketFound(Optional<Ticket> ticket, UUID ticketId) {
        // The organization has the ticket and it is not deleted.
        if (ticket.isPresent()) {
            return ticket.get();
        }
        loggingService.info(LOG_PREFIX, LogLayer.VALIDATOR, TicketExceptionLogConstant.TICKET_NOT_FOUND, ticketId);
        throw new NotFoundException(ExceptionDomainKazanError.NOT_TICKET_FOUND);
    }

    /**
     * Purpose:
     * Ensures an agent made the ticket itself and nobody is or was assigned to it.
     *
     * Bigger picture:
     * An agent may be put to work without a person only on its own free ticket. A next drill or expiration ticket
     * carries the creator of the one before it, so its creator does not prove that the agent made it, and it is
     * refused too. The caller has checked all of this before, so a refusal is a server failure and not a mistake of
     * a client.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param ticket      the locked ticket
     * @param agentUserId the agent to put on the ticket
     * @param assigned    whether the ticket has or ever had an assignee, read while the ticket is locked
     * @throws InternalServerErrorException with {@link ExceptionInternalError#UNEXPECTED} if the ticket is not the
     *         agent's own, follows an earlier ticket or is or was assigned
     */
    public void ensureUnassignedTicketOfAgent(Ticket ticket, UUID agentUserId, boolean assigned) {
        // A ticket a system actor made has no creator, so it is no agent's own.
        boolean madeByTheAgent = ticket.getCreatedBy() != null && ticket.getCreatedBy().getId().equals(agentUserId);
        // The agent's own first ticket, which nobody is or was on, may be given to the agent.
        if (madeByTheAgent && !assigned && !isFollowingAnEarlierTicket(ticket)) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                TicketExceptionLogConstant.TICKET_NOT_FREE_TICKET_OF_AGENT, ticket.getId(), agentUserId);
        throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
    }

    /**
     * Purpose:
     * Ensures the user to put on a ticket is an agent of the organization, and returns the agent.
     *
     * Bigger picture:
     * Only an agent is assigned without a person asking for it. The caller names an agent it runs itself, so a
     * person or another organization's agent here is a server failure and not a mistake of a client.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @param agent       the agent of the organization, empty when the id names none
     * @param ticketId    the ticket, named in the log
     * @param agentUserId the id that was asked for, named in the log
     * @return the agent
     * @throws InternalServerErrorException with {@link ExceptionInternalError#UNEXPECTED} if there is none
     */
    public User ensureAgentOfOrganization(Optional<User> agent, UUID ticketId, UUID agentUserId) {
        // The id names an agent of this organization.
        if (agent.isPresent()) {
            return agent.get();
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                TicketExceptionLogConstant.TICKET_ASSIGNEE_NO_AGENT_OF_ORGANIZATION, ticketId, agentUserId);
        throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
    }

    // Whether the ticket is the next one of a repeated drill or of a renewed expiration. Only a drill holds drill
    // details and only an expiration ticket holds expiration details, so either may be missing.
    private static boolean isFollowingAnEarlierTicket(Ticket ticket) {
        TicketDrill drill = ticket.getDrill();
        TicketExpiration expiration = ticket.getExpiration();
        boolean followsAnEarlierDrill = drill != null && drill.getPreviousTicketId() != null;
        boolean followsAnEarlierExpiration = expiration != null && expiration.getPreviousTicketId() != null;
        return followsAnEarlierDrill || followsAnEarlierExpiration;
    }

    /**
     * Whether the update sends a type other than the stored one, and either of the two is DRILL, INCIDENT or
     * EXPIRATION.
     */
    private static boolean isKindChange(TicketType storedType, TicketType requestedType) {
        if (requestedType == null || requestedType == storedType) {
            return false;
        }
        boolean storedIsFixedKind = storedType == TicketType.DRILL || storedType == TicketType.INCIDENT
                || storedType == TicketType.EXPIRATION;
        boolean requestedIsFixedKind = requestedType == TicketType.DRILL || requestedType == TicketType.INCIDENT
                || requestedType == TicketType.EXPIRATION;
        return storedIsFixedKind || requestedIsFixedKind;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * The incident's root cause analysis, or null when the ticket holds no incident details at all.
     */
    private static String readRca(Ticket ticket) {
        TicketIncident incident = ticket.getIncident();
        if (incident == null) {
            return null;
        }
        return incident.getRca();
    }

    /**
     * The incident's lessons learned, or null when the ticket holds no incident details at all.
     */
    private static String readLessonsLearned(Ticket ticket) {
        TicketIncident incident = ticket.getIncident();
        if (incident == null) {
            return null;
        }
        return incident.getLessonsLearned();
    }
}
