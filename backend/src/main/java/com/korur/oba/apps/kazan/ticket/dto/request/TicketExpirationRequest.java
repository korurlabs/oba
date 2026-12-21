package com.korur.oba.apps.kazan.ticket.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.constant.TicketExpirationConstant;
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;

/**
 * Purpose:
 * The expiration details of an EXPIRATION ticket in a create or update request: what expires, when, how early its
 * people are first reminded, how often it renews and the asset that expires.
 *
 * Bigger picture:
 * Sent only with type EXPIRATION, and always as a whole: a field left out is cleared. The ticket this one follows
 * up is never sent; the renewal sets it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param type              what expires
 * @param expiresAt         the moment it expires, ISO 8601 with Z or an offset
 * @param firstReminderDays days before the expiry that the first reminder goes out
 * @param renewalMonths     months from this expiry to the next after a renewal, or null for a one-off expiry
 * @param assetId           the active inventory asset of the organization that expires, or null
 */
@Schema(description = "Expiration details of an EXPIRATION ticket")
public record TicketExpirationRequest(

        // What expires, which tells the renewal work apart.
        @Schema(description = "Expiration type: CERTIFICATE, DOMAIN, CREDENTIAL, SUBSCRIPTION, LICENSE, CONTRACT, "
                + "WARRANTY or OTHER", requiredMode = Schema.RequiredMode.REQUIRED, example = "CERTIFICATE")
        @NotNull(message = "Expiration type is required")
        TicketExpirationType type,

        // The moment it expires; a day picked in a client is the end of that day in the viewer's zone.
        @Schema(description = "Expiry moment, ISO 8601 with Z or an offset", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2027-03-31T21:59:59Z")
        @NotNull(message = "Expiry date is required")
        Instant expiresAt,

        // Days before the expiry that the first reminder goes out; the fixed steps closer to it follow.
        @Schema(description = "Days before the expiry of the first reminder, 1 to 365",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "90")
        @NotNull(message = "First reminder days are required")
        @Min(value = TicketExpirationConstant.FIRST_REMINDER_DAYS_MIN,
                message = TicketExpirationConstant.FIRST_REMINDER_DAYS_MESSAGE)
        @Max(value = TicketExpirationConstant.FIRST_REMINDER_DAYS_MAX,
                message = TicketExpirationConstant.FIRST_REMINDER_DAYS_MESSAGE)
        Integer firstReminderDays,

        // Months to the next expiry after a renewal; null for a one-off expiry.
        @Schema(description = "Months from this expiry to the next after a renewal, 1 to 120; null for a one-off "
                + "expiry", nullable = true, example = "12")
        @Min(value = TicketExpirationConstant.RENEWAL_MONTHS_MIN,
                message = TicketExpirationConstant.RENEWAL_MONTHS_MESSAGE)
        @Max(value = TicketExpirationConstant.RENEWAL_MONTHS_MAX,
                message = TicketExpirationConstant.RENEWAL_MONTHS_MESSAGE)
        Integer renewalMonths,

        // The asset that expires; it must be an active inventory asset of this organization.
        @Schema(description = "Id of the asset that expires; an active inventory asset of this organization",
                nullable = true, example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID assetId
) {
}
