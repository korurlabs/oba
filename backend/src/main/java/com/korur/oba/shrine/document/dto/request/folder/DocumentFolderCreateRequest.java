package com.korur.oba.shrine.document.dto.request.folder;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.document.constant.folder.DocumentFolderConstant;

/**
 * Purpose:
 * Carries the name and the optional parent of a new document folder.
 *
 * Bigger picture:
 * The body of a folder create; without a parent the folder sits at the root of the library.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-11
 * @updated 2026-12-11
 * @param name     the name, trimmed by the service
 * @param parentId the folder to create it in; null for the root
 */
@Schema(description = "A new document folder; at the root of the library when parentId is empty")
public record DocumentFolderCreateRequest(

        @NotBlank(message = DocumentFolderConstant.NAME_REQUIRED_MESSAGE)
        @Size(max = DocumentFolderConstant.NAME_MAX_LENGTH, message = DocumentFolderConstant.NAME_SIZE_MESSAGE)
        @Pattern(regexp = DocumentFolderConstant.NAME_PATTERN, message = DocumentFolderConstant.NAME_PATTERN_MESSAGE)
        @Schema(description = "Name without a slash or backslash, unique among the siblings with case ignored",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = DocumentFolderConstant.NAME_MAX_LENGTH,
                example = "Contracts")
        String name,

        @Schema(description = "Folder to create it in; empty for the root of the library", nullable = true,
                example = "9a8b7c6d-5e4f-4a3b-8c2d-1e0f9a8b7c6d")
        UUID parentId
) {
}
