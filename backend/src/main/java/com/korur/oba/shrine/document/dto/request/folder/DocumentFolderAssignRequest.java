package com.korur.oba.shrine.document.dto.request.folder;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The folder a document is filed in.
 *
 * @param folderId the folder to file it in; null files it at the root of the library
 */
@Schema(description = "The folder a document is filed in")
public record DocumentFolderAssignRequest(

        @Schema(description = "Folder to file the document in; empty files it at the root of the library",
                nullable = true, example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID folderId
) {
}
