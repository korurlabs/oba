package com.korur.oba.shrine.mention.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.mention.constant.MentionConstant;

/**
 * Purpose:
 * The mentioned items whose display text and link are asked for in one request.
 *
 * Bigger picture:
 * The number of items is bounded by {@link MentionConstant#RESOLVE_ITEMS_MAX_SIZE}, so one request cannot ask for
 * an unbounded number of lookups. The bound holds only where the request is validated.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param items the items to resolve, 1 to 100 as sent, before repeats are dropped
 */
@Schema(description = "The mentioned items to resolve")
public record MentionResolveRequest(

        // The size counts every item sent, so a repeated item counts each time. Each item is validated as a whole.
        @Schema(description = "Mentioned items to resolve, 1 to 100, repeats included",
                requiredMode = Schema.RequiredMode.REQUIRED,
                example = "[{\"type\": \"USER\", \"id\": \"6b0e2f4a-1c3d-4e5f-8a9b-0c1d2e3f4a5b\"}]")
        @NotNull(message = MentionConstant.ITEMS_REQUIRED_MESSAGE)
        @Size(min = MentionConstant.RESOLVE_ITEMS_MIN_SIZE, max = MentionConstant.RESOLVE_ITEMS_MAX_SIZE,
                message = MentionConstant.ITEMS_SIZE_MESSAGE)
        List<@NotNull(message = MentionConstant.ITEM_REQUIRED_MESSAGE) @Valid MentionKeyRequest> items
) {
}
