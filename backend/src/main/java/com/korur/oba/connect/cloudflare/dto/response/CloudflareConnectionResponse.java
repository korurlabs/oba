package com.korur.oba.connect.cloudflare.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Response payload for an organization's Cloudflare connection: the Access application it trusts and the
 * version the next update is based on.
 */
@Builder
@Schema(description = "Cloudflare connection response")
public record CloudflareConnectionResponse(
        @Schema(description = "Connection id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID id,

        @Schema(description = "Access team domain", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "korur.cloudflareaccess.com")
        String teamDomain,

        @Schema(description = "AUD tag of the Access application", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "4714c1358e65fe4b408ad6d432a5f878f08194bdb4752441fd56faefa9b2b6f2")
        String audTag,

        @Schema(description = "Version to send with the next update", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "0")
        long version,

        @Schema(description = "Creation timestamp", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-24T09:30:00Z")
        Instant createdAt,

        @Schema(description = "Last update timestamp", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-24T09:30:00Z")
        Instant updatedAt
) {
}
