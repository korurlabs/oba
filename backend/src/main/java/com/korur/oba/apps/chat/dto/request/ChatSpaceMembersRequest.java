package com.korur.oba.apps.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;

/**
 * Request payload used to name users on a space. Users named already stay as
 * they are. A null ID is refused here, as on the create of a space, so it
 * never reaches the membership lookup.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Schema(description = "Chat space members request")
public record ChatSpaceMembersRequest(

        @Schema(description = "Users to name on the space; ACTIVE members of the organization who may open Chat, "
                + "agents included",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f\"]")
        @NotEmpty(message = "At least one user is required")
        @Size(max = ChatConstant.MAX_CHANNEL_MEMBERS_PER_REQUEST, message = "At most 200 members per request")
        List<@NotNull UUID> userIds
) {
}
