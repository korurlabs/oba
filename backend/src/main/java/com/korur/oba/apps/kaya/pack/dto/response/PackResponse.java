package com.korur.oba.apps.kaya.pack.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * A pack as the scope select and the pack order show it.
 */
@Schema(description = "A pack of shared agent config of the organization")
public record PackResponse(
        @Schema(description = "Pack id", example = "2c3d4e5f-6a7b-4c8d-9e0f-1a2b3c4d5e6f")
        UUID id,

        @Schema(description = "Name, unique among the organization's packs", example = "family-java")
        String name,

        @Schema(description = "What the pack is for, plain text; null for none", nullable = true,
                example = "Java conventions shared by every backend repository")
        String description,

        @Schema(description = "The parent pack; null for a root pack", nullable = true,
                example = "1b2c3d4e-5f60-4718-9a0b-1c2d3e4f5a6b")
        UUID parentPackId,

        @Schema(description = "The approved version the pack delivers; null until a first version is approved",
                nullable = true, example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID currentVersionId,

        @Schema(description = "Whether every repository of the organization composes the pack, ahead of its own packs",
                example = "false")
        boolean required,

        @Schema(description = "The distinct folders the pack is mounted in, in any repository of the organization, so "
                + "the editor can check its rules against them; empty for a pack only composed at repository roots",
                example = "[\"projects/kagi\"]")
        List<String> mountPaths,

        @Schema(description = "When the pack was created", example = "2026-10-23T09:15:00Z")
        Instant createdAt,

        @Schema(description = "When the pack was last changed", example = "2026-10-23T09:15:00Z")
        Instant updatedAt,

        @Schema(description = "When the pack was deleted; null while it is in use. A deleted pack is kept as history and "
                + "is not listed", nullable = true, example = "2026-12-05T10:00:00Z")
        Instant deletedAt,

        /**
         * When the pack's content last changed: the decision time of {@link #currentVersionId}, so the
         * config list can show it without loading the version. {@link #updatedAt} also moves on a
         * rename, so it does not say when the content changed. Filled by
         * {@link com.korur.oba.apps.kaya.release.service.RepositoryPackQueryService#getPacksWithMountPaths}.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "When the current version was approved, or imported for a seed. Filled on the pack list; "
                + "null for a pack without an approved version and in other pack responses", nullable = true,
                example = "2026-12-18T14:02:00Z")
        Instant lastChangedAt,

        /**
         * Who made the pack's last change: the proposer of {@link #currentVersionId}.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Proposer of the current version; null where lastChangedAt is null", nullable = true,
                example = "5f6a7b8c-9d0e-4f1a-b2c3-d4e5f6a7b8c9")
        UUID lastChangedBy,

        /**
         * The display name of {@link #lastChangedBy}, read once for the whole list.
         *
         * @docType STANDARD
         * @author Kadir Kara
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Schema(description = "Display name of lastChangedBy; null where lastChangedBy is null or the user no longer "
                + "exists", nullable = true, example = "Ada Lovelace")
        String lastChangedByName
) {

    /**
     * The same pack with the folders it is mounted in, which the pack domain does not hold.
     *
     * @param folders the distinct mount folders, sorted
     * @return the pack with those folders
     */
    public PackResponse withMountPaths(List<String> folders) {
        return new PackResponse(id, name, description, parentPackId, currentVersionId, required, List.copyOf(folders), createdAt, updatedAt,
                deletedAt, lastChangedAt, lastChangedBy, lastChangedByName);
    }

    /**
     * The same pack with its last change, which the version domain holds: the pack domain cannot
     * read versions.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param changedAt     when the current version was decided
     * @param changedBy     the proposer of the current version
     * @param changedByName the proposer's display name; null when the user no longer exists
     * @return the pack with its last change
     */
    public PackResponse withLastChange(Instant changedAt, UUID changedBy, String changedByName) {
        return new PackResponse(id, name, description, parentPackId, currentVersionId, required, mountPaths, createdAt,
                updatedAt, deletedAt, changedAt, changedBy, changedByName);
    }
}
