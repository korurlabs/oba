package com.korur.oba.apps.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;

/**
 * Full update of a group (section) of a chat space: its name, with the
 * version the client read. A stale version is refused with 409, so an admin
 * who renames from an old copy does not overwrite a newer name.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 * @param name    the new name, stored trimmed
 * @param version the version the client read
 */
@Schema(description = "Chat space group update request")
public record ChatSpaceGroupUpdateRequest(

        @Schema(description = "Group name, stored trimmed; two groups may share a name",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Projects")
        @NotBlank(message = "Name is required")
        @Size(max = ChatConstant.MAX_SPACE_NAME_LENGTH, message = "Name must be at most 80 characters")
        String name,

        // The version the client read; a missing one is refused with 422, any other than the stored one with 409.
        @Schema(description = "The group version the change is based on",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "3")
        @NotNull(message = "Version is required")
        Long version
) {
}
