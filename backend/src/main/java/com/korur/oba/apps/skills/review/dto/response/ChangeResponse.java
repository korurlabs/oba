package com.korur.oba.apps.skills.review.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * One row of the changes list: a version with the role its approval needs and its reviews.
 */
@Builder
@Schema(description = "A change: a version with the role its approval needs and its reviews")
public record ChangeResponse(
        @Schema(description = "The version, with its pack or project, status, source, proposer and reason")
        VersionResponse version,

        @Schema(description = "Least role that may approve it: OWNER for an executable change, otherwise ADMIN", example = "ADMIN")
        OrganizationMemberRole requiredRole,

        @Schema(description = "Reviews, oldest first")
        List<ReviewResponse> reviews,

        /**
         * Purpose:
         * How many repositories compose the version's pack, so the changes list shows how far a
         * change reaches.
         *
         * Bigger picture:
         * Counted for a whole page at once by
         * {@link com.korur.oba.apps.skills.release.service.ReleaseQueryService#countComposingRepositories};
         * the opened change carries the same count in {@link ChangeDetailResponse#repositoryCount}.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Repositories that compose the version's pack now: those that list the pack or one of "
                + "its descendants, or every active repository when one of them is required. Counted as the "
                + "repositories stand today, so for an older version it can differ from the releases it made",
                example = "4")
        int repositoryCount
) {
}
