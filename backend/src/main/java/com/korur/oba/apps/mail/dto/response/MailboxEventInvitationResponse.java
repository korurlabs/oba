package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;

/**
 * How the user answered the invitation to an event, and where they can answer it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Calendar event invitation response")
public record MailboxEventInvitationResponse(

        @Schema(description = "The answer; null while the user has neither accepted nor declined", example = "accepted",
                nullable = true)
        MailboxInvitationAnswer answer,

        @Schema(description = "The mail the user can answer it in; null when it is gone or was not found",
                example = "own.eaaaaab", nullable = true)
        String mailId
) {
}
