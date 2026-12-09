package com.korur.oba.apps.kazan.alertroute.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.constant.AlertRouteConstant;

/**
 * Request payload used to change the board, the default flag and the playbook of an alert route.
 * The system key is not part of it: it is fixed after create.
 */
@Schema(description = "Alert route update request")
public record AlertRouteUpdateRequest(

        // Board that receives the system's incident tickets.
        @Schema(description = "Board that receives the incidents", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "4d5e6f7a-8b9c-4d0e-9f1a-2b3c4d5e6f7a")
        @NotNull(message = AlertRouteConstant.BOARD_ID_REQUIRED_MESSAGE)
        UUID boardId,

        // Whether this route also receives the alerts of unmapped systems.
        @Schema(description = "Default board for unmapped systems", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "true")
        @NotNull(message = AlertRouteConstant.IS_DEFAULT_REQUIRED_MESSAGE)
        Boolean isDefault,

        // Playbook the route's incident tickets are worked by; a full update, so null clears it.
        @Schema(description = "Playbook the incidents of this route are worked by; null clears it", nullable = true,
                example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID playbookId
) {
}
