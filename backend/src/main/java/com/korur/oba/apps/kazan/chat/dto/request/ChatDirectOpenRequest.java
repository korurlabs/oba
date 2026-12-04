package com.korur.oba.apps.kazan.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Request payload used to open the direct message with one other person. The
 * conversation of a pair is created once; opening it again returns it.
 */
@Schema(description = "Open direct message request")
public record ChatDirectOpenRequest(

        @Schema(description = "The other person; an ACTIVE member of the organization, not an agent and not the "
                + "caller", requiredMode = Schema.RequiredMode.REQUIRED, example = "6a7b8c9d-0e1f-4a2b-8c3d-4e5f6a7b8c9d")
        @NotNull(message = "User ID is required")
        UUID userId
) {
}
