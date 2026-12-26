package com.korur.oba.apps.mail.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

/**
 * Where a file of a mail is saved in Drive.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Save to Drive request")
public record MailboxDriveRequest(

        @Schema(description = "The folder; null for the root of the library", nullable = true,
                example = "5d4c3b2a-1f0e-4d9c-8b7a-6f5e4d3c2b1a")
        UUID folderId
) {
}
