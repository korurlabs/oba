package com.korur.oba.shrine.mention.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * An entity that can be mentioned, as the caller may see it: enough to show it and to link to it.
 *
 * Bigger picture:
 * Built only from a summary a mention provider returned for the caller, so a target the caller cannot
 * read never reaches this shape. The app follows from the type through
 * {@link MentionEntityType#findApp()}.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Builder
@Schema(description = "A mentionable entity with its display text and in-app link")
public record MentionTargetResponse(

        @Schema(description = "Kind of the entity", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "USER")
        MentionEntityType type,

        @Schema(description = "Entity id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "6b0e2f4a-1c3d-4e5f-8a9b-0c1d2e3f4a5b")
        UUID id,

        @Schema(description = "Display text of the entity; a member without a first and last name shows the email",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Ada Lovelace")
        String label,

        @Schema(description = "App the entity belongs to; null for a type that belongs to no app, such as USER",
                nullable = true, example = "KAZAN")
        App app,

        @Schema(description = "In-app path of the entity; empty for a user, which has no page of its own",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "")
        String path
) {
}
