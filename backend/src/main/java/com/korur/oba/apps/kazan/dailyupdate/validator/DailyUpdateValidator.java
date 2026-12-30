package com.korur.oba.apps.kazan.dailyupdate.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.kazan.dailyupdate.constant.DailyUpdateConstant;
import com.korur.oba.apps.kazan.dailyupdate.constant.DailyUpdateExceptionLogConstant;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateTicketRequest;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdate;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdateTicket;
import com.korur.oba.apps.kazan.dailyupdate.exception.ExceptionDomainDailyUpdateError;
import com.korur.oba.apps.kazan.dailyupdate.repository.DailyUpdateRepository;
import com.korur.oba.apps.kazan.dailyupdate.specification.DailyUpdateSpecification;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.exception.ExceptionDomainAgentError;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

/**
 * Validator for daily update lookups, authorship, request limits, duplicate
 * tickets, ticket access, the feed's date window, the not-posted report's day,
 * and the agent and the channel of an agent's notice.
 *
 * The request DTOs carry the same limits as Bean Validation annotations; the
 * limit check here guards callers that build a request without passing it
 * through the controller, so a service never stores an oversized update.
 */
@Component
@RequiredArgsConstructor
public class DailyUpdateValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DailyUpdateValidator.class);

    private final DailyUpdateRepository dailyUpdateRepository;
    private final UserQueryService userQueryService;
    private final OrganizationAccessService organizationAccessService;
    private final LoggingService loggingService;

    /**
     * Ensures a live update exists and was written by one of the given users,
     * and returns it. An update the caller may not read is reported as not
     * found, so its existence is not revealed.
     *
     * @param visibleAuthorIds IDs of the users whose updates the caller may read
     * @param updateId         ID of the update
     * @return the update
     * @throws NotFoundException when the update is missing, deleted or not visible
     */
    public DailyUpdate ensureDailyUpdateVisible(Collection<UUID> visibleAuthorIds, UUID updateId) {
        return dailyUpdateRepository.findOne(DailyUpdateSpecification.visibleById(visibleAuthorIds, updateId))
                .orElseThrow(() -> {
                    loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                            DailyUpdateExceptionLogConstant.DAILY_UPDATE_NOT_FOUND, updateId);
                    return new NotFoundException(
                            ExceptionDomainKazanError.NOT_DAILY_UPDATE_FOUND,
                            Map.of(DailyUpdateConstant.FIELD_DAILY_UPDATE_ID, updateId));
                });
    }

    /**
     * Ensures the user wrote the update; only the author may edit or delete it.
     *
     * @param dailyUpdate the update
     * @param user        the current user
     * @throws ForbiddenException when the user is not the author
     */
    public void ensureAuthor(DailyUpdate dailyUpdate, User user) {
        if (!dailyUpdate.getAuthor().getId().equals(user.getId())) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.DAILY_UPDATE_NOT_AUTHOR, dailyUpdate.getId(), user.getId());
            throw new ForbiddenException(
                    ExceptionDomainKazanError.SEC_CANNOT_MODIFY_OTHERS_UPDATE,
                    Map.of(DailyUpdateConstant.FIELD_DAILY_UPDATE_ID, dailyUpdate.getId()));
        }
    }

    /**
     * Ensures the request stays within the update's limits: 1 to MAX_TICKETS
     * lines, each with a percentage from MIN_PERCENTAGE to MAX_PERCENTAGE and a
     * note of at most MAX_NOTE_LENGTH characters, and focus and questions of at
     * most MAX_TEXT_LENGTH characters each.
     *
     * @param lines     ticket lines of the request
     * @param focus     focus text, nullable
     * @param questions questions text, nullable
     * @throws ValidationException naming the first field that breaks a limit, with that field's limit
     */
    public void ensureWithinLimits(List<DailyUpdateTicketRequest> lines, String focus, String questions) {
        if (lines == null || lines.isEmpty() || lines.size() > DailyUpdateConstant.MAX_TICKETS) {
            throw limitExceeded(DailyUpdateConstant.FIELD_TICKETS, DailyUpdateConstant.MAX_TICKETS);
        }
        for (DailyUpdateTicketRequest line : lines) {
            if (line == null || line.ticketId() == null) {
                throw limitExceeded(DailyUpdateConstant.FIELD_TICKETS, DailyUpdateConstant.MAX_TICKETS);
            }
            Integer percentage = line.percentage();
            if (percentage == null
                    || percentage < DailyUpdateConstant.MIN_PERCENTAGE
                    || percentage > DailyUpdateConstant.MAX_PERCENTAGE) {
                throw limitExceeded(DailyUpdateConstant.FIELD_PERCENTAGE, DailyUpdateConstant.MAX_PERCENTAGE);
            }
            if (isLongerThan(line.note(), DailyUpdateConstant.MAX_NOTE_LENGTH)) {
                throw limitExceeded(DailyUpdateConstant.FIELD_NOTE, DailyUpdateConstant.MAX_NOTE_LENGTH);
            }
        }
        if (isLongerThan(focus, DailyUpdateConstant.MAX_TEXT_LENGTH)) {
            throw limitExceeded(DailyUpdateConstant.FIELD_FOCUS, DailyUpdateConstant.MAX_TEXT_LENGTH);
        }
        if (isLongerThan(questions, DailyUpdateConstant.MAX_TEXT_LENGTH)) {
            throw limitExceeded(DailyUpdateConstant.FIELD_QUESTIONS, DailyUpdateConstant.MAX_TEXT_LENGTH);
        }
    }

    /**
     * Ensures no ticket appears twice among the lines. Lines are matched to
     * stored lines by ticket, and the database allows one line per ticket.
     *
     * @param lines ticket lines of the request
     * @throws ValidationException naming the first repeated ticket
     */
    public void ensureNoDuplicateTickets(List<DailyUpdateTicketRequest> lines) {
        Set<UUID> seen = new HashSet<>();
        for (DailyUpdateTicketRequest line : lines) {
            if (!seen.add(line.ticketId())) {
                loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                        DailyUpdateExceptionLogConstant.DAILY_UPDATE_DUPLICATE_TICKET, line.ticketId());
                throw new ValidationException(
                        ExceptionDomainKazanError.VAL_DAILY_UPDATE_DUPLICATE_TICKET,
                        Map.of(DailyUpdateConstant.FIELD_TICKET_ID, line.ticketId()));
            }
        }
    }

    /**
     * Ensures every requested ticket was found among the tickets the user can
     * reach. The tickets come from TicketQueryService.getAccessibleTickets, which
     * leaves out deleted tickets and tickets on boards the user is not a member
     * of; both are reported as not found, so a foreign ticket is not revealed.
     *
     * @param requestedTicketIds IDs the request needs
     * @param foundTickets       tickets returned for those IDs
     * @throws NotFoundException naming the first missing ticket
     */
    public void ensureTicketsAccessible(Collection<UUID> requestedTicketIds, Collection<Ticket> foundTickets) {
        Set<UUID> foundIds = new HashSet<>();
        for (Ticket ticket : foundTickets) {
            foundIds.add(ticket.getId());
        }
        List<UUID> missingIds = requestedTicketIds.stream()
                .filter(ticketId -> !foundIds.contains(ticketId))
                .toList();
        if (!missingIds.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.DAILY_UPDATE_TICKETS_NOT_ACCESSIBLE, missingIds);
            throw new NotFoundException(
                    ExceptionDomainKazanError.NOT_TICKET_FOUND,
                    Map.of(DailyUpdateConstant.FIELD_TICKET_ID, missingIds.getFirst()));
        }
    }

    /**
     * Ensures the feed's date window is not inverted.
     *
     * @param from window start, nullable
     * @param to   window end, nullable
     * @throws ValidationException when from is after to
     */
    public void ensureDateRangeValid(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.DAILY_UPDATE_FROM_AFTER_TO, from, to);
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_DAILY_UPDATE_FROM_AFTER_TO,
                    Map.of(DailyUpdateConstant.FIELD_FROM, from,
                            DailyUpdateConstant.FIELD_TO, to));
        }
    }

    /**
     * Ensures the not-posted report is not asked for a day that has not begun:
     * nobody can have missed a deadline that lies in the future.
     *
     * @param date  reported day
     * @param today the current day in the report's time zone
     * @throws ValidationException when date is after today
     */
    public void ensureReportDateNotInFuture(LocalDate date, LocalDate today) {
        if (date.isAfter(today)) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.DAILY_UPDATE_REPORT_DATE_IN_FUTURE, date, today);
            throw new ValidationException(
                    ExceptionDomainKazanError.VAL_DAILY_UPDATE_REPORT_DATE_IN_FUTURE,
                    Map.of(DailyUpdateConstant.FIELD_DATE, date,
                            DailyUpdateConstant.FIELD_TODAY, today));
        }
    }

    /**
     * Logs and builds the error of a broken limit.
     */
    private ValidationException limitExceeded(String field, int limit) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                DailyUpdateExceptionLogConstant.DAILY_UPDATE_LIMIT_EXCEEDED, field, limit);
        return new ValidationException(
                ExceptionValidationError.VALIDATION,
                Map.of(field, limit));
    }

    private static boolean isLongerThan(String value, int maxLength) {
        return value != null && value.length() > maxLength;
    }

    /**
     * Ensures an agent may still post in Kazan in its own name and returns it. The server posts an agent's notice
     * after the change that asked for it, so no request passes
     * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}; the agent gets the checks it
     * makes of a person: an agent of the organization with an active account, and an active member, at least
     * MEMBER, of an active organization, who may open Kazan.
     *
     * @param organizationId the organization of the notice
     * @param agentUserId    the agent
     * @return the agent
     * @throws NotFoundException NOT_AGENT_FOUND when the user is no agent of the organization, or the codes of
     *         {@link OrganizationAccessService#verifyOrganizationAccess(UUID, UUID, OrganizationMemberRole, App)}
     *         when its membership or the organization is gone
     * @throws ForbiddenException when the agent's account is disabled, or the codes of that access check when the
     *         membership or the organization is disabled, the role is below MEMBER or Kazan is not granted
     */
    public User ensureAgentMayPost(UUID organizationId, UUID agentUserId) {
        // The notice is posted in the agent's name, so the agent must still belong to the organization.
        User agent = userQueryService.findAgent(organizationId, agentUserId).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DailyUpdateExceptionLogConstant.AGENT_NOT_FOUND,
                    organizationId, agentUserId);
            return new NotFoundException(ExceptionDomainAgentError.NOT_AGENT_FOUND);
        });
        // A disabled agent account acts in no organization.
        if (agent.getStatus() != UserStatus.ACTIVE) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DailyUpdateExceptionLogConstant.AGENT_NOT_ACTIVE,
                    organizationId, agentUserId);
            throw new ForbiddenException(ExceptionSecurityError.FORBIDDEN);
        }
        // The agent writes in Kazan as a person would, so it passes the same organization, role and app checks.
        organizationAccessService.verifyOrganizationAccess(organizationId, agent.getId(), OrganizationMemberRole.MEMBER,
                App.KAZAN);
        return agent;
    }

    /**
     * Whether an agent's notice or morning reminder can be posted: the organization has an Updates channel and at
     * least one recipient can read it. Each skip is logged at warn, because a person who must act is then not told.
     *
     * @param organizationId       the organization of the notice
     * @param agentUserId          the agent
     * @param ticketKey            the key of the ticket the notice is about, or the keys of the tickets a reminder
     *                             lists, for the log
     * @param updatesChannelId     the organization's Updates channel, null when it has none
     * @param recipientsWhoCanRead the recipients who can read that channel
     * @return true when the notice can be posted
     */
    public boolean isAgentNoticeAllowed(UUID organizationId, UUID agentUserId, String ticketKey,
                                        UUID updatesChannelId, List<UUID> recipientsWhoCanRead) {
        // Without an Updates channel there is nowhere to post the notice.
        if (updatesChannelId == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_NOTICE_CHANNEL_ABSENT, organizationId, agentUserId,
                    ticketKey);
            return false;
        }
        // A notice that names nobody who can read it tells nobody.
        if (recipientsWhoCanRead.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_NOTICE_NOBODY_CAN_READ, organizationId, agentUserId,
                    ticketKey);
            return false;
        }
        return true;
    }

    /**
     * Purpose:
     * Ensures the notice about an agent's duty can be posted: the organization has an Updates channel and the
     * person the notice names can read it.
     *
     * Bigger picture:
     * Unlike {@link #isAgentNoticeAllowed}, which skips a notice, this refuses it with an exception: only the
     * caller knows what the notice is about, so the caller must learn that nobody was told.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-30
     * @param organizationId       the organization of the notice
     * @param noticeId             the one occurrence the notice is about, for the log
     * @param updatesChannelId     the organization's Updates channel, null when it has none
     * @param recipientsWhoCanRead the named person when they can read that channel, empty otherwise
     * @throws ConflictException DLY_STA_002 when there is no Updates channel or the named person cannot read it
     */
    public void ensureDutyNoticeCanBeSent(UUID organizationId, UUID noticeId, UUID updatesChannelId,
                                          List<UUID> recipientsWhoCanRead) {
        // Without an Updates channel there is nowhere to post the notice.
        if (updatesChannelId == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_DUTY_NOTICE_CHANNEL_ABSENT, organizationId, noticeId);
            throw new ConflictException(ExceptionDomainDailyUpdateError.STA_AGENT_DUTY_NOTICE_NOT_SENDABLE);
        }
        // A notice whose named person cannot read it tells nobody who can act.
        if (recipientsWhoCanRead.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_DUTY_NOTICE_NOBODY_CAN_READ, organizationId, noticeId);
            throw new ConflictException(ExceptionDomainDailyUpdateError.STA_AGENT_DUTY_NOTICE_NOT_SENDABLE);
        }
    }

    /**
     * Whether a chat reply is input for the agent of its thread. Only a person gives input, only in a thread under
     * an agent's message in the Updates channel, only while the reply still reads as sent, and only when the reply
     * mentions that agent: an agent's own answer would start a loop, an edit or delete changed the words a plan
     * would read, and a reply without the mention talks to the others in the thread. A skip is logged at debug, so
     * a reply the agent never answered can be traced. The service reads the reply through
     * {@link com.korur.oba.apps.chat.service.ChatChannelQueryService#getMessageEntityById}.
     *
     * @param reply            the reply as the chat stores it now
     * @param agentOfTheThread the agent who wrote the message the reply's thread hangs under; null when the thread
     *                         is no agent's thread in the Updates channel
     * @param mentionedPeople  the users the reply mentions
     * @return true when the reply is input for the agent
     */
    public boolean isInputForTheAgent(ChatMessage reply, UUID agentOfTheThread, List<UUID> mentionedPeople) {
        // An agent never gives input, so an agent's own answer in the thread starts nothing.
        if (reply.getAuthor().getKind() == UserKind.AGENT) {
            loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_INPUT_SKIPPED_AUTHOR_IS_AN_AGENT, reply.getId());
            return false;
        }
        // Only a reply in an agent's thread that still reads as sent is input for that agent.
        if (agentOfTheThread == null || reply.isDeleted() || reply.getEditedAt() != null) {
            loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_INPUT_SKIPPED_NOT_IN_AN_AGENT_THREAD, reply.getId());
            return false;
        }
        // A reply that does not mention the thread's agent talks to the others in the thread.
        if (!mentionedPeople.contains(agentOfTheThread)) {
            loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_INPUT_SKIPPED_AGENT_NOT_MENTIONED, reply.getId(),
                    agentOfTheThread);
            return false;
        }
        return true;
    }

    /**
     * Whether a ticket's line on an agent's daily update card is to be written for a phase. An update may only
     * name a live ticket on a board its author is a member of, and an agent may be assigned to a ticket on a board
     * it is not a member of; such a ticket gets no line, logged at warn, while the card and the agent's notices
     * carry on. The line's percentage is written to the ticket, so a ticket the agent is no longer assigned to gets
     * no line either: a person who took the ticket over keeps the progress they set, whatever phase the agent's
     * earlier work still reports, such as a closed pull request or a morning reminder; that is logged at warn. A
     * card that already names {@link DailyUpdateConstant#MAX_TICKETS} tickets gets no new line either, because the
     * edit would be refused and take the notice with it; that is logged at warn too. A line that already shows the
     * phase's percentage and note is not written again, which would only mark the card edited; that is logged at
     * debug.
     *
     * @param organizationId         the organization of the card
     * @param agentUserId            the agent, the author of the card
     * @param ticketId               the ticket whose line would show the phase
     * @param phase                  where the agent's work on the ticket stands now
     * @param ticketsTheAgentMayName the ticket when the agent may name it on an update, from
     *                               {@link com.korur.oba.apps.kazan.ticket.service.TicketQueryService#getAccessibleTickets};
     *                               empty otherwise
     * @param todaysCard             the agent's card of today, null when it has none yet
     * @return true when the line is to be written
     */
    public boolean isAgentCardLineNeeded(UUID organizationId, UUID agentUserId, UUID ticketId, AgentWorkPhase phase,
                                         List<Ticket> ticketsTheAgentMayName, DailyUpdate todaysCard) {
        // A ticket that is gone, or on a board the agent is not a member of, cannot be named on an update.
        if (ticketsTheAgentMayName.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_CARD_TICKET_HIDDEN_OR_GONE, organizationId, agentUserId,
                    ticketId, phase);
            return false;
        }
        // A ticket a person took over from the agent keeps the progress that person set.
        if (!isAssignedToTheAgent(ticketsTheAgentMayName.getFirst(), agentUserId)) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_CARD_TICKET_NOT_ASSIGNED, organizationId, agentUserId,
                    ticketId, phase);
            return false;
        }
        // Without a card yet, the line is the card's first.
        if (todaysCard == null) {
            return true;
        }
        int namedLineCount = 0;
        // Look for the ticket's line on the card, counting the lines an edit names.
        for (DailyUpdateTicket item : todaysCard.getItems()) {
            // A line whose ticket row is gone is not named in an edit, so it counts toward no limit.
            if (item.getTicketId() == null) {
                continue;
            }
            namedLineCount++;
            // The ticket's line is rewritten unless it already shows the phase.
            if (ticketId.equals(item.getTicketId())) {
                return isLineShowingAnotherPhase(organizationId, agentUserId, ticketId, phase, item);
            }
        }
        // A new line on a full card would get the edit refused, and the notice with it.
        if (namedLineCount >= DailyUpdateConstant.MAX_TICKETS) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DailyUpdateExceptionLogConstant.AGENT_CARD_FULL,
                    organizationId, agentUserId, ticketId, phase);
            return false;
        }
        return true;
    }

    /**
     * Whether the agent is among the ticket's live assignees, so the ticket is still the agent's work.
     */
    private static boolean isAssignedToTheAgent(Ticket ticket, UUID agentUserId) {
        // Look at every live assignee of the ticket.
        for (TicketAssignee assignee : ticket.getAssignees()) {
            // The agent's own assignment means the ticket is still the agent's work.
            if (agentUserId.equals(assignee.getUser().getId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a ticket's line on an agent's card shows something other than the phase's percentage and note; a
     * line that already shows them is logged at debug.
     */
    private boolean isLineShowingAnotherPhase(UUID organizationId, UUID agentUserId, UUID ticketId,
                                              AgentWorkPhase phase, DailyUpdateTicket item) {
        boolean showsThePhase = DailyUpdateConstant.AGENT_PERCENTAGE_OF_PHASE.get(phase).equals(item.getPercentage())
                && DailyUpdateConstant.AGENT_NOTE_OF_PHASE.get(phase).equals(item.getNote());
        if (showsThePhase) {
            loggingService.debug(LOG_PREFIX, LogLayer.VALIDATOR,
                    DailyUpdateExceptionLogConstant.AGENT_CARD_LINE_UNCHANGED, organizationId, agentUserId, ticketId,
                    phase);
        }
        return !showsThePhase;
    }
}
