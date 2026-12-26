package com.korur.oba.apps.mail.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * How many members get their mailbox checked in the background.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Queued mail accounts")
public record MailAccountSyncResponse(

        @Schema(description = "The active members whose mailbox is checked", example = "24",
                requiredMode = Schema.RequiredMode.REQUIRED)
        int queued
) {
}
