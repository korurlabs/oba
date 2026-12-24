package com.korur.oba.apps.kazan.ticket.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.ticket.enums.TicketExpirationType;

/**
 * Purpose:
 * The expiration details of an EXPIRATION ticket in its detail.
 *
 * Bigger picture:
 * The expiring asset and the neighbouring tickets of its renewal series are named, so the detail can link to them.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param type              what expires
 * @param expiresAt         the moment it expires, in UTC
 * @param firstReminderDays days before the expiry that the first reminder goes out
 * @param renewalMonths     months to the next expiry after a renewal, or null for a one-off expiry
 * @param assetId           the asset that expires, or null
 * @param assetKey          the asset key, or null for a guest, a deleted asset or none
 * @param assetName         the asset name, or null for a guest, a deleted asset or none
 * @param previousTicketId  the expiration ticket whose completion opened this one, or null
 * @param previousTicketKey the previous ticket's key, or null
 * @param nextTicketId      the expiration ticket this one's completion opened, or null
 * @param nextTicketKey     the next ticket's key, or null
 */
@Builder
@Schema(description = "Expiration details of an EXPIRATION ticket")
public record TicketExpirationResponse(

        @Schema(description = "Expiration type", example = "CERTIFICATE")
        TicketExpirationType type,

        @Schema(description = "Expiry moment in UTC", example = "2027-03-31T21:59:59Z")
        Instant expiresAt,

        @Schema(description = "Days before the expiry of the first reminder", example = "90")
        Integer firstReminderDays,

        @Schema(description = "Months to the next expiry after a renewal; null for a one-off expiry", nullable = true,
                example = "12")
        Integer renewalMonths,

        @Schema(description = "Id of the asset that expires", nullable = true,
                example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID assetId,

        @Schema(description = "Asset key; null without an asset, when it is deleted, or for a guest", nullable = true,
                example = "KAST-03")
        String assetKey,

        @Schema(description = "Asset name; null without an asset, when it is deleted, or for a guest",
                nullable = true, example = "Wildcard TLS certificate korur.com")
        String assetName,

        @Schema(description = "Expiration ticket whose completion opened this one", nullable = true,
                example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID previousTicketId,

        @Schema(description = "Key of the previous expiration ticket", nullable = true, example = "OPS-41")
        String previousTicketKey,

        @Schema(description = "Expiration ticket this one's completion opened", nullable = true,
                example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
        UUID nextTicketId,

        @Schema(description = "Key of the next expiration ticket", nullable = true, example = "OPS-87")
        String nextTicketKey
) {
}
