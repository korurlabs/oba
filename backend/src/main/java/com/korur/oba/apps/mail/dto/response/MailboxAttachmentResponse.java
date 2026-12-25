package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * A file of a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Mail attachment response")
public record MailboxAttachmentResponse(

        @Schema(description = "The file's id within the mail", example = "Gaaaaab",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String id,

        @Schema(description = "Its name", example = "offer.pdf", requiredMode = Schema.RequiredMode.REQUIRED)
        String name,

        @Schema(description = "Its type as the sender gave it, to choose an icon by; the download ignores it",
                example = "application/pdf", requiredMode = Schema.RequiredMode.REQUIRED)
        String contentType,

        @Schema(description = "Its size in bytes", example = "48213", requiredMode = Schema.RequiredMode.REQUIRED)
        long size
) {
}
