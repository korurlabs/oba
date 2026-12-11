package com.korur.oba.shrine.document.dto.request.folder;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The new parent of a folder.
 *
 * @param parentId the folder to move it into; null moves it to the root of the library
 */
@Schema(description = "The new parent of a document folder")
public record DocumentFolderMoveRequest(

        @Schema(description = "Folder to move it into; empty moves it to the root of the library", nullable = true,
                example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID parentId
) {
}
