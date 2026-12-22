package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.device.dto.response.embedded.DeviceCommandErrorEmbeddedResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceOwnerEmbeddedResponse;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;

/**
 * One entry of a Mac's command history: what was asked, by whom and how far it got. The payload, the
 * result, the lock PIN and the ErrorChain itself are never part of it, because they can carry secrets of
 * the Mac; only whether the Mac reported an error and the domain and code of each error are shown.
 */
@Builder
@Schema(description = "An MDM command queued for the Mac, without its payload or result")
public record DeviceCommandResponse(

        @Schema(description = "Command id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "9e8d7c6b-5a4f-4e3d-8c2b-1a0f9e8d7c6b")
        UUID id,

        @Schema(description = "Kind of command", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "SECURITY_INFO")
        DeviceCommandRequestType requestType,

        @Schema(description = "Where the command stands", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "ACKNOWLEDGED")
        DeviceCommandStatus status,

        @Schema(description = "Person who asked for the command; null for a command Ulak queued on its own",
                nullable = true)
        DeviceOwnerEmbeddedResponse requestedBy,

        @Schema(description = "When the command was queued, ISO-8601 in UTC",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2026-12-20T09:00:00Z")
        Instant createdAt,

        @Schema(description = "When the Mac last fetched the command, ISO-8601 in UTC; null while never sent",
                nullable = true, example = "2026-12-20T09:01:00Z")
        Instant sentAt,

        @Schema(description = "When the command ended, ISO-8601 in UTC; null while open", nullable = true,
                example = "2026-12-20T09:01:05Z")
        Instant completedAt,

        @Schema(description = "Whether the Mac answered with an error", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "false")
        boolean errorReported,

        @Schema(description = "Domain and code of each error the Mac reported, in its order; empty when none "
                + "or when the stored errors cannot be read", requiredMode = Schema.RequiredMode.REQUIRED)
        List<DeviceCommandErrorEmbeddedResponse> errorCodes
) {
}
