package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketExpirationConstant;
import com.korur.oba.apps.kazan.ticket.dto.internal.TicketExpirationPlannedReminderInternal;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationPlannedReminderResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRecipientResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationReminderResponse;
import com.korur.oba.apps.kazan.ticket.dto.response.TicketExpirationRemindersResponse;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketExpirationReminder;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationRecipientHelper;
import com.korur.oba.apps.kazan.ticket.helper.TicketExpirationReminderPlanner;
import com.korur.oba.apps.kazan.ticket.properties.KazanWebProperties;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Builds the reminder email of an expiration ticket for one of its people, and the ticket's sent and planned
 * reminders as the ticket detail shows them.
 *
 * Bigger picture:
 * The email names the ticket, what expires, the day it expires, the days left and what to do, and links to the
 * ticket. It holds no secret: the ticket title and kind are what every member of the board already reads. The
 * reminders read names people by first and last name without their email address, since a guest of the board
 * reads it too, and a person deleted since a reminder still shows by name on it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-22
 */
@Component
@RequiredArgsConstructor
public class TicketExpirationReminderMapper {

    private final KazanWebProperties kazanWebProperties;
    private final UserQueryService userQueryService;
    private final TicketExpirationRecipientHelper ticketExpirationRecipientHelper;
    private final TicketExpirationReminderPlanner ticketExpirationReminderPlanner;
    private final Clock clock;

    /**
     * Purpose:
     * Maps an expiration ticket at a reminder step to the outbox event of the email to one person.
     *
     * Bigger picture:
     * The expiration service queues it only for a reminder it records for the first time, so a person gets one
     * email per step.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param recipientEmail the recipient's email address
     * @param ticket         the expiration ticket
     * @param leadDays       the step reached, 0 once the expiry has passed
     * @param daysLeft       whole days left until the expiry, 0 once it has passed
     * @return the outbox event
     */
    public OutboxCreateDTO toReminderEmail(String recipientEmail, Ticket ticket, int leadDays, long daysLeft) {
        TicketExpiration expiration = ticket.getExpiration();
        // An expired thing may already break production; the email says so instead of a date to come.
        boolean expired = leadDays == 0;
        // The kind in plain words, such as "Certificate".
        String typeName = expiration.getType().name().charAt(0)
                + expiration.getType().name().substring(1).toLowerCase(Locale.ROOT);
        // The day it expires, in UTC like the stored expiry.
        String expiryDate = LocalDate.ofInstant(expiration.getExpiresAt(), ZoneOffset.UTC)
                + TicketExpirationConstant.EMAIL_DATE_ZONE_SUFFIX;
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put(TicketExpirationConstant.EMAIL_VARIABLE_TICKET_KEY, ticket.getKey());
        variables.put(TicketExpirationConstant.EMAIL_VARIABLE_TICKET_TITLE, ticket.getTitle());
        variables.put(TicketExpirationConstant.EMAIL_VARIABLE_EXPIRATION_TYPE, typeName);
        variables.put(TicketExpirationConstant.EMAIL_VARIABLE_STATE, selectState(expired));
        variables.put(TicketExpirationConstant.EMAIL_VARIABLE_EXPIRY_DATE, expiryDate);
        variables.put(TicketExpirationConstant.EMAIL_VARIABLE_DAYS_LEFT, String.valueOf(daysLeft));
        variables.put(TicketExpirationConstant.EMAIL_VARIABLE_ACTION, selectAction(expired));
        variables.put(TicketExpirationConstant.EMAIL_VARIABLE_LINK, ticketPageUrl(ticket));
        EmailRequest emailRequest = new EmailRequest(null, List.of(recipientEmail),
                EmailTemplateType.TICKET_EXPIRATION_REMINDER, variables, null);
        return new OutboxCreateDTO(emailRequest, OutboxEventType.KAZAN_TICKET_EXPIRATION_EMAIL,
                ConnectOutboxSystem.NOTIFICATION);
    }

    /**
     * Purpose:
     * Maps an expiration ticket and the reminders sent for it to the reminders read: those sent and the steps
     * still ahead.
     *
     * Bigger picture:
     * The reminders read returns both lists, so a reader sees who was told of the expiry and who is told next.
     * The people reminded are looked up in one call within the reminders' organization through
     * {@link UserQueryService#getUserEntitiesByIdsIncludingDeleted}, so a person deleted since keeps their name.
     * The steps ahead and their people come from {@link TicketExpirationReminderPlanner} and
     * {@link TicketExpirationRecipientHelper}, the same rules the reminder run uses, so the read never promises a
     * reminder the run would not send.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-22
     * @param ticket        the expiration ticket, with its expiration details
     * @param sentReminders every reminder sent for the ticket, newest first
     * @return the sent and planned reminders
     */
    public TicketExpirationRemindersResponse toRemindersResponse(Ticket ticket,
                                                                 List<TicketExpirationReminder> sentReminders) {
        // The people reminded, looked up in one call, deleted people included so they keep their name.
        Map<UUID, User> sentRecipients = findSentRecipients(sentReminders);
        // The people the ticket's reminders go to now, by the same rule the reminder run uses.
        List<User> currentRecipients = ticketExpirationRecipientHelper.findRecipients(ticket);
        // The steps still ahead, each with the recipients it has not reached for the current expiry.
        List<TicketExpirationPlannedReminderInternal> plannedSteps = ticketExpirationReminderPlanner.planned(ticket,
                clock.instant(), currentRecipients, sentReminders);
        return TicketExpirationRemindersResponse.builder()
                .sent(toSentResponses(sentReminders, sentRecipients))
                .planned(toPlannedResponses(plannedSteps))
                .build();
    }

