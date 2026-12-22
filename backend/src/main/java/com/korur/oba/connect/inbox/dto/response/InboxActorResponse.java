package com.korur.oba.connect.inbox.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Names the person whose action caused a notification.
 *
 * Bigger picture:
 * Guests read this response too, so a person without a name has none here; their email is never shown.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param id          the user id
 * @param displayName first and last name; null when the profile has no name or the account was deleted
 */
@Builder
@Schema(description = "Person whose action caused a notification")
public record InboxActorResponse(

        @Schema(description = "User id", example = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID id,

        @Schema(description = "First and last name; null when the profile has no name or the account was deleted",
                nullable = true, example = "Ada Lovelace")
        String displayName
) {
}
