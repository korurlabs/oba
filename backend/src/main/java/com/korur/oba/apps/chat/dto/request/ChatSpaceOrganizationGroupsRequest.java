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
 * Request payload used to assign organization groups to a chat space. Every
 * member a group reaches reads the space; groups assigned already stay.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 * @param groupIds the organization groups to assign, live groups of the organization, none null
 */
@Schema(description = "Chat space organization groups request")
public record ChatSpaceOrganizationGroupsRequest(

        @Schema(description = "Organization groups to assign; live groups of the organization, none null",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b\"]")
        @NotEmpty(message = "At least one group is required")
        @Size(max = ChatConstant.MAX_SPACE_ORGANIZATION_GROUPS_PER_REQUEST, message = "At most 200 groups per request")
        List<@NotNull UUID> groupIds
) {
}
