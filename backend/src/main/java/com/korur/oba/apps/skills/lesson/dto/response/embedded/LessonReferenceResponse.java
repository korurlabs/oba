package com.korur.oba.apps.skills.lesson.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.enums.UserKind;

@Builder
@Schema(description = "A repository or user a lesson names")
public record LessonReferenceResponse(
        @Schema(description = "Id", example = "3f2a1b4c-5d6e-4f70-8a9b-0c1d2e3f4a5b")
        UUID id,

        @Schema(description = "Display name, which a user who left keeps; null when the repository is gone or no user "
                + "has the id", nullable = true, example = "village")
        String name,

        /**
         * Whether a referenced user is a person or an agent, as a {@link UserKind}; null when the reference
         * names a repository, or an id with no user. A user who left keeps the kind.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "For a user: whether it is a person or an agent, also for one who left; null for a "
                + "repository, or an id with no user", nullable = true, example = "HUMAN")
        UserKind userKind
) {
}
