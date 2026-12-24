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
import java.util.UUID;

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

        @Schema(description = "Made by the client once per mail to send. A mail with the same id is sent only once, "
                + "however often the request arrives",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull UUID sendId,

        @Schema(description = "The text", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 200_000) String text,

        @Schema(description = "Its files", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(max = 20) List<@NotNull @Valid MailboxFileRequest> attachments
) {
}
