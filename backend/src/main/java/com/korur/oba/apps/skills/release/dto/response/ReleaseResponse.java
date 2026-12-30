package com.korur.oba.apps.skills.release.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * One signed release of a repository in a list, without its signature or delivered paths.
 */
@Builder
@Schema(description = "A signed release of a repository")
public record ReleaseResponse(
        @Schema(description = "Release id", example = "3e4f5a6b-7c8d-4e9f-0a1b-2c3d4e5f6a7b")
        UUID id,

        @Schema(description = "The repository", example = "4f5a6b7c-8d9e-4f0a-1b2c-3d4e5f6a7b8c")
        UUID repositoryId,

        @Schema(description = "Release number, growing per repository from 1", example = "7")
        Integer number,

        @Schema(description = "The approved version that led to the release", example = "2c3d4e5f-6a7b-4c8d-9e0f-1a2b3c4d5e6f")
        UUID causeVersionId,

        @Schema(description = "SHA-256 of the signed document",
                example = "9f86d081884c7d659a2feaa0c55ad015a3bf4f1b2b0b822cd15d6c15b0f00a08")
        String manifestSha256,

        @Schema(description = "Id of the signing key", example = "skills-2026-10")
        String keyId,

        @Schema(description = "Number of delivered paths", example = "42")
        int fileCount,

        @Schema(description = "When the release was created, as signed")
        Instant createdAt,

        /**
         * Purpose:
         * The pack of {@link #causeVersionId}, so the releases page names what changed without a lookup
         * of its own.
         *
         * Bigger picture:
         * Read for a whole page at once by
         * {@link com.korur.oba.apps.skills.release.service.ReleaseQueryService#getReleaseResponses},
         * together with the other cause fields. Filled by
         * {@link com.korur.oba.apps.skills.release.mapper.ReleaseMapper#toResponses} for the releases page
         * and the result of a review; a release embedded in a repository or repository-pack response
         * leaves it null.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Pack of the cause version. Filled on the release list and on a review result; null where "
                + "a release is embedded in a repository or repository-pack response", nullable = true,
                example = "8a9b0c1d-2e3f-4a5b-6c7d-8e9f0a1b2c3d")
        UUID causePackId,

        /**
         * Purpose:
         * The name of {@link #causePackId}, kept for a pack deleted since the release, so an old release
         * still says what it shipped.
         *
         * Bigger picture:
         * Filled by {@link com.korur.oba.apps.skills.release.mapper.ReleaseMapper#toResponses} for the
         * releases page and the result of a review; a release embedded in a repository or repository-pack
         * response leaves it null.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Name of the cause version's pack, also for a pack deleted since; null where causePackId "
                + "is null", nullable = true, example = "backend")
        String causePackName,

        /**
         * Purpose:
         * The number of {@link #causeVersionId} within its pack, so the page can say "backend 7" instead
         * of an id.
         *
         * Bigger picture:
         * Filled by {@link com.korur.oba.apps.skills.release.mapper.ReleaseMapper#toResponses} for the
         * releases page and the result of a review; a release embedded in a repository or repository-pack
         * response leaves it null.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Number of the cause version within its pack; null where causePackId is null",
                nullable = true, example = "7")
        Integer causeVersionNumber,

        /**
         * Purpose:
         * The person who proposed {@link #causeVersionId}. A release records neither what started it (an
         * approval, a seed, a pack order or required change) nor who started it, so the proposer of its
         * cause version is the closest person the data holds.
         *
         * Bigger picture:
         * Filled by {@link com.korur.oba.apps.skills.release.mapper.ReleaseMapper#toResponses} for the
         * releases page and the result of a review; a release embedded in a repository or repository-pack
         * response leaves it null.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Proposer of the cause version. Not who made the release: a release made by a pack order "
                + "change rests on an older version, whose proposer did not make it. Null where causePackId is null",
                nullable = true, example = "5f6a7b8c-9d0e-4f1a-b2c3-d4e5f6a7b8c9")
        UUID causeVersionProposedBy,

        /**
         * Purpose:
         * The display name of {@link #causeVersionProposedBy}, so the page names the person without a
         * lookup of its own.
         *
         * Bigger picture:
         * The proposers of a whole page are named in one lookup, a proposer who left the platform
         * included, so the names cost no query per release. Filled by
         * {@link com.korur.oba.apps.skills.release.mapper.ReleaseMapper#toResponses} for the releases page
         * and the result of a review; a release embedded in a repository or repository-pack response
         * leaves it null.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Display name of the cause version's proposer; null where causeVersionProposedBy is "
                + "null. A proposer who left the platform keeps it", nullable = true, example = "Ada Lovelace")
        String causeVersionProposedByName
) {
}
