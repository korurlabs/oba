package com.korur.oba.apps.skills.machine.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineAccountEmbeddedResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineTokenEmbeddedResponse;
import com.korur.oba.apps.skills.machine.dto.response.embedded.MachineUsageResponse;
import com.korur.oba.apps.skills.machine.enums.MachineStatus;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;

@Builder
@Schema(description = "A machine: one Claude Code installation on one computer of a user")
public record MachineResponse(
        @Schema(description = "Machine id")
        UUID id,

        @Schema(description = "User that owns the machine")
        UUID userId,

        @Schema(description = "Display name of the user", example = "Ada Lovelace")
        String userDisplayName,

        @Schema(description = "Whether the user is a person or an agent", example = "HUMAN")
        UserKind userKind,

        /**
         * Purpose:
         * The {@link OrganizationMemberStatus} of the owning user in this organization; null when the user is no
         * longer a member.
         *
         * Bigger picture:
         * The machine list marks a machine of a disabled or removed member. It is never the user's platform-wide
         * status, which would tell members about the user's other organizations.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Membership status of the owning user in this organization; null when the user is no "
                + "longer a member", nullable = true, example = "ACTIVE")
        OrganizationMemberStatus memberStatus,

        @Schema(description = "Display label of the machine", example = "ada-macbook")
        String machineName,

        @Schema(description = "Claude Code version last reported; null shows \"Not reported\"", nullable = true, example = "2.3.1")
        String claudeCodeVersion,

        @Schema(description = "Account last reported; null shows \"Not reported\"", nullable = true)
        MachineAccountEmbeddedResponse account,

        @Schema(description = "Status", example = "ACTIVE")
        MachineStatus status,

        @Schema(description = "When a recorder of this machine was last seen", nullable = true)
        Instant lastSeenAt,

        @Schema(description = "The live token; null when the machine has none", nullable = true)
        MachineTokenEmbeddedResponse token,

        @Schema(description = "Usage limits of the machine's Claude subscription")
        MachineUsageResponse usage,

        @Schema(description = "Sessions the machine recorded; null when the session is not yours to read, "
                + "that is a machine of another user than you or an agent you own, unless you are ADMIN or OWNER",
                example = "42", nullable = true)
        Long sessionCount,

        @Schema(description = "When the machine was registered")
        Instant createdAt,

        @Schema(description = "When the machine last changed")
        Instant updatedAt
) {
}
