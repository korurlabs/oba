package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxKey;

/**
 * A written mail, to send or to keep as a draft. A draft may be incomplete.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Written mail request")
public record MailboxWriteRequest(

        @Schema(description = "Made by the client once per mail to send. A mail with the same id is sent only once, "
                + "however often the request arrives. Null for a draft", nullable = true)
        UUID sendId,

        @Schema(description = "The mailbox whose address it is from", example = "own",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull MailboxKey from,

        @Schema(description = "The recipient's address; may be incomplete in a draft",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(max = 320) @Pattern(regexp = "\\P{Cntrl}*") String to,

        @Schema(description = "The subject", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(max = 900) @Pattern(regexp = "\\P{Cntrl}*") String subject,

        @Schema(description = "The text", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(max = 200_000) String text,

        @Schema(description = "The draft it continues; null when it was never saved", nullable = true)
        @Size(max = 300) String draftId,

        @Schema(description = "Its files", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(max = 20) List<@NotNull @Valid MailboxFileRequest> attachments
) {
}
