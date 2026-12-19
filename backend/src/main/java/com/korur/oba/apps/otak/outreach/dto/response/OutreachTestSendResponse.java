package com.korur.oba.apps.otak.outreach.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * One test send of an outreach: what the mail looked like when it went to an internal address.
 */
@Builder
@Schema(description = "Test send of an outreach")
public record OutreachTestSendResponse(

        @Schema(description = "Test send id", example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID id,

        @Schema(description = "Outreach the test was sent for", example = "6c7d8e9f-0a1b-4c2d-8e3f-4a5b6c7d8e9f")
        UUID outreachId,

        @Schema(description = "Internal address the test went to", example = "merthan@korur.example")
        String sentTo,

        @Schema(description = "Moment the test went out", example = "2026-12-19T10:15:00Z")
        Instant sentAt,

        @Schema(description = "Mail sender the test went out from; null once that sender is deleted",
                nullable = true, example = "3e4f5a6b-7c8d-4e9f-8a0b-1c2d3e4f5a6b")
        UUID mailSenderId,

        @Schema(description = "Address the test went out from", nullable = true, example = "sales@korur.example")
        String mailSenderAddress,

        @Schema(description = "Subject of the mail as it was sent", example = "Uw beveiliging, ons werk")
        String subject,

        @Schema(description = "Plain-text body of the mail as it was sent", example = "Beste Jan, ...")
        String body,

        @Schema(description = "Names of the attached files in upload order, signature pictures excluded",
                example = "[\"Offerte.pdf\"]")
        List<String> attachmentNames
) {
}
