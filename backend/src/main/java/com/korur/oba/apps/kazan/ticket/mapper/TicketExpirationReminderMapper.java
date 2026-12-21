package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketExpirationConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.properties.KazanWebProperties;
import com.korur.oba.connect.notification.dto.EmailRequest;
import com.korur.oba.connect.notification.enums.EmailTemplateType;
import com.korur.oba.connect.outbox.dto.OutboxCreateDTO;
import com.korur.oba.connect.outbox.enums.ConnectOutboxSystem;
import com.korur.oba.connect.outbox.enums.OutboxEventType;

/**
 * Purpose:
 * Builds the reminder email of an expiration ticket for one of its people.
 *
 * Bigger picture:
 * The email names the ticket, what expires, the day it expires, the days left and what to do, and links to the
 * ticket. It holds no secret: the ticket title and kind are what every member of the board already reads.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class TicketExpirationReminderMapper {

    private final KazanWebProperties kazanWebProperties;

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
     * The ticket page under the web app's origin of this environment, so a test environment links to itself.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    private String ticketPageUrl(Ticket ticket) {
        String webUrl = kazanWebProperties.webUrl();
        String origin = webUrl;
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
