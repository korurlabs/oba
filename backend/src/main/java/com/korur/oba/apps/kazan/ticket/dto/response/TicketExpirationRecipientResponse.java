package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * A person a planned expiry reminder would go to now.
 *
 * Bigger picture:
 * It carries no email address, so a guest who reads the reminders of a ticket learns no address.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param userId    the person
 * @param firstName the first name, or null when the profile has none
 * @param lastName  the last name, or null when the profile has none
 */
@Builder
@Schema(description = "Recipient of a planned expiry reminder")
public record TicketExpirationRecipientResponse(

        @Schema(description = "User id", nullable = false, example = "3f1c2a7e-8b4d-4e2a-9c51-6d0f7b9e2a13")
        UUID userId,

        @Schema(description = "First name; null when the profile has none", nullable = true, example = "Ayse")
        String firstName,

        @Schema(description = "Last name; null when the profile has none", nullable = true, example = "Yılmaz")
        String lastName
) {
}
