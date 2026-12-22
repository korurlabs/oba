package com.korur.oba.shrine.mention.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Names one mentioned item to resolve: its type and its id.
 *
 * Bigger picture:
 * The element of {@link MentionResolveRequest}. Two keys with the same type and id are equal, so an item that a
 * text mentions more than once can be recognised as one item.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param type the kind of the mentioned item
 * @param id   the id of the mentioned item within its type
 */
@Schema(description = "The type and id of one mentioned item")
public record MentionKeyRequest(

        // The kind of the item; an id alone does not say which kind of entity it belongs to.
        @Schema(description = "Kind of the mentioned item", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "USER")
        @NotNull(message = MentionConstant.TYPE_REQUIRED_MESSAGE)
        MentionEntityType type,

        // The id of the item within its type.
        @Schema(description = "Id of the mentioned item", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "6b0e2f4a-1c3d-4e5f-8a9b-0c1d2e3f4a5b")
        @NotNull(message = MentionConstant.ID_REQUIRED_MESSAGE)
        UUID id
) {
}
