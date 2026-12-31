package com.korur.oba.apps.skills.version.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.version.enums.VersionSource;
import com.korur.oba.apps.skills.version.enums.VersionStatus;

/**
 * A {@link com.korur.oba.apps.skills.version.entity.Version} without its files, as the draft and
 * restore endpoints and the version list answer it.
 */
@Builder
@Schema(description = "A version of a pack, without its files")
public record VersionResponse(
        @Schema(description = "Version id", example = "6b0e2f4a-1c3d-4e5f-8a9b-0c1d2e3f4a5b")
        UUID id,

        @Schema(description = "Pack the version belongs to", example = "2c3d4e5f-6a7b-4c8d-9e0f-1a2b3c4d5e6f")
        UUID packId,

        @Schema(description = "Version number within its pack, from 1", example = "7")
        Integer number,

        @Schema(description = "Status", example = "APPROVED")
        VersionStatus status,

        @Schema(description = "Version this one was derived from; null for a first version", nullable = true)
        UUID baseVersionId,

        @Schema(description = "User who proposed the version", example = "4e5f6a7b-8c9d-4e0f-a1b2-c3d4e5f6a7b8")
        UUID proposedBy,

        @Schema(description = "Where the version came from", example = "MANUAL")
        VersionSource source,

        @Schema(description = "Reason given on submit", nullable = true, example = "Allow the oba CLI in every repository")
        String reason,

        @Schema(description = "Whether the change touches hooks, permissions or executable files", example = "false")
        Boolean executableChange,

        @Schema(description = "SHA-256 of the version's manifest; null for a draft", nullable = true)
        String manifestSha256,

        @Schema(description = "When the version was submitted for review", nullable = true)
        Instant submittedAt,

        @Schema(description = "When the version was approved or rejected", nullable = true)
        Instant decidedAt,

        @Schema(description = "When the version was created")
        Instant createdAt,

        @Schema(description = "When the version was last changed")
        Instant updatedAt,

        /**
         * Purpose:
         * The display name of {@link #proposedBy}, so the changes and pack history pages name the
         * proposer without a lookup of their own.
         *
         * Bigger picture:
         * Read for a whole page at once by
         * {@link com.korur.oba.apps.skills.version.mapper.VersionMapper#toResponses}, which every
         * version list of {@link com.korur.oba.apps.skills.version.service.VersionQueryService} goes
         * through. A proposer who left the platform keeps the name, and the proposer always exists,
         * so the name is always set.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Display name of the proposer: first and last name, or the email while the profile has "
                + "no name; a proposer who left the platform keeps it", example = "Ada Lovelace")
        String proposedByName,

        /**
         * Purpose:
         * The reviewer whose APPROVE {@link com.korur.oba.apps.skills.review.entity.Review} approved the
         * version, so a page can say who let the change through.
         *
         * Bigger picture:
         * A version records no approver of its own, so the version domain leaves this empty and the
         * review domain fills it with
         * {@link com.korur.oba.apps.skills.review.mapper.ReviewMapper#toApprovedVersion}.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "User who approved the version; null while it is not approved, and for a version "
                + "approved without a review, such as an imported seed", nullable = true,
                example = "5f6a7b8c-9d0e-4f1a-b2c3-d4e5f6a7b8c9")
        UUID approvedBy,

        /**
         * Purpose:
         * The display name of {@link #approvedBy}, so a page names the approver without a lookup of
         * its own.
         *
         * Bigger picture:
         * Read with the reviewers' names of the same page, an approver who left the platform included,
         * and set together with {@link #approvedBy} by
         * {@link com.korur.oba.apps.skills.review.mapper.ReviewMapper#toApprovedVersion}.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Display name of the approver; null when approvedBy is null. An approver who left the "
                + "platform keeps it", nullable = true, example = "Grace Hopper")
        String approvedByName,

        /**
         * Purpose:
         * The number of the version this one was derived from, so a page can say "based on 6"
         * without loading the base.
         *
         * Bigger picture:
         * Read for a whole page at once with the proposers' names: the version query service reads
         * the base versions in one query and hands their numbers to
         * {@link com.korur.oba.apps.skills.version.mapper.VersionMapper#toResponses}.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Number of the version this one was derived from; null for a first version",
                nullable = true, example = "6")
        Integer baseVersionNumber
) {
}
