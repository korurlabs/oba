package com.korur.oba.shrine.document.dto.request.folder;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.document.constant.folder.DocumentFolderConstant;

/**
 * The new name of a folder.
 *
 * @param name the name, trimmed by the service
 */
@Schema(description = "The new name of a document folder")
public record DocumentFolderRenameRequest(

        @NotBlank(message = DocumentFolderConstant.NAME_REQUIRED_MESSAGE)
        @Size(max = DocumentFolderConstant.NAME_MAX_LENGTH, message = DocumentFolderConstant.NAME_SIZE_MESSAGE)
        @Pattern(regexp = DocumentFolderConstant.NAME_PATTERN, message = DocumentFolderConstant.NAME_PATTERN_MESSAGE)
        @Schema(description = "Name without a slash or backslash, unique among the siblings with case ignored",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = DocumentFolderConstant.NAME_MAX_LENGTH,
                example = "Signed contracts")
        String name
) {
}
