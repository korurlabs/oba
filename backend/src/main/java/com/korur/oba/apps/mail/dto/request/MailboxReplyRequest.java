package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

/**
 * A reply to a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail reply request")
public record MailboxReplyRequest(

        @Schema(description = "The text", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 200_000) String text,

        @Schema(description = "Its files", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(max = 20) List<@NotNull @Valid MailboxFileRequest> attachments
) {
}
