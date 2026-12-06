package com.korur.oba.apps.kazan.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;

/**
 * Request payload used by a group's owner to rename it.
 */
@Schema(description = "Rename group chat request")
public record ChatGroupUpdateRequest(

        @Schema(description = "New name, trimmed; blank removes the name", nullable = true,
                maxLength = ChatConstant.MAX_GROUP_NAME_LENGTH, example = "Release crew")
        @Size(max = ChatConstant.MAX_GROUP_NAME_LENGTH, message = "A group name allows at most 80 characters")
        String name
) {
}
