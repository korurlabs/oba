package com.korur.oba.apps.mail.dto.request;

// 1. Framework-level
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A file to attach: one that was uploaded, or one of a draft being continued.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Schema(description = "Mail attachment request")
public record MailboxFileRequest(

        @Schema(description = "The id the upload or the draft gave it", example = "bq7f2",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Pattern(regexp = "[A-Za-z0-9_-]{1,255}") String id,

        @Schema(description = "Its name", example = "offer.pdf", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank @Size(max = 200) String name,

        @Schema(description = "Its type", example = "application/pdf", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotNull @Size(max = 127) @Pattern(regexp = "[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+") String contentType
) {
}
