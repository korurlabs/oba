package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

/**
 * Whom an answer to everybody goes to, so the user sees them before it is sent.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
@Builder
@Schema(description = "Mail reply to all response")
public record MailboxReplyAllResponse(

        @Schema(description = "The people in To", requiredMode = Schema.RequiredMode.REQUIRED)
        List<MailboxContactResponse> to,

        @Schema(description = "The people in Cc; none when it is empty", requiredMode = Schema.RequiredMode.REQUIRED)
        List<MailboxContactResponse> cc
) {
}
