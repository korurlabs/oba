package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import jakarta.validation.constraints.NotNull;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxInvitationAnswer;

/**
 * The answer to an invitation.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Invitation answer request")
public record MailboxInvitationAnswerRequest(

        @Schema(description = "The answer", example = "accepted", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull(message = "An answer is required")
        MailboxInvitationAnswer answer
) {
}
