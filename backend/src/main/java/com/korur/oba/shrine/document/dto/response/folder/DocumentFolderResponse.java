package com.korur.oba.shrine.document.dto.response.folder;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.dto.response.document.embedded.DocumentUserEmbeddedResponse;

/**
 * Purpose:
 * One folder of the organization's document library, as the folder rows, the breadcrumb and
 * the folder picker show it.
 *
 * Bigger picture:
 * The list is flat; the client builds the tree from parentId, so one response shape serves
 * every view of the library.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 * @param id           the folder id
 * @param parentId      the folder above it; null at the root of the library
 * @param name          the name, unique among its siblings, case ignored
 * @param documentCount the documents filed directly in it, subfolders not counted
 * @param updatedBy     the user who created, renamed or moved it last
 * @param updatedAt     when it was created, renamed or moved last
 */
@Builder
@Schema(description = "A folder of the organization's document library")
public record DocumentFolderResponse(

        @Schema(description = "Folder id", example = "3f1c2b4a-7d8e-4f90-a1b2-c3d4e5f6a7b8")
        UUID id,

        @Schema(description = "Folder above this one; null at the root of the library", nullable = true,
                example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID parentId,

        @Schema(description = "Name, unique among its siblings with case ignored", example = "Contracts")
        String name,

        @Schema(description = "Documents filed directly in the folder, subfolders not counted", example = "12")
        long documentCount,

        @Schema(description = "User who created, renamed or moved the folder last")
        DocumentUserEmbeddedResponse updatedBy,

        @Schema(description = "When the folder was created, renamed or moved last",
                example = "2026-12-11T09:30:00Z")
        Instant updatedAt
) {
}
