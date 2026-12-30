package com.korur.oba.apps.skills.duty.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

@Builder
@Schema(description = "A user or repository a duty names")
public record DutyReferenceResponse(
        // Attributes
        @Schema(description = "Id", example = "3f2a1b4c-5d6e-4f70-8a9b-0c1d2e3f4a5b")
        UUID id,

        @Schema(description = "Display name, which a user who left and an archived repository keep; null when the "
                + "organization has no such user or repository", nullable = true, example = "village")
        String name
) {
}
