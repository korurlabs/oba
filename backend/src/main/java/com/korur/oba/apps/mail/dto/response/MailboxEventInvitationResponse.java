package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;

/**
 * How the user answered the invitation to an event.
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
        MailboxInvitationAnswer answer
) {
}
