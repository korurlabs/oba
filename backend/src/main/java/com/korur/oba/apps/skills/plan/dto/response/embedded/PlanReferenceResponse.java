package com.korur.oba.apps.skills.plan.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;

@Builder
@Schema(description = "A repository, pack, user or reviewer a plan names, with its display name")
public record PlanReferenceResponse(
        @Schema(description = "Id", example = "0b8e5f4a-6c2d-4b9e-8a1f-7d3c2b1a0e9f")
        UUID id,

        @Schema(description = "Display name, which a user who left keeps; null when the repository or pack is gone or "
                + "no user has the id", nullable = true, example = "village")
        String name,

        /**
         * Purpose:
         * Whether a referenced user is a person or an agent, as a {@link UserKind}; null when the reference
         * names a repository or a pack, or an id with no user.
         *
         * Bigger picture:
         * The plans list, its filters and a plan's page mark the agents among the users and reviewers they name,
         * so a reader tells an agent's plan or feedback from a person's. The plan mapper reads the kind through
         * {@link com.korur.oba.apps.skills.identity.service.SkillsUserQueryService#getKinds}, deleted users included,
         * so a user who left keeps the kind.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "For a user or reviewer: whether it is a person or an agent, also for one who left; null "
                + "for a repository or a pack, or an id with no user", nullable = true, example = "HUMAN")
        UserKind userKind
) {
}