    private Map<UUID, User> findSentRecipients(List<TicketExpirationReminder> sentReminders) {
        List<UUID> recipientIds = new ArrayList<>();
        // Each person reminded is looked up once, however many reminders they got.
        for (TicketExpirationReminder sentReminder : sentReminders) {
            if (!recipientIds.contains(sentReminder.getRecipientId())) {
                recipientIds.add(sentReminder.getRecipientId());
            }
        }
        Map<UUID, User> recipients = new HashMap<>();
        // A ticket without sent reminders needs no lookup.
        if (recipientIds.isEmpty()) {
            return recipients;
        }
        // Every reminder of one ticket carries the ticket's organization, which scopes the lookup.
        UUID organizationId = sentReminders.get(0).getOrganizationId();
        // Index the people found by id; a person deleted since keeps their name on what they were sent.
        for (User recipient : userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, recipientIds)) {
            recipients.put(recipient.getId(), recipient);
        }
        return recipients;
    }

    private static List<TicketExpirationReminderResponse> toSentResponses(List<TicketExpirationReminder> sentReminders,
                                                                          Map<UUID, User> sentRecipients) {
        List<TicketExpirationReminderResponse> responses = new ArrayList<>();
        // Each sent reminder becomes one row, newest first.
        for (TicketExpirationReminder sentReminder : sentReminders) {
            User recipient = sentRecipients.get(sentReminder.getRecipientId());
            String firstName = null;
            String lastName = null;
            // The name from the profile only, never the email address a guest must not learn; a person outside
            // the organization or without a profile shows without a name.
            if (recipient != null && recipient.getProfile() != null) {
                firstName = recipient.getProfile().getFirstName();
                lastName = recipient.getProfile().getLastName();
            }
            responses.add(TicketExpirationReminderResponse.builder()
                    .recipientId(sentReminder.getRecipientId())
                    .recipientFirstName(firstName)
                    .recipientLastName(lastName)
                    .leadDays(sentReminder.getLeadDays())
                    .expiresAt(sentReminder.getExpiresAt())
                    .sentAt(sentReminder.getCreatedAt())
                    .build());
        }
        return responses;
    }

    private static List<TicketExpirationPlannedReminderResponse> toPlannedResponses(
            List<TicketExpirationPlannedReminderInternal> plannedSteps) {
        List<TicketExpirationPlannedReminderResponse> responses = new ArrayList<>();
        // Each planned step becomes one row, soonest first.
        for (TicketExpirationPlannedReminderInternal plannedStep : plannedSteps) {
            List<TicketExpirationRecipientResponse> recipients = new ArrayList<>();
            // Each recipient of the step is named from the profile, never by email.
            for (User recipient : plannedStep.recipients()) {
                String firstName = null;
                String lastName = null;
                // A person without a profile shows without a name.
                if (recipient.getProfile() != null) {
                    firstName = recipient.getProfile().getFirstName();
                    lastName = recipient.getProfile().getLastName();
                }
                recipients.add(TicketExpirationRecipientResponse.builder()
                        .userId(recipient.getId())
                        .firstName(firstName)
                        .lastName(lastName)
                        .build());
            }
            responses.add(TicketExpirationPlannedReminderResponse.builder()
                    .leadDays(plannedStep.leadDays())
                    .dueAt(plannedStep.dueAt())
                    .recipients(recipients)
                    .build());
        }
        return responses;
    }

    private String ticketPageUrl(Ticket ticket) {
        String webUrl = kazanWebProperties.webUrl();
        String origin = webUrl;
        // A configured origin with a trailing slash would give the ticket path a double slash.
        if (webUrl.endsWith(TicketExpirationConstant.URL_PATH_SEPARATOR)) {
            origin = webUrl.substring(0, webUrl.length() - TicketExpirationConstant.URL_PATH_SEPARATOR.length());
        }
        return origin + String.format(TicketExpirationConstant.TICKET_PAGE_PATH, ticket.getBoard().getSlug(),
                ticket.getKey());
    }

    private static String selectState(boolean expired) {
        // A lapsed expiry is reported as expired, any other as expiring.
        if (expired) {
            return TicketExpirationConstant.EMAIL_STATE_EXPIRED;
        }
        return TicketExpirationConstant.EMAIL_STATE_EXPIRING;
    }

    private static String selectAction(boolean expired) {
        // A lapsed expiry asks for a renewal now, any other for one before it expires.
        if (expired) {
            return TicketExpirationConstant.EMAIL_ACTION_EXPIRED;
        }
        return TicketExpirationConstant.EMAIL_ACTION_RENEW;
    }
}
