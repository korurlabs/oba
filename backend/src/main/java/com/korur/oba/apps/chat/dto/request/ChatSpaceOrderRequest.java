package com.korur.oba.apps.chat.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.constant.ChatConstant;

/**
 * Request payload used to set the organization's shared space order. It
 * names every live space exactly once, so an order built from an old list is
 * refused rather than dropping a space.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-23
 * @updated 2026-12-24
 * @param spaceIds every live space of the organization, first on top
 */
@Schema(description = "Chat space order request")
public record ChatSpaceOrderRequest(

        @Schema(description = "Every live space of the organization, first on top",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "[\"3f6c2a1e-8b4d-4c9a-9e2f-1a7b5c3d9e01\"]")
        @NotNull(message = "Space IDs are required")
        @Size(max = ChatConstant.MAX_SPACES_PER_ORGANIZATION, message = "At most 50 spaces")
        List<@NotNull UUID> spaceIds
) {
}
