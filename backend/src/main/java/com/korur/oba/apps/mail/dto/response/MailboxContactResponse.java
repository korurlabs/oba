package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The person or system on the other side of a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail contact response")
public record MailboxContactResponse(

        @Schema(description = "The name, or the address when the mail names nobody", example = "Selin Skills",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String name,

        @Schema(description = "The mail address; empty for a draft without a recipient", example = "selin@example.com",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String address
) {
}
