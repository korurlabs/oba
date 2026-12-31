package com.korur.oba.apps.skills.account.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.apps.skills.account.enums.AccountUserSource;

@Builder
@Schema(description = "A user who uses the account")
public record AccountUserEmbeddedResponse(
        @Schema(description = "User id", example = "3f2b1c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d")
        UUID userId,

        @Schema(description = "Display name of the user", example = "Ada Lovelace")
        String displayName,

        /**
         * Purpose:
         * Whether the user is a person or an agent, as a {@link UserKind}.
         *
         * Bigger picture:
         * The account list and the account page mark the agents among the users of an account, so a reader sees which
         * subscriptions agents run on next to the people who use them.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Whether the user is a person or an agent", example = "HUMAN")
        UserKind userKind,

        @Schema(description = "How the user was linked to the account", example = "RECORDER")
        AccountUserSource source,

        @Schema(description = "When this user last used the account")
        Instant lastSeenAt
) {
}
