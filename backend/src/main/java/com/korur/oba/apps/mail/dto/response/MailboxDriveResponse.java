package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

/**
 * The document a file of a mail was saved as.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Save to Drive response")
public record MailboxDriveResponse(

        @Schema(description = "The document in Drive", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "5d4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a")
        UUID documentId
) {
}
