package com.korur.oba.shrine.mention.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.mention.constant.MentionConstant;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Names the mentioned object whose mentioning sources are listed: its type and its id.
 *
 * Bigger picture:
 * The list is not paged. It is bounded by
 * {@link com.korur.oba.shrine.mention.constant.MentionConstant#MENTIONED_IN_MAX_ROWS} and always ordered
 * newest first, so this request carries no paging or sort fields.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Schema(description = "The mentioned object whose mentioning sources are listed, newest first")
@Getter
@Setter
@NoArgsConstructor
public class MentionedInQueryRequest {

    @Schema(description = "Kind of the mentioned object", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "USER")
    @NotNull(message = MentionConstant.TYPE_REQUIRED_MESSAGE)
    private MentionEntityType type;

    @Schema(description = "Id of the mentioned object", requiredMode = Schema.RequiredMode.REQUIRED,
            example = "6b0e2f4a-1c3d-4e5f-8a9b-0c1d2e3f4a5b")
    @NotNull(message = MentionConstant.ID_REQUIRED_MESSAGE)
    private UUID id;
}
