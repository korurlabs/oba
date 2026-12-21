package com.korur.oba.apps.kazan.ticket.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.service.TicketExpirationServiceLogConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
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
 * @updated 2026-12-20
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
    private final AppAccessQueryService appAccessQueryService;
    private final LoggingService loggingService;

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
        List<User> recipients = resolveRecipients(dueTicket);
        // Record the step per person and queue an email only for a record that is new.
        int emailsQueued = recordAndQueueReminders(dueTicket, recipients, dueStep, now);
        // Record the outcome with ids and counts only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationServiceLogConstant.TICKET_REMINDED,
                ticketId, dueStep, recipients.size(), emailsQueued);
        return emailsQueued;
    }

    /**
     * The step due now; null for a missing, done or retyped ticket and an expiry beyond its first reminder.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private Integer selectDueStep(Ticket ticket, Instant now) {
        if (ticket == null || ticket.getStatus() == TicketStatus.DONE || ticket.getType() != TicketType.EXPIRATION
                || ticket.getExpiration() == null) {
            return null;
        }
        return ticketExpirationReminderPlanner.dueStep(ticket.getExpiration(), now);
    }

    /**
     * The ticket when a step is due now; null otherwise, so the run reminds nobody.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private Ticket selectTicketWhenDue(UUID ticketId, Ticket ticket, Integer dueStep) {
        if (dueStep == null) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, TicketExpirationServiceLogConstant.TICKET_NOT_DUE,
                    ticketId);
            return null;
        }
        return ticket;
    }

    /**
     * Each human assignee and reviewer who may still open Kazan, once, assignees first; else the organization's
     * active OWNERs and ADMINs, so an unassigned expiry still reaches someone who can act. No ticket, nobody.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private List<User> resolveRecipients(Ticket ticket) {
        List<User> recipients = new ArrayList<>();
        if (ticket == null) {
            return recipients;
        }
        List<User> candidates = new ArrayList<>();
        List<UUID> recipientIds = new ArrayList<>();
        List<User> people = new ArrayList<>();
        for (TicketAssignee assignee : ticket.getAssignees()) {
            people.add(assignee.getUser());
        }
        for (TicketReviewer reviewer : ticket.getReviewers()) {
            people.add(reviewer.getUser());
        }
        // A deleted user reads as null; an agent reads no email.
        for (User person : people) {
            if (person != null && person.getKind() != UserKind.AGENT && !recipientIds.contains(person.getId())) {
                recipientIds.add(person.getId());
                candidates.add(person);
            }
        }
        // Someone who lost Kazan access cannot open the ticket, as a renewal takes over only those who can.
        UUID organizationId = ticket.getBoard().getOrganizationId();
        Set<UUID> peopleWithKazanAccess = appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAZAN,
                recipientIds);
        for (User candidate : candidates) {
            if (peopleWithKazanAccess.contains(candidate.getId())) {
                recipients.add(candidate);
            }
        }
        if (!recipients.isEmpty()) {
            return recipients;
        }
        // Nobody on the ticket who can act: the roles that run the organization are told instead.
        Set<UUID> adminIds = organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                Set.of(OrganizationMemberRole.OWNER, OrganizationMemberRole.ADMIN));
        return userQueryService.getUserEntitiesByIds(new ArrayList<>(adminIds));
    }

    /**
     * Records the due step per person and queues an email only for a new record; returns the emails queued.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private int recordAndQueueReminders(Ticket ticket, List<User> recipients, Integer dueStep, Instant now) {
        int emailsQueued = 0;
        for (User recipient : recipients) {
            int recorded = ticketExpirationReminderRepository.insertIfAbsent(ticket.getBoard().getOrganizationId(),
                    ticket.getId(), recipient.getId(), ticket.getExpiration().getExpiresAt(), dueStep);
            if (recorded == 1) {
                long daysLeft = ticketExpirationReminderPlanner.daysLeft(ticket.getExpiration(), now);
                outboxEventService.create(ticketExpirationReminderMapper.toReminderEmail(recipient.getEmail(),
                        ticket, dueStep, daysLeft));
                emailsQueued++;
            }
        }
        return emailsQueued;
    }
}
