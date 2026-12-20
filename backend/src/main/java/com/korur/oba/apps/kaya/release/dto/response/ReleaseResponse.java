package com.korur.oba.apps.kaya.release.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * One signed release of a repository in a list, without its signature or delivered paths.
 */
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

        @Schema(description = "Id of the signing key", example = "kaya-2026-10")
        String keyId,

        @Schema(description = "Number of delivered paths", example = "42")
        int fileCount,

        @Schema(description = "When the release was created, as signed")
        Instant createdAt,

        /**
         * The pack of {@link #causeVersionId}, so the releases page names what changed without a
         * lookup of its own. Read for a whole page at once by
         * {@link com.korur.oba.apps.kaya.release.service.ReleaseQueryService#getReleaseResponses}.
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
         * The name of {@link #causePackId}, kept for a pack deleted since the release.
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
         * The number of {@link #causeVersionId} within its pack, so the page can say "backend 7"
         * instead of an id.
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
         * The person who proposed {@link #causeVersionId}. A release records neither what started
         * it (an approval, a seed, a pack order or required change) nor who started it, so the
         * proposer of its cause version is the closest person the data holds.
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
         * The display name of {@link #causeVersionProposedBy}, read with the other names of the page.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Display name of the cause version's proposer; null where causeVersionProposedBy is null "
                + "or the user no longer exists", nullable = true, example = "Ada Lovelace")
        String causeVersionProposedByName
) {

    /**
     * The same release with what its cause version records: the pack, the number and the proposer.
     * The release row holds only the cause version's id, so the list reads the rest for a whole
     * page at once.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packId         the pack of the cause version
     * @param packName       the name of that pack
     * @param versionNumber  the number of the cause version
     * @param proposedBy     the proposer of the cause version
     * @param proposedByName the proposer's display name; null when the user no longer exists
     * @return the release with its cause filled in
     */
    public ReleaseResponse withCause(UUID packId, String packName, Integer versionNumber, UUID proposedBy,
                                     String proposedByName) {
        return new ReleaseResponse(id, repositoryId, number, causeVersionId, manifestSha256, keyId, fileCount, createdAt,
                packId, packName, versionNumber, proposedBy, proposedByName);
    }
}
