package com.korur.oba.apps.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;

/**
 * Full update of a space: its name. Members have their own endpoints.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Schema(description = "Chat space update request")
public record ChatSpaceUpdateRequest(

        @Schema(description = "Space name, stored trimmed; two spaces may share a name",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Engineering")
        @NotBlank(message = "Name is required")
        @Size(max = ChatConstant.MAX_SPACE_NAME_LENGTH, message = "Name must be at most 80 characters")
        String name
) {
}
