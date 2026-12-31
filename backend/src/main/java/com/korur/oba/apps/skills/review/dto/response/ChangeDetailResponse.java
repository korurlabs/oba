package com.korur.oba.apps.skills.review.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.version.dto.response.VersionResponse;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * A change for its review screen: the change, the rules it breaks now and what the caller may do.
 */
@Builder
@Schema(description = "A change for its review screen: the change, the rules it breaks now and what the caller may do")
public record ChangeDetailResponse(
        @Schema(description = "The version, with its pack or project, status, source, proposer and reason")
        VersionResponse version,

        @Schema(description = "Least role that may approve it: OWNER for an executable change, otherwise ADMIN", example = "OWNER")
        OrganizationMemberRole requiredRole,

        @Schema(description = "Reviews, oldest first")
        List<ReviewResponse> reviews,

        @Schema(description = "Rules the version breaks in the repositories that compose its owner, as a submit or an "
                + "approval would check them now; empty when it may pass. Given for a version in review, and for a draft "
                + "when the caller proposed it; null otherwise",
                nullable = true)
        List<Violation> violations,

        @Schema(description = "Whether the caller may approve it now", example = "true")
        Boolean canApprove,

        @Schema(description = "Whether the caller may reject it or comment on it now", example = "true")
        Boolean canReview,

        /**
         * Purpose:
         * How many repositories compose the version's pack, so the review screen shows how far the
         * change reaches before someone approves it.
         *
         * Bigger picture:
         * Counted as {@link ChangeResponse#repositoryCount} counts it for the changes list, through
         * {@link com.korur.oba.apps.skills.release.service.ReleaseQueryService#countComposingRepositories},
         * so the list and the opened change show the same number.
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
        Integer repositoryCount
) {
}
