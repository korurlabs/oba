package com.korur.oba.apps.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;

/**
 * Request payload used to create a space. The creator is always named on it;
 * the lists of members and organization groups are required and may be empty.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-25
 */
@Schema(description = "Chat space create request")
public record ChatSpaceCreateRequest(

        @Schema(description = "Space name, stored trimmed; two spaces may share a name",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Engineering")
        @NotBlank(message = "Name is required")
        @Size(max = ChatConstant.MAX_SPACE_NAME_LENGTH, message = "Name must be at most 80 characters")
        String name,

        @Schema(description = "Users named on the space besides the creator; ACTIVE members of the organization "
                + "who may open Chat; may be empty",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f\"]")
        @NotNull(message = "Member IDs are required")
        @Size(max = ChatConstant.MAX_CHANNEL_MEMBERS_PER_REQUEST, message = "At most 200 members per request")
        List<@NotNull UUID> memberIds,

        @Schema(description = "Live organization groups of the organization whose members read the space; "
                + "may be empty; at most 50 per space",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b\"]")
        @NotNull(message = "Group IDs are required")
        @Size(max = ChatConstant.MAX_SPACE_ORGANIZATION_GROUPS_PER_REQUEST, message = "At most 200 groups per request")
        List<@NotNull UUID> groupIds
) {
}
