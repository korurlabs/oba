package com.korur.oba.apps.kazan.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.chat.constant.ChatConstant;

/**
 * Request payload used to create a group chat. The caller owns it and is its
 * first member; the named users join with them.
 */
@Schema(description = "Create group chat request")
public record ChatGroupCreateRequest(

        @Schema(description = "Name of the group, trimmed; blank leaves it without one, and clients then name it "
                + "after its members", nullable = true, maxLength = ChatConstant.MAX_GROUP_NAME_LENGTH,
                example = "Release crew")
        @Size(max = ChatConstant.MAX_GROUP_NAME_LENGTH, message = "A group name allows at most 80 characters")
        String name,

        @Schema(description = "The other people, 2 to 31 of them: ACTIVE members of the organization with Kazan, "
                + "not agents; the caller is left out if named", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotEmpty(message = "At least two people are required")
        @Size(max = ChatConstant.MAX_GROUP_MEMBERS, message = "A group has at most 32 people")
        List<UUID> userIds
) {
}
