package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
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
import com.korur.oba.apps.kazan.ticket.constant.service.TicketExpirationServiceLogConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.helper.TicketCreationHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationReminderPlanner;
import com.korur.oba.apps.kazan.ticket.mapper.TicketExpirationReminderMapper;
import com.korur.oba.apps.kazan.ticket.repository.TicketExpirationReminderRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.service.TicketExpirationService;
import com.korur.oba.connect.outbox.service.OutboxEventService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Implements {@link TicketExpirationService}: the reminder emails of an expiration ticket.
 *
 * Bigger picture:
 * Only a newly inserted reminder row is emailed, by an outbox event of the same transaction, so it leaves only
 * when the row commits. The step rule lives in {@link TicketExpirationReminderPlanner}, shared with the read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class TicketExpirationServiceImpl implements TicketExpirationService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(TicketExpirationServiceImpl.class);

    private final TicketRepository ticketRepository;
    private final TicketExpirationReminderRepository ticketExpirationReminderRepository;
    private final TicketExpirationReminderPlanner ticketExpirationReminderPlanner;
    private final TicketExpirationReminderMapper ticketExpirationReminderMapper;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final UserQueryService userQueryService;
    private final OutboxEventService outboxEventService;
    private final BoardValidator boardValidator;
    private final BacklogValidator backlogValidator;
    private final BoardQueryService boardQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final TicketCreationHelper ticketCreationHelper;
    private final LoggingService loggingService;

    @Override
    @Transactional(readOnly = true)
    public List<UUID> findTicketIdsDueForReminder(Instant now) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationServiceLogConstant.DUE_TICKETS_FINDING,
                now);
        // The open expiration tickets whose expiry already falls within their first reminder.
        List<UUID> ticketIds = ticketRepository.findIdsDueForExpirationReminder(now);
        // Record how many the run looks at.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationServiceLogConstant.DUE_TICKETS_FOUND,
                ticketIds.size(), now);
        return ticketIds;
    }

    @Override
    @Transactional
    public int remindTicket(UUID ticketId, Instant now) {
        // Record what was asked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationServiceLogConstant.TICKET_REMINDING,
                ticketId, now);
        // The live ticket as it is now; a deleted ticket is not found.
        Ticket ticket = ticketRepository.findById(ticketId).orElse(null);
        // The step due now; none for a done or retyped ticket, or an expiry further ahead than the first reminder.
        Integer dueStep = selectDueStep(ticket, now);
        // The ticket to remind; none while no step is due, so nobody is looked up or emailed.
        Ticket dueTicket = selectTicketWhenDue(ticketId, ticket, dueStep);
        // The people to remind: the human assignees and reviewers who may open Kazan, else the organization's admins.
        List<User> recipients = resolveRecipients(ticketId, dueTicket);
        // Record the step per person and queue an email only for a record that is new.
        int emailsQueued = recordAndQueueReminders(ticketId, dueTicket, recipients, dueStep, now);
        // Record the outcome with ids and counts only; only a run that queued an email is a business event.
        recordReminderOutcome(ticketId, dueStep, recipients.size(), emailsQueued);
        return emailsQueued;
    }

    private void recordReminderOutcome(UUID ticketId, Integer dueStep, int recipientCount, int emailsQueued) {
        // A ticket without a due step was already recorded as not due, so nothing was reminded.
        if (dueStep == null) {
            return;
        }
        // A queued email is a business event; a step already recorded for everyone repeats daily and stays quiet.
        if (emailsQueued > 0) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationServiceLogConstant.TICKET_REMINDED,
                    ticketId, dueStep, recipientCount, emailsQueued);
        } else {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationServiceLogConstant.TICKET_REMINDED,
                    ticketId, dueStep, recipientCount, emailsQueued);
        }
    }

    private Integer selectDueStep(Ticket ticket, Instant now) {
        // A deleted, done or changed ticket, or one without expiration details, is not reminded about.
        if (ticket == null || ticket.getStatus() == TicketStatus.DONE || ticket.getType() != TicketType.EXPIRATION
                || ticket.getExpiration() == null) {
            return null;
        }
        return ticketExpirationReminderPlanner.dueStep(ticket.getExpiration(), now);
    }

    private Ticket selectTicketWhenDue(UUID ticketId, Ticket ticket, Integer dueStep) {
        // A ticket whose expiry is not within a step yet is skipped and the skip is observed.
        if (dueStep == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationServiceLogConstant.TICKET_NOT_DUE,
                    ticketId);
            return null;
        }
        return ticket;
    }

    private List<User> resolveRecipients(UUID ticketId, Ticket ticket) {
        List<User> recipients = new ArrayList<>();
        // A ticket with no step due has nobody to remind; its skip was already recorded as not due.
        if (ticket == null) {
            return recipients;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.RESOLVING_RECIPIENTS, ticketId);
        List<User> candidates = new ArrayList<>();
        List<UUID> recipientIds = new ArrayList<>();
        List<User> people = new ArrayList<>();
        // The assignees are reminded first.
        for (TicketAssignee assignee : ticket.getAssignees()) {
            people.add(assignee.getUser());
        }
        // The reviewers are reminded as well.
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            people.add(reviewer.getUser());
        }
        // A deleted user reads as null, an agent reads no email, and a disabled account cannot sign in to act.
        for (User person : people) {
            if (person != null && person.getKind() != UserKind.AGENT && person.getStatus() == UserStatus.ACTIVE
                    && !recipientIds.contains(person.getId())) {
                recipientIds.add(person.getId());
                candidates.add(person);
            }
        }
        // Someone who lost Kazan access cannot open the ticket, as a renewal takes over only those who can.
        UUID organizationId = ticket.getBoard().getOrganizationId();
        Set<UUID> peopleWithKazanAccess = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                recipientIds);
        // Only a person who can still open the ticket is reminded.
        for (User candidate : candidates) {
            if (peopleWithKazanAccess.contains(candidate.getId())) {
                recipients.add(candidate);
            }
        }
        // People on the ticket who can act are reminded themselves.
        if (!recipients.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                    TicketExpirationServiceLogConstant.RECIPIENTS_RESOLVED, ticketId, recipients.size());
            return recipients;
        }
        // Nobody on the ticket who can act: the roles that run the organization are told instead.
        Set<UUID> adminIds = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN));
        // The switch is traceable, so a reminder an admin received can be explained by the ticket it came from.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.FALLING_BACK_TO_ADMINS, ticketId, adminIds.size());
        List<User> admins = userQueryService.getUserEntitiesByIds(new ArrayList<>(adminIds));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.RECIPIENTS_RESOLVED, ticketId, admins.size());
        return admins;
    }

    private int recordAndQueueReminders(UUID ticketId, Ticket ticket, List<User> recipients, Integer dueStep,
            Instant now) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.RECORDING_REMINDERS, ticketId, dueStep, recipients.size());
        int emailsQueued = 0;
        // Each recipient is recorded at this step before an email is queued.
        for (User recipient : recipients) {
            int recorded = ticketExpirationReminderRepository.insertIfAbsent(ticket.getBoard().getOrganizationId(),
                    ticket.getId(), recipient.getId(), ticket.getExpiration().getExpiresAt(), dueStep);
            // Only a new record queues an email, so a repeated run sends none twice.
            if (recorded == 1) {
                long daysLeft = ticketExpirationReminderPlanner.daysLeft(ticket.getExpiration(), now);
                outboxEventService.create(ticketExpirationReminderMapper.toReminderEmail(recipient.getEmail(),
                        ticket, dueStep, daysLeft));
                emailsQueued++;
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.REMINDERS_RECORDED, ticketId, dueStep, emailsQueued);
        return emailsQueued;
    }

    @Override
    @Transactional
    public void completeExpirationTicket(UUID organizationId, UUID ticketId, UUID actorId) {
        // Record which ticket reached DONE and who moved it.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.EXPIRATION_TICKET_COMPLETING, ticketId, organizationId, actorId);
        // The ticket that reached DONE, with its expiration details and people.
        Ticket ticket = ticketRepository.findById(ticketId).orElse(null);
        // A recurring expiry expires again the interval after this expiry; a one-off, or another ticket, never.
        Instant nextExpiresAt = selectNextExpiry(ticket);
        // A recurring expiry opens one next ticket, unless a live one already follows this ticket.
        boolean nextTicketIsDue = isNextTicketDue(ticketId, nextExpiresAt);
        // Open the next expiration ticket in the board's backlog.
        openNextTicketWhenDue(nextTicketIsDue, organizationId, ticket, nextExpiresAt);
        // Record what the completion did, to explain a recurring expiry that lacks its next ticket.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.EXPIRATION_TICKET_COMPLETED, ticketId, nextTicketIsDue,
                nextExpiresAt);
    }

    @Override
    @Transactional
    public Ticket openNextExpirationTicket(UUID organizationId, Ticket previousTicket, Instant expiresAt) {
        // Record which finished ticket asks for its successor and its next expiry.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.NEXT_EXPIRATION_TICKET_OPENING, previousTicket.getId(), expiresAt);
        UUID boardId = previousTicket.getBoard().getId();
        // The next ticket lands on the same board, which must still be a board of this organization with a backlog.
        boardValidator.ensureBoardInOrganization(organizationId, boardId);
        Backlog backlog = backlogValidator.ensureBacklogExistsByBoardId(boardId);
        // Serializes ticket creation on the board before the key is taken.
        Board board = boardQueryService.lockForUpdate(boardId);
        String ticketKey = ticketCreationHelper.claimNextTicketKey(board);
        // Only the assignees and reviewers who may still open Kazan move on, so the DONE never fails on stale data.
        List<UUID> peopleOnThePreviousTicket = findPeopleOnTicket(previousTicket);
        Set<UUID> peopleWithKazanAccess = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                peopleOnThePreviousTicket);
        // Store the next ticket as a TODO backlog ticket with the previous one's text, details and people.
        Ticket nextTicket = ticketCreationHelper.saveTodoBacklogTicket(board, backlog, previousTicket.getTitle(),
                previousTicket.getDescription(), ticketKey, TicketType.EXPIRATION, previousTicket.getPriority(),
                created -> fillNextExpirationTicket(created, previousTicket, expiresAt, peopleWithKazanAccess));
        // Record the new ticket and how many people it took over.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                TicketExpirationServiceLogConstant.NEXT_EXPIRATION_TICKET_OPENED, nextTicket.getKey(), boardId,
                previousTicket.getId(), peopleOnThePreviousTicket.size(), peopleWithKazanAccess.size());
        return nextTicket;
    }

    /**
     * The next expiry of a recurring expiration: this expiry plus the interval, counted in UTC; null for a missing
     * ticket, another type and a one-off expiry.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private static Instant selectNextExpiry(Ticket ticket) {
        if (ticket == null || ticket.getType() != TicketType.EXPIRATION || ticket.getExpiration() == null
                || ticket.getExpiration().getRenewalMonths() == null) {
            return null;
        }
        TicketExpiration expiration = ticket.getExpiration();
        return expiration.getExpiresAt().atOffset(ZoneOffset.UTC).plusMonths(expiration.getRenewalMonths())
                .toInstant();
    }

    /**
     * Whether the finished ticket opens a next expiration ticket: it recurs and no live ticket follows it yet, so
     * reopening and closing it again opens none.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private boolean isNextTicketDue(UUID ticketId, Instant nextExpiresAt) {
        if (nextExpiresAt == null) {
            return false;
        }
        return ticketRepository.findFirstByExpiration_PreviousTicketId(ticketId).isEmpty();
    }

    /**
     * Opens the next expiration ticket when it is due.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private void openNextTicketWhenDue(boolean nextTicketIsDue, UUID organizationId, Ticket ticket,
                                       Instant nextExpiresAt) {
        if (!nextTicketIsDue) {
            return;
        }
        openNextExpirationTicket(organizationId, ticket, nextExpiresAt);
    }

    /**
     * The users on a ticket as assignee or reviewer, each once, assignees first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private static List<UUID> findPeopleOnTicket(Ticket ticket) {
        List<UUID> people = new ArrayList<>();
        for (TicketAssignee assignee : ticket.getAssignees()) {
            if (!people.contains(assignee.getUser().getId())) {
                people.add(assignee.getUser().getId());
            }
        }
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            if (!people.contains(reviewer.getUser().getId())) {
                people.add(reviewer.getUser().getId());
            }
        }
        return people;
    }

    /**
     * Gives the next expiration ticket, before its first save, what it takes over from the finished one: the
     * creator, the expiration details with the next expiry and the previous ticket, and the assignees and
     * reviewers who may still open Kazan.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private static void fillNextExpirationTicket(Ticket nextTicket, Ticket previousTicket, Instant expiresAt,
                                                 Set<UUID> peopleWithKazanAccess) {
        nextTicket.setCreatedBy(previousTicket.getCreatedBy());
        nextTicket.setCreatedBySystemActor(previousTicket.getCreatedBySystemActor());
        TicketExpiration previousExpiration = previousTicket.getExpiration();
        nextTicket.setExpiration(TicketExpiration.builder()
                .type(previousExpiration.getType())
                .expiresAt(expiresAt)
                .firstReminderDays(previousExpiration.getFirstReminderDays())
                .renewalMonths(previousExpiration.getRenewalMonths())
                .assetId(previousExpiration.getAssetId())
                .previousTicketId(previousTicket.getId())
                .build());
        for (TicketAssignee assignee : previousTicket.getAssignees()) {
            if (peopleWithKazanAccess.contains(assignee.getUser().getId())) {
                nextTicket.getAssignees().add(TicketAssignee.builder().ticket(nextTicket).user(assignee.getUser())
                        .build());
            }
        }
        for (TicketReviewer reviewer : previousTicket.getReviewers()) {
            if (peopleWithKazanAccess.contains(reviewer.getUser().getId())) {
                nextTicket.getReviewers().add(TicketReviewer.builder().ticket(nextTicket).user(reviewer.getUser())
                        .build());
            }
        }
    }
}
