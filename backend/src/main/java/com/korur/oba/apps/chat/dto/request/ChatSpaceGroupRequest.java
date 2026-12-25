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
 * Request payload used to create a group (section) of a chat space. A
 * rename also sends the version it is based on, so it has its own request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-25
 */
@Schema(description = "Chat space group create request")
public record ChatSpaceGroupRequest(

        @Schema(description = "Group name, stored trimmed; two groups may share a name",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Projects")
        @NotBlank(message = "Name is required")
        @Size(max = ChatConstant.MAX_SPACE_NAME_LENGTH, message = "Name must be at most 80 characters")
        String name
) {
}
